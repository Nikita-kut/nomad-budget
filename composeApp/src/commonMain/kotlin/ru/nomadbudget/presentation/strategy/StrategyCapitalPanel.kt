package ru.nomadbudget.presentation.strategy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import ru.nomadbudget.domain.logic.CapitalOutcome
import ru.nomadbudget.domain.logic.CapitalPolicy
import ru.nomadbudget.domain.logic.CapitalSensitivity
import ru.nomadbudget.domain.logic.DebtRole
import ru.nomadbudget.domain.logic.StrategyCapital
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.presentation.components.InfoHint
import ru.nomadbudget.presentation.components.Ui
import ru.nomadbudget.presentation.format.AmountMask
import ru.nomadbudget.presentation.format.DateFormat
import ru.nomadbudget.presentation.format.CurrencyWords
import ru.nomadbudget.presentation.format.MoneyFormat
import ru.nomadbudget.presentation.theme.AppTheme

@Composable
fun StrategyCapitalPanel(snapshot: StrategySnapshot, settings: StrategySettings, change: (StrategySettings) -> Unit) {
    val currency = snapshot.rates.base
    val mortgages = snapshot.debts.filter { !it.isClosed && settings.loans[it.id]?.role == DebtRole.MORTGAGE }
    val hasMortgage = mortgages.isNotEmpty()
    val outcomes = remember(snapshot, settings) { StrategyCapital.compare(snapshot, settings) }
    val groups = remember(outcomes) { groupCapitalOutcomes(outcomes) }
    var comparisonDetails by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(Ui.Gap)) {
        Text("Капитал после приоритетных долгов", style = MaterialTheme.typography.titleLarge)
        CapitalNote("Сравни, что даст больше капитала к концу прогноза: ипотечная досрочка, инвестиции или распределение между ними.")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CapitalHeading(
                    "Чистый капитал в конце прогноза",
                    "Деньги на жизнь, резерв, инвестиции и копилки за вычетом долгов. Прогноз учитывает финансовые активы. Свободные деньги идут в инвестиции или на ипотеку после закрытия приоритетных долгов и достижения цели резерва.",
                )
                if (!hasMortgage) {
                    CapitalNote("Чтобы сравнить варианты, назначь ипотеку в разделе «Долги».")
                }
                OutcomeList(groups, currency, hasMortgage) { outcome ->
                    if (comparisonDetails) ComparisonDetails(outcome, currency, hasMortgage)
                }
                if (outcomes.any { it.result.error == null } || hasMortgage) {
                    TextButton(onClick = { comparisonDetails = !comparisonDetails }) {
                        Text(if (comparisonDetails) "Скрыть детали капитала" else "Детали капитала")
                    }
                }
                if (comparisonDetails && hasMortgage) {
                    StrategySetting("Доля свободных денег на ипотеку", "В варианте «Ипотека и инвестиции» эта доля свободных денег идёт на досрочку ипотеки, остальное — в инвестиции.") {
                        StrategyPercentSlider("Доля свободных денег на ипотеку", settings.mortgagePercent) {
                            change(settings.copy(mortgagePercent = it))
                        }
                    }
                    val breakEven = remember(snapshot, settings) { StrategyCapital.breakEvenReturn(snapshot, settings) }
                    CapitalNote(breakEven?.let { "При доходности около ${percent(it)} инвестиции и досрочное погашение дают одинаковый чистый капитал." }
                        ?: "На этом горизонте порог равной доходности не определяется.")
                }
            }
        }

        val current = outcomes.first { it.policy == CapitalPolicy.HYBRID }
        val mortgageTarget = mortgages.takeIf { hasMortgage && it.all { loan -> loan.currency == currency } }
            ?.let { StrategyCapital.targetCapital(it.sumOf { loan -> loan.monthlyPayment.minor }, settings.payoutPercent) }
        CapitalCalculator(current, settings, currency, hasMortgage, mortgageTarget, change)
        SensitivityCard(snapshot, settings, currency, hasMortgage)
    }
}

@Composable
private fun CapitalCalculator(
    current: CapitalOutcome,
    settings: StrategySettings,
    currency: Currency,
    hasMortgage: Boolean,
    mortgageTarget: Long?,
    change: (StrategySettings) -> Unit,
) {
    val result = current.result
    val end = result.rows.lastOrNull().takeIf { result.error == null }
    val payout = end?.invested?.let { StrategyCapital.monthlyPayout(it, settings.payoutPercent) }
    val target = StrategyCapital.targetCapital(settings.monthlyGoal, settings.payoutPercent)
    val targetMonth = target?.takeIf { end != null }?.let { StrategyCapital.targetMonth(result, it) }
    var expanded by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CapitalHeading(
                "Выплаты из инвестиций",
                "Показывает возможную ежемесячную выплату из портфеля. Например, портфель 3 000 000 ${CurrencyWords.inCurrency(currency)} при ставке выплат 4 % в год даёт около 10 000 ${CurrencyWords.inCurrency(currency)} в месяц. В деталях можно указать рост портфеля, вывод выплат и желаемый доход.",
            )
            Metric("Выплата в месяц в конце прогноза", amount(payout, currency), emphasized = true)
            Metric("Капитал для цели", amount(target, currency))
            when {
                target == null -> CapitalNote("Для расчёта цели нужна положительная ставка выплат.")
                end != null -> CapitalNote("Цель · ${targetStatus(targetMonth)}")
            }
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Скрыть параметры выплат" else "Параметры и детали выплат")
            }
            if (expanded) {
                HorizontalDivider()
                Metric("Инвестиции в конце прогноза", amount(end?.invested, currency))
                Metric("Выплата в сегодняшних деньгах", amount(payout?.let { StrategyCapital.realAmount(it, settings.inflationPercent, settings.months) }, currency))
                if (hasMortgage) Metric("Капитал для платежа по ипотеке", amount(mortgageTarget, currency))
                if (target != null && end != null) {
                    val realTargetMonth = StrategyCapital.targetMonth(result, target, settings.inflationPercent)
                    CapitalNote("Цель с учётом инфляции · ${targetStatus(realTargetMonth)}")
                }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StrategyPair(
                        first = {
                            StrategySetting("Инвестиции на сегодня", "Текущая стоимость портфеля по брокерскому отчёту в базовой валюте. Например, в отчёте 500 000 ${CurrencyWords.inCurrency(currency)} — укажи 500 000 ${CurrencyWords.inCurrency(currency)}. Если этот брокерский счёт уже добавлен в приложение как «На жизнь» или «Резерв», он уже учтён: оставь 0, чтобы не посчитать деньги дважды.") {
                                StrategyAmount("Инвестиции на сегодня", settings.invested, currency) { change(settings.copy(invested = it.coerceAtLeast(0L))) }
                            }
                        },
                        second = {
                            StrategySetting("Годовая доходность портфеля", "На сколько процентов в год, по твоему предположению, вырастет портфель. Например, 8 % годовых: 100 000 ${CurrencyWords.inCurrency(currency)} через год станут примерно 108 000 ${CurrencyWords.inCurrency(currency)}. Исходная ставка берётся из настроек приложения. Это допущение для сравнения, а не гарантия — ниже можно проверить другие ставки.") {
                                PercentField("Годовая доходность портфеля, %", settings.returnPercent, -100.0..100.0) { change(settings.copy(returnPercent = it)) }
                            }
                        },
                    )
                    StrategyPair(
                        first = {
                            StrategySetting("Годовая ставка выплат", "Какую долю портфеля можно извлекать за год. Например, 4 % от портфеля 1 200 000 ${CurrencyWords.inCurrency(currency)} — около 4 000 ${CurrencyWords.inCurrency(currency)} в месяц. Прогноз делит годовую ставку на 12 для оценки месячной выплаты.") {
                                PercentField("Годовая ставка выплат, %", settings.payoutPercent, 0.0..100.0) { change(settings.copy(payoutPercent = it)) }
                            }
                        },
                        second = {
                            StrategySetting("Инфляция в год", "Ожидаемый рост цен за год. Например, 6 %: через год 100 000 ${CurrencyWords.inCurrency(currency)} купят примерно столько же, сколько сегодня 94 000 ${CurrencyWords.inCurrency(currency)}. Используется, чтобы показать будущие выплаты в сегодняшних деньгах.") {
                                PercentField("Инфляция в год, %", settings.inflationPercent, -99.0..100.0) { change(settings.copy(inflationPercent = it)) }
                            }
                        },
                    )
                    StrategySetting("Желаемая выплата в месяц", "Какую сумму хочешь получать из инвестиций за месяц. Например, 50 000 ${CurrencyWords.inCurrency(currency)} в месяц при ставке выплат 4 % потребуют портфеля около 15 000 000 ${CurrencyWords.inCurrency(currency)}. Прогноз покажет нужный капитал и срок достижения.") {
                        StrategyAmount("Желаемая выплата в месяц", settings.monthlyGoal, currency) { change(settings.copy(monthlyGoal = it.coerceAtLeast(0L))) }
                    }
                    StrategySetting("Выводить выплаты", "Снимать рассчитанную выплату из портфеля в каждом периоде. Например, выплата 4 000 ${CurrencyWords.inCurrency(currency)} уменьшит портфель на 4 000 ${CurrencyWords.inCurrency(currency)} и поступит на счёт «На жизнь», где сможет пойти на расходы.") {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.Gap)) {
                            Text("Выводить выплаты", modifier = Modifier.weight(1f))
                            Switch(checked = settings.withdraw, onCheckedChange = { change(settings.copy(withdraw = it)) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SensitivityCard(snapshot: StrategySnapshot, settings: StrategySettings, currency: Currency, hasMortgage: Boolean) {
    var rateInput by remember { mutableStateOf("-5, 0, 8, 10, 12") }
    var expanded by remember { mutableStateOf(false) }
    val rates = remember(rateInput) {
        rateInput.split(';', ',', ' ').mapNotNull { it.trim().toDoubleOrNull() }
            .filter { it.isFinite() && it >= -100.0 }.distinct().take(8)
    }
    val groupedRates = remember(snapshot, settings, rates) {
        groupCapitalRates(StrategyCapital.sensitivity(snapshot, settings, rates))
            .map { (outcomes, rates) -> rates to groupCapitalOutcomes(outcomes) }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CapitalHeading(
                "Если доходность окажется другой",
                "Чистый капитал в конце прогноза при разных предположениях о годовой доходности. Остальные параметры одинаковы.",
            )
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Скрыть ставки и детали" else "Ставки и детали прогноза")
            }
            if (expanded) {
                OutlinedTextField(
                    value = rateInput,
                    onValueChange = { rateInput = it },
                    label = { Text("Ставки через запятую, %") },
                    supportingText = { Text("До 8 ставок. Дробную часть отделяй точкой.") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            }
            if (groupedRates.isEmpty()) CapitalNote("Добавь хотя бы одну ставку от −100 %.")
            if (hasMortgage && groupedRates.isNotEmpty()) CapitalNote("Чистый капитал в конце прогноза")
            groupedRates.forEachIndexed { index, (rates, groups) ->
                if (index > 0) HorizontalDivider()
                Text(rates.joinToString(", ", transform = ::percent), style = MaterialTheme.typography.titleSmall)
                OutcomeList(groups, currency, hasMortgage) { outcome ->
                    if (expanded) {
                        val invested = outcome.result.rows.lastOrNull()?.invested
                        Metric("Инвестиции в конце прогноза", amount(invested, currency))
                        Metric("Выплата в месяц", amount(invested?.let { StrategyCapital.monthlyPayout(it, settings.payoutPercent) }, currency))
                    }
                }
            }
        }
    }
}

internal fun groupCapitalOutcomes(outcomes: List<CapitalOutcome>): List<List<CapitalOutcome>> =
    outcomes.groupBy { it.copy(policy = CapitalPolicy.INVEST) }.values.toList()

internal fun groupCapitalRates(scenarios: List<CapitalSensitivity>): Map<List<CapitalOutcome>, List<Double>> =
    scenarios.groupBy({ it.outcomes }, { it.returnPercent })

@Composable
private fun OutcomeList(
    groups: List<List<CapitalOutcome>>,
    currency: Currency,
    hasMortgage: Boolean,
    details: @Composable (CapitalOutcome) -> Unit,
) {
    val netValues = groups.mapNotNull { group -> group.first().takeIf { it.result.error == null }?.net }
    val highest = netValues.maxOrNull()
    val lowest = netValues.minOrNull()
    groups.forEachIndexed { index, group ->
        if (index > 0) HorizontalDivider()
        val outcome = group.first()
        val label = if (hasMortgage) group.joinToString(" · ") { it.policy.title } else "Чистый капитал"
        if (outcome.result.error != null) {
            if (hasMortgage) Text(label, style = MaterialTheme.typography.titleSmall)
            ForecastError(outcome, currency)
        } else {
            val color = when {
                AmountMask.hidden || highest == lowest -> Color.Unspecified
                outcome.net == highest -> AppTheme.colors.good
                outcome.net == lowest -> AppTheme.colors.bad
                else -> Color.Unspecified
            }
            Metric(label, amount(outcome.net, currency), emphasized = true, color = color)
            details(outcome)
        }
    }
}

@Composable
private fun ComparisonDetails(outcome: CapitalOutcome, currency: Currency, hasMortgage: Boolean) {
    Metric("На жизнь, резерв и инвестиции", amount(outcome.liquid, currency))
    if (hasMortgage) {
        Metric("Остаток ипотеки", amount(outcome.mortgageDebt, currency))
        val paidOff = outcome.mortgageFinish?.let { "погашена в месяце $it" }
        CapitalNote("Ипотека · ${paidOff ?: "не погашена за этот срок"}")
    }
    Metric("Проценты по всем долгам", amount(outcome.interest, currency))
    val investmentColor = when {
        AmountMask.hidden -> Color.Unspecified
        outcome.investmentResult > 0L -> AppTheme.colors.good
        outcome.investmentResult < 0L -> AppTheme.colors.bad
        else -> Color.Unspecified
    }
    Metric("Рост или падение инвестиций", MoneyFormat.formatSigned(Money(outcome.investmentResult, currency)), color = investmentColor)
    Metric("Следующий платёж", amount(outcome.nextPayment, currency))
}

@Composable
private fun ForecastError(outcome: CapitalOutcome, currency: Currency) {
    val error = outcome.result.error ?: return
    Text(error, style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.bad)
    if (outcome.result.deficit > 0L) {
        Metric("Не хватает", amount(outcome.result.deficit, currency))
    }
    outcome.result.rows.lastOrNull()?.let { row ->
        CapitalNote("Последний рассчитанный период — до ${DateFormat.dayMonthYear(row.period.lastDay)}")
    }
}

@Composable
private fun CapitalHeading(title: String, info: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium)
        InfoHint(title, info)
    }
}

@Composable
private fun CapitalNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Metric(label: String, value: String, emphasized: Boolean = false, color: Color = Color.Unspecified) {
    val style = if (emphasized) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = style)
        Text(value, Modifier.weight(1f), style = style, textAlign = TextAlign.End, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
private fun PercentField(label: String, value: Double, range: ClosedFloatingPointRange<Double>, change: (Double) -> Unit) {
    var draft by remember { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = draft,
        onValueChange = { input ->
            draft = input
            input.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in range }?.let(change)
        },
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun amount(minor: Long?, currency: Currency): String =
    minor?.let { MoneyFormat.format(Money(it, currency)) } ?: "—"

private fun percent(value: Double): String =
    (if (value < 0.0) "−" else "") + MoneyFormat.formatPercentValue(abs(value))

private fun targetStatus(month: Int?): String = when (month) {
    null -> "за этот срок не достигнута"
    0 -> "достигнута на старте"
    else -> "месяц $month"
}
