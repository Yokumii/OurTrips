package cn.yokumi.ourtrips.core.media

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import cn.yokumi.ourtrips.core.designsystem.InitialAvatar

/**
 * 共享圆形用户头像：优先异步加载 QQ 邮箱对应的真实头像，
 * 预览模式、非 QQ 邮箱或加载失败时平滑回退为「首字母 + 账号主题色」徽章。
 */
@Composable
fun UserAvatar(
    name: String,
    email: String,
    avatarColorHex: String,
    size: Dp,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.labelMedium,
    fontWeight: FontWeight = FontWeight.Bold,
) {
    val bitmap = if (LocalInspectionMode.current) {
        null
    } else {
        val avatarLoader = rememberAvatarMediaLoader()
        var loaded by remember(email) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(email) {
            loaded = avatarLoader.load(email = email)
        }
        loaded
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(CircleShape),
        )
    } else {
        InitialAvatar(
            name = name,
            hexColor = avatarColorHex,
            size = size,
            textStyle = textStyle,
            fontWeight = fontWeight,
            modifier = modifier,
        )
    }
}
