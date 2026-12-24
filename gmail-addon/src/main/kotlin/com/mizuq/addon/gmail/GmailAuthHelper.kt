package com.mizuq.addon.gmail

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Result of extracting an OAuth access token from an authorization resolution Intent. */
sealed interface AuthTokenOutcome {
    data class Success(
        val accessToken: String,
    ) : AuthTokenOutcome

    data class Failure(
        val message: String,
    ) : AuthTokenOutcome
}

/**
 * Thin wrapper around Google Identity Services `AuthorizationClient`.
 * Requests ONLY `gmail.readonly` and never persists access or refresh tokens to disk.
 */
object GmailAuthHelper {
    fun buildReadOnlyRequest(): AuthorizationRequest =
        AuthorizationRequest
            .builder()
            .setRequestedScopes(listOf(Scope(GmailConstants.GMAIL_SCOPE_READONLY)))
            .build()

    suspend fun authorize(activity: Activity): AuthorizationResult =
        suspendCancellableCoroutine { cont ->
            Identity
                .getAuthorizationClient(activity)
                .authorize(buildReadOnlyRequest())
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }.addOnFailureListener { error ->
                    if (cont.isActive) cont.resumeWithException(error)
                }
        }

    fun extractTokenOutcome(
        activity: Activity,
        data: Intent?,
    ): AuthTokenOutcome {
        if (data == null) return AuthTokenOutcome.Failure("Authorization cancelled (no result data).")
        return runCatching {
            val result =
                Identity
                    .getAuthorizationClient(activity)
                    .getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (token.isNullOrBlank()) {
                AuthTokenOutcome.Failure(
                    "Google returned no token. Ensure Android OAuth client for ${activity.packageName} " +
                        "matches this APK's SHA-1 and gmail.readonly is enabled.",
                )
            } else {
                AuthTokenOutcome.Success(token)
            }
        }.getOrElse { err ->
            val detail =
                if (err is ApiException) {
                    "Google Play Services error ${err.statusCode}: ${friendlyStatusHint(err.statusCode)}"
                } else {
                    "Authorization error: ${err::class.java.simpleName}"
                }
            AuthTokenOutcome.Failure(detail)
        }
    }

    /** Formats this APK's public signing certificate SHA-1 for OAuth client setup (not a secret). */
    fun signingSha1Hex(activity: Activity): String? =
        runCatching {
            val certBytes = readFirstSignerBytes(activity) ?: return null
            MessageDigest
                .getInstance("SHA-1")
                .digest(certBytes)
                .joinToString(":") { "%02X".format(it) }
        }.getOrNull()

    private fun readFirstSignerBytes(activity: Activity): ByteArray? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val pkgInfo =
                activity.packageManager.getPackageInfo(
                    activity.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES,
                )
            pkgInfo.signingInfo
                ?.apkContentsSigners
                ?.firstOrNull()
                ?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            val pkgInfo =
                activity.packageManager.getPackageInfo(
                    activity.packageName,
                    PackageManager.GET_SIGNATURES,
                )
            @Suppress("DEPRECATION")
            pkgInfo.signatures?.firstOrNull()?.toByteArray()
        }

    fun friendlyStatusHint(code: Int): String =
        when (code) {
            10 -> "DEVELOPER_ERROR — register package + SHA-1 as an Android OAuth client in Google Cloud."
            7 -> "NETWORK_ERROR — check internet connection."
            12500 -> "SIGN_IN_FAILED — check OAuth consent screen test users & Gmail API."
            12501 -> "Cancelled by user."
            else -> "check OAuth client configuration in Google Cloud Console."
        }
}
