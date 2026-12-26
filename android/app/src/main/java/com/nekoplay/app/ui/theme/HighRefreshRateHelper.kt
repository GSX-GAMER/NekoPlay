package com.nekoplay.app.ui.theme

import android.app.Activity
import android.os.Build
import android.view.Display
import com.nekoplay.app.domain.RefreshRateMode
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure, testable representation of an Android [Display.Mode] for deterministic
 * high-refresh-rate selection across 60Hz, 90Hz, 120Hz, 144Hz, 165Hz, and 240Hz+ panels.
 */
data class DisplayModeSpec(
    val modeId: Int,
    val physicalWidth: Int,
    val physicalHeight: Int,
    val refreshRateHz: Float
)

data class DisplayRefreshInfo(
    val activeHz: Float,
    val maxSupportedHz: Float,
    val supportedRatesHz: List<Int>
)

/**
 * Selects the optimal [DisplayModeSpec] at the screen's native physical resolution:
 * - [RefreshRateMode.AUTO_MAX]: highest supported refresh rate (90 / 120 / 144 / 165 / 240Hz+).
 * - [RefreshRateMode.STANDARD_60]: mode closest to 60Hz for battery-saving playback.
 */
fun selectBestDisplayMode(
    modes: List<DisplayModeSpec>,
    currentWidth: Int,
    currentHeight: Int,
    preference: RefreshRateMode
): DisplayModeSpec? {
    if (modes.isEmpty()) return null
    val nativeResModes = modes.filter {
        it.physicalWidth == currentWidth && it.physicalHeight == currentHeight
    }.ifEmpty { modes }

    return when (preference) {
        RefreshRateMode.AUTO_MAX -> nativeResModes.maxByOrNull { it.refreshRateHz }
        RefreshRateMode.STANDARD_60 -> {
            val sixtyOrBelow = nativeResModes.filter { it.refreshRateHz <= 61.5f }
            (sixtyOrBelow.ifEmpty { nativeResModes }).minByOrNull { abs(it.refreshRateHz - 60f) }
        }
    }
}

/**
 * Queries supported refresh rates on [activity]'s display cleanly across API 26–35+.
 */
@Suppress("DEPRECATION")
fun inspectDisplayRefreshInfo(activity: Activity): DisplayRefreshInfo {
    val display: Display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        activity.display ?: activity.windowManager.defaultDisplay
    } else {
        activity.windowManager.defaultDisplay
    }
    val current = display.mode
    val modes = display.supportedModes.map {
        DisplayModeSpec(
            modeId = it.modeId,
            physicalWidth = it.physicalWidth,
            physicalHeight = it.physicalHeight,
            refreshRateHz = it.refreshRate
        )
    }
    val nativeModes = modes.filter {
        it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
    }.ifEmpty { modes }
    val rates = nativeModes
        .map { it.refreshRateHz.roundToInt() }
        .distinct()
        .sorted()
    val maxHz = nativeModes.maxOfOrNull { it.refreshRateHz } ?: current.refreshRate
    return DisplayRefreshInfo(
        activeHz = current.refreshRate,
        maxSupportedHz = maxHz,
        supportedRatesHz = rates
    )
}

/**
 * Configures the Activity window for seamless 90Hz / 120Hz / 144Hz / 165Hz+ rendering
 * (or 60Hz battery-saver mode) without triggering resolution switches or screen flicker.
 */
@Suppress("DEPRECATION")
fun applyPreferredRefreshRate(activity: Activity, preference: RefreshRateMode): Float {
    return runCatching {
        val display: Display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display ?: activity.windowManager.defaultDisplay
        } else {
            activity.windowManager.defaultDisplay
        }
        val current = display.mode
        val specs = display.supportedModes.map {
            DisplayModeSpec(
                modeId = it.modeId,
                physicalWidth = it.physicalWidth,
                physicalHeight = it.physicalHeight,
                refreshRateHz = it.refreshRate
            )
        }
        val chosen = selectBestDisplayMode(
            modes = specs,
            currentWidth = current.physicalWidth,
            currentHeight = current.physicalHeight,
            preference = preference
        )
        val lp = activity.window.attributes
        if (chosen != null) {
            lp.preferredDisplayModeId = chosen.modeId
            lp.preferredRefreshRate = chosen.refreshRateHz
            activity.window.attributes = lp
            chosen.refreshRateHz
        } else {
            current.refreshRate
        }
    }.getOrDefault(60f)
}
