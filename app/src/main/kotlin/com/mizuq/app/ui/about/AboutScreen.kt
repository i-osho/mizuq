package com.mizuq.app.ui.about

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mizuq.app.ui.components.MizuqSignMark

private const val REPO_URL = "https://github.com/i-osho/mizuq"
private const val RELEASES_URL = "https://github.com/i-osho/mizuq/releases/latest"
private const val ISSUES_URL = "https://github.com/i-osho/mizuq/issues"

/** About screen displaying version, repository links, offline update check, and privacy architecture. */
@Composable
fun AboutScreen(viewModel: AboutViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val versionName = remember(context) { readVersionName(context) }
    val gmailActive by viewModel.isGmailActive.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item { AboutHeader(versionName = versionName, gmailActive = gmailActive) }
        item {
            UpdatesCard(
                gmailActive = gmailActive,
                onCheckUpdates = { openExternalUrl(context, RELEASES_URL) },
                onOpenRepo = { openExternalUrl(context, REPO_URL) },
            )
        }
        item {
            AboutInfoCard(
                title = "Report an issue",
                subtitle = "Bugs, bank template requests, or feedback on GitHub Issues",
                onClick = { openExternalUrl(context, ISSUES_URL) },
            )
        }
        item {
            AboutInfoCard(
                title = "Security & encryption",
                subtitle = "SQLCipher database wrapped by Android Keystore · Argon2id + XChaCha20-Poly1305 backups",
                onClick = null,
            )
        }
        item {
            AboutInfoCard(
                title = "Privacy guarantee",
                subtitle =
                    "Zero cloud, zero accounts, zero analytics. Raw SMS text is never saved or logged. " +
                        "Android system backup is disabled.",
                onClick = null,
            )
        }
        item {
            AboutInfoCard(title = "License", subtitle = "Apache License 2.0", onClick = null)
        }
    }
}

@Composable
private fun AboutHeader(
    versionName: String,
    gmailActive: Boolean,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(vertical = 8.dp),
    ) {
        MizuqSignMark(modifier = Modifier.size(64.dp))
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = "mizuq", style = MaterialTheme.typography.headlineSmall)
        val modeLabel = if (gmailActive) "standard (gmail)" else "standard (offline)"
        Text(
            text = "version $versionName · $modeLabel",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "Fully local, privacy-first personal finance tracker for India.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun UpdatesCard(
    gmailActive: Boolean,
    onCheckUpdates: () -> Unit,
    onOpenRepo: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text = "Updates & source", style = MaterialTheme.typography.titleMedium)
            val body =
                if (gmailActive) {
                    "The core app declares no INTERNET permission; optional read-only Gmail sync runs " +
                        "through the separate addon. Checking for updates opens GitHub Releases in your browser."
                } else {
                    "This offline build declares no INTERNET permission. " +
                        "Checking for updates opens GitHub Releases in your browser."
                }
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onCheckUpdates, modifier = Modifier.fillMaxWidth()) {
                Text("Check for updates")
            }
            OutlinedButton(onClick = onOpenRepo, modifier = Modifier.fillMaxWidth()) {
                Text("Open GitHub repository")
            }
        }
    }
}

@Composable
private fun AboutInfoCard(
    title: String,
    subtitle: String,
    onClick: (() -> Unit)?,
) {
    Card(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun readVersionName(context: Context): String =
    runCatching {
        val pm = context.packageManager
        val info =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
        info.versionName ?: "0.1.0"
    }.getOrDefault("0.1.0")

private fun openExternalUrl(
    context: Context,
    url: String,
) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
