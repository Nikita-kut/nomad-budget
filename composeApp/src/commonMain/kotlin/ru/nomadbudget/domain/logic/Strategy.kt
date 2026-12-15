package ru.nomadbudget.domain.logic

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import ru.nomadbudget.domain.model.Debt
import ru.nomadbudget.domain.model.FundTarget
import ru.nomadbudget.domain.model.Period
import ru.nomadbudget.domain.model.RateTable

data class StrategyFund(
    val balance: Long,
    val contribution: Long,
    val firstContribution: Long,
    val targetLimit: Long,
    val firstTargetLimit: Long,
    val target: FundTarget? = null,
    val categoryLimit: Long = targetLimit,
    val firstCategoryLimit: Long = firstTargetLimit,
)

data class StrategySnapshot(
    val today: LocalDate,
    val period: Period,
    val rates: RateTable,
    val cash: Long,
    val reserve: Long,
    val income: Long,
    val expenses: Long,
    val receivedIncome: Long,
    val spentExpenses: Long,
    val debts: List<Debt>,
    val firstDue: Map<String, Long>,
    val funds: List<StrategyFund> = emptyList(),
    val warnings: List<String> = emptyList(),
    val firstInterest: Map<String, Long> = emptyMap(),
    val reserveContributed: Long = 0L,
)

enum class DebtOrder { SAFETY, RATE, SMALLEST, MANUAL }
enum class ReserveRule { FIRST, PARALLEL, TWO_STEPS }
enum class DebtRole { PRIORITY, MORTGAGE, SCHEDULE }
enum class StrategyGoal { PAYMENT, FINISH, INTEREST }
enum class FlexProfile { COMFORT, MODERATE, AGGRESSIVE }

@Serializable
data class StrategyLoan(
    val role: DebtRole = DebtRole.PRIORITY,
    val reducePayment: Boolean = false,
    val rank: Int = 0,
    val limit: Long? = null,
    val fromMonth: Int = 1,
)

@Serializable
data class StrategySettings(
    val months: Int = 12,
    val income: Long? = null,
    val expenses: Long? = null,
    val essential: Long? = null,
    val buffer: Long = 0,
    val raise: Long = 0,
    val raiseAt: Int = 2,
    val bonus: Long = 0,
    val bonusMonths: Set<Int> = emptySet(),
    val bonusDebtPercent: Int = 100,
    val pauseAt: Int = 1,
    val pauseMonths: Int = 0,
    val shock: Long = 0,
    val shockAt: Int = 1,
    val reserveRule: ReserveRule = ReserveRule.TWO_STEPS,
    val floor: Long = 0,
    val target: Long = 0,
    val floorMonths: Int? = null,
    val targetMonths: Int? = null,
    val contribution: Long = 0,
    val useReserve: Boolean = false,
    val order: DebtOrder = DebtOrder.SAFETY,
    val loans: Map<String, StrategyLoan> = emptyMap(),
    val mortgagePercent: Int = 0,
    val invested: Long = 0,
    val returnPercent: Double = 0.0,
    val payoutPercent: Double = 0.0,
    val monthlyGoal: Long = 0,
    val inflationPercent: Double = 0.0,
    val withdraw: Boolean = false,
    val goal: StrategyGoal? = null,
    val profile: FlexProfile? = null,
    val compareReserveRules: Boolean = false,
    val locks: Set<String> = emptySet(),
    val ranges: Map<String, StrategyRange> = emptyMap(),
)

@Serializable
data class StrategyRange(val min: Long, val max: Long)

data class StrategyPayment(
    val id: String,
    val regular: Long,
    val interest: Long,
    val early: Long,
    val remaining: Long,
)

data class StrategyMonth(
    val period: Period,
    val income: Long,
    val expenses: Long,
    val payments: List<StrategyPayment>,
    val nextPayment: Long,
    val selectedDebt: Long,
    val cash: Long,
    val funds: Long,
    val reserve: Long,
    val reserveChange: Long,
    val invested: Long,
    val investedChange: Long,
    val earnings: Long,
    val payout: Long,
    val fundChange: Long,
    val phaseTwo: Boolean,
    val reserveBlocksEarly: Boolean = false,
    val earlyOrder: List<String> = emptyList(),
) {
    val debt get() = payments.sumOf { it.remaining }
    val regular get() = payments.sumOf { it.regular }
    val early get() = payments.sumOf { it.early }
    val liquid get() = cash + reserve + invested
    val net get() = liquid + funds - debt
}

data class StrategyResult(
    val rows: List<StrategyMonth>,
    val error: String? = null,
    val deficit: Long = 0,
    val hasPriority: Boolean = false,
) {
    val interest get() = rows.sumOf { row -> row.payments.sumOf { it.interest } }
    val finish get() = if (!hasPriority) null else rows.indexOfFirst { it.selectedDebt == 0L }.takeIf { it >= 0 }?.plus(1)
}
