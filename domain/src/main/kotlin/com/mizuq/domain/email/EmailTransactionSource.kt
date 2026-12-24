/*
 * Abstraction for the optional read-only Gmail source (bound to a no-op in `standard` flavor
 * and implemented in `:gmail` for the `gmail` flavor in Step 20).
 */
package com.mizuq.domain.email

/** Status snapshot of the optional email transaction source. */
public sealed interface EmailSourceState {
    /** Feature is unavailable in this build flavor (e.g. `standard`). */
    public data object Unavailable : EmailSourceState

    /** Optional companion Gmail addon APK is not installed. */
    public data object NotInstalled : EmailSourceState

    /** Installed companion addon APK signature does not match the main app. */
    public data object SignatureMismatch : EmailSourceState

    /** Available, not connected or disabled by the user. */
    public data object Disconnected : EmailSourceState

    /** Connected and ready to sync read-only from allowlisted senders. */
    public data class Connected(
        public val lastSyncAtEpochMillis: Long?,
    ) : EmailSourceState

    /** Authorization expired or revoked; user must reconnect. */
    public data object ReconnectRequired : EmailSourceState
}

/** Result summary of a single email sync invocation. */
public data class EmailSyncSummary(
    public val scannedCount: Int,
    public val importedCount: Int,
    public val mergedCount: Int,
    public val skippedCount: Int,
)

/**
 * Secondary transaction source contract declared in `:domain`.
 */
public interface EmailTransactionSource {
    public suspend fun state(): EmailSourceState

    public suspend fun syncNow(): Result<EmailSyncSummary>

    public suspend fun disconnect(removeImportedTransactions: Boolean)
}
