package ru.nomadbudget.domain.logic

import kotlinx.datetime.LocalDate
import ru.nomadbudget.domain.model.DefaultRates
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Debt
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.domain.model.Period
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StrategyCapitalTest {
    @Test
    fun monthlyPayout_andRequiredCapital_useMinorUnits() {
        assertEquals(10_000L, StrategyCapital.monthlyPayout(1_200_000L, 10.0))
        assertEquals(2_400_000L, StrategyCapital.targetCapital(20_000L, 10.0))
        assertNull(StrategyCapital.targetCapital(20_000L, 0.0))
        assertNull(StrategyCapital.targetCapital(20_000L, -1.0))
        assertNull(StrategyCapital.monthlyPayout(1_200_000L, 0.0))
    }

    @Test
    fun realValue_andTargetMonth_observeInflationAndOneBasedMonths() {
        assertEquals(100_000L, StrategyCapital.realAmount(110_000L, 10.0, 12))
        assertNull(StrategyCapital.realAmount(100_000L, -100.0, 12))
        val rows = listOf(90_000L, 100_000L, 110_000L).mapIndexed { index, invested ->
            StrategyMonth(
                period = Period(LocalDate(2026, index + 1, 1), LocalDate(2026, index + 2, 1)),
                income = 0L,
                expenses = 0L,
                payments = emptyList(),
                nextPayment = 0L,
                selectedDebt = 0L,
                cash = 0L,
                funds = 0L,
                reserve = 0L,
                reserveChange = 0L,
                invested = invested,
                investedChange = 0L,
                earnings = 0L,
                payout = 0L,
                fundChange = 0L,
                phaseTwo = true,
            )
        }
        assertEquals(2, StrategyCapital.targetMonth(StrategyResult(rows), 100_000L))
        assertEquals(3, StrategyCapital.targetMonth(StrategyResult(rows), 100_000L, 12.0))
        assertEquals(0, StrategyCapital.targetMonth(StrategyResult(rows), 0L))
        assertNull(StrategyCapital.targetMonth(StrategyResult(rows), 200_000L))
    }

    @Test
    fun equalPolicies_haveEqualForecastAtZeroMortgageShare() {
        val today = LocalDate(2026, 1, 1)
        val snapshot = StrategySnapshot(
            today = today,
            period = Period(today, LocalDate(2026, 2, 1)),
            rates = DefaultRates.table(),
            cash = 100_000L,
            reserve = 0L,
            income = 20_000L,
            expenses = 10_000L,
            receivedIncome = 20_000L,
            spentExpenses = 10_000L,
            debts = emptyList(),
            firstDue = emptyMap(),
        )
        val settings = StrategySettings(months = 3, invested = 50_000L, returnPercent = 0.0, mortgagePercent = 0)
        val outcomes = StrategyCapital.compare(snapshot, settings)
        assertEquals(outcomes[0].result, outcomes[2].result)
        assertEquals(outcomes[0].net, outcomes[2].net)
        assertNull(StrategyCapital.breakEvenReturn(snapshot, settings))
        assertTrue(StrategyCapital.sensitivity(snapshot, settings, listOf(-5.0, 0.0, 0.0, 10.0)).size == 3)
    }

    @Test
    fun zeroRates_equalNetWorthAcrossMortgagePolicies() {
        val today = LocalDate(2026, 1, 1)
        val debt = Debt("loan", "Ипотека", Currency.RUB, Money.rub(50_000L), Money.rub(10_000L), 0.0, 1)
        val snapshot = StrategySnapshot(
            today = today,
            period = Period(today, LocalDate(2026, 2, 1)),
            rates = DefaultRates.table(),
            cash = 0L,
            reserve = 0L,
            income = 100_000L,
            expenses = 0L,
            receivedIncome = 0L,
            spentExpenses = 0L,
            debts = listOf(debt),
            firstDue = mapOf("loan" to 10_000L),
        )
        val settings = StrategySettings(months = 2, loans = mapOf("loan" to StrategyLoan(role = DebtRole.MORTGAGE)))
        val outcomes = StrategyCapital.compare(snapshot, settings)
        assertEquals(0L, outcomes[0].interest)
        assertEquals(30_000L, outcomes[0].mortgageDebt)
        assertEquals(0L, outcomes[1].mortgageDebt)
        assertEquals(outcomes[0].net, outcomes[1].net)
        assertEquals(outcomes[1].net, outcomes[2].net)
        assertEquals(150_000L, outcomes[0].net)
        assertEquals(150_000L, outcomes[1].net)
    }
}
