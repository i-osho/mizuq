package com.mizuq.app.gmail

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import com.mizuq.data.MizuqDataStore
import com.mizuq.domain.email.EmailSourceState
import com.mizuq.domain.email.EmailSyncSummary
import com.mizuq.domain.email.EmailTransactionSource
import dagger.Lazy

/**
 * Local-only bridge to the optional `com.mizuq.addon.gmail` companion APK.
 * Contains zero networking code — all Gmail network traffic lives strictly inside the addon APK.
 */
class AddonEmailTransactionSource(
    private val context: Context,
    private val dataStore: Lazy<MizuqDataStore>,
) : EmailTransactionSource {
    override suspend fun state(): EmailSourceState {
        val availability = checkAddonAvailability()
        return when (availability) {
            AddonAvailability.NOT_INSTALLED -> {
                EmailSourceState.NotInstalled
            }

            AddonAvailability.SIGNATURE_MISMATCH -> {
                EmailSourceState.SignatureMismatch
            }

            AddonAvailability.VERIFIED -> {
                val bundle = callAddon(METHOD_STATUS)
                val connected = bundle?.getBoolean(KEY_CONNECTED, false) == true
                val lastSync = bundle?.getLong(KEY_LAST_SYNC_AT, 0L)?.takeIf { it > 0L }
                val reconnect = bundle?.getBoolean(KEY_RECONNECT_REQUIRED, false) == true
                when {
                    reconnect -> EmailSourceState.ReconnectRequired
                    connected -> EmailSourceState.Connected(lastSync)
                    else -> EmailSourceState.Disconnected
                }
            }
        }
    }

    override suspend fun syncNow(): Result<EmailSyncSummary> {
        if (checkAddonAvailability() != AddonAvailability.VERIFIED) {
            return Result.failure(IllegalStateException("Gmail addon is not installed or verified."))
        }
        return Result.success(
            EmailSyncSummary(scannedCount = 0, importedCount = 0, mergedCount = 0, skippedCount = 0),
        )
    }

    override suspend fun disconnect(removeImportedTransactions: Boolean) {
        if (checkAddonAvailability() == AddonAvailability.VERIFIED) {
            callAddon(METHOD_DISCONNECT)
        }
        if (removeImportedTransactions) {
            dataStore.get().accountMaintenance.deleteEmailImportedTransactions()
        }
    }

    /** Creates an explicit intent to launch the companion Gmail addon UI if installed and verified. */
    fun createLaunchIntent(): Intent? {
        if (checkAddonAvailability() != AddonAvailability.VERIFIED) return null
        return Intent(ACTION_OPEN_ADDON)
            .setPackage(GmailAddonBridgeProvider.ADDON_PACKAGE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun installedAddonVersion(): String? {
        if (checkAddonAvailability() != AddonAvailability.VERIFIED) return null
        return runCatching {
            context.packageManager.getPackageInfo(GmailAddonBridgeProvider.ADDON_PACKAGE, 0).versionName
        }.getOrNull()
    }

    private fun checkAddonAvailability(): AddonAvailability {
        val pm = context.packageManager
        val installed =
            runCatching {
                pm.getPackageInfo(GmailAddonBridgeProvider.ADDON_PACKAGE, 0)
            }.getOrNull() ?: return AddonAvailability.NOT_INSTALLED
        if (installed.packageName != GmailAddonBridgeProvider.ADDON_PACKAGE) return AddonAvailability.NOT_INSTALLED
        val sigResult = pm.checkSignatures(context.packageName, GmailAddonBridgeProvider.ADDON_PACKAGE)
        return if (sigResult == PackageManager.SIGNATURE_MATCH) {
            AddonAvailability.VERIFIED
        } else {
            AddonAvailability.SIGNATURE_MISMATCH
        }
    }

    private fun callAddon(method: String): Bundle? =
        runCatching {
            context.contentResolver.call(ADDON_URI, method, null, null)
        }.getOrNull()

    private enum class AddonAvailability {
        NOT_INSTALLED,
        SIGNATURE_MISMATCH,
        VERIFIED,
    }

    companion object {
        private val ADDON_URI: Uri = Uri.parse("content://com.mizuq.addon.gmail.bridge")
        const val ACTION_OPEN_ADDON = "com.mizuq.addon.gmail.action.OPEN"
        const val RELEASES_URL = "https://github.com/i-osho/mizuq/releases"
        const val METHOD_STATUS = "status"
        const val METHOD_DISCONNECT = "disconnect"
        const val KEY_CONNECTED = "connected"
        const val KEY_LAST_SYNC_AT = "last_sync_at"
        const val KEY_RECONNECT_REQUIRED = "reconnect_required"
    }
}
