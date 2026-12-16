package ru.nomadbudget.presentation.strategy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import ru.nomadbudget.domain.logic.ReserveRule
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.domain.model.Period
import ru.nomadbudget.presentation.components.InfoHint
import ru.nomadbudget.presentation.components.SecondaryButton
import ru.nomadbudget.presentation.components.SectionTitle
import ru.nomadbudget.presentation.components.SelectionChip
import ru.nomadbudget.presentation.components.Ui
import ru.nomadbudget.presentation.format.AmountMask
import ru.nomadbudget.presentation.format.DateFormat
import ru.nomadbudget.presentation.format.MoneyFormat
import ru.nomadbudget.presentation.format.rememberAmountTransformation

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StrategyInputs(snapshot: StrategySnapshot, settings: StrategySettings, change: (StrategySettings) -> Unit) {
    val currency = snapshot.rates.base
    Column(verticalArrangement = Arrangement.spacedBy(Ui.Gap)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Горизонт и поток", info = "Здесь задаются доходы и расходы для прогноза. Исходные суммы берутся из «Плана» текущего бюджетного периода и повторяются в следующих циклах. Правки применяются к сценарию.")
                Text("Начни с дохода и расходов обычного месяца. Остальные настройки можно открыть по мере необходимости.", style = MaterialTheme.typography.bodySmall)
                StrategySetting("Месяцев прогноза", "На сколько бюджетных циклов считать вперёд. Первый период идёт с сегодняшнего дня до конца текущего цикла.") {
                    StrategyIntField("Месяцев прогноза", settings.months, 1..120) { change(settings.copy(months = it)) }
                }
                StrategySetting("Доход в месяц", "Укажи, сколько обычно поступает на руки за полный бюджетный цикл. Сумма из плана включает уже полученный доход. В первом периоде прогноз вычитает поступления, которые уже учтены в остатках.") {
                    StrategyOverride("Доход в месяц", settings.income, snapshot.income, currency, { change(settings.copy(income = it)) })
                }
                StrategySetting("Расходы в месяц", "Укажи обычные траты за полный цикл. Начни с конвертов в «Плане» и проверь, какие траты разовые. Платежи по кредитам, взносы в копилки и пополнение резерва учитываются отдельно. В первом периоде прогноз вычитает уже учтённые траты.") {
                    StrategyOverride("Расходы в месяц", settings.expenses, snapshot.expenses, currency, { change(settings.copy(expenses = it)) })
                }
                StrategySetting("Минимальные расходы", "Сколько нужно на обязательные повседневные траты при паузе дохода. Сложи по плану только необходимое: например, жильё, продукты, связь и транспорт. Добавлять платежи по кредитам сюда не нужно. Та же сумма используется для резерва в месяцах расходов. По умолчанию берутся обычные расходы.") {
                    StrategyOverride("Минимальные расходы", settings.essential, settings.expenses ?: snapshot.expenses, currency, { change(settings.copy(essential = it)) }, "обычные расходы")
                }
                StrategySetting("Неснижаемый остаток", "Сумма, которую прогноз оставляет на счетах «На жизнь», когда распределяет деньги в копилки, резерв, досрочку и инвестиции. Укажи, сколько хочешь держать под рукой. На обычные расходы и платежи по графику этот остаток может уйти. Ноль оставляет всю свободную сумму для распределения.") {
                    StrategyAmount("Неснижаемый остаток", settings.buffer, currency) { change(settings.copy(buffer = it.coerceAtLeast(0))) }
                }
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Изменения дохода", info = "Добавь ожидаемое повышение или премию. Нулевые суммы оставляют базовый доход без изменений.")
                StrategySetting("Повышение в месяц", "На сколько вырастет ежемесячный доход на руки. Введи только прибавку, прогноз прибавит её к обычному доходу начиная с указанного периода. Если начать с первого периода, прогноз вычтет доход, уже полученный в этом цикле.") {
                    StrategyAmount("Повышение в месяц", settings.raise, currency) { change(settings.copy(raise = it.coerceAtLeast(0))) }
                }
                if (settings.raise > 0) {
                    StrategySetting("С какого периода повышение", "Когда начнёт поступать повышенный доход. Период 1 — оставшаяся часть текущего бюджетного цикла, период 2 — следующий цикл.") {
                        StrategyIntField("С какого периода повышение", settings.raiseAt, 1..settings.months) { change(settings.copy(raiseAt = it)) }
                    }
                }
                StrategySetting("Премия", "Сколько премии поступит на руки в каждом выбранном периоде. Если премии не ожидаешь, оставь ноль.") {
                    StrategyAmount("Премия", settings.bonus, currency) { change(settings.copy(bonus = it.coerceAtLeast(0))) }
                }
                StrategySetting("Месяцы премии", "В какие бюджетные периоды ожидается премия. Даты соответствуют твоему бюджетному циклу. Можно отметить несколько периодов.") {
                    StrategyMonths(snapshot, settings.bonusMonths, settings.months) { change(settings.copy(bonusMonths = it)) }
                }
                if (settings.bonus > 0) {
                    StrategySetting("Премия на досрочку", "Какую долю премии разрешено направить на досрочку. Остальная часть предназначена резерву до его цели. Обычные расходы, обязательные платежи и выбранный порядок пополнения резерва действуют и в месяц премии.") {
                        StrategyIntField("Премия на досрочку, %", settings.bonusDebtPercent, 0..100) { change(settings.copy(bonusDebtPercent = it)) }
                    }
                }
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Резерв", info = "Это общая сумма на счетах, которые в приложении относятся к «Резерву». Настройки задают, сколько пополнять и когда свободные деньги смогут пойти на досрочку.")
                SectionTitle("Порядок пополнения", info = "Режим задаёт порядок после обязательных платежей, расходов и взносов в копилки.\n\n«Сначала резерв» — довести резерв до цели, затем делать досрочку.\n\n«Параллельно» — пополнять резерв до цели указанным месячным взносом, свободный остаток может пойти на досрочку.\n\n«Два этапа» — сначала довести резерв до минимума, затем пополнять взносами до цели и одновременно делать досрочку.\n\nУ досрочки действуют настройки премии, неснижаемого остатка и лимиты по кредитам.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SelectionChip("Сначала резерв", settings.reserveRule == ReserveRule.FIRST) { change(settings.copy(reserveRule = ReserveRule.FIRST)) }
                    SelectionChip("Параллельно", settings.reserveRule == ReserveRule.PARALLEL) { change(settings.copy(reserveRule = ReserveRule.PARALLEL)) }
                    SelectionChip("Два этапа", settings.reserveRule == ReserveRule.TWO_STEPS) { change(settings.copy(reserveRule = ReserveRule.TWO_STEPS)) }
                }
                Text("Для минимума и цели можно указать сумму или число месяцев. Заполненное число месяцев имеет приоритет.", style = MaterialTheme.typography.bodySmall)
                StrategySetting("Минимум резерва", "Какую сумму накопить перед досрочкой в режиме «Два этапа». Введи сумму, с которой готов начать досрочные платежи, или укажи число месяцев ниже.") {
                    StrategyAmount("Минимум резерва", settings.floor, currency) { change(settings.copy(floor = it.coerceAtLeast(0))) }
                }
                StrategySetting("Цель резерва", "До какой суммы пополнять резерв. Укажи желаемый полный запас или число месяцев ниже. Расчёт держит цель как минимум на уровне заданного минимума.") {
                    StrategyAmount("Цель резерва", settings.target, currency) { change(settings.copy(target = it.coerceAtLeast(0))) }
                }
                StrategySetting("Минимум, месяцев расходов", "На сколько месяцев должен хватить минимальный резерв. За один месяц берётся сумма «Минимальных расходов» и обязательных платежей по кредитам. Очисти поле, чтобы задать минимум суммой.") {
                    StrategyOptionalInt("Минимум, месяцев расходов", settings.floorMonths, 1..120) { change(settings.copy(floorMonths = it)) }
                }
                StrategySetting("Цель, месяцев расходов", "На сколько месяцев должен хватить полный резерв. Например, 3 — запас на три месяца минимальных расходов и обязательных платежей. Исходное число берётся из настройки резерва. Очисти поле, чтобы задать цель суммой.") {
                    StrategyOptionalInt("Цель, месяцев расходов", settings.targetMonths, 1..120) { change(settings.copy(targetMonths = it)) }
                }
                StrategySetting("Пополнение в месяц", "Сколько из свободных денег переводить в резерв в режиме «Параллельно», а в режиме «Два этапа» — после достижения минимума. Исходная сумма берётся из строки «Отложить» в «Плане» текущего периода, если она задана.") {
                    StrategyAmount("Пополнение в месяц", settings.contribution, currency) { change(settings.copy(contribution = it.coerceAtLeast(0))) }
                }
                StrategySetting("Использовать резерв при дефиците", "Разрешает прогнозу брать из резерва деньги, когда дохода и остатка на жизнь не хватает на расходы и обязательные платежи. При включении запас может опуститься ниже минимума. При выключении прогноз остановится при первом дефиците.") {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Использовать резерв при дефиците", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = settings.useReserve, onCheckedChange = { change(settings.copy(useReserve = it)) })
                    }
                }
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Стресс и пауза", info = "Проверь, переживёт ли бюджет несколько циклов без дохода, разовую трату или оба события. Это параметры прогноза и их можно оставить нулевыми.")
                StrategySetting("Длительность паузы", "Сколько бюджетных циклов не будет дохода и премий. На это время прогноз берёт «Минимальные расходы» и продолжает учитывать обязательные платежи. Ноль отключает паузу.") {
                    StrategyIntField("Длительность паузы, месяцев", settings.pauseMonths, 0..settings.months) { change(settings.copy(pauseMonths = it)) }
                }
                if (settings.pauseMonths > 0) {
                    StrategySetting("Пауза дохода с периода", "Выбери номер первого цикла без дохода. Период 1 — оставшаяся часть текущего цикла, период 2 — следующий.") {
                        StrategyIntField("Пауза дохода с периода", settings.pauseAt, 1..settings.months) { change(settings.copy(pauseAt = it)) }
                    }
                }
                StrategySetting("Разовый непредвиденный расход", "Дополнительная трата сверх месячного бюджета, например срочный ремонт. Укажи сумму, которую хочешь проверить. Ноль отключает этот расход.") {
                    StrategyAmount("Разовый непредвиденный расход", settings.shock, currency) { change(settings.copy(shock = it.coerceAtLeast(0))) }
                }
                if (settings.shock > 0) {
                    StrategySetting("Период разового расхода", "Выбери номер цикла, в котором прибавить всю разовую трату. Период 1 — оставшаяся часть текущего цикла, период 2 — следующий.") {
                        StrategyIntField("Период разового расхода", settings.shockAt, 1..settings.months) { change(settings.copy(shockAt = it)) }
                    }
                }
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
internal fun StrategyMonths(snapshot: StrategySnapshot, months: Set<Int>, horizon: Int, change: (Set<Int>) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val periods = remember(snapshot.period, horizon) {
        buildList {
            var period = snapshot.period
            repeat(horizon) {
                add(period)
                period = Period(period.endExclusive, period.endExclusive.plus(1, DateTimeUnit.MONTH))
            }
        }
    }
    val visible = months.filter { it in 1..horizon }.sorted()
    val summary = when (visible.size) {
        0 -> "Ничего не выбрано"
        1 -> strategyPeriodLabel(periods[visible.single() - 1], visible.single(), snapshot)
        else -> "Выбрано периодов: ${visible.size}"
    }
    Box {
        SecondaryButton(onClick = { expanded = true }) { Text("Месяцы премии · $summary") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            periods.forEachIndexed { index, period ->
                val number = index + 1
                val checked = number in months
                DropdownMenuItem(
                    text = { Text(strategyPeriodLabel(period, number, snapshot)) },
                    onClick = { change(if (checked) months - number else months + number) },
                    trailingIcon = { Checkbox(checked = checked, onCheckedChange = null) },
                )
            }
        }
    }
    if (months.size > visible.size) {
        Text("Периоды за пределами горизонта сохраняются и будут учтены, если его увеличить.", style = MaterialTheme.typography.bodySmall)
    }
}

private fun strategyPeriodLabel(period: Period, number: Int, snapshot: StrategySnapshot): String =
    "$number · ${strategyPeriodDates(period, if (number == 1) snapshot.today else period.start)}"

internal fun strategyPeriodDates(period: Period, start: LocalDate = period.start): String =
    "${DateFormat.dayMonth(start)} – ${DateFormat.dayMonthYear(period.lastDay)}"

@Composable
internal fun StrategySetting(title: String, help: String, content: @Composable () -> Unit) {
    Row(Modifier.widthIn(max = Ui.FormMaxWidth), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f)) { content() }
        InfoHint(title, help, Modifier.testTag("strategy-info-$title"))
    }
}

@Composable
private fun StrategyOverride(label: String, override: Long?, source: Long, currency: Currency, change: (Long?) -> Unit, sourceLabel: String = "План текущего периода") {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        StrategyAmount(label, override ?: source, currency) { change(it) }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (override == null) "Источник: $sourceLabel" else "Задано в сценарии · исходное значение (${sourceLabel}): ${MoneyFormat.format(Money(source, currency))}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
