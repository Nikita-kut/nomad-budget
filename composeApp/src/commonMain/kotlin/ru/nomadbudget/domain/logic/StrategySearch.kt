package ru.nomadbudget.domain.logic

object StrategySearch {
    const val EXPENSES = "expenses"
    const val CONTRIBUTION = "contribution"
    const val BONUS = "bonusDebtPercent"
    const val ORDER = "order"
    const val MAX_CANDIDATES = 324

    data class Choice(val settings: StrategySettings, val result: StrategyResult, val examined: Int)

    fun range(settings: StrategySettings, snapshot: StrategySnapshot, key: String): StrategyRange {
        settings.ranges[key]?.let {
            val maximum = if (key == BONUS) 100L else Long.MAX_VALUE
            return StrategyRange(it.min.coerceAtMost(it.max).coerceIn(0, maximum), it.max.coerceAtLeast(it.min).coerceIn(0, maximum))
        }
        val expenses = (settings.expenses ?: snapshot.expenses).coerceAtLeast(0)
        val profile = settings.profile ?: return when (key) {
            EXPENSES -> StrategyRange(expenses, expenses)
            CONTRIBUTION -> StrategyRange(settings.contribution, settings.contribution)
            BONUS -> settings.bonusDebtPercent.toLong().let { StrategyRange(it, it) }
            else -> StrategyRange(0, 0)
        }
        return when (key) {
            EXPENSES -> {
                val percent = when (profile) {
                    FlexProfile.COMFORT -> 95L
                    FlexProfile.MODERATE -> 85L
                    FlexProfile.AGGRESSIVE -> 70L
                }
                StrategyRange((expenses / 100) * percent + (expenses % 100) * percent / 100, expenses)
            }
            CONTRIBUTION -> {
                val current = settings.contribution.coerceAtLeast(0)
                val percent = when (profile) {
                    FlexProfile.COMFORT -> 100L
                    FlexProfile.MODERATE -> 75L
                    FlexProfile.AGGRESSIVE -> 50L
                }
                StrategyRange((current / 100) * percent + (current % 100) * percent / 100, current)
            }
            BONUS -> {
                val current = settings.bonusDebtPercent.coerceIn(0, 100).toLong()
                val min = when (profile) {
                    FlexProfile.COMFORT -> current
                    FlexProfile.MODERATE -> current / 2
                    FlexProfile.AGGRESSIVE -> 0L
                }
                StrategyRange(min, 100)
            }
            else -> StrategyRange(0, 0)
        }
    }

    fun withExpenses(snapshot: StrategySnapshot, settings: StrategySettings, expenses: Long): StrategySettings {
        val current = settings.expenses ?: snapshot.expenses
        if (expenses == current) return settings
        return settings.copy(expenses = expenses, essential = settings.essential ?: current)
    }

    fun orders(snapshot: StrategySnapshot, settings: StrategySettings): List<DebtOrder> {
        val ranks = snapshot.debts.mapNotNull { settings.loans[it.id]?.rank }
        val manual = ranks.size == snapshot.debts.size && ranks.distinct().size == ranks.size && ranks.size > 1
        return (listOf(settings.order) + DebtOrder.entries.filter { it != DebtOrder.MANUAL || manual }).distinct()
    }

    fun search(
        snapshot: StrategySnapshot,
        settings: StrategySettings,
        advanced: Boolean = false,
        calculate: (StrategySnapshot, StrategySettings) -> StrategyResult = StrategyForecast::calculate,
    ): Choice? {
        val expenseValues = values(settings, snapshot, EXPENSES, settings.expenses ?: snapshot.expenses, advanced)
        val contributionValues = values(settings, snapshot, CONTRIBUTION, settings.contribution, advanced)
        val bonusValues = values(settings, snapshot, BONUS, settings.bonusDebtPercent.toLong(), advanced)
        val orders = if (ORDER in settings.locks) listOf(settings.order) else orders(snapshot, settings)
        val rules = if (advanced && settings.compareReserveRules) {
            (listOf(settings.reserveRule) + ReserveRule.entries).distinct()
        } else listOf(settings.reserveRule)
        val candidates = mutableListOf<Pair<StrategySettings, StrategyResult>>()
        val seen = mutableSetOf<StrategySettings>()
        fun evaluate(candidate: StrategySettings) {
            if (candidates.size >= MAX_CANDIDATES || !seen.add(candidate)) return
            val result = calculate(snapshot, candidate)
            if (result.error == null && result.rows.isNotEmpty() && result.deficit <= 0) candidates += candidate to result
        }
        for (rule in rules) for (order in orders) for (expense in expenseValues) for (contribution in contributionValues) for (bonus in bonusValues) {
            if (seen.size >= MAX_CANDIDATES) break
            evaluate(withExpenses(snapshot, settings, expense).copy(
                reserveRule = rule,
                order = order,
                contribution = if (CONTRIBUTION in settings.locks) settings.contribution else contribution,
                bonusDebtPercent = if (BONUS in settings.locks) settings.bonusDebtPercent else bonus.toInt(),
            ))
        }
        if (candidates.isEmpty()) return null
        val paymentRanks = ranks(candidates.map { (_, result) -> payment(result) })
        val finishRanks = ranks(candidates.map { (_, result) -> result.finish?.toLong() ?: (settings.months + 1).toLong() })
        val interestRanks = ranks(candidates.map { (_, result) -> result.interest })
        val winningIndex = candidates.indices.minWithOrNull(compareBy<Int> { i ->
            score(candidates[i].second, settings.goal)
        }.thenBy { i -> paymentRanks[i] + finishRanks[i] + interestRanks[i] }) ?: return null
        val winner = candidates[winningIndex]
        return Choice(winner.first, winner.second, seen.size)
    }

    private fun values(settings: StrategySettings, snapshot: StrategySnapshot, key: String, current: Long, advanced: Boolean): List<Long> {
        if (!advanced || key in settings.locks) return listOf(current)
        val bounds = range(settings, snapshot, key)
        val middle = bounds.min + (bounds.max - bounds.min) / 2
        return listOf(if (current in bounds.min..bounds.max) current else middle, bounds.min, bounds.max).distinct()
    }

    fun score(result: StrategyResult, goal: StrategyGoal?): Long {
        if (result.error != null || result.rows.isEmpty()) return Long.MAX_VALUE
        return when (goal) {
            StrategyGoal.PAYMENT -> payment(result)
            StrategyGoal.FINISH -> result.finish?.toLong() ?: Long.MAX_VALUE - 1
            StrategyGoal.INTEREST -> result.interest
            null -> 0L
        }
    }

    fun checkpoints(months: Int) = listOf(3, 6, 12).filter { it <= months }.ifEmpty { listOf(months) }

    private fun payment(result: StrategyResult): Long = checkpoints(result.rows.size).sumOf { month ->
        result.rows[month - 1].nextPayment
    }

    private fun ranks(values: List<Long>): List<Int> = values.map { value -> values.count { it < value } }
}
