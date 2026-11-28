package cn.yokumi.ourtrips.feature.root

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.designsystem.parseHexColor
import cn.yokumi.ourtrips.core.model.UserDTO

/**
 * 顶栏的用户菜单，对齐 iOS 的 UserAvatarMenu：
 * 头像现阶段用"首字母 + 账号主题色"圆形（认证图片加载随 core/media 迁移后接入），
 * 菜单包括账号信息与退出登录。
 * iOS 菜单里的"创建新旅程/记一笔花销/空间与账号设置"随对应功能迁移后再加入。
 */
@Composable
internal fun UserAvatarMenu(
    user: UserDTO,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        AvatarBadge(
            name = user.name,
            avatarColorHex = user.avatarColor,
            onClick = { expanded = true },
        )

        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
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
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.main_sign_out)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Logout,
                        contentDescription = null,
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

/** 圆形头像徽章：账号主题色圆底压首字母；名字为空时显示问号。 */
@Composable
private fun AvatarBadge(
    name: String,
    avatarColorHex: String,
    onClick: () -> Unit,
) {
    val initial = name.trim().take(1).uppercase()
    val background = parseHexColor(
        raw = avatarColorHex,
        fallback = MaterialTheme.colorScheme.primary,
    )
    val openDescription = stringResource(R.string.user_menu_open)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .padding(6.dp)
            .clickable(onClick = onClick)
            .size(34.dp)
            .background(background, CircleShape)
            .semantics { contentDescription = openDescription },
    ) {
        Text(
            text = initial.ifEmpty { "?" },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UserAvatarMenuLightPreview() {
    OurTripsTheme {
        UserAvatarMenu(user = PreviewSamples.user(), onLogout = {})
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun UserAvatarMenuDarkPreview() {
    OurTripsTheme {
        UserAvatarMenu(user = PreviewSamples.user(), onLogout = {})
    }
}
