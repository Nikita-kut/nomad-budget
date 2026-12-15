package ru.nomadbudget.presentation.strategy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
        Text("Капитал после дорогих долгов", style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CapitalHeading(
                    "Чистый капитал в конце прогноза",
                    "Деньги на жизнь, резерв, инвестиции и копилки за вычетом долгов. Стоимость имущества не учитывается. После достижения резерва свободные деньги идут в инвестиции или на досрочное погашение ипотеки.",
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
                    PercentField("Доля на ипотеку в гибриде, %", settings.mortgagePercent.toDouble(), 0.0..100.0) {
                        change(settings.copy(mortgagePercent = it.toInt()))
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
                "Оценка для заданной доли на ипотеку. Полная доходность и ставка выплат задаются отдельно. Если выводить выплаты, стоимость портфеля уменьшается.",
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
                Column(Modifier.widthIn(max = Ui.FormMaxWidth), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StrategyAmount("Начальный инвестиционный капитал", settings.invested, currency) { change(settings.copy(invested = it.coerceAtLeast(0L))) }
                    PercentField("Годовая полная доходность, %", settings.returnPercent, -100.0..100.0) { change(settings.copy(returnPercent = it)) }
                    PercentField("Годовая ставка выплат, %", settings.payoutPercent, 0.0..100.0) { change(settings.copy(payoutPercent = it)) }
                    PercentField("Инфляция в год, %", settings.inflationPercent, -99.0..100.0) { change(settings.copy(inflationPercent = it)) }
                    StrategyAmount("Цель выплаты в месяц", settings.monthlyGoal, currency) { change(settings.copy(monthlyGoal = it.coerceAtLeast(0L))) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.Gap)) {
                        Text("Выводить выплаты", modifier = Modifier.weight(1f))
                        Switch(checked = settings.withdraw, onCheckedChange = { change(settings.copy(withdraw = it)) })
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
                "Чувствительность к доходности",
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
                    modifier = Modifier.widthIn(max = Ui.FormMaxWidth).fillMaxWidth(),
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
    Metric("Доступный капитал", amount(outcome.liquid, currency))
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
    Metric("Результат инвестиций", MoneyFormat.formatSigned(Money(outcome.investmentResult, currency)), color = investmentColor)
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
        modifier = Modifier.widthIn(max = Ui.FormMaxWidth).fillMaxWidth(),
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
