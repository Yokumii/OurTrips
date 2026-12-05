package cn.yokumi.ourtrips.feature.review

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.feature.map.tripColor
import java.text.NumberFormat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val TripCoverFallbackDark = Color(0xFF1E1D1A)
private val TripCoverPlaceholder = Color(0xFF2A2925)

/**
 * 旅程轨迹卡片网格（对齐 iOS `tripRouteCardsSection`）：
 * 单段旅程全宽 16:9，多段旅程 2 列 4:3；封面底图叠深色渐层与居中白色路线剪影，
 * 点击直接推入旅程详情页。
 */
@Composable
internal fun ReviewTripCardsSection(
    tripCards: List<ReviewTripCardData>,
    totalTripDays: Int,
    availableYears: List<Int>,
    onOpenTrip: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tripCards.isEmpty()) return
    val singleTrip = tripCards.size == 1

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier.fillMaxWidth()) {
        EditorialSectionHeader(
            title = stringResource(R.string.review_section_trips),
            leads = listOf(
                tripCards.size.toString() to stringResource(R.string.review_unit_trip_times),
                totalTripDays.toString() to stringResource(R.string.review_unit_days_on_road),
            ),
        )

        if (singleTrip) {
            TripRouteCoverCard(
                card = tripCards.first(),
                availableYears = availableYears,
                singleTrip = true,
                onClick = { onOpenTrip(tripCards.first().trip.id) },
            )
        } else {
            val pairs = tripCards.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                for (pair in pairs) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        for (card in pair) {
                            TripRouteCoverCard(
                                card = card,
                                availableYears = availableYears,
                                singleTrip = false,
                                onClick = { onOpenTrip(card.trip.id) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TripRouteCoverCard(
    card: ReviewTripCardData,
    availableYears: List<Int>,
    singleTrip: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val trip = card.trip
    val tint = remember(trip, availableYears) { tripColor(trip, availableYears) }
    val shape = RoundedCornerShape(16.dp)
    val locale = LocalLocale.current.platformLocale
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val coverColorFilter = remember {
        val satMatrix = ColorMatrix().apply { setToSaturation(1.08f) }
        val dimMatrix = ColorMatrix(
            floatArrayOf(
                0.86f, 0f, 0f, 0f, 0f,
                0f, 0.86f, 0f, 0f, 0f,
                0f, 0f, 0.86f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        satMatrix.timesAssign(dimMatrix)
        ColorFilter.colorMatrix(satMatrix)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(if (singleTrip) 16f / 9f else 4f / 3f)
            .clip(shape)
            .border(0.75.dp, Color.White.copy(alpha = 0.12f), shape)
            .testTag("review.tripCard.${trip.id}")
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        if (card.cover != null) {
            AuthenticatedMediaImage(
                path = card.cover.thumbUrl,
                mimeTypeHint = card.cover.mimeType,
                contentScale = ContentScale.Crop,
                placeholderColor = TripCoverPlaceholder,
                colorFilter = coverColorFilter,
                showsPlaceholderChrome = false,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(tint.copy(alpha = 0.75f), TripCoverFallbackDark),
                        ),
                    ),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.28f),
                            Color.Black.copy(alpha = 0.08f),
                            Color.Black.copy(alpha = 0.74f),
                        ),
                    ),
                ),
        )

        if (card.routeGlyphLines.isNotEmpty()) {
            TripRouteGlyph(
                lines = card.routeGlyphLines,
                strokeColor = Color.White.copy(alpha = 0.95f),
                lineWidth = 2.3.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = if (singleTrip) 72.dp else 24.dp,
                        end = if (singleTrip) 72.dp else 24.dp,
                        top = 22.dp,
                        bottom = 42.dp,
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
        ) {
            Text(
                text = card.shortDateLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = Color.White.copy(alpha = 0.9f),
                maxLines = 1,
            )

            Spacer(Modifier.weight(1f))

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = trip.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val metaText = if (trip.totalKm > 0.0) {
                    stringResource(
                        R.string.review_trip_meta_days_km,
                        trip.dayCount,
                        numberFormat.format(trip.totalKm.roundToInt()),
                    )
                } else {
                    stringResource(R.string.review_trip_meta_days, trip.dayCount)
                }
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 旅程封面卡片中央漂浮的白色路线剪影。 */
@Composable
internal fun TripRouteGlyph(
    lines: List<List<LatLng>>,
    strokeColor: Color,
    lineWidth: Dp = 2.2.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val flat = lines.flatten()
        if (flat.size < 2 || size.width <= 1f || size.height <= 1f) return@Canvas

        var minLng = Double.POSITIVE_INFINITY
        var maxLng = Double.NEGATIVE_INFINITY
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        for (pt in flat) {
            minLng = min(minLng, pt.longitude)
            maxLng = max(maxLng, pt.longitude)
            minLat = min(minLat, pt.latitude)
            maxLat = max(maxLat, pt.latitude)
        }

        val cosLat = max(0.3, cos(((minLat + maxLat) / 2.0) * PI / 180.0))
        val spanX = max((maxLng - minLng) * cosLat, 0.05)
        val spanY = max(maxLat - minLat, 0.05)
        val pad = 6.dp.toPx()
        val usableW = max(1.0, size.width.toDouble() - pad * 2.0)
        val usableH = max(1.0, size.height.toDouble() - pad * 2.0)
        val scale = min(usableW / spanX, usableH / spanY)
        val ox = (size.width.toDouble() - spanX * scale) / 2.0
        val oy = (size.height.toDouble() - spanY * scale) / 2.0

        val mainStroke = Stroke(width = lineWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val shadowStroke = Stroke(width = (lineWidth + 1.2.dp).toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val shadowOffsetY = 1.dp.toPx()

        for (line in lines) {
            if (line.size < 2) continue
            val path = Path()
            path.moveTo(
                x = (ox + (line[0].longitude - minLng) * cosLat * scale).toFloat(),
                y = (oy + (maxLat - line[0].latitude) * scale).toFloat(),
            )
            for (pt in line.drop(1)) {
                path.lineTo(
                    x = (ox + (pt.longitude - minLng) * cosLat * scale).toFloat(),
                    y = (oy + (maxLat - pt.latitude) * scale).toFloat(),
                )
            }
            translate(left = 0f, top = shadowOffsetY) {
                drawPath(path = path, color = Color.Black.copy(alpha = 0.42f), style = shadowStroke)
            }
            drawPath(path = path, color = strokeColor, style = mainStroke)
        }
    }
}
