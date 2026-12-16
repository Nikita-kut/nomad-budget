package ru.nomadbudget.domain.logic

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import ru.nomadbudget.domain.model.Debt
import ru.nomadbudget.domain.model.DebtCalculator
import ru.nomadbudget.domain.model.FundTarget
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.domain.model.Period
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

object StrategyForecast {
    private class LoanState(val debt: Debt, var principal: Long, var payment: Long)

    fun calculate(snapshot: StrategySnapshot, settings: StrategySettings): StrategyResult {
        if (settings.months !in 1..120 || settings.bonusDebtPercent !in 0..100 ||
            settings.mortgagePercent !in 0..100 || settings.returnPercent < -100.0 ||
            !settings.returnPercent.isFinite() || !settings.payoutPercent.isFinite() ||
            settings.payoutPercent < 0.0 || settings.pauseMonths < 0 ||
            listOf(snapshot.cash, snapshot.reserve, settings.buffer, settings.floor, settings.target,
                settings.contribution, settings.invested, settings.bonus, settings.shock).any { it < 0L }
        ) return StrategyResult(emptyList(), "Неверные параметры стратегии")
        if (snapshot.debts.any { it.currency != snapshot.rates.base && it.principalRemaining.minor > 0L }) {
            return StrategyResult(emptyList(), "Прогноз кредитов в иностранной валюте не поддерживается")
        }
        if (snapshot.debts.any { it.principalRemaining.minor < 0L || it.monthlyPayment.minor < 0L ||
                it.ratePercent == null || !it.ratePercent.isFinite() || it.ratePercent < 0.0 }) {
            return StrategyResult(emptyList(), "Недостаточно данных для графика кредита")
        }
        val states = snapshot.debts.filter { !it.isClosed && it.principalRemaining.minor > 0L }
            .map { LoanState(it, it.principalRemaining.minor, it.paymentOn(MonthModel.dueDate(snapshot.period, it.payDay) ?: snapshot.today).minor) }
        val hasPriority = states.any { (settings.loans[it.debt.id]?.role ?: DebtRole.PRIORITY) == DebtRole.PRIORITY }
        var cash = snapshot.cash
        var withdrawnCash = 0L
        var reserve = snapshot.reserve
        var invested = settings.invested
        val fundBalances = snapshot.funds.map { it.balance }.toMutableList()
        if (fundBalances.any { it < 0L }) return StrategyResult(emptyList(), "Неверный остаток копилки")
        val rows = mutableListOf<StrategyMonth>()
        var period = snapshot.period
        val monthlyReturn = (1.0 + settings.returnPercent / 100.0).pow(1.0 / 12.0) - 1.0

        for (month in 1..settings.months) {
            val reserveBefore = reserve
            val remaining = states.associateWith { it.principal }.toMutableMap()
            val payments = states.associateWith { StrategyPayment(it.debt.id, 0L, 0L, 0L, it.principal) }.toMutableMap()
            val paused = month >= settings.pauseAt && month < settings.pauseAt + settings.pauseMonths
            val baseIncome = if (paused) 0L else (settings.income ?: snapshot.income) +
                if (month >= settings.raiseAt) settings.raise else 0L
            val income = (baseIncome - if (month == 1) snapshot.receivedIncome else 0L).coerceAtLeast(0L)
            val bonus = if (!paused && month in settings.bonusMonths) settings.bonus else 0L
            val normal = settings.expenses ?: snapshot.expenses
            val budget = if (paused) settings.essential ?: normal else normal
            val plannedExpense = (budget - if (month == 1) snapshot.spentExpenses else 0L).coerceAtLeast(0L)
            val expenses = plannedExpense + if (month == settings.shockAt) settings.shock else 0L
            val openingFunds = fundBalances.sum()
            val coveredTotal = coverExpenses(snapshot.funds, fundBalances, plannedExpense, month == 1)
            var regularTotal = 0L
            for (state in states) {
                if (state.principal <= 0L || !state.debt.isActiveIn(period)) continue
                val monthlyInterest = DebtCalculator.monthlyInterest(state.debt.copy(
                    principalRemaining = Money(state.principal, state.debt.currency)
                )).minor
                val interest = if (month == 1) snapshot.firstInterest[state.debt.id] ?: monthlyInterest else monthlyInterest
                val due = if (month == 1) snapshot.firstDue[state.debt.id] ?: state.payment else state.payment
                if (due < 0L || (month > 1 || due > 0L) && due <= interest && state.principal > 0L) {
                    return StrategyResult(rows, "Платёж не покрывает проценты по кредиту «${state.debt.name}»", hasPriority = hasPriority)
                }
                val actualInterest = if (due == 0L) 0L else interest
                val regular = min(due, state.principal + actualInterest)
                val principalPart = regular - actualInterest
                remaining[state] = state.principal - principalPart
                payments[state] = StrategyPayment(state.debt.id, regular, actualInterest, 0L, remaining.getValue(state))
                regularTotal += regular
            }
            val earnings = (invested * monthlyReturn).roundToLong().coerceAtLeast(-invested)
            invested += earnings
            val payout = if (settings.withdraw) min(invested, (invested * settings.payoutPercent / 1200.0).roundToLong()) else 0L
            invested -= payout
            withdrawnCash += payout
            var available = cash + payout + income + bonus + coveredTotal - expenses - regularTotal
            if (available < 0L) {
                if (!settings.useReserve || available + reserve < 0L) {
                    return StrategyResult(rows, "Недостаточно денег в периоде $month", -available - if (settings.useReserve) reserve else 0L, hasPriority)
                }
                reserve += available
                available = 0L
            }
            cash = available
            withdrawnCash = min(withdrawnCash, cash)
            val protectedCash = maxOf(settings.buffer, withdrawnCash)
            val nextPeriod = Period(period.endExclusive, period.endExclusive.plus(1, DateTimeUnit.MONTH))
            states.forEach { state ->
                state.principal = remaining.getValue(state)
                val due = MonthModel.dueDate(period, state.debt.payDay) ?: period.start
                val nextDue = MonthModel.dueDate(nextPeriod, state.debt.payDay) ?: nextPeriod.start
                if (state.debt.paymentChanges.any { it.effectiveFrom > due && it.effectiveFrom <= nextDue }) {
                    state.payment = state.debt.paymentOn(nextDue).minor
                }
            }

            snapshot.funds.forEachIndexed { index, fund ->
                val wanted = if (month == 1) fund.firstContribution else fund.contribution
                val moved = min(wanted, (cash - protectedCash).coerceAtLeast(0L))
                cash -= moved
                fundBalances[index] += moved
            }
            val compulsoryNext = states.sumOf { if (it.principal > 0L) it.payment else 0L }
            val essential = settings.essential ?: (settings.expenses ?: snapshot.expenses)
            val floor = floorFor(settings, essential, compulsoryNext)
            val target = targetFor(settings, essential, compulsoryNext)
            val bonusReserve = bonus - bonus * settings.bonusDebtPercent / 100L
            val reservable = (cash - protectedCash).coerceAtLeast(0L)
            val contribution = (settings.contribution - if (month == 1) snapshot.reserveContributed else 0L).coerceAtLeast(0L)
            val reserveWanted = when (settings.reserveRule) {
                ReserveRule.FIRST -> target - reserve
                ReserveRule.PARALLEL -> min(contribution, target - reserve)
                ReserveRule.TWO_STEPS -> if (reserve < floor) floor - reserve else min(contribution, target - reserve)
            }.coerceAtLeast(0L)
            val reserveMove = min(reservable, min((target - reserve).coerceAtLeast(0L), maxOf(reserveWanted, bonusReserve)))
            reserve += reserveMove
            cash -= reserveMove
            val protectedBonus = if (reserve < target) (bonusReserve - reserveMove).coerceAtLeast(0L) else 0L
            var debtBudget = (cash - protectedCash - protectedBonus).coerceAtLeast(0L)
            val reserveBlocksEarly = settings.reserveRule == ReserveRule.TWO_STEPS && reserve < floor ||
                settings.reserveRule == ReserveRule.FIRST && reserve < target
            if (reserveBlocksEarly) debtBudget = 0L
            val earlyOrder = mutableListOf<String>()

            val priorities = states.filter { it.principal > 0L && (settings.loans[it.debt.id]?.role ?: DebtRole.PRIORITY) == DebtRole.PRIORITY }
                .filter { month >= (settings.loans[it.debt.id]?.fromMonth ?: 1) }
                .sortedWith(comparator(settings))
            for (state in priorities) {
                if (debtBudget <= 0L) break
                val loan = settings.loans[state.debt.id]
                val early = min(state.principal, min(debtBudget, loan?.limit ?: Long.MAX_VALUE))
                if (early <= 0L) continue
                applyEarly(state, early, loan?.reducePayment == true, payments)
                earlyOrder += state.debt.id
                debtBudget -= early
                cash -= early
            }
            val nextAfterEarly = states.sumOf { if (it.principal > 0L) it.payment else 0L }
            val phaseTwo = states.none { it.principal > 0L && (settings.loans[it.debt.id]?.role ?: DebtRole.PRIORITY) == DebtRole.PRIORITY } &&
                reserve >= targetFor(settings, essential, nextAfterEarly)
            if (phaseTwo) {
                val phaseBudget = (cash - protectedCash - protectedBonus).coerceAtLeast(0L)
                var mortgageBudget = phaseBudget * settings.mortgagePercent / 100L
                for (state in states.filter { it.principal > 0L && settings.loans[it.debt.id]?.role == DebtRole.MORTGAGE }.sortedWith(comparator(settings))) {
                    if (mortgageBudget <= 0L) break
                    val loan = settings.loans[state.debt.id]
                    if (month < (loan?.fromMonth ?: 1)) continue
                    val early = min(state.principal, min(mortgageBudget, loan?.limit ?: Long.MAX_VALUE))
                    if (early <= 0L) continue
                    applyEarly(state, early, loan?.reducePayment == true, payments)
                    earlyOrder += state.debt.id
                    mortgageBudget -= early
                    cash -= early
                }
            }
            val investedChange = if (phaseTwo) (cash - protectedCash - protectedBonus).coerceAtLeast(0L) else 0L
            cash -= investedChange
            invested += investedChange
            val paymentRows = states.map { payments.getValue(it).copy(remaining = it.principal) }
            rows += StrategyMonth(period, income + bonus, expenses, paymentRows,
                states.sumOf { if (it.principal > 0L) it.payment else 0L },
                states.filter { (settings.loans[it.debt.id]?.role ?: DebtRole.PRIORITY) == DebtRole.PRIORITY }.sumOf { it.principal },
                cash, fundBalances.sum(), reserve, reserve - reserveBefore, invested, investedChange,
                earnings, payout, fundBalances.sum() - openingFunds, phaseTwo, reserveBlocksEarly, earlyOrder)
            period = nextPeriod
        }
        return StrategyResult(rows, hasPriority = hasPriority)
    }

    internal fun coverExpenses(funds: List<StrategyFund>, balances: MutableList<Long>, expenses: Long, first: Boolean): Long {
        if (funds.isEmpty() || expenses == 0L) return 0L
        val categories = mutableMapOf<String, Long>()
        val targets = mutableMapOf<FundTarget, Long>()
        var left = expenses
        for (i in funds.indices.sortedBy { funds[it].target?.subcategoryId == null }) {
            val fund = funds[i]
            val target = fund.target
            val category = if (first) fund.firstCategoryLimit else fund.categoryLimit
            val limit = if (first) fund.firstTargetLimit else fund.targetLimit
            val categoryLeft = categories[target?.categoryId] ?: category
            val targetLeft = targets[target] ?: limit
            val covered = minOf(left, balances[i], categoryLeft, targetLeft)
            if (target != null) {
                categories[target.categoryId] = categoryLeft - covered
                targets[target] = targetLeft - covered
            }
            balances[i] -= covered
            left -= covered
        }
        return expenses - left
    }

    private fun comparator(settings: StrategySettings): Comparator<LoanState> = Comparator { a, b ->
        val order = when (settings.order) {
            DebtOrder.MANUAL -> compareValues(settings.loans[a.debt.id]?.rank ?: 0, settings.loans[b.debt.id]?.rank ?: 0)
            DebtOrder.RATE -> compareValues(b.debt.ratePercent ?: 0.0, a.debt.ratePercent ?: 0.0)
            DebtOrder.SMALLEST -> compareValues(a.principal, b.principal)
            DebtOrder.SAFETY -> compareValues(
                b.payment.toDouble() / b.principal.coerceAtLeast(1L),
                a.payment.toDouble() / a.principal.coerceAtLeast(1L)
            )
        }
        if (order != 0) order else a.debt.id.compareTo(b.debt.id)
    }

    private fun floorFor(settings: StrategySettings, essential: Long, nextPayment: Long): Long =
        settings.floorMonths?.let { it.toLong() * (essential + nextPayment) } ?: settings.floor

    private fun targetFor(settings: StrategySettings, essential: Long, nextPayment: Long): Long {
        val target = settings.targetMonths?.let { it.toLong() * (essential + nextPayment) } ?: settings.target
        return if (settings.reserveRule == ReserveRule.TWO_STEPS) maxOf(floorFor(settings, essential, nextPayment), target) else target
    }

    private fun applyEarly(state: LoanState, amount: Long, reducePayment: Boolean, payments: MutableMap<LoanState, StrategyPayment>) {
        val before = state.debt.copy(
            principalRemaining = Money(state.principal, state.debt.currency),
            monthlyPayment = Money(state.payment, state.debt.currency)
        )
        state.principal -= amount
        val row = payments.getValue(state)
        payments[state] = row.copy(early = row.early + amount, remaining = state.principal)
        if (state.principal == 0L) state.payment = 0L
        else if (reducePayment) {
            val months = DebtCalculator.remainingPayments(before)
            if (months != null && months > 0) {
                val loan = state.debt
                val newPayment = DebtCalculator.annuityPayment(Money(state.principal, loan.currency), loan.ratePercent, months)
                if (newPayment != null) state.payment = min(state.payment, newPayment.minor)
            }
        }
    }
}
