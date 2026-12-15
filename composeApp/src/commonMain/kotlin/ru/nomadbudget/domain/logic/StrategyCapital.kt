package ru.nomadbudget.domain.logic

import kotlin.math.pow
import kotlin.math.roundToLong

enum class CapitalPolicy(val title: String, val mortgagePercent: Int?) {
    INVEST("Инвестировать", 0),
    MORTGAGE("Погасить ипотеку", 100),
    HYBRID("Совмещать", null),
}

data class CapitalOutcome(
    val policy: CapitalPolicy,
    val result: StrategyResult,
    val liquid: Long,
    val mortgageDebt: Long,
    val net: Long,
    val interest: Long,
    val investmentResult: Long,
    val nextPayment: Long,
    val mortgageFinish: Int?,
)

data class CapitalSensitivity(
    val returnPercent: Double,
    val outcomes: List<CapitalOutcome>,
)

object StrategyCapital {
    fun compare(snapshot: StrategySnapshot, settings: StrategySettings): List<CapitalOutcome> =
        CapitalPolicy.entries.map { policy ->
            val allocation = policy.mortgagePercent ?: settings.mortgagePercent.coerceIn(0, 100)
            val result = StrategyForecast.calculate(snapshot, settings.copy(mortgagePercent = allocation))
            val end = result.rows.lastOrNull()
            val mortgageIds = snapshot.debts.mapNotNull { debt ->
                debt.id.takeIf { !debt.isClosed && debt.principalRemaining.minor > 0L && settings.loans[it]?.role == DebtRole.MORTGAGE }
            }.toSet()
            val mortgageBalance = end?.payments?.filter { it.id in mortgageIds }?.sumOf { it.remaining } ?: 0L
            val mortgageFinish = result.rows.indexOfFirst { row ->
                row.payments.filter { it.id in mortgageIds }.all { it.remaining == 0L }
            }.takeIf { mortgageIds.isNotEmpty() && it >= 0 }?.plus(1)
            CapitalOutcome(
                policy = policy,
                result = result,
                liquid = end?.liquid ?: 0L,
                mortgageDebt = mortgageBalance,
                net = end?.net ?: 0L,
                interest = result.interest,
                investmentResult = result.rows.sumOf { it.earnings },
                nextPayment = end?.nextPayment ?: 0L,
                mortgageFinish = mortgageFinish,
            )
        }

    fun sensitivity(snapshot: StrategySnapshot, settings: StrategySettings, rates: List<Double>): List<CapitalSensitivity> =
        rates.filter { it.isFinite() && it >= -100.0 }.distinct().map { rate ->
            CapitalSensitivity(rate, compare(snapshot, settings.copy(returnPercent = rate)))
        }

    fun breakEvenReturn(snapshot: StrategySnapshot, settings: StrategySettings): Double? {
        if (snapshot.debts.none { settings.loans[it.id]?.role == DebtRole.MORTGAGE }) return null
        fun difference(rate: Double): Double? {
            val outcomes = compare(snapshot, settings.copy(returnPercent = rate))
            if (outcomes.any { it.result.error != null || it.result.rows.isEmpty() }) return null
            return outcomes[0].net.toDouble() - outcomes[1].net.toDouble()
        }
        val points = listOf(-90.0, -50.0, 0.0, 25.0, 50.0, 100.0)
        val values = points.map { difference(it) ?: return null }
        val increasing = values.zipWithNext().all { (a, b) -> b >= a }
        val decreasing = values.zipWithNext().all { (a, b) -> b <= a }
        if (!increasing && !decreasing) return null
        if (values.all { it == 0.0 }) return null
        val interval = values.zipWithNext().indexOfFirst { (a, b) -> a == 0.0 || b == 0.0 || (a < 0.0 && b > 0.0) || (a > 0.0 && b < 0.0) }
        if (interval < 0) return null
        var low = points[interval]
        var high = points[interval + 1]
        val lowValue = values[interval]
        if (lowValue == 0.0) return low
        if (values[interval + 1] == 0.0) return high
        repeat(24) {
            val middle = (low + high) / 2.0
            val value = difference(middle) ?: return null
            if ((value < 0.0) == (lowValue < 0.0)) low = middle else high = middle
        }
        return (low + high) / 2.0
    }

    fun monthlyPayout(capital: Long, payoutPercent: Double): Long? =
        if (capital < 0L || !payoutPercent.isFinite() || payoutPercent <= 0.0) null
        else safeAmount(capital.toDouble() * payoutPercent / 1200.0)

    fun targetCapital(monthlyGoal: Long, payoutPercent: Double): Long? =
        if (monthlyGoal < 0L || !payoutPercent.isFinite() || payoutPercent <= 0.0) null
        else safeAmount(monthlyGoal.toDouble() * 1200.0 / payoutPercent)

    fun realAmount(nominal: Long, inflationPercent: Double, month: Int): Long? {
        if (!inflationPercent.isFinite() || inflationPercent <= -100.0 || month < 0) return null
        return safeAmount(nominal / (1.0 + inflationPercent / 100.0).pow(month / 12.0))
    }

    fun targetMonth(result: StrategyResult, target: Long, inflationPercent: Double = 0.0): Int? {
        if (target <= 0L) return 0
        if (!inflationPercent.isFinite() || inflationPercent <= -100.0) return null
        return result.rows.withIndex().indexOfFirst { (index, row) ->
            val month = index + 1
            val adjusted = safeAmount(target * (1.0 + inflationPercent / 100.0).pow(month / 12.0))
            adjusted != null && row.invested >= adjusted
        }.takeIf { it >= 0 }?.plus(1)
    }

    private fun safeAmount(value: Double): Long? =
        value.takeIf { it.isFinite() && it >= Long.MIN_VALUE.toDouble() && it < Long.MAX_VALUE.toDouble() }?.roundToLong()
}
