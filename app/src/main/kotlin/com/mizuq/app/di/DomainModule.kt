package com.mizuq.app.di

import android.content.Context
import com.mizuq.app.gmail.AddonEmailTransactionSource
import com.mizuq.data.MizuqDataStore
import com.mizuq.domain.categorizer.Categorizer
import com.mizuq.domain.email.EmailTransactionSource
import com.mizuq.domain.merchant.MerchantNormalizer
import com.mizuq.domain.merchant.MerchantRules
import com.mizuq.domain.merchant.MerchantRulesLoader
import com.mizuq.domain.parser.MessageParser
import com.mizuq.domain.parser.RuleBundle
import com.mizuq.domain.parser.RuleLoader
import com.mizuq.domain.repository.AccountRepository
import com.mizuq.domain.repository.SettingsRepository
import com.mizuq.domain.stats.GetAdvancedStatsUseCase
import com.mizuq.domain.stats.GetBasicStatsUseCase
import com.mizuq.domain.stats.StatsRepository
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Pure domain engine, rule-asset, stats use-case, and local addon bridge bindings. */
@Module
@InstallIn(SingletonComponent::class)
object DomainModule {
    private const val REJECT_ASSET = "_reject.toml"
    private const val MERCHANTS_ASSET = "merchants.toml"

    @Provides
    @Singleton
    fun provideRuleBundle(
        @ApplicationContext context: Context,
    ): RuleBundle {
        val assets = context.assets
        val rejectToml = assets.open(REJECT_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val bankTomls = sortedMapOf<String, String>()
        assets
            .list("")
            .orEmpty()
            .filter { it.endsWith(".toml") && it != REJECT_ASSET && it != MERCHANTS_ASSET }
            .forEach { fileName ->
                bankTomls[fileName] = assets.open(fileName).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
        return RuleLoader.load(rejectToml = rejectToml, bankTomls = bankTomls)
    }

    @Provides
    @Singleton
    fun provideMessageParser(bundle: RuleBundle): MessageParser = MessageParser(bundle)

    @Provides
    @Singleton
    fun provideMerchantRules(
        @ApplicationContext context: Context,
    ): MerchantRules {
        val content =
            context.assets
                .open(MERCHANTS_ASSET)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
        return MerchantRulesLoader.load(content)
    }

    @Provides
    @Singleton
    fun provideMerchantNormalizer(rules: MerchantRules): MerchantNormalizer = MerchantNormalizer(rules)

    @Provides
    @Singleton
    fun provideCategorizer(
        rules: MerchantRules,
        normalizer: MerchantNormalizer,
    ): Categorizer = Categorizer(rules, normalizer)

    @Provides
    @Singleton
    fun provideGetBasicStatsUseCase(
        statsRepository: StatsRepository,
        accountRepository: AccountRepository,
    ): GetBasicStatsUseCase = GetBasicStatsUseCase(statsRepository, accountRepository)

    @Provides
    @Singleton
    fun provideGetAdvancedStatsUseCase(
        settingsRepository: SettingsRepository,
        statsRepository: StatsRepository,
    ): GetAdvancedStatsUseCase = GetAdvancedStatsUseCase(settingsRepository, statsRepository)

    @Provides
    @Singleton
    fun provideEmailTransactionSource(
        @ApplicationContext context: Context,
        store: Lazy<MizuqDataStore>,
    ): EmailTransactionSource = AddonEmailTransactionSource(context, store)
}
