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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.nomadbudget.domain.logic.DebtOrder
import ru.nomadbudget.domain.logic.DebtRole
import ru.nomadbudget.domain.logic.StrategyLoan
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.model.Debt
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.presentation.components.SectionTitle
import ru.nomadbudget.presentation.components.SelectionChip
import ru.nomadbudget.presentation.components.Ui
import ru.nomadbudget.presentation.format.MoneyFormat

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StrategyDebts(snapshot: StrategySnapshot, settings: StrategySettings, change: (StrategySettings) -> Unit) {
    val debts = snapshot.debts.filter { !it.isClosed || it.isActiveIn(snapshot.period) }
    val ordered = if (settings.order == DebtOrder.MANUAL) debts.sortedWith(compareBy<Debt> { settings.loans[it.id]?.rank ?: Int.MAX_VALUE }.thenBy { it.name }) else debts
    fun update(id: String, loan: StrategyLoan) = change(settings.copy(loans = settings.loans + (id to loan)))
    Column(verticalArrangement = Arrangement.spacedBy(Ui.Gap)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("Очередь досрочки")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SelectionChip("Защита", settings.order == DebtOrder.SAFETY) { change(settings.copy(order = DebtOrder.SAFETY)) }
                    SelectionChip("По ставке", settings.order == DebtOrder.RATE) { change(settings.copy(order = DebtOrder.RATE)) }
                    SelectionChip("Малый остаток", settings.order == DebtOrder.SMALLEST) { change(settings.copy(order = DebtOrder.SMALLEST)) }
                    SelectionChip("Вручную", settings.order == DebtOrder.MANUAL) {
                        val existing = debts.mapNotNull { settings.loans[it.id]?.rank }
                        val initial = if (existing.size == debts.size && existing.distinct().size == debts.size) debts.sortedBy { settings.loans[it.id]?.rank } else debts
                        val ranked = initial.withIndex().associate { (index, debt) -> debt.id to (settings.loans[debt.id] ?: StrategyLoan()).copy(rank = index) }
                        change(settings.copy(order = DebtOrder.MANUAL, loans = settings.loans + ranked))
                    }
                }
                StrategyDebtInt("Ипотеке после приоритетных долгов, %", settings.mortgagePercent, 0..100) { change(settings.copy(mortgagePercent = it)) }
            }
        }
        if (debts.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text("Открытых кредитов нет", modifier = Modifier.padding(Ui.CardPadding), style = MaterialTheme.typography.bodyMedium)
            }
        }
        ordered.forEachIndexed { index, debt ->
            val loan = settings.loans[debt.id] ?: StrategyLoan(rank = index)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(debt.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Остаток ${MoneyFormat.format(debt.principalRemaining)} · платёж ${MoneyFormat.format(debt.monthlyPayment)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    debt.ratePercent?.let { Text("Ставка ${MoneyFormat.formatPercentValue(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    snapshot.firstDue[debt.id]?.let { due ->
                        Text("К оплате в первом месяце ${MoneyFormat.format(Money(due, debt.currency))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("Роль кредита", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SelectionChip("Приоритет", loan.role == DebtRole.PRIORITY) { update(debt.id, loan.copy(role = DebtRole.PRIORITY)) }
                        SelectionChip("Ипотека", loan.role == DebtRole.MORTGAGE) { update(debt.id, loan.copy(role = DebtRole.MORTGAGE)) }
                        SelectionChip("По графику", loan.role == DebtRole.SCHEDULE) { update(debt.id, loan.copy(role = DebtRole.SCHEDULE)) }
                    }
                    if (loan.role != DebtRole.SCHEDULE) {
                        Text("После досрочки", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            SelectionChip("Сократить срок", !loan.reducePayment) { update(debt.id, loan.copy(reducePayment = false)) }
                            SelectionChip("Снизить платёж", loan.reducePayment) { update(debt.id, loan.copy(reducePayment = true)) }
                        }
                        StrategyDebtInt("Досрочка с месяца", loan.fromMonth, 1..settings.months) { update(debt.id, loan.copy(fromMonth = it)) }
                        StrategyDebtLimit("Лимит досрочки", loan.limit, debt.currency, { update(debt.id, loan.copy(limit = it)) })
                    }
                    if (settings.order == DebtOrder.MANUAL && loan.role != DebtRole.SCHEDULE) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Приоритет ${index + 1}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            if (index > 0) SelectionChip("Выше", false) {
                                val other = ordered[index - 1]
                                val otherLoan = settings.loans[other.id] ?: StrategyLoan(rank = index - 1)
                                change(settings.copy(loans = settings.loans + (debt.id to loan.copy(rank = index - 1)) + (other.id to otherLoan.copy(rank = index))))
                            }
                            if (index < ordered.lastIndex) SelectionChip("Ниже", false) {
                                val other = ordered[index + 1]
                                val otherLoan = settings.loans[other.id] ?: StrategyLoan(rank = index + 1)
                                change(settings.copy(loans = settings.loans + (debt.id to loan.copy(rank = index + 1)) + (other.id to otherLoan.copy(rank = index))))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StrategyDebtInt(label: String, value: Int, range: IntRange, change: (Int) -> Unit) {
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
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun StrategyDebtLimit(label: String, limit: Long?, currency: ru.nomadbudget.domain.model.Currency, change: (Long?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (limit == null) {
            Text("Лимит: без ограничения", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SelectionChip("Задать лимит", false) { change(0L) }
        } else {
            StrategyAmount(label, limit, currency) { change(it.coerceAtLeast(0)) }
            SelectionChip("Без ограничения", false) { change(null) }
        }
    }
}
