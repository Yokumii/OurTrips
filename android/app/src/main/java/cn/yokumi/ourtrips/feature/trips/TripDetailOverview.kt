package cn.yokumi.ourtrips.feature.trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.spending.SpendingTotal
import cn.yokumi.ourtrips.core.text.CurrencyText

/** 照片网格：1 张 4:3，2 张双列，3 张及以上 58/42 拼图并叠加 +N（对齐 iOS MomentPhotoGrid）。 */
@Composable
internal fun MediaGrid(media: List<MediaDTO>, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    when (media.size) {
        1 -> {
            AuthenticatedMediaImage(
                path = media[0].thumbUrl,
                mimeTypeHint = media[0].mimeType,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(shape),
            )
        }

        2 -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = modifier
                    .fillMaxWidth()
                    .clip(shape),
            ) {
                for (item in media.take(2)) {
                    AuthenticatedMediaImage(
                        path = item.thumbUrl,
                        mimeTypeHint = item.mimeType,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(3f / 4f),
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
                    path = media[0].thumbUrl,
                    mimeTypeHint = media[0].mimeType,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxSize(),
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxSize(),
                ) {
                    AuthenticatedMediaImage(
                        path = media[1].thumbUrl,
                        mimeTypeHint = media[1].mimeType,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        AuthenticatedMediaImage(
                            path = media[2].thumbUrl,
                            mimeTypeHint = media[2].mimeType,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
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

/** 指标条：天数(+地点)、时刻(+照片)、里程(+驾车)、花销（按需出现）。 */
@Composable
internal fun MetricsGrid(trip: TripDTO, momentsCount: Int, spending: List<SpendingTotal>) {
    val items = buildList {
        add(
            Triple(
                trip.dayCount.toString(),
                stringResource(R.string.trips_unit_days),
                stringResource(R.string.trips_metric_places, trip.placeIds.size),
            ),
        )
        add(
            Triple(
                momentsCount.toString(),
                stringResource(R.string.trips_unit_moments),
                stringResource(R.string.trips_metric_photos, trip.photoCount),
            ),
        )
        if (trip.totalKm > 0) {
            add(
                Triple(
                    trip.totalKm.toInt().toString(),
                    "km",
                    if (trip.drivingKm > 0) {
                        stringResource(R.string.trips_metric_driving, trip.drivingKm.toInt())
                    } else {
                        stringResource(R.string.trips_metric_total_km)
                    },
                ),
            )
        }
        spending.firstOrNull { it.total > 0 }?.let { spend ->
            add(
                Triple(
                    CurrencyText.formatCurrency(spend.total, spend.currency),
                    "",
                    if (spending.size > 1) {
                        stringResource(R.string.trips_metric_currencies, spending.size)
                    } else {
                        stringResource(R.string.trips_metric_spend)
                    },
                ),
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(15.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(modifier = Modifier.padding(vertical = 10.dp)) {
            items.forEachIndexed { index, (value, unit, note) ->
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = value,
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        if (unit.isNotEmpty()) {
                            Text(
                                text = unit,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (index < items.size - 1) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant),
                    )
                }
            }
        }
    }
}
