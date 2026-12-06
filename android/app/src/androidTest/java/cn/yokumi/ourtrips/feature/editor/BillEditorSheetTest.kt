package cn.yokumi.ourtrips.feature.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.CreateBillRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 账单编辑器仪器测试：空金额禁用、零金额拦截提示、支出/退款与币种切换提交。 */
@RunWith(AndroidJUnit4::class)
class BillEditorSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun saveButtonDisabledWhenAmountBlankAndRejectsZeroAmount() {
        var saved: CreateBillRequest? = null

        composeRule.setContent {
            OurTripsTheme {
                BillEditorSheetContent(
                    state = BillEditorUiState(defaultDateKey = "2026-05-01"),
                    trips = emptyList(),
                    actions = BillEditorActions(onSave = { saved = it }),
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.bill_editor_title)).assertIsDisplayed()
        composeRule.onNodeWithTag("billEditor.saveButton").assertIsNotEnabled()

        composeRule.onNodeWithTag("billEditor.amountField").performTextInput("0")
        composeRule.onNodeWithTag("billEditor.saveButton").assertIsEnabled().performClick()

        composeRule.onNodeWithText(context.getString(R.string.bill_editor_invalid_amount)).assertIsDisplayed()
        composeRule.runOnIdle { assertNull(saved) }
    }

    @Test
    fun submitsRefundWithSelectedCurrencyAndDefaultTrip() {
        var saved: CreateBillRequest? = null

        composeRule.setContent {
            OurTripsTheme {
                BillEditorSheetContent(
                    state = BillEditorUiState(
                        defaultTripId = "trp_tokyo",
                        defaultDateKey = "2026-06-15",
                    ),
                    trips = emptyList(),
                    actions = BillEditorActions(onSave = { saved = it }),
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.bill_editor_kind_refund)).performClick()
        composeRule.onNodeWithText("JPY").performClick()
        composeRule.onNodeWithTag("billEditor.amountField").performTextInput("3200.5")
        composeRule.onNodeWithTag("billEditor.saveButton").performClick()

        composeRule.runOnIdle {
            assertNotNull(saved)
            assertEquals("trp_tokyo", saved?.tripId)
            assertEquals(BillKind.REFUND, saved?.kind)
            assertEquals("JPY", saved?.currency)
            assertEquals(3200.5, saved?.amount ?: 0.0, 0.001)
        }
    }

    @Test
    fun displaysErrorBannerFromState() {
        composeRule.setContent {
            OurTripsTheme {
                BillEditorSheetContent(
                    state = BillEditorUiState(error = AppMessage.Plain("网络异常，账单未保存")),
                    trips = emptyList(),
                    actions = BillEditorActions(),
                )
            }
        }

        composeRule.onNodeWithText("网络异常，账单未保存").assertIsDisplayed()
    }
}
