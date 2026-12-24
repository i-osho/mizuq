package com.mizuq.app.ui.theme

import android.app.Activity
import android.os.Build
import android.view.Display
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Discovers and applies supported display refresh rates (e.g., 60 / 90 / 120 Hz) at the
 * handset's active resolution so scrolling and page transitions stay fluid.
 */
object DisplayRefreshRateHelper {
    const val REFRESH_RATE_AUTO: Int = 0

    fun supportedRefreshRatesHz(activity: Activity): List<Int> =
        sameResolutionModes(activity)
            .map { it.refreshRate.roundToInt() }
            .filter { it >= 59 }
            .distinct()
            .sorted()

    /**
     * Applies [targetHz] (`0` = highest supported refresh rate) to [activity]'s window.
     * Safe no-op if display modes cannot be queried.
     */
    fun applyPreferredRefreshRate(
        activity: Activity,
        targetHz: Int,
    ) {
        val modes = sameResolutionModes(activity)
        if (modes.isEmpty()) return
        val chosen =
            if (targetHz <= REFRESH_RATE_AUTO) {
                modes.maxByOrNull { it.refreshRate }
            } else {
                modes.minByOrNull { abs(it.refreshRate - targetHz.toFloat()) }
            } ?: return
        val window = activity.window ?: return
        val attrs = window.attributes
        if (attrs.preferredDisplayModeId == chosen.modeId && attrs.preferredRefreshRate == chosen.refreshRate) {
            return
        }
        attrs.preferredDisplayModeId = chosen.modeId
        attrs.preferredRefreshRate = chosen.refreshRate
        window.attributes = attrs
    }

    private fun sameResolutionModes(activity: Activity): List<Display.Mode> {
        val display = currentDisplay(activity) ?: return emptyList()
        val active = display.mode ?: return emptyList()
        val supported = display.supportedModes ?: return emptyList()
        return supported.filter {
            it.physicalWidth == active.physicalWidth && it.physicalHeight == active.physicalHeight
        }
    }

    private fun currentDisplay(activity: Activity): Display? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display
        } else {
            @Suppress("DEPRECATION")
            activity.windowManager.defaultDisplay
        }
}
