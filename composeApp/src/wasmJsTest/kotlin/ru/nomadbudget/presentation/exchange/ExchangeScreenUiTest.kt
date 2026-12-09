package ru.nomadbudget.presentation.exchange

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.datetime.LocalDate
import ru.nomadbudget.domain.model.Account
import ru.nomadbudget.domain.model.AccountKind
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.ExchangeRate
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.domain.model.RateSource
import ru.nomadbudget.domain.model.RateTable
import ru.nomadbudget.domain.model.SalaryCycle
import ru.nomadbudget.presentation.home.ExchangeDraft
import ru.nomadbudget.presentation.home.HomeState
import ru.nomadbudget.presentation.theme.AppTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ExchangeScreenUiTest {
    @Test
    fun savesWithSourceRateWhileDestinationRateIsMissing() = runComposeUiTest {
        val today = LocalDate(2026, 10, 5)
        val jpy = Currency("JPY", 0, "JPY")
        val state = mutableStateOf(
            HomeState(
                today = today,
                period = SalaryCycle.periodContaining(today, 5),
                accounts = listOf(
                    Account("from", "Первый счёт", Currency.USD, AccountKind.CASH, false, Money(10_000, Currency.USD)),
                    Account("to", "Второй счёт", jpy, AccountKind.CASH, false, Money.zero(jpy)),
                ),
                rates = RateTable(emptyList(), Currency.RATE_PIVOT),
            ),
        )
        val submissions = mutableListOf<ExchangeDraft>()
        setContent {
            AppTheme {
                ExchangeScreen(state.value, onSubmit = { submissions += it }, onDelete = {}, onUpdate = { _, _ -> })
            }
        }
        onNodeWithText("Отдано, USD").performTextInput("100")
        onNodeWithText("Получено, JPY").performTextInput("15000")
        onNodeWithText("Твой курс").assertExists()
        onNodeWithText("Записать обмен").assertIsNotEnabled()

        runOnIdle {
            val usdRate = ExchangeRate(Currency.USD, 95.0, today, RateSource.API)
            state.value = state.value.copy(rates = RateTable(listOf(usdRate), Currency.RATE_PIVOT))
        }
        onNodeWithText("Курс по таблице").assertDoesNotExist()
        onNodeWithText("Записать обмен").assertIsEnabled().performClick()
        runOnIdle {
            assertEquals(
                ExchangeDraft(today, "from", "to", Money(10_000, Currency.USD), Money(15_000, jpy)),
                submissions.single(),
            )
        }
    }
}
