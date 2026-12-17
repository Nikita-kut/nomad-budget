package ru.nomadbudget.presentation.strategy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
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
import ru.nomadbudget.presentation.format.MoneyFormat
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Money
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
            val field = onNode(hasText("Доход в месяц, RUB") and hasSetTextAction()).fetchSemanticsNode().size.width
            val hint = onNodeWithTag("strategy-info-Доход в месяц").fetchSemanticsNode().size.width
            val choice = onNodeWithTag("strategy-choice-Месяцев прогноза").fetchSemanticsNode().size.width
            val choiceHint = onNodeWithTag("strategy-info-Месяцев прогноза").fetchSemanticsNode().size.width
            val minFieldShare = if (cardWidth >= 620.dp) 0.35f else 0.8f
            assertTrue(field + hint >= card * minFieldShare, "Width for $cardWidth: card=$card, field=$field, hint=$hint")
            assertTrue(card - field - hint in 0..card / 2 + 32, "Overflow for $cardWidth: card=$card, field=$field")
            assertTrue(card - choice - choiceHint in 0..card / 6, "Choice width for $cardWidth: card=$card, choice=$choice")
        }
    }

    @Test
    fun parametersExplainMinimumExpenses() = runComposeUiTest {
        val date = LocalDate(2026, 12, 15)
        val snapshot = StrategySnapshot(date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            0, 0, 10000, 4000, 0, 0, emptyList(), emptyMap())
        setContent { AppTheme { StrategyInputs(snapshot, StrategySettings(), {}) } }
        onNodeWithTag("strategy-info-Минимальные расходы").performClick()
        onNodeWithText("Обязательные повседневные траты, если доход временно пропадёт", substring = true).assertExists()
        onNodeWithText("Понятно").performClick()
        onNodeWithText("Обязательные повседневные траты, если доход временно пропадёт", substring = true).assertDoesNotExist()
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
    fun reserveModeHidesUnusedFields() = runComposeUiTest {
        val date = LocalDate(2026, 12, 15)
        val snapshot = StrategySnapshot(date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            0, 0, 10000, 4000, 0, 0, emptyList(), emptyMap())
        val settings = mutableStateOf(StrategySettings(reserveRule = ru.nomadbudget.domain.logic.ReserveRule.TWO_STEPS))
        setContent {
            AppTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    StrategyInputs(snapshot, settings.value, change = { settings.value = it })
                }
            }
        }
        onNodeWithTag("strategy-info-Минимум резерва").performScrollTo().assertExists()
        onNodeWithTag("strategy-info-Пополнение в месяц").assertExists()

        onNodeWithText("Сначала резерв").performScrollTo().performClick()
        onNodeWithTag("strategy-info-Минимум резерва").assertDoesNotExist()
        onNodeWithTag("strategy-info-Пополнение в месяц").assertDoesNotExist()
        onNodeWithTag("strategy-info-Цель резерва").assertExists()

        onNodeWithText("Параллельно").performScrollTo().performClick()
        onNodeWithTag("strategy-info-Минимум резерва").assertDoesNotExist()
        onNodeWithTag("strategy-info-Пополнение в месяц").assertExists()
    }

    @Test
    fun reserveAmountOrMonthsKeepsSingleRepresentation() = runComposeUiTest {
        val date = LocalDate(2026, 12, 15)
        val snapshot = StrategySnapshot(date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            0, 0, 10000, 4000, 0, 0, emptyList(), emptyMap())
        val settings = mutableStateOf(StrategySettings(targetMonths = 6))
        setContent {
            AppTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    StrategyInputs(snapshot, settings.value, change = { settings.value = it })
                }
            }
        }
        val equivalent = "≈ ${MoneyFormat.format(Money(24000, Currency.RUB))} по текущим платежам · ${MoneyFormat.format(Money(4000, Currency.RUB))} в месяц"
        onNodeWithText(equivalent, substring = true).performScrollTo().assertExists()

        onAllNodesWithText("Суммой").onLast().performScrollTo().performClick()
        assertEquals(null, settings.value.targetMonths)
        assertEquals(24000L, settings.value.target)

        onNodeWithText("Цель резерва, RUB").performScrollTo().performTextClearance()
        onNodeWithText("Цель резерва, RUB").performTextInput("300")
        assertEquals(30000L, settings.value.target)

        onAllNodesWithText("В месяцах").onLast().performScrollTo().performClick()
        assertEquals(8, settings.value.targetMonths)
        assertEquals(0L, settings.value.target)
    }

    @Test
    fun optionalIncomeCardStartsCollapsedAndConfirmsReset() = runComposeUiTest {
        val date = LocalDate(2026, 12, 15)
        val snapshot = StrategySnapshot(date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            0, 0, 10000, 4000, 0, 0, emptyList(), emptyMap())
        val settings = mutableStateOf(StrategySettings())
        setContent {
            AppTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    StrategyInputs(snapshot, settings.value, change = { settings.value = it })
                }
            }
        }
        onNodeWithTag("strategy-info-Повышение в месяц").assertDoesNotExist()
        onNodeWithTag("strategy-info-Длительность паузы").assertDoesNotExist()

        onNodeWithContentDescription("Изменения дохода").performScrollTo().performClick()
        onNodeWithTag("strategy-info-Повышение в месяц").assertExists()
        onNodeWithText("Повышение в месяц, RUB").performScrollTo().performTextClearance()
        onNodeWithText("Повышение в месяц, RUB").performTextInput("20000")
        assertEquals(2_000_000L, settings.value.raise)

        onNodeWithContentDescription("Изменения дохода").performScrollTo().performClick()
        onNodeWithText("Убрать").performClick()
        assertEquals(0L, settings.value.raise)
        onNodeWithTag("strategy-info-Повышение в месяц").assertDoesNotExist()
    }

    @Test
    fun debtsShowVisibleExplanations() = runComposeUiTest {
        val date = LocalDate(2026, 12, 15)
        val debt = ru.nomadbudget.domain.model.Debt(
            id = "d1", name = "Автокредит", currency = ru.nomadbudget.domain.model.Currency.RUB,
            principalRemaining = ru.nomadbudget.domain.model.Money(300000, ru.nomadbudget.domain.model.Currency.RUB),
            monthlyPayment = ru.nomadbudget.domain.model.Money(15000, ru.nomadbudget.domain.model.Currency.RUB),
            ratePercent = 14.5,
            payDay = 10,
        )
        val snapshot = StrategySnapshot(date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            0, 0, 10000, 4000, 0, 0, listOf(debt), mapOf("d1" to 15000L))
        val settings = mutableStateOf(StrategySettings())
        setContent {
            AppTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    StrategyDebts(snapshot, settings.value, change = { settings.value = it })
                }
            }
        }
        onNodeWithText("Сначала гасим самый дорогой кредит по процентной ставке — обычно так меньше переплата за весь срок.").assertDoesNotExist()
        onNodeWithText("Самая высокая ставка").performScrollTo().performClick()
        onNodeWithText("Сначала гасим самый дорогой кредит по процентной ставке — обычно так меньше переплата за весь срок.").assertExists()
        onNodeWithText("Досрочные платежи идут сюда в первую очередь — после обязательных платежей и набора резерва по выбранному режиму.").performScrollTo().assertExists()
        onNodeWithText("К оплате в первом месяце", substring = true).assertDoesNotExist()
        onNodeWithText("Осталось по графику в этом периоде: ${MoneyFormat.format(Money(15000, Currency.RUB))}").assertExists()
    }

    @Test
    fun zeroMonthlyBaseKeepsAmountMode() = runComposeUiTest {
        val date = LocalDate(2026, 12, 15)
        val snapshot = StrategySnapshot(date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            0, 0, 10000, 0, 0, 0, emptyList(), emptyMap())
        val settings = mutableStateOf(StrategySettings(target = 50000))
        setContent {
            AppTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    StrategyInputs(snapshot, settings.value, change = { settings.value = it })
                }
            }
        }
        onAllNodesWithText("В месяцах").onLast().performScrollTo().assertIsNotEnabled()
        assertEquals(50000L, settings.value.target)
        assertEquals(null, settings.value.targetMonths)
    }

    @Test
    fun bonusWithoutMonthsShowsWarning() = runComposeUiTest {
        val date = LocalDate(2026, 12, 15)
        val snapshot = StrategySnapshot(date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            0, 0, 10000, 4000, 0, 0, emptyList(), emptyMap())
        val settings = mutableStateOf(StrategySettings(bonus = 100000))
        setContent {
            AppTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    StrategyInputs(snapshot, settings.value, change = { settings.value = it })
                }
            }
        }
        onNodeWithText("Премия пока не попадёт в прогноз", substring = true).performScrollTo().assertExists()
    }

    @Test
    fun zeroCashIsShownInCalendarDetails() = runComposeUiTest {
        val date = LocalDate(2026, 12, 15)
        val period = SalaryCycle.periodContaining(date, 5)
        val snapshot = StrategySnapshot(date, period, RateTable(emptyList()),
            0, 0, 10000, 4000, 0, 0, emptyList(), emptyMap())
        val row = ru.nomadbudget.domain.logic.StrategyMonth(
            period = period, income = 10000, expenses = 4000, payments = emptyList(),
            nextPayment = 0, selectedDebt = 0, cash = 0, funds = 0, reserve = 6000, reserveChange = 0,
            invested = 0, investedChange = 0, earnings = 0, payout = 0, fundChange = 0, phaseTwo = false,
        )
        setContent { AppTheme { StrategyMonthCard(snapshot, 0, row, ru.nomadbudget.domain.logic.DebtOrder.SAFETY) } }
        onNodeWithText("15.12 – 04.01.2027").performClick()
        onNodeWithText("${MoneyFormat.format(Money(0, Currency.RUB))} · нет свободного остатка").assertExists()
    }

    @Test
    fun deficitWithReserveOffersQuickEnable() = runComposeUiTest {
        val date = LocalDate(2026, 12, 15)
        val snapshot = StrategySnapshot(date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            0, 10000, 0, 4000, 0, 0, emptyList(), emptyMap())
        val store = StrategyStore(InMemoryStore()) { "demo" }
        setContent { AppTheme { StrategyEditor(snapshot, StrategySettings(income = 1000, expenses = 4000), false, "demo", store) } }
        onNodeWithText("В резерве достаточно денег, чтобы покрыть нехватку, но его использование отключено.").assertExists()
        onNodeWithText("Разрешить тратить резерв").performClick()
        onNodeWithText("Разрешить тратить резерв").assertDoesNotExist()
    }

    @Test
    fun insufficientReserveDoesNotPromiseFullCoverage() = runComposeUiTest {
        val date = LocalDate(2026, 12, 15)
        val snapshot = StrategySnapshot(date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            0, 1000, 0, 4000, 0, 0, emptyList(), emptyMap())
        val store = StrategyStore(InMemoryStore()) { "demo" }
        setContent { AppTheme { StrategyEditor(snapshot, StrategySettings(income = 1000, expenses = 4000), false, "demo", store) } }
        onNodeWithText("Разрешить тратить резерв").assertDoesNotExist()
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
        onNodeWithText("Тот же прогноз · Самая высокая ставка · Меньший остаток").assertExists()
        onNodeWithText("Режимы резерва").performClick()
        onNodeWithText("Текущий вариант · Два этапа").assertExists()
    }
}
