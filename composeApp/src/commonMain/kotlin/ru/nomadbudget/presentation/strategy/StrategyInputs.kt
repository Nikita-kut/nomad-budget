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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import kotlinx.datetime.LocalDate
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
import ru.nomadbudget.presentation.format.CurrencyWords
import ru.nomadbudget.presentation.format.MoneyFormat
import ru.nomadbudget.presentation.format.rememberAmountTransformation

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StrategyInputs(snapshot: StrategySnapshot, settings: StrategySettings, change: (StrategySettings) -> Unit, onShowResult: (() -> Unit)? = null) {
    val currency = snapshot.rates.base
    val monthlyReserveBase = (settings.essential ?: settings.expenses ?: snapshot.expenses).coerceAtLeast(0L) +
        snapshot.debts.filter { !it.isClosed && it.currency == currency }.sumOf { it.monthlyPayment.minor.coerceAtLeast(0L) }
    val reserveModeNote = when (settings.reserveRule) {
        ReserveRule.FIRST -> "Все свободные деньги идут в резерв, пока он не достигнет цели. Досрочка кредитов начнётся после."
        ReserveRule.PARALLEL -> "Каждый месяц в резерв уходит заданный взнос, а свободный остаток можно направить на досрочку."
        ReserveRule.TWO_STEPS -> "Пока резерв меньше минимума, свободные деньги идут только в резерв. После минимума — взнос в резерв и досрочка одновременно."
    }
    val minimumReserveField: (@Composable () -> Unit)? = if (settings.reserveRule == ReserveRule.TWO_STEPS) {
        {
            StrategySetting("Минимум резерва", "Запас, после которого можно начинать досрочку. В режиме «В месяцах» прогноз сам умножит число месяцев на минимальные расходы и обязательные платежи по кредитам. Например, 1 месяц — запас на случай паузы дохода.") {
                StrategyAmountOrMonths(
                    label = "Минимум резерва",
                    amount = settings.floor,
                    months = settings.floorMonths,
                    currency = currency,
                    monthlyExpense = monthlyReserveBase,
                    onValueChange = { amount, months -> change(settings.copy(floor = amount, floorMonths = months)) },
                )
            }
        }
    } else null
    val reserveContributionField: (@Composable () -> Unit)? = if (settings.reserveRule != ReserveRule.FIRST) {
        {
            StrategySetting("Пополнение в месяц", "Сколько свободных денег переводить в резерв за месяц. Например, 30 000 ${CurrencyWords.inCurrency(currency)} при цели 600 000 ${CurrencyWords.inCurrency(currency)} закроют цель примерно за 20 месяцев. Исходное значение берётся из строки «Отложить» в «Плане» текущего периода.") {
                StrategyAmount("Пополнение в месяц", settings.contribution, currency) { change(settings.copy(contribution = it.coerceAtLeast(0))) }
            }
        }
    } else null
    Column(verticalArrangement = Arrangement.spacedBy(Ui.Gap)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Доходы, расходы и срок прогноза", info = "Базовый месяц для прогноза. Исходные суммы берутся из «Плана» текущего периода и повторяются в следующих циклах. Например, доход 150 000 ${CurrencyWords.inCurrency(currency)} и расходы 90 000 ${CurrencyWords.inCurrency(currency)} означают, что каждый месяц после расходов остаётся 60 000 ${CurrencyWords.inCurrency(currency)} до платежей по кредитам и взносов. Правки касаются только сценария.")
                StrategySetting("Месяцев прогноза", "На сколько бюджетных циклов считать вперёд. Например, 12 месяцев — год вперёд. Первый период идёт с сегодняшнего дня до конца текущего цикла.") {
                    StrategyMonthCount("Месяцев прогноза", settings.months, 1..120, change = { change(settings.copy(months = it)) })
                }
                StrategyPair(
                    first = {
                        StrategySetting("Доход в месяц", "Сколько обычно поступает на руки за полный цикл, например 150 000 ${CurrencyWords.inCurrency(currency)}. Исходное значение — доход по «Плану», включая уже полученный: в первом периоде прогноз учтёт только оставшуюся часть.") {
                            StrategyOverride("Доход в месяц", settings.income, snapshot.income, currency, { change(settings.copy(income = it)) })
                        }
                    },
                    second = {
                        StrategySetting("Расходы в месяц", "Обычные траты за полный цикл без платежей по кредитам, взносов в копилки и пополнения резерва — их прогноз считает отдельно. Например, 90 000 ${CurrencyWords.inCurrency(currency)} по конвертам «Плана». Крупную разовую трату лучше проверить в блоке «Стресс и пауза».") {
                            StrategyOverride("Расходы в месяц", settings.expenses, snapshot.expenses, currency, { change(settings.copy(expenses = it)) })
                        }
                    },
                )
                StrategyPair(
                    first = {
                        StrategySetting("Минимальные расходы", "Обязательные повседневные траты, если доход временно пропадёт: жильё, продукты, связь, транспорт. Например, из 90 000 ${CurrencyWords.inCurrency(currency)} обычных расходов необходимы 60 000 ${CurrencyWords.inCurrency(currency)}. Платежи по кредитам сюда не входят. Эта сумма также считается месяцем резерва. По умолчанию — обычные расходы.") {
                            StrategyOverride("Минимальные расходы", settings.essential, settings.expenses ?: snapshot.expenses, currency, { change(settings.copy(essential = it)) }, "обычные расходы")
                        }
                    },
                    second = {
                        StrategySetting("Запас на счетах «На жизнь»", "Сумма, которую прогноз не раздаёт в резерв, досрочку или копилки, а оставляет на текущих счетах. Например, из 50 000 ${CurrencyWords.inCurrency(currency)} свободных денег при запасе 20 000 ${CurrencyWords.inCurrency(currency)} распределится не больше 30 000 ${CurrencyWords.inCurrency(currency)}. На обычные траты и платежи по графику запас уходить может. Если оставлять ничего не нужно, укажи 0.") {
                            StrategyAmount("Запас на счетах «На жизнь»", settings.buffer, currency) { change(settings.copy(buffer = it.coerceAtLeast(0))) }
                        }
                    },
                )
            }
        }
        StrategyOptionalCard(
            title = "Изменения дохода",
            info = "Необязательный блок для ожидаемого повышения зарплаты или премии. Например, повышение на 20 000 ${CurrencyWords.inCurrency(currency)} со следующего периода увеличит доход со 150 000 до 170 000 ${CurrencyWords.inCurrency(currency)} в месяц. Пока блок выключен, доход остаётся базовым.",
            checked = settings.raise > 0 || settings.bonus > 0,
            onClear = { change(settings.copy(raise = 0, bonus = 0, bonusMonths = emptySet())) },
            summary = "Доход повторяется каждый месяц без изменений. Включи, если ждёшь повышение или премию.",
        ) {
            StrategyPair(
                first = {
                    StrategySetting("Повышение в месяц", "На сколько вырастет ежемесячный доход на руки. Вводи только прибавку, а не новую зарплату целиком: например, 20 000 ${CurrencyWords.inCurrency(currency)} к доходу 150 000 ${CurrencyWords.inCurrency(currency)} дадут 170 000 ${CurrencyWords.inCurrency(currency)} с выбранного периода.") {
                        StrategyAmount("Повышение в месяц", settings.raise, currency) { change(settings.copy(raise = it.coerceAtLeast(0))) }
                    }
                },
                second = if (settings.raise > 0) {
                    {
                        StrategySetting("С какого периода повышение", "Когда начнёт поступать повышенный доход. Период 1 — остаток текущего цикла с сегодняшнего дня, период 2 — следующий цикл. Если повышение начинается с первого периода, прогноз учтёт уже полученный доход.") {
                            StrategyPeriodChoice("С какого периода повышение", snapshot, settings.months, settings.raiseAt) { change(settings.copy(raiseAt = it)) }
                        }
                    }
                } else null,
            )
            StrategyPair(
                first = {
                    StrategySetting("Премия", "Сумма, которая поступит на руки в каждом выбранном периоде. Например, премия 100 000 ${CurrencyWords.inCurrency(currency)} дважды в год: укажи 100 000 ${CurrencyWords.inCurrency(currency)} и отметь два периода справа.") {
                        StrategyAmount("Премия", settings.bonus, currency) { change(settings.copy(bonus = it.coerceAtLeast(0))) }
                    }
                },
                second = {
                    StrategySetting("Месяцы премии", "В какие бюджетные периоды ожидается премия. Даты соответствуют твоему циклу. Можно отметить несколько периодов — премия поступит в каждом из них.") {
                        StrategyMonths(snapshot, settings.bonusMonths, settings.months) { change(settings.copy(bonusMonths = it)) }
                    }
                },
            )
            if (settings.bonus > 0 && settings.bonusMonths.isEmpty()) {
                Text("Премия пока не попадёт в прогноз: выбери хотя бы один период в поле «Месяцы премии».", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (settings.bonus > 0) {
                StrategySetting("Доля премии на досрочку", "Какую часть премии направить на досрочку. Например, 50 % от премии 100 000 ${CurrencyWords.inCurrency(currency)}: 50 000 ${CurrencyWords.inCurrency(currency)} пойдёт на досрочку по выбранной очереди, а 50 000 ${CurrencyWords.inCurrency(currency)} — в резерв до его цели.") {
                    StrategyPercentSlider("Доля премии на досрочку", settings.bonusDebtPercent) { change(settings.copy(bonusDebtPercent = it)) }
                }
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Резерв", info = "Общая сумма на счетах с назначением «Резерв». Прогноз пополняет резерв из свободных денег после расходов, обязательных платежей по кредитам и взносов в копилки.")
                SectionTitle("Порядок пополнения", info = "Порядок распределения свободных денег:\n\n«Сначала резерв» — довести резерв до цели, затем делать досрочку.\n\n«Параллельно» — пополнять резерв до цели заданным взносом, остаток может пойти на досрочку.\n\n«Два этапа» — сначала довести резерв до минимума, затем пополнять взносом до цели и одновременно делать досрочку.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SelectionChip("Сначала резерв", settings.reserveRule == ReserveRule.FIRST) { change(settings.copy(reserveRule = ReserveRule.FIRST)) }
                    SelectionChip("Параллельно", settings.reserveRule == ReserveRule.PARALLEL) { change(settings.copy(reserveRule = ReserveRule.PARALLEL)) }
                    SelectionChip("Два этапа", settings.reserveRule == ReserveRule.TWO_STEPS) { change(settings.copy(reserveRule = ReserveRule.TWO_STEPS)) }
                }
                Text(reserveModeNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                StrategyPair(
                    first = minimumReserveField,
                    second = {
                        StrategySetting("Цель резерва", "До какой суммы пополнять резерв. Например, 6 месяцев расходов — запас на полгода жизни без дохода. В режиме «Два этапа», если цель меньше минимума, прогноз считает целью минимум.") {
                            StrategyAmountOrMonths(
                                label = "Цель резерва",
                                amount = settings.target,
                                months = settings.targetMonths,
                                currency = currency,
                                monthlyExpense = monthlyReserveBase,
                                defaultMonths = 6,
                                onValueChange = { amount, months -> change(settings.copy(target = amount, targetMonths = months)) },
                            )
                        }
                    },
                )
                StrategyPair(
                    first = reserveContributionField,
                    second = {
                        StrategySetting("Использовать резерв при дефиците", "Разрешает брать из резерва деньги, когда дохода не хватает на расходы и обязательные платежи. Например, при нехватке 15 000 ${CurrencyWords.inCurrency(currency)} в марте прогноз снимет их с резерва и продолжит расчёт. Если выключено, прогноз остановится в первом месяце нехватки.") {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Использовать резерв при дефиците", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = settings.useReserve, onCheckedChange = { change(settings.copy(useReserve = it)) })
                            }
                        }
                    },
                )
            }
        }
        StrategyOptionalCard(
            title = "Стресс и пауза",
            info = "Необязательная проверка сложных месяцев. Например, пауза дохода на 3 месяца покажет, хватит ли резерва на минимальные расходы и кредиты, а разовый расход 80 000 ${CurrencyWords.inCurrency(currency)} — переживёт ли его бюджет в выбранном периоде.",
            checked = settings.pauseMonths > 0 || settings.shock > 0,
            onClear = { change(settings.copy(pauseMonths = 0, shock = 0)) },
            summary = "Без проверки сложных месяцев. Включи, чтобы проверить паузу дохода или крупную разовую трату.",
        ) {
            StrategyPair(
                first = {
                    StrategySetting("Длительность паузы", "Сколько бюджетных циклов подряд не будет дохода и премий. Во время паузы прогноз тратит только «Минимальные расходы» и платежи по кредитам. Например, 2 месяца — проверка потери дохода на два цикла.") {
                        StrategyMonthCount("Длительность паузы", settings.pauseMonths, 0..settings.months, change = { change(settings.copy(pauseMonths = it)) })
                    }
                },
                second = if (settings.pauseMonths > 0) {
                    {
                        StrategySetting("Пауза дохода с периода", "С какого периода начнётся пауза. Период 1 — остаток текущего цикла, период 2 — следующий бюджетный цикл.") {
                            StrategyPeriodChoice("Пауза дохода с периода", snapshot, settings.months, settings.pauseAt) { change(settings.copy(pauseAt = it)) }
                        }
                    }
                } else null,
            )
            StrategyPair(
                first = {
                    StrategySetting("Разовый непредвиденный расход", "Крупная трата сверх обычного месячного бюджета, например срочный ремонт на 80 000 ${CurrencyWords.inCurrency(currency)}. Прогноз добавит её к расходам один раз в выбранном периоде.") {
                        StrategyAmount("Разовый непредвиденный расход", settings.shock, currency) { change(settings.copy(shock = it.coerceAtLeast(0))) }
                    }
                },
                second = if (settings.shock > 0) {
                    {
                        StrategySetting("Период разового расхода", "В каком цикле возникнет эта трата. Период 1 — остаток текущего цикла, период 2 — следующий.") {
                            StrategyPeriodChoice("Период разового расхода", snapshot, settings.months, settings.shockAt) { change(settings.copy(shockAt = it)) }
                        }
                    }
                } else null,
            )
        }
        if (onShowResult != null) {
            TextButton(onClick = onShowResult) { Text("Посмотреть прогноз →") }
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
    val periods = strategyPeriods(snapshot, horizon)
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

internal fun strategyPeriodLabel(period: Period, number: Int, snapshot: StrategySnapshot): String =
    "$number · ${strategyPeriodDates(period, if (number == 1) snapshot.today else period.start)}"

internal fun strategyPeriodDates(period: Period, start: LocalDate = period.start): String =
    "${DateFormat.dayMonth(start)} – ${DateFormat.dayMonthYear(period.lastDay)}"

@Composable
internal fun StrategySetting(title: String, help: String, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
