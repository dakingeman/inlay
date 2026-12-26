package com.example.gridime

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display

/**
 * What "TV mode: Automatic" means (1.4, issues #5 and #7).
 *
 * Automatic is ON for exactly two things:
 *  1. an Android TV / Google TV device (the TV UI mode, or the "leanback" feature), and
 *  2. a handheld or phone with a genuinely external screen attached: HDMI, USB-C or a wireless display.
 *
 * It must be OFF for a second screen that is built into the device itself (AYN Thor, AYANEO Pocket DS). Android's
 * own "presentation display" list contains those too, so each one is checked. Android only offers two public clues
 * about where a screen sits, so both are used, and a screen counts as external only when one of them says so:
 *  - [android.hardware.display.DisplayManager] lists it as a presentation display, and
 *  - its connection to the device is HDMI / DisplayPort style (API 31+: DeviceProductInfo.connectionToSinkType is
 *    DIRECT or TRANSITIVE; BUILT_IN means a screen in the body), or the platform's own screen type says wireless.
 *    Android 10 and 11 have no connection type at all, so there the screen type decides on its own.
 * The screen type (Display.getType) is a hidden Android call, so it is read through reflection, inside a try, and
 * from Android 12 on never trusted on its own for a wired screen. When nothing can be told, the answer is "not external": TV mode just
 * stays off and the person can still switch it On.
 *
 * Limits: on Android 12 and newer the connection type comes from the HDMI part of the screen's own description (EDID).
 * A wired screen without one (some DisplayPort / USB-C monitors, cheap adapters, dummy plugs) is not recognised, and a device whose maker hides the connection type for a built-in second screen as "unknown" is safe
 * here, but one that reports it as DIRECT is not. Both are fixed by choosing TV mode On or Off.
 */
object TvDetect {
    /** One screen, reduced to what the decision needs. Nulls mean "Android didn't say". */
    data class Screen(
        /** Display.getType (hidden): 1 built in, 2 external wired, 3 wireless, 4 overlay, 5 virtual. */
        val type: Int?,
        /** DeviceProductInfo.getConnectionToSinkType (API 31+): 1 built in, 2 direct, 3 through a hub or dock. Null: no info. */
        val connection: Int?,
    )

    const val TYPE_INTERNAL = 1
    const val TYPE_EXTERNAL = 2
    const val TYPE_WIFI = 3
    const val CONNECTION_BUILT_IN = 1
    const val CONNECTION_DIRECT = 2
    const val CONNECTION_TRANSITIVE = 3

    /** True only for a screen that is clearly outside the device. Unsure is false. [sdk] is only given by the checks. */
    fun isExternal(s: Screen, sdk: Int = Build.VERSION.SDK_INT): Boolean {
        if (s.type == TYPE_INTERNAL || s.connection == CONNECTION_BUILT_IN) return false
        if (s.type == TYPE_WIFI) return true
        // Android 10 and 11 can't say how a screen is connected: the type is all there is.
        if (sdk < 31) return s.type == TYPE_EXTERNAL
        val wired = s.connection == CONNECTION_DIRECT || s.connection == CONNECTION_TRANSITIVE
        // A wired screen needs its connection to say so (type "external" alone is also what some built-in second screens report).
        return wired && (s.type == null || s.type == TYPE_EXTERNAL)
    }

    fun isTelevision(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
            runCatching { context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) }.getOrDefault(false)

    /** The screens other than the main one that Android offers for presenting on. */
    fun readScreens(context: Context): List<Screen> = runCatching {
        val dm = context.getSystemService(DisplayManager::class.java) ?: return@runCatching emptyList<Screen>()
        dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .filter { it.displayId != Display.DEFAULT_DISPLAY }
            .map { Screen(typeOf(it), connectionOf(it)) }
    }.getOrDefault(emptyList())

    /** A second screen in the device's own body (AYN Thor, AYANEO Pocket DS). Unsure is false. [screens] is only given by the checks. */
    fun secondInBody(context: Context, screens: List<Screen> = screensForCheck ?: readScreens(context)): Boolean =
        screens.any { it.type == TYPE_INTERNAL || it.connection == CONNECTION_BUILT_IN }
    internal var screensForCheck: List<Screen>? = null

    private fun typeOf(d: Display): Int? = runCatching { Display::class.java.getMethod("getType").invoke(d) as? Int }.getOrNull()

    private fun connectionOf(d: Display): Int? {
        if (Build.VERSION.SDK_INT < 31) return null
        return runCatching { d.deviceProductInfo?.connectionToSinkType }.getOrNull()
    }

    /** What Automatic decides. [screens] is only given by the checks. */
    fun automatic(context: Context, screens: () -> List<Screen> = { readScreens(context) }): Boolean =
        isTelevision(context) || screens().any { isExternal(it) }
}
