package cn.yokumi.ourtrips.feature.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.model.PatchField
import cn.yokumi.ourtrips.core.model.SpaceInviteDTO
import cn.yokumi.ourtrips.core.model.SpaceMemberDTO
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.testing.UiSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 空间与设置抽屉仪器测试：管理员/成员常规页、成员移除确认、邀请码生成与撤销、新建/加入组织及退出登录。 */
@RunWith(AndroidJUnit4::class)
class SpaceSettingsSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val ownerUser = UiSamples.user(id = "usr_owner")
    private val orgSpace = UiSamples.space(
        slug = "family",
        name = "家庭空间",
        type = SpaceType.ORGANIZATION,
        memberCount = 2,
    )
    private val members = listOf(
        SpaceMemberDTO(
            userId = "usr_owner",
            name = "房主",
            email = "owner@example.com",
            avatarColor = "#3b82f6",
            role = SpaceRole.OWNER,
            joinedAt = "2026-01-01T00:00:00.000Z",
        ),
        SpaceMemberDTO(
            userId = "usr_member",
            name = "小明",
            email = "ming@example.com",
            avatarColor = "#10b981",
            role = SpaceRole.MEMBER,
            joinedAt = "2026-01-02T00:00:00.000Z",
        ),
    )

    @Test
    fun adminGeneralTabSavesSpaceInfoAndTriggersDemoSeed() {
        var savedName: String? = null
        var savedTokenPatch: PatchField<String>? = null
        var seeded = false

        composeRule.setContent {
            OurTripsTheme {
                SpaceSettingsSheetContent(
                    state = SpaceSettingsUiState(selectedTab = SpaceSettingsTab.GENERAL),
                    currentSpace = orgSpace,
                    members = members,
                    currentUser = ownerUser,
                    actions = SpaceSettingsActions(
                        onSaveGeneral = { name, _, tokenPatch ->
                            savedName = name
                            savedTokenPatch = tokenPatch
                        },
                        onSeedDemo = { seeded = true },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("spaceSettings.saveGeneral").performClick()
        composeRule.onNodeWithTag("spaceSettings.seedDemo").performClick()

        composeRule.runOnIdle {
            assertEquals("家庭空间", savedName)
            assertEquals(PatchField.Unchanged, savedTokenPatch)
            assertTrue(seeded)
        }
    }

    @Test
    fun regularMemberSeesReadOnlyGeneralInfoWithoutSaveButton() {
        val memberSpace = orgSpace.copy(role = SpaceRole.MEMBER, description = "一起记录旅程")

        composeRule.setContent {
            OurTripsTheme {
                SpaceSettingsSheetContent(
                    state = SpaceSettingsUiState(selectedTab = SpaceSettingsTab.GENERAL),
                    currentSpace = memberSpace,
                    members = members,
                    currentUser = ownerUser,
                    actions = SpaceSettingsActions(),
                )
            }
        }

        composeRule.onNodeWithText("一起记录旅程").assertIsDisplayed()
        composeRule.onNodeWithTag("spaceSettings.saveGeneral").assertDoesNotExist()
    }

    @Test
    fun membersTabRemovesMemberAfterConfirmationAndManagesInvites() {
        var removedUserId: String? = null
        var createdRole: String? = null
        var revokedInviteId: String? = null
        val invite = SpaceInviteDTO(
            id = "inv_1",
            code = "TRIP2026",
            role = SpaceRole.MEMBER,
            maxUses = 5,
            usedCount = 1,
            expiresAt = null,
            createdAt = "2026-01-01T00:00:00.000Z",
        )

        composeRule.setContent {
            OurTripsTheme {
                SpaceSettingsSheetContent(
                    state = SpaceSettingsUiState(
                        selectedTab = SpaceSettingsTab.MEMBERS,
                        invites = listOf(invite),
                    ),
                    currentSpace = orgSpace,
                    members = members,
                    currentUser = ownerUser,
                    actions = SpaceSettingsActions(
                        onRemoveMember = { removedUserId = it },
                        onCreateInvite = { role, _, _ -> createdRole = role },
                        onRevokeInvite = { revokedInviteId = it },
                    ),
                )
            }
        }

        composeRule.onNodeWithText("小明").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.space_settings_remove_member)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.space_settings_remove_member_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.space_settings_remove_member_confirm)).performClick()

        composeRule.onNodeWithTag("spaceSettings.createInvite").performClick()
        composeRule.onNodeWithText("TRIP2026").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.space_settings_invite_revoke))
            .performClick()

        composeRule.runOnIdle {
            assertEquals("usr_member", removedUserId)
            assertEquals("member", createdRole)
            assertEquals("inv_1", revokedInviteId)
        }
    }

    @Test
    fun personalSpaceMembersTabRedirectsToOrgsTab() {
        var selectedTab: SpaceSettingsTab? = null
        val personalSpace = UiSamples.space(slug = "mine", name = "我的空间", type = SpaceType.PERSONAL)

        composeRule.setContent {
            OurTripsTheme {
                SpaceSettingsSheetContent(
                    state = SpaceSettingsUiState(selectedTab = SpaceSettingsTab.MEMBERS),
                    currentSpace = personalSpace,
                    members = listOf(members.first()),
                    currentUser = ownerUser,
                    actions = SpaceSettingsActions(onSelectTab = { selectedTab = it }),
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.space_settings_go_create_org)).performClick()
        composeRule.runOnIdle { assertEquals(SpaceSettingsTab.ORGS, selectedTab) }
    }

    @Test
    fun orgsTabCreatesOrgJoinsByCodeAndLogsOut() {
        var createdOrgName: String? = null
        var joinedCode: String? = null
        var loggedOut = false

        composeRule.setContent {
            OurTripsTheme {
                SpaceSettingsSheetContent(
                    state = SpaceSettingsUiState(selectedTab = SpaceSettingsTab.ORGS),
                    currentSpace = orgSpace,
                    members = members,
                    currentUser = ownerUser,
                    actions = SpaceSettingsActions(
                        onCreateOrganization = { name, _ -> createdOrgName = name },
                        onJoinByCode = { joinedCode = it },
                        onLogout = { loggedOut = true },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("spaceSettings.createOrg").assertIsNotEnabled()
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("好友出行群")
        composeRule.onNodeWithTag("spaceSettings.createOrg").performClick()

        composeRule.onAllNodes(hasSetTextAction())[2].performTextInput("ourtrips://invite/JOIN8888")
        composeRule.onNodeWithTag("spaceSettings.joinByCode").performClick()

        composeRule.onNodeWithText(context.getString(R.string.main_sign_out)).performClick()

        composeRule.runOnIdle {
            assertEquals("好友出行群", createdOrgName)
            assertEquals("JOIN8888", joinedCode)
            assertTrue(loggedOut)
        }
    }
}
