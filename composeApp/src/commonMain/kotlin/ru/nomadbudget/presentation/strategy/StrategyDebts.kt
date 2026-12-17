package ru.nomadbudget.presentation.strategy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import ru.nomadbudget.presentation.format.CurrencyWords
import ru.nomadbudget.presentation.format.MoneyFormat

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StrategyDebts(snapshot: StrategySnapshot, settings: StrategySettings, change: (StrategySettings) -> Unit, onShowResult: (() -> Unit)? = null) {
    val debts = snapshot.debts.filter { !it.isClosed || it.isActiveIn(snapshot.period) }
    val ordered = if (settings.order == DebtOrder.MANUAL) debts.sortedWith(compareBy<Debt> { settings.loans[it.id]?.rank ?: Int.MAX_VALUE }.thenBy { it.name }) else debts
    val priorityDebts = ordered.filter { (settings.loans[it.id]?.role ?: DebtRole.PRIORITY) == DebtRole.PRIORITY }
    val previewOrder = when (settings.order) {
        DebtOrder.SAFETY -> priorityDebts.sortedWith(compareByDescending<Debt> { it.monthlyPayment.minor.toDouble() / it.principalRemaining.minor.coerceAtLeast(1L) }.thenBy { it.id })
        DebtOrder.RATE -> priorityDebts.sortedWith(compareByDescending<Debt> { it.ratePercent ?: 0.0 }.thenBy { it.id })
        DebtOrder.SMALLEST -> priorityDebts.sortedWith(compareBy<Debt> { it.principalRemaining.minor }.thenBy { it.id })
        DebtOrder.MANUAL -> priorityDebts
    }
    fun update(id: String, loan: StrategyLoan) = change(settings.copy(loans = settings.loans + (id to loan)))
    Column(verticalArrangement = Arrangement.spacedBy(Ui.Gap)) {
        Text("Здесь выбирается, какие кредиты гасить досрочно и в каком порядке. Платежи по графику прогноз учитывает для всех кредитов автоматически.", style = MaterialTheme.typography.bodyMedium)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("Порядок досрочки", info = "Как распределять свободные деньги между кредитами «В первую очередь».\n\n«Самый тяжёлый платёж» — у какого кредита обязательный платёж больше всего относителен к остатку долга.\n\n«Самая высокая ставка» — от самого дорогого кредита к самому дешёвому.\n\n«Меньший остаток» — от меньшего долга к большему.\n\n«Вручную» — по твоему порядку.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SelectionChip(orderLabel(DebtOrder.SAFETY), settings.order == DebtOrder.SAFETY) { change(settings.copy(order = DebtOrder.SAFETY)) }
                    SelectionChip(orderLabel(DebtOrder.RATE), settings.order == DebtOrder.RATE) { change(settings.copy(order = DebtOrder.RATE)) }
                    SelectionChip(orderLabel(DebtOrder.SMALLEST), settings.order == DebtOrder.SMALLEST) { change(settings.copy(order = DebtOrder.SMALLEST)) }
                    SelectionChip(orderLabel(DebtOrder.MANUAL), settings.order == DebtOrder.MANUAL) {
                        val existing = debts.mapNotNull { settings.loans[it.id]?.rank }
                        val initial = if (existing.size == debts.size && existing.distinct().size == debts.size) debts.sortedBy { settings.loans[it.id]?.rank } else debts
                        val ranked = initial.withIndex().associate { (index, debt) -> debt.id to (settings.loans[debt.id] ?: StrategyLoan()).copy(rank = index) }
                        change(settings.copy(order = DebtOrder.MANUAL, loans = settings.loans + ranked))
                    }
                }
                Text(orderHint(settings.order), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (previewOrder.size > 1) {
                    Text("Начальная очередь по текущим платежам: ${previewOrder.joinToString(" → ") { it.name }}", style = MaterialTheme.typography.bodySmall)
                } else if (priorityDebts.size == 1) {
                    Text("Свободные деньги пойдут на досрочку «${priorityDebts.single().name}».", style = MaterialTheme.typography.bodySmall)
                }
                if (debts.any { settings.loans[it.id]?.role == DebtRole.MORTGAGE }) {
                    StrategySetting("Доля свободных денег на ипотеку", "Какую часть свободных денег направить на досрочку ипотеки после закрытия приоритетных кредитов и набора цели резерва. Например, 50 %: половина пойдёт в ипотеку, половина — в инвестиции. Это же значение можно менять в разделе «Капитал».") {
                        StrategyPercentSlider("Доля свободных денег на ипотеку", settings.mortgagePercent) { change(settings.copy(mortgagePercent = it)) }
                    }
                }
            }
        }
        if (debts.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Открытых кредитов нет", style = MaterialTheme.typography.bodyMedium)
                    Text("Добавь кредит в разделе «Кредиты», чтобы сравнить досрочку, резерв и инвестиции.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        ordered.forEachIndexed { index, debt ->
            val loan = settings.loans[debt.id] ?: StrategyLoan(rank = index)
            val roleNote = when (loan.role) {
                DebtRole.PRIORITY -> "Досрочные платежи идут сюда в первую очередь — после обязательных платежей и набора резерва по выбранному режиму."
                DebtRole.MORTGAGE -> "Досрочка ипотеки начнётся после закрытия всех кредитов «В первую очередь» и набора цели резерва. Долю свободных денег задашь выше."
                DebtRole.SCHEDULE -> "Досрочно этот кредит не гасим. Прогноз учитывает только обязательные платежи по графику."
            }
            val earlyNote = if (loan.reducePayment) {
                "Срок не изменится, а обязательный платёж уменьшится. Это оценка — точный новый график рассчитает банк."
            } else {
                "Ежемесячный платёж останется прежним, а кредит закроется раньше. Обычно так переплата по процентам меньше."
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(debt.name, style = MaterialTheme.typography.titleSmall)
                    val summary = buildString {
                        append("Остаток ${MoneyFormat.format(debt.principalRemaining)} · платёж ${MoneyFormat.format(debt.monthlyPayment)} в месяц")
                        debt.ratePercent?.let { append(" · ставка ${MoneyFormat.formatPercentValue(it)}") }
                    }
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    snapshot.firstDue[debt.id]?.takeIf { it > 0L }?.let { due ->
                        Text("Осталось по графику в этом периоде: ${MoneyFormat.format(Money(due, debt.currency))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SectionTitle("Как гасить", info = "«В первую очередь» — кредит получает свободные деньги на досрочку сразу после набора нужного резерва.\n\n«Ипотека» — досрочка начинается только после закрытия приоритетных кредитов и набора цели резерва.\n\n«Только по графику» — досрочно не гасим.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SelectionChip("В первую очередь", loan.role == DebtRole.PRIORITY) { update(debt.id, loan.copy(role = DebtRole.PRIORITY)) }
                        SelectionChip("Ипотека", loan.role == DebtRole.MORTGAGE) { update(debt.id, loan.copy(role = DebtRole.MORTGAGE)) }
                        SelectionChip("Только по графику", loan.role == DebtRole.SCHEDULE) { update(debt.id, loan.copy(role = DebtRole.SCHEDULE)) }
                    }
                    Text(roleNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (loan.role != DebtRole.SCHEDULE) {
                        SectionTitle("Что меняется после досрочки", info = "«Сократить срок» сохраняет обязательный платёж, пока долг не погашен. «Снизить платёж» пересчитывает обязательный платёж для оставшегося срока. Прогноз даёт оценку, точный график рассчитывает банк.")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            SelectionChip("Сократить срок", !loan.reducePayment) { update(debt.id, loan.copy(reducePayment = false)) }
                            SelectionChip("Снизить платёж", loan.reducePayment) { update(debt.id, loan.copy(reducePayment = true)) }
                        }
                        Text(earlyNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        StrategyPair(
                            first = {
                                StrategySetting("Досрочка с периода", "С какого бюджетного цикла можно делать досрочные платежи по этому кредиту. Например, период 2 — начнём гасить досрочно со следующего месяца.") {
                                    StrategyPeriodChoice("Досрочка с периода", snapshot, settings.months, loan.fromMonth) { update(debt.id, loan.copy(fromMonth = it)) }
                                }
                            },
                            second = {
                                StrategySetting("Лимит досрочки", "Максимум сверх платежа по графику, который можно направить на этот кредит за один период. Например, лимит 30 000 ${CurrencyWords.inCurrency(debt.currency)} при платеже 20 000 ${CurrencyWords.inCurrency(debt.currency)} в месяц позволит внести не больше 50 000 ${CurrencyWords.inCurrency(debt.currency)}. Без лимита используются все свободные деньги по очереди.") {
                                    StrategyDebtLimit("Лимит досрочки за период", loan.limit, debt.currency, { update(debt.id, loan.copy(limit = it)) })
                                }
                            },
                        )
                    }
                    if (settings.order == DebtOrder.MANUAL && loan.role != DebtRole.SCHEDULE) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Место в очереди: ${index + 1}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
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
        if (onShowResult != null) {
            TextButton(onClick = onShowResult) { Text("Посмотреть прогноз →") }
        }
    }
}

@Composable
private fun StrategyDebtLimit(label: String, limit: Long?, currency: ru.nomadbudget.domain.model.Currency, change: (Long?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (limit == null) {
            Text("Без ограничения: на кредит пойдут все свободные деньги по очереди.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SelectionChip("Задать лимит", false) { change(0L) }
        } else {
            StrategyAmount(label, limit, currency) { change(it.coerceAtLeast(0)) }
            SelectionChip("Без ограничения", false) { change(null) }
        }
    }
}
