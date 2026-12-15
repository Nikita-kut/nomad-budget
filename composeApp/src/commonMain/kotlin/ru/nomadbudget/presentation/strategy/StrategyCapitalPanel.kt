package ru.nomadbudget.presentation.strategy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import ru.nomadbudget.domain.logic.CapitalOutcome
import ru.nomadbudget.domain.logic.DebtRole
import ru.nomadbudget.domain.logic.StrategyCapital
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.presentation.components.Ui
import ru.nomadbudget.presentation.format.MoneyFormat

@Composable
fun StrategyCapitalPanel(snapshot: StrategySnapshot, settings: StrategySettings, change: (StrategySettings) -> Unit) {
    val currency = snapshot.rates.base
    val outcomes = remember(snapshot, settings) { StrategyCapital.compare(snapshot, settings) }
    val current = outcomes[2]
    val end = current.result.takeIf { it.error == null }?.rows?.lastOrNull()
    val target = StrategyCapital.targetCapital(settings.monthlyGoal, settings.payoutPercent)
    val mortgages = snapshot.debts.filter { !it.isClosed && settings.loans[it.id]?.role == DebtRole.MORTGAGE }
    val mortgageTarget = mortgages.takeIf { loans -> loans.all { it.currency == currency } }
        ?.let { StrategyCapital.targetCapital(it.sumOf { loan -> loan.monthlyPayment.minor }, settings.payoutPercent) }
    val targetMonth = if (target != null && current.result.error == null) StrategyCapital.targetMonth(current.result, target) else null
    val realTargetMonth = if (target != null && current.result.error == null) StrategyCapital.targetMonth(current.result, target, settings.inflationPercent) else null
    var rateInput by remember { mutableStateOf("-5, 0, 8, 10, 12") }
    val rates = remember(rateInput) { rateInput.split(';', ',', ' ').mapNotNull { it.trim().toDoubleOrNull() }.filter { it >= -100.0 }.distinct().take(8) }
    val grid = remember(snapshot, settings, rates) { StrategyCapital.sensitivity(snapshot, settings, rates) }
    val breakEven = remember(snapshot, settings) { if (mortgages.isEmpty()) null else StrategyCapital.breakEvenReturn(snapshot, settings) }

    Column(verticalArrangement = Arrangement.spacedBy(Ui.Gap)) {
        Text("Капитал после дорогих долгов", style = MaterialTheme.typography.titleLarge)
        Text("Прогноз на одном снимке и одинаковом бюджете. Стоимость имущества в учтённый капитал не входит.", style = MaterialTheme.typography.bodySmall)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Сравнение решений", style = MaterialTheme.typography.titleMedium)
                Text("После достижения резерва свободные деньги идут в инвестиции или досрочку ипотеки.", style = MaterialTheme.typography.bodySmall)
                if (mortgages.isEmpty()) {
                    Text("Ипотека не выбрана. Назначьте её в разделе «Долги», чтобы сравнить варианты.")
                    OutcomeRow(outcomes.first(), currency, false)
                } else {
                    PercentField("Доля на ипотеку в гибриде, %", settings.mortgagePercent.toDouble(), 0.0..100.0, { change(settings.copy(mortgagePercent = it.toInt())) })
                    outcomes.forEach { outcome -> OutcomeRow(outcome, currency) }
                    Text("Порог доходности по конечному капиталу: ${breakEven?.let(MoneyFormat::formatPercentValue) ?: "не определяется на этом горизонте"}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Калькулятор капитала", style = MaterialTheme.typography.titleMedium)
                StrategyAmount("Начальный инвестиционный капитал", settings.invested, currency) { change(settings.copy(invested = it.coerceAtLeast(0L))) }
                PercentField("Годовая полная доходность, %", settings.returnPercent, -100.0..100.0, { change(settings.copy(returnPercent = it)) })
                PercentField("Годовая ставка денежных выплат, %", settings.payoutPercent, 0.0..100.0, { change(settings.copy(payoutPercent = it)) })
                PercentField("Инфляция в год, %", settings.inflationPercent, -99.0..100.0, { change(settings.copy(inflationPercent = it)) })
                StrategyAmount("Цель выплаты в месяц", settings.monthlyGoal, currency) { change(settings.copy(monthlyGoal = it.coerceAtLeast(0L))) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Выводить выплаты", modifier = Modifier.weight(1f))
                    Switch(checked = settings.withdraw, onCheckedChange = { change(settings.copy(withdraw = it)) })
                }
                Text("Выплата из портфеля уменьшает его стоимость. Полная доходность и ставка выплаты — разные предположения.", style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                Metric("Инвестиции в конце", amount(end?.invested, currency))
                Metric("Месячный эквивалент выплаты", amount(end?.invested?.let { StrategyCapital.monthlyPayout(it, settings.payoutPercent) }, currency))
                Metric("Эквивалент в сегодняшних деньгах", amount(end?.invested?.let { StrategyCapital.monthlyPayout(it, settings.payoutPercent) }?.let { StrategyCapital.realAmount(it, settings.inflationPercent, settings.months) }, currency))
                Metric("Капитал для цели", amount(target, currency))
                if (mortgages.isNotEmpty()) Metric("Капитал для обязательного платежа", amount(mortgageTarget, currency))
                Text(if (target == null) "При нулевой или отрицательной ставке выплат цель в этой модели не рассчитывается." else "Цель: ${targetMonth?.let { "месяц $it" } ?: "за горизонт не достигнута"}; с учётом инфляции: ${realTargetMonth?.let { "месяц $it" } ?: "за горизонт не достигнута"}.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Чувствительность к доходности", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = rateInput, onValueChange = { rateInput = it }, label = { Text("Ставки, % через запятую") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Text("Все значения — редактируемые гипотезы, не обещание доходности.", style = MaterialTheme.typography.bodySmall)
                grid.forEach { scenario ->
                    Text(MoneyFormat.formatPercentValue(scenario.returnPercent), style = MaterialTheme.typography.titleSmall)
                    scenario.outcomes.take(if (mortgages.isEmpty()) 1 else scenario.outcomes.size).forEach { outcome ->
                        Metric(outcome.policy.title, outcome.result.error ?: amount(outcome.net, currency))
                        if (outcome.result.error == null) {
                            Metric("Инвестиции", amount(outcome.result.rows.lastOrNull()?.invested, currency))
                            Metric("Выплата в месяц", amount(outcome.result.rows.lastOrNull()?.invested?.let { StrategyCapital.monthlyPayout(it, settings.payoutPercent) }, currency))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutcomeRow(outcome: CapitalOutcome, currency: Currency, hasMortgage: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(outcome.policy.title, style = MaterialTheme.typography.titleSmall)
        val error = outcome.result.error
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error)
        } else {
            Metric("Доступный капитал", amount(outcome.liquid, currency))
            if (hasMortgage) Metric("Остаток ипотеки", amount(outcome.mortgageDebt, currency))
            Metric("Учтённый чистый капитал", amount(outcome.net, currency))
            Metric("Проценты по всем долгам", amount(outcome.interest, currency))
            Metric("Инвестиционный результат", amount(outcome.investmentResult, currency))
            Metric("Следующий платёж", amount(outcome.nextPayment, currency))
            if (hasMortgage) Text("Ипотека: ${outcome.mortgageFinish?.let { "погашена в месяце $it" } ?: "не погашена на горизонте"}", style = MaterialTheme.typography.bodySmall)
        }
        HorizontalDivider()
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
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
    minor?.let { MoneyFormat.format(Money(it, currency), false) } ?: "—"
