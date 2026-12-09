package ru.nomadbudget.presentation.exchange

import ru.nomadbudget.presentation.format.rememberAmountTransformation
import ru.nomadbudget.presentation.components.PrimaryButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.nomadbudget.domain.logic.ExchangeAnalyzer
import ru.nomadbudget.domain.logic.ExchangeSeries
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.domain.model.Account
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Transaction
import ru.nomadbudget.presentation.components.AccountDropdown
import ru.nomadbudget.presentation.components.CurrencyAmount
import ru.nomadbudget.presentation.components.DateField
import ru.nomadbudget.presentation.components.EmptyHint
import ru.nomadbudget.presentation.components.Hints
import ru.nomadbudget.presentation.components.KeyValueRow
import ru.nomadbudget.presentation.components.SectionTitle
import ru.nomadbudget.presentation.format.DateFormat
import ru.nomadbudget.presentation.format.MoneyFormat
import ru.nomadbudget.presentation.format.ThousandsVisualTransformation
import ru.nomadbudget.presentation.home.ExchangeDraft
import ru.nomadbudget.presentation.home.HomeState
import ru.nomadbudget.presentation.theme.AppTheme
import ru.nomadbudget.presentation.components.AccountsLine
import ru.nomadbudget.presentation.components.ArrowGlyph
import ru.nomadbudget.presentation.more.SubScreenHeader
import ru.nomadbudget.presentation.components.CenteredLazyColumn
import ru.nomadbudget.presentation.components.currencyColor
import ru.nomadbudget.presentation.components.ChartPanel
import ru.nomadbudget.presentation.components.ChartPeriod
import ru.nomadbudget.presentation.charts.ChartLegend
import ru.nomadbudget.presentation.charts.MultiLineChart
import ru.nomadbudget.presentation.charts.LegendEntry
import ru.nomadbudget.presentation.components.Ui
import ru.nomadbudget.presentation.entry.EditTransactionDialog
import ru.nomadbudget.presentation.components.AppIcons

@Composable
fun ExchangeScreen(
    state: HomeState,
    onSubmit: (ExchangeDraft) -> Unit,
    onDelete: (String) -> Unit,
    onUpdate: (Transaction, String?) -> Unit,
    onBack: (() -> Unit)? = null,
) {
    var editing by remember { mutableStateOf<Transaction.Exchange?>(null) }
    CenteredLazyColumn {
        if (onBack != null) {
            item { SubScreenHeader("Обмен валюты", onBack) }
        }
        item { ExchangeForm(state, onSubmit) }
        val charts = ExchangeAnalyzer.series(state.exchanges, state.rateHistory, state.rates)
        items(charts.size) { index ->
            val chart = charts[index]
            if (chart.points.size >= MIN_EXCHANGES) ExchangeRateChart(chart, state) else SingleExchangeCard(chart)
        }
        item { SectionTitle("Журнал обменов", hint = "твой курс против таблицы", info = Hints.EXCHANGE_SPREAD) }
        if (state.exchanges.isEmpty()) {
            item { EmptyHint("Обменов пока нет") }
        }
        items(state.exchanges, key = Transaction.Exchange::id) { exchange ->
            ExchangeRow(exchange, state, onDelete, onEdit = { editing = exchange })
        }
    }
    editing?.let { exchange ->
        EditTransactionDialog(
            tx = exchange,
            state = state,
            onDismiss = { editing = null },
            onSave = { updated, subcategoryName ->
                onUpdate(updated, subcategoryName)
                editing = null
            },
            onDelete = {
                onDelete(exchange.id)
                editing = null
            },
        )
    }
}

@Composable
private fun ExchangeForm(state: HomeState, onSubmit: (ExchangeDraft) -> Unit) {
    val daily = state.activeAccounts.filterNot { it.isSavings }
    var from by remember(daily) { mutableStateOf(daily.firstOrNull { it.currency == Currency.USD } ?: daily.firstOrNull()) }
    var to by remember(daily) {
        mutableStateOf(daily.firstOrNull { it.currency != state.base && it.currency != Currency.USD } ?: daily.lastOrNull())
    }
    var givenText by remember { mutableStateOf("") }
    var receivedText by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(state.today) }
    var note by remember { mutableStateOf("") }
    val transformation = rememberAmountTransformation()

    val given = from?.let { MoneyFormat.parse(givenText, it.currency) }
    val received = to?.let { MoneyFormat.parse(receivedText, it.currency) }
    val sameCurrency = from != null && to != null && from?.currency == to?.currency
    val sameAccount = from != null && from?.id == to?.id
    val canValueGiven = from?.currency?.let(state.rates::hasRate) == true
    val canSubmit = !state.saving && given != null && received != null && !sameCurrency && !sameAccount && canValueGiven

    fun submit() {
        val f = from ?: return
        val t = to ?: return
        val g = given ?: return
        val r = received ?: return
        onSubmit(ExchangeDraft(date = date, fromAccountId = f.id, toAccountId = t.id, given = g, received = r, note = note))
        givenText = ""
        receivedText = ""
        note = ""
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccountDropdown("Со счёта", daily, from, state, { from = it }, Modifier.weight(1f))
                AccountDropdown("На счёт", daily, to, state, { to = it }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = givenText,
                    onValueChange = { givenText = ThousandsVisualTransformation.sanitize(it, from?.currency?.minorUnits ?: 2) },
                    label = { Text("Отдано${from?.let { ", ${it.currency.code}" }.orEmpty()}") },
                    singleLine = true,
                    visualTransformation = transformation,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = receivedText,
                    onValueChange = { receivedText = ThousandsVisualTransformation.sanitize(it, to?.currency?.minorUnits ?: 2) },
                    label = { Text("Получено${to?.let { ", ${it.currency.code}" }.orEmpty()}") },
                    singleLine = true,
                    visualTransformation = transformation,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
            RateHints(state, from, to, given, received, sameCurrency, sameAccount, canValueGiven)
            DateField(date = date, today = state.today, onChange = { date = it })
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Где менял") },
                placeholder = { Text("обменник, банкомат, банк") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            PrimaryButton(onClick = ::submit, enabled = canSubmit, modifier = Modifier.fillMaxWidth()) {
                Text(if (state.saving) "Сохранение…" else "Записать обмен")
            }
        }
    }
}

@Composable
private fun RateHints(
    state: HomeState,
    from: Account?,
    to: Account?,
    given: Money?,
    received: Money?,
    sameCurrency: Boolean,
    sameAccount: Boolean,
    canValueGiven: Boolean,
) {
    when {
        from == null || to == null -> Unit
        sameAccount -> Text("Выбери разные счета", color = AppTheme.colors.warning, style = MaterialTheme.typography.bodySmall)
        sameCurrency -> Text("Одна валюта — это перевод, не обмен. Запиши его через «+».", color = AppTheme.colors.warning, style = MaterialTheme.typography.bodySmall)
        else -> {
            val referenceQuote = state.rates.crossOrNull(from.currency, to.currency)?.let {
                ExchangeAnalyzer.pairQuote(from.currency, to.currency, it)
            }
            if (referenceQuote != null) {
                KeyValueRow("Курс по таблице", MoneyFormat.quoteText(referenceQuote))
            }
            if (given != null && received != null) {
                val actual = referenceQuote?.let { ExchangeAnalyzer.orientedQuote(given, received, it) }
                    ?: ExchangeAnalyzer.quote(given, received)
                KeyValueRow("Твой курс", MoneyFormat.quoteText(actual), emphasize = true)
                if (referenceQuote != null) {
                    val analysis = ExchangeAnalyzer.compare(given, received, state.rates)
                    Text(
                        spreadText(analysis.spreadPercent),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (analysis.spreadPercent > 0) AppTheme.colors.bad else AppTheme.colors.good,
                    )
                }
            }
            if (referenceQuote == null) {
                Text(
                    if (canValueGiven) "Сравнение с таблицей появится после загрузки курса ${to.currency.code}"
                    else "Нужен курс ${from.currency.code}, чтобы записать обмен",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.warning,
                )
            }
        }
    }
}

@Composable
private fun ExchangeRow(exchange: Transaction.Exchange, state: HomeState, onDelete: (String) -> Unit, onEdit: () -> Unit) {
    val analysis = if (state.rates.hasRate(exchange.given.currency) && state.rates.hasRate(exchange.received.currency)) {
        ExchangeAnalyzer.analyze(exchange, state.rates)
    } else {
        null
    }
    Card(onClick = onEdit, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CurrencyAmount(MoneyFormat.format(exchange.given), MaterialTheme.typography.bodyMedium, FontWeight.SemiBold)
                    ArrowGlyph(MaterialTheme.colorScheme.onSurface)
                    CurrencyAmount(MoneyFormat.format(exchange.received), MaterialTheme.typography.bodyMedium, FontWeight.SemiBold)
                }
                AccountsLine(
                    state,
                    fromId = exchange.fromAccountId,
                    toId = exchange.toAccountId,
                    prefix = DateFormat.dayMonth(exchange.date),
                    note = exchange.note,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                val quote = ExchangeAnalyzer.quote(exchange)
                Text(MoneyFormat.quoteText(quote), fontWeight = FontWeight.SemiBold)
                if (analysis != null) {
                    Text(
                        spreadText(analysis.spreadPercent),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (analysis.spreadPercent > 0) AppTheme.colors.bad else AppTheme.colors.good,
                    )
                }
            }
            IconButton(onClick = { onDelete(exchange.id) }) {
                Icon(AppIcons.Close, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun ExchangeRateChart(data: ExchangeSeries, state: HomeState) {
    val mineColor = currencyColor(if (data.unit == state.base) data.price else data.unit, state)
    val tableColor = MaterialTheme.colorScheme.outline
    ChartPanel(
        title = "${data.unit.code} → ${data.price.code}: твой курс в обменах",
        hint = "сколько ${data.price.code} давали за ${MoneyFormat.unitLabel(1L, data.unit)}",
        legend = emptyList(),
        totalPoints = data.points.size,
        periods = EXCHANGE_PERIODS,
        stateKey = data.unit.code + data.price.code,
    ) { from, visible ->
        val slice = data.points.drop(from).takeLast(visible)
        val table = slice.mapNotNull { it.table }
        val withTable = table.size == slice.size
        val series = listOfNotNull(slice.map { it.mine }, table.takeIf { withTable })
        ChartLegend(listOfNotNull(LegendEntry("твой курс", mineColor), LegendEntry("по таблице в тот день", tableColor).takeIf { withTable }))
        MultiLineChart(
            series = series,
            colors = listOf(mineColor, tableColor).take(series.size),
            names = listOf("твой курс", "по таблице").take(series.size),
            labels = slice.map { DateFormat.dayMonth(it.date) },
            formatY = MoneyFormat::formatQuote,
            visibleCount = visible,
        )
        if (!withTable) {
            Text(
                "Для части показанных обменов нет курса по таблице",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val MIN_EXCHANGES = 2

@Composable
private fun SingleExchangeCard(data: ExchangeSeries) {
    val point = data.points.single()
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(Ui.CardPadding), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${data.unit.code} → ${data.price.code}: один обмен", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "${DateFormat.dayMonth(point.date)}: твой курс ${MoneyFormat.formatQuote(point.mine)}" +
                    (point.table?.let { " · по таблице ${MoneyFormat.formatQuote(it)}" } ?: "") +
                    ". График появится после второго обмена.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val EXCHANGE_PERIODS = listOf(ChartPeriod("10 обменов", 10), ChartPeriod("всё", null))

private fun spreadText(spreadPercent: Double): String = when {
    spreadPercent > 0 -> "хуже таблицы на ${MoneyFormat.formatPercentValue(spreadPercent)}"
    spreadPercent < 0 -> "лучше таблицы на ${MoneyFormat.formatPercentValue(-spreadPercent)}"
    else -> "как в таблице"
}
