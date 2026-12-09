package cn.yokumi.ourtrips.feature.trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.InitialAvatar
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.text.CurrencyText
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.core.ui.CostChips
import cn.yokumi.ourtrips.core.ui.MediaGrid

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

/** 靠右展示的时刻聊天气泡；有权限时支持编辑与二次确认删除。 */
@Composable
internal fun MomentBubble(
    moment: MomentDTO,
    place: PlaceDTO?,
    isOrganization: Boolean,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit = { _, _ -> },
    canModify: Boolean = false,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onPlayFromHere: (() -> Unit)? = null,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.width(30.dp))
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomEnd = 5.dp,
                bottomStart = 18.dp,
            ),
            color = OurTripsThemeDefaults.colors.bubbleFill,
            tonalElevation = 0.dp,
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
                        InitialAvatar(
                            name = moment.authorName,
                            hexColor = moment.authorAvatarColor,
                            size = 18.dp,
                        )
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
                        onPhotoClick = { index -> onOpenLightbox(moment.media, index) },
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
                        Spacer(Modifier.weight(1f))
                        if (onPlayFromHere != null) {
                            IconButton(onClick = onPlayFromHere, modifier = Modifier.size(26.dp)) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(R.string.playback_play_from_here),
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        if (canModify && onEdit != null) {
                            IconButton(onClick = onEdit, modifier = Modifier.size(26.dp)) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = stringResource(R.string.moment_edit_action),
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                        if (canModify && onDelete != null) {
                            IconButton(onClick = { confirmDelete = true }, modifier = Modifier.size(26.dp)) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = stringResource(R.string.moment_delete_action),
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(text = stringResource(R.string.moment_delete_confirm_title)) },
            text = { Text(text = stringResource(R.string.moment_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.bill_delete_confirm),
                        color = OurTripsThemeDefaults.colors.danger,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(text = stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

/** 靠左展示的描边账单气泡；有权限时支持二次确认删除。 */
@Composable
internal fun BillBubble(bill: BillDTO, canDelete: Boolean = false, onDelete: (() -> Unit)? = null) {
    var confirmDelete by remember { mutableStateOf(false) }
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
                            OurTripsThemeDefaults.colors.good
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
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = bill.authorName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (canDelete && onDelete != null) {
                        IconButton(
                            onClick = { confirmDelete = true },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = stringResource(R.string.bill_delete_action),
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(30.dp))
    }

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(text = stringResource(R.string.bill_delete_confirm_title)) },
            text = { Text(text = stringResource(R.string.bill_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.bill_delete_confirm),
                        color = OurTripsThemeDefaults.colors.danger,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(text = stringResource(R.string.common_cancel))
                }
            },
        )
    }
}
