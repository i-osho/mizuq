package com.mizuq.app.ui.navigation

import android.util.Log
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mizuq.app.ui.about.AboutScreen
import com.mizuq.app.ui.accounts.AccountsScreen
import com.mizuq.app.ui.backup.BackupScreen
import com.mizuq.app.ui.categories.CategoriesScreen
import com.mizuq.app.ui.components.EntrySheet
import com.mizuq.app.ui.components.EntryUiEvent
import com.mizuq.app.ui.components.EntryViewModel
import com.mizuq.app.ui.components.MizuqIcons
import com.mizuq.app.ui.components.MizuqSignMark
import com.mizuq.app.ui.gmail.GmailAddonScreen
import com.mizuq.app.ui.home.HomeScreen
import com.mizuq.app.ui.inbox.InboxScreen
import com.mizuq.app.ui.inbox.InboxViewModel
import com.mizuq.app.ui.onboarding.OnboardingScreen
import com.mizuq.app.ui.settings.SettingsScreen
import com.mizuq.app.ui.sms.ReportUnparsedScreen
import com.mizuq.app.ui.sms.SmsSettingsScreen
import com.mizuq.app.ui.stats.StatsScreen
import com.mizuq.app.ui.transactions.TransactionsScreen
import com.mizuq.app.ui.transactions.TransactionsViewModel
import com.mizuq.domain.ledger.TransactionFilter
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.TxKind
import com.mizuq.sms.SmsInboxImporter
import com.mizuq.sms.SmsPermissionHelper
import com.mizuq.sms.SmsReconcileJobService
import com.mizuq.sms.SmsRuntimeProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Top-level destinations matching AGENTS.md Section 12 with lowercase centered headers. */
enum class MizuqRoute(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val showQuickAdd: Boolean = false,
) {
    HOME("home", "home", MizuqIcons.Home, showQuickAdd = true),
    ACCOUNTS("accounts", "accounts", MizuqIcons.Accounts, showQuickAdd = false),
    TRANSACTIONS("transactions", "transactions", MizuqIcons.Transactions, showQuickAdd = true),
    STATS("stats", "stats", MizuqIcons.Stats),
    SETTINGS("settings", "settings", MizuqIcons.Settings),
    INBOX("inbox", "inbox", MizuqIcons.Inbox),
    CATEGORIES("categories", "categories", MizuqIcons.Filter),
    SMS_SETTINGS("sms_settings", "sms capture", MizuqIcons.Inbox),
    REPORT_UNPARSED("report_unparsed", "report sample", MizuqIcons.Edit),
    GMAIL_ADDON("gmail_addon", "gmail addon", MizuqIcons.Inbox),
    BACKUP("backup", "backup", MizuqIcons.Accounts),
    ABOUT("about", "about", MizuqIcons.Info),
}

private const val MAIN_PAGER_ROUTE = "main"

private val bottomNavRoutes =
    listOf(
        MizuqRoute.HOME,
        MizuqRoute.ACCOUNTS,
        MizuqRoute.TRANSACTIONS,
        MizuqRoute.STATS,
        MizuqRoute.SETTINGS,
    )

private val subRoutes =
    setOf(
        MizuqRoute.INBOX,
        MizuqRoute.CATEGORIES,
        MizuqRoute.SMS_SETTINGS,
        MizuqRoute.REPORT_UNPARSED,
        MizuqRoute.GMAIL_ADDON,
        MizuqRoute.BACKUP,
        MizuqRoute.ABOUT,
    )

@Composable
fun MizuqApp(
    startupViewModel: AppStartupViewModel = hiltViewModel(),
    entryViewModel: EntryViewModel = hiltViewModel(),
) {
    val startupState by startupViewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(startupState.isLoading, startupState.needsOnboarding) {
        if (!startupState.isLoading && !startupState.needsOnboarding) {
            val appContext = context.applicationContext
            if (SmsPermissionHelper.hasReadSmsPermission(appContext)) {
                SmsReconcileJobService.schedulePeriodic(appContext)
                val provider = appContext as? SmsRuntimeProvider
                if (provider != null) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            SmsInboxImporter(appContext, provider.provideSmsRuntime()).scanInbox(fullImport = false)
                        }.onFailure { err ->
                            Log.w("MizuqSms", "launch_scan_err=${err::class.java.simpleName}")
                        }
                    }
                }
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        when {
            startupState.isLoading -> {
                StartupSplash()
            }

            startupState.needsOnboarding -> {
                OnboardingScreen(onFinished = startupViewModel::markOnboardingComplete)
            }

            else -> {
                MizuqMainShell(
                    entryViewModel = entryViewModel,
                    onAllDataDeleted = startupViewModel::resetToOnboarding,
                )
            }
        }
    }
}

@Composable
private fun StartupSplash() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        MizuqSignMark(modifier = Modifier.size(84.dp))
        Spacer(modifier = Modifier.height(28.dp))
        LinearProgressIndicator(
            modifier = Modifier.width(160.dp).height(4.dp).clip(CircleShape),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.outline,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MizuqMainShell(
    entryViewModel: EntryViewModel,
    onAllDataDeleted: () -> Unit,
) {
    val navController = rememberNavController()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { bottomNavRoutes.size })
    val scope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val navRoute = backStackEntry?.destination?.route
    val currentRoute by remember(navRoute) { derivedStateOf { resolveCurrentRoute(navRoute, pagerState) } }
    val entryState by entryViewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val txViewModel: TransactionsViewModel = hiltViewModel()
    val inboxViewModel: InboxViewModel = hiltViewModel()
    val inboxState by inboxViewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(entryViewModel) {
        entryViewModel.events.collect { event ->
            handleEntryEvent(event, snackbarHostState, entryViewModel::undoDelete)
        }
    }

    val jumpToTab: (MizuqRoute) -> Unit = { target ->
        val page = bottomNavRoutes.indexOf(target)
        if (page >= 0) {
            if (navController.currentDestination?.route != MAIN_PAGER_ROUTE) {
                navController.popBackStack(MAIN_PAGER_ROUTE, inclusive = false)
            }
            animateJumpToPage(scope, pagerState, page)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                MizuqTopBar(
                    currentRoute = currentRoute,
                    hasPendingInbox = inboxState.pendingItems.isNotEmpty(),
                    onBack = { navController.popBackStack() },
                    onOpenInbox = { navController.navigate(MizuqRoute.INBOX.route) },
                )
            },
        ) { innerPadding ->
            MizuqNavHost(
                navController = navController,
                pagerState = pagerState,
                jumpToTab = jumpToTab,
                txViewModel = txViewModel,
                inboxViewModel = inboxViewModel,
                entryViewModel = entryViewModel,
                onAllDataDeleted = onAllDataDeleted,
                modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding()),
            )
        }

        MainShellOverlays(
            currentRoute = currentRoute,
            snackbarHostState = snackbarHostState,
            onSelectTab = jumpToTab,
            onQuickAdd = { entryViewModel.openNew() },
        )
    }

    EntrySheet(
        state = entryState,
        onDismiss = entryViewModel::dismiss,
        onUpdateDraft = entryViewModel::updateDraft,
        onSave = entryViewModel::save,
        onRepeat = { entryState.editingTransaction?.let(entryViewModel::openRepeat) },
        onDelete = entryViewModel::deleteEditing,
    )
}

private fun resolveCurrentRoute(
    navRoute: String?,
    pagerState: PagerState,
): MizuqRoute =
    if (navRoute == null || navRoute == MAIN_PAGER_ROUTE) {
        bottomNavRoutes[pagerState.currentPage]
    } else {
        MizuqRoute.entries.firstOrNull { it.route == navRoute } ?: MizuqRoute.HOME
    }

private fun animateJumpToPage(
    scope: kotlinx.coroutines.CoroutineScope,
    pagerState: PagerState,
    page: Int,
) {
    scope.launch {
        val distance = kotlin.math.abs(page - pagerState.currentPage)
        pagerState.animateScrollToPage(
            page = page,
            animationSpec =
                tween(
                    durationMillis = if (distance <= 1) 240 else 280,
                    easing = FastOutSlowInEasing,
                ),
        )
    }
}

@Composable
private fun MainShellOverlays(
    currentRoute: MizuqRoute,
    snackbarHostState: SnackbarHostState,
    onSelectTab: (MizuqRoute) -> Unit,
    onQuickAdd: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        SnackbarHost(
            hostState = snackbarHostState,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 18.dp, end = 18.dp, bottom = 100.dp),
        )
        if (currentRoute.showQuickAdd) {
            QuickAddButton(
                onClick = onQuickAdd,
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 18.dp, bottom = 100.dp),
            )
        }
        if (currentRoute in bottomNavRoutes) {
            FloatingIconNavBar(
                currentRoute = currentRoute,
                onSelect = onSelectTab,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun QuickAddButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shape = RoundedCornerShape(18.dp),
    ) {
        Icon(MizuqIcons.Add, contentDescription = "Add transaction")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MizuqTopBar(
    currentRoute: MizuqRoute,
    hasPendingInbox: Boolean,
    onBack: () -> Unit,
    onOpenInbox: () -> Unit,
) {
    CenterAlignedTopAppBar(
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
                navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                actionIconContentColor = MaterialTheme.colorScheme.onBackground,
            ),
        title = {
            if (currentRoute == MizuqRoute.HOME) {
                MizuqSignMark(modifier = Modifier.size(30.dp))
            } else {
                Text(text = currentRoute.label, style = MaterialTheme.typography.headlineSmall)
            }
        },
        navigationIcon = {
            if (currentRoute in subRoutes) {
                IconButton(onClick = onBack) {
                    Icon(MizuqIcons.ArrowBack, contentDescription = "Back")
                }
            }
        },
        actions = {
            if (currentRoute !in subRoutes) {
                IconButton(onClick = onOpenInbox) {
                    Box {
                        Icon(MizuqIcons.Inbox, contentDescription = "Inbox")
                        if (hasPendingInbox) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(8.dp)
                                        .align(Alignment.TopEnd)
                                        .offset(x = 2.dp, y = (-2).dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                }
            }
        },
    )
}

/** Floating icons-only pill navbar hovering cleanly over scrolling content. */
@Composable
private fun FloatingIconNavBar(
    currentRoute: MizuqRoute,
    onSelect: (MizuqRoute) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(32.dp)
    Box(
        modifier =
            modifier
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = pillShape,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            NavBarIconRow(currentRoute = currentRoute, onSelect = onSelect)
        }
    }
}

@Composable
private fun NavBarIconRow(
    currentRoute: MizuqRoute,
    onSelect: (MizuqRoute) -> Unit,
) {
    Row(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        bottomNavRoutes.forEach { dest ->
            val selected = currentRoute == dest
            val containerColor = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
            val iconTint =
                if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            Box(
                modifier =
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(containerColor)
                        .clickable(role = Role.Tab) { onSelect(dest) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = dest.icon,
                    contentDescription = dest.label,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun MizuqNavHost(
    navController: NavHostController,
    pagerState: PagerState,
    jumpToTab: (MizuqRoute) -> Unit,
    txViewModel: TransactionsViewModel,
    inboxViewModel: InboxViewModel,
    entryViewModel: EntryViewModel,
    onAllDataDeleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val openAccountTxns: (AccountId) -> Unit = { accountId ->
        txViewModel.updateFilter { TransactionFilter(accountId = accountId) }
        jumpToTab(MizuqRoute.TRANSACTIONS)
    }
    val openCategoryTxns: (CategoryId) -> Unit = { categoryId ->
        txViewModel.updateFilter { TransactionFilter(categoryId = categoryId) }
        jumpToTab(MizuqRoute.TRANSACTIONS)
    }
    NavHost(navController = navController, startDestination = MAIN_PAGER_ROUTE, modifier = modifier) {
        composable(MAIN_PAGER_ROUTE) {
            MainSwipePager(
                pagerState = pagerState,
                navController = navController,
                jumpToTab = jumpToTab,
                openAccountTxns = openAccountTxns,
                openCategoryTxns = openCategoryTxns,
                txViewModel = txViewModel,
                entryViewModel = entryViewModel,
                onAllDataDeleted = onAllDataDeleted,
            )
        }
        composable(MizuqRoute.INBOX.route) {
            Box(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                InboxScreen(
                    onOpenSmsSettings = { navController.navigate(MizuqRoute.SMS_SETTINGS.route) },
                    onEditLinkedTransaction = entryViewModel::openEdit,
                    viewModel = inboxViewModel,
                )
            }
        }
        composable(MizuqRoute.SMS_SETTINGS.route) {
            Box(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                SmsSettingsScreen(
                    onOpenReportUnparsed = { navController.navigate(MizuqRoute.REPORT_UNPARSED.route) },
                    onOpenInbox = { navController.navigate(MizuqRoute.INBOX.route) },
                )
            }
        }
        composable(MizuqRoute.REPORT_UNPARSED.route) {
            Box(modifier = Modifier.fillMaxSize().navigationBarsPadding()) { ReportUnparsedScreen() }
        }
        composable(MizuqRoute.GMAIL_ADDON.route) {
            Box(modifier = Modifier.fillMaxSize().navigationBarsPadding()) { GmailAddonScreen() }
        }
        composable(MizuqRoute.BACKUP.route) {
            Box(modifier = Modifier.fillMaxSize().navigationBarsPadding()) { BackupScreen() }
        }
        composable(MizuqRoute.ABOUT.route) {
            Box(modifier = Modifier.fillMaxSize().navigationBarsPadding()) { AboutScreen() }
        }
        composable(MizuqRoute.CATEGORIES.route) {
            Box(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                CategoriesScreen(onOpenCategoryTransactions = openCategoryTxns)
            }
        }
    }
}

@Composable
private fun MainSwipePager(
    pagerState: PagerState,
    navController: NavHostController,
    jumpToTab: (MizuqRoute) -> Unit,
    openAccountTxns: (AccountId) -> Unit,
    openCategoryTxns: (CategoryId) -> Unit,
    txViewModel: TransactionsViewModel,
    entryViewModel: EntryViewModel,
    onAllDataDeleted: () -> Unit,
) {
    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = bottomNavRoutes.size - 1,
        key = { bottomNavRoutes[it].route },
        flingBehavior =
            PagerDefaults.flingBehavior(
                state = pagerState,
                snapPositionalThreshold = 0.35f,
                snapAnimationSpec =
                    spring(
                        stiffness = Spring.StiffnessMedium,
                        dampingRatio = Spring.DampingRatioNoBouncy,
                    ),
            ),
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        when (bottomNavRoutes[page]) {
            MizuqRoute.HOME -> {
                HomeScreen(
                    onOpenAccountHistory = openAccountTxns,
                    onOpenTransactions = {
                        txViewModel.clearFilters()
                        jumpToTab(MizuqRoute.TRANSACTIONS)
                    },
                    onOpenBackup = { navController.navigate(MizuqRoute.BACKUP.route) },
                    onEditTransaction = entryViewModel::openEdit,
                    onPayCreditCardBill = entryViewModel::openPayBill,
                )
            }

            MizuqRoute.ACCOUNTS -> {
                AccountsScreen(
                    onOpenAccountHistory = openAccountTxns,
                    onTransferFromAccount = { accountId ->
                        entryViewModel.openNew(kind = TxKind.TRANSFER, preselectedAccountId = accountId)
                    },
                    onPayCreditCardBill = entryViewModel::openPayBill,
                )
            }

            MizuqRoute.TRANSACTIONS -> {
                TransactionsScreen(
                    onEditTransaction = entryViewModel::openEdit,
                    onOpenCategories = { navController.navigate(MizuqRoute.CATEGORIES.route) },
                    viewModel = txViewModel,
                )
            }

            MizuqRoute.STATS -> {
                StatsScreen(onOpenCategoryTransactions = openCategoryTxns)
            }

            MizuqRoute.SETTINGS -> {
                SettingsScreen(
                    onOpenCategories = { navController.navigate(MizuqRoute.CATEGORIES.route) },
                    onOpenSmsSettings = { navController.navigate(MizuqRoute.SMS_SETTINGS.route) },
                    onOpenGmailAddon = { navController.navigate(MizuqRoute.GMAIL_ADDON.route) },
                    onOpenBackup = { navController.navigate(MizuqRoute.BACKUP.route) },
                    onOpenAbout = { navController.navigate(MizuqRoute.ABOUT.route) },
                    onAllDataDeleted = onAllDataDeleted,
                )
            }

            else -> {}
        }
    }
}

private suspend fun handleEntryEvent(
    event: EntryUiEvent,
    snackbarHostState: SnackbarHostState,
    onUndoDelete: (com.mizuq.domain.model.Transaction) -> Unit,
) {
    when (event) {
        EntryUiEvent.Saved -> {}

        is EntryUiEvent.Deleted -> {
            val result =
                snackbarHostState.showSnackbar(
                    message = "Transaction deleted",
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Short,
                )
            if (result == SnackbarResult.ActionPerformed) {
                onUndoDelete(event.transaction)
            }
        }

        is EntryUiEvent.Error -> {
            snackbarHostState.showSnackbar(event.message)
        }
    }
}
