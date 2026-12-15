package ru.nomadbudget.di

import org.koin.core.module.dsl.viewModelOf
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module
import ru.nomadbudget.core.SystemToday
import ru.nomadbudget.core.TodayProvider
import ru.nomadbudget.data.local.DraftsStore
import ru.nomadbudget.data.local.StrategyStore
import ru.nomadbudget.domain.repository.StrategyRepository
import ru.nomadbudget.data.local.LocalStore
import ru.nomadbudget.data.local.OfflineCache
import ru.nomadbudget.data.local.PendingQueue
import ru.nomadbudget.data.local.UserScopedStore
import ru.nomadbudget.data.repository.AccessRepositoryImpl
import ru.nomadbudget.data.repository.TicketRepositoryImpl
import ru.nomadbudget.data.repository.AccountRepositoryImpl
import ru.nomadbudget.data.repository.AuthRepositoryImpl
import ru.nomadbudget.data.repository.BalanceCheckRepositoryImpl
import ru.nomadbudget.data.repository.BankRateWatchRepositoryImpl
import ru.nomadbudget.data.repository.BudgetRepositoryImpl
import ru.nomadbudget.data.repository.CapitalRepositoryImpl
import ru.nomadbudget.data.repository.CategoryRepositoryImpl
import ru.nomadbudget.data.repository.CurrencyRepositoryImpl
import ru.nomadbudget.data.repository.DebtRepositoryImpl
import ru.nomadbudget.data.repository.ExchangeRateRepositoryImpl
import ru.nomadbudget.data.repository.PeriodRepositoryImpl
import ru.nomadbudget.data.repository.TransactionRepositoryImpl
import ru.nomadbudget.data.repository.UserSettingsRepositoryImpl
import ru.nomadbudget.data.supabase.SupabaseClientFactory
import ru.nomadbudget.domain.repository.AccessRepository
import ru.nomadbudget.domain.repository.TicketRepository
import ru.nomadbudget.features.FeatureRepository
import ru.nomadbudget.features.FeatureRepositoryImpl
import ru.nomadbudget.domain.repository.AccountRepository
import ru.nomadbudget.domain.repository.AuthRepository
import ru.nomadbudget.domain.repository.BalanceCheckRepository
import ru.nomadbudget.domain.repository.BankRateWatchRepository
import ru.nomadbudget.domain.repository.BaseCurrencySource
import ru.nomadbudget.domain.repository.BudgetRepository
import ru.nomadbudget.domain.repository.CapitalRepository
import ru.nomadbudget.domain.repository.CategoryRepository
import ru.nomadbudget.domain.repository.CurrencyRepository
import ru.nomadbudget.domain.repository.DebtRepository
import ru.nomadbudget.domain.repository.DraftRepository
import ru.nomadbudget.domain.repository.ExchangeRateRepository
import ru.nomadbudget.domain.repository.InMemoryBaseCurrency
import ru.nomadbudget.domain.repository.KeyValueStore
import ru.nomadbudget.domain.repository.OfflineStatus
import ru.nomadbudget.domain.repository.PeriodRepository
import ru.nomadbudget.domain.repository.TransactionRepository
import ru.nomadbudget.domain.repository.UserSettingsRepository
import ru.nomadbudget.presentation.home.HomeViewModel

val DEVICE_STORE = named("device")

val appModule = module {
    single { SupabaseClientFactory.create() }
    single<KeyValueStore>(DEVICE_STORE) { LocalStore() }
    single<AuthRepository> { AuthRepositoryImpl(get()) }
    single<AccessRepository> { AccessRepositoryImpl(get()) }
    single<TicketRepository> { TicketRepositoryImpl(get()) }
    single<FeatureRepository> { FeatureRepositoryImpl(get(), get()) }
    single<ru.nomadbudget.presentation.update.AppVersionRepository> { ru.nomadbudget.presentation.update.AppVersionRepositoryImpl(get()) }
    single<KeyValueStore> {
        val auth = get<AuthRepository>()
        UserScopedStore(get(DEVICE_STORE)) { auth.currentUserId }
    }
    single<TodayProvider> { SystemToday }
    single { OfflineCache(get()) } bind OfflineStatus::class
    single { PendingQueue(get()) }
    single<StrategyRepository> { StrategyStore(get(), get<AuthRepository>()::currentUserId) }
    single<DraftRepository> { DraftsStore(get(), inbox = get(DEVICE_STORE)) }

    single<UserSettingsRepository> { UserSettingsRepositoryImpl(get(), get()) }
    single<CurrencyRepository> { CurrencyRepositoryImpl(get(), get()) }
    single<AccountRepository> { AccountRepositoryImpl(get(), get(), get()) }
    single<CategoryRepository> { CategoryRepositoryImpl(get(), get()) }
    single<PeriodRepository> { PeriodRepositoryImpl(get(), get()) }
    single<BaseCurrencySource> { InMemoryBaseCurrency() }
    single<TransactionRepository> { TransactionRepositoryImpl(get(), get(), get(), get()) }
    single<BudgetRepository> { BudgetRepositoryImpl(get(), get(), get()) }
    single<ExchangeRateRepository> { ExchangeRateRepositoryImpl(get(), get(), get()) }
    single<BalanceCheckRepository> { BalanceCheckRepositoryImpl(get(), get()) }
    single<DebtRepository> { DebtRepositoryImpl(get(), get(), get()) }
    single<CapitalRepository> { CapitalRepositoryImpl(get(), get(), get()) }
    single<BankRateWatchRepository> { BankRateWatchRepositoryImpl(get(), get(), get()) }

    viewModelOf(::HomeViewModel)
}
