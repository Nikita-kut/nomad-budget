package ru.nomadbudget.presentation.strategy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import ru.nomadbudget.presentation.components.PrimaryButton
import androidx.compose.material3.Card
import ru.nomadbudget.presentation.components.SelectionChip
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import ru.nomadbudget.presentation.components.SecondaryButton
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
import androidx.compose.ui.unit.dp
import ru.nomadbudget.domain.logic.DebtOrder
import ru.nomadbudget.domain.logic.DebtRole
import ru.nomadbudget.domain.logic.FlexProfile
import ru.nomadbudget.domain.logic.StrategyForecast
import ru.nomadbudget.domain.logic.StrategyGoal
import ru.nomadbudget.domain.logic.StrategyRange
import ru.nomadbudget.domain.logic.StrategyResult
import ru.nomadbudget.domain.logic.StrategySearch
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.repository.StrategyDraft
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.presentation.format.MoneyFormat

@Composable
internal fun StrategyComparison(
    snapshot: StrategySnapshot,
    settings: StrategySettings,
    baseline: StrategyResult,
    saved: Result<List<StrategyDraft>>,
    change: (StrategySettings) -> Unit,
    open: (StrategySettings) -> Unit,
) {
    val currency = snapshot.rates.base
    var selected by remember { mutableStateOf<String?>(null) }
    val drafts = saved.getOrNull().orEmpty()
    val draft = drafts.firstOrNull { it.id == selected && it.compatibleWith(snapshot) }
    val comparison = remember(draft, snapshot, settings.months) {
        draft?.let { StrategyForecast.calculate(snapshot, it.settings.copy(months = settings.months)) }
    }
    val queues = remember(snapshot, settings) {
        listOf(DebtOrder.SAFETY, DebtOrder.RATE, DebtOrder.SMALLEST, DebtOrder.MANUAL).map { order ->
            order to if (order == settings.order) baseline else StrategyForecast.calculate(snapshot, settings.copy(order = order))
        }
    }
    val stress = remember(snapshot, settings) {
        StrategyForecast.calculate(snapshot, settings.copy(raise = 0, bonus = 0, bonusMonths = emptySet(), shock = maxOf(settings.shock, snapshot.expenses), shockAt = 1))
    }
    val expenseEffect = remember(snapshot, settings) {
        val lower = StrategySearch.range(settings, snapshot, StrategySearch.EXPENSES).min
        if (StrategySearch.EXPENSES in settings.locks || lower >= (settings.expenses ?: snapshot.expenses)) null
        else StrategyForecast.calculate(snapshot, StrategySearch.withExpenses(snapshot, settings, lower))
    }
    val keys = listOf(StrategySearch.EXPENSES, StrategySearch.CONTRIBUTION, StrategySearch.BONUS)
    val invalid = keys.any { key -> key !in settings.locks && settings.ranges[key]?.let { it.min > it.max } == true }
    var found by remember(snapshot, settings) { mutableStateOf<StrategySearch.Choice?>(null) }
    var searched by remember(snapshot, settings) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Text("Сравнение", style = MaterialTheme.typography.titleLarge)
        Text("В скобках — разница с текущим вариантом. Платёж, закрытие и проценты имеют равный вес, пока цель не выбрана.", style = MaterialTheme.typography.bodySmall)
        Text("Главная цель", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { StrategyGoal.entries.forEach { goal ->
            SelectionChip(goalLabel(goal), selected = settings.goal == goal, onClick = { change(settings.copy(goal = if (settings.goal == goal) null else goal)) })
        } }
        if (saved.isFailure) Text("Черновики недоступны", color = MaterialTheme.colorScheme.error)
        if (drafts.isNotEmpty()) {
            Text("Сравнить черновик за ${settings.months} мес. по текущим остаткам")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                drafts.forEach { item ->
                    if (item.compatibleWith(snapshot)) {
                        SelectionChip(item.name, selected == item.id) { selected = if (selected == item.id) null else item.id }
                    } else Text("${item.name} · другая базовая валюта")
                }
            }
        }
        val alternatives = queues.map { (order, result) ->
            val label = if (order == settings.order) "Текущий вариант · " else ""
            label + orderLabel(order) to result
        }.toMutableList()
        if (draft != null && comparison != null) {
            val otherRoles = snapshot.debts.any { debt ->
                (draft.settings.loans[debt.id]?.role ?: DebtRole.PRIORITY) != (settings.loans[debt.id]?.role ?: DebtRole.PRIORITY)
            }
            val note = if (otherRoles) " · отличаются роли долгов" else ""
            alternatives.add("Черновик · ${draft.name}$note" to comparison)
        }
        alternatives.sortedBy { StrategySearch.score(it.second, settings.goal) }.forEach { (label, result) ->
            ResultCard(label, result, settings, currency, baseline.takeUnless { result === baseline })
        }
        ResultCard("Стресс: без повышения и премии, разовый расход", stress, settings, currency, baseline)
        if (!invalid) expenseEffect?.let { ResultCard("Только сокращение расходов", it, settings, currency, baseline) }
        Text("Обычный подбор меняет только очередь. Расширенный также перебирает границы диапазонов и текущее значение внутри них. Закреплённые параметры сохраняются.", style = MaterialTheme.typography.bodySmall)
        Text("Гибкость", style = MaterialTheme.typography.titleMedium)
        Text("Без профиля меняются только заданные вручную диапазоны. Профили предлагают границы для расширенного подбора. Повторное нажатие снимает выбор. Ручные границы сохраняются.", style = MaterialTheme.typography.bodySmall)
        FlexProfile.entries.forEach { profile ->
            SelectionChip(profileLabel(profile), selected = settings.profile == profile, onClick = { change(settings.copy(profile = profile.takeUnless { it == settings.profile })) })
        }
        keys.forEach { key ->
            val range = settings.ranges[key] ?: StrategySearch.range(settings, snapshot, key)
            val locked = key in settings.locks
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(rangeLabel(key), modifier = Modifier.weight(1f))
                        Text("Замок")
                        Switch(checked = locked, onCheckedChange = { enabled ->
                            change(settings.copy(locks = if (enabled) settings.locks + key else settings.locks - key))
                        })
                    }
                    if (!locked) {
                        if (range.min > range.max) Text("Нижняя граница больше верхней", color = MaterialTheme.colorScheme.error)
                        if (key in settings.ranges) {
                            SecondaryButton(onClick = { change(settings.copy(ranges = settings.ranges - key)) }) { Text("Сбросить границы") }
                        }
                        if (key == StrategySearch.BONUS) {
                            PercentRangeField("От, %", range.min.toInt()) { changeRange(settings, key, it.toLong(), range.max, change) }
                            PercentRangeField("До, %", range.max.toInt()) { changeRange(settings, key, range.min, it.toLong(), change) }
                        } else {
                            StrategyAmount("От", range.min, currency) { changeRange(settings, key, it, range.max, change) }
                            StrategyAmount("До", range.max, currency) { changeRange(settings, key, range.min, it, change) }
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Очередь долгов", modifier = Modifier.weight(1f))
            Switch(checked = StrategySearch.ORDER in settings.locks, onCheckedChange = { enabled ->
                change(settings.copy(locks = if (enabled) settings.locks + StrategySearch.ORDER else settings.locks - StrategySearch.ORDER))
            })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(onClick = { searched = true; found = StrategySearch.search(snapshot, settings) }) { Text("Подобрать") }
            SecondaryButton(enabled = !invalid, onClick = { searched = true; found = StrategySearch.search(snapshot, settings, advanced = true) }) { Text("Расширенный подбор") }
        }
        if (searched && found == null) Text("Подходящих вариантов без дефицита не найдено")
        found?.let { choice ->
            ResultCard("Лучший из рассчитанных · ${choice.examined} проверено", choice.result, settings, currency, baseline)
            Text(differences(settings, choice.settings, currency), style = MaterialTheme.typography.bodyMedium)
            PrimaryButton(onClick = { open(choice.settings) }) { Text("Открыть как новый черновик") }
        }
    }
}

@Composable
private fun PercentRangeField(label: String, value: Int, change: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            val number = if (input.isEmpty()) 0 else input.toIntOrNull()
            if (number != null && number in 0..100) {
                text = input
                change(number)
            }
        },
        label = { Text(label) },
        placeholder = { Text("0") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun changeRange(settings: StrategySettings, key: String, min: Long, max: Long, change: (StrategySettings) -> Unit) {
    change(settings.copy(ranges = settings.ranges + (key to StrategyRange(min, max))))
}

@Composable
private fun ResultCard(label: String, result: StrategyResult, settings: StrategySettings, currency: Currency, baseline: StrategyResult?) {
    val horizon = settings.months
    val reference = baseline?.takeIf { it.error == null && result.error == null && it.rows.size == horizon }
    fun delta(value: Long, other: Long?): String {
        if (other == null) return ""
        return " (" + MoneyFormat.formatSigned(Money(value - other, currency)) + ")"
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            result.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (result.rows.isNotEmpty()) {
                val months = StrategySearch.checkpoints(horizon)
                val payments = months.joinToString(" / ") { month ->
                    result.rows.getOrNull(month - 1)?.let {
                        money(it.nextPayment, currency) + delta(it.nextPayment, reference?.rows?.get(month - 1)?.nextPayment)
                    } ?: "—"
                }
                val finish = when {
                    !result.hasPriority -> "нет выбранных долгов"
                    result.finish != null -> {
                        val month = requireNotNull(result.finish)
                        val diff = reference?.finish?.let { month - it }
                        "$month-й месяц" + if (diff == null) "" else " (${if (diff > 0) "+" else ""}$diff мес.)"
                    }
                    result.error != null -> "прогноз прерван"
                    else -> "за горизонтом"
                }
                GoalValue("Платёж через ${months.joinToString(" / ")} мес. · $payments", settings.goal == StrategyGoal.PAYMENT)
                GoalValue("Закрытие · $finish", settings.goal == StrategyGoal.FINISH)
                GoalValue("Проценты · " + money(result.interest, currency) + delta(result.interest, reference?.interest), settings.goal == StrategyGoal.INTEREST)
                val end = result.rows.last()
                Text("Долг: ${money(end.debt, currency)} · ликвидность: ${money(end.liquid, currency)} · учтённый чистый капитал: ${money(end.net, currency)}")
                Text("Минимум ликвидности: ${money(result.rows.minOf { it.liquid }, currency)} · резерв: ${money(result.rows.minOf { it.reserve }, currency)}")
                if (result.deficit > 0) Text("Дефицит: ${money(result.deficit, currency)}", color = MaterialTheme.colorScheme.error)
                if (result.rows.size < horizon) Text("Рассчитано ${result.rows.size} из $horizon мес.")
            }
        }
    }
}

@Composable
private fun GoalValue(text: String, selected: Boolean) {
    if (selected) Text("★ $text", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
    else Text(text)
}

private fun money(value: Long, currency: Currency) = MoneyFormat.format(Money(value, currency))
private fun orderLabel(order: DebtOrder) = when (order) {
    DebtOrder.SAFETY -> "Очередь: безопасность"
    DebtOrder.RATE -> "Очередь: высокая ставка"
    DebtOrder.SMALLEST -> "Очередь: малый остаток"
    DebtOrder.MANUAL -> "Очередь: ручная"
}
private fun goalLabel(goal: StrategyGoal) = when (goal) {
    StrategyGoal.PAYMENT -> "Платёж"
    StrategyGoal.FINISH -> "Закрытие"
    StrategyGoal.INTEREST -> "Проценты"
}
private fun profileLabel(profile: FlexProfile) = when (profile) {
    FlexProfile.COMFORT -> "Комфортный · расходы от 95 %, взнос от 100 %"
    FlexProfile.MODERATE -> "Умеренный · расходы от 85 %, взнос от 75 %"
    FlexProfile.AGGRESSIVE -> "Агрессивный · расходы от 70 %, взнос от 50 %"
}
private fun rangeLabel(key: String) = when (key) {
    StrategySearch.EXPENSES -> "Расходы"
    StrategySearch.CONTRIBUTION -> "Взнос в резерв"
    else -> "Доля премии"
}
private fun differences(before: StrategySettings, after: StrategySettings, currency: Currency): String = buildList {
    if (before.order != after.order) add(orderLabel(after.order))
    if (before.expenses != after.expenses) add("Расходы: ${money(after.expenses ?: 0, currency)}")
    if (before.essential != after.essential) add("Минимальные расходы сохранены: ${money(after.essential ?: 0, currency)}")
    if (before.contribution != after.contribution) add("Взнос: ${money(after.contribution, currency)}")
    if (before.bonusDebtPercent != after.bonusDebtPercent) add("Премия в досрочку: ${after.bonusDebtPercent}%")
}.joinToString(" · ").ifEmpty { "Параметры совпадают с текущими" }
