package cn.yokumi.ourtrips.feature.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.deeplink.PendingInviteLink
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.model.InvitePreviewDTO
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.feature.root.InvitePreviewUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** "受邀加入"确认层的三种状态与按钮回调。 */
@RunWith(AndroidJUnit4::class)
class InviteArrivalContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val invite = PendingInviteLink(code = "ABCD2345")
    private val preview = InvitePreviewDTO(
        code = "ABCD2345",
        role = SpaceRole.MEMBER,
        spaceName = "家庭旅行团",
        spaceSlug = "family-trip",
        spaceDescription = "一家人一起去看看世界",
    )

    private fun setContent(state: InvitePreviewUiState, existingSpace: SpaceDTO? = null) {
        composeRule.setContent {
            OurTripsTheme {
                InviteArrivalContent(
                    invite = invite,
                    previewState = state,
                    existingSpace = existingSpace,
                    onClose = {},
                    onAccept = {},
                    onEnterExisting = {},
                )
            }
        }
    }

    @Test
    fun loadingStateShowsTheCheckingCaption() {
        setContent(InvitePreviewUiState(isLoading = true))

        composeRule.onNodeWithText(context.getString(R.string.invite_checking)).assertIsDisplayed()
    }

    @Test
    fun validPreviewShowsSpaceDetailsAndAcceptAction() {
        setContent(InvitePreviewUiState(isLoading = false, preview = preview))

        composeRule.onNodeWithText("家庭旅行团").assertIsDisplayed()
        composeRule.onNodeWithText("一家人一起去看看世界").assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.invite_role, context.getString(R.string.role_member)),
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.invite_accept)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.invite_decline)).assertIsDisplayed()
    }

    @Test
    fun existingMemberSeesTheEnterSpaceActionInstead() {
        val space = SpaceDTO(
            id = "spc_family",
            slug = "family-trip",
            name = "家庭旅行团",
            type = SpaceType.ORGANIZATION,
            description = "",
            role = SpaceRole.MEMBER,
            memberCount = 3,
            hasMapboxToken = false,
            mapboxToken = null,
            createdAt = "2026-01-01T00:00:00.000Z",
        )
        setContent(InvitePreviewUiState(isLoading = false, preview = preview), existingSpace = space)

        composeRule.onNodeWithText(context.getString(R.string.invite_already_member)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.invite_enter_space)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.invite_accept))
            .assertDoesNotExist()
    }

    @Test
    fun invalidStateShowsTheFailureCard() {
        setContent(InvitePreviewUiState(isLoading = false))

        composeRule.onNodeWithText(context.getString(R.string.invite_invalid_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.invite_invalid_default)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.invite_dismiss_invalid)).assertIsDisplayed()
    }

    @Test
    fun tappingAcceptInvokesTheCallback() {
        var accepted = false
        composeRule.setContent {
            OurTripsTheme {
                InviteArrivalContent(
                    invite = invite,
                    previewState = InvitePreviewUiState(isLoading = false, preview = preview),
                    existingSpace = null,
                    onClose = {},
                    onAccept = { accepted = true },
                    onEnterExisting = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.invite_accept)).performClick()
        composeRule.waitUntil(5_000) { accepted }

        assertEquals(true, accepted)
    }
}
