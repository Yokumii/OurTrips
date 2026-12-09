package cn.yokumi.ourtrips.feature.trips

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.testing.UiSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 旅程详情页仪器测试：已删除兜底态、时间轴气泡展示、角色权限控制及编辑/二次确认删除流程。 */
@RunWith(AndroidJUnit4::class)
class TripDetailScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun sampleSnapshot(role: SpaceRole = SpaceRole.OWNER): SpaceSnapshotDTO {
        val base = UiSamples.snapshot(placeCount = 1, tripCount = 0, momentCount = 0)
        val space = base.space.copy(type = SpaceType.ORGANIZATION, role = role, memberCount = 2)
        val trip = TripDTO(
            id = "trp_1",
            spaceId = space.id,
            slug = "west-lake",
            title = "西湖三日游",
            startDate = "2026-05-01",
            endDate = "2026-05-03",
            description = "初夏环湖骑行与美食",
            straightLegs = emptyList(),
            waypoints = emptyList(),
            createdBy = "usr_author",
            dayCount = 3,
            placeIds = listOf("plc_0"),
            momentIds = listOf("mom_1"),
            photoCount = 0,
            drivingKm = 45.0,
            totalKm = 68.0,
            segments = emptyList(),
        )
        val moment = MomentDTO(
            id = "mom_1",
            spaceId = space.id,
            tripId = trip.id,
            placeId = "plc_0",
            authorId = "usr_author",
            authorName = "林岚",
            authorAvatarColor = "#3b82f6",
            kind = MomentKind.MOMENT,
            occurredAt = "2026-05-01T10:30:00.000Z",
            dateKey = "2026-05-01",
            text = "断桥清晨微风很舒服",
            media = emptyList(),
            createdAt = "2026-05-01T10:30:00.000Z",
            updatedAt = "2026-05-01T10:30:00.000Z",
        )
        val bill = BillDTO(
            id = "bill_1",
            spaceId = space.id,
            tripId = trip.id,
            authorId = "usr_author",
            authorName = "林岚",
            authorAvatarColor = "#3b82f6",
            occurredAt = "2026-05-01T12:00:00.000Z",
            dateKey = "2026-05-01",
            kind = BillKind.EXPENSE,
            amount = 96.0,
            currency = "CNY",
            category = "餐饮",
            note = "片儿川午餐",
        )
        return base.copy(
            space = space,
            trips = listOf(trip),
            moments = listOf(moment),
            bills = listOf(bill),
        )
    }

    @Test
    fun missingTripShowsDeletedFallbackAndBackCallbackWorks() {
        val snapshot = UiSamples.snapshot(placeCount = 0, tripCount = 0, momentCount = 0)
        var wentBack = false

        composeRule.setContent {
            OurTripsTheme {
                TripDetailScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    indexes = SnapshotIndexes(snapshot),
                    tripId = "trp_missing",
                    onBack = { wentBack = true },
                )
            }
        }

        val deletedTitle = context.getString(R.string.trips_detail_deleted_title)
        assertTrue(composeRule.onAllNodesWithText(deletedTitle).fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithContentDescription(context.getString(R.string.trips_detail_back)).performClick()
        composeRule.runOnIdle { assertTrue(wentBack) }
    }

    @Test
    fun rendersHeaderTimelineAndTopBarActionsForAuthor() {
        val snapshot = sampleSnapshot(role = SpaceRole.MEMBER)
        var editedTripId: String? = null
        var addedBillForTrip: String? = null
        var editedMomentId: String? = null

        composeRule.setContent {
            OurTripsTheme {
                TripDetailScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    indexes = SnapshotIndexes(snapshot),
                    tripId = "trp_1",
                    onBack = {},
                    currentUserId = "usr_author",
                    onEditTrip = { editedTripId = it.id },
                    onAddBill = { addedBillForTrip = it },
                    onEditMoment = { editedMomentId = it.id },
                )
            }
        }

        composeRule.onNodeWithText("初夏环湖骑行与美食").assertIsDisplayed()
        composeRule.onNodeWithText("断桥清晨微风很舒服").assertIsDisplayed()
        composeRule.onNodeWithText("片儿川午餐").assertIsDisplayed()

        composeRule.onNodeWithContentDescription(context.getString(R.string.trip_editor_title_edit)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.user_menu_add_bill)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.moment_edit_action)).performClick()

        composeRule.runOnIdle {
            assertEquals("trp_1", editedTripId)
            assertEquals("trp_1", addedBillForTrip)
            assertEquals("mom_1", editedMomentId)
        }
    }

    @Test
    fun nonAuthorMemberCannotSeeEditOrDeleteButtons() {
        val snapshot = sampleSnapshot(role = SpaceRole.MEMBER)
        composeRule.setContent {
            OurTripsTheme {
                TripDetailScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    indexes = SnapshotIndexes(snapshot),
                    tripId = "trp_1",
                    onBack = {},
                    currentUserId = "usr_other",
                    onEditTrip = {},
                    onEditMoment = {},
                    onDeleteMoment = {},
                    onDeleteBill = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.trip_editor_title_edit),
        ).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.moment_edit_action)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.moment_delete_action)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.bill_delete_action)).assertDoesNotExist()
    }

    @Test
    fun deletingMomentAndBillRequireConfirmationDialog() {
        val snapshot = sampleSnapshot(role = SpaceRole.OWNER)
        var deletedMomentId: String? = null
        var deletedBillId: String? = null

        composeRule.setContent {
            OurTripsTheme {
                TripDetailScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    indexes = SnapshotIndexes(snapshot),
                    tripId = "trp_1",
                    onBack = {},
                    currentUserId = "usr_other",
                    onDeleteMoment = { deletedMomentId = it },
                    onDeleteBill = { deletedBillId = it },
                )
            }
        }

        // 删除时刻：先弹确认框再触发回调。
        composeRule.onNodeWithContentDescription(context.getString(R.string.moment_delete_action)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.moment_delete_confirm_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.bill_delete_confirm)).performClick()
        composeRule.runOnIdle { assertEquals("mom_1", deletedMomentId) }

        // 删除账单：先弹确认框再触发回调。
        composeRule.onNodeWithContentDescription(context.getString(R.string.bill_delete_action)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.bill_delete_confirm_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.bill_delete_confirm)).performClick()
        composeRule.runOnIdle { assertEquals("bill_1", deletedBillId) }
    }

    @Test
    fun playbackButtonsTriggerTripAndMomentPlaybackCallbacks() {
        val snapshot = sampleSnapshot(role = SpaceRole.OWNER)
        val calls = mutableListOf<Triple<String, Int, String?>>()

        composeRule.setContent {
            OurTripsTheme {
                TripDetailScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    indexes = SnapshotIndexes(snapshot),
                    tripId = "trp_1",
                    onBack = {},
                    onStartPlayback = { tripId, startIndex, startMomentId ->
                        calls += Triple(tripId, startIndex, startMomentId)
                    },
                )
            }
        }

        composeRule.onNodeWithTag("tripDetail.playbackButton").performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_play_from_here)).performClick()

        composeRule.runOnIdle {
            assertEquals(
                listOf(
                    Triple("trp_1", 0, null),
                    Triple("trp_1", 0, "mom_1"),
                ),
                calls,
            )
        }
    }
}
