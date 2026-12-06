package cn.yokumi.ourtrips.feature.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.data.preferences.MapLightOption
import cn.yokumi.ourtrips.core.data.preferences.MapProjectionOption
import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.data.preferences.MapStyleOption
import cn.yokumi.ourtrips.core.designsystem.EditorialPrimaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialSecondaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialSwitch
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.geo.FogOfWarResult

private const val MAPBOX_FEEDBACK_URL = "https://www.mapbox.com/map-feedback/"
private const val MAPBOX_PRIVACY_URL = "https://www.mapbox.com/legal/privacy#product-privacy-policy"
private const val MAPBOX_ABOUT_URL = "https://www.mapbox.com/about/maps/"
private const val OSM_COPYRIGHT_URL = "https://www.openstreetmap.org/copyright/"

/**
 * 地图设置底部抽屉，完整对齐 iOS `MapSettingsSheet` 与 Web `TripMapHost` 设置面板：
 * 样式 / 光照 / 5 项显示开关 / 随缩放倾斜 / 投影 / 旅程路线 / 迷雾地图 / 恢复默认 / Mapbox 归属与隐私。
 */
@Composable
internal fun MapSettingsSheetContent(
    settings: MapSettings,
    useMapboxEngine: Boolean,
    fogResult: FogOfWarResult?,
    telemetryEnabled: Boolean,
    onTelemetryChange: (Boolean) -> Unit,
    onUpdateSettings: ((MapSettings) -> MapSettings) -> Unit,
    onResetSettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isCapturingScreenshot: Boolean = false,
    onRequestScreenshot: (() -> Unit)? = null,
) {
    val isClassic = !settings.style.isStandard3D
    val standardControlsDisabled = !useMapboxEngine || isClassic
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // 顶部标题栏
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.map_settings_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.map_settings_subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                tonalElevation = 0.dp,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onDismiss),
            ) {
                Text(
                    text = stringResource(R.string.map_settings_done),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }

        if (!useMapboxEngine) {
            FallbackNoticeBanner()
        }

        // 1. 样式（2×2）
        SettingsSection(title = stringResource(R.string.map_settings_section_style)) {
            val styles = MapStyleOption.entries
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                styles.chunked(2).forEach { rowItems ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        for (option in rowItems) {
                            ChoiceCard(
                                title = styleLabel(option),
                                hint = styleHint(option),
                                selected = settings.style == option,
                                enabled = useMapboxEngine,
                                onClick = { onUpdateSettings { it.copy(style = option) } },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // 2. 光照（3×2）
        SettingsSection(
            title = stringResource(R.string.map_settings_section_light),
            note = if (isClassic && useMapboxEngine) stringResource(R.string.map_settings_classic_no_light) else null,
        ) {
            val lights = MapLightOption.entries
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                lights.chunked(3).forEach { rowItems ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        for (option in rowItems) {
                            LightChipChoice(
                                title = lightLabel(option),
                                selected = settings.light == option,
                                enabled = !standardControlsDisabled,
                                onClick = { onUpdateSettings { it.copy(light = option) } },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // 3. 显示（5 开关）
        SettingsSection(
            title = stringResource(R.string.map_settings_section_display),
            note = if (isClassic && useMapboxEngine) stringResource(R.string.map_settings_classic_no_display) else null,
        ) {
            SettingsCardGroup {
                SettingToggleRow(
                    title = stringResource(R.string.map_settings_buildings),
                    hint = stringResource(R.string.map_settings_buildings_hint),
                    checked = settings.showBuildings,
                    enabled = !standardControlsDisabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showBuildings = checked) } },
                )
                SettingsRowDivider()
                SettingToggleRow(
                    title = stringResource(R.string.map_settings_roads),
                    hint = stringResource(R.string.map_settings_roads_hint),
                    checked = settings.showRoads,
                    enabled = !standardControlsDisabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showRoads = checked) } },
                )
                SettingsRowDivider()
                SettingToggleRow(
                    title = stringResource(R.string.map_settings_pois),
                    hint = stringResource(R.string.map_settings_pois_hint),
                    checked = settings.showPOIs,
                    enabled = !standardControlsDisabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showPOIs = checked) } },
                )
                SettingsRowDivider()
                SettingToggleRow(
                    title = stringResource(R.string.map_settings_transit),
                    hint = stringResource(R.string.map_settings_transit_hint),
                    checked = settings.showTransit,
                    enabled = !standardControlsDisabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showTransit = checked) } },
                )
                SettingsRowDivider()
                SettingToggleRow(
                    title = stringResource(R.string.map_settings_landmarks),
                    hint = stringResource(R.string.map_settings_landmarks_hint),
                    checked = settings.showLandmarks,
                    enabled = !standardControlsDisabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showLandmarks = checked) } },
                )
            }
        }

        // 4. 视角
        SettingsSection(
            title = stringResource(R.string.map_settings_section_perspective),
            note = if (isClassic && useMapboxEngine) stringResource(R.string.map_settings_classic_flat_only) else null,
        ) {
            SettingsCardGroup {
                SettingToggleRow(
                    title = stringResource(R.string.map_settings_auto_tilt),
                    hint = stringResource(R.string.map_settings_auto_tilt_hint),
                    checked = settings.autoTilt,
                    enabled = !standardControlsDisabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(autoTilt = checked) } },
                )
            }
        }

        // 5. 投影
        SettingsSection(title = stringResource(R.string.map_settings_section_projection)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (option in MapProjectionOption.entries) {
                    ChoiceCard(
                        title = projectionLabel(option),
                        hint = projectionHint(option),
                        selected = settings.projection == option,
                        enabled = useMapboxEngine,
                        onClick = { onUpdateSettings { it.copy(projection = option) } },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 6. 旅程
        SettingsSection(title = stringResource(R.string.map_settings_section_trips)) {
            SettingsCardGroup {
                SettingToggleRow(
                    title = stringResource(R.string.map_settings_show_routes),
                    hint = stringResource(R.string.map_settings_routes_hint),
                    checked = settings.showRoutes,
                    enabled = true,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showRoutes = checked) } },
                )
            }
        }

        // 7. 迷雾
        SettingsSection(title = stringResource(R.string.map_settings_section_fog)) {
            SettingsCardGroup {
                SettingToggleRow(
                    title = stringResource(R.string.map_settings_show_fog),
                    hint = stringResource(R.string.map_settings_fog_hint),
                    checked = settings.showFog,
                    enabled = true,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(showFog = checked) } },
                )
                if (settings.showFog && fogResult != null) {
                    SettingsRowDivider()
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Cloud,
                                contentDescription = null,
                                tint = OurTripsThemeDefaults.colors.accent,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(
                                    R.string.map_fog_stats,
                                    fogResult.provincesCount,
                                    fogResult.citiesCount,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (fogResult.topCities.isNotEmpty()) {
                            val top = fogResult.topCities.take(5).joinToString("、") { "${it.name}×${it.count}" }
                            Text(
                                text = stringResource(R.string.map_fog_top_cities, top),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // 8. 恢复默认 + 保存地图截图分享卡（对齐 iOS MapSettingsSheet）
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            EditorialSecondaryButton(
                onClick = onResetSettings,
                enabled = settings != MapSettings.Default,
                shape = RoundedCornerShape(14.dp),
                height = 44.dp,
                modifier = Modifier
                    .weight(1f)
                    .testTag("mapSettings.resetButton"),
            ) {
                Text(
                    text = stringResource(R.string.map_settings_reset),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onRequestScreenshot != null) {
                EditorialPrimaryButton(
                    onClick = onRequestScreenshot,
                    enabled = !isCapturingScreenshot,
                    shape = RoundedCornerShape(14.dp),
                    height = 44.dp,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mapSettings.screenshotButton"),
                ) {
                    if (isCapturingScreenshot) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.PhotoCamera,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.map_settings_screenshot),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 9. Mapbox 地图归属与隐私（替代地图画布上隐藏的默认归属按钮）
        if (useMapboxEngine) {
            SettingsSection(title = stringResource(R.string.map_settings_section_attribution)) {
                SettingsCardGroup {
                    SettingToggleRow(
                        title = stringResource(R.string.map_settings_telemetry),
                        hint = stringResource(R.string.map_settings_telemetry_hint),
                        checked = telemetryEnabled,
                        enabled = true,
                        onCheckedChange = onTelemetryChange,
                    )
                    SettingsRowDivider()
                    ExternalLinkRow(
                        title = stringResource(R.string.map_settings_improve_map),
                        onClick = { uriHandler.openUri(MAPBOX_FEEDBACK_URL) },
                    )
                    SettingsRowDivider()
                    ExternalLinkRow(
                        title = stringResource(R.string.map_settings_privacy_policy),
                        onClick = { uriHandler.openUri(MAPBOX_PRIVACY_URL) },
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                    Text(
                        text = "© Mapbox",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.clickable { uriHandler.openUri(MAPBOX_ABOUT_URL) },
                    )
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    Text(
                        text = "© OpenStreetMap",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.clickable { uriHandler.openUri(OSM_COPYRIGHT_URL) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FallbackNoticeBanner() {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(16.dp),
        )
        Text(
            text = stringResource(R.string.map_settings_fallback_notice),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsSection(title: String, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        content()
        if (note != null) {
            Text(
                text = note,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun SettingsCardGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun SettingsRowDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outline,
        modifier = Modifier.padding(start = 14.dp),
    )
}

@Composable
private fun ChoiceCard(
    title: String,
    hint: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
        modifier = modifier.alpha(if (enabled) 1f else 0.45f),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LightChipChoice(
    title: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
        modifier = modifier
            .height(36.dp)
            .alpha(if (enabled) 1f else 0.45f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    hint: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        EditorialSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun ExternalLinkRow(title: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun styleLabel(option: MapStyleOption): String = when (option) {
    MapStyleOption.STANDARD -> stringResource(R.string.map_style_standard)
    MapStyleOption.FADED -> stringResource(R.string.map_style_faded)
    MapStyleOption.MONOCHROME -> stringResource(R.string.map_style_monochrome)
    MapStyleOption.CLASSIC -> stringResource(R.string.map_style_classic)
}

@Composable
private fun styleHint(option: MapStyleOption): String = when (option) {
    MapStyleOption.STANDARD -> stringResource(R.string.map_style_standard_hint)
    MapStyleOption.FADED -> stringResource(R.string.map_style_faded_hint)
    MapStyleOption.MONOCHROME -> stringResource(R.string.map_style_monochrome_hint)
    MapStyleOption.CLASSIC -> stringResource(R.string.map_style_classic_hint)
}

@Composable
private fun lightLabel(option: MapLightOption): String = when (option) {
    MapLightOption.AUTO -> stringResource(R.string.map_light_auto)
    MapLightOption.TIME -> stringResource(R.string.map_light_time)
    MapLightOption.DAY -> stringResource(R.string.map_light_day)
    MapLightOption.DAWN -> stringResource(R.string.map_light_dawn)
    MapLightOption.DUSK -> stringResource(R.string.map_light_dusk)
    MapLightOption.NIGHT -> stringResource(R.string.map_light_night)
}

@Composable
private fun projectionLabel(option: MapProjectionOption): String = when (option) {
    MapProjectionOption.GLOBE -> stringResource(R.string.map_projection_globe)
    MapProjectionOption.MERCATOR -> stringResource(R.string.map_projection_mercator)
}

@Composable
private fun projectionHint(option: MapProjectionOption): String = when (option) {
    MapProjectionOption.GLOBE -> stringResource(R.string.map_projection_globe_hint)
    MapProjectionOption.MERCATOR -> stringResource(R.string.map_projection_mercator_hint)
}
