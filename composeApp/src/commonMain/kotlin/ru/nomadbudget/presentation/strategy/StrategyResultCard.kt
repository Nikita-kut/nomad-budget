package ru.nomadbudget.presentation.strategy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.nomadbudget.domain.logic.StrategyGoal
import ru.nomadbudget.domain.logic.StrategyResult
import ru.nomadbudget.domain.logic.StrategySearch
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.presentation.components.AmountCell
import ru.nomadbudget.presentation.components.HeaderCell
import ru.nomadbudget.presentation.components.Ui
import ru.nomadbudget.presentation.format.AmountMask
import ru.nomadbudget.presentation.format.MoneyFormat
import ru.nomadbudget.presentation.format.plural
import ru.nomadbudget.presentation.theme.AppTheme

private data class Measure(
    val label: String,
    val value: String,
    val change: String? = null,
    val improvement: Boolean? = null,
    val goal: StrategyGoal? = null,
)

private fun measures(result: StrategyResult, reference: StrategyResult?, currency: Currency, compareFinish: Boolean) = buildList {
    fun amount(label: String, value: Long, other: Long?, less: Boolean? = null, goal: StrategyGoal? = null) {
        val diff = other?.takeIf { it != value }?.let { value - it }
        add(Measure(label, MoneyFormat.format(Money(value, currency)),
            diff?.let { MoneyFormat.formatSigned(Money(it, currency)) },
            if (diff == null || less == null || AmountMask.hidden) null else (diff < 0) == less, goal))
    }
    val end = result.rows.last()
    val base = reference?.rows?.last()
    val checkpoints = StrategySearch.checkpoints(result.rows.size)
    checkpoints.groupBy { i -> result.rows[i - 1].nextPayment to reference?.rows?.get(i - 1)?.nextPayment }
        .forEach { (values, months) ->
            amount("Платёж через ${months.joinToString(" / ")} мес.", values.first, values.second, true, StrategyGoal.PAYMENT)
        }
    val finish = result.finish
    val prior = reference?.finish
    val delta = if (finish != null && prior != null) finish - prior else null
    val timing = when {
        reference == null -> null
        !compareFinish -> "другой состав долгов"
        delta != null && delta < 0 -> "раньше на " + plural(-delta, "месяц", "месяца", "месяцев")
        delta != null && delta > 0 -> "позже на " + plural(delta, "месяц", "месяца", "месяцев")
        finish != null && prior == null -> "в пределах срока"
        finish == null && prior != null -> "за пределами срока"
        else -> null
    }
    add(Measure("Закрытие", when {
        !result.hasPriority -> "нет выбранных долгов"
        finish == null -> "не закрыты за срок прогноза"
        else -> "$finish-й месяц"
    }, timing, if (timing == null || !compareFinish) null else finish != null && (prior == null || finish < prior), StrategyGoal.FINISH))
    amount("Проценты", result.interest, reference?.interest, true, StrategyGoal.INTEREST)
    amount("Минимум резерва", result.rows.minOf { it.reserve }, reference?.rows?.minOf { it.reserve })
    amount("Наименьшая сумма на жизнь, в резерве и инвестициях", result.rows.minOf { it.liquid }, reference?.rows?.minOf { it.liquid })
    amount("Долг в конце", end.debt, base?.debt, true)
    amount("На жизнь, резерв и инвестиции в конце", end.liquid, base?.liquid)
    amount("Чистый капитал", end.net, base?.net, false)
}

@Composable
internal fun ResultCard(
    wide: Boolean,
    label: String,
    result: StrategyResult,
    settings: StrategySettings,
    currency: Currency,
    baseline: StrategyResult?,
    note: String? = null,
    compareFinish: Boolean = true,
    best: Boolean = false,
) {
    var expanded by remember(label, result, baseline) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (best) Text("Лучший по выбранной цели", color = AppTheme.colors.good, style = MaterialTheme.typography.labelLarge)
            Text(label, style = MaterialTheme.typography.titleMedium)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (result.error != null) {
                Text(result.error, color = MaterialTheme.colorScheme.error)
                if (result.deficit > 0) Text("Не хватает " + MoneyFormat.format(Money(result.deficit, currency)), color = MaterialTheme.colorScheme.error)
            } else if (result.rows.isNotEmpty()) {
                val reference = baseline?.takeIf { it.error == null && it.rows.size == result.rows.size }
                val metrics = measures(result, reference, currency, compareFinish)
                val summary = metrics.filter { if (reference == null) it.goal != null else it.change != null }
                if (summary.isEmpty()) {
                    Text(if (reference == result) "Прогноз совпадает с текущим" else "Итоговые показатели совпадают, движение денег по периодам отличается.")
                }
                val visible = if (expanded) metrics else summary
                if (wide && reference != null && visible.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth()) {
                        Text("Показатель", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        HeaderCell("Значение", width = null)
                        HeaderCell("Разница с текущим", width = null)
                    }
                }
                visible.sortedByDescending { settings.goal != null && it.goal == settings.goal }.forEach { metric ->
                    HorizontalDivider()
                    val selected = settings.goal != null && metric.goal == settings.goal
                    val color = when (metric.improvement) {
                        true -> AppTheme.colors.good
                        false -> AppTheme.colors.bad
                        null -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text((if (selected) "★ " else "") + metric.label,
                            modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else null,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        AmountCell(metric.value, bold = selected || metric.change != null, width = null)
                        if (wide && reference != null) AmountCell(metric.change ?: "—", color = color, bold = metric.change != null, width = null)
                    }
                    if (!wide && metric.change != null) {
                        Text(metric.change, Modifier.align(Alignment.End), style = MaterialTheme.typography.labelLarge, color = color)
                    }
                }
                if (summary.size < metrics.size) {
                    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Свернуть" else "Все показатели") }
                }
            }
        }
    }
}
