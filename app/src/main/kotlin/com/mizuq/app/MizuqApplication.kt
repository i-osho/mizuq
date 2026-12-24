package com.mizuq.app

import android.app.Application
import com.mizuq.data.MizuqDataStore
import com.mizuq.domain.categorizer.Categorizer
import com.mizuq.domain.merchant.MerchantNormalizer
import com.mizuq.domain.parser.MessageParser
import com.mizuq.domain.parser.RuleBundle
import com.mizuq.sms.SmsRuntimeDependencies
import com.mizuq.sms.SmsRuntimeProvider
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * Application entry point wiring Hilt, preloading SQLCipher, and supplying lazy SMS runtime deps.
 * Database opening and Keystore unwrapping execute lazily off the main thread.
 */
@HiltAndroidApp
class MizuqApplication :
    Application(),
    SmsRuntimeProvider {
    @Inject lateinit var dataStore: Lazy<MizuqDataStore>

    @Inject lateinit var ruleBundle: Lazy<RuleBundle>

    @Inject lateinit var messageParser: Lazy<MessageParser>

    @Inject lateinit var merchantNormalizer: Lazy<MerchantNormalizer>

    @Inject lateinit var categorizer: Lazy<Categorizer>

    override fun onCreate() {
        super.onCreate()
        System.loadLibrary("sqlcipher")
    }

    override fun provideSmsRuntime(): SmsRuntimeDependencies =
        SmsRuntimeDependencies(
            dataStore = dataStore.get(),
            ruleBundle = ruleBundle.get(),
            parser = messageParser.get(),
            normalizer = merchantNormalizer.get(),
            categorizer = categorizer.get(),
        )
}
