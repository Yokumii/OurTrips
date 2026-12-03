package cn.yokumi.ourtrips.core.media

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * 在组合中访问 Hilt 单例（媒体与头像加载器）。
 * 加载器不属于任何导航条目，直接从应用级组件获取，整个应用共享同一套缓存。
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface MediaLoadersEntryPoint {
    fun authenticatedMediaLoader(): AuthenticatedMediaLoader

    fun avatarMediaLoader(): AvatarMediaLoader
}

@Composable
fun rememberAuthenticatedMediaLoader(): AuthenticatedMediaLoader {
    val context = LocalContext.current
    return remember(context) {
        EntryPointAccessors.fromApplication(context.applicationContext, MediaLoadersEntryPoint::class.java)
            .authenticatedMediaLoader()
    }
}

@Composable
fun rememberAvatarMediaLoader(): AvatarMediaLoader {
    val context = LocalContext.current
    return remember(context) {
        EntryPointAccessors.fromApplication(context.applicationContext, MediaLoadersEntryPoint::class.java)
            .avatarMediaLoader()
    }
}

/**
 * 带认证的媒体图：
 * 占位色打底，加载中显示进度条，失败显示破损图图标；
 * 位图直接渲染，SVG 先按屏幕密度解码为位图再渲染。
 */
@Composable
fun AuthenticatedMediaImage(
    path: String,
    mimeTypeHint: String? = null,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    placeholderColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    val loader = rememberAuthenticatedMediaLoader()
    var payload by remember(path) { mutableStateOf<MediaPayload?>(null) }
    var failed by remember(path) { mutableStateOf(false) }

    LaunchedEffect(path) {
        failed = false
        payload = loader.load(path = path, mimeTypeHint = mimeTypeHint)
        if (payload == null) failed = true
    }

    val density = LocalDensity.current.density
    Box(
        modifier = modifier.background(placeholderColor),
        contentAlignment = Alignment.Center,
    ) {
        when (val result = payload) {
            is MediaPayload.Image -> MediaImage(
                bitmap = result.bitmap,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.matchParentSize(),
            )

            is MediaPayload.Svg -> decodeSvgBitmap(markup = result.markup, density = density)?.let { bitmap ->
                MediaImage(
                    bitmap = bitmap,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    modifier = Modifier.matchParentSize(),
                )
            }

            null -> if (failed) {
                Icon(
                    imageVector = Icons.Outlined.BrokenImage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MediaImage(
    bitmap: ImageBitmap,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
) {
    Image(
        bitmap = bitmap,
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun AuthenticatedMediaImageLoadingPreview() {
    OurTripsTheme {
        // 预览环境无法访问 Hilt 宿主与真实媒体，展示占位加载态的样式。
        Box(
            modifier = Modifier
                .size(160.dp, 96.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AuthenticatedMediaImageFailurePreview() {
    OurTripsTheme {
        Box(
            modifier = Modifier
                .size(160.dp, 96.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.BrokenImage,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
