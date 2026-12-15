package ru.nomadbudget.presentation.more

import ru.nomadbudget.features.FeatureGate
import ru.nomadbudget.features.Feature
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.nomadbudget.presentation.components.SectionTitle
import ru.nomadbudget.presentation.format.DateFormat
import ru.nomadbudget.presentation.format.MoneyFormat
import ru.nomadbudget.presentation.format.operations
import ru.nomadbudget.presentation.format.plural
import ru.nomadbudget.presentation.home.HomeState
import ru.nomadbudget.presentation.components.CenteredLazyColumn
import ru.nomadbudget.presentation.components.AppIcons

@Composable
fun MoreScreen(
    state: HomeState,
    onCategories: () -> Unit,
    onBalanceCheck: () -> Unit,
    onRates: () -> Unit,
    onCharts: () -> Unit,
    onStrategy: () -> Unit,
    onCapital: () -> Unit,
    onExchange: () -> Unit,
    onDebts: () -> Unit,
    showSecondary: Boolean,
    onExport: () -> Unit,
    onSettings: () -> Unit,
    onTickets: () -> Unit = {},
    onIntro: () -> Unit = {},
    onReport: () -> Unit = {},
) {
    CenteredLazyColumn {
        if (showSecondary) {
            val money = listOfNotNull(
                Feature.CURRENCIES_EXCHANGE.takeIf(FeatureGate::isOn),
                Feature.DEBTS_SCREEN.takeIf(FeatureGate::isOn),
            )
            if (money.isNotEmpty()) {
                item { SectionTitle("Деньги") }
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        money.forEachIndexed { index, feature ->
                            if (index > 0) HorizontalDivider()
                            when (feature) {
                                Feature.CURRENCIES_EXCHANGE -> MenuRow("Обмен валюты", state.exchanges.firstOrNull()?.let { "последний ${DateFormat.dayMonth(it.date)}" } ?: "обменов ещё не было", onExchange)
                                else -> MenuRow(
                                    "Кредиты",
                                    if (state.openDebts.isEmpty()) "открытых нет" else "открыто ${state.openDebts.size} · остаток ${MoneyFormat.format(state.capital.debt, false)}",
                                    onDebts,
                                )
                            }
                        }
                    }
                }
            }
            val analytics = listOfNotNull(
                Feature.CAPITAL_SCREEN.takeIf(FeatureGate::isOn),
                Feature.CHARTS_SCREEN.takeIf(FeatureGate::isOn),
                Feature.CURRENCIES_RATES.takeIf(FeatureGate::isOn),
            )
            if (analytics.isNotEmpty()) {
                item { SectionTitle("Аналитика") }
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        analytics.forEachIndexed { index, feature ->
                            if (index > 0) HorizontalDivider()
                            when (feature) {
                                Feature.CAPITAL_SCREEN -> {
                                    MenuRow("Капитал", "счета минус долги, прогноз, цели", onCapital)
                                    HorizontalDivider()
                                    MenuRow("Стратегия", "сравнить досрочки, резерв и инвестиции", onStrategy)
                                }
                                Feature.CHARTS_SCREEN -> MenuRow("Графики", "доходы, расходы, резерв по месяцам", onCharts)
                                else -> MenuRow(
                                    "Курсы валют",
                                    state.rates.all.firstOrNull()?.let { "обновлены ${DateFormat.dayMonth(it.date)}, раз в сутки" } ?: "текущие и история по дням",
                                    onRates,
                                )
                            }
                        }
                    }
                }
            }
        }
        item { SectionTitle("Настройки") }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                MenuRow("Настройки", "бюджет и валюты, модули, тема, аккаунт", onSettings)
            }
        }
        item { SectionTitle("Данные") }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                MenuRow("Категории и подкатегории", "${plural(state.activeCategories.size, "категория", "категории", "категорий")}, ${plural(state.subcategories.size, "подкатегория", "подкатегории", "подкатегорий")}", onCategories)
                HorizontalDivider()
                MenuRow(
                    "Сверка остатков",
                    state.balanceChecks.firstOrNull()?.let { "последняя ${DateFormat.dayMonth(it.date)}" } ?: "сверок ещё не было",
                    onBalanceCheck,
                )
                HorizontalDivider()
                MenuRow("Выгрузить операции в CSV", "${operations(state.transactions.size)}, открывается в Excel и Google Таблицах", onExport)
            }
        }
        item { SectionTitle("Помощь") }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                MenuRow("Как это работает", "знакомство с приложением: конверты, резерв, модули", onIntro)
                HorizontalDivider()
                MenuRow("Сообщить о проблеме", "отметь место на экране, приложи скриншот", onReport)
                HorizontalDivider()
                MenuRow("Мои обращения", "статусы ошибок, идей и вопросов", onTickets)
            }
        }
        item { SectionTitle("Горячие клавиши", hint = "в вебе") }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("N — новая запись · J — журнал · P — план", style = MaterialTheme.typography.bodyMedium)
                    Text("M — месяц · A — счета · Esc — назад", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun MenuRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(AppIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SubScreenHeader(title: String, onBack: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(AppIcons.ArrowLeft, contentDescription = "Назад") }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}
