package ru.nomadbudget.presentation.strategy

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlinx.datetime.LocalDate
import ru.nomadbudget.domain.logic.StrategyForecast
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.model.RateTable
import ru.nomadbudget.domain.model.SalaryCycle
import ru.nomadbudget.presentation.components.CenteredLazyColumn
import ru.nomadbudget.presentation.theme.AppTheme

@OptIn(ExperimentalTestApi::class)
class StrategyOverviewUiTest {
    @Test
    fun stoppedForecastShowsLastCalculatedPeriod() = runComposeUiTest {
        val date = LocalDate(2026, 12, 5)
        val snapshot = StrategySnapshot(
            date, SalaryCycle.periodContaining(date, 5), RateTable(emptyList()),
            2000, 0, 0, 1000, 0, 0, emptyList(), emptyMap(),
        )
        val result = StrategyForecast.calculate(snapshot, StrategySettings(months = 3, shock = 10000, shockAt = 2))
        setContent { AppTheme { CenteredLazyColumn { strategyOverview(snapshot, result, wide = true) } } }

        onNodeWithText("Рассчитанная часть прогноза", ignoreCase = true).assertExists()
        onNodeWithText("Последний рассчитанный период до 04.01.2027").assertExists()
        onNodeWithText("Итог прогноза", ignoreCase = true).assertDoesNotExist()
        onNodeWithTag(StrategyTags.RESULT).assertExists()
    }
}
