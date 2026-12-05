package cn.yokumi.ourtrips.feature.review

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.SpaceMemberDTO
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

/** 回顾 Tab 仪器测试：加载/错误/空态、人生切单年（日历墙与高光）、三组菜单、旅程跳转与组织贡献显隐。 */
@RunWith(AndroidJUnit4::class)
class ReviewTabScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun richSnapshot(isOrganization: Boolean = false): SpaceSnapshotDTO {
        val base = UiSamples.snapshot(placeCount = 0, tripCount = 0, momentCount = 0)
        val space = base.space.copy(
            name = if (isOrganization) "同行小队" else "个人空间",
            type = if (isOrganization) SpaceType.ORGANIZATION else SpaceType.PERSONAL,
            memberCount = if (isOrganization) 2 else 1,
        )
        val members = if (isOrganization) {
            listOf(
                SpaceMemberDTO("u1", "阿明", "m@example.com", "#3b82f6", SpaceRole.OWNER, "2026-01-01"),
                SpaceMemberDTO("u2", "阿红", "h@example.com", "#10b981", SpaceRole.MEMBER, "2026-01-01"),
            )
        } else {
            emptyList()
        }
        val places = listOf(
            PlaceDTO(
                id = "p_hz",
                spaceId = space.id,
                name = "西湖楼外楼",
                latitude = 30.28,
                longitude = 120.15,
                kind = "city",
                province = "浙江",
                city = "杭州市",
                district = "",
                note = "",
                createdBy = "u1",
                updatedAt = "2026-01-01T00:00:00Z",
            ),
        )
        val trip = TripDTO(
            id = "trp_hz",
            spaceId = space.id,
            slug = "hz-spring",
            title = "江南春游",
            startDate = "2026-05-01",
            endDate = "2026-05-03",
            description = "",
            straightLegs = emptyList(),
            waypoints = emptyList(),
            createdBy = "u1",
            dayCount = 3,
            placeIds = listOf("p_hz"),
            momentIds = listOf("m1"),
            photoCount = 0,
            drivingKm = 0.0,
            totalKm = 320.0,
            segments = emptyList(),
        )
        val moments = listOf(
            MomentDTO(
                id = "m1",
                spaceId = space.id,
                tripId = trip.id,
                placeId = "p_hz",
                authorId = "u1",
                authorName = "阿明",
                authorAvatarColor = "#3b82f6",
                kind = MomentKind.MOMENT,
                occurredAt = "2026-05-01T12:00:00Z",
                dateKey = "2026-05-01",
                text = "第一顿东坡肉",
                cost = CostInfo(
                    kind = CostKind.FOOD,
                    items = listOf("东坡肉"),
                    verdict = CostVerdict.GOOD,
                    amount = 160.0,
                    currency = "CNY",
                    people = 2,
                ),
                media = emptyList(),
                createdAt = "2026-05-01T12:00:00Z",
                updatedAt = "2026-05-01T12:00:00Z",
            ),
            MomentDTO(
                id = "m2",
                spaceId = space.id,
                tripId = trip.id,
                placeId = "p_hz",
                authorId = "u2",
                authorName = "阿红",
                authorAvatarColor = "#10b981",
                kind = MomentKind.MOMENT,
                occurredAt = "2026-05-02T13:00:00Z",
                dateKey = "2026-05-02",
                text = "平平无奇的拌面",
                cost = CostInfo(
                    kind = CostKind.FOOD,
                    items = listOf("葱油拌面"),
                    verdict = CostVerdict.OK,
                    amount = 28.0,
                    currency = "CNY",
                    people = 1,
                ),
                media = emptyList(),
                createdAt = "2026-05-02T13:00:00Z",
                updatedAt = "2026-05-02T13:00:00Z",
            ),
            MomentDTO(
                id = "m3",
                spaceId = space.id,
                tripId = trip.id,
                placeId = "p_hz",
                authorId = "u1",
                authorName = "阿明",
                authorAvatarColor = "#3b82f6",
                kind = MomentKind.MOMENT,
                occurredAt = "2026-05-02T19:00:00Z",
                dateKey = "2026-05-02",
                text = "景区高价奶茶",
                cost = CostInfo(
                    kind = CostKind.FOOD,
                    items = listOf("景区奶茶"),
                    verdict = CostVerdict.BAD,
                    amount = 45.0,
                    currency = "CNY",
                    people = 1,
                ),
                media = emptyList(),
                createdAt = "2026-05-02T19:00:00Z",
                updatedAt = "2026-05-02T19:00:00Z",
            ),
        )
        return base.copy(
            space = space,
            members = members,
            places = places,
            trips = listOf(trip),
            moments = moments,
        )
    }

    private fun bindingsFor(
        snapshot: SpaceSnapshotDTO,
        selectedYear: Int? = null,
        onSetYear: (Int?) -> Unit = {},
    ): ReviewTabBindings = ReviewTabBindings(
        reviewState = ReviewModel.compute(
            snapshot = snapshot,
            indexes = SnapshotIndexes(snapshot),
            cities = emptyList(),
            requestedYear = selectedYear,
        ),
        onSetYear = onSetYear,
    )

    @Test
    fun showsLoadingWhileSnapshotIsMissing() {
        composeRule.setContent {
            OurTripsTheme {
                ReviewTabScreen(space = ActiveSpaceState())
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.main_loading_space)).assertIsDisplayed()
    }

    @Test
    fun showsComputingIndicatorWhenReviewStateIsPending() {
        val snapshot = richSnapshot(isOrganization = false)
        composeRule.setContent {
            OurTripsTheme {
                ReviewTabScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    bindings = ReviewTabBindings(reviewState = null),
                )
            }
        }
        composeRule.onNodeWithTag("review.computing").assertIsDisplayed()
        composeRule.onNodeWithTag("review.list").assertDoesNotExist()
    }

    @Test
    fun showsErrorWithRetryWhenLoadingFailed() {
        var retried = false
        composeRule.setContent {
            OurTripsTheme {
                ReviewTabScreen(
                    space = ActiveSpaceState(
                        loadError = AppMessage.Resource(R.string.error_network, "timeout"),
                    ),
                    onRefresh = { retried = true },
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.main_retry)).performClick()
        composeRule.runOnIdle { assertTrue(retried) }
    }

    @Test
    fun showsEmptyCardWhenSpaceHasNoMomentsOrTrips() {
        val emptySnapshot = UiSamples.snapshot(placeCount = 0, tripCount = 0, momentCount = 0)
        composeRule.setContent {
            OurTripsTheme {
                ReviewTabScreen(
                    space = ActiveSpaceState(slug = emptySnapshot.space.slug, snapshot = emptySnapshot),
                    bindings = bindingsFor(emptySnapshot),
                )
            }
        }
        composeRule.onNodeWithTag("review.empty").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.review_empty_title)).assertIsDisplayed()
    }

    @Test
    fun switchesFromLifeToSingleYearShowsMosaicHighlightsMenuAndOpensTrip() {
        val snapshot = richSnapshot(isOrganization = false)
        var selectedYear by mutableStateOf<Int?>(null)
        var openedTripId: String? = null
        var openedDateKey: String? = null

        composeRule.setContent {
            OurTripsTheme {
                ReviewTabScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    bindings = bindingsFor(
                        snapshot = snapshot,
                        selectedYear = selectedYear,
                        onSetYear = { selectedYear = it },
                    ),
                    onOpenTrip = { openedTripId = it },
                    onOpenCalendarDate = { openedDateKey = it },
                )
            }
        }

        // 初始「人生」模式展示「每一年」表格，不显示 365 天日历墙。
        composeRule.onNodeWithText(context.getString(R.string.review_section_every_year)).assertIsDisplayed()
        composeRule.onNodeWithTag("review.yearMosaic").assertDoesNotExist()

        // 切换到 2026 年后出现 365 天日历墙与高光时刻。
        composeRule.onNodeWithTag("review.year.2026").performClick()
        composeRule.onNodeWithTag("review.yearMosaic").assertIsDisplayed()
        composeRule.onNodeWithTag("review.list").performScrollToNode(hasTestTag("review.highlight.first"))
        composeRule.onNodeWithTag("review.highlight.first").assertIsDisplayed()

        // 滚动并点击旅程卡片，触发旅程详情导航回调。
        composeRule.onNodeWithTag("review.list").performScrollToNode(hasTestTag("review.tripCard.trp_hz"))
        composeRule.onNodeWithTag("review.tripCard.trp_hz").performClick()
        composeRule.runOnIdle { assertEquals("trp_hz", openedTripId) }

        // 滚动至餐厅菜单，验证招牌 / 家常 / 避雷三组全部呈现，并可点击跳转日历。
        composeRule.onNodeWithTag("review.list").performScrollToNode(hasTestTag("review.foodMenu"))
        composeRule.onAllNodesWithText(context.getString(R.string.review_menu_course_signature))[0].assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.review_menu_course_daily))[0].assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.review_menu_course_avoid))[0].assertIsDisplayed()
        composeRule.onNodeWithTag("review.foodItem.m1").performClick()
        composeRule.runOnIdle { assertEquals("2026-05-01", openedDateKey) }

        // 个人空间不展示「同行贡献」。
        composeRule.onNodeWithTag("review.contributions").assertDoesNotExist()
    }

    @Test
    fun organizationSpaceDisplaysMemberContributions() {
        val snapshot = richSnapshot(isOrganization = true)
        composeRule.setContent {
            OurTripsTheme {
                ReviewTabScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    bindings = bindingsFor(snapshot),
                )
            }
        }

        composeRule.onNodeWithTag("review.list").performScrollToNode(hasTestTag("review.contributions"))
        composeRule.onNodeWithTag("review.contributions").assertIsDisplayed()
        composeRule.onNodeWithText("阿明").assertIsDisplayed()
        composeRule.onNodeWithText("阿红").assertIsDisplayed()
    }
}
