package cn.yokumi.ourtrips.feature.calendar

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.testing.UiSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 日历 Tab 仪器测试：加载/错误态、月历选日与节假日/旅程跳转、跨月活跃日跳转、时间流切换与年月选择。 */
@RunWith(AndroidJUnit4::class)
class CalendarTabScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun sampleSnapshot(): SpaceSnapshotDTO {
        val base = UiSamples.snapshot(placeCount = 1, tripCount = 0, momentCount = 0)
        val trip = TripDTO(
            id = "trp_may",
            spaceId = base.space.id,
            slug = "may-trip",
            title = "五一江南行",
            startDate = "2026-05-01",
            endDate = "2026-05-03",
            description = "",
            straightLegs = emptyList(),
            waypoints = emptyList(),
            createdBy = "usr_test",
            dayCount = 3,
            placeIds = listOf("plc_0"),
            momentIds = listOf("mom_may1"),
            photoCount = 0,
            drivingKm = 0.0,
            totalKm = 0.0,
            segments = emptyList(),
        )
        val aprilMoment = MomentDTO(
            id = "mom_apr28",
            spaceId = base.space.id,
            authorId = "usr_test",
            authorName = "测试用户",
            authorAvatarColor = "#3b82f6",
            kind = MomentKind.MOMENT,
            occurredAt = "2026-04-28T09:15:00.000Z",
            dateKey = "2026-04-28",
            text = "四月出发前收拾行李",
            media = emptyList(),
            createdAt = "2026-04-28T09:15:00.000Z",
            updatedAt = "2026-04-28T09:15:00.000Z",
        )
        val mayMoment = MomentDTO(
            id = "mom_may1",
            spaceId = base.space.id,
            tripId = trip.id,
            placeId = "plc_0",
            authorId = "usr_test",
            authorName = "测试用户",
            authorAvatarColor = "#3b82f6",
            kind = MomentKind.MOMENT,
            occurredAt = "2026-05-01T11:30:00.000Z",
            dateKey = "2026-05-01",
            text = "西湖边喝早茶",
            media = emptyList(),
            createdAt = "2026-05-01T11:30:00.000Z",
            updatedAt = "2026-05-01T11:30:00.000Z",
        )
        val mayBill = BillDTO(
            id = "bill_may1",
            spaceId = base.space.id,
            tripId = trip.id,
            authorId = "usr_test",
            authorName = "测试用户",
            authorAvatarColor = "#3b82f6",
            occurredAt = "2026-05-01T13:00:00.000Z",
            dateKey = "2026-05-01",
            kind = BillKind.EXPENSE,
            amount = 128.0,
            currency = "CNY",
            category = "餐饮",
            note = "早茶账单",
        )
        return base.copy(
            trips = listOf(trip),
            moments = listOf(aprilMoment, mayMoment),
            bills = listOf(mayBill),
        )
    }

    @Test
    fun showsLoadingWhileTheSnapshotIsMissing() {
        composeRule.setContent {
            OurTripsTheme {
                CalendarTabScreen(
                    space = ActiveSpaceState(),
                    indexes = null,
                    onOpenTrip = {},
                    onRefresh = {},
                    todayKey = "2026-05-10",
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.main_loading_space)).assertIsDisplayed()
    }

    @Test
    fun showsErrorWithRetryWhenLoadingFailed() {
        var retried = false
        composeRule.setContent {
            OurTripsTheme {
                CalendarTabScreen(
                    space = ActiveSpaceState(
                        loadError = AppMessage.Resource(R.string.error_network, "timeout"),
                    ),
                    indexes = null,
                    onOpenTrip = {},
                    onRefresh = { retried = true },
                    todayKey = "2026-05-10",
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.main_retry)).performClick()
        composeRule.runOnIdle { assertTrue(retried) }
    }

    @Test
    fun selectingDayShowsRecordsHolidayAndOpensTrip() {
        val snapshot = sampleSnapshot()
        var openedTripId: String? = null
        composeRule.setContent {
            OurTripsTheme {
                CalendarTabScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    indexes = SnapshotIndexes(snapshot),
                    onOpenTrip = { openedTripId = it },
                    onRefresh = {},
                    todayKey = "2026-05-10",
                )
            }
        }

        // 初始自动定位到最新记录所在月份（2026 年 5 月）。
        composeRule.onNodeWithText(DateText.formatMonthYear(2026, 5)).assertIsDisplayed()

        // 点击五一当天，展示单日记录、账单与所属旅程入口。
        composeRule.onNodeWithTag("calendar.day.2026-05-01").performClick()
        composeRule.onNodeWithText("西湖边喝早茶").assertIsDisplayed()
        composeRule.onNodeWithText("早茶账单").assertIsDisplayed()

        val tripBanner = context.getString(R.string.calendar_day_trip, "五一江南行")
        composeRule.onNodeWithText(tripBanner).performClick()
        composeRule.runOnIdle { assertEquals("trp_may", openedTripId) }
    }

    @Test
    fun prevActiveDayNavigatesAcrossMonthBoundary() {
        val snapshot = sampleSnapshot()
        composeRule.setContent {
            OurTripsTheme {
                CalendarTabScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    indexes = SnapshotIndexes(snapshot),
                    onOpenTrip = {},
                    onRefresh = {},
                    todayKey = "2026-05-10",
                )
            }
        }

        composeRule.onNodeWithTag("calendar.day.2026-05-01").performClick()
        composeRule
            .onNodeWithContentDescription(context.getString(R.string.calendar_prev_active_day))
            .performClick()

        composeRule.onNodeWithText(DateText.formatMonthYear(2026, 4)).assertIsDisplayed()
        composeRule.onNodeWithText("四月出发前收拾行李").assertIsDisplayed()
    }

    @Test
    fun switchingToAgendaModeDisplaysMonthActivity() {
        val snapshot = sampleSnapshot()
        composeRule.setContent {
            OurTripsTheme {
                CalendarTabScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    indexes = SnapshotIndexes(snapshot),
                    onOpenTrip = {},
                    onRefresh = {},
                    todayKey = "2026-05-10",
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.calendar_mode_agenda)).performClick()
        composeRule
            .onNodeWithText(context.getString(R.string.calendar_month_active_days, 1))
            .assertIsDisplayed()
        composeRule.onNodeWithText("西湖边喝早茶").assertIsDisplayed()
    }

    @Test
    fun monthPickerChangesMonthAndTodayButtonReturnsToToday() {
        val snapshot = sampleSnapshot()
        composeRule.setContent {
            OurTripsTheme {
                CalendarTabScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    indexes = SnapshotIndexes(snapshot),
                    onOpenTrip = {},
                    onRefresh = {},
                    todayKey = "2026-05-10",
                )
            }
        }

        composeRule.onNodeWithTag("calendar.monthPickerButton").performClick()
        composeRule.onNodeWithTag("calendar.monthPickerList")
            .performScrollToNode(hasText(DateText.formatMonthLabel(3)))
        composeRule.onNodeWithTag("calendar.picker.2026-03").performClick()

        composeRule.onNodeWithText(DateText.formatMonthYear(2026, 3)).assertIsDisplayed()
        composeRule
            .onNodeWithText(context.getString(R.string.calendar_month_empty, DateText.formatMonthYear(2026, 3)))
            .assertIsDisplayed()

        composeRule.onNodeWithTag("calendar.todayButton").performClick()
        composeRule.onNodeWithText(DateText.formatMonthYear(2026, 5)).assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.calendar_day_empty))[0].assertIsDisplayed()
    }
}
