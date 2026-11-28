package cn.yokumi.ourtrips.feature.root

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceType

/**
 * 顶栏的空间切换菜单，对齐 iOS 的 SpaceSwitcherMenu：
 * 触发区是当前空间胶囊（图标 + 名称 + 下拉箭头），菜单分"个人空间"与"组织空间"两组，
 * 当前空间打勾；组织为空时给出提示。
 * iOS 菜单里的"新建组织空间/空间设置"两项随空间设置功能迁移后再加入。
 */
@Composable
internal fun SpaceSwitcherMenu(
    currentSlug: String?,
    spaces: List<SpaceDTO>,
    onSwitchSpace: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val openDescription = stringResource(R.string.space_switcher_open)

    Box(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clickable { expanded = true }
                .semantics { contentDescription = openDescription }
                .padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            val current = spaces.firstOrNull { it.slug == currentSlug }
            SpaceGlyph(space = current, size = 22.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                text = current?.name ?: stringResource(R.string.space_switcher_label),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 200.dp),
            )
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }

        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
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
                    text = { Text(stringResource(R.string.space_switcher_no_orgs)) },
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
        }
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
            modifier = Modifier.size(size * 0.62f),
        )
    }
}

@Composable
private fun SpaceMenuItem(
    space: SpaceDTO,
    showMemberCount: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Text(
                text = if (showMemberCount) {
                    stringResource(R.string.space_switcher_org_item, space.name, space.memberCount)
                } else {
                    space.name
                },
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
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
    HorizontalDivider()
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
