package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.ui.*
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Passing rates screen given a hand-made State: which Intent a tap sends, and that an ended year cannot be changed. No server. */
@OptIn(ExperimentalTestApi::class)
class AdminPassingRatesScreenTest {
    private val data = AdminPassingRatesData(
        defaultMark = 75,
        years = listOf(
            AdminPassingRateYear("Y1", "2025-2026", true, "2025-06-01", "2026-03-31", 75, false, listOf(AdminPassingRateTerm("T1", "Term 1", true, null, 75, false))),
            AdminPassingRateYear("Y0", "2024-2025", false, "2024-06-01", "2025-03-31", 70, true, emptyList()),
        ),
    )

    @Test
    fun tappingPlusOnTheCurrentYearSendsTheNextRateAndTappingATermOpensIt() = runComposeUiTest {
        val sent = mutableListOf<AdminPassingRatesIntent>()
        setContent { OpticTheme { AdminPassingRatesScreen(AdminPassingRatesState(loading = false, data = data), { sent += it }, {}) } }

        onNodeWithTag("rate:year:Y1:plus").performClick()
        onNodeWithTag("rate:term:T1").performClick()

        assertEquals(listOf<AdminPassingRatesIntent>(AdminPassingRatesIntent.ChangeYear("Y1", 76), AdminPassingRatesIntent.OpenTerm("T1")), sent)
    }

    @Test
    fun anEndedYearsStepperIsDisabled() = runComposeUiTest {
        setContent { OpticTheme { AdminPassingRatesScreen(AdminPassingRatesState(loading = false, data = data), {}, {}) } }

        onNodeWithTag("rate:year:Y0:minus").assertIsNotEnabled()
        onNodeWithTag("rate:year:Y0:plus").assertIsNotEnabled()
    }
}
