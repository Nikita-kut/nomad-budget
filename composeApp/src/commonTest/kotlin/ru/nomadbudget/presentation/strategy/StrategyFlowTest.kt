package ru.nomadbudget.presentation.strategy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.datetime.LocalDate
import ru.nomadbudget.domain.logic.BudgetLine
import ru.nomadbudget.domain.logic.StrategyForecast
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.model.*
import ru.nomadbudget.presentation.home.HomeState

class StrategyFlowTest {
    @Test
    fun midCycleFactsAreNotSpentOrReceivedTwice() {
        val today = LocalDate(2026, 12, 17)
        val state = HomeState(
            today, SalaryCycle.periodContaining(today, 5), loading = false, settings = UserSettings(periodStartDay = 5),
            accounts = listOf(Account("a", "A", Currency.RUB, AccountKind.CARD, false, Money.rub(5000))),
            categories = listOf(Category("i", "I", CategoryKind.INCOME), Category("e", "E", CategoryKind.EXPENSE)),
            budgetLines = listOf(BudgetLine("i", Money.rub(10000)), BudgetLine("e", Money.rub(6000))),
            rawTransactions = listOf(
                Transaction.Income("1", today, "a", Money.rub(3000), "i", Money.rub(3000), RateSource.MANUAL),
                Transaction.Expense("2", today, "a", Money.rub(2000), "e", null, Money.rub(2000), RateSource.MANUAL),
            ),
        )
        val snapshot = state.strategySnapshot().getOrThrow()
        val forecast = StrategyForecast.calculate(snapshot, StrategySettings(months = 2, buffer = 50000))
        assertNull(forecast.error)
        assertEquals(6000, snapshot.cash)
        assertEquals(7000, forecast.rows.first().income)
        assertEquals(4000, forecast.rows.first().expenses)
        assertEquals(9000, forecast.rows.first().cash)
        assertEquals(13000, forecast.rows.last().cash)
        assertEquals(LocalDate(2027, 1, 5), forecast.rows.last().period.start)
    }
}
