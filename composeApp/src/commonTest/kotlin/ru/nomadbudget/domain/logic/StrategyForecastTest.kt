package ru.nomadbudget.domain.logic

import kotlinx.datetime.LocalDate
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Debt
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.domain.model.RateTable
import ru.nomadbudget.domain.model.SalaryCycle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StrategyForecastTest {
    private fun debt(id: String, principal: Long, payment: Long, rate: Double = 0.0) =
        Debt(id, id, Currency.RUB, Money.rub(principal), Money.rub(payment), rate, 15)

    private fun snapshot(
        cash: Long = 0L,
        reserve: Long = 0L,
        income: Long = 0L,
        expenses: Long = 0L,
        debts: List<Debt> = emptyList(),
        funds: List<StrategyFund> = emptyList(),
        receivedIncome: Long = 0L,
        spentExpenses: Long = 0L,
        firstDue: Map<String, Long> = emptyMap(),
    ) = StrategySnapshot(
        LocalDate(2026, 12, 14), SalaryCycle.periodContaining(LocalDate(2026, 12, 14), 5),
        RateTable(emptyList()), cash, reserve, income, expenses, receivedIncome, spentExpenses,
        debts, firstDue, funds
    )

    @Test
    fun firstPeriodOverridesSubtractExecutedAndKeepInitialCashOnce() {
        val result = StrategyForecast.calculate(snapshot(cash = 70, receivedIncome = 30, spentExpenses = 20),
            StrategySettings(months = 2, income = 100, expenses = 50, buffer = 1_000))
        assertEquals(listOf(70L, 100L), result.rows.map { it.income })
        assertEquals(listOf(30L, 50L), result.rows.map { it.expenses })
        assertEquals(listOf(110L, 160L), result.rows.map { it.cash })
        assertEquals(5, result.rows[1].period.start.day)
    }

    @Test
    fun uncoveredDeficitStopsBeforeFalsePayment() {
        val input = snapshot(cash = 10, reserve = 5, expenses = 20, debts = listOf(debt("a", 100, 10)))
        val stopped = StrategyForecast.calculate(input, StrategySettings(months = 2))
        assertTrue(stopped.rows.isEmpty())
        assertEquals(20L, stopped.deficit)
        val covered = StrategyForecast.calculate(input, StrategySettings(months = 2, useReserve = true))
        assertTrue(covered.rows.isEmpty())
        assertEquals(15L, covered.deficit)
    }

    @Test
    fun reserveCoversShortfallOnlyWhenEnabled() {
        val input = snapshot(reserve = 100, expenses = 40)
        assertTrue(StrategyForecast.calculate(input, StrategySettings(months = 1)).rows.isEmpty())
        val row = StrategyForecast.calculate(input, StrategySettings(months = 1, useReserve = true)).rows.single()
        assertEquals(60L, row.reserve)
        assertEquals(0L, row.cash)
        assertEquals(-40L, row.reserveChange)
    }

    @Test
    fun fundCoverageIsCappedAndContributionIsInternal() {
        val input = snapshot(cash = 100, expenses = 50,
            funds = listOf(StrategyFund(20, 10, 10, 40, 40)))
        val row = StrategyForecast.calculate(input, StrategySettings(months = 1, buffer = 1_000)).rows.single()
        assertEquals(50L, row.expenses)
        assertEquals(0L, row.funds)
        assertEquals(70L, row.cash)
        val funded = StrategyForecast.calculate(snapshot(cash = 100,
            funds = listOf(StrategyFund(0, 20, 20, 0, 0))), StrategySettings(months = 1, buffer = 0, target = 200)).rows.single()
        assertEquals(20L, funded.funds)
        assertEquals(80L, funded.reserve + funded.cash)
    }

    @Test
    fun earlyBudgetFlowsToNextDebtAndScheduleDebtStillPays() {
        val input = snapshot(cash = 100, debts = listOf(debt("a", 20, 5), debt("b", 80, 5), debt("c", 50, 5)))
        val settings = StrategySettings(months = 1, order = DebtOrder.MANUAL,
            loans = mapOf("a" to StrategyLoan(rank = 1), "b" to StrategyLoan(rank = 2),
                "c" to StrategyLoan(role = DebtRole.SCHEDULE)))
        val row = StrategyForecast.calculate(input, settings).rows.single()
        assertEquals(listOf("a", "b"), row.earlyOrder)
        assertEquals(listOf(15L, 70L, 0L), row.payments.map { it.early })
        assertEquals(5L, row.payments[2].regular)
        assertEquals(0L, row.cash)
        assertEquals(45L, row.payments[2].remaining)
    }

    @Test
    fun bufferProtectsAccumulatedCashFromEarlyRepayment() {
        val input = snapshot(cash = 100, debts = listOf(debt("a", 100, 10)))
        val row = StrategyForecast.calculate(input, StrategySettings(months = 1, buffer = 60)).rows.single()
        assertEquals(30L, row.early)
        assertEquals(60L, row.cash)
    }

    @Test
    fun reservePoliciesAndDynamicGoalGatePhaseTwo() {
        val input = snapshot(cash = 100, debts = listOf(debt("a", 20, 10)))
        val first = StrategyForecast.calculate(input, StrategySettings(months = 1, reserveRule = ReserveRule.FIRST,
            target = 50)).rows.single()
        assertEquals(50L, first.reserve)
        assertEquals(10L, first.early)
        val parallel = StrategyForecast.calculate(input, StrategySettings(months = 1, reserveRule = ReserveRule.PARALLEL,
            contribution = 10, target = 50)).rows.single()
        assertEquals(10L, parallel.reserve)
        assertEquals(10L, parallel.early)
        val twoSteps = StrategyForecast.calculate(input, StrategySettings(months = 1, reserveRule = ReserveRule.TWO_STEPS,
            floor = 80, target = 90)).rows.single()
        assertEquals(80L, twoSteps.reserve)
        assertEquals(10L, twoSteps.early)
        val dynamic = StrategyForecast.calculate(snapshot(cash = 100, reserve = 10,
            debts = listOf(debt("a", 20, 10))), StrategySettings(months = 1, targetMonths = 1,
            reserveRule = ReserveRule.FIRST)).rows.single()
        assertTrue(dynamic.phaseTwo)
    }

    @Test
    fun minimumReserveDoesNotClampTargetOutsideTwoSteps() {
        val input = snapshot(cash = 100, debts = listOf(debt("a", 20, 10)))
        for (rule in listOf(ReserveRule.FIRST, ReserveRule.PARALLEL)) {
            val settings = StrategySettings(months = 1, reserveRule = rule, contribution = 100, floor = 80, target = 50)
            assertEquals(50L, StrategyForecast.calculate(input, settings).rows.single().reserve)
        }
        val twoSteps = StrategyForecast.calculate(input,
            StrategySettings(months = 1, reserveRule = ReserveRule.TWO_STEPS, contribution = 100, floor = 80, target = 50)).rows.single()
        assertEquals(80L, twoSteps.reserve)
    }

    @Test
    fun mortgageStartsAfterPriorityAndInvestmentPayoutStaysInCash() {
        val input = snapshot(cash = 100, debts = listOf(debt("a", 20, 10), debt("m", 50, 10)))
        val row = StrategyForecast.calculate(input, StrategySettings(months = 1, mortgagePercent = 50,
            loans = mapOf("m" to StrategyLoan(role = DebtRole.MORTGAGE)))).rows.single()
        assertTrue(row.phaseTwo)
        assertEquals(35L, row.payments[1].early)
        assertEquals(35L, row.investedChange)
        assertEquals(10L, row.payments[1].regular)
        val payout = StrategyForecast.calculate(snapshot(), StrategySettings(months = 1, invested = 1200,
            payoutPercent = 12.0, withdraw = true)).rows.single()
        assertEquals(12L, payout.payout)
        assertEquals(12L, payout.cash)
        assertEquals(1188L, payout.invested)
        assertEquals(0L, payout.investedChange)
    }

    @Test
    fun reducingPaymentChangesNextDueWhileReducingTermKeepsIt() {
        val input = snapshot(cash = 5000, debts = listOf(debt("a", 20000, 2000)))
        val term = StrategyForecast.calculate(input, StrategySettings(months = 2, buffer = 2000)).rows
        val payment = StrategyForecast.calculate(input, StrategySettings(months = 2, buffer = 2000,
            loans = mapOf("a" to StrategyLoan(reducePayment = true)))).rows
        assertEquals(2000L, term[1].payments.single().regular)
        assertTrue(payment[1].payments.single().regular < 2000L)
    }

    @Test
    fun negativeReturnReducesPortfolioWithoutNegativeBalance() {
        val row = StrategyForecast.calculate(snapshot(), StrategySettings(months = 1, invested = 1200,
            returnPercent = -100.0)).rows.single()
        assertEquals(0L, row.invested)
        assertEquals(-1200L, row.earnings)
    }

    @Test
    fun bonusShareFillsReserveOnlyToTarget() {
        val row = StrategyForecast.calculate(snapshot(), StrategySettings(months = 1, bonus = 100,
            bonusMonths = setOf(1), bonusDebtPercent = 40, target = 50,
            reserveRule = ReserveRule.PARALLEL)).rows.single()
        assertEquals(50L, row.reserve)
        assertEquals(50L, row.invested)
        assertEquals(100L, row.income)
    }

    @Test
    fun debtInterestAndPocketBalanceFollowMonthlyEquation() {
        val input = snapshot(cash = 2000, debts = listOf(debt("a", 12000, 1120, 12.0)))
        val row = StrategyForecast.calculate(input, StrategySettings(months = 1, buffer = 2000)).rows.single()
        assertEquals(120L, row.payments.single().interest)
        assertEquals(11000L, row.debt)
        assertEquals(880L, row.cash)
        assertEquals(2000L - row.regular - row.early, row.cash + row.reserve + row.invested + row.funds)
    }

    @Test
    fun identicalInputsAreStableAndForeignDebtIsBlocked() {
        val input = snapshot(cash = 50, debts = listOf(debt("a", 100, 10)))
        val settings = StrategySettings(months = 3, buffer = 10)
        assertEquals(StrategyForecast.calculate(input, settings), StrategyForecast.calculate(input, settings))
        assertEquals(100L, input.debts.single().principalRemaining.minor)
        val foreign = debt("x", 100, 10).copy(currency = Currency.USD,
            principalRemaining = Money(100, Currency.USD), monthlyPayment = Money(10, Currency.USD),
            extraPayment = Money.zero(Currency.USD), writtenOff = Money.zero(Currency.USD))
        assertNotNull(StrategyForecast.calculate(snapshot(debts = listOf(foreign)), settings).error)
    }

    @Test
    fun longHorizonConservesEveryPocketAcrossPolicyChanges() {
        val input = snapshot(cash = 25000, reserve = 55000, income = 30000, expenses = 13000,
            funds = listOf(StrategyFund(4000, 2000, 1000, 3000, 1700)),
            debts = listOf(debt("a", 70000, 6000, 15.0), debt("b", 350000, 4000, 5.0)))
        for (order in DebtOrder.entries) for (rule in ReserveRule.entries) {
            val settings = StrategySettings(months = 120, reserveRule = rule, order = order,
                contribution = 3000, targetMonths = 2, buffer = 5000, returnPercent = -3.0,
                bonus = 5000, bonusMonths = setOf(2), raise = 1000, mortgagePercent = 50,
                loans = mapOf("b" to StrategyLoan(role = DebtRole.MORTGAGE)))
            val result = StrategyForecast.calculate(input, settings)
            assertEquals(120, result.rows.size, result.error)
            var assets = input.cash + input.reserve + input.funds.sumOf { it.balance }
            var principal = input.debts.sumOf { it.principalRemaining.minor }
            for (row in result.rows) {
                assets += row.income - row.expenses - row.regular - row.early + row.earnings
                principal -= row.regular + row.early - row.payments.sumOf { it.interest }
                assertEquals(assets, row.liquid + row.funds)
                assertEquals(principal, row.debt)
                assertTrue(listOf(row.cash, row.reserve, row.invested, row.funds, row.debt).all { it >= 0 })
            }
        }
    }

    @Test
    fun alreadyPaidAndChangedPaymentAreAppliedOnce() {
        val changed = debt("d", 30000, 5000, 12.0).copy(paymentChanges = listOf(
            ru.nomadbudget.domain.model.PaymentChange(LocalDate(2027, 1, 10), Money.rub(4000))))
        val input = snapshot(cash = 20000, debts = listOf(changed), firstDue = mapOf("d" to 0L))
        val rows = StrategyForecast.calculate(input, StrategySettings(months = 2, buffer = 20000)).rows
        assertEquals(0, rows.first().regular)
        assertEquals(4000, rows.first().nextPayment)
        assertEquals(4000, rows.last().regular)
        assertEquals(26300, rows.last().debt)
    }

    @Test
    fun excessReserveAndPortfolioWithdrawalsRemainAvailable() {
        val rows = StrategyForecast.calculate(snapshot(reserve = 1000), StrategySettings(
            months = 3, invested = 12000, withdraw = true, payoutPercent = 12.0, target = 500)).rows
        assertEquals(1000, rows.last().reserve)
        assertEquals(rows.sumOf { it.payout }, rows.last().cash)
        assertEquals(12000, rows.last().cash + rows.last().invested)
    }

    @Test
    fun scheduledAndMortgageLoansDoNotCreatePriorityFinish() {
        val input = snapshot(cash = 100, debts = listOf(debt("a", 100, 10)))
        for (role in listOf(DebtRole.SCHEDULE, DebtRole.MORTGAGE)) {
            val result = StrategyForecast.calculate(input, StrategySettings(months = 1, loans = mapOf("a" to StrategyLoan(role))))
            assertEquals(90L, result.rows.single().debt)
            assertEquals(null, result.finish)
        }
    }

    @Test
    fun payoutsCoverCurrentExpensesWithoutReinvestingTheRemainder() {
        val settings = StrategySettings(months = 2, invested = 12000, payoutPercent = 12.0, withdraw = true)
        val result = StrategyForecast.calculate(snapshot(expenses = 100), settings)
        assertEquals(listOf(120L, 119L), result.rows.map { it.payout })
        assertEquals(listOf(20L, 39L), result.rows.map { it.cash })
        assertEquals(listOf(11880L, 11761L), result.rows.map { it.invested })
        assertTrue(result.rows.all { it.investedChange == 0L })
        assertEquals(10L, StrategyForecast.calculate(snapshot(expenses = 130), settings).deficit)
        assertEquals(100L, StrategyForecast.calculate(snapshot(expenses = 100), settings.copy(withdraw = false)).deficit)
    }
}
