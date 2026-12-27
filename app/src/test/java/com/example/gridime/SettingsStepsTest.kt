package com.example.gridime

import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.widget.ScrollView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Going into a deeper page and back out: the way there, not only where it ends (Emre, 25 Dec 2026: "the highlight … starts at the very top … and then it jumps"). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class SettingsStepsTest {
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    @After fun reset() { JobHints.resetForCheck() }
    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = PictureChoice.HANDHELD, language2 = Language.GERMAN)
    private fun open(s: KeyboardSettings): SettingsActivity {
        s.save(RuntimeEnvironment.getApplication()); return Robolectric.buildActivity(SettingsActivity::class.java).setup().get().also { idle(800) }
    }
    private fun field(a: SettingsActivity, n: String) = SettingsActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(a)
    @Suppress("UNCHECKED_CAST") private fun rows(a: SettingsActivity) = field(a, "focusableRows") as List<SettingRow>
    private fun press(a: SettingsActivity, code: Int) {
        val t = SystemClock.uptimeMillis()
        a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0)); idle(40)
        a.dispatchKeyEvent(KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0)); idle(500)
    }

    /** B lights the row you came from and no other row on the way, and the page is where you left it. */
    private fun backIsSteady(s: KeyboardSettings, back: Int) {
        val a = open(s); val scroll = field(a, "scroll") as ScrollView
        for (p in 0 until 6) for (d in a.doorsForCheck(p)) {
            a.tabsForCheck(p); idle(300)
            rows(a).first { it.rowTitle == d }.requestFocusFromTouch(); idle(600)
            val at = scroll.scrollY
            press(a, KeyEvent.KEYCODE_DPAD_CENTER)
            val lit = mutableListOf<String>()
            val listen = ViewTreeObserver.OnGlobalFocusChangeListener { _: View?, now: View? -> (now as? SettingRow)?.let { lit += it.rowTitle } }
            scroll.viewTreeObserver.addOnGlobalFocusChangeListener(listen)
            press(a, back)
            scroll.viewTreeObserver.removeOnGlobalFocusChangeListener(listen)
            assertEquals("the only row lit on the way back from $d", listOf(d), lit)
            assertEquals("the page is where it was before $d", at, scroll.scrollY)
        }
        a.finish(); idle(200)
    }
    private fun words(a: SettingsActivity) = (field(a, "tabs") as TabBar).stepForCheck
    private fun bar(a: SettingsActivity) = ControlBar::class.java.getDeclaredField("groups").apply { isAccessible = true }.get(field(a, "controlBar")).toString()

    /** One layer in, the top bar and the bottom bar both say where back leads, and it can be pressed there too. */
    @Test fun aDeeperPageSaysWhereYouAre() {
        for (s in listOf(base, base.copy(picture = PictureChoice.REMOTE))) {
            val a = open(s); val bar = field(a, "tabs") as TabBar
            for ((p, tab) in listOf("Keyboard", "Buttons", "Look", "Typing", "Sound & haptics", "Help").withIndex()) for (d in a.doorsForCheck(p)) {
                a.tabsForCheck(p); idle(300); assertEquals("a tab shows the tabs", null, words(a))
                a.tabsForCheck(p, d); idle(500); assertEquals(tab to d, words(a)); assertTrue(bar(a), "To $tab" in bar(a) || "Back to $tab" in bar(a))
                bar.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(bar.width, bar.height, android.graphics.Bitmap.Config.ARGB_8888)))
                val r = bar.backRectForCheck; val t = SystemClock.uptimeMillis()
                for (w in 0..1) bar.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, w, r.centerX(), r.centerY(), 0))
                idle(500); assertEquals("a tap on it goes back", null, words(a)); assertEquals(null, field(a, "currentDoor"))
                a.tabsForCheck(p, d); idle(300); press(a, KeyEvent.KEYCODE_DPAD_UP); assertTrue("Up from the first row reaches it", bar.hasFocus())
                press(a, KeyEvent.KEYCODE_DPAD_CENTER); assertEquals("and A goes back", null, field(a, "currentDoor"))
                assertEquals("to the row you came from", d, (a.window.decorView.findFocus() as? SettingRow)?.rowTitle)
            }
            a.finish(); idle(200)
        }
    }

    /** In and out, at every step: the old words are gone before the new ones come, in every frame. */
    @Test fun theTabsAndTheWayBackNeverOverlap() {
        val a = open(base); val bar = field(a, "tabs") as TabBar
        val canvas = android.graphics.Canvas(android.graphics.Bitmap.createBitmap(bar.width, bar.height, android.graphics.Bitmap.Config.ARGB_8888))
        rows(a).first { it.rowTitle == a.doorsForCheck(0).first() }.requestFocusFromTouch(); idle(500)
        for ((code, end) in listOf(KeyEvent.KEYCODE_DPAD_CENTER to "step", KeyEvent.KEYCODE_BUTTON_B to "tabs")) {
            val t = SystemClock.uptimeMillis(); a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
            repeat(60) { idle(4); bar.draw(canvas); assertTrue("both drawn: ${bar.drawnForCheck}", bar.drawnForCheck.size <= 1) }
            a.dispatchKeyEvent(KeyEvent(t, t + 240, KeyEvent.ACTION_UP, code, 0)); idle(200); bar.draw(canvas); assertEquals(listOf(end), bar.drawnForCheck.toList())
        }
        a.finish(); idle(200)
    }

    /**
     * One layer in there are no tabs, so nothing of them is ever drawn there: not while the keyboard comes or goes (Y), nor while it's up, nor
     * around Find (Emre, 27 Dec 2026: "that kind of minimizing animation only works when you're actually seeing those setting tabs").
     * Every deeper page, every frame. Back on the tab its line is there again, with the keyboard still up.
     */
    private fun noTabsOneLayerIn(s: KeyboardSettings) {
        val a = open(s); val bar = field(a, "tabs") as TabBar; var pages = 0; val bad = LinkedHashSet<String>(); val looper = shadowOf(Looper.getMainLooper())
        /** One task at a time: idleFor can run a whole movement at once. */
        fun step(ms: Long) { val end = SystemClock.uptimeMillis() + ms; while (true) { val next = looper.nextScheduledTaskTime.toMillis(); if (next == 0L || next > end) break; looper.runOneTask() }
            (end - SystemClock.uptimeMillis()).let { if (it > 0) org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(it)) } }
        fun drawn(): List<String> { val b = android.graphics.Bitmap.createBitmap(bar.width, bar.height, android.graphics.Bitmap.Config.ARGB_8888); bar.draw(android.graphics.Canvas(b)); return bar.drawnForCheck.toList() }
        fun watch(what: String, code: Int) { val t = SystemClock.uptimeMillis(); a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
            var moved = 0; for (i in 0 until 50) { step(8); if (bar.collapse > .02f && bar.collapse < .98f) moved++; if (i == 6) a.dispatchKeyEvent(KeyEvent(t, t + 50, KeyEvent.ACTION_UP, code, 0)); if ("tabs" in drawn()) bad += what }
            idle(200); if (code == KeyEvent.KEYCODE_BUTTON_Y) assertTrue("$what: seen on its way ($moved frames)", moved > 5) }
        val y = KeyEvent.KEYCODE_BUTTON_Y; val start = KeyEvent.KEYCODE_BUTTON_START; val b = KeyEvent.KEYCODE_BUTTON_B
        for (p in 0 until 6) for (d in a.doorsForCheck(p)) { pages++
            a.tabsForCheck(p, d); idle(300); rows(a).first().requestFocusFromTouch(); idle(300); assertEquals("$d: the way back", listOf("step"), drawn())
            watch("$d: the keyboard comes", y); assertEquals(1f, bar.collapse); assertEquals("$d: only the keyboard", emptyList<String>(), drawn())
            watch("$d: the keyboard goes", y); assertEquals("$d: the way back is there again", listOf("step"), drawn())
            watch("$d: Find opens", start); watch("$d: Find, matches", b); watch("$d: Find closes", b); assertEquals(false, field(a, "finding")); assertEquals(listOf("step"), drawn())
            watch("$d: the keyboard comes again", y); press(a, b); idle(300); assertEquals("$d: back on the tab, keyboard up", null, field(a, "currentDoor")); assertEquals(listOf("tabs"), drawn())
            press(a, y); idle(300); assertEquals(0f, bar.collapse) }
        a.finish(); idle(200); assertTrue("deeper pages: $pages", pages >= 8); assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
    @Test fun noTabsOneLayerInOnTheOdin() = noTabsOneLayerIn(base)
    @Test @Config(sdk = [34], qualifiers = "w480dp-h312dp-land-xhdpi") fun noTabsOneLayerInOnASmallScreen() = noTabsOneLayerIn(base.copy(picture = PictureChoice.VERTICAL))
    @Test @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi") fun noTabsOneLayerInOnAPhone() = noTabsOneLayerIn(base.copy(picture = PictureChoice.CONTROLLER))

    @Test fun backIsSteadyOnTheOdin() = backIsSteady(base, KeyEvent.KEYCODE_BUTTON_B)
    @Test fun backIsSteadyWithTheKeyboardUp() = backIsSteady(base.copy(showPreview = true), KeyEvent.KEYCODE_BUTTON_B)
    @Test @Config(sdk = [34], qualifiers = "w480dp-h312dp-land-xhdpi") fun backIsSteadyOnASmallScreen() = backIsSteady(base.copy(picture = PictureChoice.AUTO), KeyEvent.KEYCODE_BUTTON_B)
    @Test @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi") fun backIsSteadyOnAPhone() = backIsSteady(base.copy(picture = PictureChoice.AUTO), KeyEvent.KEYCODE_BUTTON_B)
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun backIsSteadyWithARemote() = backIsSteady(base.copy(picture = PictureChoice.REMOTE), KeyEvent.KEYCODE_BACK)
}
