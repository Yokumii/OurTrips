package cn.yokumi.ourtrips.feature.playback.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.annotation.OptIn
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.TimestampIterator
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.AssetLoader
import androidx.media3.transformer.AssetLoader.CompositionSettings
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.SampleConsumer
import com.google.common.collect.ImmutableMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** 单帧微秒时间戳迭代器（纯 Kotlin 实现，可独立跑 JVM 单测）。 */
@OptIn(UnstableApi::class)
internal class SingleFrameTimestampIterator(private val timestampUs: Long) : TimestampIterator {
    private var consumed = false

    override fun hasNext(): Boolean = !consumed

    override fun next(): Long {
        if (consumed) throw NoSuchElementException("Timestamp already consumed")
        consumed = true
        return timestampUs
    }

    override fun copyOf(): TimestampIterator = SingleFrameTimestampIterator(timestampUs)

    override fun getLastTimestampUs(): Long = timestampUs

    companion object {
        fun frameTimestampUs(frameIndex: Int, fps: Int = TripVideoPlan.FPS): Long =
            frameIndex.toLong() * 1_000_000L / fps.toLong()
    }
}

/**
 * Media3 自定义 [AssetLoader]：
 * 在后台协程中逐帧推进 [TripVideoFrameEvaluator]，调用 [BasemapFrameProvider] 与 [TripVideoFrameCompositor]
 * 合成帧画面，再通过 [SampleConsumer.queueInputBitmap] 携带精确微秒时间戳推送给 Media3 硬件编码管线。
 *
 * 注意：Media3 1.5+ 将 `queueInputBitmap` 传入的位图视作不可变并异步上传 GPU，
 * 因此采用 4 槽位环形缓冲，避免覆写正在被 GL 线程读取的上一帧像素。
 */
@OptIn(UnstableApi::class)
internal class TripPlaybackAssetLoader(
    private val plan: TripVideoPlan,
    private val config: TripVideoExportConfig,
    private val evaluator: TripVideoFrameEvaluator,
    private val compositor: TripVideoFrameCompositor,
    private val basemapProvider: BasemapFrameProvider,
    private val listener: AssetLoader.Listener,
    private val onFrameProgress: (frame: Int, totalFrames: Int, previewBitmap: Bitmap?) -> Unit,
    renderDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : AssetLoader {

    private val width: Int = config.aspectRatio.width
    private val height: Int = config.aspectRatio.height
    private val totalFrames: Int = plan.totalFrames
    private val renderedFrames = AtomicInteger(0)

    private val scope = CoroutineScope(SupervisorJob() + renderDispatcher)
    private val ringBuffers = ArrayList<Bitmap>(RING_BUFFER_SIZE)

    @Volatile
    private var released = false

    private var lastExternalFrame: ExternalMapFrame? = null

    override fun start() {
        val stopCoords = plan.stops.mapNotNull { stop ->
            stop.coordinate?.let { stop.stopIndex to it }
        }

        listener.onDurationUs(plan.totalDurationUs)
        listener.onTrackCount(1)

        val inputFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_RAW)
            .setWidth(width)
            .setHeight(height)
            .setFrameRate(TripVideoPlan.FPS.toFloat())
            .setColorInfo(ColorInfo.SRGB_BT709_FULL)
            .build()

        listener.onTrackAdded(inputFormat, AssetLoader.SUPPORTED_OUTPUT_TYPE_DECODED)
        val consumer = listener.onOutputFormat(inputFormat)
        if (consumer == null) {
            listener.onError(
                ExportException.createForAssetLoader(
                    IllegalStateException("Media3 returned null SampleConsumer"),
                    ExportException.ERROR_CODE_UNSPECIFIED,
                ),
            )
            return
        }

        scope.launch {
            try {
                produceFrames(consumer = consumer, stopCoords = stopCoords)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                if (!released) {
                    listener.onError(
                        ExportException.createForAssetLoader(
                            t as? Exception ?: RuntimeException(t),
                            ExportException.ERROR_CODE_UNSPECIFIED,
                        ),
                    )
                }
            }
        }
    }

    private suspend fun produceFrames(
        consumer: SampleConsumer,
        stopCoords: List<Pair<Int, cn.yokumi.ourtrips.core.geo.LatLng>>,
    ) {
        val isExternalBasemap = basemapProvider.tier == BasemapTier.MAPBOX_3D_SNAPSHOT
        val fallbackBackdrop = if (isExternalBasemap) null else basemapProvider

        repeat(RING_BUFFER_SIZE) {
            ringBuffers.add(createBitmap(width, height, Bitmap.Config.ARGB_8888))
        }

        for (frameIdx in 0 until totalFrames) {
            scope.coroutineContext.ensureActive()
            if (released) return

            val timeSec = frameIdx.toDouble() / TripVideoPlan.FPS.toDouble()
            val prepared = evaluator.advanceFrame(timeSec = timeSec, frameIndex = frameIdx)

            val externalMap = if (isExternalBasemap) {
                val rendered = basemapProvider.renderFrame(
                    BasemapFrameRequest(
                        camera = prepared.camera,
                        plannedRoute = plan.plannedRoute,
                        drawnRoute = prepared.state.drawnRoute,
                        stops = stopCoords,
                        activeTip = prepared.state.activeTip,
                        activePlaceLabel = prepared.state.activePlaceLabel?.first,
                    ),
                )
                if (rendered != null) {
                    val old = lastExternalFrame
                    lastExternalFrame = rendered
                    old?.recycle()
                    rendered
                } else {
                    lastExternalFrame
                }
            } else {
                null
            }

            scope.coroutineContext.ensureActive()
            if (released) return

            val targetBitmap = ringBuffers[frameIdx % RING_BUFFER_SIZE]
            val canvas = Canvas(targetBitmap)
            compositor.drawFrame(
                canvas = canvas,
                prepared = prepared,
                externalMap = externalMap,
                fallbackBackdrop = fallbackBackdrop,
            )

            val shouldPreview = frameIdx == 0 || frameIdx % PREVIEW_STRIDE == 0 || frameIdx == totalFrames - 1
            val previewBitmap = if (shouldPreview) createPreviewThumbnail(targetBitmap) else null

            val ptsUs = SingleFrameTimestampIterator.frameTimestampUs(frameIdx)
            val queued = queueBitmapWithBackpressure(consumer, targetBitmap, ptsUs)
            if (!queued || released) return

            val doneCount = frameIdx + 1
            renderedFrames.set(doneCount)
            if (shouldPreview || doneCount % PROGRESS_STRIDE == 0 || doneCount == totalFrames) {
                onFrameProgress(doneCount, totalFrames, previewBitmap)
            }
        }

        if (!released) {
            consumer.signalEndOfVideoInput()
        }
    }

    private suspend fun queueBitmapWithBackpressure(consumer: SampleConsumer, bitmap: Bitmap, ptsUs: Long): Boolean {
        while (!released) {
            scope.coroutineContext.ensureActive()
            when (consumer.queueInputBitmap(bitmap, SingleFrameTimestampIterator(ptsUs))) {
                SampleConsumer.INPUT_RESULT_SUCCESS -> return true
                SampleConsumer.INPUT_RESULT_TRY_AGAIN_LATER -> delay(BACKPRESSURE_DELAY_MS.milliseconds)
                SampleConsumer.INPUT_RESULT_END_OF_STREAM -> return false
                else -> delay(BACKPRESSURE_DELAY_MS.milliseconds)
            }
        }
        return false
    }

    private fun createPreviewThumbnail(source: Bitmap): Bitmap? = runCatching {
        val targetW = PREVIEW_MAX_WIDTH_PX
        val targetH = maxOf(1, (source.height.toFloat() * targetW / source.width.toFloat()).roundToInt())
        source.scale(targetW, targetH, filter = true)
    }.getOrNull()

    override fun getProgress(progressHolder: ProgressHolder): Int {
        val pct = (renderedFrames.get() * 100 / totalFrames.coerceAtLeast(1)).coerceIn(0, 99)
        progressHolder.progress = pct
        return androidx.media3.transformer.Transformer.PROGRESS_STATE_AVAILABLE
    }

    override fun getDecoderNames(): ImmutableMap<Int, String> = ImmutableMap.of()

    override fun release() {
        released = true
        scope.cancel()
        basemapProvider.cancel()
        lastExternalFrame?.recycle()
        lastExternalFrame = null
        ringBuffers.clear()
    }

    internal class Factory(
        private val plan: TripVideoPlan,
        private val config: TripVideoExportConfig,
        private val evaluator: TripVideoFrameEvaluator,
        private val compositor: TripVideoFrameCompositor,
        private val basemapProvider: BasemapFrameProvider,
        private val onFrameProgress: (frame: Int, totalFrames: Int, previewBitmap: Bitmap?) -> Unit,
        private val renderDispatcher: CoroutineDispatcher = Dispatchers.Default,
    ) : AssetLoader.Factory {
        override fun createAssetLoader(
            editedMediaItem: EditedMediaItem,
            looper: Looper,
            listener: AssetLoader.Listener,
            compositionSettings: CompositionSettings,
        ): AssetLoader = TripPlaybackAssetLoader(
            plan = plan,
            config = config,
            evaluator = evaluator,
            compositor = compositor,
            basemapProvider = basemapProvider,
            listener = listener,
            onFrameProgress = onFrameProgress,
            renderDispatcher = renderDispatcher,
        )
    }

    private companion object {
        const val RING_BUFFER_SIZE: Int = 4
        const val PREVIEW_STRIDE: Int = 12
        const val PROGRESS_STRIDE: Int = 6
        const val PREVIEW_MAX_WIDTH_PX: Int = 360
        const val BACKPRESSURE_DELAY_MS: Long = 8L
    }
}
