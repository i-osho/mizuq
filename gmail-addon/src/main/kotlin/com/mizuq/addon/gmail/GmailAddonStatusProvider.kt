package com.mizuq.addon.gmail

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle

/**
 * Signature-protected IPC endpoint letting `com.mizuq.app` query addon status (boolean connected,
 * last sync timestamp) and trigger disconnect without touching network or tokens.
 */
class GmailAddonStatusProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(
        method: String,
        arg: String?,
        extras: Bundle?,
    ): Bundle {
        val ctx = context ?: return Bundle()
        if (!isAuthorizedMainApp(ctx.packageManager, ctx.packageName)) return Bundle()
        val prefs = AddonPrefs(ctx.applicationContext)
        return when (method) {
            GmailConstants.METHOD_STATUS -> {
                Bundle().apply {
                    putBoolean(GmailConstants.KEY_CONNECTED, prefs.connected)
                    putLong(GmailConstants.KEY_LAST_SYNC_AT, prefs.lastSyncAtEpochMillis)
                    putBoolean(GmailConstants.KEY_RECONNECT_REQUIRED, prefs.reconnectRequired)
                }
            }

            GmailConstants.METHOD_DISCONNECT -> {
                prefs.clearAll()
                Bundle().apply { putBoolean(GmailConstants.KEY_CONNECTED, false) }
            }

            else -> {
                Bundle()
            }
        }
    }

    private fun isAuthorizedMainApp(
        pm: PackageManager,
        selfPackage: String,
    ): Boolean {
        val callingUid = Binder.getCallingUid()
        if (callingUid == android.os.Process.myUid()) return true
        val packages = pm.getPackagesForUid(callingUid) ?: return false
        return packages.any { pkg ->
            pkg == GmailConstants.MAIN_APP_PACKAGE &&
                pm.checkSignatures(selfPackage, pkg) == PackageManager.SIGNATURE_MATCH
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}
