package cn.yokumi.ourtrips.feature.review

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.InitialAvatar
import cn.yokumi.ourtrips.core.designsystem.parseHexColor
import cn.yokumi.ourtrips.core.media.rememberAvatarMediaLoader
import cn.yokumi.ourtrips.core.text.CurrencyText

/**
 * 组织空间「同行贡献」成员占比条与多币种花销榜（对齐 iOS `memberContributionsSection`）。
 */
@Composable
internal fun ReviewContributionsSection(rows: List<ReviewMemberContribution>, modifier: Modifier = Modifier) {
    if (rows.isEmpty()) return

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("review.contributions"),
    ) {
        EditorialSectionHeader(
            title = stringResource(R.string.review_section_contributions),
            detail = stringResource(R.string.review_contributions_members, rows.size),
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(15.dp),
            ) {
                for (row in rows) {
                    val member = row.member
                    val barColor = parseHexColor(
                        raw = member.avatarColor,
                        fallback = MaterialTheme.colorScheme.onSurface,
                    ).copy(alpha = 0.85f)

                    Column(
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            MemberAvatar(
                                name = member.name,
                                email = member.email,
                                avatarColorHex = member.avatarColor,
                                size = 32.dp,
                            )

                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = member.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.review_contributions_row_meta,
                                        row.moments,
                                        row.photos,
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            if (row.spendingTotals.isNotEmpty()) {
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    for (entry in row.spendingTotals) {
                                        Text(
                                            text = CurrencyText.formatCurrency(entry.total, entry.currency),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }

                        BoxWithConstraints(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                        ) {
                            val barWidth = (maxWidth * row.share).coerceAtLeast(12.dp)
                            Box(
                                modifier = Modifier
                                    .width(barWidth)
                                    .height(6.dp)
                                    .background(barColor, CircleShape),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemberAvatar(name: String, email: String, avatarColorHex: String, size: Dp) {
    if (LocalInspectionMode.current) {
        InitialAvatar(
            name = name,
            hexColor = avatarColorHex,
            size = size,
            textStyle = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
        )
        return
    }
    val avatarLoader = rememberAvatarMediaLoader()
    var avatar by remember(email) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(email) {
        avatar = avatarLoader.load(email = email)
    }

    val bitmap = avatar
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape),
        )
    } else {
        InitialAvatar(
            name = name,
            hexColor = avatarColorHex,
            size = size,
            textStyle = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}
