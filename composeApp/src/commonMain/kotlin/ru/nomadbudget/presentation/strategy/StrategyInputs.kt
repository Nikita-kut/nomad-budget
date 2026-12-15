package ru.nomadbudget.presentation.strategy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.nomadbudget.domain.logic.ReserveRule
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.presentation.components.SectionTitle
import ru.nomadbudget.presentation.components.SelectionChip
import ru.nomadbudget.presentation.components.Ui
import ru.nomadbudget.presentation.format.AmountMask
import ru.nomadbudget.presentation.format.MoneyFormat
import ru.nomadbudget.presentation.format.rememberAmountTransformation

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StrategyInputs(snapshot: StrategySnapshot, settings: StrategySettings, change: (StrategySettings) -> Unit) {
    val currency = snapshot.rates.base
    Column(verticalArrangement = Arrangement.spacedBy(Ui.Gap)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Горизонт и поток")
                StrategyIntField("Месяцев прогноза", settings.months, 1..120) { change(settings.copy(months = it)) }
                StrategyOverride("Доход в месяц", settings.income, snapshot.income, currency, { change(settings.copy(income = it)) })
                StrategyOverride("Расходы в месяц", settings.expenses, snapshot.expenses, currency, { change(settings.copy(expenses = it)) })
                StrategyOverride("Минимальные расходы", settings.essential, settings.expenses ?: snapshot.expenses, currency, { change(settings.copy(essential = it)) }, "обычные расходы")
                StrategyAmount("Неснижаемый остаток", settings.buffer, currency) { change(settings.copy(buffer = it.coerceAtLeast(0))) }
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Изменения дохода")
                StrategyAmount("Повышение в месяц", settings.raise, currency) { change(settings.copy(raise = it.coerceAtLeast(0))) }
                StrategyIntField("С месяца", settings.raiseAt, 1..settings.months) { change(settings.copy(raiseAt = it)) }
                StrategyAmount("Премия", settings.bonus, currency) { change(settings.copy(bonus = it.coerceAtLeast(0))) }
                StrategyMonths(settings.bonusMonths, settings.months) { change(settings.copy(bonusMonths = it)) }
                StrategyIntField("Премия на досрочку, %", settings.bonusDebtPercent, 0..100) { change(settings.copy(bonusDebtPercent = it)) }
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Резерв")
                Text("Порядок пополнения", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SelectionChip("Сначала резерв", settings.reserveRule == ReserveRule.FIRST) { change(settings.copy(reserveRule = ReserveRule.FIRST)) }
                    SelectionChip("Параллельно", settings.reserveRule == ReserveRule.PARALLEL) { change(settings.copy(reserveRule = ReserveRule.PARALLEL)) }
                    SelectionChip("Два этапа", settings.reserveRule == ReserveRule.TWO_STEPS) { change(settings.copy(reserveRule = ReserveRule.TWO_STEPS)) }
                }
                Text("Если заполнено число месяцев, оно заменяет сумму. Очистите поле месяцев, чтобы использовать сумму.", style = MaterialTheme.typography.bodySmall)
                StrategyAmount("Минимум", settings.floor, currency) { change(settings.copy(floor = it.coerceAtLeast(0))) }
                StrategyAmount("Цель", settings.target, currency) { change(settings.copy(target = it.coerceAtLeast(0))) }
                StrategyOptionalInt("Минимум, месяцев расходов", settings.floorMonths, 1..120) { change(settings.copy(floorMonths = it)) }
                StrategyOptionalInt("Цель, месяцев расходов", settings.targetMonths, 1..120) { change(settings.copy(targetMonths = it)) }
                StrategyAmount("Пополнение в месяц", settings.contribution, currency) { change(settings.copy(contribution = it.coerceAtLeast(0))) }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Использовать резерв при дефиците", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = settings.useReserve, onCheckedChange = { change(settings.copy(useReserve = it)) })
                }
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Стресс и пауза")
                StrategyIntField("Пауза дохода с месяца", settings.pauseAt, 1..settings.months) { change(settings.copy(pauseAt = it)) }
                StrategyIntField("Длительность паузы, месяцев", settings.pauseMonths, 0..settings.months) { change(settings.copy(pauseMonths = it)) }
                StrategyAmount("Разовый непредвиденный расход", settings.shock, currency) { change(settings.copy(shock = it.coerceAtLeast(0))) }
                StrategyIntField("Месяц расхода", settings.shockAt, 1..settings.months) { change(settings.copy(shockAt = it)) }
            }
        }
    }
}

@Composable
fun StrategyAmount(label: String, minor: Long, currency: Currency, change: (Long) -> Unit) {
    if (AmountMask.hidden) {
        Text("$label · ${MoneyFormat.format(Money(minor, currency))}")
        return
    }
    var value by remember(currency) { mutableStateOf(MoneyFormat.editText(Money(minor, currency))) }
    var lastEmitted by remember(currency) { mutableStateOf(minor) }
    LaunchedEffect(minor, currency) {
        if (minor != lastEmitted) value = MoneyFormat.editText(Money(minor, currency))
        lastEmitted = minor
    }
    val valid = value.isBlank() || StrategyParseAmount(value, currency) != null
    OutlinedTextField(
        value = value,
        visualTransformation = rememberAmountTransformation(),
        onValueChange = { text ->
            if ('-' !in text && '−' !in text) {
                value = text
                (if (text.isBlank()) 0L else StrategyParseAmount(text, currency))?.let {
                    lastEmitted = it
                    change(it)
                }
            }
        },
        label = { Text("$label, ${currency.code}") },
        singleLine = true,
        isError = !valid,
        supportingText = if (valid) null else ({ Text("Укажи сумму с точностью до ${currency.minorUnits} знаков") }),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun StrategyParseAmount(text: String, currency: Currency): Long? {
    val normalized = text.trim().replace(',', '.')
    val parts = normalized.split('.')
    if (parts.size > 2 || parts[0].isEmpty() || parts.any { part -> part.any { !it.isDigit() } }) return null
    val fraction = parts.getOrNull(1) ?: ""
    if (fraction.length > currency.minorUnits) return null
    val major = parts[0].toLongOrNull() ?: return null
    val scaled = major.takeIf { it <= Long.MAX_VALUE / currency.minorFactor }?.times(currency.minorFactor) ?: return null
    val minor = if (fraction.isEmpty()) 0L else fraction.padEnd(currency.minorUnits, '0').toLongOrNull() ?: return null
    if (scaled > Long.MAX_VALUE - minor) return null
    return scaled + minor
}

@Composable
private fun StrategyMonths(months: Set<Int>, horizon: Int, change: (Set<Int>) -> Unit) {
    var text by remember(months) { mutableStateOf(months.sorted().joinToString(", ")) }
    val parsed = if (text.isBlank()) emptySet() else text.split(',').map { it.trim().toIntOrNull() }.takeIf { values -> values.all { it != null && it in 1..horizon } }?.filterNotNull()?.toSet()
    OutlinedTextField(
        value = text,
        onValueChange = { next ->
            text = next
            val values = if (next.isBlank()) emptySet() else next.split(',').map { it.trim().toIntOrNull() }.takeIf { items -> items.all { it != null && it in 1..horizon } }?.filterNotNull()?.toSet()
            values?.let(change)
        },
        label = { Text("Месяцы премии") },
        singleLine = true,
        isError = parsed == null,
        supportingText = { Text("Номера от 1 до $horizon через запятую; пусто — без премии") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun StrategyOverride(label: String, override: Long?, source: Long, currency: Currency, change: (Long?) -> Unit, sourceLabel: String = "факт") {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        StrategyAmount(label, override ?: source, currency) { change(it) }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (override == null) "Источник: $sourceLabel" else "Источник: сценарий · $sourceLabel ${MoneyFormat.format(Money(source, currency))}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (override != null) SelectionChip("Сбросить", false) { change(null) }
        }
    }
}

@Composable
private fun StrategyIntField(label: String, value: Int, range: IntRange, change: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    val parsed = text.toIntOrNull()
    OutlinedTextField(
        value = text,
        onValueChange = { next ->
            text = next
            next.toIntOrNull()?.takeIf { it in range }?.let(change)
        },
        label = { Text(label) },
        singleLine = true,
        isError = parsed == null || parsed !in range,
        supportingText = if (parsed == null || parsed !in range) ({ Text("Допустимо: ${range.first}–${range.last}") }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun StrategyOptionalInt(label: String, value: Int?, range: IntRange, change: (Int?) -> Unit) {
    var text by remember(value) { mutableStateOf(value?.toString().orEmpty()) }
    val parsed = text.toIntOrNull()
    OutlinedTextField(
        value = text,
        onValueChange = { next ->
            text = next
            if (next.isBlank()) change(null) else next.toIntOrNull()?.takeIf { it in range }?.let(change)
        },
        label = { Text(label) },
        singleLine = true,
        isError = text.isNotBlank() && (parsed == null || parsed !in range),
        supportingText = { Text("Пусто — сумма выше; иначе число месяцев") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}
