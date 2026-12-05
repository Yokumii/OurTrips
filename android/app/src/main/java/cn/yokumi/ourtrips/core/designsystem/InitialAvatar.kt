package cn.yokumi.ourtrips.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 首字母圆形头像：解析账号主题色作为圆底，居中渲染白色首字母（空名字回退 "?"），可选描边环对齐 iOS AuthorAvatarView。 */
@Composable
fun InitialAvatar(
    name: String,
    hexColor: String,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    textStyle: TextStyle = MaterialTheme.typography.labelSmall,
    fontWeight: FontWeight? = null,
    showBorder: Boolean = true,
) {
    val background = parseHexColor(raw = hexColor, fallback = MaterialTheme.colorScheme.primary)
    val initial = name.trim().take(1).uppercase().ifEmpty { "?" }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .background(background, CircleShape)
            .then(
                if (showBorder) {
                    Modifier.border(1.dp, Color.White.copy(alpha = 0.65f), CircleShape)
                } else {
                    Modifier
                },
            ),
    ) {
        Text(
            text = initial,
            style = textStyle,
            fontWeight = fontWeight,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
    }
}
