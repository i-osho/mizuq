package com.mizuq.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mizuq.app.ui.components.BentoTile
import com.mizuq.app.ui.components.MizuqIcons
import com.mizuq.app.ui.theme.LocalMizuqLedgerColors
import com.mizuq.app.ui.theme.LocalWaterRippleTrigger
import com.mizuq.app.ui.theme.MizuqInnerShape
import com.mizuq.app.ui.theme.MizuqSpacing
import com.mizuq.app.ui.theme.MizuqThemeMode
import com.mizuq.app.ui.theme.mizuqSwitchColors

/** Inset grouped Bento Settings with mini visual theme preview cards and uniform 58dp single-line rows. */
@Composable
fun SettingsScreen(
    onOpenCategories: () -> Unit,
    onOpenSmsSettings: () -> Unit,
    onOpenGmailAddon: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenAbout: () -> Unit,
    onAllDataDeleted: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val rippleTrigger = LocalWaterRippleTrigger.current
    var showBatteryGuide by remember { mutableStateOf(false) }
    var showDeleteAll by remember { mutableStateOf(false) }

    SettingsListContent(
        state = state,
        onSelectThemeWithOrigin = { mode, origin ->
            if (mode != state.themeMode) rippleTrigger(origin) { viewModel.setThemeMode(mode) }
        },
        onToggleAdvancedStats = viewModel::setAdvancedStatsEnabled,
        onToggleAppLock = viewModel::setAppLockEnabled,
        onToggleFlagSecure = viewModel::setFlagSecureEnabled,
        onOpenCategories = onOpenCategories,
        onOpenSmsSettings = onOpenSmsSettings,
        onOpenGmailAddon = onOpenGmailAddon,
        onOpenBackup = onOpenBackup,
        onOpenBatteryGuide = { showBatteryGuide = true },
        onOpenDeleteAll = { showDeleteAll = true },
        onOpenAbout = onOpenAbout,
    )

    if (showBatteryGuide) {
        BatteryGuideDialog(context = context, onDismiss = { showBatteryGuide = false })
    }
    if (showDeleteAll) {
        DeleteAllDataDialog(
            onDismiss = { showDeleteAll = false },
            onConfirmDelete = {
                showDeleteAll = false
                viewModel.deleteAllData(onAllDataDeleted)
            },
        )
    }
}

@Composable
private fun SettingsListContent(
    state: SettingsUiState,
    onSelectThemeWithOrigin: (MizuqThemeMode, Offset) -> Unit,
    onToggleAdvancedStats: (Boolean) -> Unit,
    onToggleAppLock: (Boolean) -> Unit,
    onToggleFlagSecure: (Boolean) -> Unit,
    onOpenCategories: () -> Unit,
    onOpenSmsSettings: () -> Unit,
    onOpenGmailAddon: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenBatteryGuide: () -> Unit,
    onOpenDeleteAll: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = MizuqSpacing.gutter,
                end = MizuqSpacing.gutter,
                top = MizuqSpacing.sm,
                bottom = MizuqSpacing.bottomClearance + navBottom,
            ),
        verticalArrangement = Arrangement.spacedBy(MizuqSpacing.md),
    ) {
        state.statusMessage?.let { msg ->
            item {
                Text(
                    msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalMizuqLedgerColors.current.income,
                )
            }
        }
        state.errorMessage?.let { err ->
            item { Text(err, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        }
        item {
            ThemePreviewCard(selected = state.themeMode, onSelectWithOrigin = onSelectThemeWithOrigin)
        }
        item {
            SettingsGroupContainer("LEDGER") {
                SettingsNavRow("Categories", onOpenCategories)
                SettingsDivider()
                SettingsToggleRow("Advanced statistics", state.advancedStatsEnabled, onToggleAdvancedStats)
                SettingsDivider()
                SettingsNavRow("SMS capture & allowlist", onOpenSmsSettings)
                SettingsDivider()
                SettingsNavRow("Gmail addon", onOpenGmailAddon)
                SettingsDivider()
                SettingsNavRow("Backup & restore", onOpenBackup)
            }
        }
        item {
            SettingsGroupContainer("PRIVACY") {
                SettingsToggleRow("App lock", state.appLockEnabled, onToggleAppLock)
                SettingsDivider()
                SettingsToggleRow("Block screenshots", state.flagSecureEnabled, onToggleFlagSecure)
            }
        }
        item {
            SettingsGroupContainer("MORE") {
                SettingsNavRow("Battery optimization guide", onOpenBatteryGuide)
                SettingsDivider()
                SettingsNavRow("About mizuq", onOpenAbout)
            }
        }
        item { DeleteAllDataTile(onClick = onOpenDeleteAll) }
    }
}

@Composable
private fun DeleteAllDataTile(onClick: () -> Unit) {
    BentoTile(
        modifier = Modifier.fillMaxWidth(),
        containerColor = LocalMizuqLedgerColors.current.expense.copy(alpha = 0.12f),
        onClick = onClick,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(MizuqSpacing.rowHeight),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Delete all data",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = LocalMizuqLedgerColors.current.expense,
            )
        }
    }
}

@Composable
private fun ThemePreviewCard(
    selected: MizuqThemeMode,
    onSelectWithOrigin: (MizuqThemeMode, Offset) -> Unit,
) {
    BentoTile(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(MizuqSpacing.lg), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "APPEARANCE",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MizuqThemeMode.entries.forEach { mode ->
                    ThemeMiniPreview(
                        mode = mode,
                        selected = mode == selected,
                        onSelectWithOrigin = onSelectWithOrigin,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeMiniPreview(
    mode: MizuqThemeMode,
    selected: Boolean,
    onSelectWithOrigin: (MizuqThemeMode, Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    var centerInRoot by remember { mutableStateOf(Offset.Zero) }
    val ringColor = if (selected) LocalMizuqLedgerColors.current.accent else MaterialTheme.colorScheme.outline
    Column(
        modifier =
            modifier
                .onGloballyPositioned { coords -> centerInRoot = coords.boundsInRoot().center }
                .clip(MizuqInnerShape)
                .clickable { onSelectWithOrigin(mode, centerInRoot) }
                .padding(bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(MizuqInnerShape)
                    .border(if (selected) 2.dp else 1.dp, ringColor, MizuqInnerShape),
        ) {
            when (mode) {
                MizuqThemeMode.SYSTEM -> {
                    Row(modifier = Modifier.fillMaxSize()) {
                        MiniPhoneSwatch(Color(0xFF000000), Color(0xFF13161B), Color(0xFF2DD4A0), Modifier.weight(1f))
                        MiniPhoneSwatch(Color(0xFFF5EFE0), Color(0xFFEBE3CC), Color(0xFFB3263A), Modifier.weight(1f))
                    }
                }

                MizuqThemeMode.LIGHT -> {
                    MiniPhoneSwatch(Color(0xFFF5EFE0), Color(0xFFEBE3CC), Color(0xFF0F6A4A), Modifier.fillMaxSize())
                }

                MizuqThemeMode.DARK -> {
                    MiniPhoneSwatch(Color(0xFF000000), Color(0xFF13161B), Color(0xFF2DD4A0), Modifier.fillMaxSize())
                }
            }
        }
        Text(
            text = mode.label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MiniPhoneSwatch(
    bg: Color,
    card: Color,
    dot: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxHeight().background(bg).padding(8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(dot))
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(card)
                    .padding(5.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(0.7f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(dot.copy(alpha = 0.85f)),
            )
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(0.45f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(dot.copy(alpha = 0.35f)),
            )
        }
    }
}

@Composable
private fun SettingsGroupContainer(
    header: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = header,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, top = 4.dp),
        )
        BentoTile(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = LocalMizuqLedgerColors.current.hairline,
    )
}

@Composable
private fun SettingsToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(MizuqSpacing.rowHeight)
                .clickable { onCheckedChange(!checked) }
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(MizuqSpacing.md))
        Switch(checked = checked, onCheckedChange = onCheckedChange, colors = mizuqSwitchColors())
    }
}

@Composable
private fun SettingsNavRow(
    title: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(MizuqSpacing.rowHeight)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = MizuqIcons.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}
