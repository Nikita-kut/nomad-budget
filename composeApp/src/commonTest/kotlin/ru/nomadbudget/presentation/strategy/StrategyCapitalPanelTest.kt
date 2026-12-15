package ru.nomadbudget.presentation.strategy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import ru.nomadbudget.domain.logic.CapitalPolicy
import ru.nomadbudget.domain.logic.CapitalSensitivity
import ru.nomadbudget.domain.logic.StrategyCapital
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.model.DefaultRates
import ru.nomadbudget.domain.model.Period

class StrategyCapitalPanelTest {
    @Test
    fun groupsIdenticalPoliciesAndKeepsDifferentPathsWithTheSameFinalAmounts() {
        val original = outcomes().first()
        val identical = original.copy(policy = CapitalPolicy.HYBRID)
        val rows = original.result.rows
        val firstMonth = rows.first().copy(invested = rows.first().invested + 1L)
        val different = original.copy(
            policy = CapitalPolicy.MORTGAGE,
            result = original.result.copy(rows = listOf(firstMonth) + rows.drop(1)),
        )

        val grouped = groupCapitalOutcomes(listOf(original, different, identical))
        assertEquals(listOf(listOf(original, identical), listOf(different)), grouped)
    }

    @Test
    fun groupsRatesOnlyWhenEachPolicyHasTheSameForecast() {
        val original = outcomes()
        val different = original.map { it.copy(result = it.result.copy(error = "Прогноз остановлен")) }

        val grouped = groupCapitalRates(
            listOf(CapitalSensitivity(0.0, original), CapitalSensitivity(8.0, different), CapitalSensitivity(10.0, original)),
        )

        assertEquals(listOf(original, different), grouped.keys.toList())
        assertEquals(listOf(listOf(0.0, 10.0), listOf(8.0)), grouped.values.toList())
    }

    private fun outcomes() = StrategyCapital.compare(
        StrategySnapshot(
            today = LocalDate(2026, 1, 1),
            period = Period(LocalDate(2026, 1, 1), LocalDate(2026, 2, 1)),
            rates = DefaultRates.table(),
            cash = 0L,
            reserve = 0L,
            income = 10_000L,
            expenses = 0L,
            receivedIncome = 0L,
            spentExpenses = 0L,
            debts = emptyList(),
            firstDue = emptyMap(),
        ),
        StrategySettings(months = 2),
    )
}
