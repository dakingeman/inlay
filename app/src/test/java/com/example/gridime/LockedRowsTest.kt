package com.example.gridime

import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/**
 * 1.4: nothing is hidden because of another setting. A row that waits for one stays where it is, quiet, with one line
 * that says how to unlock it, and it still takes the focus; A goes to the setting that unlocks it. Only what the device
 * can't do at all (stick rows on a remote, mapping on a remote, the Android 13 strip on older Android) stays away.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class LockedRowsTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    @After fun reset() { JobHints.resetForCheck() }

    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = PictureChoice.HANDHELD)

    private fun field(a: Any, n: String) = SettingsActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(a)
    @Suppress("UNCHECKED_CAST") private fun rows(a: SettingsActivity) = field(a, "focusableRows") as List<SettingRow>
    private fun <T : View> views(v: View, type: Class<T>): List<T> =
        (if (type.isInstance(v)) listOf(type.cast(v)!!) else emptyList()) +
            ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it), type) } } ?: emptyList())
    private fun open(s: KeyboardSettings, tab: String): SettingsActivity {
        s.save(context)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(800)
        val pages = SettingsActivity::class.java.getDeclaredMethod("getPages").apply { isAccessible = true }.invoke(a) as List<*>
        a.tabsForCheck(pages.indexOfFirst { it!!.javaClass.getDeclaredField("title").apply { isAccessible = true }.get(it) == tab }); idle(500)
        return a
    }
    /** The row, on its tab or behind its door (opened here, as Find would). */
    private fun locked(a: SettingsActivity, title: String): SettingRow? {
        if (a.findIndex().any { it.title == title }) { a.rowForCheck(title); idle(400) }
        return rows(a).firstOrNull { it.rowTitle == title }
    }
    private fun note(r: SettingRow) = views(r, TextView::class.java).map { it.text.toString() }.first { it != r.rowTitle }
    private fun pressA(a: SettingsActivity, row: SettingRow) {
        row.requestFocusFromTouch(); idle(300)
        val t = SystemClock.uptimeMillis()
        a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A, 0)); idle(50)
        a.dispatchKeyEvent(KeyEvent(t, t + 50, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_A, 0)); idle(1800)
    }
    private fun focusedTitle(a: SettingsActivity) = (a.window.decorView.findFocus() as? SettingRow)?.rowTitle

    /** A quiet row, its note, and where A goes. */
    private fun assertLocked(a: SettingsActivity, title: String, note: String, goesTo: String?) {
        val r = locked(a, title)
        assertNotNull("$title should be there, quiet", r)
        assertTrue("$title is a quiet row, not a live one", r is LockedRow)
        assertTrue("$title still takes the focus", r!!.isFocusable)
        assertEquals("$title says how to unlock it", note, note(r))
        // readable: the name and the note are the hint's grey, never faded (the contrast check covers that grey on every surface)
        for (t in views(r, TextView::class.java)) assertEquals("${t.text} reads in the quiet grey", Design.TEXT_SECONDARY, t.currentTextColor)
        if (goesTo != null) {
            pressA(a, r)
            assertEquals("A on $title goes to $goesTo", goesTo, focusedTitle(a))
        }
    }

    @Test fun lookKeepsSeeThroughAndTheCustomColourSlidersQuietUntilTheyCanBeUsed() {
        val a = open(base, "Look")
        assertLocked(a, "Strength", "Pick Custom colour first", "Custom colour")
        assertLocked(a, "Brightness", "Pick Custom colour first", "Custom colour")
        assertLocked(a, "See-through", "Pick the Clear theme to use this", "Theme")
        a.finish(); idle(200)
        val clear = open(base.copy(toneIndex = Palette.tones.indexOfFirst { it.clear }, accentIndex = -1), "Look")
        assertTrue("with Clear and Custom colour they are live", listOf("See-through", "Strength", "Brightness").all { locked(clear, it) !is LockedRow && locked(clear, it) != null })
        clear.finish(); idle(200)
    }

    @Test fun seeThroughInTheRetroCollectionSendsYouToCollection() {
        val a = open(base.copy(retroUnlocked = true, toneIndex = Palette.RETRO_BASE, themeHighlight = true), "Look")
        assertLocked(a, "See-through", "Set Collection to Inlay, then pick Clear", "Collection")
        assertLocked(a, "Custom colour", "Match theme is on. Pick a colour in Highlight colour first", "Highlight colour")
        a.finish(); idle(200)
    }

    @Test fun rememberEachAppsLanguageWaitsForASecondLanguage() {
        val a = open(base, "Typing")
        assertLocked(a, "Remember each app's language", "Add a second language first", "Second language")
        a.finish(); idle(200)
        val two = open(base.copy(language2 = Language.GERMAN), "Typing")
        assertTrue("with two languages it is live", locked(two, "Remember each app's language") !is LockedRow)
        two.finish(); idle(200)
    }

    /** U25: where only Normal can ever work there is no choice to show, just one quiet line that says why. */
    private fun assertOnlyNormal(s: KeyboardSettings, why: String) {
        val a = open(s, "Keyboard"); assertTrue(views(a.window.decorView, WayCardsRow::class.java).isEmpty())
        val line = locked(a, WayCardsRow.ONLY_NORMAL) as LockedRow
        assertTrue(why in views(line, TextView::class.java).map { it.text.toString() })
        a.finish(); idle(200)
    }

    /** The cards say in one line why Split and Two sticks can't be picked; A still changes between the ones that can. */
    private fun assertCards(s: KeyboardSettings, says: String?, usable: Int) {
        val a = open(s, "Keyboard"); val cards = locked(a, WayCardsRow.TITLE) as WayCardsRow
        val words = views(cards, TextView::class.java).map { it.text.toString() }
        if (says == null) assertTrue("nothing to explain: $words", words.none { "Split" in it }) else assertTrue("should say \"$says\": $words", says in words)
        assertEquals("cards that can be picked", usable, cards.usable.size)
        a.finish(); idle(200)
    }

    @Test fun theCardsSayWhyAWayCannotBePicked() {
        assertCards(base, null, 3)
        assertCards(base.copy(tvMode = TvMode.ON), "Split and Two sticks: Not in TV mode", 1)
        assertCards(base.copy(picture = PictureChoice.VERTICAL, verticalSticks = false), "Two sticks: Turn on My handheld has sticks first", 2)
        assertCards(base.copy(picture = PictureChoice.REMOTE), "Two sticks: Needs a controller with two sticks", 2)
    }

    @Test @Config(sdk = [34], qualifiers = "w540dp-h320dp-land-xhdpi") fun theCardsNameALanguageThatNeedsMoreRoom() {
        assertCards(base.copy(language1 = Language.GERMAN), "Split and Two sticks: Not with ${Language.GERMAN.label}", 1)
        assertCards(base, null, 3)
    }

    @Test @Config(sdk = [34], qualifiers = "w400dp-h700dp-port-xhdpi") fun anUprightScreenHasNoCards() =
        assertOnlyNormal(base, "Needs a wide screen held sideways")

    @Test fun aHandheldWithoutSticksKeepsItsStickRowsQuiet() {
        val a = open(base.copy(picture = PictureChoice.VERTICAL, verticalSticks = false), "Buttons")
        assertLocked(a, "Stick speed", "Turn on My handheld has sticks first", "My handheld has sticks")
        assertLocked(a, "Right stick moves the text cursor", "Turn on My handheld has sticks first", "My handheld has sticks")
        assertTrue("and the switch itself is live", locked(a, "My handheld has sticks") !is LockedRow)
        a.finish(); idle(200)
        // U25: only a vertical handheld is asked; anywhere else Find still knows it and leads to the choice that brings it up
        val pad = open(base, "Buttons")
        assertTrue(locked(pad, "My handheld has sticks") == null)
        assertTrue(rows(pad).any { it.rowTitle == "What you're holding" })
        assertTrue("Vertical" in pad.findIndex().first { it.title == "My handheld has sticks" }.where)
        pad.finish(); idle(200)
    }

    @Test fun theStickRowsWaitForTheRightStick() {
        val c = open(base.copy(rightStick = false), "Buttons")
        assertLocked(c, "Move the cursor with the stick", "Turn on Right stick moves the text cursor first", "Right stick moves the text cursor")
        c.finish(); idle(200)
    }

    @Test fun onlyWhatTheDeviceCannotDoStaysAway() {
        val remote = open(base.copy(picture = PictureChoice.REMOTE), "Buttons")
        val titles = rows(remote).map { it.rowTitle }
        for (gone in listOf("Stick speed", "Right stick moves the text cursor", "Button icons", "Hints on keys")) assertFalse("a remote has no $gone", gone in titles)
        remote.finish(); idle(200)
        val buttons = open(base.copy(picture = PictureChoice.REMOTE), "Buttons")
        assertTrue("and nothing to map", views(buttons.window.decorView, ButtonMapRow::class.java).isEmpty())
        buttons.finish(); idle(200)
    }
}
