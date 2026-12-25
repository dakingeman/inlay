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
import org.junit.Assert.assertTrue
import org.junit.Before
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
 * The Buttons tab (1.4 regroup): the controller in hand named in the header, the picture lighting the focused job,
 * the twelve jobs in four short groups (each once), a mark on moved ones, only the combinations that apply, and
 * "Reset this controller" quiet until something has moved. A remote keeps its TV guide.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class ButtonsTabTest {
    private val L1 = KeyEvent.KEYCODE_BUTTON_L1
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Before fun pads() {
        ButtonRoles.descriptorOf = { id -> if (id == 11) "pad-a" else if (id == 12) "pad-b" else null }
        ButtonRoles.nameFor = { d -> mapOf("pad-a" to "Test Pad One", "pad-b" to "Test Pad Two")[d] }
        ButtonRoles.setForCheck(false); JobHints.resetForCheck()
    }
    @After fun reset() { ButtonRoles.descriptorOf = null; ButtonRoles.nameFor = null; ButtonRoles.setForCheck(false); JobHints.resetForCheck() }

    private val base get() = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, language2 = Language.GERMAN)

    private fun open(s: KeyboardSettings): SettingsActivity {
        s.save(context)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(600)
        val i = SettingsActivity::class.java.getDeclaredMethod("getButtonsIndex").apply { isAccessible = true }.invoke(a) as Int
        a.tabsForCheck(i); idle(500)
        return a
    }
    private fun press(a: android.app.Activity, code: Int, device: Int = 11, wait: Long = 120) {
        val t = SystemClock.uptimeMillis()
        a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, 0, device, 0)); idle(50)
        a.dispatchKeyEvent(KeyEvent(t, t + 50, KeyEvent.ACTION_UP, code, 0, 0, device, 0)); idle(wait)
    }
    private fun <T : View> views(v: View, type: Class<T>): List<T> =
        (if (type.isInstance(v)) listOf(type.cast(v)!!) else emptyList()) +
            ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it), type) } } ?: emptyList())
    private fun content(a: SettingsActivity) = SettingsActivity::class.java.getDeclaredField("content").apply { isAccessible = true }.get(a) as ViewGroup

    /** The page as drawn: each group's label, and its rows' names. */
    private fun groups(a: SettingsActivity): List<Pair<String, List<String>>> {
        val out = mutableListOf<Pair<String, MutableList<String>>>()
        val c = content(a)
        for (i in 0 until c.childCount) {
            val v = c.getChildAt(i)
            if (v is SectionHeader) out += (v as TextView).text.toString() to mutableListOf()
            else if (v is SettingsCard) { if (out.isEmpty() || out.last().second.isNotEmpty()) out += "" to mutableListOf(); views(v, SettingRow::class.java).forEach { out.last().second += it.rowTitle } }
        }
        return out
    }

    @Test fun theTwelveJobsAreInFourShortGroupsEachOnce() {
        val a = open(base.copy(picture = PictureChoice.HANDHELD))
        val g = groups(a)
        assertEquals("the jobs come first, then Lean keys, then the combinations, then the setup", listOf("Writing", "Capitals and symbols", "Moving and selecting", "Keyboard", "Expert", "Combinations"), g.take(6).map { it.first })
        assertEquals("the expert rows sit after the job groups and before Combinations", listOf("Lean keys", "Two-stick typing"), g[4].second)
        assertEquals(listOf("Type", "Space", "Delete", "Enter", "Take suggestion"), g[0].second)
        assertEquals(listOf("Shift", "Symbols"), g[1].second)
        assertEquals(listOf("Cursor left", "Cursor right", "Select text"), g[2].second)
        assertEquals(listOf("Close", "Keyboard size"), g[3].second)
        for (grp in g.subList(0, 4)) assertTrue("${grp.first} is short", grp.second.size <= 5)
        val rows = views(content(a), ButtonMapRow::class.java)
        assertEquals("every job once", Job.MAPPABLE.map { it.defaultButton!! }.sorted(), rows.map { it.job }.sorted())
        assertEquals("the last section is Setup: Your buttons, Try your buttons, then Reset this controller",
            "Setup" to listOf("Your buttons", "Try your buttons", ButtonRemap.RESET_ROW), g.last())
        a.finish(); idle(200)
    }

    @Test fun theHeaderNamesTheControllerInHand() {
        val a = open(base.copy(picture = PictureChoice.HANDHELD))
        fun header() = views(content(a), PageHeader::class.java).single().title
        assertEquals("Buttons for your controller", header())
        val words = views(content(a), TextView::class.java).map { it.text.toString() }
        assertTrue("no explaining line under the header: $words", words.none { it.startsWith("Pick a job") || it.contains("lights up the row") })
        val picture = SettingsActivity::class.java.getDeclaredField("pictureCaption").apply { isAccessible = true }.get(a) as TextView
        assertTrue("and none under the picture", picture.visibility != View.VISIBLE || picture.text.isEmpty())
        ButtonRoles.setupFor(11); press(a, KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals("Buttons for Test Pad One", header())
        press(a, KeyEvent.KEYCODE_DPAD_DOWN, device = 12)
        assertEquals("another controller picked up: its name, even with the same buttons", "Buttons for Test Pad Two", header())
        a.finish(); idle(200)
    }

    @Test fun movedJobsCarryTheMarkAndResetWakesUp() {
        val moved = JobMap.DEFAULT.with(Job.DELETE, L1)          // a swap: Delete and Cursor left both move
        val a = open(base.copy(picture = PictureChoice.HANDHELD).withJobMap(moved, "pad-a"))
        ButtonRoles.setupFor(11); press(a, KeyEvent.KEYCODE_DPAD_DOWN); idle(200)
        val marked = views(content(a), ButtonMapRow::class.java).filter { r -> views(r, MovedMark::class.java).isNotEmpty() }.map { it.rowTitle }
        assertEquals(listOf("Cursor left", "Delete").sorted(), marked.sorted())
        val reset = views(content(a), ActionRow::class.java).first { it.rowTitle == ButtonRemap.RESET_ROW }
        assertTrue("reset is live", reset.isFocusable && views(reset, ChevronView::class.java).isNotEmpty())
        reset.performClick(); idle(300)
        assertTrue("it puts this controller back", KeyboardSettings.load(context).jobMapFor("pad-a").isDefault)
        assertTrue("and nothing is marked now", views(content(a), MovedMark::class.java).isEmpty())
        val quiet = views(content(a), ActionRow::class.java).first { it.rowTitle == ButtonRemap.RESET_ROW }
        assertTrue("reset is quiet when nothing moved", views(quiet, ChevronView::class.java).isEmpty())
        a.finish(); idle(200)
    }

    @Test fun aJobWaitsForItsButtonThenSwapsAtOnce() {
        val a = open(base.copy(picture = PictureChoice.HANDHELD))
        ButtonRoles.setupFor(11)
        val delete = views(content(a), ButtonMapRow::class.java).first { it.job == Job.DELETE.defaultButton }
        delete.performClick(); idle(50)
        val said = views(delete, TextView::class.java).joinToString(" | ") { it.text }
        assertTrue("it says what to do: $said", "Press the new button · D-pad cancels" in said)
        press(a, L1, wait = 400)
        assertEquals("LB now deletes", L1, KeyboardSettings.load(context).jobMapFor("pad-a").buttonFor(Job.DELETE))
        val after = views(content(a), ButtonMapRow::class.java).first { it.job == Job.DELETE.defaultButton }
        assertEquals("the row shows LB at once", "{L1}", after.buttons)
        assertTrue("and it is marked", views(after, MovedMark::class.java).isNotEmpty())
        a.finish(); idle(200)
    }

    @Test fun thePictureLightsTheButtonOfTheJobYouAreOn() {
        val moved = JobMap.DEFAULT.with(Job.DELETE, L1)
        val a = open(base.copy(picture = PictureChoice.HANDHELD).withJobMap(moved, "pad-a"))
        ButtonRoles.setupFor(11); press(a, KeyEvent.KEYCODE_DPAD_DOWN); idle(200)
        views(content(a), ButtonMapRow::class.java).first { it.job == Job.DELETE.defaultButton }.requestFocusFromTouch(); idle(300)
        val picture = SettingsActivity::class.java.getDeclaredField("guidePicture").apply { isAccessible = true }.get(a) as DevicePictureView
        assertEquals("focus on ${a.window.decorView.findFocus()}", setOf("LB"), picture.held)
        a.finish(); idle(200)
    }

    @Test fun onlyTheCombinationsThatApplyAreShown() {
        val full = open(base.copy(picture = PictureChoice.HANDHELD))
        fun combos(a: SettingsActivity) = a.combosCheck().map { it.first.substringBefore(" · ") }
        assertEquals(listOf("Capital letter", "Next accent", "Quick symbol", "Next language", "Jump word left and right", "Undo"), combos(full))
        full.finish(); idle(200)
        val few = open(base.copy(picture = PictureChoice.HANDHELD, language2 = null, undoCombo = false))
        assertEquals("one language, no undo shortcut: those two have nothing to say yet", listOf("Capital letter", "Next accent", "Quick symbol", "Jump word left and right"), combos(few))
        val quiet = views(content(few), LockedRow::class.java).map { it.rowTitle }
        assertEquals("but they stay on the page as quiet rows, in their place", listOf("Next language", "Undo"), quiet.filter { it in listOf("Next language", "Undo") })
        assertTrue("and none of the single buttons is shown twice",
            views(content(few), GuideRow::class.java).none { it.title.startsWith("Delete") || it.title.startsWith("Shift") || it.title.startsWith("Symbols") || it.title.startsWith("Type") })
        few.finish(); idle(200)
    }

    @Test fun theStickRowsComeOnlyWithTheRightStick() {
        val on = open(base.copy(picture = PictureChoice.HANDHELD))
        assertTrue("Right stick group is there", groups(on).any { it.first == "Right stick" })
        on.finish(); idle(200)
        val off = open(base.copy(picture = PictureChoice.HANDHELD, rightStick = false))
        assertEquals("and one quiet row (not three live ones) when the right stick isn't moving the cursor",
            listOf("Move the cursor with the stick"), groups(off).first { it.first == "Right stick" }.second)
        assertTrue(views(content(off), LockedRow::class.java).any { it.rowTitle == "Move the cursor with the stick" })
        off.finish(); idle(200)
    }

    @Test fun aRemoteKeepsItsGuideAndHasNoJobsToMove() {
        val a = open(base.copy(picture = PictureChoice.REMOTE))
        val g = groups(a)
        assertEquals(listOf("Setup", "TV remote", "Expert"), g.map { it.first })
        assertEquals("on a remote Lean keys is a quiet row", listOf("Lean keys"), g.last().second)
        assertEquals(listOf("Try your buttons"), g[0].second)
        assertTrue(views(content(a), ButtonMapRow::class.java).isEmpty())
        assertTrue("no header about a controller's buttons", views(content(a), PageHeader::class.java).isEmpty())
        a.finish(); idle(200)
    }
}
