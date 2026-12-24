package com.mizuq.app.ui.backup

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mizuq.domain.backup.BackupCodec
import com.mizuq.domain.backup.BackupException
import com.mizuq.domain.backup.BackupPreview
import com.mizuq.domain.backup.BackupRepository
import com.mizuq.domain.backup.CsvExporter
import com.mizuq.domain.backup.RestoreMode
import com.mizuq.domain.model.MetaKeys
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.repository.AccountRepository
import com.mizuq.domain.repository.CategoryRepository
import com.mizuq.domain.repository.MetaRepository
import com.mizuq.domain.repository.SettingsRepository
import com.mizuq.domain.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject

data class BackupUiState(
    val lastBackupAtMillis: Long? = null,
    val reminderDays: Int = 15,
    val includePending: Boolean = false,
    val isWorking: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val pendingRestoreBytes: ByteArray? = null,
    val restorePreview: BackupPreview? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BackupUiState) return false
        return lastBackupAtMillis == other.lastBackupAtMillis &&
            reminderDays == other.reminderDays &&
            includePending == other.includePending &&
            isWorking == other.isWorking &&
            statusMessage == other.statusMessage &&
            errorMessage == other.errorMessage &&
            pendingRestoreBytes.contentEquals(other.pendingRestoreBytes) &&
            restorePreview == other.restorePreview
    }

    override fun hashCode(): Int {
        var result = lastBackupAtMillis?.hashCode() ?: 0
        result = 31 * result + reminderDays
        result = 31 * result + includePending.hashCode()
        result = 31 * result + isWorking.hashCode()
        result = 31 * result + (statusMessage?.hashCode() ?: 0)
        result = 31 * result + (errorMessage?.hashCode() ?: 0)
        result = 31 * result + (pendingRestoreBytes?.contentHashCode() ?: 0)
        result = 31 * result + (restorePreview?.hashCode() ?: 0)
        return result
    }
}

@HiltViewModel
class BackupViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val backupRepository: BackupRepository,
        private val backupCodec: BackupCodec,
        private val accountRepository: AccountRepository,
        private val categoryRepository: CategoryRepository,
        private val transactionRepository: TransactionRepository,
        private val metaRepository: MetaRepository,
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(BackupUiState())
        val state: StateFlow<BackupUiState> = mutableState.asStateFlow()

        init {
            viewModelScope.launch(Dispatchers.IO) {
                val lastBackup = metaRepository.getValue(MetaKeys.LAST_BACKUP_AT)?.toLongOrNull()
                val reminder =
                    settingsRepository
                        .getString(SettingsKeys.BACKUP_REMINDER_DAYS)
                        ?.toIntOrNull() ?: DEFAULT_REMINDER_DAYS
                mutableState.update { it.copy(lastBackupAtMillis = lastBackup, reminderDays = reminder) }
            }
        }

        fun setIncludePending(include: Boolean) {
            mutableState.update { it.copy(includePending = include) }
        }

        fun setReminderDays(days: Int) {
            mutableState.update { it.copy(reminderDays = days) }
            viewModelScope.launch(Dispatchers.IO) {
                settingsRepository.setString(SettingsKeys.BACKUP_REMINDER_DAYS, days.toString())
            }
        }

        fun clearMessages() {
            mutableState.update { it.copy(statusMessage = null, errorMessage = null) }
        }

        fun createBackupToUri(
            uri: Uri,
            passphrase: CharArray,
            onComplete: () -> Unit,
        ) {
            mutableState.update { it.copy(isWorking = true, statusMessage = null, errorMessage = null) }
            val includePending = mutableState.value.includePending
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val now = System.currentTimeMillis()
                    val snapshot =
                        backupRepository.exportSnapshot(
                            includePending = includePending,
                            exportedAtEpochMillis = now,
                        )
                    val encoded = backupCodec.encode(snapshot, passphrase)
                    val stream =
                        context.contentResolver.openOutputStream(uri)
                            ?: throw IllegalStateException("Could not open output stream.")
                    stream.use { it.write(encoded) }
                    metaRepository.setValue(MetaKeys.LAST_BACKUP_AT, now.toString())
                    mutableState.update {
                        it.copy(
                            isWorking = false,
                            lastBackupAtMillis = now,
                            statusMessage = "Encrypted backup saved (${encoded.size / 1024} KiB).",
                        )
                    }
                    onComplete()
                } catch (e: BackupException.WeakPassphrase) {
                    mutableState.update { it.copy(isWorking = false, errorMessage = e.message) }
                } catch (_: Exception) {
                    mutableState.update { it.copy(isWorking = false, errorMessage = "Could not save backup file.") }
                } finally {
                    passphrase.fill('\u0000')
                }
            }
        }

        fun stageRestoreFile(uri: Uri) {
            mutableState.update {
                it.copy(
                    isWorking = true,
                    statusMessage = null,
                    errorMessage = null,
                    restorePreview = null,
                )
            }
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val bytes =
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("Could not open backup file.")
                    mutableState.update {
                        it.copy(
                            isWorking = false,
                            pendingRestoreBytes = bytes,
                        )
                    }
                } catch (_: Exception) {
                    mutableState.update { it.copy(isWorking = false, errorMessage = "Could not read selected file.") }
                }
            }
        }

        fun decryptRestorePreview(
            passphrase: CharArray,
            onComplete: () -> Unit,
        ) {
            val bytes = mutableState.value.pendingRestoreBytes ?: return
            mutableState.update { it.copy(isWorking = true, errorMessage = null, statusMessage = null) }
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val preview = backupCodec.decodeAndPreview(bytes, passphrase)
                    mutableState.update {
                        it.copy(
                            isWorking = false,
                            restorePreview = preview,
                            pendingRestoreBytes = null,
                        )
                    }
                    onComplete()
                } catch (e: BackupException.UnsupportedNewerVersion) {
                    mutableState.update { it.copy(isWorking = false, errorMessage = e.message) }
                } catch (_: BackupException.InvalidBackup) {
                    mutableState.update {
                        it.copy(
                            isWorking = false,
                            errorMessage = "Incorrect passphrase or damaged backup file.",
                        )
                    }
                } catch (_: Exception) {
                    mutableState.update {
                        it.copy(
                            isWorking = false,
                            errorMessage = "Incorrect passphrase or damaged backup file.",
                        )
                    }
                } finally {
                    passphrase.fill('\u0000')
                }
            }
        }

        fun applyRestore(mode: RestoreMode) {
            val preview = mutableState.value.restorePreview ?: return
            mutableState.update { it.copy(isWorking = true, errorMessage = null, statusMessage = null) }
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    backupRepository.restoreSnapshot(preview.snapshot, mode)
                    val verb = if (mode == RestoreMode.REPLACE) "Restored (replaced)" else "Merged"
                    mutableState.update {
                        it.copy(
                            isWorking = false,
                            restorePreview = null,
                            statusMessage =
                                "$verb ${preview.accountCount} account(s) " +
                                    "and ${preview.transactionCount} txn(s).",
                        )
                    }
                } catch (_: Exception) {
                    mutableState.update {
                        it.copy(
                            isWorking = false,
                            errorMessage = "Restore failed. Existing ledger data was left untouched.",
                        )
                    }
                }
            }
        }

        fun cancelRestore() {
            mutableState.update { it.copy(pendingRestoreBytes = null, restorePreview = null, errorMessage = null) }
        }

        fun exportCsvToUri(uri: Uri) {
            mutableState.update { it.copy(isWorking = true, statusMessage = null, errorMessage = null) }
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val accounts =
                        accountRepository.observeAccounts(includeArchived = true).first().associateBy { it.id.value }
                    val categories =
                        categoryRepository.observeCategories(includeArchived = true).first().associateBy { it.id }
                    val txns = transactionRepository.observeTransactions(limit = Int.MAX_VALUE).first()
                    val csv = CsvExporter.export(txns, accounts, categories, ZoneId.systemDefault())
                    val stream =
                        context.contentResolver.openOutputStream(uri)
                            ?: throw IllegalStateException("Could not open CSV output stream.")
                    stream.bufferedWriter(Charsets.UTF_8).use { it.write(csv) }
                    mutableState.update {
                        it.copy(isWorking = false, statusMessage = "Exported ${txns.size} transaction(s) to CSV.")
                    }
                } catch (_: Exception) {
                    mutableState.update { it.copy(isWorking = false, errorMessage = "Could not export CSV file.") }
                }
            }
        }

        companion object {
            const val DEFAULT_REMINDER_DAYS: Int = 15
        }
    }
