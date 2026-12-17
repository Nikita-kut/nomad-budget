package ru.nomadbudget.presentation.strategy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import org.koin.compose.koinInject
import ru.nomadbudget.domain.logic.StrategyForecast
import ru.nomadbudget.domain.logic.StrategySettings
import ru.nomadbudget.domain.logic.StrategySnapshot
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.domain.model.Period
import ru.nomadbudget.domain.repository.AuthRepository
import ru.nomadbudget.domain.repository.StrategyDraft
import ru.nomadbudget.domain.repository.StrategyRepository
import ru.nomadbudget.presentation.components.CenteredLazyColumn
import ru.nomadbudget.presentation.components.DeleteIconButton
import ru.nomadbudget.presentation.components.PrimaryButton
import ru.nomadbudget.presentation.components.SecondaryButton
import ru.nomadbudget.presentation.components.SectionTitle
import ru.nomadbudget.presentation.components.SelectionChip
import ru.nomadbudget.presentation.components.Ui
import ru.nomadbudget.presentation.format.DateFormat
import ru.nomadbudget.presentation.format.MoneyFormat
import ru.nomadbudget.presentation.home.HomeState

private enum class Page(val title: String) {
    OVERVIEW("Обзор"), INPUTS("Параметры"), DEBTS("Долги"), CAPITAL("Капитал"),
    COMPARE("Сравнение"), CALENDAR("Календарь"),
}

object StrategyTags {
    const val HEADER = "strategy-header"
    const val TABS = "strategy-tabs"
    const val RESULT = "strategy-result"
    const val ERROR = "strategy-error"
    const val ZERO_CASH = "strategy-zero-cash"
}

@Composable
fun StrategyScreen(state: HomeState, wide: Boolean) {
    val owner = koinInject<AuthRepository>().currentUserId ?: return
    val repository = koinInject<StrategyRepository>()
    val source = remember(state) { state.strategySnapshot() }
    val snapshot = source.getOrNull()
    if (snapshot == null) {
        CenteredLazyColumn {
            item { Text(source.exceptionOrNull()?.message ?: "Нет данных для прогноза", Modifier.testTag(StrategyTags.ERROR)) }
        }
        return
    }
    val defaults = remember(state) { state.strategyDefaults() }
    key(owner, state.base) {
        StrategyEditor(snapshot, defaults, wide, owner, repository)
    }
}

@Composable
internal fun StrategyEditor(
    snapshot: StrategySnapshot,
    defaults: StrategySettings,
    wide: Boolean,
    owner: String,
    repository: StrategyRepository,
) {
    var page by remember { mutableStateOf(Page.OVERVIEW) }
    var settings by remember { mutableStateOf(defaults) }
    var previous by remember { mutableStateOf<Pair<String, StrategySettings>?>(null) }
    var saved by remember(owner, repository) { mutableStateOf(runCatching { repository.list(owner) }) }
    var manage by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val result = remember(snapshot, settings) { StrategyForecast.calculate(snapshot, settings) }
    val change: (StrategySettings) -> Unit = { settings = it }
    key(page) {
        CenteredLazyColumn {
            item {
                Column(Modifier.testTag(StrategyTags.HEADER), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FlowRow(modifier = Modifier.fillMaxWidth(), itemVerticalAlignment = Alignment.CenterVertically) {
                        Column(if (wide) Modifier.weight(1f) else Modifier.fillMaxWidth()) {
                            Text("Стратегия", style = MaterialTheme.typography.titleLarge)
                            Text("Остатки на ${DateFormat.dayMonthYear(snapshot.today)} · ${snapshot.rates.base.code}", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { manage = !manage }) { Text(if (manage) "Скрыть черновики" else "Черновики") }
                        TextButton(onClick = { previous = name to settings; settings = defaults; name = "" }) { Text("Сбросить сценарий") }
                    }
                    if (manage) Drafts(snapshot, settings, owner, repository, saved, { saved = it }, name, { name = it }) {
                        previous = name to settings
                        settings = it.settings
                        name = it.name
                        manage = false
                    }
                    previous?.let { old ->
                        TextButton(onClick = { name = old.first; settings = old.second; previous = null }) { Text("Вернуть предыдущие параметры") }
                    }
                    snapshot.warnings.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    result.error?.let { error ->
                        if (result.deficit > 0) {
                            val start = result.rows.lastOrNull()?.period?.endExclusive
                            val stopped = start?.let { Period(it, it.plus(1, DateTimeUnit.MONTH)) } ?: snapshot.period
                            val dates = strategyPeriodDates(stopped, start ?: snapshot.today)
                            val gap = MoneyFormat.format(Money(result.deficit, snapshot.rates.base))
                            Text("Прогноз остановился. На расходы и обязательные платежи за $dates не хватает $gap.",
                                Modifier.testTag(StrategyTags.ERROR), color = MaterialTheme.colorScheme.error)
                            if (!settings.useReserve && snapshot.reserve >= result.deficit) {
                                Text("В резерве достаточно денег, чтобы покрыть нехватку, но его использование отключено.", style = MaterialTheme.typography.bodySmall)
                                SecondaryButton(onClick = { change(settings.copy(useReserve = true)) }) { Text("Разрешить тратить резерв") }
                            }
                            if (page != Page.INPUTS) {
                                TextButton(onClick = { page = Page.INPUTS }) { Text("Проверить доходы и расходы") }
                            }
                        } else {
                            Text("Прогноз остановился. $error", Modifier.testTag(StrategyTags.ERROR), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            stickyHeader {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth().testTag(StrategyTags.TABS)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                        Page.entries.forEach { tab ->
                            SelectionChip(tab.title, page == tab) { page = tab }
                        }
                    }
                }
            }
            when (page) {
                Page.OVERVIEW -> strategyOverview(snapshot, result, wide, onInputs = { page = Page.INPUTS })
                Page.INPUTS -> item { StrategyInputs(snapshot, settings, change, onShowResult = { page = Page.OVERVIEW }) }
                Page.DEBTS -> item { StrategyDebts(snapshot, settings, change, onShowResult = { page = Page.OVERVIEW }) }
                Page.CAPITAL -> item { StrategyCapitalPanel(snapshot, settings, change) }
                Page.COMPARE -> item {
                    StrategyComparison(snapshot, settings, result, saved, wide, change) {
                        previous = name to settings
                        name = ""
                        settings = it
                    }
                }
                Page.CALENDAR -> {
                    item {
                        SectionTitle("Прогноз по бюджетным периодам",
                            info = "Открой период, чтобы посмотреть доходы, расходы, распределение денег и остатки. В первом периоде показано только то, что предстоит с сегодняшнего дня. Прогноз считает суммы за весь цикл. Точные даты отдельных платежей смотри в «Кредитах».")
                        if (result.rows.isEmpty()) {
                            Text("Расчёт остановился до конца первого периода.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            Text("Открой период, чтобы увидеть движение денег и платежи по каждому кредиту.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    itemsIndexed(result.rows) { i, row -> StrategyMonthCard(snapshot, i, row, settings.order) }
                }
            }
        }
    }
}

@OptIn(ExperimentalUuidApi::class)
@Composable
private fun Drafts(
    snapshot: StrategySnapshot,
    settings: StrategySettings,
    owner: String,
    repository: StrategyRepository,
    saved: Result<List<StrategyDraft>>,
    refresh: (Result<List<StrategyDraft>>) -> Unit,
    name: String,
    rename: (String) -> Unit,
    open: (StrategyDraft) -> Unit,
) {
    val base = snapshot.rates.base
    fun update(action: () -> Unit) {
        refresh(runCatching { action(); repository.list(owner) })
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Черновик хранит параметры на этом устройстве. Когда откроешь его снова, прогноз начнётся с текущих остатков. Повышение, премии и другие события отсчитываются от нового первого периода.")
            OutlinedTextField(name, { rename(it.take(64)) }, singleLine = true, label = { Text("Название сценария") })
            PrimaryButton(onClick = {
                update {
                    repository.save(owner, StrategyDraft(Uuid.random().toString(), name.trim(), snapshot.today.toString(), base.code, base.minorUnits, settings))
                    rename("")
                }
            }, enabled = name.isNotBlank()) { Text("Сохранить копию") }
            if (saved.isFailure) {
                Text("Не удалось прочитать или сохранить черновики", color = MaterialTheme.colorScheme.error)
                SecondaryButton(onClick = { update {} }) { Text("Повторить") }
            }
            saved.getOrNull().orEmpty().forEach { draft ->
                key(draft.id) {
                    val compatible = draft.compatibleWith(snapshot)
                    val missing = draft.settings.loans.keys - snapshot.debts.map { it.id }.toSet()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(draft.name)
                            Text("${draft.date} · ${draft.base}", style = MaterialTheme.typography.bodySmall)
                            if (!compatible) Text("Другая базовая валюта")
                            if (missing.isNotEmpty()) Text("Закрытые или удалённые кредиты будут пропущены")
                        }
                        TextButton(onClick = { open(draft.copy(settings = draft.settings.copy(loans = draft.settings.loans - missing))) }, enabled = compatible) { Text("Открыть") }
                        DeleteIconButton("Удалить черновик", "Удалить черновик?", draft.name) {
                            update { repository.delete(owner, draft.id) }
                        }
                    }
                }
            }
        }
    }
}

internal fun StrategyDraft.compatibleWith(snapshot: StrategySnapshot) =
    base == snapshot.rates.base.code && precision == snapshot.rates.base.minorUnits
