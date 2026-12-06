package cn.yokumi.ourtrips.feature.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.config.ServerConfig
import cn.yokumi.ourtrips.core.deeplink.DeepLinkParser
import cn.yokumi.ourtrips.core.designsystem.EditorialLabeledTextField
import cn.yokumi.ourtrips.core.designsystem.EditorialPrimaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialSecondaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialSegmentedControl
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.media.UserAvatar
import cn.yokumi.ourtrips.core.model.PatchField
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceInviteDTO
import cn.yokumi.ourtrips.core.model.SpaceMemberDTO
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.core.model.UserDTO

/**
 * 空间与设置底部抽屉（对齐 iOS `SpaceSettingsSheet`）：
 * 支持当前空间信息与 Mapbox Token 编辑、成员管理、组织邀请码生成/分享/复制/撤销、
 * 新建组织空间、输入邀请码加入组织、导入演示旅程与退出登录。
 */
@Composable
internal fun SpaceSettingsSheetContent(
    state: SpaceSettingsUiState,
    currentSpace: SpaceDTO?,
    members: List<SpaceMemberDTO>,
    currentUser: UserDTO?,
    actions: SpaceSettingsActions,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = OurTripsThemeDefaults.colors
    val spaceKey = currentSpace?.slug.orEmpty()

    var spaceName by rememberSaveable(spaceKey, currentSpace?.name) {
        mutableStateOf(currentSpace?.name.orEmpty())
    }
    var spaceDesc by rememberSaveable(spaceKey, currentSpace?.description) {
        mutableStateOf(currentSpace?.description.orEmpty())
    }
    var mapboxToken by rememberSaveable(spaceKey, currentSpace?.mapboxToken) {
        mutableStateOf(currentSpace?.mapboxToken.orEmpty())
    }
    var mapboxTokenDirty by rememberSaveable(spaceKey, currentSpace?.mapboxToken) {
        mutableStateOf(false)
    }

    var newInviteRole by rememberSaveable { mutableStateOf("member") }
    var newInviteDays by rememberSaveable { mutableStateOf("7") }
    var newInviteMaxUses by rememberSaveable { mutableStateOf("") }
    var localError by remember(state.selectedTab) { mutableStateOf<String?>(null) }

    var newOrgName by rememberSaveable { mutableStateOf("") }
    var newOrgDesc by rememberSaveable { mutableStateOf("") }
    var joinCode by rememberSaveable { mutableStateOf("") }

    var pendingRemoveMember by remember { mutableStateOf<SpaceMemberDTO?>(null) }

    val invalidDaysMsg = stringResource(R.string.space_settings_invite_invalid_days)
    val invalidMaxUsesMsg = stringResource(R.string.space_settings_invite_invalid_max_uses)
    val displayError = localError ?: state.error?.resolve(context)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .testTag("spaceSettings.sheet"),
    ) {
        // 顶栏标题 + 完成按钮
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.space_settings_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = actions.onDismiss) {
                Text(
                    text = stringResource(R.string.map_settings_done),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        EditorialSegmentedControl(
            options = listOf(
                SpaceSettingsTab.GENERAL to stringResource(R.string.space_settings_tab_general),
                SpaceSettingsTab.MEMBERS to stringResource(R.string.space_settings_tab_members),
                SpaceSettingsTab.ORGS to stringResource(R.string.space_settings_tab_orgs),
            ),
            selected = state.selectedTab,
            onSelect = actions.onSelectTab,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 8.dp),
        )

        LazyColumn(
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (displayError != null) {
                item(key = "settings-error") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = displayError,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.danger,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            state.feedback?.let { msg ->
                item(key = "settings-feedback") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.goodFill.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, colors.good.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = msg.resolve(context),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.good,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            when (state.selectedTab) {
                SpaceSettingsTab.GENERAL -> {
                    if (currentSpace != null) {
                        item(key = "general-space") {
                            SettingsSectionCard(
                                title = stringResource(R.string.space_settings_current_section, currentSpace.name),
                            ) {
                                if (currentSpace.isAdmin) {
                                    EditorialLabeledTextField(
                                        label = stringResource(R.string.space_settings_name_label),
                                        value = spaceName,
                                        onValueChange = { spaceName = it },
                                        placeholder = stringResource(R.string.space_settings_name_placeholder),
                                        enabled = !state.isSavingGeneral,
                                    )
                                    EditorialLabeledTextField(
                                        label = stringResource(R.string.space_settings_desc_label),
                                        value = spaceDesc,
                                        onValueChange = { spaceDesc = it },
                                        placeholder = stringResource(R.string.space_settings_desc_placeholder),
                                        enabled = !state.isSavingGeneral,
                                    )
                                    EditorialLabeledTextField(
                                        label = stringResource(R.string.space_settings_mapbox_label),
                                        value = mapboxToken,
                                        onValueChange = {
                                            mapboxToken = it
                                            mapboxTokenDirty = true
                                        },
                                        placeholder = stringResource(R.string.space_settings_mapbox_placeholder),
                                        enabled = !state.isSavingGeneral,
                                    )
                                    EditorialPrimaryButton(
                                        onClick = {
                                            val tokenPatch = if (!mapboxTokenDirty) {
                                                PatchField.Unchanged
                                            } else {
                                                val cleaned = mapboxToken.trim()
                                                if (cleaned.isEmpty()) PatchField.Clear else PatchField.Value(cleaned)
                                            }
                                            actions.onSaveGeneral(spaceName, spaceDesc, tokenPatch)
                                        },
                                        enabled = !state.isSavingGeneral && spaceName.trim().isNotEmpty(),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("spaceSettings.saveGeneral"),
                                    ) {
                                        Text(
                                            text = if (state.isSavingGeneral) {
                                                stringResource(R.string.space_settings_saving)
                                            } else {
                                                stringResource(R.string.space_settings_save)
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                } else {
                                    SettingsKeyValueRow(
                                        label = stringResource(R.string.space_settings_type_label),
                                        value = if (currentSpace.isOrganization) {
                                            stringResource(R.string.space_settings_type_org)
                                        } else {
                                            stringResource(R.string.space_settings_type_personal)
                                        },
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    SettingsKeyValueRow(
                                        label = stringResource(R.string.space_settings_role_label),
                                        value = spaceRoleLabel(currentSpace.role),
                                    )
                                    if (currentSpace.description.isNotEmpty()) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        Text(
                                            text = currentSpace.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "general-demo") {
                            SettingsSectionCard(title = stringResource(R.string.space_settings_demo_section)) {
                                EditorialSecondaryButton(
                                    onClick = actions.onSeedDemo,
                                    enabled = !state.isSeedingDemo,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("spaceSettings.seedDemo"),
                                ) {
                                    if (state.isSeedingDemo) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.AutoAwesome,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = if (state.isSeedingDemo) {
                                            stringResource(R.string.space_settings_seeding_demo)
                                        } else {
                                            stringResource(R.string.space_settings_seed_demo)
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }

                SpaceSettingsTab.MEMBERS -> {
                    if (members.isNotEmpty()) {
                        item(key = "members-list") {
                            SettingsSectionCard(
                                title = stringResource(R.string.space_settings_members_section, members.size),
                            ) {
                                members.forEachIndexed { index, member ->
                                    if (index > 0) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    }
                                    MemberRow(
                                        member = member,
                                        canRemove = (currentSpace?.isAdmin == true) &&
                                            member.role != SpaceRole.OWNER &&
                                            member.userId != currentUser?.id,
                                        onRemove = { pendingRemoveMember = member },
                                    )
                                }
                            }
                        }
                    }

                    if (currentSpace != null && !currentSpace.isOrganization) {
                        item(key = "personal-hint") {
                            SettingsSectionCard(title = stringResource(R.string.space_settings_type_personal)) {
                                Text(
                                    text = stringResource(R.string.space_settings_personal_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                EditorialPrimaryButton(
                                    onClick = { actions.onSelectTab(SpaceSettingsTab.ORGS) },
                                    shape = CircleShape,
                                    height = 38.dp,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AddCircleOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.space_settings_go_create_org),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    } else if (currentSpace != null && currentSpace.isAdmin) {
                        item(key = "org-invites") {
                            SettingsSectionCard(title = stringResource(R.string.space_settings_invites_section)) {
                                EditorialSegmentedControl(
                                    options = listOf(
                                        "member" to stringResource(R.string.invite_role_member),
                                        "admin" to stringResource(R.string.invite_role_admin),
                                    ),
                                    selected = newInviteRole,
                                    onSelect = { newInviteRole = it },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    EditorialLabeledTextField(
                                        label = stringResource(R.string.space_settings_invite_days_label),
                                        value = newInviteDays,
                                        onValueChange = { input ->
                                            localError = null
                                            newInviteDays = input.filter { it.isDigit() }
                                        },
                                        placeholder = "7",
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f),
                                    )
                                    EditorialLabeledTextField(
                                        label = stringResource(R.string.space_settings_invite_max_uses_label),
                                        value = newInviteMaxUses,
                                        onValueChange = { input ->
                                            localError = null
                                            newInviteMaxUses = input.filter { it.isDigit() }
                                        },
                                        placeholder = stringResource(R.string.space_settings_invite_unlimited),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                EditorialPrimaryButton(
                                    onClick = {
                                        val trimmedDays = newInviteDays.trim()
                                        val days = if (trimmedDays.isEmpty()) {
                                            null
                                        } else {
                                            val parsed = trimmedDays.toIntOrNull()
                                            if (parsed == null || parsed !in 1..365) {
                                                localError = invalidDaysMsg
                                                return@EditorialPrimaryButton
                                            }
                                            parsed
                                        }
                                        val trimmedMaxUses = newInviteMaxUses.trim()
                                        val maxUses = if (trimmedMaxUses.isEmpty()) {
                                            null
                                        } else {
                                            val parsed = trimmedMaxUses.toIntOrNull()
                                            if (parsed == null || parsed !in 1..100) {
                                                localError = invalidMaxUsesMsg
                                                return@EditorialPrimaryButton
                                            }
                                            parsed
                                        }
                                        localError = null
                                        actions.onCreateInvite(newInviteRole, maxUses, days)
                                    },
                                    enabled = !state.isCreatingInvite,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("spaceSettings.createInvite"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Link,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.space_settings_generate_invite),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }

                                if (state.isLoadingInvites) {
                                    Row(
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                    ) {
                                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                    }
                                } else {
                                    state.invites.forEach { invite ->
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        InviteRow(
                                            invite = invite,
                                            spaceName = currentSpace.name,
                                            onCopy = { url ->
                                                copyToClipboard(context, url)
                                                actions.onShowFeedback(
                                                    AppMessage.Resource(
                                                        R.string.space_settings_invite_copied,
                                                        invite.code,
                                                    ),
                                                )
                                            },
                                            onShare = { url, subject, message ->
                                                shareInviteLink(context, subject, "$message\n$url")
                                            },
                                            onRevoke = { actions.onRevokeInvite(invite.id) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                SpaceSettingsTab.ORGS -> {
                    item(key = "orgs-create") {
                        SettingsSectionCard(title = stringResource(R.string.space_settings_create_org_section)) {
                            EditorialLabeledTextField(
                                label = stringResource(R.string.space_settings_org_name_label),
                                value = newOrgName,
                                onValueChange = { newOrgName = it },
                                placeholder = stringResource(R.string.space_settings_org_name_placeholder),
                                enabled = !state.isCreatingOrg,
                            )
                            EditorialLabeledTextField(
                                label = stringResource(R.string.space_settings_org_desc_label),
                                value = newOrgDesc,
                                onValueChange = { newOrgDesc = it },
                                placeholder = stringResource(R.string.space_settings_org_desc_placeholder),
                                enabled = !state.isCreatingOrg,
                            )
                            EditorialPrimaryButton(
                                onClick = { actions.onCreateOrganization(newOrgName, newOrgDesc) },
                                enabled = !state.isCreatingOrg && newOrgName.trim().isNotEmpty(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("spaceSettings.createOrg"),
                            ) {
                                Text(
                                    text = if (state.isCreatingOrg) {
                                        stringResource(R.string.space_settings_creating_org)
                                    } else {
                                        stringResource(R.string.space_settings_create_org_button)
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    item(key = "orgs-join") {
                        SettingsSectionCard(title = stringResource(R.string.space_settings_join_org_section)) {
                            EditorialLabeledTextField(
                                label = stringResource(R.string.space_settings_join_code_label),
                                value = joinCode,
                                onValueChange = { input ->
                                    val extracted = DeepLinkParser.extractInviteCode(input, ServerConfig.currentOrigin)
                                    joinCode = if (extracted != input) extracted else input
                                },
                                placeholder = stringResource(R.string.space_settings_join_code_placeholder),
                                enabled = !state.isJoiningOrg,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                            )
                            EditorialSecondaryButton(
                                onClick = { actions.onJoinByCode(joinCode) },
                                enabled = !state.isJoiningOrg && joinCode.trim().isNotEmpty(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("spaceSettings.joinByCode"),
                            ) {
                                Text(
                                    text = if (state.isJoiningOrg) {
                                        stringResource(R.string.invite_joining)
                                    } else {
                                        stringResource(R.string.space_settings_join_button)
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    item(key = "orgs-account") {
                        SettingsSectionCard(title = stringResource(R.string.space_settings_account_section)) {
                            currentUser?.let { user ->
                                SettingsKeyValueRow(
                                    label = stringResource(R.string.space_settings_current_account),
                                    value = "${user.name} (${user.email})",
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                            Surface(
                                onClick = actions.onLogout,
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.28f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 11.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.Logout,
                                        contentDescription = null,
                                        tint = colors.danger,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.main_sign_out),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.danger,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRemoveMember?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemoveMember = null },
            title = { Text(text = stringResource(R.string.space_settings_remove_member_title)) },
            text = { Text(text = stringResource(R.string.space_settings_remove_member_body, target.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemoveMember = null
                        actions.onRemoveMember(target.userId)
                    },
                ) {
                    Text(
                        text = stringResource(R.string.space_settings_remove_member_confirm),
                        color = colors.danger,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveMember = null }) {
                    Text(text = stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun SettingsSectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(14.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun SettingsKeyValueRow(label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MemberRow(member: SpaceMemberDTO, canRemove: Boolean, onRemove: () -> Unit) {
    val colors = OurTripsThemeDefaults.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        UserAvatar(
            name = member.name,
            email = member.email,
            avatarColorHex = member.avatarColor,
            size = 32.dp,
            textStyle = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = member.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    text = spaceRoleLabel(member.role),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
            Text(
                text = member.email,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (canRemove) {
            TextButton(onClick = onRemove) {
                Text(
                    text = stringResource(R.string.space_settings_remove_member),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.danger,
                )
            }
        }
    }
}

@Composable
private fun InviteRow(
    invite: SpaceInviteDTO,
    spaceName: String,
    onCopy: (String) -> Unit,
    onShare: (url: String, subject: String, message: String) -> Unit,
    onRevoke: () -> Unit,
) {
    val colors = OurTripsThemeDefaults.colors
    val inviteUrl = "${ServerConfig.currentOrigin}/invite/${invite.code}"
    val limitSuffix = invite.maxUses?.let { "/$it" }.orEmpty()
    val shareSubject = stringResource(R.string.space_settings_invite_share_subject, spaceName)
    val shareMessage = stringResource(R.string.space_settings_invite_share_message, spaceName, invite.code)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
            Text(
                text = invite.code,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = stringResource(
                    R.string.space_settings_invite_usage,
                    spaceRoleLabel(invite.role),
                    invite.usedCount,
                    limitSuffix,
                ),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }

        IconButton(onClick = { onShare(inviteUrl, shareSubject, shareMessage) }) {
            Icon(
                imageVector = Icons.Filled.Share,
                contentDescription = stringResource(R.string.space_settings_invite_share),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(onClick = { onCopy(inviteUrl) }) {
            Icon(
                imageVector = Icons.Filled.ContentCopy,
                contentDescription = stringResource(R.string.space_settings_invite_copy),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(onClick = onRevoke) {
            Icon(
                imageVector = Icons.Filled.DeleteOutline,
                contentDescription = stringResource(R.string.space_settings_invite_revoke),
                tint = colors.danger,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun spaceRoleLabel(role: SpaceRole): String = when (role) {
    SpaceRole.OWNER -> stringResource(R.string.invite_role_owner)
    SpaceRole.ADMIN -> stringResource(R.string.invite_role_admin)
    SpaceRole.MEMBER -> stringResource(R.string.invite_role_member)
    SpaceRole.UNKNOWN -> stringResource(R.string.invite_role_member)
}

private fun copyToClipboard(context: Context, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    manager.setPrimaryClip(ClipData.newPlainText("OurTrips Invite", text))
}

private fun shareInviteLink(context: Context, subject: String, body: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, body)
    }
    context.startActivity(Intent.createChooser(intent, subject))
}
