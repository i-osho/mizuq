package com.mizuq.app.ui.inbox

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mizuq.domain.categorizer.Categorizer
import com.mizuq.domain.merchant.MerchantNormalizer
import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.PendingTransaction
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxId
import com.mizuq.domain.repository.AccountRepository
import com.mizuq.domain.repository.CategoryRepository
import com.mizuq.domain.repository.IngestResult
import com.mizuq.domain.repository.PendingLinkRequest
import com.mizuq.domain.repository.PendingTransactionRepository
import com.mizuq.sms.SmsInboxImporter
import com.mizuq.sms.SmsPermissionHelper
import com.mizuq.sms.SmsRuntimeProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Pending inbox transactions grouped by `(bank, accountTail)` for one-tap bulk linking. */
data class PendingBankGroup(
    val key: String,
    val bank: String?,
    val accountTail: String?,
    val items: List<PendingTransaction>,
    val totalAmountPaise: Long,
)

data class InboxUiState(
    val pendingItems: List<PendingTransaction> = emptyList(),
    val groups: List<PendingBankGroup> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val hasSmsPermission: Boolean = false,
    val isScanning: Boolean = false,
    val statusMessage: String? = null,
)

@HiltViewModel
class InboxViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val pendingRepository: PendingTransactionRepository,
        private val accountRepository: AccountRepository,
        private val categoryRepository: CategoryRepository,
        private val normalizer: MerchantNormalizer,
        private val categorizer: Categorizer,
    ) : ViewModel() {
        private val mutableState =
            MutableStateFlow(InboxUiState(hasSmsPermission = SmsPermissionHelper.hasReadSmsPermission(context)))
        val state: StateFlow<InboxUiState> = mutableState.asStateFlow()

        init {
            viewModelScope.launch(Dispatchers.IO) {
                combine(
                    pendingRepository.observePending(),
                    accountRepository.observeAccounts(includeArchived = false),
                ) { pending, accounts -> pending to accounts }.collect { (pending, accounts) ->
                    mutableState.update {
                        it.copy(
                            pendingItems = pending,
                            groups = buildGroups(pending),
                            accounts = accounts,
                            hasSmsPermission = SmsPermissionHelper.hasReadSmsPermission(context),
                        )
                    }
                }
            }
        }

        fun refreshPermissionState() {
            mutableState.update { it.copy(hasSmsPermission = SmsPermissionHelper.hasReadSmsPermission(context)) }
        }

        fun scanNow() {
            val provider = context.applicationContext as? SmsRuntimeProvider ?: return
            if (!SmsPermissionHelper.hasReadSmsPermission(context)) {
                mutableState.update { it.copy(hasSmsPermission = false) }
                return
            }
            mutableState.update { it.copy(isScanning = true, statusMessage = null) }
            viewModelScope.launch(Dispatchers.IO) {
                val summary =
                    SmsInboxImporter(context.applicationContext, provider.provideSmsRuntime())
                        .scanInbox(fullImport = false)
                val msg =
                    "Scanned ${summary.scanned} · +${summary.inserted} linked · ${summary.pending} pending"
                mutableState.update {
                    it.copy(isScanning = false, statusMessage = msg, hasSmsPermission = true)
                }
            }
        }

        fun linkPending(
            pending: PendingTransaction,
            accountId: AccountId,
            alwaysLink: Boolean,
            onEditAfterLink: ((Transaction) -> Unit)? = null,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                val overrides = categoryRepository.getAllOverrides().associate { it.merchant to it.categoryId }
                val normalized = normalizer.normalize(pending.merchantRaw)
                val cat = categorizer.categorize(normalized, pending.merchantRaw, overrides).categoryId
                val result =
                    pendingRepository.linkToAccount(
                        pendingId = pending.id,
                        accountId = accountId,
                        normalizedMerchant = normalized,
                        categoryId = cat,
                        alwaysLinkBankTail = alwaysLink,
                        nowEpochMillis = System.currentTimeMillis(),
                    )
                val linkedTx =
                    when (result) {
                        is IngestResult.Inserted -> result.transaction
                        is IngestResult.Merged -> result.transaction
                        is IngestResult.FlaggedPossibleDuplicate -> result.transaction
                        else -> null
                    }
                if (linkedTx != null && onEditAfterLink != null) {
                    viewModelScope.launch(Dispatchers.Main) { onEditAfterLink(linkedTx) }
                }
            }
        }

        fun linkGroup(
            group: PendingBankGroup,
            accountId: AccountId,
            alwaysLink: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                val overrides = categoryRepository.getAllOverrides().associate { it.merchant to it.categoryId }
                val requests =
                    group.items.map { item ->
                        val normalized = normalizer.normalize(item.merchantRaw)
                        val cat = categorizer.categorize(normalized, item.merchantRaw, overrides).categoryId
                        PendingLinkRequest(item.id, normalized, cat)
                    }
                val count =
                    pendingRepository.linkBatchToAccount(
                        items = requests,
                        accountId = accountId,
                        alwaysLinkBankTail = alwaysLink,
                        nowEpochMillis = System.currentTimeMillis(),
                    )
                mutableState.update { it.copy(statusMessage = "Linked $count transaction(s).") }
            }
        }

        fun dismissPending(pendingId: TxId) {
            viewModelScope.launch(Dispatchers.IO) {
                pendingRepository.dismissPending(pendingId, System.currentTimeMillis())
            }
        }

        private fun buildGroups(items: List<PendingTransaction>): List<PendingBankGroup> =
            items
                .groupBy { item -> "${item.bank ?: "unknown"}::${item.accountTail ?: ""}" }
                .entries
                .map { (key, list) ->
                    PendingBankGroup(
                        key = key,
                        bank = list.first().bank,
                        accountTail = list.first().accountTail,
                        items = list,
                        totalAmountPaise = list.sumOf { it.amountPaise },
                    )
                }.sortedBy { it.key }
    }
