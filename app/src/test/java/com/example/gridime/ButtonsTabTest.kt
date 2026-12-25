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
 * the twelve jobs in one list (each once), a mark on moved ones, two lines under the picture about the row you're on
 * (its combinations are there), X to undo, and "Put all back" quiet until something has moved. A remote keeps its TV guide.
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

    private fun open(s: KeyboardSettings, door: String? = SettingsActivity.WHAT_BUTTONS_DO): SettingsActivity {
        s.save(context)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(600)
        val i = SettingsActivity::class.java.getDeclaredMethod("getButtonsIndex").apply { isAccessible = true }.invoke(a) as Int
        a.tabsForCheck(i, door); idle(500)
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

    private val order = listOf("Type", "Space", "Delete", "Enter", "Shift", "Symbols", "Cursor left", "Cursor right", "Take suggestion", "Select text", "Change size", "Close")
    private fun field(a: SettingsActivity, n: String) = SettingsActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(a)
    private fun focused(a: SettingsActivity) = (field(a, "focusableRows") as List<*>).map { it as SettingRow }.first { it.hasFocus() }
    /** What the two lines under the picture say, with the buttons' names. */
    private fun lines(a: SettingsActivity) = (field(a, "jobLines") as JobLines).let { if (it.visibility == View.VISIBLE) it.says else emptyList() }
    private fun toTop(a: SettingsActivity) { ButtonRoles.setupFor(11); ((field(a, "focusableRows") as List<*>).first() as View).requestFocusFromTouch(); idle(200) }

    @Test fun oneListEveryJobOnce() {
        val a = open(base.copy(picture = PictureChoice.HANDHELD)); val g = groups(a)
        assertEquals(listOf(SettingsActivity.PICK_SECTION to order, "" to listOf(ButtonRemap.RESET_ROW)), g)
        assertEquals("every job once", Job.MAPPABLE.map { it.defaultButton!! }.sorted(), views(content(a), ButtonMapRow::class.java).map { it.job }.sorted())
        val all = g.flatMap { it.second }; assertEquals("nothing twice", all.size, all.toSet().size)
        a.finish(); idle(200)
    }

    /** Up and Down alone reach every job and every combination, and the picture never moves while the lines under it change. */
    @Test fun upAndDownReachEveryJobAndCombinationAndThePictureStaysPut() {
        val a = open(base.copy(picture = PictureChoice.HANDHELD)); toTop(a)
        val picture = field(a, "guidePicture") as View
        fun place(): List<Int> { val l = IntArray(2); picture.getLocationInWindow(l); return listOf(l[0], l[1], picture.width, picture.height) }
        val at = place(); val said = mutableMapOf(focused(a).rowTitle to lines(a))
        repeat(order.size) {
            press(a, KeyEvent.KEYCODE_DPAD_DOWN); said[focused(a).rowTitle] = lines(a)
            assertEquals("the picture stays put on ${focused(a).rowTitle}", at, place())
        }
        for (j in order) assertTrue("$j is reached and says something: ${said[j]}", !said[j].isNullOrEmpty())
        for (combo in Combo.values()) assertTrue("${combo.label} is under ${combo.then.label}: ${said[combo.then.label]}", said.getValue(combo.then.label).any { it.endsWith(combo.label) })
        assertTrue("a row that isn't a job has no lines", said.getValue(ButtonRemap.RESET_ROW).isEmpty())
        repeat(order.size) { press(a, KeyEvent.KEYCODE_DPAD_UP) }
        assertEquals("and up again", "Type", focused(a).rowTitle); assertEquals(at, place())
        a.finish(); idle(200)
    }

    @Test fun xTakesBackTheChangeJustMadeThenPutsAJobBack() {
        val a = open(base.copy(picture = PictureChoice.HANDHELD)); toTop(a)
        val X = KeyEvent.KEYCODE_BUTTON_X; fun map() = KeyboardSettings.load(context).jobMapFor("pad-a")
        repeat(2) { press(a, KeyEvent.KEYCODE_DPAD_DOWN) }; assertEquals("Delete", focused(a).rowTitle)
        press(a, X); assertTrue("X does nothing to a job on its own button", map().isDefault)
        press(a, KeyEvent.KEYCODE_BUTTON_A); assertEquals(listOf("Press the new button", "D-pad Cancel"), lines(a))
        press(a, L1, wait = 400); assertEquals("Delete stays under your thumb", "Delete", focused(a).rowTitle)
        assertEquals(listOf("Cursor left took {X}", "{X} Undo"), lines(a))
        press(a, KeyEvent.KEYCODE_BUTTON_A); press(a, KeyEvent.KEYCODE_BUTTON_Y, wait = 400)      // a second change: X takes back only that one
        press(a, X, wait = 400); assertEquals("back to LB, not all the way", L1, map().buttonFor(Job.DELETE))
        press(a, KeyEvent.KEYCODE_DPAD_DOWN); press(a, KeyEvent.KEYCODE_DPAD_UP)
        assertTrue("moved on: its own words again", lines(a).any { it.endsWith("Undo") && "+" in it })
        // Put back by hand, with the button itself: X still takes that back, as the line under the picture says
        press(a, KeyEvent.KEYCODE_BUTTON_A); press(a, X, wait = 400); assertTrue(map().isDefault)
        assertTrue(lines(a).last() == "{X} Undo")
        press(a, X, wait = 400); assertEquals("X does what the line says", L1, map().buttonFor(Job.DELETE))
        press(a, KeyEvent.KEYCODE_DPAD_DOWN); press(a, KeyEvent.KEYCODE_DPAD_UP)
        press(a, X, wait = 400); assertTrue("X puts a moved job back on its own button", map().isDefault)
        a.finish(); idle(200)
    }

    @Test fun putAllBackCanBeUndone() {
        val moved = JobMap.DEFAULT.with(Job.DELETE, L1).with(Job.SHIFT, KeyEvent.KEYCODE_BUTTON_Y)
        val a = open(base.copy(picture = PictureChoice.HANDHELD).withJobMap(moved, "pad-a")); toTop(a)
        fun reset() = views(content(a), ActionRow::class.java).first { it.rowTitle == ButtonRemap.RESET_ROW }
        fun map() = KeyboardSettings.load(context).jobMapFor("pad-a")
        reset().performClick(); idle(300); assertTrue(map().isDefault)
        reset().performClick(); idle(300); assertEquals("exactly as it was", moved.save(), map().save())
        a.finish(); idle(200)
    }

    /** An Undo belongs to the controller it was made on: picking up another one never writes the first one's buttons to it. */
    @Test fun undoStaysWithItsOwnController() {
        val moved = JobMap.DEFAULT.with(Job.DELETE, L1)
        fun map(pad: String) = KeyboardSettings.load(context).jobMapFor(pad)
        val a = open(base.copy(picture = PictureChoice.HANDHELD).withJobMap(moved, "pad-a")); toTop(a)
        fun reset() = views(content(a), ActionRow::class.java).first { it.rowTitle == ButtonRemap.RESET_ROW }
        reset().performClick(); idle(300); assertTrue(map("pad-a").isDefault)
        ButtonRoles.setupFor(12); press(a, KeyEvent.KEYCODE_DPAD_DOWN, device = 12, wait = 300)
        reset().performClick(); idle(300); assertTrue("Put all back's Undo wrote A's buttons to B", map("pad-b").isDefault)
        // and a change on A isn't B's to undo
        ButtonRoles.setupFor(11); press(a, KeyEvent.KEYCODE_DPAD_DOWN, wait = 300)
        views(content(a), ButtonMapRow::class.java).first { it.rowTitle == "Delete" }.requestFocusFromTouch(); idle(200)
        press(a, KeyEvent.KEYCODE_BUTTON_A); press(a, L1, wait = 400); assertEquals(L1, map("pad-a").buttonFor(Job.DELETE))
        ButtonRoles.setupFor(12); press(a, KeyEvent.KEYCODE_BUTTON_X, device = 12, wait = 400)
        assertEquals("A keeps its change", L1, map("pad-a").buttonFor(Job.DELETE)); assertTrue(map("pad-b").isDefault)
        a.finish(); idle(200)
    }

    /** No room for the picture beside the list: the rows say it themselves. */
    @Test @Config(sdk = [34], qualifiers = "w480dp-h312dp-land-xhdpi") fun onASmallScreenTheRowsSayIt() {
        val a = open(base.copy(picture = PictureChoice.HANDHELD))
        for (r in views(content(a), ButtonMapRow::class.java)) assertTrue("${r.rowTitle} has a second line", views(r, TextView::class.java).size > 1 || views(r, BadgeLineView::class.java).size > 1)
        assertTrue("and nothing under the picture", lines(a).isEmpty())
        a.finish(); idle(200)
    }

    @Test fun theHeaderNamesTheControllerInHand() {
        val a = open(base.copy(picture = PictureChoice.CONTROLLER), door = null)
        fun header() = views(content(a), PageHeader::class.java).single().title
        assertEquals("Buttons for your controller", header())
        val words = views(content(a), TextView::class.java).map { it.text.toString() }
        assertTrue("no explaining line under the header: $words", words.none { it.startsWith("Pick a job") || it.contains("lights up the row") })
        ButtonRoles.setupFor(11); press(a, KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals("Buttons for Test Pad One", header())
        press(a, KeyEvent.KEYCODE_DPAD_DOWN, device = 12)
        assertEquals("another controller picked up: its name, even with the same buttons", "Buttons for Test Pad Two", header())
        a.finish(); idle(200)
    }

    /** The Odin 2 Portal's own buttons call themselves "Xbox Wireless Controller" (read off the device, 25 Dec 2026). */
    @Test fun aHandheldIsCalledByItsOwnName() {
        fun header(s: KeyboardSettings): String { val a = open(s, door = null); ButtonRoles.setupFor(11); press(a, KeyEvent.KEYCODE_DPAD_DOWN)
            return views(content(a), PageHeader::class.java).single().title.also { a.finish(); idle(200) } }
        val name = ButtonRoles.nameFor; val model = android.os.Build.MODEL
        try {
            ButtonRoles.nameFor = { "Xbox Wireless Controller" }
            assertEquals("a real controller on a phone keeps its name", "Buttons for Xbox Wireless Controller", header(base.copy(picture = PictureChoice.AUTO)))
            assertEquals("a handheld Inlay doesn't know: nothing it can't be sure of", "Buttons for your controller", header(base.copy(picture = PictureChoice.HANDHELD)))
            org.robolectric.shadows.ShadowBuild.setModel("Odin2 Portal")
            for (n in 0..1) { DevicePicture.padsForCheck = n; for (p in listOf(PictureChoice.AUTO, PictureChoice.HANDHELD)) assertEquals("Buttons for Odin2 Portal", header(base.copy(picture = p))) }
            DevicePicture.padsForCheck = 2
            assertEquals("a second controller is connected: it could be either", "Buttons for your controller", header(base.copy(picture = PictureChoice.AUTO)))
        } finally { ButtonRoles.nameFor = name; DevicePicture.padsForCheck = null; org.robolectric.shadows.ShadowBuild.setModel(model) }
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
        assertTrue("it says it's waiting", views(delete, TextView::class.java).any { it.text.toString() == "Waiting" })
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
        val few = open(base.copy(picture = PictureChoice.HANDHELD, language2 = null, undoCombo = false)); toTop(few)
        for ((name, combo) in listOf("Delete" to "Undo", "Symbols" to "Next language")) {
            views(content(few), ButtonMapRow::class.java).first { it.rowTitle == name }.requestFocusFromTouch(); idle(200)
            assertTrue("$name: $combo isn't on, so it isn't promised: ${lines(few)}", lines(few).isNotEmpty() && lines(few).none { it.endsWith(combo) })
        }
        few.finish(); idle(200)
    }

    @Test fun theStickRowsComeOnlyWithTheRightStick() {
        val on = open(base.copy(picture = PictureChoice.HANDHELD), door = "Sticks and D-pad")
        assertTrue("the stick rows are there", "Go to the start or end" in groups(on).last().second.map { it.substringBefore(" · ") })
        on.finish(); idle(200)
        val off = open(base.copy(picture = PictureChoice.HANDHELD, rightStick = false), door = "Sticks and D-pad")
        assertTrue("and one quiet row (not three live ones) when the right stick isn't moving the cursor", groups(off).last().second.none { it.startsWith("Go to the start") })
        assertTrue(views(content(off), LockedRow::class.java).any { it.rowTitle == "Move the cursor with the stick" })
        off.finish(); idle(200)
    }

    @Test fun aRemoteKeepsItsGuideAndHasNoJobsToMove() {
        val a = open(base.copy(picture = PictureChoice.REMOTE))
        val g = groups(a)
        assertEquals(listOf("", "TV remote"), g.map { it.first })
        assertEquals(listOf("Your controller", "Try your buttons", "Arrow speed"), g[0].second)
        assertTrue(views(content(a), ButtonMapRow::class.java).isEmpty())
        assertTrue("no header about a controller's buttons", views(content(a), PageHeader::class.java).isEmpty())
        a.finish(); idle(200)
    }
}
