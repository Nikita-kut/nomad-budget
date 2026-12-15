package ru.nomadbudget.presentation.strategy

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import ru.nomadbudget.demo.DemoDatabase
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.logic.StrategyForecast
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.logic.BudgetLine
import ru.nomadbudget.domain.logic.PeriodBudgetLine
import ru.nomadbudget.domain.logic.RateRebase
import ru.nomadbudget.domain.model.Account
import ru.nomadbudget.domain.model.AccountKind
import ru.nomadbudget.domain.model.Category
import ru.nomadbudget.domain.model.CategoryKind
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Debt
import ru.nomadbudget.domain.model.ExchangeRate
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.domain.model.RateSource
import ru.nomadbudget.domain.model.RateTable
import ru.nomadbudget.domain.model.SalaryCycle
import ru.nomadbudget.domain.model.Subcategory
import ru.nomadbudget.domain.model.Transaction
import ru.nomadbudget.domain.model.UserSettings
import ru.nomadbudget.presentation.home.HomeState

class StrategySnapshotBuilderTest {
    private fun StrategySnapshot.coverage(first: Boolean): List<Long> {
        val balances = funds.map { it.balance }.toMutableList()
        fun allocate(firstPeriod: Boolean): List<Long> {
            val before = balances.toList()
            StrategyForecast.coverExpenses(funds, balances, if (firstPeriod) expenses - spentExpenses else expenses, firstPeriod)
            return balances.indices.map { before[it] - balances[it] }
        }
        if (first) return allocate(true)
        allocate(true)
        for (i in balances.indices) balances[i] += funds[i].firstContribution
        return allocate(false)
    }

    private val today = LocalDate(2026, 12, 15)
    private val period = SalaryCycle.periodContaining(today, 5)
    private val income = Category("income", "Доход", CategoryKind.INCOME)
    private val expense = Category("expense", "Расход", CategoryKind.EXPENSE)
    private val debtCategory = Category("debt", "Кредит", CategoryKind.EXPENSE, isSystem = true)
    private val life = Account("life", "Счёт", Currency.RUB, AccountKind.CARD, false, Money.rub(100_000L))
    private val fund = Account("fund", "Копилка", Currency.RUB, AccountKind.SAVINGS, false, Money.rub(10_000L), isFund = true, fundCategoryId = expense.id)
    private val reserve = Account("reserve", "Подушка", Currency.RUB, AccountKind.SAVINGS, true, Money.rub(20_000L))
    private val loan = Debt("loan", "Кредит", Currency.RUB, Money.rub(50_000L), Money.rub(4_000L), 0.0, 20)

    private fun state(
        accounts: List<Account> = listOf(life, fund, reserve),
        transactions: List<Transaction> = emptyList(),
        debts: List<Debt> = listOf(loan),
        rates: RateTable = RateTable(emptyList()),
    ) = HomeState(
        today = today, period = period, loading = false,
        settings = UserSettings(periodStartDay = 5, cushionMonths = 4, annualReturn = 3.0),
        accounts = accounts, categories = listOf(income, expense, debtCategory), rawTransactions = transactions,
        budgetLines = listOf(BudgetLine(income.id, Money.rub(10_000L)), BudgetLine(expense.id, Money.rub(10_000L))),
        savingsTarget = Money.rub(1_000L), debts = debts, rates = rates,
    )

    @Test
    fun partialPeriodUsesOnlyUnpaidFlowAndBalancesAtToday() {
        val transactions = listOf(
            Transaction.Income("received", LocalDate(2026, 12, 10), life.id, Money.rub(5_000L), income.id, Money.rub(5_000L), RateSource.API),
            Transaction.Expense("spent", LocalDate(2026, 12, 11), fund.id, Money.rub(3_000L), expense.id, null, Money.rub(3_000L), RateSource.API),
            Transaction.Expense("paid", LocalDate(2026, 12, 12), life.id, Money.rub(2_000L), debtCategory.id, null, Money.rub(2_000L), RateSource.API, debtId = loan.id),
            Transaction.Income("future", LocalDate(2026, 12, 22), life.id, Money.rub(50_000L), income.id, Money.rub(50_000L), RateSource.API),
        )
        val snapshot = state(transactions = transactions).strategySnapshot().getOrThrow()
        assertEquals(period, snapshot.period)
        assertEquals(103_000L, snapshot.cash)
        assertEquals(20_000L, snapshot.reserve)
        assertEquals(5_000L, snapshot.receivedIncome)
        assertEquals(3_000L, snapshot.spentExpenses)
        assertEquals(2_000L, snapshot.firstDue[loan.id])
        assertEquals(7_000L, snapshot.funds.single().balance)
        assertEquals(7_000L, snapshot.coverage(true).single())
    }

    @Test
    fun emptiedFundLeavesCoverageToAnotherFundWithTheSameTarget() {
        val first = fund.copy(openingBalance = Money.rub(1_000))
        val second = first.copy(id = "second")
        val transfer = Transaction.Transfer("transfer", today, first.id, reserve.id, Money.rub(1_000), Money.rub(1_000))
        val home = state(accounts = listOf(life, first, second, reserve), transactions = listOf(transfer), debts = emptyList())
            .copy(budgetLines = listOf(BudgetLine(expense.id, Money.rub(1_000))))
        val snapshot = home.strategySnapshot().getOrThrow()

        assertEquals(0L, snapshot.spentExpenses)
        assertEquals(21_000L, snapshot.reserve)
        assertEquals(listOf(0L, 1_000L), snapshot.funds.map { it.balance })
        assertEquals(listOf(0L, 1_000L), snapshot.coverage(true))

        val fundedNextPeriod = home.copy(accounts = listOf(life, first, second.copy(openingBalance = Money.rub(2_000)), reserve))
            .strategySnapshot().getOrThrow()
        assertEquals(listOf(0L, 1_000L), fundedNextPeriod.coverage(false))
        val rows = StrategyForecast.calculate(fundedNextPeriod, StrategySettings(months = 3, buffer = 100_000)).rows
        assertEquals(listOf(100_000L, 100_000L, 99_000L), rows.map { it.cash })
        assertEquals(listOf(1_000L, 0L, 0L), rows.map { it.funds })
    }

    @Test
    fun paidContributionIsAvailableFromNextPeriod() {
        val empty = fund.copy(openingBalance = Money.rub(0), fundMonthly = Money.rub(1_000))
        val funded = fund.copy(id = "funded", openingBalance = Money.rub(1_600))
        val snapshot = state(accounts = listOf(life, empty, funded), debts = emptyList())
            .copy(budgetLines = listOf(BudgetLine(expense.id, Money.rub(1_000))))
            .strategySnapshot().getOrThrow()

        assertEquals(listOf(0L, 1_000L), snapshot.coverage(true))
        assertEquals(listOf(1_000L, 0L), snapshot.coverage(false))
    }

    @Test
    fun categoryAndSubcategoryFundsShareTheRemainingPlan() {
        val subcategory = Subcategory("subcategory", expense.id, "Подстатья")
        val subFund = fund.copy(id = "subFund", fundSubcategoryId = subcategory.id)
        val secondSubFund = subFund.copy(id = "secondSubFund")
        val paid = Transaction.Expense("paid", today, secondSubFund.id, Money.rub(200), expense.id, subcategory.id, Money.rub(200), RateSource.API)
        val snapshot = state(accounts = listOf(life, fund, subFund, secondSubFund), transactions = listOf(paid), debts = emptyList())
            .copy(subcategories = listOf(subcategory), budgetLines = listOf(
                BudgetLine(expense.id, Money.rub(400)),
                BudgetLine(expense.id, Money.rub(600), subcategory.id),
            ))
            .strategySnapshot().getOrThrow()

        assertEquals(200L, snapshot.spentExpenses)
        assertEquals(listOf(400L, 400L, 0L), snapshot.coverage(true))
        assertEquals(listOf(400L, 600L, 0L), snapshot.coverage(false))
    }

    @Test
    fun missingExchangeRateFailsWithVisibleReason() {
        val foreign = life.copy(currency = Currency.USD, openingBalance = Money(100L, Currency.USD))
        val result = state(accounts = listOf(foreign)).strategySnapshot()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("нет курса"))
    }

    @Test
    fun firstDueKeepsDebtCurrencyWhileBalancesUseBaseMinor() {
        val usdLoan = Debt("usd", "Кредит", Currency.USD, Money(10_000L, Currency.USD), Money(1_000L, Currency.USD), 0.0, 20)
        val table = RateTable(listOf(ExchangeRate(Currency.USD, 90.0, today, RateSource.API)))
        val snapshot = state(debts = listOf(usdLoan), rates = table).strategySnapshot().getOrThrow()
        assertEquals(1_000L, snapshot.firstDue[usdLoan.id])
        assertEquals(Currency.USD, snapshot.debts.single().currency)
        assertEquals(100_000L, snapshot.cash)
    }

    @Test
    fun archivedAccountIsExcludedAndReserveDefaultsComeFromSettings() {
        val archived = life.copy(id = "old", openingBalance = Money.rub(90_000L), isArchived = true, archivedOn = LocalDate(2026, 12, 1))
        val home = state(accounts = listOf(life, archived, reserve), debts = emptyList())
        assertEquals(100_000L, home.strategySnapshot().getOrThrow().cash)
        val defaults = home.strategyDefaults()
        assertEquals(4, defaults.targetMonths)
        assertEquals(1_000L, defaults.contribution)
        assertEquals(3.0, defaults.returnPercent)
    }

    @Test
    fun missingLoanTermsFailAndSavedEarlyPlanIsDisclosed() {
        val unknown = loan.copy(payDay = null)
        assertTrue(state(debts = listOf(unknown)).strategySnapshot().exceptionOrNull()?.message.orEmpty().contains("день"))
        val planned = loan.copy(extraPayment = Money.rub(1_000L))
        assertTrue(state(debts = listOf(planned)).strategySnapshot().getOrThrow().warnings.any { "досроч" in it })
    }

    @Test
    fun futureDebtFactIsRewoundOnlyWithKnownPrincipal() {
        val future = Transaction.Expense(
            "futureDebt", LocalDate(2026, 12, 22), life.id, Money.rub(1_000L), debtCategory.id,
            null, Money.rub(1_000L), RateSource.API, debtId = loan.id,
            debtPrincipal = Money.rub(1_000L),
        )
        val snapshot = state(transactions = listOf(future), debts = listOf(loan.copy(principalRemaining = Money.rub(49_000L))))
            .strategySnapshot().getOrThrow()
        assertEquals(50_000L, snapshot.debts.single().principalRemaining.minor)
        assertEquals(100_000L, snapshot.cash)
        assertTrue(state(transactions = listOf(future.copy(debtPrincipal = null))).strategySnapshot().isFailure)
    }

    @Test
    fun demoProducesSnapshot() {
        val db = DemoDatabase(LocalDate(2026, 10, 22))
        val demoPeriod = SalaryCycle.periodContaining(db.today, db.settings.periodStartDay)
        val id = db.periodId(demoPeriod)
        val demo = HomeState(
            today = db.today, period = demoPeriod, loading = false,
            accounts = db.accounts.toList(), categories = db.categories.toList(), subcategories = db.subcategories.toList(),
            rawTransactions = db.transactions.toList(), budgetLines = db.budgetLines[id].orEmpty().toList(),
            allPlanLines = db.budgetLines.flatMap { (periodId, lines) ->
                lines.map { PeriodBudgetLine(LocalDate.parse(periodId.removePrefix("demo:")), it) }
            },
            rates = RateRebase.table(db.ratesOn(db.today), Currency.RUB),
            debts = db.debts.toList(), rateHistory = db.rateHistory.toList(), settings = db.settings,
        )
        val result = demo.strategySnapshot()
        assertTrue(result.isSuccess, result.exceptionOrNull()?.message.orEmpty())
        assertTrue(result.getOrThrow().debts.isNotEmpty())
        val forecast = ru.nomadbudget.domain.logic.StrategyForecast.calculate(result.getOrThrow(), demo.strategyDefaults())
        assertEquals(12, forecast.rows.size, forecast.error)
    }

    @Test
    fun partialPaymentOnlyChargesUnpaidInterest() {
        val debt = loan.copy(principalRemaining = Money.rub(11_520), monthlyPayment = Money.rub(1_120), ratePercent = 12.0)
        val paid = Transaction.Expense("p", today, life.id, Money.rub(600), debtCategory.id, null,
            Money.rub(600), RateSource.API, debtId = debt.id, debtPrincipal = Money.rub(480))
        fun forecast(payment: Transaction.Expense) = state(transactions = listOf(payment), debts = listOf(debt)).strategySnapshot()
        val input = forecast(paid).getOrThrow()
        assertEquals(520L, input.firstDue[debt.id])
        val payment = StrategyForecast.calculate(input, StrategySettings(months = 1, buffer = 200_000)).rows.single().payments.single()
        assertEquals(0L, payment.interest)
        assertEquals(11_000L, payment.remaining)
        assertTrue(forecast(paid.copy(debtPrincipal = null)).isFailure)
    }

    @Test
    fun partialPaymentInterestRestoresPrincipalRepaidByLaterEarlyPayment() {
        val debt = loan.copy(principalRemaining = Money.rub(50_000), monthlyPayment = Money.rub(10_000), ratePercent = 12.0)
        val regular = Transaction.Expense("regular", LocalDate(2026, 12, 12), life.id, Money.rub(400), debtCategory.id, null,
            Money.rub(400), RateSource.API, debtId = debt.id, debtPrincipal = Money.rub(0))
        val early = Transaction.Expense("early", today, life.id, Money.rub(50_000), debtCategory.id, null,
            Money.rub(50_000), RateSource.API, debtId = debt.id, debtPrincipal = Money.rub(50_000), debtEarly = true)
        fun snapshot(earlyPayment: Transaction.Expense) =
            state(transactions = listOf(earlyPayment, regular), debts = listOf(debt)).strategySnapshot()
        val input = snapshot(early).getOrThrow()
        val payment = StrategyForecast.calculate(input, StrategySettings(months = 1, buffer = 200_000)).rows.single().payments.single()

        assertEquals(9_600L, input.firstDue[debt.id])
        assertEquals(600L, payment.interest)
        assertEquals(41_000L, payment.remaining)
        assertEquals(100L, snapshot(early.copy(date = LocalDate(2026, 12, 11))).getOrThrow().firstInterest[debt.id])
        assertEquals(600L, snapshot(early.copy(date = regular.date)).getOrThrow().firstInterest[debt.id])
        assertTrue(snapshot(early.copy(debtPrincipal = null)).exceptionOrNull()?.message.orEmpty().contains("погашенного тела"))
        assertTrue(snapshot(early.copy(debtPrincipal = Money.rub(50_001))).isFailure)
    }

    @Test
    fun reserveTransferReducesOnlyFirstContribution() {
        val transfer = Transaction.Transfer("r", today, life.id, reserve.id, Money.rub(600), Money.rub(600))
        val input = state(transactions = listOf(transfer), debts = emptyList()).strategySnapshot().getOrThrow()
        val result = StrategyForecast.calculate(input, StrategySettings(months = 2, target = 50_000, contribution = 1_000))
        assertEquals(listOf(400L, 1_000L), result.rows.map { it.reserveChange })
    }

    @Test
    fun sharedCoverageMovesToSecondFundWhenFirstRunsOutInThirdPeriod() {
        val first = fund.copy(openingBalance = Money.rub(2_000))
        val data = state(accounts = listOf(life, first, first.copy(id = "second")), debts = emptyList())
            .copy(budgetLines = listOf(BudgetLine(expense.id, Money.rub(1_000))))
            .strategySnapshot().getOrThrow()
        val rows = StrategyForecast.calculate(data, StrategySettings(months = 5, buffer = 100_000)).rows
        assertEquals(listOf(3_000L, 2_000L, 1_000L, 0L, 0L), rows.map { it.funds })
        assertEquals(listOf(100_000L, 100_000L, 100_000L, 100_000L, 99_000L), rows.map { it.cash })
    }
}
