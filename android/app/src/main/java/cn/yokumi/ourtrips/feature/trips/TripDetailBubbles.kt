package cn.yokumi.ourtrips.feature.trips

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.parseHexColor
import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.text.CurrencyText
import cn.yokumi.ourtrips.core.text.DateText

/** 按日分组的时间胶囊。 */
@Composable
internal fun DayCapsule(dateKey: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.weight(1f))
        Text(
            text = stringResource(
                R.string.trips_detail_day,
                DateText.formatDate(dateKey),
                DateText.weekday(dateKey),
            ),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .background(
                    MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(50),
                )
                .padding(horizontal = 12.dp, vertical = 5.dp),
        )
        Spacer(Modifier.weight(1f))
    }
}

/** 靠右展示的时刻聊天气泡。 */
@Composable
internal fun MomentBubble(
    moment: MomentDTO,
    place: PlaceDTO?,
    isOrganization: Boolean,
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.width(30.dp))
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomEnd = 5.dp,
                bottomStart = 18.dp,
            ),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isOrganization) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(top = 10.dp),
                    ) {
                        AuthorDot(name = moment.authorName, hexColor = moment.authorAvatarColor)
                        Text(
                            text = moment.authorName,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = DateText.formatTimeHm(moment.occurredAt),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (moment.media.isNotEmpty()) {
                    MediaGrid(
                        media = moment.media,
                        modifier = Modifier.padding(horizontal = if (isOrganization) 8.dp else 0.dp),
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 10.dp),
                ) {
                    if (moment.kind == MomentKind.CHECKIN && moment.text.isEmpty() && place != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Place,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(R.string.trips_detail_checkin, place.name),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    if (moment.text.isNotEmpty()) {
                        Text(text = moment.text, style = MaterialTheme.typography.bodyMedium)
                    }

                    moment.cost?.let { cost ->
                        CostChips(cost = cost)
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        place?.let {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Place,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = it.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (!isOrganization) {
                            Text(
                                text = DateText.formatTimeHm(moment.occurredAt),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 靠左展示的描边账单气泡。 */
@Composable
internal fun BillBubble(bill: BillDTO) {
    val amountText = if (bill.kind == BillKind.REFUND) {
        stringResource(R.string.trips_detail_refund, CurrencyText.formatCurrency(bill.amount, bill.currency))
    } else {
        CurrencyText.formatCurrency(bill.amount, bill.currency)
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomEnd = 16.dp,
                bottomStart = 5.dp,
            ),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.weight(1f),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = amountText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (bill.kind == BillKind.REFUND) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = DateText.formatTimeHm(bill.occurredAt),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (bill.note.isNotEmpty()) {
                    Text(
                        text = bill.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = bill.authorName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(30.dp))
    }
}

@Composable
private fun AuthorDot(name: String, hexColor: String) {
    val background = parseHexColor(raw = hexColor, fallback = MaterialTheme.colorScheme.primary)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(18.dp)
            .background(background, CircleShape),
    ) {
        Text(
            text = name.trim().take(1).uppercase().ifEmpty { "?" },
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
        )
    }
}

@Composable
private fun CostChips(cost: CostInfo) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        cost.verdict?.let { verdict ->
            val color = when (verdict) {
                CostVerdict.GOOD -> MaterialTheme.colorScheme.tertiary
                CostVerdict.OK -> Color(0xFFD97706)
                CostVerdict.BAD -> MaterialTheme.colorScheme.error
            }
            Text(
                text = stringResource(verdictLabelRes(cost.kind, verdict)),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = color,
                modifier = Modifier
                    .background(color.copy(alpha = 0.15f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }

        if (cost.items.isNotEmpty()) {
            Text(
                text = cost.items.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }

        cost.amount?.takeIf { it > 0 }?.let { amount ->
            Text(
                text = CurrencyText.formatCurrency(amount, cost.currency),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@StringRes
private fun verdictLabelRes(kind: CostKind, verdict: CostVerdict): Int = when (kind) {
    CostKind.FOOD -> when (verdict) {
        CostVerdict.GOOD -> R.string.verdict_food_good
        CostVerdict.OK -> R.string.verdict_food_ok
        CostVerdict.BAD -> R.string.verdict_food_bad
    }

    CostKind.GENERAL -> when (verdict) {
        CostVerdict.GOOD -> R.string.verdict_general_good
        CostVerdict.OK -> R.string.verdict_general_ok
        CostVerdict.BAD -> R.string.verdict_general_bad
    }
}
