package cn.yokumi.ourtrips.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.model.MediaDTO

/** 照片网格：1 张 4:3，2 张双列，3 张及以上 58/42 拼图并叠加 +N；加载主图并按控件尺寸降采样，支持点击打开大图灯箱。 */
@Composable
internal fun MediaGrid(media: List<MediaDTO>, modifier: Modifier = Modifier, onPhotoClick: ((Int) -> Unit)? = null) {
    if (media.isEmpty()) return
    val shape = RoundedCornerShape(12.dp)
    val density = LocalDensity.current
    val singleMaxPx = with(density) { 420.dp.roundToPx() }
    val pairMaxPx = with(density) { 260.dp.roundToPx() }
    val heroTileMaxPx = with(density) { 280.dp.roundToPx() }
    val sideTileMaxPx = with(density) { 200.dp.roundToPx() }
    when (media.size) {
        1 -> {
            AuthenticatedMediaImage(
                path = media[0].url,
                fallbackPath = media[0].thumbUrl,
                mimeTypeHint = media[0].mimeType,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                maxDecodePx = singleMaxPx,
                modifier = modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(shape)
                    .clickable(enabled = onPhotoClick != null, role = Role.Image) { onPhotoClick?.invoke(0) },
            )
        }

        2 -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = modifier
                    .fillMaxWidth()
                    .clip(shape),
            ) {
                media.take(2).forEachIndexed { index, item ->
                    AuthenticatedMediaImage(
                        path = item.url,
                        fallbackPath = item.thumbUrl,
                        mimeTypeHint = item.mimeType,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        maxDecodePx = pairMaxPx,
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(3f / 4f)
                            .clickable(enabled = onPhotoClick != null, role = Role.Image) {
                                onPhotoClick?.invoke(index)
                            },
                    )
                }
            }
        }

        else -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 2f)
                    .clip(shape),
            ) {
                AuthenticatedMediaImage(
                    path = media[0].url,
                    fallbackPath = media[0].thumbUrl,
                    mimeTypeHint = media[0].mimeType,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    maxDecodePx = heroTileMaxPx,
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxSize()
                        .clickable(enabled = onPhotoClick != null, role = Role.Image) { onPhotoClick?.invoke(0) },
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxSize(),
                ) {
                    AuthenticatedMediaImage(
                        path = media[1].url,
                        fallbackPath = media[1].thumbUrl,
                        mimeTypeHint = media[1].mimeType,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        maxDecodePx = sideTileMaxPx,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clickable(enabled = onPhotoClick != null, role = Role.Image) { onPhotoClick?.invoke(1) },
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clickable(enabled = onPhotoClick != null, role = Role.Image) { onPhotoClick?.invoke(2) },
                    ) {
                        AuthenticatedMediaImage(
                            path = media[2].url,
                            fallbackPath = media[2].thumbUrl,
                            mimeTypeHint = media[2].mimeType,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            maxDecodePx = sideTileMaxPx,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (media.size > 3) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.45f)),
                            ) {
                                Text(
                                    text = "+${media.size - 3}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
