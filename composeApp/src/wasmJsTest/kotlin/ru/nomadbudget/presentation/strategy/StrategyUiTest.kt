package ru.nomadbudget.presentation.strategy

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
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
        val draft = StrategyDraft("a", "Короткий", date.toString(), "RUB", 2, StrategySettings(months = 1))
        store.save("demo", draft)
        store.save("demo", draft.copy(id = "b", name = "Другой", base = "USD"))
        setContent { AppTheme { StrategyEditor(snapshot, StrategySettings(), true, "demo", store) } }
        onNodeWithText("Сравнение").performClick()
        onNodeWithText("Проценты").performClick()
        onNodeWithText("Вернуть предыдущие параметры").assertDoesNotExist()
        onNodeWithText("Другой · другая базовая валюта").assertExists()
        onNodeWithText("Короткий").performClick()
        onNodeWithText("Черновик · Короткий").assertExists()
        onAllNodesWithText("★ Проценты", substring = true).assertCountEquals(6)
        onAllNodesWithText("Платёж через 3 / 6 / 12 мес.", substring = true).assertCountEquals(6)
        onAllNodesWithText("нет выбранных долгов", substring = true).assertCountEquals(6)
    }
}
