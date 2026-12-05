package ru.nomadbudget.presentation.entry

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.datetime.LocalDate
import ru.nomadbudget.domain.model.Category
import ru.nomadbudget.domain.model.CategoryKind
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Debt
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.domain.model.SalaryCycle
import ru.nomadbudget.domain.model.Subcategory
import ru.nomadbudget.presentation.format.MoneyFormat
import ru.nomadbudget.presentation.home.HomeState
import ru.nomadbudget.presentation.theme.AppTheme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class EntryDebtPlanUiTest {
    @Test
    fun loanUsesItsPlanEvenWhenExpenseCategoryHasNoPlan() = runComposeUiTest {
        val today = LocalDate(2026, 12, 5)
        val category = Category("debt", "Долг", CategoryKind.EXPENSE, 0)
        val debt = Debt("loan", "Кредит", Currency.RUB, Money.rub(10_000_000), Money.rub(300_000), 10.0, 15)
        val ordinary = Subcategory("card", category.id, "Разовый платёж")
        val state = HomeState(
            today = today,
            period = SalaryCycle.periodContaining(today, 5),
            categories = listOf(category),
            subcategories = listOf(ordinary),
            debts = listOf(debt),
        )
        val form = EntryFormState(today).apply {
            this.category = category
            subcategory = debt.name
            this.debt = debt
        }
        setContent {
            AppTheme {
                EntryScreen(state, form, {}, {}, {}, {}, {}, {}, {})
            }
        }
        val plan = "По плану на месяц — ${MoneyFormat.format(debt.monthlyPayment, false)}"
        onNodeWithText(plan).assertExists()
        onNodeWithText("без плана в этом месяце").assertDoesNotExist()

        runOnIdle { form.date = LocalDate(2026, 12, 4) }
        onNodeWithText(plan).assertDoesNotExist()
        onNodeWithText("Платёж учтётся в «Кредитах»").assertExists()

        runOnIdle {
            form.date = today
            form.debt = null
            form.subcategory = ordinary.name
        }
        onNodeWithText("без плана в этом месяце").assertExists()
    }
}
