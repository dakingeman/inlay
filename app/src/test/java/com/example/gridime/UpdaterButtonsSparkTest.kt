package com.example.gridime

import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Updating to 1.3 (Emre, 8 Nov): people who had 1.2 may never hear of the button setup, so the Your buttons row
 * (on the Buttons tab since the 1.4 regroup, whose tab carries the spark too) carries the spark and says what's new until it's visited. Only for people updating with a controller: a new user
 * (who just did the tour) and a TV remote get nothing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w827dp-h412dp-land-xhdpi")
class UpdaterButtonsSparkTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Suppress("UNCHECKED_CAST")
    private fun rows(s: SettingsActivity) = SettingsActivity::class.java.getDeclaredField("focusableRows").apply { isAccessible = true }.get(s) as List<SettingRow>
    private fun has(v: android.view.View, t: String): Boolean = (v is android.widget.TextView && v.text.toString().startsWith(t)) ||
        (v is android.view.ViewGroup && (0 until v.childCount).any { has(v.getChildAt(it), t) })

    private fun field(s: SettingsActivity, n: String) = SettingsActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(s)
    private fun buttonsTab(s: SettingsActivity) = SettingsActivity::class.java.getDeclaredMethod("getButtonsIndex").apply { isAccessible = true }.invoke(s) as Int

    /** Settings opens on Controller; the Your buttons row is on the Buttons tab, and that tab carries the spark. */
    private fun open(seen: String, pic: PictureChoice = PictureChoice.HANDHELD): Pair<SettingsActivity, SettingRow?> {
        KeyboardSettings(tutorialDone = true, whatsNewSeen = seen, picture = pic).save(context)
        val s = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(800)
        s.tabsForCheck(buttonsTab(s), ButtonRoles.ROW); idle(600)
        return s to rows(s).firstOrNull { has(it, ButtonRoles.SETUP) }
    }

    @Test fun updaterSeesTheSpark() {
        val (s, row) = open("1.2.0")
        assertTrue("the Your buttons row is on the Buttons tab", row != null)
        assertTrue("it carries the spark", row!!.newMark)
        assertTrue("and says what's new", has(row, "New: show Inlay your four face buttons"))
        assertTrue("remembered", KeyboardSettings.load(context).buttonsRowNew)
        // visited, then left: the spark goes for good
        row.requestFocusFromTouch(); idle(300); rows(s).first { it !== row }.requestFocusFromTouch(); idle(300)
        assertEquals(false, row.newMark)
        assertEquals(false, KeyboardSettings.load(context).buttonsRowNew)
    }

    @Test fun theButtonsTabCarriesTheSparkUntilItIsOpened() {
        KeyboardSettings(tutorialDone = true, whatsNewSeen = "1.2.0", picture = PictureChoice.HANDHELD).save(context)
        val s = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(800)
        val tab = buttonsTab(s); val tabs = field(s, "tabs") as TabBar
        assertTrue("Settings opens on Controller, and Buttons is marked", tab in tabs.marks)
        s.tabsForCheck(tab); idle(600)
        assertTrue("opening it takes the tab's sign away", tab !in tabs.marks)
        // U25: the row is behind Button layout now, so that door carries the spark on, and the row keeps its own until it's visited
        fun door() = rows(s).first { it.rowTitle == ButtonRoles.ROW }
        assertTrue("the door carries it", door().newMark)
        s.tabsForCheck(tab, ButtonRoles.ROW); idle(600)
        val row = rows(s).first { has(it, ButtonRoles.SETUP) }; assertTrue(row.newMark)
        s.tabsForCheck(tab); idle(300); assertTrue("not visited yet", door().newMark)
        s.rowForCheck(ButtonRoles.SETUP); rows(s).first { has(it, ButtonRoles.SETUP) }.requestFocusFromTouch(); idle(200); rows(s).first().requestFocusFromTouch(); idle(200)
        s.tabsForCheck(tab); idle(300); assertFalse("visited: the door's goes too", door().newMark)
    }

    @Test fun newUserGetsNothing() {
        val (_, row) = open(WhatsNew.VERSION)
        assertEquals(false, row?.newMark ?: false)
        assertEquals(false, KeyboardSettings.load(context).buttonsRowNew)
    }

    @Test fun remoteGetsNothing() {
        val (_, row) = open("1.2.0", PictureChoice.REMOTE)
        assertEquals(false, row?.newMark ?: false)
        assertEquals(false, KeyboardSettings.load(context).buttonsRowNew)
    }

    @Test fun versions() {
        assertTrue(WhatsNew.isBefore("1.2.0", 1, 3)); assertTrue(WhatsNew.isBefore("", 1, 3)); assertTrue(WhatsNew.isBefore("1.1.1", 1, 3))
        assertEquals(false, WhatsNew.isBefore("1.3.0", 1, 3)); assertEquals(false, WhatsNew.isBefore("1.10.0", 1, 3)); assertEquals(false, WhatsNew.isBefore("2.0", 1, 3))
    }
}
