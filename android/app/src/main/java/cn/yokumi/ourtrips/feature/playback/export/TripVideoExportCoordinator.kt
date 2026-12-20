package cn.yokumi.ourtrips.feature.playback.export

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import cn.yokumi.ourtrips.core.common.DefaultDispatcher
import cn.yokumi.ourtrips.core.common.IoDispatcher
import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.designsystem.YearPaletteDefaultColor
import cn.yokumi.ourtrips.core.designsystem.parseHexColor
import cn.yokumi.ourtrips.core.geo.CityRegionsStore
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaLoader
import cn.yokumi.ourtrips.core.media.ShareImageHelper
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.client.HttpClient
import java.io.File
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** 单次视频导出请求参数。 */
data class TripVideoExportRequest(
    val trip: TripDTO,
    val snapshot: SpaceSnapshotDTO,
    val availableYears: List<Int>,
    val fogWeights: Map<String, Int>,
    val mapSettings: MapSettings,
    val systemDark: Boolean,
    val isMapDark: Boolean,
    val config: TripVideoExportConfig,
    val locale: Locale = Locale.getDefault(),
    val chapterLabels: TripVideoChapterLabels = TripVideoChapterLabels.default(locale),
)

/** 可替换的底层编码执行器（生产环境由 Media3 [Transformer] 实现，JVM 单测注入替身）。 */
internal fun interface TripVideoEncoderRunner {
    suspend fun encode(
        plan: TripVideoPlan,
        config: TripVideoExportConfig,
        darkCanvas: Boolean,
        evaluator: TripVideoFrameEvaluator,
        assets: TripVideoExportAssets,
        labels: TripVideoRenderLabels,
        basemapProvider: BasemapFrameProvider,
        outputFile: File,
        onFrameProgress: (frame: Int, totalFrames: Int, previewBitmap: Bitmap?) -> Unit,
    )
}

/** Media3 [Transformer] 编码实现（支持 H.264 10Mbps 硬件编码与厂商自动回退，预留音频轨扩展点）。 */
@OptIn(UnstableApi::class)
internal class Media3TransformerEncoderRunner(
    private val context: Context,
    private val renderDispatcher: CoroutineDispatcher,
) : TripVideoEncoderRunner {

    override suspend fun encode(
        plan: TripVideoPlan,
        config: TripVideoExportConfig,
        darkCanvas: Boolean,
        evaluator: TripVideoFrameEvaluator,
        assets: TripVideoExportAssets,
        labels: TripVideoRenderLabels,
        basemapProvider: BasemapFrameProvider,
        outputFile: File,
        onFrameProgress: (frame: Int, totalFrames: Int, previewBitmap: Bitmap?) -> Unit,
    ) {
        withContext(Dispatchers.Main.immediate) {
            val compositor = TripVideoFrameCompositor(
                plan = plan,
                config = config,
                isDark = darkCanvas,
                safeRect = evaluator.safeRect,
                assets = assets,
                labels = labels,
                basemapTier = basemapProvider.tier,
            )
            val assetLoaderFactory = TripPlaybackAssetLoader.Factory(
                plan = plan,
                config = config,
                evaluator = evaluator,
                compositor = compositor,
                basemapProvider = basemapProvider,
                onFrameProgress = onFrameProgress,
                renderDispatcher = renderDispatcher,
            )

            val encoderFactory = DefaultEncoderFactory.Builder(context)
                .setEnableFallback(true)
                .setRequestedVideoEncoderSettings(
                    VideoEncoderSettings.Builder()
                        .setBitrate(VIDEO_BITRATE_BPS)
                        .build(),
                )
                .build()

            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setEncoderFactory(encoderFactory)
                .setAssetLoaderFactory(assetLoaderFactory)
                .build()

            // 构造纯视频 Composition；后续叠加 BGM 时只需在此追加第二条音频 EditedMediaItemSequence。
            val placeholderItem = MediaItem.Builder()
                .setUri("ourtrips://playback-video-export/${plan.trip.id}")
                .build()
            val editedItem = EditedMediaItem.Builder(placeholderItem)
                .setRemoveAudio(true)
                .build()
            val videoSequence = EditedMediaItemSequence.withVideoFrom(listOf(editedItem))
            val composition = Composition.Builder(listOf(videoSequence)).build()

            suspendCancellableCoroutine { cont ->
                val listener = object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        Log.e(
                            TAG,
                            "Media3 video export failed (errorCode=${exportException.errorCodeName})",
                            exportException,
                        )
                        if (cont.isActive) {
                            cont.resumeWithException(
                                TripVideoExportException.EncodingFailed(
                                    detail = exportException.message ?: "Media3 export failed",
                                    cause = exportException,
                                ),
                            )
                        }
                    }
                }
                transformer.addListener(listener)

                cont.invokeOnCancellation {
                    runCatching { transformer.cancel() }
                    basemapProvider.cancel()
                }

                try {
                    transformer.start(composition, outputFile.absolutePath)
                } catch (e: Exception) {
                    if (cont.isActive) {
                        cont.resumeWithException(
                            TripVideoExportException.EncoderInitFailed(
                                detail = e.message ?: "Failed to start Media3 Transformer",
                                cause = e,
                            ),
                        )
                    }
                }
            }
        }
    }

    private companion object {
        const val TAG: String = "TripVideoExport"
        const val VIDEO_BITRATE_BPS: Int = 10_000_000
    }
}

/**
 * 旅程回放视频导出总编排器：
 * 串联「构建时间轴 → 预加载鉴权媒体 → 三级地图底图准备 → Media3 Transformer 编码 → 清理与结果产出」，
 * 任意阶段被取消或异常均自动中止底图/编码器并删除残缺 MP4 文件。
 */
@Singleton
class TripVideoExportCoordinator private constructor(
    private val outputDirectoryProvider: () -> File,
    private val renderLabelsProvider: (Locale) -> TripVideoRenderLabels,
    private val assetsPreloader: suspend (
        plan: TripVideoPlan,
        onProgress: (loaded: Int, total: Int) -> Unit,
    ) -> TripVideoExportAssets,
    private val basemapPreparer: suspend (
        request: TripVideoExportRequest,
        plan: TripVideoPlan,
        darkCanvas: Boolean,
        initialCamera: VideoCamera,
    ) -> BasemapFrameProvider,
    private val encoderRunner: TripVideoEncoderRunner,
    private val ioDispatcher: CoroutineDispatcher,
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        mediaLoader: AuthenticatedMediaLoader,
        cityRegionsStore: CityRegionsStore,
        httpClient: HttpClient,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
        @DefaultDispatcher defaultDispatcher: CoroutineDispatcher,
    ) : this(
        outputDirectoryProvider = { File(context.cacheDir, EXPORT_DIR_NAME) },
        renderLabelsProvider = { TripVideoRenderLabels.fromResources(context.resources) },
        assetsPreloader = { plan, onProgress ->
            preloadTripVideoAssets(plan = plan, mediaLoader = mediaLoader, onProgress = onProgress)
        },
        basemapPreparer = { request, plan, darkCanvas, initialCamera ->
            prepareBestAvailableBasemap(
                context = context,
                httpClient = httpClient,
                cityRegionsStore = cityRegionsStore,
                request = request,
                plan = plan,
                darkCanvas = darkCanvas,
                initialCamera = initialCamera,
                ioDispatcher = ioDispatcher,
            )
        },
        encoderRunner = Media3TransformerEncoderRunner(
            context = context,
            renderDispatcher = defaultDispatcher,
        ),
        ioDispatcher = ioDispatcher,
    )

    /** 执行导出流程并通过 [onProgress] 持续回报进度快照，成功后返回 [TripVideoExportResult]。 */
    suspend fun export(
        request: TripVideoExportRequest,
        onProgress: (TripVideoExportProgress) -> Unit,
    ): TripVideoExportResult {
        val plan = TripVideoPlanBuilder.build(
            trip = request.trip,
            snapshot = request.snapshot,
            availableYears = request.availableYears,
            speed = request.config.speed,
            locale = request.locale,
            chapterLabels = request.chapterLabels,
        ) ?: throw TripVideoExportException.EmptyTrip()

        val darkCanvas = request.config.appearance.resolveDark(mapIsDark = request.isMapDark)
        val canvasSize = CanvasSize(
            width = request.config.aspectRatio.width.toDouble(),
            height = request.config.aspectRatio.height.toDouble(),
        )
        val allPoints = plan.plannedRoute.ifEmpty { plan.stops.mapNotNull { it.coordinate } }
        val initialCamera = VideoCamera.overview(points = allPoints, mapRect = canvasSize.fullRect())

        // 1. 预加载旅程照片
        val assets = try {
            assetsPreloader(plan) { loaded, total ->
                val frac = if (total == 0) 0.14 else 0.02 + 0.12 * (loaded.toDouble() / total.toDouble())
                onProgress(
                    TripVideoExportProgress(
                        phase = TripVideoExportPhase.PreparingMedia(loaded = loaded, total = total),
                        fraction = frac,
                    ),
                )
            }
        } catch (_: CancellationException) {
            throw TripVideoExportException.Cancelled()
        }
        currentCoroutineContext().ensureActive()

        // 2. 准备三级地图底图
        onProgress(TripVideoExportProgress(phase = TripVideoExportPhase.PreparingMap, fraction = 0.15))
        val basemapProvider = try {
            basemapPreparer(request, plan, darkCanvas, initialCamera)
        } catch (_: CancellationException) {
            throw TripVideoExportException.Cancelled()
        }

        val outputFile = withContext(ioDispatcher) {
            val dir = outputDirectoryProvider().apply { mkdirs() }
            pruneStaleExports(dir)
            val safeTitle = ShareImageHelper.sanitizeFileName(request.trip.title, fallback = "Trip").take(24)
            val suffix = UUID.randomUUID().toString().take(6)
            File(dir, "OurTrips-$safeTitle-${request.config.aspectRatio.fileSuffix}-$suffix.mp4").apply {
                if (exists()) delete()
            }
        }

        try {
            currentCoroutineContext().ensureActive()
            val use3DBasemap = basemapProvider.tier == BasemapTier.MAPBOX_3D_SNAPSHOT
            val evaluator = TripVideoFrameEvaluator(
                plan = plan,
                config = request.config,
                mapSettings = request.mapSettings,
                use3DBasemap = use3DBasemap,
            )

            // 3. 逐帧渲染并交由 Media3 Transformer 硬件编码封装
            var lastPreviewBitmap: Bitmap? = null
            encoderRunner.encode(
                plan = plan,
                config = request.config,
                darkCanvas = darkCanvas,
                evaluator = evaluator,
                assets = assets,
                labels = renderLabelsProvider(request.locale),
                basemapProvider = basemapProvider,
                outputFile = outputFile,
            ) { frame, totalFrames, previewBitmap ->
                if (previewBitmap != null && !previewBitmap.isRecycled) {
                    lastPreviewBitmap = previewBitmap
                }
                val frac = 0.16 + 0.80 * (frame.toDouble() / totalFrames.coerceAtLeast(1).toDouble())
                onProgress(
                    TripVideoExportProgress(
                        phase = TripVideoExportPhase.Rendering(frame = frame, totalFrames = totalFrames),
                        fraction = frac,
                        previewBitmap = lastPreviewBitmap,
                    ),
                )
            }

            onProgress(
                TripVideoExportProgress(
                    phase = TripVideoExportPhase.Finishing,
                    fraction = 1.0,
                    previewBitmap = lastPreviewBitmap,
                ),
            )

            val fileSize = withContext(ioDispatcher) {
                if (outputFile.isFile) outputFile.length() else 0L
            }
            return TripVideoExportResult(
                outputFile = outputFile,
                width = request.config.aspectRatio.width,
                height = request.config.aspectRatio.height,
                durationSeconds = plan.totalFrames.toDouble() / TripVideoPlan.FPS.toDouble(),
                fileSizeBytes = fileSize,
                chapters = plan.chapters,
                tripTitle = request.trip.title,
                basemapTier = basemapProvider.tier,
                used3DFlyover = request.config.flyover,
            )
        } catch (_: CancellationException) {
            runCatching { outputFile.delete() }
            throw TripVideoExportException.Cancelled()
        } catch (e: TripVideoExportException) {
            runCatching { outputFile.delete() }
            throw e
        } catch (t: Throwable) {
            runCatching { outputFile.delete() }
            throw TripVideoExportException.EncodingFailed(t.message ?: "Unexpected export failure", t)
        } finally {
            basemapProvider.release()
        }
    }

    private fun pruneStaleExports(dir: File) {
        val cutoff = System.currentTimeMillis() - STALE_EXPORT_TTL_MS
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    internal companion object {
        private const val EXPORT_DIR_NAME = "video_exports"
        private const val STALE_EXPORT_TTL_MS = 24 * 60 * 60 * 1000L

        internal fun forTesting(
            outputDirectoryProvider: () -> File,
            renderLabelsProvider: (Locale) -> TripVideoRenderLabels,
            assetsPreloader: suspend (TripVideoPlan, (Int, Int) -> Unit) -> TripVideoExportAssets,
            basemapPreparer: suspend (
                TripVideoExportRequest,
                TripVideoPlan,
                Boolean,
                VideoCamera,
            ) -> BasemapFrameProvider,
            encoderRunner: TripVideoEncoderRunner,
            ioDispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
        ): TripVideoExportCoordinator = TripVideoExportCoordinator(
            outputDirectoryProvider = outputDirectoryProvider,
            renderLabelsProvider = renderLabelsProvider,
            assetsPreloader = assetsPreloader,
            basemapPreparer = basemapPreparer,
            encoderRunner = encoderRunner,
            ioDispatcher = ioDispatcher,
        )

        private suspend fun prepareBestAvailableBasemap(
            context: Context,
            httpClient: HttpClient,
            cityRegionsStore: CityRegionsStore,
            request: TripVideoExportRequest,
            plan: TripVideoPlan,
            darkCanvas: Boolean,
            initialCamera: VideoCamera,
            ioDispatcher: CoroutineDispatcher,
        ): BasemapFrameProvider {
            val canvasSize = CanvasSize(
                width = request.config.aspectRatio.width.toDouble(),
                height = request.config.aspectRatio.height.toDouble(),
            )
            val token = request.snapshot.effectiveMapboxToken.trim()

            // Tier 1: Mapbox v11 3D Snapshotter
            if (token.isNotEmpty()) {
                val snapshotProvider = MapboxSnapshotterProvider(
                    context = context,
                    canvasSize = canvasSize,
                    token = token,
                    mapSettings = request.mapSettings,
                    appearance = request.config.appearance,
                    systemDark = request.systemDark,
                    isMapDark = request.isMapDark,
                    fogWeights = request.fogWeights,
                    showFog = request.mapSettings.showFog,
                )
                if (snapshotProvider.prepare(initialCamera)) {
                    return snapshotProvider
                }
                snapshotProvider.release()

                // Tier 2: Mapbox 512px@2x 静态栅格瓦片 + 3D 透视变换
                val tileProvider = MapboxTile3DProvider(
                    httpClient = httpClient,
                    plan = plan,
                    token = token,
                    isDark = darkCanvas,
                    canvasSize = canvasSize,
                    ioDispatcher = ioDispatcher,
                )
                if (tileProvider.prepare(initialCamera)) {
                    return tileProvider
                }
                tileProvider.release()
            }

            // Tier 3: 离线矢量足迹兜底
            val cities = cityRegionsStore.cities()
            val accentArgb = parseHexColor(plan.tripColorHex, fallback = YearPaletteDefaultColor).toArgb()
            return VectorFootprintProvider(
                cities = cities,
                fogWeights = request.fogWeights,
                showFog = request.mapSettings.showFog,
                isDark = darkCanvas,
                accentColorArgb = accentArgb,
                canvasSize = canvasSize,
            ).also { it.prepare(initialCamera) }
        }
    }
}
