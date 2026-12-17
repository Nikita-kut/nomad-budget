package ru.nomadbudget.presentation.strategy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import ru.nomadbudget.presentation.components.PrimaryButton
import androidx.compose.material3.Card
import ru.nomadbudget.presentation.components.SectionTitle
import ru.nomadbudget.presentation.components.SelectionChip
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import ru.nomadbudget.presentation.components.SecondaryButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.nomadbudget.domain.logic.DebtOrder
import ru.nomadbudget.domain.logic.ReserveRule
import ru.nomadbudget.presentation.components.ChartPanel
import ru.nomadbudget.presentation.components.Ui
import ru.nomadbudget.presentation.charts.LegendEntry
import ru.nomadbudget.presentation.charts.MultiLineChart
import ru.nomadbudget.presentation.theme.AppTheme
import ru.nomadbudget.presentation.format.CurrencyWords
import ru.nomadbudget.presentation.format.DateFormat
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
    wide: Boolean,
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
    var reserves by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    val variants = remember(snapshot, settings, reserves) {
        if (reserves) ReserveRule.entries.map { rule ->
            reserveLabel(rule) to if (rule == settings.reserveRule) baseline else StrategyForecast.calculate(snapshot, settings.copy(reserveRule = rule))
        } else StrategySearch.orders(snapshot, settings).map { order ->
            orderLabel(order) to if (order == settings.order) baseline else StrategyForecast.calculate(snapshot, settings.copy(order = order))
        }
    }
    val stressExpense = maxOf(settings.shock, settings.expenses ?: snapshot.expenses)
    val stress = remember(snapshot, settings) {
        StrategyForecast.calculate(snapshot, settings.copy(raise = 0, bonus = 0, bonusMonths = emptySet(), shock = stressExpense, shockAt = 1))
    }
    val keys = listOf(StrategySearch.EXPENSES, StrategySearch.CONTRIBUTION, StrategySearch.BONUS)
    val invalid = keys.any { key -> key !in settings.locks && settings.ranges[key]?.let { it.min > it.max } == true }
    var found by remember(snapshot, settings) { mutableStateOf<StrategySearch.Choice?>(null) }
    var searched by remember(snapshot, settings) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        SectionTitle("Что сравнить", info = "«Очереди долгов» меняют порядок досрочных платежей. «Режимы резерва» меняют порядок пополнения запаса. Остальные параметры остаются такими, как в текущем сценарии. Черновик можно добавить отдельным вариантом.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SelectionChip("Очереди долгов", !reserves) { reserves = false }
            SelectionChip("Режимы резерва", reserves) { reserves = true }
        }
        Text("Разницы в карточках показаны относительно текущего сценария. Можно выбрать, какой показатель важнее.", style = MaterialTheme.typography.bodySmall)
        SectionTitle("Главная цель", info = "По какому показателю выбрать лучший вариант. «Платёж» — меньше сумма обязательных платежей на контрольных точках через 3, 6 и 12 месяцев. «Закрытие» — раньше погасить кредиты «В первую очередь». «Проценты» — меньше переплата банкам за рассчитанный срок. Например, если хочешь закрыть долги как можно скорее, выбери «Закрытие».")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { StrategyGoal.entries.forEach { goal ->
            SelectionChip(goalLabel(goal), selected = settings.goal == goal, onClick = { change(settings.copy(goal = if (settings.goal == goal) null else goal)) })
        } }
        if (saved.isFailure) Text("Черновики недоступны", color = MaterialTheme.colorScheme.error)
        if (drafts.isNotEmpty()) {
            SectionTitle("Добавить черновик", info = "Черновик считается заново с сегодняшних остатков и на тот же срок, что текущий сценарий. Так разница показывает эффект параметров.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                drafts.forEach { item ->
                    if (item.compatibleWith(snapshot)) {
                        SelectionChip(item.name, selected == item.id) { selected = if (selected == item.id) null else item.id }
                    } else Text("${item.name} · другая базовая валюта")
                }
            }
        }
        val groups = variants.groupBy { it.second }
        val alternatives = groups.map { (result, items) ->
            val current = items.firstOrNull { it.second === baseline }
            val others = items.filter { it !== current }.joinToString(" · ") { it.first }
            val label = if (current != null) "Текущий вариант · ${current.first}" else items.first().first
            val note = when {
                items.size == 1 -> null
                current != null -> "Тот же прогноз · $others"
                else -> "Тот же прогноз · " + items.drop(1).joinToString(" · ") { it.first }
            }
            ComparisonOption(label, current?.second ?: result, note)
        }.toMutableList()
        if (draft != null && comparison != null) {
            val otherRoles = snapshot.debts.any { debt ->
                (draft.settings.loans[debt.id]?.role ?: DebtRole.PRIORITY) != (settings.loans[debt.id]?.role ?: DebtRole.PRIORITY)
            }
            alternatives.add(ComparisonOption("Черновик · ${draft.name}", comparison,
                if (otherRoles) "Другой состав долгов. Сроки закрытия напрямую не сравниваются." else null, otherRoles))
        }
        val ordered = alternatives.sortedBy { it.score(settings.goal) }
        val firstScore = ordered.first().score(settings.goal)
        val winner = ordered.firstOrNull()?.takeIf {
            settings.goal != null && firstScore < Long.MAX_VALUE - 1 && ordered.any { other ->
                other.score(settings.goal) > firstScore && other.score(settings.goal) < Long.MAX_VALUE
            } && ordered.count { other -> other.score(settings.goal) == firstScore } == 1
        }
        ordered.forEach { option ->
            ResultCard(wide, option.label, option.result, settings, currency, baseline.takeUnless { option.result === it },
                option.note, !option.otherRoles, best = winner === option)
        }
        ComparisonChart(ordered, baseline, currency, settings.goal)
        SectionTitle("Проверка бюджета", info = "Отдельный прогноз без премии и повышения. В первом периоде появляется дополнительный расход. Берётся сумма обычных месячных расходов или заданная разовая трата, если она больше.")
        ResultCard(wide, "Если доход не вырастет и появится срочная трата", stress, settings, currency, baseline,
            "Разовый расход в первом периоде · " + money(stressExpense, currency))
        SectionTitle("Подбор вариантов", info = "Подбор пересчитывает несколько сценариев и показывает результат по выбранной цели. Можно открыть предложенные параметры в редакторе и при желании сохранить черновик.")
        Text("Начни с очереди досрочки. Если хочешь менять суммы или правила резерва, открой условия расширенного подбора.", style = MaterialTheme.typography.bodySmall)
        SecondaryButton(onClick = { searched = true; found = StrategySearch.search(snapshot, settings) }) { Text("Подобрать очередь") }
        SecondaryButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Скрыть условия" else "Условия расширенного подбора") }
        if (advanced) {
            SectionTitle("Что можно менять", info = "Укажи, в каких пределах допустимо менять расходы, взнос или долю премии. Можно взять готовые границы из профиля и уточнить их вручную. Переключатель «Фиксировать» оставляет текущее значение. Подбор проверяет границы и текущее значение внутри них или середину диапазона.")
            Text("Укажи допустимые границы или выбери профиль. Затем запусти расширенный подбор.", style = MaterialTheme.typography.bodySmall)
            SectionTitle("Готовые границы", info = "Проценты считаются от текущих расходов, взноса в резерв и доли премии на досрочку. «Комфортный» сохраняет взнос и разрешает уменьшить расходы до 95 % от текущих. «Умеренный» — расходы до 85 %, взнос до 75 %. «Агрессивный» — расходы до 70 %, взнос до 50 %. Нижняя граница доли премии соответственно текущая доля, половина текущей доли или ноль. Верхняя — 100 %. Ручные границы имеют приоритет.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FlexProfile.entries.forEach { profile ->
                    SelectionChip(profileLabel(profile), selected = settings.profile == profile, onClick = { change(settings.copy(profile = profile.takeUnless { it == settings.profile })) })
                }
            }
            keys.forEach { key ->
                val range = settings.ranges[key] ?: StrategySearch.range(settings, snapshot, key)
                val locked = key in settings.locks
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        StrategySetting(rangeLabel(key), rangeHelp(key, currency)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(rangeLabel(key), modifier = Modifier.weight(1f))
                                Text("Фиксировать")
                                Switch(checked = locked, onCheckedChange = { enabled ->
                                    change(settings.copy(locks = if (enabled) settings.locks + key else settings.locks - key))
                                })
                            }
                        }
                        if (!locked) {
                            if (range.min > range.max) Text("Нижняя граница больше верхней", color = MaterialTheme.colorScheme.error)
                            if (key in settings.ranges) {
                                SecondaryButton(onClick = { change(settings.copy(ranges = settings.ranges - key)) }) { Text("Сбросить границы") }
                            }
                            StrategyPair(
                                first = {
                                    if (key == StrategySearch.BONUS) {
                                        StrategyPercentSlider("Минимальная доля", range.min.toInt()) { changeRange(settings, key, it.toLong(), range.max, change) }
                                    } else {
                                        StrategyAmount("Минимум", range.min, currency) { changeRange(settings, key, it, range.max, change) }
                                    }
                                },
                                second = {
                                    if (key == StrategySearch.BONUS) {
                                        StrategyPercentSlider("Максимальная доля", range.max.toInt()) { changeRange(settings, key, range.min, it.toLong(), change) }
                                    } else {
                                        StrategyAmount("Максимум", range.max, currency) { changeRange(settings, key, range.min, it, change) }
                                    }
                                },
                            )
                        }
                    }
                }
            }
            StrategySetting("Закрепить очередь долгов", "Сохранить порядок досрочки из вкладки «Долги» при подборе. При выключении подбор проверит разные очереди.") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Закрепить очередь долгов", modifier = Modifier.weight(1f))
                    Switch(checked = StrategySearch.ORDER in settings.locks, onCheckedChange = { enabled ->
                        change(settings.copy(locks = if (enabled) settings.locks + StrategySearch.ORDER else settings.locks - StrategySearch.ORDER))
                    })
                }
            }
            StrategySetting("Разрешить смену режима резерва", "Разрешить расширенному подбору попробовать все три порядка пополнения резерва. Минимум и цель сохраняются, месячный взнос меняется только в разрешённых границах.") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Разрешить смену режима резерва", Modifier.weight(1f))
                    Switch(checked = settings.compareReserveRules, onCheckedChange = { change(settings.copy(compareReserveRules = it)) })
                }
            }
            SecondaryButton(enabled = !invalid, onClick = { searched = true; found = StrategySearch.search(snapshot, settings, advanced = true) }) { Text("Расширенный подбор") }
        }
        if (searched && found == null) Text("Подходящих вариантов без дефицита не найдено")
        found?.let { choice ->
            ResultCard(wide, "Результат подбора · проверено вариантов: ${choice.examined}", choice.result, settings, currency, baseline)
            Text(differences(settings, choice.settings, currency), style = MaterialTheme.typography.bodyMedium)
            val expense = choice.settings.expenses
            if (expense != null && expense != (settings.expenses ?: snapshot.expenses)) {
                val isolated = remember(snapshot, settings, expense) {
                    StrategyForecast.calculate(snapshot, StrategySearch.withExpenses(snapshot, settings, expense))
                }
                ResultCard(wide, "Как влияет только изменение расходов", isolated, settings, currency, baseline,
                    "Текущие правила и расходы ${money(expense, currency)} в месяц")
            }
            PrimaryButton(onClick = { open(choice.settings) }) { Text("Применить параметры к сценарию") }
        }
    }
}

private fun changeRange(settings: StrategySettings, key: String, min: Long, max: Long, change: (StrategySettings) -> Unit) {
    change(settings.copy(ranges = settings.ranges + (key to StrategyRange(min, max))))
}

private data class ComparisonOption(
    val label: String,
    val result: StrategyResult,
    val note: String?,
    val otherRoles: Boolean = false,
) {
    fun score(goal: StrategyGoal?) = if (otherRoles && goal == StrategyGoal.FINISH) Long.MAX_VALUE else StrategySearch.score(result, goal)
}

@Composable
private fun ComparisonChart(options: List<ComparisonOption>, baseline: StrategyResult, currency: Currency, goal: StrategyGoal?) {
    if (baseline.error != null || baseline.rows.size < 2) return
    val others = options.filter { it.result.error == null && it.result != baseline }
    if (others.isEmpty()) return
    var choice by remember { mutableStateOf<String?>(null) }
    val selected = others.firstOrNull { it.label == choice } ?: others.first()
    val series = listOf(baseline, selected.result)
    val metrics = listOf("Платёж", "Долги", "Резерв", "Чистый капитал", "Проценты")
    var metric by remember(goal) { mutableStateOf(goal?.let(::goalLabel)) }
    val paths = remember(series) {
        metrics.associateWith { name -> series.map { result ->
            var interest = 0L
            result.rows.map { row ->
                when (name) {
                    "Платёж" -> row.nextPayment
                    "Долги" -> row.debt
                    "Резерв" -> row.reserve
                    "Проценты" -> { interest += row.payments.sumOf { it.interest }; interest }
                    else -> row.net
                }
            }
        } }.filterValues { it.first() != it.last() }
    }
    val active = metric?.takeIf { it in paths } ?: (if (goal == StrategyGoal.FINISH && "Долги" in paths) "Долги" else paths.keys.firstOrNull()) ?: return
    Text("По периодам", style = MaterialTheme.typography.titleMedium)
    if (others.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        others.forEach { item -> SelectionChip(item.label, selected == item) { choice = item.label } }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        paths.keys.forEach { name -> SelectionChip(name, active == name) { metric = name } }
    }
    val entries = listOf(LegendEntry("Текущий", MaterialTheme.colorScheme.primary), LegendEntry(selected.label, AppTheme.colors.warning))
    val rows = baseline.rows
    ChartPanel(active, entries, rows.size, emptyList(), stateKey = active) { _, visible ->
        MultiLineChart(
            series = paths.getValue(active).map { it.map { value -> Money(value, currency).toMajor() } },
            colors = entries.map { it.color }, names = entries.map { it.label },
            labels = rows.map { DateFormat.monthYearShort(it.period.start) },
            formatY = MoneyFormat::formatAxis, formatValue = MoneyFormat.whole(currency), visibleCount = visible,
        )
    }
}

private fun reserveLabel(rule: ReserveRule) = when (rule) {
    ReserveRule.FIRST -> "Сначала резерв"
    ReserveRule.PARALLEL -> "Параллельно"
    ReserveRule.TWO_STEPS -> "Два этапа"
}

private fun money(value: Long, currency: Currency) = MoneyFormat.format(Money(value, currency))
internal fun orderLabel(order: DebtOrder) = when (order) {
    DebtOrder.SAFETY -> "Быстрее освободить бюджет"
    DebtOrder.RATE -> "Самая высокая ставка"
    DebtOrder.SMALLEST -> "Меньший остаток"
    DebtOrder.MANUAL -> "Вручную"
}

internal fun orderHint(order: DebtOrder) = when (order) {
    DebtOrder.SAFETY -> "Сначала гасим кредит, где обязательный платёж съедает самую большую долю оставшегося долга, — он закончится раньше и освободит деньги в бюджете."
    DebtOrder.RATE -> "Сначала гасим самый дорогой кредит по процентной ставке — обычно так меньше переплата за весь срок."
    DebtOrder.SMALLEST -> "Сначала гасим кредит с наименьшим остатком — быстро закрываем один долг и направляем его платёж на следующий."
    DebtOrder.MANUAL -> "Задай порядок кнопками «Выше» и «Ниже» в карточках кредитов."
}
private fun goalLabel(goal: StrategyGoal) = when (goal) {
    StrategyGoal.PAYMENT -> "Платёж"
    StrategyGoal.FINISH -> "Закрытие"
    StrategyGoal.INTEREST -> "Проценты"
}
private fun profileLabel(profile: FlexProfile) = when (profile) {
    FlexProfile.COMFORT -> "Комфортный"
    FlexProfile.MODERATE -> "Умеренный"
    FlexProfile.AGGRESSIVE -> "Агрессивный"
}
private fun rangeLabel(key: String) = when (key) {
    StrategySearch.EXPENSES -> "Расходы"
    StrategySearch.CONTRIBUTION -> "Взнос в резерв"
    else -> "Доля премии"
}
private fun rangeHelp(key: String, currency: Currency) = when (key) {
    StrategySearch.EXPENSES -> "В каких пределах можно менять обычные расходы за цикл. Например, от 80 000 до 100 000 ${CurrencyWords.inCurrency(currency)}: подбор проверит обе границы и текущую сумму. Минимальные расходы для паузы дохода сохраняются."
    StrategySearch.CONTRIBUTION -> "Сколько можно пополнять в резерв за цикл. Например, от 20 000 до 40 000 ${CurrencyWords.inCurrency(currency)} в месяц."
    else -> "Какую долю каждой премии можно направить на досрочку. Например, от 25 % до 75 %: остальное пойдёт в резерв до его цели."
}

private fun differences(before: StrategySettings, after: StrategySettings, currency: Currency): String = buildList {
    if (before.reserveRule != after.reserveRule) add(reserveLabel(after.reserveRule))
    if (before.order != after.order) add(orderLabel(after.order))
    if (before.expenses != after.expenses) add("Расходы: ${money(after.expenses ?: 0, currency)}")
    if (before.essential != after.essential) add("Минимальные расходы сохранены: ${money(after.essential ?: 0, currency)}")
    if (before.contribution != after.contribution) add("Взнос: ${money(after.contribution, currency)}")
    if (before.bonusDebtPercent != after.bonusDebtPercent) add("Премия в досрочку: ${after.bonusDebtPercent}%")
}.joinToString(" · ").ifEmpty { "Параметры совпадают с текущими" }
