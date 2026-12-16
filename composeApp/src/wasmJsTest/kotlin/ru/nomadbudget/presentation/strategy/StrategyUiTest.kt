package ru.nomadbudget.presentation.strategy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import ru.nomadbudget.data.local.InMemoryStore
import ru.nomadbudget.data.local.StrategyStore
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.model.RateTable
import ru.nomadbudget.domain.repository.StrategyDraft
import ru.nomadbudget.domain.model.SalaryCycle
import ru.nomadbudget.presentation.format.AmountMask
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.presentation.theme.AppTheme

@OptIn(ExperimentalTestApi::class)
class StrategyUiTest {
    @Test
    fun strategySettingFillsAvailableCardWidth() = runComposeUiTest {
        val width = mutableStateOf(1000.dp)
        val date = LocalDate(2026, 12, 15)
        val snapshot = StrategySnapshot(date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            0, 0, 10000, 4000, 0, 0, emptyList(), emptyMap())
        setContent {
            AppTheme {
                Box(Modifier.requiredWidth(width.value).testTag("parameters-width")) {
                    StrategyInputs(snapshot, StrategySettings(), {})
                }
            }
        }
        for (cardWidth in listOf(1000.dp, 380.dp)) {
            runOnIdle { width.value = cardWidth }
            val card = onNodeWithTag("parameters-width").fetchSemanticsNode().size.width
            val field = onNode(hasText("Месяцев прогноза") and hasSetTextAction()).fetchSemanticsNode().size.width
            val hint = onNodeWithTag("strategy-info-Месяцев прогноза").fetchSemanticsNode().size.width
            val paddingAndGap = card - field - hint
            assertTrue(paddingAndGap in 0..card / 6, "Width for $cardWidth: card=$card, field=$field, hint=$hint")
        }
    }

    @Test
    fun parametersExplainMinimumExpenses() = runComposeUiTest {
        val date = LocalDate(2026, 12, 15)
        val snapshot = StrategySnapshot(date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            0, 0, 10000, 4000, 0, 0, emptyList(), emptyMap())
        setContent { AppTheme { StrategyInputs(snapshot, StrategySettings(), {}) } }
        onNodeWithTag("strategy-info-Минимальные расходы").performClick()
        onNodeWithText("Сколько нужно на обязательные повседневные траты при паузе дохода.").assertExists()
        onNodeWithText("Понятно").performClick()
        onNodeWithText("Сколько нужно на обязательные повседневные траты при паузе дохода.").assertDoesNotExist()
    }

    @Test
    fun bonusPeriodsAreSelectableByBudgetDates() = runComposeUiTest {
        val date = LocalDate(2026, 12, 15)
        val snapshot = StrategySnapshot(date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            0, 0, 10000, 4000, 0, 0, emptyList(), emptyMap())
        val selected = mutableStateOf(setOf(2))
        setContent { AppTheme { StrategyMonths(snapshot, selected.value, 3) { selected.value = it } } }
        onNodeWithText("Месяцы премии · 2 · 05.01 – 04.02.2027").performClick()
        onNodeWithText("1 · 15.12 – 04.01.2027").performClick()
        assertEquals(setOf(1, 2), selected.value)
        onNodeWithText("2 · 05.01 – 04.02.2027").performClick()
        assertEquals(setOf(1), selected.value)
    }

    @Test
    fun calendarOpensFromOverview() = runComposeUiTest {
        val date = LocalDate(2026, 12, 5)
        val snapshot = StrategySnapshot(date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            0, 0, 10000, 4000, 0, 0, emptyList(), emptyMap())
        val store = StrategyStore(InMemoryStore()) { "demo" }
        setContent { AppTheme { StrategyEditor(snapshot, StrategySettings(), false, "demo", store) } }
        onNodeWithTag(StrategyTags.HEADER).assertExists()
        onNodeWithText("Календарь").performClick()
        onNodeWithText("05.12 – 04.01.2027").performClick()
        onNodeWithText("Изменение резерва").assertExists()
    }

    @Test
    fun hiddenAmountIsAbsentFromEditor() = runComposeUiTest {
        val old = AmountMask.hidden
        try {
            AmountMask.hidden = true
            setContent { AppTheme { StrategyAmount("Резерв", 123400L, Currency.RUB) {} } }
            onNodeWithText("Резерв · •••", substring = true).assertExists()
            onNodeWithText("1234", substring = true).assertDoesNotExist()
        } finally {
            AmountMask.hidden = old
        }
    }

    @Test
    fun comparisonUsesCurrentHorizonAndDoesNotReplaceTheEditorOnGoalSelection() = runComposeUiTest {
        val date = LocalDate(2026, 12, 5)
        val snapshot = StrategySnapshot(date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            0, 0, 10000, 4000, 0, 0, emptyList(), emptyMap())
        val store = StrategyStore(InMemoryStore()) { "demo" }
        val draft = StrategyDraft("a", "Короткий", date.toString(), "RUB", 2, StrategySettings(months = 1, income = 12000))
        store.save("demo", draft)
        store.save("demo", draft.copy(id = "b", name = "Другой", base = "USD"))
        setContent { AppTheme { StrategyEditor(snapshot, StrategySettings(), true, "demo", store) } }
        onNodeWithText("Сравнение").performClick()
        onNode(hasText("Проценты") and hasClickAction()).performClick()
        onNodeWithText("Вернуть предыдущие параметры").assertDoesNotExist()
        onNodeWithText("Другой · другая базовая валюта").assertExists()
        onNodeWithText("Короткий").performClick()
        onAllNodesWithText("Черновик · Короткий").assertCountEquals(2)
        onAllNodesWithText("★ Проценты", substring = true).assertCountEquals(1)
        onAllNodesWithText("Платёж через 3 / 6 / 12 мес.", substring = true).assertCountEquals(1)
        onAllNodesWithText("нет выбранных долгов", substring = true).assertCountEquals(1)
        onNodeWithText("Тот же прогноз · Высокая ставка · Малый остаток").assertExists()
        onNodeWithText("Режимы резерва").performClick()
        onNodeWithText("Текущий вариант · Два этапа").assertExists()
    }
}
