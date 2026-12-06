package cn.yokumi.ourtrips.feature.root

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Route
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.EditorialDropdownMenu
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.media.UserAvatar
import cn.yokumi.ourtrips.core.model.UserDTO

/**
 * 顶栏的用户菜单，对齐 iOS 的 `UserAvatarMenu`：
 * 头像优先用 QQ 邮箱对应的真实头像，否则退回「首字母 + 账号主题色」；
 * 退出登录采用语义警示红，菜单容器使用暖纸圆角与 1dp 细描边。
 */
@Composable
internal fun UserAvatarMenu(
    user: UserDTO,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
    floating: Boolean = false,
    isActiveSpaceReady: Boolean = true,
    onOpenTripEditor: (() -> Unit)? = null,
    onOpenBillEditor: (() -> Unit)? = null,
    onOpenSpaceSettings: (() -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = OurTripsThemeDefaults.colors

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        AvatarBadge(
            name = user.name,
            email = user.email,
            avatarColorHex = user.avatarColor,
            floating = floating,
            onClick = { expanded = true },
        )

        EditorialDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.user_menu_account, user.name, user.email),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                onClick = {},
                enabled = false,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            if (onOpenTripEditor != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.user_menu_new_trip),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Route,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    enabled = isActiveSpaceReady,
                    onClick = {
                        expanded = false
                        onOpenTripEditor()
                    },
                )
            }
            if (onOpenBillEditor != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.user_menu_add_bill),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    enabled = isActiveSpaceReady,
                    onClick = {
                        expanded = false
                        onOpenBillEditor()
                    },
                )
            }
            if (onOpenSpaceSettings != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.user_menu_space_settings),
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
                        onOpenSpaceSettings()
                    },
                )
            }
            if (onOpenTripEditor != null || onOpenBillEditor != null || onOpenSpaceSettings != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            }
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.main_sign_out),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.danger,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Logout,
                        contentDescription = null,
                        tint = colors.danger,
                        modifier = Modifier.size(18.dp),
                    )
                },
                onClick = {
                    expanded = false
                    onLogout()
                },
            )
        }
    }
}

/** 圆形头像徽章：外层环绕细描边与轻阴影（地图悬浮态对齐 iOS 38pt 圆形玻璃徽章）。 */
@Composable
private fun AvatarBadge(name: String, email: String, avatarColorHex: String, floating: Boolean, onClick: () -> Unit) {
    val openDescription = stringResource(R.string.user_menu_open)
    val badgeSize = if (floating) 38.dp else 36.dp
    val colors = OurTripsThemeDefaults.colors

    Surface(
        shape = CircleShape,
        color = colors.glass,
        border = BorderStroke(1.5.dp, if (floating) colors.glassBorder else MaterialTheme.colorScheme.outline),
        shadowElevation = if (floating) 8.dp else 0.dp,
        tonalElevation = 0.dp,
        modifier = Modifier
            .size(badgeSize)
            .clip(CircleShape)
            .semantics { contentDescription = openDescription }
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            UserAvatar(
                name = name,
                email = email,
                avatarColorHex = avatarColorHex,
                size = badgeSize - 3.dp,
                textStyle = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun UserAvatarMenuLightPreview() {
    OurTripsTheme {
        UserAvatarMenu(user = PreviewSamples.user(), onLogout = {}, floating = true)
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun UserAvatarMenuDarkPreview() {
    OurTripsTheme {
        UserAvatarMenu(user = PreviewSamples.user(), onLogout = {})
    }
}
