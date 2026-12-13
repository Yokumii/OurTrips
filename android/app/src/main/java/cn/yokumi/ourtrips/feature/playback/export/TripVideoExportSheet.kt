package cn.yokumi.ourtrips.feature.playback.export

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.data.preferences.VideoExportAspectRatio
import cn.yokumi.ourtrips.core.designsystem.BrandIcon
import cn.yokumi.ourtrips.core.designsystem.BrandIconStyle
import cn.yokumi.ourtrips.core.designsystem.EditorialModalBottomSheet
import cn.yokumi.ourtrips.core.designsystem.EditorialPrimaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialSecondaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialSwitch
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.core.ui.tripColor
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * 暖纸编辑风旅程回放视频导出底部抽屉（对齐 iOS `TripVideoExportSheet`）：
 * 1. 配置阶段：9:16 / 16:9 动态迷你舞台预览、3D 飞越视角、竖屏短视频安全区、倍速与明暗外观；
 * 2. 渲染阶段：保持屏幕常亮、实时抽帧预览、阶段文案与百分比进度条、即时取消；
 * 3. 完成阶段：Media3 `ExoPlayer` + `PlayerSurface` 纯 Compose 循环播放预览、保存相册、分享与章节目录复制。
 */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TripVideoExportSheet(
    trip: TripDTO,
    snapshot: SpaceSnapshotDTO,
    availableYears: List<Int>,
    mapSettings: MapSettings,
    isMapDark: Boolean,
    onDismiss: () -> Unit,
    onShowMessage: (String) -> Unit,
    viewModel: TripVideoExportViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val systemDark = isSystemInDarkTheme()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val locale = remember(configuration) { configuration.locales[0] ?: Locale.getDefault() }

    LaunchedEffect(trip.id) {
        viewModel.refreshDefaults()
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.cleanupAndReset() }
    }

    val savedToast = stringResource(R.string.video_export_toast_saved)
    val copiedToast = stringResource(R.string.video_export_toast_copied)
    val shareChooserTitle = stringResource(R.string.video_export_share_chooser)
    val emptyErrorText = stringResource(R.string.video_export_error_empty)
    val failedErrorFmt = stringResource(R.string.video_export_error_failed)
    val saveFailedFmt = stringResource(R.string.video_export_error_save_failed)

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4"),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.saveToSafUri(
                context = context,
                uri = uri,
                saveFailedFormat = { msg -> String.format(locale, saveFailedFmt, msg) },
                onSaved = { onShowMessage(savedToast) },
            )
        }
    }

    val previewPlan = remember(trip, snapshot, availableYears, uiState.config.speed, locale) {
        TripVideoPlanBuilder.build(
            trip = trip,
            snapshot = snapshot,
            availableYears = availableYears,
            speed = uiState.config.speed,
            locale = locale,
        )
    }
    val hasMapboxToken = remember(snapshot.effectiveMapboxToken) {
        snapshot.effectiveMapboxToken.trim().isNotEmpty()
    }
    val tripAccent = remember(trip, availableYears) {
        tripColor(trip = trip, allYears = availableYears)
    }

    val isExporting = uiState.stage is TripVideoExportStage.Rendering
    val latestIsExporting by rememberUpdatedState(isExporting)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target -> !(target == SheetValue.Hidden && latestIsExporting) },
    )
    val scope = rememberCoroutineScope()
    var isDismissing by remember { mutableStateOf(false) }

    val finishDismiss: () -> Unit = {
        viewModel.cleanupAndReset()
        onDismiss()
    }
    val dismissSmoothly: () -> Unit = {
        if (!isDismissing) {
            isDismissing = true
            scope.launch {
                runCatching { sheetState.hide() }
            }.invokeOnCompletion {
                finishDismiss()
            }
        }
    }

    EditorialModalBottomSheet(
        onDismissRequest = {
            if (!latestIsExporting && !isDismissing) {
                isDismissing = true
                finishDismiss()
            }
        },
        sheetState = sheetState,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !isExporting),
    ) {
        TripVideoExportSheetContent(
            trip = trip,
            uiState = uiState,
            previewPlan = previewPlan,
            tripAccent = tripAccent,
            isMapDark = isMapDark,
            hasMapboxToken = hasMapboxToken,
            locale = locale,
            onUpdateConfig = viewModel::updateConfig,
            onStartExport = {
                viewModel.startExport(
                    trip = trip,
                    snapshot = snapshot,
                    availableYears = availableYears,
                    mapSettings = mapSettings,
                    systemDark = systemDark,
                    isMapDark = isMapDark,
                    locale = locale,
                    emptyErrorText = emptyErrorText,
                    failedErrorFormat = { msg -> String.format(locale, failedErrorFmt, msg) },
                )
            },
            onCancelExport = viewModel::cancelExport,
            onDismiss = dismissSmoothly,
            onSaveToGallery = {
                viewModel.saveToGallery(
                    context = context,
                    saveFailedFormat = { msg -> String.format(locale, saveFailedFmt, msg) },
                    onRequiresSafPicker = { suggestedName -> safLauncher.launch(suggestedName) },
                    onSaved = { onShowMessage(savedToast) },
                )
            },
            onShareVideo = {
                viewModel.shareVideo(context = context, chooserTitle = shareChooserTitle)
            },
            onCopyChapters = { chaptersText ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("OurTrips Chapters", chaptersText))
                viewModel.markChaptersCopied()
                onShowMessage(copiedToast)
            },
            onReconfigure = viewModel::reconfigure,
        )
    }
}

/** 纯参数无副作用的三段式导出面板内容（便于 Compose Preview 与独立 UI 插桩测试）。 */
@Composable
internal fun TripVideoExportSheetContent(
    trip: TripDTO,
    uiState: TripVideoExportUiState,
    previewPlan: TripVideoPlan?,
    tripAccent: Color,
    isMapDark: Boolean,
    hasMapboxToken: Boolean,
    locale: Locale,
    onUpdateConfig: ((TripVideoExportConfig) -> TripVideoExportConfig) -> Unit,
    onStartExport: () -> Unit,
    onCancelExport: () -> Unit,
    onDismiss: () -> Unit,
    onSaveToGallery: () -> Unit,
    onShareVideo: () -> Unit,
    onCopyChapters: (String) -> Unit,
    onReconfigure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExporting = uiState.stage is TripVideoExportStage.Rendering
    val view = LocalView.current
    DisposableEffect(view, isExporting) {
        val previous = view.keepScreenOn
        if (isExporting) {
            view.keepScreenOn = true
        }
        onDispose {
            view.keepScreenOn = previous
        }
    }

    val scrollState = rememberScrollState()
    LaunchedEffect(uiState.stage::class) {
        scrollState.scrollTo(0)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .padding(horizontal = 18.dp)
            .padding(bottom = 28.dp)
            .testTag("videoExport.sheet"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 顶栏
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.video_export_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                tonalElevation = 0.dp,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.Button) {
                        if (isExporting) onCancelExport() else onDismiss()
                    },
            ) {
                Text(
                    text = stringResource(
                        if (isExporting) R.string.video_export_cancel else R.string.video_export_close,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }

        AnimatedContent(
            targetState = uiState.stage,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            contentKey = { it::class },
            label = "videoExportStage",
        ) { stage ->
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (stage) {
                    TripVideoExportStage.Setup -> SetupStageContent(
                        trip = trip,
                        config = uiState.config,
                        previewPlan = previewPlan,
                        errorMessage = uiState.errorMessage,
                        tripAccent = tripAccent,
                        isMapDark = isMapDark,
                        hasMapboxToken = hasMapboxToken,
                        locale = locale,
                        onUpdateConfig = onUpdateConfig,
                        onStartExport = onStartExport,
                    )

                    is TripVideoExportStage.Rendering -> RenderingStageContent(
                        config = uiState.config,
                        progress = stage.progress,
                        tripAccent = tripAccent,
                        onCancelExport = onCancelExport,
                    )

                    is TripVideoExportStage.Completed -> CompletedStageContent(
                        result = stage.result,
                        errorMessage = uiState.errorMessage,
                        isSavingToGallery = uiState.isSavingToGallery,
                        savedToGallery = uiState.savedToGallery,
                        copiedChapters = uiState.copiedChapters,
                        tripAccent = tripAccent,
                        onSaveToGallery = onSaveToGallery,
                        onShareVideo = onShareVideo,
                        onCopyChapters = { onCopyChapters(stage.result.chapterCopyText) },
                        onReconfigure = onReconfigure,
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupStageContent(
    trip: TripDTO,
    config: TripVideoExportConfig,
    previewPlan: TripVideoPlan?,
    errorMessage: String?,
    tripAccent: Color,
    isMapDark: Boolean,
    hasMapboxToken: Boolean,
    locale: Locale,
    onUpdateConfig: ((TripVideoExportConfig) -> TripVideoExportConfig) -> Unit,
    onStartExport: () -> Unit,
) {
    StageMockupPreview(
        trip = trip,
        config = config,
        previewPlan = previewPlan,
        tripAccent = tripAccent,
        isMapDark = isMapDark,
        locale = locale,
    )

    if (!errorMessage.isNullOrBlank()) {
        ErrorBanner(message = errorMessage)
    }

    // 画幅比例双卡
    ExportSectionCard {
        Text(
            text = stringResource(R.string.video_export_ratio_section),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
        ) {
            for (ratio in VideoExportAspectRatio.entries) {
                val selected = config.aspectRatio == ratio
                val cardBg = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.surface
                }
                val primaryFg = if (selected) {
                    MaterialTheme.colorScheme.background
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                val secondaryFg = if (selected) {
                    MaterialTheme.colorScheme.background.copy(alpha = 0.76f)
                } else {
                    MaterialTheme.colorScheme.tertiary
                }
                val border = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, border),
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.RadioButton) {
                            onUpdateConfig { it.copy(aspectRatio = ratio) }
                        }
                        .testTag("videoExport.ratio.${ratio.storageValue}"),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(
                                        width = if (ratio.isPortrait) 16.dp else 26.dp,
                                        height = if (ratio.isPortrait) 26.dp else 16.dp,
                                    )
                                    .border(
                                        width = 1.8.dp,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.background
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        shape = RoundedCornerShape(4.dp),
                                    ),
                            )
                            Spacer(Modifier.weight(1f))
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.background,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(
                                    if (ratio.isPortrait) {
                                        R.string.video_export_ratio_portrait
                                    } else {
                                        R.string.video_export_ratio_landscape
                                    },
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(
                                    if (ratio.isPortrait) {
                                        R.string.video_export_ratio_portrait_sub
                                    } else {
                                        R.string.video_export_ratio_landscape_sub
                                    },
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = secondaryFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    // 3D 飞越视角开关
    ExportSectionCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FlightTakeoff,
                        contentDescription = null,
                        tint = if (config.flyover) tripAccent else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(R.string.video_export_flyover_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = stringResource(R.string.video_export_flyover_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            EditorialSwitch(
                checked = config.flyover,
                onCheckedChange = { checked -> onUpdateConfig { it.copy(flyover = checked) } },
                modifier = Modifier.testTag("videoExport.flyoverToggle"),
            )
        }
    }

    // 短视频安全区开关（仅竖屏显示）
    AnimatedVisibility(visible = config.aspectRatio.isPortrait) {
        ExportSectionCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.video_export_safe_area_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.video_export_safe_area_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                EditorialSwitch(
                    checked = config.respectsSafeArea,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(respectsSafeArea = checked) } },
                    modifier = Modifier.testTag("videoExport.safeAreaToggle"),
                )
            }
        }
    }

    // 倍速与明暗外观控制
    ExportSectionCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.video_export_speed_section),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (previewPlan != null) {
                    val secs = max(1, previewPlan.totalDurationSec.roundToInt())
                    Text(
                        text = stringResource(R.string.video_export_estimated_duration, secs),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.Medium,
                        color = tripAccent,
                    )
                }
            }
            SegmentedPillRow(
                options = listOf(
                    1.0 to stringResource(R.string.video_export_speed_1x),
                    1.5 to stringResource(R.string.video_export_speed_15x),
                    2.0 to stringResource(R.string.video_export_speed_2x),
                ),
                selected = config.speed,
                onSelect = { nextSpeed -> onUpdateConfig { it.copy(speed = nextSpeed) } },
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.video_export_appearance_section),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SegmentedPillRow(
                options = listOf(
                    TripVideoAppearance.AUTO to stringResource(R.string.video_export_appearance_auto),
                    TripVideoAppearance.LIGHT to stringResource(R.string.video_export_appearance_light),
                    TripVideoAppearance.DARK to stringResource(R.string.video_export_appearance_dark),
                ),
                selected = config.appearance,
                onSelect = { nextMode -> onUpdateConfig { it.copy(appearance = nextMode) } },
            )
        }
    }

    // 技术规格胶囊条
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        SpecPill(
            icon = Icons.Filled.AspectRatio,
            text = config.aspectRatio.resolutionLabel,
            modifier = Modifier.weight(1f),
        )
        SpecPill(
            icon = Icons.Filled.Movie,
            text = stringResource(R.string.video_export_spec_fps),
            modifier = Modifier.weight(1f),
        )
        val engineIcon = when {
            config.flyover -> Icons.Filled.FlightTakeoff
            hasMapboxToken -> Icons.Filled.Public
            else -> Icons.Filled.Map
        }
        val engineText = stringResource(
            when {
                hasMapboxToken && config.flyover -> R.string.video_export_spec_mapbox_3d
                hasMapboxToken -> R.string.video_export_spec_mapbox
                config.flyover -> R.string.video_export_spec_vector_3d
                else -> R.string.video_export_spec_vector
            },
        )
        SpecPill(icon = engineIcon, text = engineText, modifier = Modifier.weight(1f))
    }

    // 主按钮
    EditorialPrimaryButton(
        onClick = onStartExport,
        enabled = previewPlan != null,
        shape = RoundedCornerShape(16.dp),
        height = 50.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("videoExport.startButton"),
    ) {
        Icon(
            imageVector = Icons.Filled.Movie,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.video_export_start_cta),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun StageMockupPreview(
    trip: TripDTO,
    config: TripVideoExportConfig,
    previewPlan: TripVideoPlan?,
    tripAccent: Color,
    isMapDark: Boolean,
    locale: Locale,
) {
    val darkPreview = config.appearance.resolveDark(mapIsDark = isMapDark)
    val paperBg = if (darkPreview) Color(0xFF111110) else Color(0xFFFDFDFC)
    val cardBg = if (darkPreview) Color(0xFF1A1A18) else Color.White
    val ink = if (darkPreview) Color(0xFFF2F2EF) else Color(0xFF21201C)
    val inkMuted = if (darkPreview) Color(0xFF918F88) else Color(0xFF63635E)
    val border = if (darkPreview) Color(0xFF32322F) else Color(0xFFE5E5E0)

    val previewW by animateDpAsState(
        targetValue = if (config.aspectRatio.isPortrait) 154.dp else 268.dp,
        animationSpec = spring(dampingRatio = 0.85f),
        label = "mockupWidth",
    )
    val previewH by animateDpAsState(
        targetValue = if (config.aspectRatio.isPortrait) 274.dp else 151.dp,
        animationSpec = spring(dampingRatio = 0.85f),
        label = "mockupHeight",
    )
    val tiltX by animateFloatAsState(
        targetValue = if (config.flyover) 26f else 0f,
        animationSpec = spring(dampingRatio = 0.85f),
        label = "mockupTiltX",
    )
    val tiltZ by animateFloatAsState(
        targetValue = if (config.flyover) -8f else 0f,
        animationSpec = spring(dampingRatio = 0.85f),
        label = "mockupTiltZ",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = paperBg,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shadowElevation = 12.dp,
            tonalElevation = 0.dp,
            modifier = Modifier.size(width = previewW, height = previewH),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // 装饰性路线曲线（开启 Flyover 时 3D 倾斜）
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationX = tiltX
                            rotationZ = tiltZ
                            cameraDistance = 12f * density
                        },
                ) {
                    val planned = Path().apply {
                        moveTo(size.width * 0.16f, size.height * 0.34f)
                        cubicTo(
                            size.width * 0.38f,
                            size.height * 0.18f,
                            size.width * 0.56f,
                            size.height * 0.44f,
                            size.width * 0.78f,
                            size.height * 0.28f,
                        )
                    }
                    drawPath(
                        path = planned,
                        color = tripAccent.copy(alpha = 0.32f),
                        style = Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
                        ),
                    )
                    val drawn = Path().apply {
                        moveTo(size.width * 0.16f, size.height * 0.34f)
                        quadraticTo(
                            size.width * 0.35f,
                            size.height * 0.22f,
                            size.width * 0.52f,
                            size.height * 0.31f,
                        )
                    }
                    drawPath(
                        path = drawn,
                        color = tripAccent,
                        style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round),
                    )
                }

                // 迷你顶栏 + 卡片 + 进度条
                val safePortrait = config.aspectRatio.isPortrait && config.respectsSafeArea
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = if (safePortrait) 14.dp else 10.dp,
                            start = 10.dp,
                            end = if (safePortrait) 18.dp else 10.dp,
                            bottom = if (safePortrait) 34.dp else 10.dp,
                        ),
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.playback_day_label, 1),
                                fontSize = 7.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = inkMuted,
                                maxLines = 1,
                            )
                            Text(
                                text = DateText.formatDate(trip.startDate, includeYear = false, locale = locale),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = ink,
                                maxLines = 1,
                            )
                        }
                        BrandIcon(size = 11.dp, style = BrandIconStyle.Mark)
                    }

                    Spacer(Modifier.weight(1f))

                    val cover = previewPlan?.covers?.firstOrNull()
                    if (config.aspectRatio.isPortrait) {
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = cardBg,
                            border = BorderStroke(0.6.dp, border),
                            tonalElevation = 0.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .rotate(-1.5f),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(6.dp),
                            ) {
                                if (cover != null) {
                                    AuthenticatedMediaImage(
                                        path = cover.thumbUrl,
                                        mimeTypeHint = cover.mimeType,
                                        contentScale = ContentScale.Crop,
                                        showsPlaceholderChrome = false,
                                        maxDecodePx = 384,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(64.dp)
                                            .clip(RoundedCornerShape(6.dp)),
                                    )
                                }
                                Text(
                                    text = trip.title,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.End,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = cardBg,
                                border = BorderStroke(0.6.dp, border),
                                tonalElevation = 0.dp,
                                modifier = Modifier
                                    .width(94.dp)
                                    .rotate(1.5f),
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(5.dp),
                                ) {
                                    if (cover != null) {
                                        AuthenticatedMediaImage(
                                            path = cover.thumbUrl,
                                            mimeTypeHint = cover.mimeType,
                                            contentScale = ContentScale.Crop,
                                            showsPlaceholderChrome = false,
                                            maxDecodePx = 384,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .clip(RoundedCornerShape(5.dp)),
                                        )
                                    }
                                    Text(
                                        text = trip.title,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(Modifier.weight(1f).height(2.dp).background(ink, CircleShape))
                        Box(Modifier.weight(1f).height(2.dp).background(ink, CircleShape))
                        Box(Modifier.weight(1f).height(2.dp).background(border, CircleShape))
                        Box(Modifier.weight(1f).height(2.dp).background(border, CircleShape))
                    }
                }

                // 竖屏安全区右侧互动栏示意点
                if (safePortrait) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 5.dp, bottom = 34.dp),
                    ) {
                        repeat(3) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(inkMuted.copy(alpha = 0.25f), CircleShape),
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = trip.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (previewPlan != null) {
            Text(
                text = stringResource(
                    R.string.video_export_mockup_meta,
                    previewPlan.stops.size,
                    previewPlan.chapters.size,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

@Composable
private fun RenderingStageContent(
    config: TripVideoExportConfig,
    progress: TripVideoExportProgress,
    tripAccent: Color,
    onCancelExport: () -> Unit,
) {
    val frac = progress.fraction.coerceIn(0.02, 1.0).toFloat()
    val animatedFrac by animateFloatAsState(targetValue = frac, label = "exportProgress")
    val pct = (frac * 100f).roundToInt()
    val isPortrait = config.aspectRatio.isPortrait
    val previewMaxW = if (isPortrait) 196.dp else 312.dp
    val ratio = if (isPortrait) 9f / 16f else 16f / 9f
    val colors = OurTripsThemeDefaults.colors

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.inlineFill,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shadowElevation = 14.dp,
            tonalElevation = 0.dp,
            modifier = Modifier
                .width(previewMaxW)
                .aspectRatio(ratio),
        ) {
            val bmp = progress.previewBitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    BrandIcon(size = 44.dp, style = BrandIconStyle.Mark)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.video_export_preparing_canvas),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        }

        ExportSectionCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = phaseLabel(progress.phase),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "$pct%",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                    fontWeight = FontWeight.Bold,
                    color = tripAccent,
                )
            }

            LinearProgressIndicator(
                progress = { animatedFrac },
                color = tripAccent,
                trackColor = colors.inlineFill,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
            )

            Text(
                text = stringResource(R.string.video_export_rendering_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }

        EditorialSecondaryButton(
            onClick = onCancelExport,
            shape = CircleShape,
            height = 42.dp,
            contentPadding = PaddingValues(horizontal = 28.dp),
            modifier = Modifier.testTag("videoExport.cancelButton"),
        ) {
            Text(
                text = stringResource(R.string.video_export_cancel_action),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun CompletedStageContent(
    result: TripVideoExportResult,
    errorMessage: String?,
    isSavingToGallery: Boolean,
    savedToGallery: Boolean,
    copiedChapters: Boolean,
    tripAccent: Color,
    onSaveToGallery: () -> Unit,
    onShareVideo: () -> Unit,
    onCopyChapters: () -> Unit,
    onReconfigure: () -> Unit,
) {
    val context = LocalContext.current
    val isPortrait = result.height > result.width
    val videoAspectRatio = remember(result.width, result.height) {
        if (result.width > 0 && result.height > 0) {
            result.width.toFloat() / result.height.toFloat()
        } else if (isPortrait) {
            9f / 16f
        } else {
            16f / 9f
        }
    }
    val fileSizeText = remember(result.fileSizeBytes, context) {
        Formatter.formatShortFileSize(context, result.fileSizeBytes)
    }

    // 纯 Compose Media3 ExoPlayer + PlayerSurface（TextureView）按真实视频比例静音循环预览
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.Black,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shadowElevation = 14.dp,
            tonalElevation = 0.dp,
            modifier = (
                if (isPortrait) {
                    Modifier
                        .height(360.dp)
                        .aspectRatio(videoAspectRatio, matchHeightConstraintsFirst = true)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(videoAspectRatio)
                }
                )
                .testTag("videoExport.resultPreview"),
        ) {
            LoopingVideoPreviewSurface(
                videoFile = result.outputFile,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        SpecPill(
            icon = Icons.Filled.CheckCircle,
            text = "${result.width}×${result.height}",
            modifier = Modifier.weight(1f),
        )
        SpecPill(
            icon = Icons.Filled.Schedule,
            text = result.formattedDuration,
            modifier = Modifier.weight(1f),
        )
        SpecPill(
            icon = Icons.Filled.Description,
            text = fileSizeText,
            modifier = Modifier.weight(1f),
        )
    }

    if (!errorMessage.isNullOrBlank()) {
        ErrorBanner(message = errorMessage)
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        EditorialPrimaryButton(
            onClick = onSaveToGallery,
            enabled = !isSavingToGallery && !savedToGallery,
            shape = RoundedCornerShape(14.dp),
            height = 46.dp,
            modifier = Modifier
                .weight(1f)
                .testTag("videoExport.saveToGalleryButton"),
        ) {
            if (isSavingToGallery) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(16.dp),
                )
            } else {
                Icon(
                    imageVector = if (savedToGallery) Icons.Filled.Check else Icons.Filled.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(
                    if (savedToGallery) R.string.video_export_saved_gallery else R.string.video_export_save_gallery,
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }

        EditorialSecondaryButton(
            onClick = onShareVideo,
            shape = RoundedCornerShape(14.dp),
            height = 46.dp,
            modifier = Modifier
                .weight(1f)
                .testTag("videoExport.shareButton"),
        ) {
            Icon(
                imageVector = Icons.Filled.Share,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.video_export_share),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }

    if (result.chapters.isNotEmpty()) {
        val colors = OurTripsThemeDefaults.colors
        ExportSectionCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.FormatListBulleted,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.video_export_chapters_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                EditorialSecondaryButton(
                    onClick = onCopyChapters,
                    shape = CircleShape,
                    height = 30.dp,
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.testTag("videoExport.copyChaptersButton"),
                ) {
                    Icon(
                        imageVector = if (copiedChapters) Icons.Filled.Check else Icons.Filled.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(
                            if (copiedChapters) R.string.video_export_copied else R.string.video_export_copy_chapters,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.inlineFill)
                    .padding(10.dp),
            ) {
                for (chapter in result.chapters) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = chapter.timestamp,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum",
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = tripAccent,
                            modifier = Modifier.width(44.dp),
                        )
                        Text(
                            text = chapter.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxWidth(),
    ) {
        TextButton(onClick = onReconfigure) {
            Icon(
                imageVector = Icons.Filled.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.video_export_reconfigure),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun LoopingVideoPreviewSurface(videoFile: File, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val canPlay = remember(videoFile) { videoFile.isFile && videoFile.length() > 0L }
    if (!canPlay) {
        Box(modifier = modifier.background(Color.Black))
        return
    }
    val exoPlayer = remember(videoFile.absolutePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(videoFile)))
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ALL
            playWhenReady = true
            prepare()
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(exoPlayer, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> exoPlayer.pause()
                Lifecycle.Event.ON_RESUME -> exoPlayer.play()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.release()
        }
    }
    PlayerSurface(
        player = exoPlayer,
        surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
        modifier = modifier,
    )
}

@Composable
private fun phaseLabel(phase: TripVideoExportPhase): String = when (phase) {
    is TripVideoExportPhase.PreparingMedia -> if (phase.total > 0) {
        stringResource(R.string.video_export_phase_media, phase.loaded, phase.total)
    } else {
        stringResource(R.string.video_export_phase_data)
    }

    TripVideoExportPhase.PreparingMap -> stringResource(R.string.video_export_phase_map)

    is TripVideoExportPhase.Rendering -> {
        val total = phase.totalFrames.coerceAtLeast(1)
        val current = phase.frame.coerceIn(0, total)
        stringResource(R.string.video_export_phase_rendering, current, total)
    }

    TripVideoExportPhase.Finishing -> stringResource(R.string.video_export_phase_finishing)
}

@Composable
private fun ExportSectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(14.dp),
            content = content,
        )
    }
}

@Composable
private fun <T> SegmentedPillRow(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val colors = OurTripsThemeDefaults.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.inlineFill)
            .padding(4.dp),
    ) {
        for ((value, label) in options) {
            val isSelected = value == selected
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent,
                border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .clickable(role = Role.RadioButton) { onSelect(value) },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SpecPill(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    val colors = OurTripsThemeDefaults.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(colors.inlineFill)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.1f))
            .padding(12.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
    }
}
