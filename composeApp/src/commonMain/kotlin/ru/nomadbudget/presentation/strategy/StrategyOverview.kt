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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ru.nomadbudget.domain.logic.DebtOrder
import ru.nomadbudget.domain.logic.StrategyMonth
import ru.nomadbudget.domain.logic.StrategyResult
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.presentation.charts.LegendEntry
import ru.nomadbudget.presentation.charts.MultiLineChart
import ru.nomadbudget.presentation.components.AmountCell
import ru.nomadbudget.presentation.components.ChartPanel
import ru.nomadbudget.presentation.components.SectionTitle
import ru.nomadbudget.presentation.components.StatTile
import ru.nomadbudget.presentation.components.TileRow
import ru.nomadbudget.presentation.components.Ui
import ru.nomadbudget.presentation.format.DateFormat
import ru.nomadbudget.presentation.format.MoneyFormat
import ru.nomadbudget.presentation.theme.AppTheme

internal fun LazyListScope.strategyOverview(snapshot: StrategySnapshot, result: StrategyResult, wide: Boolean) {
    val base = snapshot.rates.base
    fun amount(value: Long) = MoneyFormat.format(Money(value, base))
    val rows = result.rows
    item {
        val debts = snapshot.debts.filter { it.principalRemaining.minor != 0L }
        val funds = snapshot.funds.sumOf { it.balance }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionTitle("Фактические остатки")
                if (snapshot.cash == 0L && snapshot.reserve == 0L && funds == 0L && debts.isEmpty()) {
                    Text("Нет остатков и долгов", style = MaterialTheme.typography.bodySmall)
                }
                if (snapshot.cash != 0L) Metric("На жизнь", amount(snapshot.cash), balanceColor(snapshot.cash))
                if (snapshot.reserve != 0L) Metric("Резерв", amount(snapshot.reserve), balanceColor(snapshot.reserve))
                if (funds != 0L) Metric("Копилки", amount(funds), balanceColor(funds))
                if (debts.isNotEmpty()) {
                    val debt = if (debts.all { it.currency == base }) amount(debts.sumOf { it.principalRemaining.minor }) else "Разные валюты"
                    Metric("Долги", debt, AppTheme.colors.bad)
                }
            }
        }
    }
    val end = rows.lastOrNull() ?: return
    val until = DateFormat.dayMonthYear(end.period.lastDay)
    item {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionTitle(
                if (result.error == null) "Итог прогноза" else "Рассчитанная часть прогноза",
                info = "Прогноз не меняет счета и план. Остаток сверх буфера можно распределить сразу. " +
                    "Первый период считается с сегодняшнего дня. Кассовые разрывы внутри месяца не видны. " +
                    "Проценты начисляются помесячно, поэтому банковский график может отличаться.",
            )
            Text(
                if (result.error == null) "На $until" else "Последний рассчитанный период до $until",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val checkpoints = listOf(3, 6, 12).filter { it <= rows.size }
                .groupBy { rows[it - 1].nextPayment }
            val paymentInfo = checkpoints.takeIf { it.isNotEmpty() }?.entries?.joinToString("\n") { (value, periods) ->
                val payment = when {
                    value == end.nextPayment -> "как указано на плитке"
                    value == 0L -> "нет платежа"
                    else -> amount(value)
                }
                "После ${periods.joinToString(" / ")} мес. — $payment"
            }
            val finish = result.finish?.let { DateFormat.monthYear(rows[it - 1].period.start) }
            val tiles: List<@Composable (Modifier) -> Unit> = buildList {
                add { m ->
                    StatTile("Доступно", amount(end.liquid), "На жизнь, резерв и инвестиции без копилок", m.testTag(StrategyTags.RESULT), accent = true)
                }
                add { m ->
                    StatTile("Обязательный платёж", if (end.nextPayment == 0L) "Нет" else amount(end.nextPayment),
                        "На следующий период", m, valueColor = AppTheme.colors.bad.takeIf { end.nextPayment > 0L }, info = paymentInfo)
                }
                if (result.hasPriority) {
                    add { m ->
                        val value = when {
                            finish != null -> "Закрыты"
                            end.selectedDebt == end.debt -> "Остались"
                            else -> amount(end.selectedDebt)
                        }
                        val sub = when {
                            finish != null -> "Месяц закрытия — $finish"
                            end.selectedDebt == end.debt -> "На них приходится весь остаток долга"
                            else -> "Остаток на указанную дату"
                        }
                        StatTile("Выбранные долги", value, sub, m,
                            valueColor = if (finish != null) AppTheme.colors.good else AppTheme.colors.bad)
                    }
                }
                if (result.interest != 0L) {
                    add { m ->
                        StatTile("Проценты по кредитам", amount(result.interest), "За рассчитанные периоды", m, valueColor = AppTheme.colors.bad)
                    }
                }
            }
            TileRow(wide, tiles)
        }
    }
    item {
        val entries = listOf(LegendEntry("Все долги", AppTheme.colors.bad), LegendEntry("Резерв", AppTheme.colors.save), LegendEntry("Инвестиции", AppTheme.colors.good))
        val title = if (result.error == null) "Прогноз" else "Прогноз до $until"
        ChartPanel(title, entries, rows.size, emptyList(), stateKey = rows.size) { _, visible ->
            MultiLineChart(
                series = listOf(rows.map { it.debt }, rows.map { it.reserve }, rows.map { it.invested }).map { values -> values.map { Money(it, base).toMajor() } },
                colors = entries.map { it.color }, names = entries.map { it.label },
                labels = rows.map { DateFormat.monthYearShort(it.period.start) },
                formatY = MoneyFormat::formatAxis, formatValue = MoneyFormat.whole(base), visibleCount = visible,
            )
        }
    }
    item {
        val minimumReserve = rows.minOf { it.reserve }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionTitle("Из чего складывается капитал")
                if (end.cash != 0L) Metric("На жизнь", amount(end.cash), balanceColor(end.cash))
                if (end.reserve != 0L) Metric("Резерв", amount(end.reserve))
                if (end.invested != 0L) Metric("Инвестиции с условной доходностью", amount(end.invested))
                if (end.funds != 0L) Metric("Копилки", amount(end.funds))
                if (end.debt != 0L) Metric("Минус долги", amount(-end.debt), AppTheme.colors.bad)
                HorizontalDivider()
                Metric("Учтённый чистый капитал", amount(end.net), balanceColor(end.net), total = true)
                if (minimumReserve != end.reserve) Metric("Минимальный резерв за рассчитанные периоды", amount(minimumReserve))
                rows.firstOrNull { it.phaseTwo }?.let {
                    Text("Переход к ипотеке и инвестициям · ${DateFormat.monthYear(it.period.start)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun balanceColor(value: Long): Color? = if (value < 0L) AppTheme.colors.bad else null

@Composable
private fun changeColor(value: Long): Color? = when {
    value > 0L -> AppTheme.colors.good
    value < 0L -> AppTheme.colors.bad
    else -> null
}

@Composable
private fun Metric(label: String, value: String, color: Color? = null, total: Boolean = false) {
    val typography = MaterialTheme.typography
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = if (total) typography.titleSmall else typography.bodyMedium)
        AmountCell(value, color = color, bold = true, style = if (total) typography.titleMedium else typography.bodyMedium)
    }
}

@Composable
internal fun StrategyMonthCard(snapshot: StrategySnapshot, index: Int, row: StrategyMonth, order: DebtOrder) {
    var expanded by remember(row.period) { mutableStateOf(false) }
    val base = snapshot.rates.base
    fun amount(value: Long) = MoneyFormat.format(Money(value, base))
    fun change(value: Long) = MoneyFormat.formatSigned(Money(value, base))
    val colors = AppTheme.colors
    Card(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val start = if (index == 0) snapshot.today else row.period.start
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${DateFormat.dayMonth(start)} – ${DateFormat.dayMonthYear(row.period.lastDay)}",
                    Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(if (expanded) "Свернуть" else "Подробнее",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            if (row.regular != 0L) Metric("Платёж по графику", amount(row.regular), colors.bad)
            if (row.early != 0L) Metric("Досрочно", amount(row.early), colors.bad)
            if (row.regular == 0L && row.early == 0L) {
                Text("Без платежей по кредитам", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!expanded && row.reserveChange != 0L) {
                Metric("Изменение резерва", change(row.reserveChange), changeColor(row.reserveChange))
            }
            if (expanded) {
                if (row.reserveBlocksEarly && row.selectedDebt > 0L) {
                    Text("Досрочка отложена до пополнения резерва.", color = colors.warning)
                }
                if (row.earlyOrder.isNotEmpty()) {
                    val reason = when (order) {
                        DebtOrder.SAFETY -> "сначала больший платёж относительно остатка долга"
                        DebtOrder.RATE -> "сначала высокая ставка"
                        DebtOrder.SMALLEST -> "сначала меньший остаток"
                        DebtOrder.MANUAL -> "по заданной очереди"
                    }
                    val names = row.earlyOrder.joinToString(" → ") { id -> snapshot.debts.first { it.id == id }.name }
                    Text("Досрочка · $names", style = MaterialTheme.typography.titleSmall)
                    Text("С учётом ролей и лимитов, $reason.", style = MaterialTheme.typography.bodySmall)
                }
                val movements = listOf(
                    Triple("Доход", row.income, colors.good),
                    Triple("Расходы", row.expenses, colors.bad),
                    Triple("Изменение копилок", row.fundChange, null),
                    Triple("В инвестиции", row.investedChange, null),
                    Triple("Результат инвестиций", row.earnings, changeColor(row.earnings)),
                    Triple("Выведено из инвестиций", row.payout, null),
                ).filter { (_, value) -> value != 0L }
                if (movements.isNotEmpty()) {
                    HorizontalDivider()
                    SectionTitle("Движение денег")
                    movements.forEach { (label, value, color) -> Metric(label, amount(value), color) }
                }
                val payments = row.payments.filter { it.regular != 0L || it.early != 0L }
                payments.forEach { payment ->
                    HorizontalDivider()
                    SectionTitle(snapshot.debts.first { it.id == payment.id }.name)
                    if (payment.interest != 0L) Metric("Проценты", amount(payment.interest), colors.bad)
                    if (payment.regular != payment.interest) Metric("Тело по графику", amount(payment.regular - payment.interest))
                    if (payments.size > 1 && payment.early != 0L) Metric("Досрочно", amount(payment.early))
                    if (payment.remaining != 0L) {
                        Metric("Остаток долга", amount(payment.remaining), colors.bad)
                    } else {
                        Text("Кредит погашен", style = MaterialTheme.typography.bodySmall, color = colors.good)
                    }
                }
                HorizontalDivider()
                SectionTitle("Остатки на конец периода")
                if (row.cash != 0L) Metric("На жизнь", amount(row.cash), balanceColor(row.cash))
                if (row.funds != 0L) Metric("Копилки", amount(row.funds))
                if (row.invested != 0L) Metric("Инвестиции", amount(row.invested))
                Metric("Резерв", if (row.reserve == 0L) "Пусто" else amount(row.reserve))
                Metric("Изменение резерва", if (row.reserveChange == 0L) "Без изменений" else change(row.reserveChange),
                    changeColor(row.reserveChange))
                HorizontalDivider()
                Metric("Учтённый чистый капитал", amount(row.net), balanceColor(row.net), total = true)
            }
        }
    }
}
