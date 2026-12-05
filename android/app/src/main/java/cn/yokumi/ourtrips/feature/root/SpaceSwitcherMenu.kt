package cn.yokumi.ourtrips.feature.root

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.EditorialDropdownMenu
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsTab

/**
 * 顶栏的空间切换菜单，对齐 iOS 的 `SpaceSwitcherMenu`：
 * - `floating = true`（地图悬浮态）：半透明玻璃胶囊 + 1dp 细描边 + 轻阴影；
 * - `floating = false`（常规顶栏态）：轻盈暖纸胶囊。
 */
@Composable
internal fun SpaceSwitcherMenu(
    currentSlug: String?,
    spaces: List<SpaceDTO>,
    onSwitchSpace: (String) -> Unit,
    modifier: Modifier = Modifier,
    floating: Boolean = false,
    onOpenSpaceSettings: ((SpaceSettingsTab) -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val openDescription = stringResource(R.string.space_switcher_open)
    val current = spaces.firstOrNull { it.slug == currentSlug }
    val colors = OurTripsThemeDefaults.colors

    Box(modifier = modifier) {
        if (floating) {
            Surface(
                shape = CircleShape,
                color = colors.glass,
                border = BorderStroke(1.dp, colors.glassBorder),
                shadowElevation = 8.dp,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .height(38.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = openDescription }
                    .clickable(role = Role.Button) { expanded = true },
            ) {
                SpaceSwitcherLabel(
                    current = current,
                    glyphSize = 24.dp,
                    modifier = Modifier.padding(start = 6.dp, end = 12.dp),
                )
            }
        } else {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                tonalElevation = 0.dp,
                modifier = Modifier
                    .height(36.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = openDescription }
                    .clickable(role = Role.Button) { expanded = true },
            ) {
                SpaceSwitcherLabel(
                    current = current,
                    glyphSize = 22.dp,
                    modifier = Modifier.padding(start = 6.dp, end = 11.dp),
                )
            }
        }

        EditorialDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            val personal = spaces.filter { it.type == SpaceType.PERSONAL }
            val organizations = spaces.filter { it.type == SpaceType.ORGANIZATION }

            if (personal.isNotEmpty()) {
                MenuSectionTitle(stringResource(R.string.space_switcher_personal_section))
                personal.forEach { space ->
                    SpaceMenuItem(
                        space = space,
                        showMemberCount = false,
                        isSelected = space.slug == currentSlug,
                        onClick = {
                            expanded = false
                            onSwitchSpace(space.slug)
                        },
                    )
                }
            }

            MenuSectionTitle(stringResource(R.string.space_switcher_org_section))
            if (organizations.isEmpty()) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.space_switcher_no_orgs),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    },
                    onClick = {},
                    enabled = false,
                )
            } else {
                organizations.forEach { space ->
                    SpaceMenuItem(
                        space = space,
                        showMemberCount = true,
                        isSelected = space.slug == currentSlug,
                        onClick = {
                            expanded = false
                            onSwitchSpace(space.slug)
                        },
                    )
                }
            }

            if (onOpenSpaceSettings != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.space_switcher_create_org),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.AddCircleOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        expanded = false
                        onOpenSpaceSettings(SpaceSettingsTab.ORGS)
                    },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.space_switcher_open_settings),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        expanded = false
                        onOpenSpaceSettings(SpaceSettingsTab.GENERAL)
                    },
                )
            }
        }
    }
}

@Composable
private fun SpaceSwitcherLabel(current: SpaceDTO?, glyphSize: Dp, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        SpaceGlyph(space = current, size = glyphSize)
        Spacer(Modifier.width(7.dp))
        Text(
            text = current?.name ?: stringResource(R.string.space_switcher_label),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 190.dp),
        )
        Spacer(Modifier.width(2.dp))
        Icon(
            imageVector = Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}

/** 个人/组织共用的圆形标识：主色圆底压图标，与 iOS 的胶囊图标（OTTheme.ink 圆底）一致。 */
@Composable
private fun SpaceGlyph(space: SpaceDTO?, size: Dp) {
    val glyph: ImageVector = when (space?.type) {
        SpaceType.ORGANIZATION -> Icons.Filled.Group
        else -> Icons.Filled.Person
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .background(MaterialTheme.colorScheme.primary, CircleShape),
    ) {
        Icon(
            imageVector = glyph,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(size * 0.58f),
        )
    }
}

@Composable
private fun SpaceMenuItem(space: SpaceDTO, showMemberCount: Boolean, isSelected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                text = if (showMemberCount) {
                    stringResource(R.string.space_switcher_org_item, space.name, space.memberCount)
                } else {
                    space.name
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = { SpaceGlyph(space = space, size = 22.dp) },
        trailingIcon = {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = stringResource(R.string.space_switcher_current),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        onClick = onClick,
    )
}

@Composable
private fun MenuSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.tertiary,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
}

@Preview(showBackground = true)
@Composable
private fun SpaceSwitcherMenuLightPreview() {
    OurTripsTheme {
        SpaceSwitcherMenu(
            currentSlug = "org-demo",
            spaces = listOf(
                PreviewSamples.space(slug = "me-demo", name = "阿明的旅行"),
                PreviewSamples.space(slug = "org-demo", name = "家庭旅行团"),
            ),
            onSwitchSpace = {},
            floating = true,
        )
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SpaceSwitcherMenuDarkPreview() {
    OurTripsTheme {
        SpaceSwitcherMenu(
            currentSlug = "me-demo",
            spaces = listOf(PreviewSamples.space(slug = "me-demo", name = "阿明的旅行")),
            onSwitchSpace = {},
        )
    }
}
