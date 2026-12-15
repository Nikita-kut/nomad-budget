package ru.nomadbudget.domain.logic

import kotlinx.datetime.LocalDate
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Debt
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.domain.model.Period
import ru.nomadbudget.domain.model.RateTable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StrategySearchTest {
    private val date = LocalDate(2026, 1, 1)
    private val period = Period(date, LocalDate(2026, 2, 1))
    private val snapshot = StrategySnapshot(date, period, RateTable(emptyList()), 0, 0, 100_000, 60_000, 0, 0, emptyList(), emptyMap())

    private fun result(settings: StrategySettings): StrategyResult {
        val payment = settings.expenses ?: snapshot.expenses
        val row = StrategyMonth(period, 0, 0, emptyList(), payment, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false)
        return StrategyResult(List(12) { row })
    }

    @Test
    fun lockedValuesStayExactlyAsEntered() {
        val settings = StrategySettings(
            expenses = null,
            contribution = 700,
            bonusDebtPercent = 40,
            order = DebtOrder.MANUAL,
            locks = setOf(StrategySearch.EXPENSES, StrategySearch.CONTRIBUTION, StrategySearch.BONUS, StrategySearch.ORDER),
        )
        val visited = mutableListOf<StrategySettings>()
        val choice = StrategySearch.search(snapshot, settings, advanced = true) { _, candidate ->
            visited += candidate
            result(candidate)
        }
        assertNotNull(choice)
        assertEquals(settings, choice.settings)
        assertEquals(listOf(settings), visited)
    }

    @Test
    fun searchIsBoundedAndDeterministic() {
        val settings = StrategySettings(
            expenses = 60_000,
            contribution = 2_000,
            bonusDebtPercent = 50,
            profile = FlexProfile.AGGRESSIVE,
        )
        val first = StrategySearch.search(snapshot, settings, advanced = true, calculate = { _, candidate -> result(candidate) })
        val second = StrategySearch.search(snapshot, settings, advanced = true, calculate = { _, candidate -> result(candidate) })
        assertNotNull(first)
        assertEquals(first, second)
        assertTrue(first.examined <= StrategySearch.MAX_CANDIDATES)
        assertEquals(42_000L, first.settings.expenses)
        assertEquals(snapshot.expenses, first.settings.essential)
        assertEquals(settings.income, first.settings.income)
        assertEquals(settings.returnPercent, first.settings.returnPercent)
        assertEquals(settings.loans, first.settings.loans)
    }

    @Test
    fun ordinarySearchKeepsBudgetAndAdvancedHonoursBothBounds() {
        val settings = StrategySettings(goal = StrategyGoal.PAYMENT, ranges = mapOf(
            StrategySearch.EXPENSES to StrategyRange(61_001, 61_001),
            StrategySearch.CONTRIBUTION to StrategyRange(70, 100),
            StrategySearch.BONUS to StrategyRange(37, 51),
        ))
        val ordinary = StrategySearch.search(snapshot, settings) { _, candidate ->
            assertEquals(settings.copy(order = candidate.order), candidate)
            result(candidate)
        }
        assertEquals(3, ordinary?.examined)
        val advanced = StrategySearch.search(snapshot, settings, advanced = true) { _, candidate ->
            assertEquals(61_001, candidate.expenses)
            assertTrue(candidate.contribution in 70..100)
            assertTrue(candidate.bonusDebtPercent in 37..51)
            result(candidate)
        }
        assertNotNull(advanced)
    }

    @Test
    fun noImplicitBudgetCutsAndNoDuplicateShortHorizonPayments() {
        val settings = StrategySettings(contribution = 500, bonusDebtPercent = 30)
        StrategySearch.search(snapshot, settings, advanced = true) { _, candidate ->
            assertEquals(settings.copy(order = candidate.order), candidate)
            result(candidate)
        }
        val short = result(settings).let { it.copy(rows = it.rows.take(4)) }
        assertEquals(snapshot.expenses, StrategySearch.score(short, StrategyGoal.PAYMENT))
    }

    @Test
    fun fullSearchCoversTenYearsWithoutChangingIncomeOrReserveRule() {
        val debts = List(4) { Debt("$it", "Кредит", Currency.RUB, Money.rub(300_000), Money.rub(5_000), 5.0 + it, 15) }
        val settings = StrategySettings(months = 120, order = DebtOrder.MANUAL, contribution = 1_000,
            bonusDebtPercent = 50, bonusMonths = setOf(3, 12), bonus = 2000, targetMonths = 1,
            ranges = mapOf(StrategySearch.EXPENSES to StrategyRange(50_000, 65_000),
                StrategySearch.CONTRIBUTION to StrategyRange(500, 1_500), StrategySearch.BONUS to StrategyRange(0, 100)))
        val choice = assertNotNull(StrategySearch.search(snapshot.copy(debts = debts), settings, advanced = true))
        assertEquals(108, choice.examined)
        val all = StrategySearch.search(snapshot.copy(debts = debts), settings.copy(compareReserveRules = true), advanced = true)
        assertEquals(324, all?.examined)
        assertEquals(120, choice.result.rows.size)
        assertEquals(settings.reserveRule, choice.settings.reserveRule)
        assertEquals(settings.income, choice.settings.income)
        assertEquals(settings.bonus, choice.settings.bonus)
    }

    @Test
    fun savedManualOrderParticipatesEvenWhenAnotherOrderIsActive() {
        val debts = listOf("a", "b", "c").map {
            val payment = if (it == "a") 150L else 400L
            val remaining = if (it == "a") 1000L else 5000L
            Debt(it, it, Currency.RUB, Money.rub(remaining + payment), Money.rub(payment), 0.0, 15)
        }
        val data = snapshot.copy(cash = 10950, income = 0, expenses = 0, debts = debts)
        val settings = StrategySettings(months = 1, goal = StrategyGoal.PAYMENT, loans = mapOf(
            "a" to StrategyLoan(rank = 2), "b" to StrategyLoan(rank = 0), "c" to StrategyLoan(rank = 1)))
        val winner = assertNotNull(StrategySearch.search(data, settings))
        assertEquals(DebtOrder.MANUAL, winner.settings.order)
        assertEquals(150L, winner.result.rows.single().nextPayment)
        val locked = settings.copy(locks = setOf(StrategySearch.ORDER))
        assertEquals(400L, StrategySearch.search(data, locked)?.result?.rows?.single()?.nextPayment)
    }

    @Test
    fun changingReserveRuleRequiresExplicitAdvancedOptIn() {
        for (advanced in listOf(false, true)) for (allow in listOf(false, true)) {
            val rules = mutableSetOf<ReserveRule>()
            val settings = StrategySettings(compareReserveRules = allow)
            StrategySearch.search(snapshot, settings, advanced) { _, candidate ->
                rules.add(candidate.reserveRule)
                result(candidate)
            }
            assertEquals(if (advanced && allow) ReserveRule.entries.toSet() else setOf(settings.reserveRule), rules)
        }
    }
}
