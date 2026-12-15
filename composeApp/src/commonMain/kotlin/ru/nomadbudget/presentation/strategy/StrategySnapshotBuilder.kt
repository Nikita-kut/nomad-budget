package ru.nomadbudget.presentation.strategy

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import ru.nomadbudget.domain.logic.BalanceCalculator
import ru.nomadbudget.domain.logic.DebtLoad
import ru.nomadbudget.domain.logic.MonthModel
import ru.nomadbudget.domain.logic.StrategyFund
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.model.AccountRole
import ru.nomadbudget.domain.model.DebtCalculator
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.domain.model.SalaryCycle
import ru.nomadbudget.domain.model.Transaction
import ru.nomadbudget.presentation.home.HomeState

fun HomeState.strategySnapshot(): Result<StrategySnapshot> = runCatching {
    check(!loading && error == null) { "Снимок недоступен: данные ещё не загружены или содержат ошибку." }
    val current = SalaryCycle.periodContaining(today, periodStartDay)
    val tomorrow = today.plus(1, DateTimeUnit.DAY)
    val facts = transactions.filter { !it.pending && it.date < tomorrow }
    val pending = transactions.filter { it.pending && it.date < tomorrow }
    check(pending.isEmpty()) { "Снимок недоступен: есть неподтверждённые операции. Подтвердите их перед прогнозом." }
    val debtPayments = transactions.filterIsInstance<Transaction.Expense>().filter { !it.pending && it.debtId != null }
    val futureDebtPayments = debtPayments.filter { it.date >= tomorrow }
    check(futureDebtPayments.all { payment ->
        val currency = debts.firstOrNull { it.id == payment.debtId }?.currency
        currency != null && payment.debtPrincipal?.currency == currency
    }) {
        "Снимок недоступен: у будущих платежей по кредитам не указана часть погашенного тела."
    }
    val debtsNow = debts.map { debt ->
        val futureClose = debt.isClosed && debt.closedOn != null && debt.closedOn >= tomorrow
        debt.copy(
            principalRemaining = DebtLoad.remainingAt(debt, debtPayments, tomorrow),
            isClosed = debt.isClosed && !futureClose,
            closedOn = if (futureClose) null else debt.closedOn,
            closeReason = if (futureClose) null else debt.closeReason,
            writtenOff = if (futureClose) Money.zero(debt.currency) else debt.writtenOff,
        )
    }
    val liveAccounts = accounts.filter { it.activeOn(today) }
    val balancesNow = liveAccounts.associate { it.id to BalanceCalculator.balanceBefore(it, facts, tomorrow) }
    val relevantCurrencies = liveAccounts.mapNotNull { account ->
        account.currency.takeIf { balancesNow.getValue(account.id).minor != 0L || (account.fundMonthly?.minor ?: 0L) != 0L }
    } + debtsNow.filter { !it.isClosed && it.principalRemaining.minor > 0L }.map { it.currency }
    val missing = relevantCurrencies.distinct().filterNot(rates::hasRate)
    check(missing.isEmpty()) { "Снимок недоступен: нет курса для ${missing.joinToString { it.code }}." }
    val activeDebts = debtsNow.filter { !it.isClosed && it.principalRemaining.minor > 0L && (it.openedOn == null || it.openedOn <= today) }
    val uncertain = activeDebts.filter { it.payDay == null || it.monthlyPayment.minor <= 0L }
    check(uncertain.isEmpty()) { "Снимок недоступен: у кредитов ${uncertain.joinToString { it.name }} не указаны день или сумма платежа." }
    val savedLines = allPlanLines.filter { it.periodStart == current.start }.map { it.line }
    val lines = savedLines.ifEmpty { if (period.start == current.start) budgetLines else emptyList() }
    val currentMonth = MonthModel.build(
        period = current, today = today, categories = categories, subcategories = subcategories,
        lines = lines, transactions = facts, accounts = accounts, debts = debtsNow, rates = rates,
        balances = balancesNow, savingsTarget = if (period.start == current.start) savingsTarget else null,
        rateOn = ::marketRateOn,
    )
    val missingPlannedRates = currentMonth.funds.filter { (it.account.fundMonthly?.minor ?: 0L) > 0L && it.monthlyPlanned == null }
    check(missingPlannedRates.isEmpty()) { "Снимок недоступен: нет курса для взноса в копилку ${missingPlannedRates.joinToString { it.account.name }}." }
    fun baseMinor(money: Money): Long = if (money.isZero) 0L else rates.toBase(money).minor
    fun balance(role: AccountRole): Long = liveAccounts.filter { it.role == role }.sumOf { account -> baseMinor(balancesNow.getValue(account.id)) }
    val currentFunds = currentMonth.funds
    val remainingExpense = (currentMonth.flexiblePlanned - currentMonth.flexibleFact).coerceAtLeastZero().minor
    val fullExpense = currentMonth.flexiblePlanned.minor.coerceAtLeast(0L)
    var fullCoverageLeft = fullExpense
    var firstCoverageLeft = remainingExpense
    val strategyFunds = currentFunds.map { fund ->
        val full = minOf(fund.covers.minor.coerceAtLeast(0L), fullCoverageLeft)
        fullCoverageLeft -= full
        val target = fund.account.fundTarget
        val targetRemaining = if (target == null) 0L else currentMonth.envelopes.filter { it.category.id == target.categoryId }.sumOf { budget ->
            if (target.subcategoryId == null) (budget.planned - budget.fact).coerceAtLeastZero().minor
            else budget.items.filter { it.subcategory?.id == target.subcategoryId }.sumOf { item ->
                (item.planned?.minus(item.fact) ?: Money.zero(base)).coerceAtLeastZero().minor
            }
        }
        val first = minOf(full, targetRemaining, fund.balance.minor.coerceAtLeast(0L) + fund.contributionLeft.minor.coerceAtLeast(0L), firstCoverageLeft)
        firstCoverageLeft -= first
        StrategyFund(
            balance = fund.balance.minor,
            contribution = fund.monthlyPlanned?.minor ?: 0L,
            firstContribution = fund.contributionLeft.minor,
            coveredExpense = full,
            firstCoveredExpense = first,
        )
    }
    val firstInterest = currentMonth.debts.mapNotNull { obligation ->
        val debt = obligation.debt
        if (obligation.regularLeft.isZero || obligation.regularPaid.isZero ||
            debt.ratePercent == null || debt.ratePercent == 0.0 || debt.currency != base) return@mapNotNull null
        val payments = debtPayments.filter { it.debtId == debt.id && !it.debtEarly && it.date in current && it.date <= today }
        val repaid = payments.sumOf { payment ->
            val body = payment.debtPrincipal
            check(body != null && body.currency == base && body.minor in 0..payment.amountBase.minor) {
                "Для частичного платежа по кредиту «${debt.name}» нужна сумма погашенного тела."
            }
            body.minor
        }
        val beforePayment = debt.copy(principalRemaining = debt.principalRemaining + Money(repaid, base))
        val paidInterest = obligation.regularPaid.minor - repaid
        debt.id to (DebtCalculator.monthlyInterest(beforePayment).minor - paidInterest).coerceAtLeast(0L)
    }.toMap()
    val warnings = buildList {
        if (offline) add("Офлайн · снимок по последним доступным данным")
        if (lines.isEmpty()) add("На текущий период нет плана: будущие доходы и расходы требуют ручной проверки.")
        if (currentMonth.incomePlanned.minor == 0L) add("В плане нет ожидаемого дохода: прогноз доходов требует ручной проверки.")
        if (activeDebts.any { debt -> debt.earlyPlans.isNotEmpty() || debt.extraPayment.minor > 0L })
            add("Сохранённые досрочные платежи не перенесены в сценарий автоматически; проверьте их вручную.")
        if (activeDebts.any { it.ratePercent == null })
            add("Укажи ставку кредита, в том числе 0 % для рассрочки.")
        if (accounts.any { it.isArchived && it.archivedOn == null })
            add("Счета в архиве без даты архивации исключены из снимка.")
    }
    StrategySnapshot(
        today = today, period = current, rates = rates,
        cash = balance(AccountRole.LIFE), reserve = balance(AccountRole.CUSHION),
        income = currentMonth.incomePlanned.minor.coerceAtLeast(0L),
        expenses = fullExpense,
        receivedIncome = currentMonth.incomeFact.minor,
        spentExpenses = currentMonth.flexibleFact.minor,
        debts = activeDebts,
        firstDue = activeDebts.associate { debt -> debt.id to (currentMonth.debts.firstOrNull { it.debt.id == debt.id }?.regularLeft?.minor ?: 0L) },
        funds = strategyFunds,
        warnings = warnings,
        firstInterest = firstInterest,
        reserveContributed = currentMonth.saved.minor.coerceAtLeast(0L),
    )
}

fun HomeState.strategyDefaults(): StrategySettings = StrategySettings(
    targetMonths = settings.cushionMonths,
    contribution = savingsTarget?.takeIf { period.start == SalaryCycle.periodContaining(today, periodStartDay).start }?.minor?.coerceAtLeast(0L) ?: 0L,
    returnPercent = settings.annualReturn,
)
