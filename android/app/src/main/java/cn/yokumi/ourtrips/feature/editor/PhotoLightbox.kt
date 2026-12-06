package cn.yokumi.ourtrips.feature.editor

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.media.ShareImageHelper
import cn.yokumi.ourtrips.core.media.rememberAuthenticatedMediaLoader
import cn.yokumi.ourtrips.core.model.MediaDTO
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val LIGHTBOX_MIN_SCALE = 1f
private const val LIGHTBOX_MAX_SCALE = 4f
private const val LIGHTBOX_DOUBLE_TAP_SCALE = 2.5f
private const val LIGHTBOX_ZOOM_EPSILON = 1.02f
private const val LIGHTBOX_DISMISS_THRESHOLD_DP = 110f
private const val LIGHTBOX_BACKDROP_FADE_DP = 320f
private val LightboxGlassFill = Color(0xA6181817)
private val LightboxGlassBorder = Color(0x40FFFFFF)

/**
 * 全屏照片灯箱（对齐 iOS `PhotoLightboxView`）：
 * - 支持左右滑动切换多图、双指捏合缩放、双击放大/还原、放大后边界内拖拽；
 * - 未放大时支持向下拖拽关闭并联动背景透明度；
 * - 顶部悬浮深色玻璃控制栏提供张数计数器、系统分享/保存原图与关闭按钮。
 */
@Composable
internal fun PhotoLightboxDialog(
    media: List<MediaDTO>,
    initialIndex: Int,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (media.isEmpty()) return

    val safeInitial = initialIndex.coerceIn(0, media.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { media.size })
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { LIGHTBOX_DISMISS_THRESHOLD_DP.dp.toPx() }
    val backdropFadePx = with(density) { LIGHTBOX_BACKDROP_FADE_DP.dp.toPx() }

    var currentPageZoomed by remember { mutableStateOf(false) }
    var rawDismissDragY by remember { mutableFloatStateOf(0f) }
    var isDraggingToDismiss by remember { mutableStateOf(false) }
    val dismissDragY by animateFloatAsState(
        targetValue = if (isDraggingToDismiss) rawDismissDragY else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "lightboxDismissDragY",
    )

    val activeDragY = if (isDraggingToDismiss) rawDismissDragY else dismissDragY
    val backdropAlpha = (1f - abs(activeDragY) / backdropFadePx).coerceIn(0.25f, 1f)
    val chromeAlpha = if (activeDragY > 10f) 0.35f else 1f

    val context = LocalContext.current
    val isInspection = LocalInspectionMode.current
    val loader = if (isInspection) null else rememberAuthenticatedMediaLoader()
    val coroutineScope = rememberCoroutineScope()
    var isPreparingShare by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage) {
        currentPageZoomed = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = backdropAlpha)),
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !currentPageZoomed && !isDraggingToDismiss,
                modifier = Modifier
                    .fillMaxSize()
                    .offset { IntOffset(0, activeDragY.roundToInt()) },
            ) { page ->
                val item = media[page]
                LightboxMediaPage(
                    item = item,
                    isCurrentPage = pagerState.currentPage == page,
                    onZoomedChanged = { zoomed ->
                        if (pagerState.currentPage == page) {
                            currentPageZoomed = zoomed
                        }
                    },
                    onDismiss = onDismiss,
                    onVerticalDismissDrag = { deltaY ->
                        isDraggingToDismiss = true
                        rawDismissDragY = (rawDismissDragY + deltaY).coerceAtLeast(0f)
                    },
                    onVerticalDismissEnd = {
                        if (rawDismissDragY >= dismissThresholdPx) {
                            onDismiss()
                        } else {
                            isDraggingToDismiss = false
                            rawDismissDragY = 0f
                        }
                    },
                )
            }

            // 顶部悬浮深色玻璃控制栏
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .alpha(chromeAlpha),
            ) {
                if (media.size > 1) {
                    Surface(
                        shape = CircleShape,
                        color = LightboxGlassFill,
                        border = BorderStroke(1.dp, LightboxGlassBorder),
                        modifier = Modifier.testTag("lightbox.counter"),
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1} / ${media.size}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                if (loader != null) {
                    val shareDesc = stringResource(R.string.lightbox_share_photo)
                    val shareTitle = stringResource(R.string.lightbox_share_chooser_title)
                    LightboxCircleButton(
                        contentDescription = shareDesc,
                        enabled = !isPreparingShare && pagerState.currentPage in media.indices,
                        onClick = {
                            val current = media.getOrNull(pagerState.currentPage) ?: return@LightboxCircleButton
                            if (isPreparingShare) return@LightboxCircleButton
                            isPreparingShare = true
                            coroutineScope.launch {
                                try {
                                    val cachedFile = loader.loadCachedFile(
                                        path = current.url,
                                        mimeTypeHint = current.mimeType,
                                    )
                                    if (cachedFile != null) {
                                        ShareImageHelper.shareCachedFile(
                                            context = context,
                                            sourceFile = cachedFile.file,
                                            mimeType = cachedFile.mimeType ?: current.mimeType,
                                            fileNamePrefix = current.id,
                                            chooserTitle = shareTitle,
                                        )
                                    } else {
                                        val bitmap = loader.loadBitmap(
                                            path = current.url,
                                            density = density.density,
                                            mimeTypeHint = current.mimeType,
                                        )
                                        if (bitmap != null) {
                                            shareRasterizedBitmap(context, bitmap, current.id, shareTitle)
                                        }
                                    }
                                } finally {
                                    isPreparingShare = false
                                }
                            }
                        },
                        modifier = Modifier.testTag("lightbox.shareButton"),
                    ) {
                        if (isPreparingShare) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Share,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                LightboxCircleButton(
                    contentDescription = stringResource(R.string.lightbox_close),
                    enabled = true,
                    onClick = onDismiss,
                    modifier = Modifier.testTag("lightbox.closeButton"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LightboxCircleButton(
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = LightboxGlassFill,
        border = BorderStroke(1.dp, LightboxGlassBorder),
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .semantics { this.contentDescription = contentDescription }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun LightboxMediaPage(
    item: MediaDTO,
    isCurrentPage: Boolean,
    onZoomedChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onVerticalDismissDrag: (Float) -> Unit,
    onVerticalDismissEnd: () -> Unit,
) {
    val isInspection = LocalInspectionMode.current
    val density = LocalDensity.current.density
    val loader = if (isInspection) null else rememberAuthenticatedMediaLoader()

    // 优先命中内存缓存里的原图（或高清晰降采样版本），避免回退到 480px 缩略图。
    var bitmap by remember(item.url, density) {
        mutableStateOf(
            loader?.cachedAnyBitmap(path = item.url, density = density)
                ?: loader?.cachedBitmap(path = item.thumbUrl, density = density),
        )
    }
    var isFullLoaded by remember(item.url, density) {
        mutableStateOf(loader?.cachedBitmap(path = item.url, density = density, maxDimensionPx = null) != null)
    }
    var failed by remember(item.url, density) { mutableStateOf(false) }

    LaunchedEffect(item.url, item.mimeType, density) {
        if (loader == null || isFullLoaded) return@LaunchedEffect
        failed = false
        val loaded = loader.loadBitmap(
            path = item.url,
            density = density,
            mimeTypeHint = item.mimeType,
        )
        if (loaded != null) {
            bitmap = loaded
            isFullLoaded = true
        } else if (bitmap == null) {
            failed = true
        }
    }

    var scale by remember(item.id) { mutableFloatStateOf(LIGHTBOX_MIN_SCALE) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val latestBitmap by rememberUpdatedState(bitmap)
    val latestOnDismiss by rememberUpdatedState(onDismiss)

    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && (scale != LIGHTBOX_MIN_SCALE || offset != Offset.Zero)) {
            scale = LIGHTBOX_MIN_SCALE
            offset = Offset.Zero
        }
    }

    LaunchedEffect(scale) {
        onZoomedChanged(scale > LIGHTBOX_ZOOM_EPSILON)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .testTag("lightbox.page.${item.id}")
            .onSizeChanged { containerSize = it }
            .pointerInput(item.id) {
                detectTapGestures(
                    onTap = { tapOffset ->
                        val currentImg = latestBitmap
                        val tappedImage = currentImg != null && isTapInsideLightboxImage(
                            tapOffset = tapOffset,
                            containerSize = containerSize,
                            imageSize = IntSize(currentImg.width, currentImg.height),
                            scale = scale,
                            offset = offset,
                        )
                        if (!tappedImage) {
                            latestOnDismiss()
                        }
                    },
                    onDoubleTap = { tapOffset ->
                        if (latestBitmap == null) return@detectTapGestures
                        if (scale > 1.2f) {
                            scale = LIGHTBOX_MIN_SCALE
                            offset = Offset.Zero
                        } else {
                            val target = LIGHTBOX_DOUBLE_TAP_SCALE
                            val centerX = containerSize.width / 2f
                            val centerY = containerSize.height / 2f
                            val proposed = Offset(
                                x = (centerX - tapOffset.x) * (target - 1f),
                                y = (centerY - tapOffset.y) * (target - 1f),
                            )
                            scale = target
                            offset = clampLightboxOffset(proposed, containerSize, target)
                        }
                    },
                )
            }
            .pointerInput(item.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var verticalDismissLocked = false
                    var horizontalPassThrough = false
                    var totalDx = 0f
                    var totalDy = 0f

                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0) break

                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        if (pressedCount >= 2 || scale > LIGHTBOX_ZOOM_EPSILON) {
                            // 多指缩放或放大态拖拽：直接消费手势，不与外层 Pager 冲突。
                            val centroidSize = event.calculateCentroidSize(useCurrent = false)
                            if (pressedCount >= 2 && centroidSize > 0f && zoomChange != 1f) {
                                val nextScale = (scale * zoomChange).coerceIn(LIGHTBOX_MIN_SCALE, LIGHTBOX_MAX_SCALE)
                                scale = nextScale
                                offset = if (nextScale <= LIGHTBOX_ZOOM_EPSILON) {
                                    Offset.Zero
                                } else {
                                    clampLightboxOffset(offset + panChange, containerSize, nextScale)
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (scale > LIGHTBOX_ZOOM_EPSILON) {
                                offset = clampLightboxOffset(offset + panChange, containerSize, scale)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } else {
                            // 未放大单指：仅在明确向下拖动时接管为下滑关闭，横向滑动交由 HorizontalPager。
                            totalDx += panChange.x
                            totalDy += panChange.y
                            if (!verticalDismissLocked && !horizontalPassThrough) {
                                val absX = abs(totalDx)
                                val absY = abs(totalDy)
                                if (absY > 24f && absY > absX * 1.4f && totalDy > 0f) {
                                    verticalDismissLocked = true
                                } else if (absX > 24f && absX >= absY) {
                                    horizontalPassThrough = true
                                }
                            }
                            if (verticalDismissLocked) {
                                onVerticalDismissDrag(panChange.y)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (scale <= LIGHTBOX_ZOOM_EPSILON) {
                        scale = LIGHTBOX_MIN_SCALE
                        offset = Offset.Zero
                    }
                    if (verticalDismissLocked) {
                        onVerticalDismissEnd()
                    }
                }
            },
    ) {
        val currentBitmap = bitmap
        when {
            currentBitmap != null -> {
                Image(
                    bitmap = currentBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            }

            failed -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BrokenImage,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = stringResource(R.string.lightbox_load_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.65f),
                    )
                }
            }

            else -> {
                CircularProgressIndicator(
                    strokeWidth = 2.5.dp,
                    color = Color.White,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

/** 将放大后的偏移量限制在容器可见范围内。 */
internal fun clampLightboxOffset(proposed: Offset, containerSize: IntSize, scale: Float): Offset {
    if (scale <= LIGHTBOX_MIN_SCALE || containerSize.width <= 0 || containerSize.height <= 0) {
        return Offset.Zero
    }
    val maxX = ((containerSize.width * (scale - 1f)) / 2f).coerceAtLeast(0f)
    val maxY = ((containerSize.height * (scale - 1f)) / 2f).coerceAtLeast(0f)
    return Offset(
        x = proposed.x.coerceIn(-maxX, maxX),
        y = proposed.y.coerceIn(-maxY, maxY),
    )
}

/** 判断点击位置是否落在 `ContentScale.Fit` 叠加缩放与平移后的图片可视区域内。 */
internal fun isTapInsideLightboxImage(
    tapOffset: Offset,
    containerSize: IntSize,
    imageSize: IntSize,
    scale: Float,
    offset: Offset,
): Boolean {
    if (containerSize.width <= 0 || containerSize.height <= 0 || imageSize.width <= 0 || imageSize.height <= 0) {
        return false
    }
    val fitScale = minOf(
        containerSize.width.toFloat() / imageSize.width.toFloat(),
        containerSize.height.toFloat() / imageSize.height.toFloat(),
    )
    val halfWidth = (imageSize.width * fitScale * scale) / 2f
    val halfHeight = (imageSize.height * fitScale * scale) / 2f
    val centerX = containerSize.width / 2f + offset.x
    val centerY = containerSize.height / 2f + offset.y
    return tapOffset.x in (centerX - halfWidth)..(centerX + halfWidth) &&
        tapOffset.y in (centerY - halfHeight)..(centerY + halfHeight)
}

private suspend fun shareRasterizedBitmap(
    context: Context,
    imageBitmap: ImageBitmap,
    mediaId: String,
    chooserTitle: String,
) {
    ShareImageHelper.shareBitmap(
        context = context,
        bitmap = imageBitmap.asAndroidBitmap(),
        fileNamePrefix = mediaId,
        chooserTitle = chooserTitle,
        format = Bitmap.CompressFormat.PNG,
        quality = 100,
    )
}
