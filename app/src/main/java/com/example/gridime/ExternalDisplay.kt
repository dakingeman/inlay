package com.example.gridime

import android.hardware.display.DisplayManager
import android.view.Display

/**
 * Tells a docked TV or monitor from a handheld's own extra screens.
 *
 * A dual-screen handheld (the Ayaneo Pocket DS) marks both its built-in panels as presentation
 * displays, so "any presentation display" would read as a TV that nobody plugged in. The built-in
 * panels share one name with the main display, while a TV or monitor has its own ("Tela HDMI").
 */
object ExternalDisplay {

    /** True when a presentation display is named differently from the main display. */
    internal fun isPresent(mainName: String?, presentationNames: List<String>): Boolean =
        presentationNames.any { it != mainName }

    /** True when a TV or monitor is connected to this device. */
    fun isConnected(displays: DisplayManager?): Boolean {
        val manager = displays ?: return false
        val mainName = manager.getDisplay(Display.DEFAULT_DISPLAY)?.name
        val names = manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).map { it.name }
        return isPresent(mainName, names)
    }
}
