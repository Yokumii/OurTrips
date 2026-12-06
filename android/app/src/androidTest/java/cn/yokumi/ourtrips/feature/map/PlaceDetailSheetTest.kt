package cn.yokumi.ourtrips.feature.map

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.testing.UiSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 地图地点详情抽屉仪器测试：地点信息展示、空时刻提示、添加时刻与二次确认删除地点。 */
@RunWith(AndroidJUnit4::class)
class PlaceDetailSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val place = PlaceDTO(
        id = "plc_westlake",
        spaceId = "spc_demo",
        name = "西湖风景名胜区",
        latitude = 30.2590,
        longitude = 120.1303,
        kind = "scenic",
        province = "浙江省",
        city = "杭州市",
        district = "西湖区",
        note = "春秋两季最适合散步",
        createdBy = "usr_author",
        updatedAt = "2026-05-01T00:00:00.000Z",
    )

    @Test
    fun displaysPlaceDetailsAndEmptyMomentsPlaceholder() {
        val snapshot = UiSamples.snapshot(placeCount = 0, tripCount = 0, momentCount = 0).copy(
            places = listOf(place),
        )
        var dismissed = false

        composeRule.setContent {
            OurTripsTheme {
                PlaceDetailSheetContent(
                    detail = PlaceDetailData(place = place, moments = emptyList()),
                    indexes = SnapshotIndexes(snapshot),
                    isOrganization = false,
                    onSelectTrip = {},
                    onOpenLightbox = { _, _ -> },
                    onDismiss = { dismissed = true },
                )
            }
        }

        composeRule.onNodeWithTag("map.placeDetailSheet").assertIsDisplayed()
        composeRule.onNodeWithText("西湖风景名胜区").assertIsDisplayed()
        composeRule.onNodeWithText("春秋两季最适合散步").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.map_place_empty_moments)).assertIsDisplayed()

        composeRule.onNodeWithContentDescription(context.getString(R.string.map_detail_close)).performClick()
        composeRule.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    fun authorCanAddMomentAndDeletePlaceWithConfirmation() {
        val moment = MomentDTO(
            id = "mom_wl",
            spaceId = "spc_demo",
            placeId = place.id,
            authorId = "usr_author",
            authorName = "测试用户",
            authorAvatarColor = "#3b82f6",
            kind = MomentKind.MOMENT,
            occurredAt = "2026-05-01T08:30:00.000Z",
            dateKey = "2026-05-01",
            text = "苏堤春晓晨跑",
            media = emptyList(),
            createdAt = "2026-05-01T08:30:00.000Z",
            updatedAt = "2026-05-01T08:30:00.000Z",
        )
        val snapshot = UiSamples.snapshot(placeCount = 0, tripCount = 0, momentCount = 0).copy(
            places = listOf(place),
            moments = listOf(moment),
        )
        var addedAtPlaceId: String? = null
        var deletedPlaceId: String? = null

        composeRule.setContent {
            OurTripsTheme {
                PlaceDetailSheetContent(
                    detail = PlaceDetailData(place = place, moments = listOf(moment)),
                    indexes = SnapshotIndexes(snapshot),
                    isOrganization = false,
                    onSelectTrip = {},
                    onOpenLightbox = { _, _ -> },
                    onDismiss = {},
                    currentUserId = "usr_author",
                    onAddMomentAtPlace = { addedAtPlaceId = it },
                    onDeletePlace = { deletedPlaceId = it },
                )
            }
        }

        composeRule.onNodeWithText("苏堤春晓晨跑").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.map_place_add_moment)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.place_delete_action)).performClick()
        composeRule.onNodeWithText(
            context.getString(R.string.place_delete_confirm_body, place.name),
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText(context.getString(R.string.place_delete_confirm)) and hasClickAction(),
        ).performClick()

        composeRule.runOnIdle {
            assertEquals("plc_westlake", addedAtPlaceId)
            assertEquals("plc_westlake", deletedPlaceId)
        }
    }

    @Test
    fun nonAuthorNonAdminCannotSeeDeletePlaceButton() {
        val snapshot = UiSamples.snapshot(placeCount = 0, tripCount = 0, momentCount = 0).copy(
            places = listOf(place),
        )

        composeRule.setContent {
            OurTripsTheme {
                PlaceDetailSheetContent(
                    detail = PlaceDetailData(place = place, moments = emptyList()),
                    indexes = SnapshotIndexes(snapshot),
                    isOrganization = true,
                    onSelectTrip = {},
                    onOpenLightbox = { _, _ -> },
                    onDismiss = {},
                    isAdmin = false,
                    currentUserId = "usr_other",
                    onDeletePlace = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription(context.getString(R.string.place_delete_action)).assertDoesNotExist()
    }
}
