package cn.yokumi.ourtrips.core.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
import cn.yokumi.ourtrips.core.text.CurrencyText

/** 时刻附带的消费评价、明细与金额胶囊组，按容器宽度自动换行。 */
@Composable
internal fun CostChips(cost: CostInfo, modifier: Modifier = Modifier) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier,
    ) {
        val semanticColors = OurTripsThemeDefaults.colors
        cost.verdict?.let { verdict ->
            val color = when (verdict) {
                CostVerdict.GOOD -> semanticColors.good
                CostVerdict.OK -> semanticColors.warn
                CostVerdict.BAD -> semanticColors.danger
            }
            Text(
                text = stringResource(verdictLabelRes(cost.kind, verdict)),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = color,
                maxLines = 1,
                modifier = Modifier
                    .background(color.copy(alpha = 0.15f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }

        if (cost.items.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Icon(
                        imageVector = if (cost.kind == CostKind.FOOD) {
                            Icons.Outlined.Restaurant
                        } else {
                            Icons.Outlined.LocalOffer
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = cost.items.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        cost.amount?.takeIf { it > 0 }?.let { amount ->
            val formatted = CurrencyText.formatCurrency(amount, cost.currency)
            val people = cost.people ?: 1
            val label = if (people > 1) {
                stringResource(R.string.cost_amount_per_people, formatted, people)
            } else {
                formatted
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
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
