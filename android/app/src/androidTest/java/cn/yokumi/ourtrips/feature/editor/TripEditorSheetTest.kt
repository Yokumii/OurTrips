package cn.yokumi.ourtrips.feature.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.model.CreateTripRequest
import cn.yokumi.ourtrips.core.model.PatchField
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.model.UpdateTripRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 旅程编辑器仪器测试：新建/编辑表单校验、最小化 PATCH 生成、错误展示以及二次确认删除。 */
@RunWith(AndroidJUnit4::class)
class TripEditorSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val samplePlaces = listOf(
        PlaceDTO(
            id = "plc_hz",
            spaceId = "spc_demo",
            name = "杭州",
            latitude = 30.27,
            longitude = 120.15,
            kind = "city",
            province = "浙江省",
            city = "杭州市",
            district = "",
            note = "",
            createdBy = "usr_test",
            updatedAt = "2026-01-01T00:00:00.000Z",
        ),
        PlaceDTO(
            id = "plc_sz",
            spaceId = "spc_demo",
            name = "苏州",
            latitude = 31.30,
            longitude = 120.58,
            kind = "city",
            province = "江苏省",
            city = "苏州市",
            district = "",
            note = "",
            createdBy = "usr_test",
            updatedAt = "2026-01-01T00:00:00.000Z",
        ),
    )

    private val existingTrip = TripDTO(
        id = "trp_edit",
        spaceId = "spc_demo",
        slug = "jiangnan",
        title = "江南小记",
        startDate = "2026-04-01",
        endDate = "2026-04-04",
        description = "原简介",
        color = "#d95d39",
        straightLegs = emptyList(),
        waypoints = emptyList(),
        createdBy = "usr_test",
        dayCount = 4,
        placeIds = listOf("plc_hz", "plc_sz"),
        momentIds = emptyList(),
        photoCount = 0,
        drivingKm = 0.0,
        totalKm = 0.0,
        segments = emptyList(),
    )

    @Test
    fun newTripDisablesSaveUntilTitleEnteredAndSubmitsRequest() {
        var created: CreateTripRequest? = null

        composeRule.setContent {
            OurTripsTheme {
                TripEditorSheetContent(
                    state = TripEditorUiState(),
                    places = samplePlaces,
                    availableYears = listOf(2026),
                    canDelete = false,
                    actions = TripEditorActions(onCreate = { created = it }),
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.trip_editor_title_new)).assertIsDisplayed()
        composeRule.onNodeWithTag("tripEditor.saveButton").assertIsNotEnabled()

        composeRule.onNodeWithTag("tripEditor.titleField").performTextInput("  秋日川西自驾  ")
        composeRule.onNodeWithTag("tripEditor.saveButton").assertIsEnabled().performClick()

        composeRule.runOnIdle {
            assertNotNull(created)
            assertEquals("秋日川西自驾", created?.title)
        }
    }

    @Test
    fun editingTripSendsMinimalPatchForModifiedFieldsOnly() {
        var updatedId: String? = null
        var updatedRequest: UpdateTripRequest? = null

        composeRule.setContent {
            OurTripsTheme {
                TripEditorSheetContent(
                    state = TripEditorUiState(editingTrip = existingTrip),
                    places = samplePlaces,
                    availableYears = listOf(2026),
                    canDelete = true,
                    actions = TripEditorActions(
                        onUpdate = { id, req ->
                            updatedId = id
                            updatedRequest = req
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.trip_editor_title_edit)).assertIsDisplayed()
        composeRule.onNodeWithTag("tripEditor.titleField").performTextClearance()
        composeRule.onNodeWithTag("tripEditor.titleField").performTextInput("江南春行")
        composeRule.onNodeWithTag("tripEditor.saveButton").performClick()

        composeRule.runOnIdle {
            assertEquals("trp_edit", updatedId)
            assertEquals(PatchField.Value("江南春行"), updatedRequest?.title)
            assertEquals(PatchField.Unchanged, updatedRequest?.startDate)
            assertEquals(PatchField.Unchanged, updatedRequest?.endDate)
            assertEquals(PatchField.Unchanged, updatedRequest?.description)
            assertEquals(PatchField.Unchanged, updatedRequest?.color)
        }
    }

    @Test
    fun deleteTripShowsConfirmationDialogAndInvokesCallback() {
        var deletedId: String? = null

        composeRule.setContent {
            OurTripsTheme {
                TripEditorSheetContent(
                    state = TripEditorUiState(editingTrip = existingTrip),
                    places = emptyList(),
                    availableYears = listOf(2026),
                    canDelete = true,
                    actions = TripEditorActions(onDelete = { deletedId = it }),
                )
            }
        }

        composeRule.onNode(hasText(context.getString(R.string.trip_delete_action)))
            .performScrollTo()
            .performClick()

        composeRule.onNodeWithText(
            context.getString(R.string.trip_delete_confirm_body, existingTrip.title),
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_delete)).performClick()

        composeRule.runOnIdle {
            assertEquals("trp_edit", deletedId)
        }
    }

    @Test
    fun displaysServerErrorBannerWhenPresent() {
        composeRule.setContent {
            OurTripsTheme {
                TripEditorSheetContent(
                    state = TripEditorUiState(error = AppMessage.Plain("保存旅程失败")),
                    places = emptyList(),
                    availableYears = listOf(2026),
                    canDelete = false,
                    actions = TripEditorActions(),
                )
            }
        }

        composeRule.onNodeWithText("保存旅程失败").assertIsDisplayed()
    }
}
