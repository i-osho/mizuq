package com.mizuq.app

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mizuq.app.ui.components.MizuqSignMark
import com.mizuq.app.ui.navigation.AppStartupViewModel
import com.mizuq.app.ui.navigation.MizuqApp
import com.mizuq.app.ui.security.AppLockManager
import com.mizuq.app.ui.theme.DisplayRefreshRateHelper
import com.mizuq.app.ui.theme.LauncherIconManager
import com.mizuq.app.ui.theme.LocalWaterRippleTrigger
import com.mizuq.app.ui.theme.MizuqTheme
import com.mizuq.app.ui.theme.MizuqThemeMode
import com.mizuq.app.ui.theme.WaterRippleController
import com.mizuq.app.ui.theme.WaterRippleOverlay
import com.mizuq.app.ui.theme.WaterRippleTrigger
import dagger.hilt.android.AndroidEntryPoint

/**
 * Single-activity host extending [FragmentActivity] to support optional `BiometricPrompt` app lock.
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MizuqActivityContent(activity = this)
        }
    }
}

@Composable
private fun MizuqActivityContent(activity: FragmentActivity) {
    val startupViewModel: AppStartupViewModel = hiltViewModel()
    val startupState by startupViewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val rippleController = remember(scope) { WaterRippleController(scope) }
    val rootView = LocalView.current
    val trigger: WaterRippleTrigger =
        remember(rippleController, rootView) {
            { origin, apply -> rippleController.trigger(activity.window, rootView, origin, apply) }
        }
    val darkTheme =
        when (startupState.themeMode) {
            MizuqThemeMode.SYSTEM -> isSystemInDarkTheme()
            MizuqThemeMode.LIGHT -> false
            MizuqThemeMode.DARK -> true
        }
    var unlocked by remember { mutableStateOf(false) }
    var lockError by remember { mutableStateOf<String?>(null) }

    ApplyWindowSettings(
        activity = activity,
        darkTheme = darkTheme,
        flagSecure = startupState.flagSecureEnabled,
    )
    ObserveAppLifecycle(
        activity = activity,
        appLockEnabled = startupState.appLockEnabled,
        isReady = !startupState.isLoading,
        useDarkIcon = darkTheme,
        onRelock = { unlocked = false },
    )
    val locked = !startupState.isLoading && startupState.appLockEnabled && !unlocked
    val requestUnlock: () -> Unit = {
        AppLockManager.promptUnlock(
            activity = activity,
            onSuccess = {
                lockError = null
                unlocked = true
            },
            onError = { msg -> lockError = msg },
        )
    }
    LaunchedEffect(locked) {
        if (locked && AppLockManager.canAuthenticate(activity)) requestUnlock()
    }

    MizuqTheme(darkTheme = darkTheme) {
        CompositionLocalProvider(
            LocalWaterRippleTrigger provides trigger,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (locked) {
                    AppLockGate(errorMessage = lockError, onUnlock = requestUnlock)
                } else {
                    MizuqApp(startupViewModel = startupViewModel)
                }
                WaterRippleOverlay(
                    controller = rippleController,
                    rippleRingColor = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun ObserveAppLifecycle(
    activity: FragmentActivity,
    appLockEnabled: Boolean,
    isReady: Boolean,
    useDarkIcon: Boolean,
    onRelock: () -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestLockEnabled by rememberUpdatedState(appLockEnabled)
    val latestReady by rememberUpdatedState(isReady)
    val latestDarkIcon by rememberUpdatedState(useDarkIcon)
    val latestOnRelock by rememberUpdatedState(onRelock)
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        DisplayRefreshRateHelper.applyPreferredRefreshRate(
                            activity,
                            DisplayRefreshRateHelper.REFRESH_RATE_AUTO,
                        )
                    }

                    Lifecycle.Event.ON_STOP -> {
                        if (!activity.isChangingConfigurations) {
                            if (latestLockEnabled) latestOnRelock()
                            // Switch launcher alias only on exit so OEM launchers never kill the active session.
                            if (latestReady) {
                                LauncherIconManager.syncLauncherIcon(
                                    activity.applicationContext,
                                    useDarkIcon = latestDarkIcon,
                                )
                            }
                        }
                    }

                    else -> {}
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

@Composable
private fun ApplyWindowSettings(
    activity: FragmentActivity,
    darkTheme: Boolean,
    flagSecure: Boolean,
) {
    DisposableEffect(darkTheme) {
        val style =
            if (darkTheme) {
                SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            activity.window.isNavigationBarContrastEnforced = false
        }
        onDispose {}
    }
    LaunchedEffect(Unit) {
        DisplayRefreshRateHelper.applyPreferredRefreshRate(activity, DisplayRefreshRateHelper.REFRESH_RATE_AUTO)
    }
    LaunchedEffect(flagSecure) {
        if (flagSecure) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

@Composable
private fun AppLockGate(
    errorMessage: String?,
    onUnlock: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            MizuqSignMark(modifier = Modifier.size(64.dp))
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = "mizuq is locked", style = MaterialTheme.typography.headlineSmall)
            errorMessage?.let { msg ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Button(onClick = onUnlock) { Text("Unlock") }
        }
    }
}
