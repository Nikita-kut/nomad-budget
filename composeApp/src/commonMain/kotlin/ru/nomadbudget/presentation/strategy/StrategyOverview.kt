package ru.nomadbudget.presentation.strategy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ru.nomadbudget.domain.logic.StrategyMonth
import ru.nomadbudget.domain.logic.StrategyResult
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.presentation.charts.LegendEntry
import ru.nomadbudget.presentation.charts.MultiLineChart
import ru.nomadbudget.presentation.components.ChartPanel
import ru.nomadbudget.presentation.components.StatTile
import ru.nomadbudget.presentation.components.TileRow
import ru.nomadbudget.presentation.components.Ui
import ru.nomadbudget.presentation.format.DateFormat
import ru.nomadbudget.presentation.format.MoneyFormat
import ru.nomadbudget.presentation.theme.AppTheme

internal fun LazyListScope.strategyOverview(snapshot: StrategySnapshot, result: StrategyResult, wide: Boolean) {
    val base = snapshot.rates.base
    fun amount(value: Long) = MoneyFormat.format(Money(value, base), false)
    val rows = result.rows
    item {
        val debt = if (snapshot.debts.all { it.currency == base }) amount(snapshot.debts.sumOf { it.principalRemaining.minor }) else "разные валюты"
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("На старте · на жизнь ${amount(snapshot.cash)} · резерв ${amount(snapshot.reserve)} · долги $debt", style = MaterialTheme.typography.bodyMedium)
            Text("Остаток сверх буфера можно распределить сразу. Первый период — остаток текущего. Кассовые разрывы внутри месяца не видны. Проценты начисляются помесячно, график банка может отличаться. Счета и план не изменятся.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val end = rows.lastOrNull() ?: return
    item {
        val until = DateFormat.dayMonthYear(end.period.lastDay)
        val finish = if (!result.hasPriority) "нет выбранных кредитов" else result.finish?.let { DateFormat.monthYear(rows[it - 1].period.start) } ?: "за этот срок не закрыты"
        val tiles: List<@Composable (Modifier) -> Unit> = listOf(
            { m -> StatTile("Доступно к $until", amount(end.liquid), "На жизнь, резерв и инвестиции без копилок", m.testTag(StrategyTags.RESULT), accent = true) },
            { m -> StatTile("Обязательный платёж", amount(end.nextPayment), "Через 3 / 6 / 12 мес. · " + listOf(2, 5, 11).joinToString(" / ") { i -> rows.getOrNull(i)?.let { amount(it.nextPayment) } ?: "—" }, m) },
            { m -> StatTile("Выбранные долги", amount(end.selectedDebt), "Закрытие · $finish", m) },
            { m -> StatTile("Проценты по кредитам", amount(result.interest), "Все долги на конец · ${amount(end.debt)}", m) },
        )
        TileRow(wide, tiles)
    }
    item {
        val entries = listOf(LegendEntry("Все долги", AppTheme.colors.bad), LegendEntry("Резерв", AppTheme.colors.save), LegendEntry("Инвестиции", AppTheme.colors.good))
        ChartPanel("Прогноз", entries, rows.size, emptyList(), stateKey = rows.size) { _, visible ->
            MultiLineChart(
                series = listOf(rows.map { it.debt }, rows.map { it.reserve }, rows.map { it.invested }).map { values -> values.map { Money(it, base).toMajor() } },
                colors = entries.map { it.color }, names = entries.map { it.label },
                labels = rows.map { DateFormat.monthYearShort(it.period.start) },
                formatY = MoneyFormat::formatAxis, formatValue = MoneyFormat.whole(base), visibleCount = visible,
            )
        }
    }
    item {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Из чего складывается капитал", style = MaterialTheme.typography.titleMedium)
                Metric("На жизнь", amount(end.cash))
                Metric("Резерв · минимум за прогноз ${amount(rows.minOf { it.reserve })}", amount(end.reserve))
                Metric("Инвестиции · доходность условная", amount(end.invested))
                Metric("Копилки", amount(end.funds))
                Metric("Минус долги", amount(-end.debt))
                HorizontalDivider()
                Metric("Учтённый чистый капитал", amount(end.net))
                rows.firstOrNull { it.phaseTwo }?.let { Text("Переход к ипотеке и инвестициям · ${DateFormat.monthYear(it.period.start)}") }
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f))
        Text(value)
    }
}

@Composable
internal fun StrategyMonthCard(snapshot: StrategySnapshot, index: Int, row: StrategyMonth) {
    var expanded by remember(row.period) { mutableStateOf(false) }
    fun amount(value: Long) = MoneyFormat.format(Money(value, snapshot.rates.base))
    Card(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val start = if (index == 0) snapshot.today else row.period.start
            Metric("${DateFormat.dayMonth(start)} – ${DateFormat.dayMonthYear(row.period.lastDay)}", if (expanded) "Свернуть" else "Подробнее")
            Text("Платёж ${amount(row.regular)} · досрочно ${amount(row.early)} · резерв ${amount(row.reserve)}")
            if (expanded) {
                HorizontalDivider()
                Metric("Доход", amount(row.income))
                Metric("Расходы", amount(row.expenses))
                Metric("Изменение копилок", amount(row.fundChange))
                Metric("Изменение резерва", amount(row.reserveChange))
                Metric("В инвестиции", amount(row.investedChange))
                Metric("Результат инвестиций", amount(row.earnings))
                Metric("Выведено", amount(row.payout))
                row.payments.filter { it.regular + it.early > 0L }.forEach { payment ->
                    HorizontalDivider()
                    Text(snapshot.debts.first { it.id == payment.id }.name, style = MaterialTheme.typography.titleSmall)
                    Metric("Проценты", amount(payment.interest))
                    Metric("Тело по графику", amount(payment.regular - payment.interest))
                    Metric("Досрочно", amount(payment.early))
                    Metric("Остаток долга", amount(payment.remaining))
                }
                HorizontalDivider()
                Metric("На жизнь к концу периода", amount(row.cash))
                Metric("Копилки", amount(row.funds))
                Metric("Инвестиции", amount(row.invested))
                Metric("Учтённый чистый капитал", amount(row.net))
            }
        }
    }
}
