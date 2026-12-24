package com.mizuq.app.ui.onboarding

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mizuq.app.ui.accounts.CreditCardCycleSection
import com.mizuq.app.ui.components.MizuqSignMark
import com.mizuq.app.ui.components.accountKindLabel
import com.mizuq.domain.ledger.AccountDraft
import com.mizuq.domain.ledger.AccountValidationError
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.money.Money
import com.mizuq.sms.SmsPermissionHelper
import kotlinx.coroutines.launch
import java.util.Locale

private data class IntroSlide(
    val title: String,
    val subtitle: String,
    val detail: String,
)

private val introSlides =
    listOf(
        IntroSlide(
            title = "mizuq",
            subtitle = "Private, offline finance for India.",
            detail = "Encrypted on your device. No cloud, no account, no network.",
        ),
        IntroSlide(
            title = "accounts & quick entry",
            subtitle = "Multi-account ledger in exact INR.",
            detail = "Track banks, cash, wallets, and cards with transfers and instant manual entry.",
        ),
        IntroSlide(
            title = "sms capture",
            subtitle = "Allowlisted bank & UPI alerts only.",
            detail = "Parsed in memory. Raw SMS text is never saved or logged.",
        ),
        IntroSlide(
            title = "stats & encrypted backups",
            subtitle = "Local insights and safe migration.",
            detail = "Basic stats plus opt-in advanced charts and Argon2id .mizuqbak backups.",
        ),
    )

@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(24.dp),
        ) {
            when (state.step) {
                OnboardingStep.PRIVACY -> {
                    IntroSlidesStep(onContinue = viewModel::nextFromPrivacy)
                }

                OnboardingStep.FIRST_ACCOUNT -> {
                    FirstAccountStep(
                        state = state,
                        onUpdateDraft = viewModel::updateDraft,
                        onCreate = viewModel::createFirstAccount,
                        onSkip = viewModel::skipAccountForNow,
                    )
                }

                OnboardingStep.SMS_READY -> {
                    SmsReadyStep(onFinish = { viewModel.finishOnboarding(onFinished) })
                }
            }
        }
    }
}

@Composable
private fun IntroSlidesStep(onContinue: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { introSlides.size })
    val scope = rememberCoroutineScope()
    val isLastPage = pagerState.currentPage == introSlides.lastIndex

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) { page ->
            val slide = introSlides[page]
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
            ) {
                if (page == 0) {
                    MizuqSignMark(modifier = Modifier.size(72.dp))
                    Spacer(modifier = Modifier.height(18.dp))
                }
                Text(text = slide.title, style = MaterialTheme.typography.displaySmall)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = slide.subtitle,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = slide.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SlideDots(count = introSlides.size, current = pagerState.currentPage)
            Button(
                onClick = {
                    if (isLastPage) {
                        onContinue()
                    } else {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(if (isLastPage) "Get started" else "Next")
            }
            TextButton(onClick = onContinue, modifier = Modifier.fillMaxWidth()) {
                Text("Skip intro")
            }
        }
    }
}

@Composable
private fun SlideDots(
    count: Int,
    current: Int,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { idx ->
            val active = idx == current
            Box(
                modifier =
                    Modifier
                        .size(width = if (active) 20.dp else 8.dp, height = 8.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                        ),
            )
        }
    }
}

@Composable
private fun FirstAccountStep(
    state: OnboardingUiState,
    onUpdateDraft: ((AccountDraft) -> AccountDraft) -> Unit,
    onCreate: () -> Unit,
    onSkip: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = "Create your first account", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "Add a bank account, cash wallet, or card to track balances accurately.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = state.draft.name,
            onValueChange = { text -> onUpdateDraft { it.copy(name = text) } },
            label = { Text("Account name") },
            placeholder = { Text("e.g. HDFC Main, Cash") },
            isError = AccountValidationError.BlankName in state.validation.errors && state.draft.name.isNotEmpty(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AccountKind.entries.forEach { kind ->
                FilterChip(
                    selected = state.draft.kind == kind,
                    onClick = { onUpdateDraft { it.copy(kind = kind) } },
                    label = { Text(accountKindLabel(kind)) },
                )
            }
        }
        if (state.draft.kind == AccountKind.CREDIT_CARD) {
            CreditCardCycleSection(draft = state.draft, onUpdateDraft = onUpdateDraft)
        }
        OutlinedTextField(
            value = state.draft.openingBalanceInput,
            onValueChange = { text -> onUpdateDraft { it.copy(openingBalanceInput = text) } },
            label = {
                Text(
                    if (state.draft.kind == AccountKind.CREDIT_CARD) {
                        "Opening balance (INR, negative ok for card)"
                    } else {
                        "Opening balance (INR, optional)"
                    },
                )
            },
            prefix = { Text("${Money.INR_SYMBOL} ") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            isError = AccountValidationError.InvalidOpeningBalance in state.validation.errors,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.draft.kind == AccountKind.BANK ||
            state.draft.kind == AccountKind.CARD ||
            state.draft.kind == AccountKind.CREDIT_CARD
        ) {
            BankAndTailInputs(state = state, onUpdateDraft = onUpdateDraft)
        }
        Spacer(modifier = Modifier.weight(1f))
        Button(
            onClick = onCreate,
            enabled = state.draft.name.isNotBlank() && !state.isSaving,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text("Create account")
        }
        TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
            Text("Skip for now")
        }
    }
}

@Composable
private fun BankAndTailInputs(
    state: OnboardingUiState,
    onUpdateDraft: ((AccountDraft) -> AccountDraft) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Bank rule link (optional, for automatic SMS matching)",
            style = MaterialTheme.typography.labelLarge,
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.draft.bank == null,
                onClick = { onUpdateDraft { it.copy(bank = null) } },
                label = { Text("None") },
            )
            state.availableBanks.forEach { bank ->
                FilterChip(
                    selected = state.draft.bank == bank,
                    onClick = { onUpdateDraft { it.copy(bank = bank) } },
                    label = { Text(bank.uppercase(Locale.ROOT)) },
                )
            }
        }
        OutlinedTextField(
            value = state.draft.accountTailInput,
            onValueChange = { text -> onUpdateDraft { it.copy(accountTailInput = text.take(4)) } },
            label = { Text("Last 4 digits (optional)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = AccountValidationError.InvalidAccountTail in state.validation.errors,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SmsReadyStep(onFinish: () -> Unit) {
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            onFinish()
        }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(text = "Automatic SMS capture", style = MaterialTheme.typography.headlineSmall)
            Text(
                text =
                    "Allow mizuq to read bank & UPI alert SMS. Only allowlisted headers are processed; " +
                        "raw text is never saved.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Personal messages are skipped. Manual entry always works offline.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { permissionLauncher.launch(SmsPermissionHelper.REQUIRED_PERMISSIONS) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text("Enable SMS capture")
            }
            TextButton(onClick = onFinish, modifier = Modifier.fillMaxWidth()) {
                Text("Not now (use manual entry)")
            }
        }
    }
}
