package ru.nomadbudget.presentation.strategy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.domain.model.Period
import ru.nomadbudget.presentation.components.AppIcons
import ru.nomadbudget.presentation.components.ConfirmDialog
import ru.nomadbudget.presentation.components.InfoHint
import ru.nomadbudget.presentation.components.SecondaryButton
import ru.nomadbudget.presentation.components.SelectionChip
import ru.nomadbudget.presentation.components.Ui
import ru.nomadbudget.presentation.format.MoneyFormat
import ru.nomadbudget.presentation.format.plural

@Composable
internal fun StrategyPair(first: (@Composable () -> Unit)?, second: (@Composable () -> Unit)?) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 620.dp && first != null && second != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(Ui.Gap)) {
                Column(Modifier.weight(1f)) { first() }
                Column(Modifier.weight(1f)) { second() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                first?.invoke()
                second?.invoke()
            }
        }
    }
}

@Composable
internal fun StrategyAmountOrMonths(
    label: String,
    amount: Long,
    months: Int?,
    currency: Currency,
    monthlyExpense: Long,
    defaultMonths: Int = 3,
    onValueChange: (amount: Long, months: Int?) -> Unit,
) {
    val monthly = monthlyExpense.coerceAtLeast(0L)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            SelectionChip("В месяцах", months != null, enabled = monthly > 0L || months != null) {
                if (months == null && monthly > 0L) {
                    val converted = if (amount > 0L) {
                        (amount.toDouble() / monthly).roundToInt().coerceIn(1, 120)
                    } else defaultMonths
                    onValueChange(0L, converted)
                }
            }
            SelectionChip("Суммой", months == null) {
                if (months != null) {
                    onValueChange(months.toLong() * monthly, null)
                }
            }
        }
        if (months != null) {
            StrategyMonthCount("На сколько месяцев хватит", months, 1..120) { onValueChange(0L, it) }
            if (monthly > 0L) {
                Text(
                    "≈ ${MoneyFormat.format(Money(months.toLong() * monthly, currency))} по текущим платежам · ${MoneyFormat.format(Money(monthly, currency))} в месяц (минимальные расходы и платежи по кредитам; после закрытия кредита база уменьшается)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    "Укажи минимальные расходы или платежи по кредитам: из них считается месяц резерва.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        } else {
            StrategyAmount(label, amount, currency) { onValueChange(it.coerceAtLeast(0L), null) }
        }
    }
}

@Composable
internal fun StrategyOptionalCard(
    title: String,
    info: String,
    checked: Boolean,
    onClear: () -> Unit,
    summary: String,
    content: @Composable () -> Unit,
) {
    var expanded by remember { mutableStateOf(checked) }
    var previousChecked by remember { mutableStateOf(checked) }
    if (checked != previousChecked) {
        previousChecked = checked
        expanded = checked
    }
    var confirmClear by remember { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, modifier = Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium)
                InfoHint(title, info)
                Switch(
                    checked = expanded,
                    onCheckedChange = { enabled ->
                        if (enabled) expanded = true else if (checked) confirmClear = true else expanded = false
                    },
                    modifier = Modifier.padding(start = 8.dp).semantics { contentDescription = title },
                )
            }
            if (expanded) {
                content()
            } else {
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (confirmClear) {
        ConfirmDialog(
            title = "Убрать «$title» из сценария?",
            text = "Заданные значения сбросятся, и прогноз пересчитается без них.",
            confirmText = "Убрать",
            onDismiss = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                expanded = false
                onClear()
            },
        )
    }
}

@Composable
internal fun StrategyMonthCount(
    label: String,
    value: Int?,
    range: IntRange,
    noValue: String = "Суммой",
    change: (Int) -> Unit,
) {
    val selected = value?.let { if (it == 0) "Без паузы" else plural(it, "месяц", "месяца", "месяцев") } ?: noValue
    StrategyChoice(label, selected, range, { if (it == 0) "Без паузы" else plural(it, "месяц", "месяца", "месяцев") }, change)
}

@Composable
internal fun StrategyPeriodChoice(label: String, snapshot: StrategySnapshot, horizon: Int, value: Int, change: (Int) -> Unit) {
    val periods = strategyPeriods(snapshot, horizon)
    val selected = periods.getOrNull(value - 1)?.let { strategyPeriodLabel(it, value, snapshot) } ?: "Период $value · за сроком прогноза"
    StrategyChoice(label, selected, 1..horizon, { strategyPeriodLabel(periods[it - 1], it, snapshot) }, change)
}

@Composable
internal fun strategyPeriods(snapshot: StrategySnapshot, horizon: Int): List<Period> =
    remember(snapshot.period, horizon) {
        buildList {
            var period = snapshot.period
            repeat(horizon) {
                add(period)
                period = Period(period.endExclusive, period.endExclusive.plus(1, DateTimeUnit.MONTH))
            }
        }
    }

private const val PERCENT_MAX = 100

@Composable
internal fun StrategyPercentSlider(label: String, value: Int, change: (Int) -> Unit) {
    var preview by remember(value) { mutableStateOf(value.toFloat().coerceIn(0f, PERCENT_MAX.toFloat())) }
    Column(Modifier.fillMaxWidth()) {
        Text("$label · ${MoneyFormat.formatPercentValue(preview.roundToInt().toDouble())}", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = preview,
            onValueChange = { preview = it },
            onValueChangeFinished = { change(preview.roundToInt()) },
            valueRange = 0f..PERCENT_MAX.toFloat(),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        )
    }
}

@Composable
private fun StrategyChoice(
    label: String,
    selected: String,
    options: IntRange,
    labelFor: (Int) -> String,
    change: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val itemHeightPx = with(density) { 48.dp.roundToPx() }
    val selectedIndex = options.indexOfFirst { labelFor(it) == selected }
    LaunchedEffect(expanded) {
        if (expanded) scrollState.scrollTo(selectedIndex.coerceAtLeast(0) * itemHeightPx)
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            SecondaryButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth().testTag("strategy-choice-$label").semantics { contentDescription = "$label. $selected" },
            ) {
                Text(selected, modifier = Modifier.weight(1f))
                Icon(AppIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 360.dp), scrollState = scrollState) {
                for (option in options) {
                    DropdownMenuItem(text = { Text(labelFor(option)) }, onClick = { expanded = false; change(option) })
                }
            }
        }
    }
}
