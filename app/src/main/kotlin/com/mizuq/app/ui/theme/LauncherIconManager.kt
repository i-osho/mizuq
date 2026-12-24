package com.mizuq.app.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Switches between the dark (`mizuq.svg`) and light (`mizuq-light.svg`) launcher icon aliases.
 * Enables the target alias first before disabling the other so the launcher always resolves an icon.
 */
object LauncherIconManager {
    private const val DARK_ALIAS = "com.mizuq.app.LauncherDark"
    private const val LIGHT_ALIAS = "com.mizuq.app.LauncherLight"

    fun syncLauncherIcon(
        context: Context,
        useDarkIcon: Boolean,
    ) {
        val pm = context.packageManager
        val pkg = context.packageName
        val enableName = ComponentName(pkg, if (useDarkIcon) DARK_ALIAS else LIGHT_ALIAS)
        val disableName = ComponentName(pkg, if (useDarkIcon) LIGHT_ALIAS else DARK_ALIAS)

        val enableState = pm.getComponentEnabledSetting(enableName)
        val disableState = pm.getComponentEnabledSetting(disableName)
        val enableActive =
            enableState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                (useDarkIcon && enableState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        val disableInactive =
            disableState == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                (useDarkIcon && disableState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        if (enableActive && disableInactive) return

        pm.setComponentEnabledSetting(
            enableName,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        pm.setComponentEnabledSetting(
            disableName,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }
}
