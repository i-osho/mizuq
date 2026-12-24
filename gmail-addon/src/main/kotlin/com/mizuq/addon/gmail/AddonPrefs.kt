package com.mizuq.addon.gmail

import android.content.Context

/** Stores strictly non-sensitive sync metadata (zero tokens, zero emails, zero sender addresses). */
class AddonPrefs(
    context: Context,
) {
    private val prefs = context.getSharedPreferences(GmailConstants.PREFS_NAME, Context.MODE_PRIVATE)

    var connected: Boolean
        get() = prefs.getBoolean(GmailConstants.PREF_CONNECTED, false)
        set(value) = prefs.edit().putBoolean(GmailConstants.PREF_CONNECTED, value).apply()

    var lastSyncAtEpochMillis: Long
        get() = prefs.getLong(GmailConstants.PREF_LAST_SYNC_AT, 0L)
        set(value) = prefs.edit().putLong(GmailConstants.PREF_LAST_SYNC_AT, value).apply()

    var checkpointEpochSeconds: Long?
        get() = prefs.getLong(GmailConstants.PREF_CHECKPOINT_SEC, 0L).takeIf { it > 0L }
        set(value) = prefs.edit().putLong(GmailConstants.PREF_CHECKPOINT_SEC, value ?: 0L).apply()

    var reconnectRequired: Boolean
        get() = prefs.getBoolean(GmailConstants.PREF_RECONNECT_REQUIRED, false)
        set(value) = prefs.edit().putBoolean(GmailConstants.PREF_RECONNECT_REQUIRED, value).apply()

    fun clearAll() {
        prefs.edit().clear().apply()
    }
}
