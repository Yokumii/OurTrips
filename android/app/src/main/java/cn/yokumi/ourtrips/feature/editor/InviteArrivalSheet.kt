package cn.yokumi.ourtrips.feature.editor

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PersonAddAlt
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.deeplink.PendingInviteLink
import cn.yokumi.ourtrips.core.designsystem.EditorialPrimaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialSecondaryButton
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.model.InvitePreviewDTO
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.feature.root.InvitePreviewUiState

/** 角色的界面文案。 */
@StringRes
internal fun SpaceRole.displayNameRes(): Int = when (this) {
    SpaceRole.OWNER -> R.string.role_owner
    SpaceRole.ADMIN -> R.string.role_admin
    SpaceRole.MEMBER -> R.string.role_member
    else -> R.string.role_member
}

/**
 * "受邀加入"确认层的内容：
 * 顶部是邀请码标签，主体按 加载中 / 有效预览 / 无效链接 三态展示；
 * 预览指向已加入的空间时，主按钮变为"直接进入空间"。
 */
@Composable
internal fun InviteArrivalContent(
    invite: PendingInviteLink,
    previewState: InvitePreviewUiState,
    existingSpace: SpaceDTO?,
    onClose: () -> Unit,
    onAccept: () -> Unit,
    onEnterExisting: (SpaceDTO) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            ) {
                Icon(
                    imageVector = Icons.Filled.PersonAddAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp),
                )
            }
            val colors = OurTripsThemeDefaults.colors
            Surface(
                shape = RoundedCornerShape(50),
                color = colors.accent.copy(alpha = 0.12f),
                tonalElevation = 0.dp,
            ) {
                Text(
                    text = stringResource(R.string.invite_badge),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.accent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Text(
                text = invite.code,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        when {
            previewState.isLoading -> {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = stringResource(R.string.invite_checking),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            previewState.preview != null -> {
                ValidInviteCard(
                    preview = previewState.preview,
                    existingSpace = existingSpace,
                    isAccepting = previewState.isAccepting,
                    error = previewState.error,
                    onAccept = onAccept,
                    onEnterExisting = onEnterExisting,
                    onDismiss = onClose,
                )
            }

            else -> {
                InvalidInviteCard(
                    error = previewState.error,
                    onDismiss = onClose,
                )
            }
        }
    }
}

@Composable
private fun ValidInviteCard(
    preview: InvitePreviewDTO,
    existingSpace: SpaceDTO?,
    isAccepting: Boolean,
    error: AppMessage?,
    onAccept: () -> Unit,
    onEnterExisting: (SpaceDTO) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = preview.spaceName,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoleChip(role = preview.role)
                    if (existingSpace != null) {
                        MemberChip()
                    }
                }
            }

            Text(
                text = preview.spaceDescription.ifEmpty {
                    stringResource(R.string.invite_default_description)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                    .padding(12.dp),
            )

            error?.let { message ->
                ErrorBanner(text = message.resolve(context))
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (existingSpace != null) {
                    EditorialPrimaryButton(
                        onClick = { onEnterExisting(existingSpace) },
                        shape = RoundedCornerShape(14.dp),
                        height = 46.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.invite_enter_space),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                } else {
                    EditorialPrimaryButton(
                        onClick = onAccept,
                        enabled = !isAccepting,
                        shape = RoundedCornerShape(14.dp),
                        height = 46.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (isAccepting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.PersonAddAlt,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = if (isAccepting) {
                                stringResource(R.string.invite_accepting)
                            } else {
                                stringResource(R.string.invite_accept)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(
                        text = stringResource(R.string.invite_decline),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun InvalidInviteCard(error: AppMessage?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(30.dp),
            )
            Text(
                text = stringResource(R.string.invite_invalid_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = error?.resolve(context) ?: stringResource(R.string.invite_invalid_default),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            EditorialSecondaryButton(
                onClick = onDismiss,
                shape = CircleShape,
                height = 40.dp,
                contentPadding = PaddingValues(horizontal = 22.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.invite_dismiss_invalid),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun RoleChip(role: SpaceRole) {
    Chip(text = stringResource(R.string.invite_role, stringResource(role.displayNameRes())))
}

@Composable
private fun MemberChip() {
    val goodColor = OurTripsThemeDefaults.colors.good
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = goodColor,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = stringResource(R.string.invite_already_member),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = goodColor,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

@Composable
private fun Chip(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@Composable
private fun ErrorBanner(text: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(10.dp),
        )
    }
}

// 顶部圆形图标的描边与卡片描边统一用 MaterialTheme.colorScheme.outlineVariant。

@Preview(showBackground = true)
@Composable
private fun InviteArrivalContentValidPreview() {
    OurTripsTheme {
        InviteArrivalContent(
            invite = PendingInviteLink(code = "ABCD2345"),
            previewState = InvitePreviewUiState(
                isLoading = false,
                preview = InvitePreviewDTO("ABCD2345", SpaceRole.MEMBER, "家庭旅行团", "family-trip", ""),
            ),
            existingSpace = null,
            onClose = {},
            onAccept = {},
            onEnterExisting = {},
        )
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun InviteArrivalContentInvalidPreview() {
    OurTripsTheme {
        InviteArrivalContent(
            invite = PendingInviteLink(code = "EXPIRED"),
            previewState = InvitePreviewUiState(isLoading = false),
            existingSpace = null,
            onClose = {},
            onAccept = {},
            onEnterExisting = {},
        )
    }
}
