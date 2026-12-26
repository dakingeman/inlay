package com.example.gridime

import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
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
import java.time.Duration

/** U25: Settings one step deeper. Doors open with A, B goes back one step to the same door, and nothing gets stuck behind one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class DoorsTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    @After fun reset() { JobHints.resetForCheck() }
    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = PictureChoice.HANDHELD, language2 = Language.GERMAN)
    private val kinds = mapOf("handheld" to base, "two sticks" to base.copy(split = true, twoStick = true),
        "vertical" to base.copy(picture = PictureChoice.VERTICAL), "remote" to base.copy(picture = PictureChoice.REMOTE),
        "clear + retro" to base.copy(retroUnlocked = true, toneIndex = Palette.tones.indexOfFirst { it.clear }))

    private fun open(s: KeyboardSettings): SettingsActivity {
        s.save(context); return Robolectric.buildActivity(SettingsActivity::class.java).setup().get().also { idle(800) }
    }
    private fun field(a: SettingsActivity, n: String) = SettingsActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(a)
    private fun door(a: SettingsActivity) = field(a, "currentDoor") as String?
    private fun page(a: SettingsActivity) = field(a, "currentPage") as Int
    @Suppress("UNCHECKED_CAST") private fun rows(a: SettingsActivity) = field(a, "focusableRows") as List<SettingRow>
    private fun focused(a: SettingsActivity) = (a.window.decorView.findFocus() as? SettingRow)?.rowTitle
    private fun bar(a: SettingsActivity) = ControlBar::class.java.getDeclaredField("groups").apply { isAccessible = true }.get(field(a, "controlBar")).toString()
    private fun press(a: SettingsActivity, code: Int) {
        val t = SystemClock.uptimeMillis()
        a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0)); idle(40)
        a.dispatchKeyEvent(KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0)); idle(500)
    }
    private val tabs = 6

    /** On every kind of device, every door: A opens it on its first row, B lands on the door again, LB and RB still change tab. */
    @Test fun everyDoorOpensAndLeadsBack() {
        for ((kind, s) in kinds) {
            val a = open(s)
            for (p in 0 until tabs) for (d in a.doorsForCheck(p)) {
                a.tabsForCheck(p); idle(200)
                rows(a).first { it.rowTitle == d }.requestFocusFromTouch(); idle(100)
                press(a, KeyEvent.KEYCODE_DPAD_CENTER)
                assertEquals("$kind: A opens $d", d, door(a)); assertTrue("$kind: $d has rows", rows(a).isNotEmpty())
                assertTrue("$kind: the bar says B goes back: ${bar(a)}", "Close" !in bar(a) && "ack" in bar(a))
                @Suppress("UNCHECKED_CAST") val groups = field(a, "sectionStarts") as List<Int>
                if (s.picture != PictureChoice.REMOTE) assertEquals("$kind: Jump only where there's somewhere to jump to, in $d", groups.size > 1, "Jump" in bar(a))
                assertEquals("$kind: $d starts on its first row", rows(a).first().rowTitle, focused(a))
                press(a, KeyEvent.KEYCODE_BUTTON_R1); assertEquals("$kind: RB leaves $d for the next tab", (p + 1) % tabs to null, page(a) to door(a))
                a.tabsForCheck(p, d); idle(200)
                press(a, if (s.picture == PictureChoice.REMOTE) KeyEvent.KEYCODE_BACK else KeyEvent.KEYCODE_BUTTON_B)
                assertEquals("$kind: back from $d", p to null, page(a) to door(a)); assertEquals("$kind: on the door again", d, focused(a))
                assertFalse("$kind: Settings is still open", a.isFinishing); assertTrue("Close" in bar(a))
            }
            press(a, KeyEvent.KEYCODE_BUTTON_B); idle(300); assertTrue("$kind: B on a tab closes", a.isFinishing)
        }
    }

    /** A setting that rebuilds the page keeps you behind the door, on the row you're on. */
    @Test fun changingASettingKeepsYouBehindTheDoor() {
        val a = open(base)
        for ((row, d) in listOf("Second language" to "More languages", "TV mode" to "Keys and layout", "Button icons" to "Button layout", "Custom colour" to "Your own colour")) {
            a.rowForCheck(row); idle(300); assertEquals(d, door(a))
            press(a, KeyEvent.KEYCODE_DPAD_RIGHT)
            assertEquals("$row changed: still behind $d", d, door(a)); assertEquals(row, focused(a))
        }
        a.finish(); idle(200)
    }

    /** Every quiet row that says "do this first" leads to that row, whichever door it's behind. */
    @Test fun everyQuietRowLeadsSomewhere() {
        for ((kind, s) in kinds + ("one language" to base.copy(language2 = null, rightStick = false, undoCombo = false))) {
            val a = open(s)
            for (p in 0 until tabs) for (d in listOf(null) + a.doorsForCheck(p)) {
                a.tabsForCheck(p, d); idle(100)
                for (name in rows(a).filter { it is LockedRow && it.isClickable }.map { it.rowTitle }) {
                    a.tabsForCheck(p, d); idle(100)
                    val row = rows(a).first { it.rowTitle == name } as LockedRow
                    if (LockedRow::class.java.getDeclaredField("onUnlock").apply { isAccessible = true }.get(row) == null) continue
                    row.performClick(); idle(1500)
                    assertNotNull("$kind: $name leads to a row", focused(a)); assertTrue("$kind: $name leads somewhere else, not to itself", focused(a) != name)
                }
            }
            a.finish(); idle(200)
        }
    }

    /** An Undo made on a page is over once you leave it. */
    @Test fun leavingADoorEndsItsUndo() {
        val a = open(base.withJobMap(JobMap.DEFAULT.with(Job.DELETE, KeyEvent.KEYCODE_BUTTON_L1), null))
        a.rowForCheck(ButtonRemap.RESET_ROW); idle(300); press(a, KeyEvent.KEYCODE_DPAD_CENTER)
        assertNotNull(field(a, "putBack")); press(a, KeyEvent.KEYCODE_BUTTON_B); assertEquals(null, field(a, "putBack"))
        a.finish(); idle(200)
    }

    @Test fun theDoorsSayWhatIsSet() {
        val a = open(base.copy(holdAccents = false, autoCaps = false).withJobMap(JobMap.DEFAULT.with(Job.DELETE, KeyEvent.KEYCODE_BUTTON_L1), null))
        fun value(d: String): String { a.rowForCheck(d); idle(100); val r = rows(a).first { it.rowTitle == d }
            fun words(v: android.view.View): List<String> = (v as? android.widget.TextView)?.let { listOf(it.text.toString()) } ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).flatMap { words(g.getChildAt(it)) } }.orEmpty()
            return words(r).last() }
        assertEquals("Handheld", value("Your controller")); assertEquals("A types", value("Button layout")); assertEquals("2 moved", value("What each button does"))
        assertEquals("Medium", value("Sticks and D-pad")); assertEquals("Deutsch", value("More languages")); assertEquals("2 off", value("Writing help"))
        a.finish(); idle(200)
    }
}
