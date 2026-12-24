package com.mizuq.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import com.mizuq.data.MizuqDataStore
import com.mizuq.domain.categorizer.Categorizer
import com.mizuq.domain.merchant.MerchantNormalizer
import com.mizuq.domain.parser.MessageParser
import com.mizuq.domain.parser.RuleBundle

/** Lazy runtime dependencies supplied by the host `Application` for SMS receivers and jobs. */
data class SmsRuntimeDependencies(
    val dataStore: MizuqDataStore,
    val ruleBundle: RuleBundle,
    val parser: MessageParser,
    val normalizer: MerchantNormalizer,
    val categorizer: Categorizer,
)

/** Implemented by `MizuqApplication` so `:sms` components access encrypted storage without Hilt coupling. */
interface SmsRuntimeProvider {
    fun provideSmsRuntime(): SmsRuntimeDependencies
}

/** Runtime permission checks for `READ_SMS` and `RECEIVE_SMS`. */
object SmsPermissionHelper {
    val REQUIRED_PERMISSIONS: Array<String> =
        arrayOf(
            Manifest.permission.READ_SMS,
            Manifest.permission.RECEIVE_SMS,
        )

    fun hasReadSmsPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    fun hasReceiveSmsPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED

    fun hasAllSmsPermissions(context: Context): Boolean =
        hasReadSmsPermission(context) && hasReceiveSmsPermission(context)
}
