package cn.yokumi.ourtrips.feature.trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.spending.SpendingTotal
import cn.yokumi.ourtrips.core.text.CurrencyText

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
