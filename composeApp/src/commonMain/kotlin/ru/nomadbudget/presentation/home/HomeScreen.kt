package ru.nomadbudget.presentation.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.PaddingValues
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.getKoin
import org.koin.compose.koinInject
import ru.nomadbudget.features.Feature
import ru.nomadbudget.features.FeatureRepository
import ru.nomadbudget.features.FeatureState
import ru.nomadbudget.features.FeatureGate
import ru.nomadbudget.domain.repository.AuthRepository
import ru.nomadbudget.presentation.access.AdminScreen
import ru.nomadbudget.presentation.tickets.MyTicketsScreen
import ru.nomadbudget.presentation.settings.ModulesScreen
import ru.nomadbudget.presentation.onboarding.IntroScreen
import ru.nomadbudget.presentation.update.AppVersionRepository
import ru.nomadbudget.presentation.update.UpdateBanner
import ru.nomadbudget.presentation.update.UpdateNotice
import ru.nomadbudget.presentation.update.UpdateRequiredScreen
import ru.nomadbudget.presentation.update.UpdateState
import ru.nomadbudget.presentation.update.Version
import ru.nomadbudget.presentation.update.updateState
import ru.nomadbudget.core.config.AppConfig
import ru.nomadbudget.presentation.tickets.TicketHost
import ru.nomadbudget.presentation.tickets.TicketLauncher
import org.koin.compose.viewmodel.koinViewModel
import ru.nomadbudget.demo.DemoMode
import ru.nomadbudget.di.DEVICE_STORE
import ru.nomadbudget.domain.logic.CsvExporter
import ru.nomadbudget.domain.model.Currency
import ru.nomadbudget.domain.model.Money
import ru.nomadbudget.domain.model.RateSource
import ru.nomadbudget.domain.repository.KeyValueStore
import ru.nomadbudget.presentation.accounts.AccountsScreen
import ru.nomadbudget.presentation.capital.CapitalScreen
import ru.nomadbudget.presentation.strategy.StrategyScreen
import ru.nomadbudget.presentation.charts.ChartsScreen
import ru.nomadbudget.presentation.components.AppIcons
import ru.nomadbudget.presentation.components.HeaderSkeleton
import ru.nomadbudget.presentation.components.Hints
import ru.nomadbudget.presentation.components.InfoHint
import ru.nomadbudget.presentation.components.LoadingSkeleton
import ru.nomadbudget.presentation.components.Sidebar
import ru.nomadbudget.presentation.components.SidebarEntry
import ru.nomadbudget.presentation.components.SidebarGroup
import ru.nomadbudget.presentation.components.Ui
import ru.nomadbudget.presentation.entry.EntryFormState
import ru.nomadbudget.presentation.entry.EntryScreen
import ru.nomadbudget.presentation.exchange.ExchangeScreen
import ru.nomadbudget.presentation.format.CurrencyWords
import ru.nomadbudget.presentation.format.DateFormat
import ru.nomadbudget.presentation.format.LocalAmountPrivacy
import ru.nomadbudget.presentation.format.LocalBaseCurrency
import ru.nomadbudget.presentation.format.MoneyFormat
import ru.nomadbudget.presentation.journal.JournalScreen
import ru.nomadbudget.presentation.month.MonthScreen
import ru.nomadbudget.presentation.more.BalanceCheckForm
import ru.nomadbudget.presentation.more.BalanceCheckScreen
import ru.nomadbudget.presentation.more.CategoriesScreen
import ru.nomadbudget.presentation.more.DebtsScreen
import ru.nomadbudget.presentation.more.MoreScreen
import ru.nomadbudget.presentation.onboarding.OnboardingScreen
import ru.nomadbudget.presentation.planning.PlanningScreen
import ru.nomadbudget.presentation.rates.BankWatchCallbacks
import ru.nomadbudget.presentation.rates.RatesScreen
import ru.nomadbudget.presentation.settings.SettingsScreen
import ru.nomadbudget.presentation.theme.AppTheme
import ru.nomadbudget.presentation.theme.LocalThemeSettings
import ru.nomadbudget.shareTextFile

@Serializable
object MonthRoute

@Serializable
object EntryRoute

@Serializable
object ExchangeRoute

@Serializable
object AccountsRoute

@Serializable
object RatesRoute

@Serializable
object ChartsRoute

@Serializable
object CapitalRoute

@Serializable
object StrategyRoute

@Serializable
object MoreRoute

@Serializable
object AdminRoute

@Serializable
object TicketsRoute

@Serializable
object ModulesRoute

@Serializable
object IntroRoute

const val INTRO_SEEN_KEY = "intro_seen"

fun ticketScreenName(route: String?): String? =
    route?.substringAfterLast('.')?.substringBefore('/')?.substringBefore('?')?.removeSuffix("Route")?.takeIf { it.matches(Regex("^[A-Za-z0-9_]{1,64}$")) }

@Serializable
object CategoriesRoute

@Serializable
object BalanceCheckRoute

@Serializable
object DebtsRoute

@Serializable
object PlanningRoute

@Serializable
object JournalRoute

@Serializable
object SettingsRoute

private data class Tab(
    val route: Any,
    val title: String,
    val icon: ImageVector,
    val primary: Boolean,
    val group: String? = null,
    val feature: Feature? = null,
    val isSelected: (NavHostController) -> Boolean,
)

private const val LAST_ROUTE_KEY = "last_route"
private val WIDE_LAYOUT_MIN_WIDTH = 840.dp
private val WIDE_SINGLE_MAX_WIDTH = 960.dp
private val ENTRY_PANEL_WIDTH = 460.dp
private val TWO_COLUMN_MIN_WIDTH = 1100.dp

@Composable
fun HomeScreen(viewModel: HomeViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsState()
    CompositionLocalProvider(LocalBaseCurrency provides state.base) {
        HomeContent(viewModel, state)
    }
}

@Composable
private fun HomeContent(viewModel: HomeViewModel, state: HomeState) {
    val featureRepository = koinInject<FeatureRepository>()
    var featureAccess by remember { mutableStateOf(featureRepository.cached()) }
    var featureReload by remember { mutableStateOf(0) }
    LifecycleResumeEffect(featureRepository) {
        featureReload++
        onPauseOrDispose {}
    }
    LaunchedEffect(featureReload) { runCatching { featureAccess = featureRepository.load() } }
    val features = FeatureState(
        stages = featureAccess?.stages ?: emptyMap(),
        isAdmin = featureAccess?.isAdmin ?: false,
        modulesOff = state.settings.modulesOff,
        blocksOff = state.settings.blocksOff,
    )
    SideEffect { FeatureGate.state = features }
    val versionRepository = koinInject<AppVersionRepository>()
    LaunchedEffect(featureReload) {
        val info = versionRepository.load()
        UpdateNotice.apkUrl = info?.apkUrl
        UpdateNotice.state = updateState(Version.parse(AppConfig.VERSION_NAME), info)
    }
    (UpdateNotice.state as? UpdateState.Required)?.let {
        UpdateRequiredScreen(it.min)
        return
    }
    val introStore = koinInject<KeyValueStore>()
    var introSeen by remember { mutableStateOf(introStore.get(INTRO_SEEN_KEY) != null) }
    if (state.needsOnboarding && !DemoMode.enabled) {
        if (!introSeen) {
            IntroScreen(
                state = state,
                features = features,
                firstTime = true,
                onSetModules = viewModel::setModules,
                onDone = {
                    introStore.put(INTRO_SEEN_KEY, "1")
                    introSeen = true
                },
            )
        } else {
            OnboardingScreen(state = state, messages = viewModel.messages, onFinish = viewModel::completeOnboarding)
        }
        return
    }
    val snackbar = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val entryForm = remember { EntryFormState(state.today) }
    val balanceForm = remember { BalanceCheckForm(state.today) }
    var entryPanel by remember { mutableStateOf(false) }
    var isWide by remember { mutableStateOf(false) }
    var sidebarCollapsed by remember { mutableStateOf<Boolean?>(null) }
    val koin = getKoin()
    val uiStore = remember { koin.getOrNull<KeyValueStore>(DEVICE_STORE) ?: koin.get<KeyValueStore>() }
    val savedRoute = remember { uiStore.get(LAST_ROUTE_KEY) }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { snackbar.showSnackbar(it) }
    }
    LaunchedEffect(viewModel) {
        viewModel.navigateToEntry.collect { if (isWide) entryPanel = true else navController.navigate(EntryRoute) { launchSingleTop = true } }
    }
    LaunchedEffect(viewModel) {
        viewModel.undoRequests.collect { request ->
            launch {
                snackbar.currentSnackbarData?.dismiss()
                val result = snackbar.showSnackbar(request.text, actionLabel = "Отменить", duration = SnackbarDuration.Short)
                if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete(request.id)
            }
        }
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.reloadDrafts()
        onPauseOrDispose {}
    }

    val allTabs = remember {
        listOf(
            Tab(MonthRoute, "Месяц", AppIcons.Calendar, primary = true, group = "Бюджет") { it.isOn<MonthRoute>() },
            Tab(PlanningRoute, "План", AppIcons.Plan, primary = true, group = "Бюджет") { it.isOn<PlanningRoute>() },
            Tab(JournalRoute, "Журнал", AppIcons.Receipt, primary = true, group = "Бюджет") { it.isOn<JournalRoute>() },
            Tab(AccountsRoute, "Счета", AppIcons.Wallet, primary = true, group = "Деньги") { it.isOn<AccountsRoute>() },
            Tab(DebtsRoute, "Кредиты", AppIcons.CreditCard, primary = false, group = "Деньги", feature = Feature.DEBTS_SCREEN) { it.isOn<DebtsRoute>() },
            Tab(ExchangeRoute, "Обмен", AppIcons.Swap, primary = false, group = "Деньги", feature = Feature.CURRENCIES_EXCHANGE) { it.isOn<ExchangeRoute>() },
            Tab(CapitalRoute, "Капитал", AppIcons.PiggyBank, primary = false, group = "Анализ", feature = Feature.CAPITAL_SCREEN) { it.isOn<CapitalRoute>() },
            Tab(StrategyRoute, "Стратегия", AppIcons.Merge, primary = false, group = "Анализ", feature = Feature.CAPITAL_STRATEGY) { it.isOn<StrategyRoute>() },
            Tab(ChartsRoute, "Графики", AppIcons.ChartColumn, primary = false, group = "Анализ", feature = Feature.CHARTS_SCREEN) { it.isOn<ChartsRoute>() },
            Tab(RatesRoute, "Курсы", AppIcons.ChartLine, primary = false, group = "Анализ", feature = Feature.CURRENCIES_RATES) { it.isOn<RatesRoute>() },
            Tab(MoreRoute, "Ещё", AppIcons.More, primary = true) {
                it.isOn<MoreRoute>() || it.isOn<CategoriesRoute>() || it.isOn<BalanceCheckRoute>() || it.isOn<SettingsRoute>() ||
                    it.isOn<RatesRoute>() || it.isOn<ChartsRoute>() || it.isOn<CapitalRoute>() || it.isOn<StrategyRoute>() || it.isOn<ExchangeRoute>() || it.isOn<DebtsRoute>()
            },
        )
    }
    val tabs = allTabs.filter { tab -> tab.feature == null || features.isOn(tab.feature) }

    val rootFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { rootFocus.requestFocus() } }

    val ticketLauncher = remember { TicketLauncher() }
    val ticketRoute by navController.currentBackStackEntryAsState()
    val currentRoute by navController.currentBackStackEntryAsState()
    LaunchedEffect(features, currentRoute?.destination?.route) {
        val hidden = allTabs.firstOrNull { tab -> tab.feature != null && !features.isOn(tab.feature) && tab.isSelected(navController) }
        if (hidden != null) navController.switchTo(MonthRoute)
    }
    run {
    TicketHost(
        screen = ticketScreenName(ticketRoute?.destination?.route),
        repository = koinInject(),
        store = uiStore,
        launcher = ticketLauncher,
        enabled = !DemoMode.enabled && features.isOn(Feature.TICKETS_BUTTON),
        buttonPadding = PaddingValues(end = 20.dp, bottom = if (isWide) 20.dp else 168.dp),
    ) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(rootFocus)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isMetaPressed || event.isAltPressed) {
                    false
                } else {
                    when (event.key) {
                        Key.N -> if (isWide) entryPanel = true else navController.navigate(EntryRoute) { launchSingleTop = true }
                        Key.J -> navController.switchTo(JournalRoute)
                        Key.P -> navController.switchTo(PlanningRoute)
                        Key.M -> navController.switchTo(MonthRoute)
                        Key.A -> navController.switchTo(AccountsRoute)
                        Key.D -> if (features.isOn(Feature.DEBTS_SCREEN)) navController.switchTo(DebtsRoute) else return@onKeyEvent false
                        Key.K -> if (features.isOn(Feature.CAPITAL_SCREEN)) navController.switchTo(CapitalRoute) else return@onKeyEvent false
                        Key.Escape -> if (entryPanel) entryPanel = false else navController.popBackStack()
                        else -> return@onKeyEvent false
                    }
                    true
                }
            },
    ) {
        val wide = maxWidth >= WIDE_LAYOUT_MIN_WIDTH
        SideEffect { isWide = wide }
        LaunchedEffect(entryPanel) {
            if (!entryPanel) {
                withFrameNanos { }
                runCatching { rootFocus.requestFocus() }
            }
        }
        val twoColumns = maxWidth >= TWO_COLUMN_MIN_WIDTH
        val backStack by navController.currentBackStackEntryAsState()
        val onEntry = backStack != null && navController.isOn<EntryRoute>()
        val openEntry = { if (wide) entryPanel = true else navController.navigate(EntryRoute) { launchSingleTop = true } }
        LaunchedEffect(backStack?.destination?.route) {
            entryPanel = false
            val current = backStack?.destination?.route ?: return@LaunchedEffect
            tabs.firstOrNull { tab -> tab.route::class.simpleName?.let(current::endsWith) == true }?.let { tab ->
                tab.route::class.simpleName?.let { uiStore.put(LAST_ROUTE_KEY, it) }
            }
        }
        LaunchedEffect(Unit) {
            val saved = savedRoute ?: return@LaunchedEffect
            val tab = tabs.firstOrNull { it.route::class.simpleName == saved } ?: return@LaunchedEffect
            if (tab.route != MonthRoute) navController.switchTo(tab.route)
        }
        LaunchedEffect(backStack) {
            if (!entryPanel) {
                withFrameNanos { }
                runCatching { rootFocus.requestFocus() }
            }
        }
        val back = fun() { navController.popBackStack() }
        val selfCentered = backStack != null && (
            navController.isOn<ChartsRoute>() || navController.isOn<CapitalRoute>() || navController.isOn<StrategyRoute>() || navController.isOn<RatesRoute>() || navController.isOn<ExchangeRoute>() ||
                navController.isOn<MoreRoute>() || navController.isOn<CategoriesRoute>() || navController.isOn<BalanceCheckRoute>() ||
                navController.isOn<AccountsRoute>() || navController.isOn<DebtsRoute>() || navController.isOn<MonthRoute>() || navController.isOn<PlanningRoute>() ||
                navController.isOn<SettingsRoute>()
            )
        val contentMaxWidth = when {
            selfCentered -> Dp.Infinity
            twoColumns && backStack != null && (navController.isOn<PlanningRoute>() || navController.isOn<JournalRoute>()) -> Ui.ContentMaxWidth
            wide -> WIDE_SINGLE_MAX_WIDTH
            else -> Ui.NarrowContentMaxWidth
        }

        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = { if (!onEntry || wide) HeaderBar(state, viewModel, wide, onSettings = { navController.navigate(SettingsRoute) { launchSingleTop = true } }) },
            floatingActionButton = {
                if (!wide && !onEntry && !navController.isOn<StrategyRoute>()) {
                    FloatingActionButton(onClick = openEntry, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Icon(AppIcons.Add, contentDescription = "Новая запись") }
                }
            },
            bottomBar = {
                if (!wide && !onEntry) {
                    NavigationBar {
                        tabs.filter { it.primary }.forEach { tab ->
                            NavigationBarItem(
                                selected = backStack != null && tab.isSelected(navController),
                                onClick = { navController.switchTo(tab.route) },
                                icon = { Icon(tab.icon, contentDescription = tab.title) },
                                label = { Text(tab.title, maxLines = 1) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (wide) {
                    val entryOf = { tab: Tab ->
                        SidebarEntry(
                            title = tab.title,
                            icon = tab.icon,
                            selected = backStack != null && (if (tab.route == MoreRoute) navController.isOn<MoreRoute>() || navController.isOn<CategoriesRoute>() || navController.isOn<BalanceCheckRoute>() else tab.isSelected(navController)),
                            onClick = { navController.switchTo(tab.route) },
                        )
                    }
                    Sidebar(
                        collapsed = sidebarCollapsed ?: !twoColumns,
                        onToggle = { sidebarCollapsed = !(sidebarCollapsed ?: !twoColumns) },
                        onCreate = openEntry,
                        groups = tabs.filter { it.group != null }.groupBy { it.group }.map { (title, list) -> SidebarGroup(title, list.map(entryOf)) },
                        footer = tabs.filter { it.group == null }.map(entryOf),
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    Box(modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxSize()) {
                        NavHost(navController = navController, startDestination = MonthRoute) {
                            composable<MonthRoute> {
                                MonthScreen(
                                    state = state,
                                    onCopyPlan = viewModel::copyPlanFromPreviousPeriod,
                                    onOpenDebts = { navController.navigate(DebtsRoute) },
                                    onOpenPlanning = { navController.switchTo(PlanningRoute) },
                                    onRetry = viewModel::load,
                                    twoColumns = twoColumns,
                                    onOpenAccounts = { navController.switchTo(AccountsRoute) },
                                    onOpenEntry = openEntry,
                                )
                            }
                            composable<JournalRoute> {
                                JournalScreen(
                                    state = state,
                                    onDelete = viewModel::deleteTransaction,
                                    onUpdate = viewModel::updateTransaction,
                                    onRepeat = viewModel::repeatTransaction,
                                    twoColumns = twoColumns,
                                )
                            }
                            composable<PlanningRoute> {
                                PlanningScreen(
                                    state = state,
                                    onBack = null,
                                    onSaveCategoryPlan = viewModel::saveCategoryPlan,
                                    onCopyPlan = viewModel::copyPlanFromPreviousPeriod,
                                    onSetSavingsTarget = viewModel::setSavingsTarget,
                                    onSetFund = viewModel::setFund,
                                    onSetEarlyPlan = viewModel::setEarlyPlan,
                                    onOpenDebts = { navController.navigate(DebtsRoute) },
                                    onOpenAccounts = { navController.switchTo(AccountsRoute) },
                                    twoColumns = twoColumns,
                                    onOpenCapital = { navController.switchTo(CapitalRoute) },
                                    onOpenModules = { navController.navigate(ModulesRoute) },
                                )
                            }
                            composable<EntryRoute> {
                                EntryScreen(
                                    state = state,
                                    form = entryForm,
                                    onSubmit = viewModel::addEntry,
                                    onAddDraft = viewModel::addDraft,
                                    onUseDraft = viewModel::useDraft,
                                    onRemoveDraft = viewModel::removeDraft,
                                    onClearPrefill = viewModel::clearPrefill,
                                    onOpenExchange = {
                                        navController.popBackStack()
                                        navController.navigate(ExchangeRoute)
                                    },
                                    onBack = back,
                                )
                            }
                            composable<ExchangeRoute> {
                                ExchangeScreen(
                                    state = state,
                                    onSubmit = viewModel::addExchange,
                                    onDelete = viewModel::deleteTransaction,
                                    onUpdate = viewModel::updateTransaction,
                                    onBack = if (wide) null else back,
                                )
                            }
                            composable<AccountsRoute> {
                                AccountsScreen(
                                    state = state,
                                    onAdd = viewModel::addAccount,
                                    onRename = viewModel::renameAccount,
                                    onMove = viewModel::moveAccount,
                                    onArchive = viewModel::archiveAccount,
                                    onRestore = viewModel::restoreAccount,
                                    onSetRole = viewModel::setAccountRole,
                                    onSetFund = viewModel::setFund,
                                    onCheckBalance = { navController.navigate(BalanceCheckRoute) },
                                    twoColumns = twoColumns,
                                    onOpenDebts = { navController.navigate(DebtsRoute) },
                                    onOpenExchange = { navController.navigate(ExchangeRoute) },
                                )
                            }
                            composable<RatesRoute> {
                                RatesScreen(
                                    state = state,
                                    wide = wide,
                                    bankWatch = BankWatchCallbacks(
                                        onCreate = viewModel::createBankWatch,
                                        onUpdate = viewModel::updateBankWatch,
                                        onSetEnabled = viewModel::setBankWatchEnabled,
                                        onDelete = viewModel::deleteBankWatch,
                                        onRemoveSubscriber = viewModel::removeTelegramSubscriber,
                                    ),
                                )
                            }
                            composable<ChartsRoute> { ChartsScreen(state = state, wide = wide) }
                            composable<StrategyRoute> {
                                if (features.isOn(Feature.CAPITAL_STRATEGY)) StrategyScreen(state, wide)
                            }
                            composable<CapitalRoute> {
                                CapitalScreen(
                                    state = state,
                                    onStrategy = if (features.isOn(Feature.CAPITAL_STRATEGY)) ({ navController.navigate(StrategyRoute) }) else null,
                                    onAddGoal = viewModel::addCapitalGoal,
                                    onUpdateGoal = viewModel::updateCapitalGoal,
                                    onDeleteGoal = viewModel::deleteCapitalGoal,
                                    onSaveSettings = viewModel::saveCapitalSettings,
                                    wide = wide,
                                )
                            }
                            composable<MoreRoute> {
                                MoreScreen(
                                    state = state,
                                    onCategories = { navController.navigate(CategoriesRoute) },
                                    onBalanceCheck = { navController.navigate(BalanceCheckRoute) },
                                    onRates = { navController.navigate(RatesRoute) },
                                    onCharts = { navController.navigate(ChartsRoute) },
                                    onStrategy = { navController.navigate(StrategyRoute) },
                                    onCapital = { navController.navigate(CapitalRoute) },
                                    onExchange = { navController.navigate(ExchangeRoute) },
                                    onDebts = { navController.navigate(DebtsRoute) },
                                    showSecondary = !wide,
                                    onExport = {
                                        shareTextFile(
                                            "nomad-budget-${state.today}.csv",
                                            CsvExporter.export(state.transactions, state.accounts, state.categories, state.subcategories),
                                        )
                                    },
                                    onSettings = { navController.navigate(SettingsRoute) },
                                    onTickets = { navController.navigate(TicketsRoute) },
                                    onIntro = { navController.navigate(IntroRoute) },
                                    onReport = ticketLauncher::open,
                                )
                            }
                            composable<SettingsRoute> {
                                SettingsScreen(
                                    state = state,
                                    onBack = back,
                                    onSetPeriodStartDay = viewModel::setPeriodStartDay,
                                    onSetIncomeDays = viewModel::setIncomeDays,
                                    onSaveCapital = viewModel::saveCapitalSettings,
                                    onAddCurrency = viewModel::addCurrency,
                                    onRemoveCurrency = viewModel::removeCurrency,
                                    onChangeBase = viewModel::changeBase,
                                    onRevertBase = viewModel::revertBase,
                                    onChangePassword = viewModel::changePassword,
                                    onSignOut = viewModel::signOut,
                                    onDeleteAccount = viewModel::deleteAccount,
                                    onOpenAdmin = { navController.navigate(AdminRoute) },
                                    onOpenModules = { navController.navigate(ModulesRoute) },
                                )
                            }
                            composable<IntroRoute> {
                                IntroScreen(state = state, features = features, firstTime = false, onSetModules = viewModel::setModules, onDone = back, onOpenModules = { navController.navigate(ModulesRoute) })
                            }
                            composable<ModulesRoute> {
                                ModulesScreen(state = state, features = features, onSave = viewModel::setModules, onBack = back)
                            }
                            composable<TicketsRoute> {
                                MyTicketsScreen(repository = koinInject(), onNew = ticketLauncher::open, onBack = back)
                            }
                            composable<AdminRoute> {
                                AdminScreen(access = koinInject(), myUserId = koinInject<AuthRepository>().currentUserId, onBack = back) { feature, stage ->
                                    featureAccess = featureAccess?.let { it.copy(stages = it.stages + (feature.key to stage)) }
                                    featureReload++
                                }
                            }
                            composable<CategoriesRoute> {
                                CategoriesScreen(
                                    state = state,
                                    onBack = back,
                                    onAddCategory = viewModel::addCategory,
                                    onRenameCategory = viewModel::renameCategory,
                                    onArchiveCategory = viewModel::archiveCategory,
                                    onRestoreCategory = viewModel::restoreCategory,
                                    onAddSubcategory = viewModel::addSubcategoryWithPlan,
                                    onRenameSubcategory = viewModel::renameSubcategory,
                                    onDeleteSubcategory = viewModel::deleteSubcategory,
                                    onRestoreSubcategory = viewModel::restoreSubcategory,
                                    onMergeSubcategory = viewModel::mergeSubcategory,
                                    onSetSystem = viewModel::setCategorySystem,
                                    onMoveCategory = viewModel::moveCategory,
                                )
                            }
                            composable<BalanceCheckRoute> {
                                BalanceCheckScreen(state = state, onBack = back, onCheck = viewModel::checkBalance, onAddMissed = viewModel::prefillMissedExpense, form = balanceForm)
                            }
                            composable<DebtsRoute> {
                                DebtsScreen(
                                    state = state,
                                    onBack = if (wide) null else back,
                                    onSave = viewModel::saveDebt,
                                    onClose = viewModel::closeDebt,
                                    onReopen = viewModel::reopenDebt,
                                    onClosePaidOff = viewModel::closePaidOffDebt,
                                    onRepayEarly = viewModel::repayEarly,
                                    onPay = viewModel::payDebt,
                                    twoColumns = twoColumns,
                                )
                            }
                        }
                    }
                    if (state.loading) LoadingSkeleton(wide = wide)
                }
            }
                if (wide && entryPanel) {
                    Surface(
                        modifier = Modifier.align(Alignment.CenterEnd).width(ENTRY_PANEL_WIDTH).fillMaxHeight().onKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                                entryPanel = false
                                true
                            } else {
                                false
                            }
                        },
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 2.dp,
                        shadowElevation = 6.dp,
                    ) {
                        EntryScreen(
                            state = state,
                            form = entryForm,
                            onSubmit = viewModel::addEntry,
                            onAddDraft = viewModel::addDraft,
                            onUseDraft = viewModel::useDraft,
                            onRemoveDraft = viewModel::removeDraft,
                            onClearPrefill = viewModel::clearPrefill,
                            onOpenExchange = {
                                entryPanel = false
                                navController.navigate(ExchangeRoute)
                            },
                            onBack = { entryPanel = false },
                        )
                    }
                }
            }
        }
    }
    }
    }
}

private inline fun <reified T : Any> NavHostController.isOn(): Boolean =
    currentBackStackEntry?.destination?.hasRoute<T>() == true

private fun NavHostController.switchTo(route: Any) {
    navigate(route) {
        launchSingleTop = true
        popUpTo(graph.startDestinationId)
    }
}

@Composable
private fun HeaderBar(state: HomeState, viewModel: HomeViewModel, wide: Boolean, onSettings: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            if (wide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text("Nomad Budget", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (DemoMode.enabled) DemoBadge()
                    if (state.loading) {
                        Box(modifier = Modifier.weight(1f)) { HeaderSkeleton() }
                    } else {
                        Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Bottom) {
                            HeaderAmount("Всего", state.totalBase, emphasize = true)
                            HeaderAmount("На жизнь", state.operationalBase)
                            if (state.fundAccounts.isNotEmpty() && (FeatureGate.isOn(Feature.FUNDS_HEADER) || !state.fundsBalance.isZero)) HeaderAmount("Копилки", state.fundsBalance)
                            if (FeatureGate.isOn(Feature.CUSHION_HEADER) || !state.savingsBalance.isZero) HeaderAmount("Резерв", state.savingsBalance)
                        }
                    }
                    PeriodSwitcher(state, viewModel, onSettings)
                }
                RatesWarning(state)
            } else {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val compact = Modifier.size(NARROW_ICON_BUTTON)
                    PeriodNavigator(state, viewModel, modifier = Modifier.weight(1f), buttonModifier = compact)
                    PrivacyButton(compact)
                    ThemeButton(compact)
                    RefreshButton(state, viewModel, compact)
                    SettingsButton(onSettings, compact)
                }
                if (state.loading) {
                    Box(modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) { HeaderSkeleton() }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (DemoMode.enabled) DemoBadge()
                            Text("Всего", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(MoneyFormat.format(state.totalBase, false), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        Text(
                            "на жизнь ${MoneyFormat.format(state.operationalBase, false)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    RatesWarning(state)
                }
            }
            HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
        }
    }
}


@Composable
private fun RatesWarning(state: HomeState) {
    UpdateBanner()
    if (state.offline || state.pendingCount > 0) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Text(
                buildString {
                    if (state.offline) append("Офлайн · данные от ${state.cachedAt?.let(DateFormat::dayMonthTime) ?: "—"}")
                    if (state.pendingCount > 0) {
                        if (isNotEmpty()) append(" · ")
                        append("ждут отправки: ${state.pendingCount}")
                    }
                },
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.warning,
            )
            InfoHint("Офлайн", Hints.OFFLINE)
        }
    }
    val warning = when {
        state.currenciesWithoutRate.isNotEmpty() ->
            "Нет курса для ${state.currenciesWithoutRate.joinToString { it.code }}: суммы ${CurrencyWords.inCurrency(state.base)} не посчитать, курс появится после обновления"
        state.rates.all.any { it.source == RateSource.MANUAL } ->
            "Курсы ещё не загружены, суммы ${CurrencyWords.inCurrency(state.base)} приблизительные"
        else -> null
    }
    warning?.let {
        Text(it, style = MaterialTheme.typography.labelSmall, color = AppTheme.colors.warning, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun PeriodSwitcher(state: HomeState, viewModel: HomeViewModel, onSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PrivacyButton()
        ThemeButton()
        RefreshButton(state, viewModel)
        SettingsButton(onSettings)
        PeriodNavigator(state, viewModel)
    }
}

@Composable
private fun SettingsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(AppIcons.Settings, contentDescription = "Настройки")
    }
}

@Composable
private fun PrivacyButton(modifier: Modifier = Modifier) {
    val privacy = LocalAmountPrivacy.current
    val hidden = privacy.hidden
    IconButton(onClick = privacy::toggle, modifier = modifier) {
        Icon(if (hidden) AppIcons.EyeOff else AppIcons.Eye, contentDescription = if (hidden) "Показать суммы" else "Скрыть суммы")
    }
}

@Composable
private fun ThemeButton(modifier: Modifier = Modifier) {
    val settings = LocalThemeSettings.current
    val system = isSystemInDarkTheme()
    val dark = settings.isDark(system)
    IconButton(onClick = { settings.toggle(system) }, modifier = modifier) {
        Icon(
            if (dark) AppIcons.Sun else AppIcons.Moon,
            contentDescription = if (dark) "Включить светлую тему" else "Включить тёмную тему",
        )
    }
}

@Composable
private fun RefreshButton(state: HomeState, viewModel: HomeViewModel, modifier: Modifier = Modifier) {
    Box(contentAlignment = Alignment.Center) {
        IconButton(onClick = viewModel::refresh, enabled = !state.loading && !state.refreshing, modifier = modifier) {
            if (state.refreshing) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(AppIcons.Refresh, contentDescription = "Обновить данные")
            }
        }
        state.lastSyncedAt?.let {
            Text(
                DateFormat.timeOnly(it),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.align(Alignment.BottomCenter).offset(y = SYNC_TIME_OFFSET),
            )
        }
    }
}

@Composable
private fun PeriodNavigator(state: HomeState, viewModel: HomeViewModel, modifier: Modifier = Modifier, buttonModifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = viewModel::showPreviousPeriod, modifier = buttonModifier) {
            Icon(AppIcons.ChevronLeft, contentDescription = "Предыдущий месяц")
        }
        Column(
            modifier = Modifier.weight(1f, fill = false).clip(MaterialTheme.shapes.small).clickable(onClick = viewModel::showCurrentPeriod).padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(DateFormat.monthName(state.period.start), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                listOfNotNull(DateFormat.periodRange(state.period), state.dayNumber?.let { "$it/${state.period.lengthDays}" }).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = viewModel::showNextPeriod, modifier = buttonModifier) {
            Icon(AppIcons.ChevronRight, contentDescription = "Следующий месяц")
        }
    }
}


@Composable
private fun DemoBadge() {
    Surface(color = MaterialTheme.colorScheme.tertiary, shape = MaterialTheme.shapes.small) {
        Text(
            "ДЕМО",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onTertiary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun HeaderAmount(label: String, money: Money, emphasize: Boolean = false) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            MoneyFormat.format(money, false),
            style = if (emphasize) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
            fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

private val SYNC_TIME_OFFSET = 4.dp
private val NARROW_ICON_BUTTON = 40.dp
