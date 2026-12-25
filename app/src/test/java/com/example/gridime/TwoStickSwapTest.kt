package com.example.gridime

import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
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

/** Changing buttons in Settings with Two sticks on (U26, Emre's 5A: one set of buttons), pressed on the real page. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class TwoStickSwapTest {
    private val L1 = KeyEvent.KEYCODE_BUTTON_L1; private val L2 = KeyEvent.KEYCODE_BUTTON_L2
    private val X = KeyEvent.KEYCODE_BUTTON_X; private val Y = KeyEvent.KEYCODE_BUTTON_Y; private val B = KeyEvent.KEYCODE_BUTTON_B
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private val pad = 11
    private val two = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = PictureChoice.HANDHELD, split = true, twoStick = true)

    @Before fun pads() { ButtonRoles.setForCheck(false); JobHints.resetForCheck(); ButtonRoles.descriptorOf = { "full" }; ButtonRoles.missingFor = { emptySet() }; ButtonRoles.hasRightStickFor = { true } }
    @After fun reset() { ButtonRoles.descriptorOf = null; ButtonRoles.missingFor = null; ButtonRoles.hasRightStickFor = null; ButtonRoles.setForCheck(false); JobHints.resetForCheck() }

    private fun <T : View> views(v: View, type: Class<T>): List<T> = (if (type.isInstance(v)) listOf(type.cast(v)!!) else emptyList()) +
        ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it), type) } } ?: emptyList())
    private fun rows(a: SettingsActivity) = views(a.window.decorView, SettingRow::class.java)
    private fun row(a: SettingsActivity, name: String) = rows(a).first { it.rowTitle == name }
    private fun jobRow(a: SettingsActivity, job: Job) = views(a.window.decorView, ButtonMapRow::class.java).first { it.job == job.defaultButton }
    private fun says(a: SettingsActivity) = views(a.window.decorView, JobLines::class.java).first().says
    private fun saved() = KeyboardSettings.load(context)
    private fun open(s: KeyboardSettings): SettingsActivity {
        s.save(context)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(600)
        a.tabsForCheck(SettingsActivity::class.java.getDeclaredMethod("getButtonsIndex").apply { isAccessible = true }.invoke(a) as Int, SettingsActivity.WHAT_BUTTONS_DO); idle(300)
        press(a, KeyEvent.KEYCODE_DPAD_DOWN); return a
    }
    private fun press(a: SettingsActivity, code: Int) {
        val t = SystemClock.uptimeMillis()
        a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, 0, pad, 0)); idle(40)
        a.dispatchKeyEvent(KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0, 0, pad, 0)); idle(320)
    }
    private fun pull(a: SettingsActivity, value: Float) {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0 })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { setAxisValue(MotionEvent.AXIS_LTRIGGER, value) }); val t = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(t, t, MotionEvent.ACTION_MOVE, 1, props, coords, 0, 0, 1f, 1f, pad, 0, InputDevice.SOURCE_JOYSTICK, 0)
        a.dispatchGenericMotionEvent(e); e.recycle(); idle(20)
    }

    /** Every job with every button, from the default and from a shuffled set: what the screen says happens, and Undo brings the saved set back. */
    private fun everyPick(preset: TwoStickPreset) {
        val shuffled = JobMap.of(Job.MAPPABLE.zip(JobMap.BUTTONS.shuffled(java.util.Random(5))).toMap())
        for (start in listOf(JobMap.DEFAULT, shuffled)) {
            val a = open(two.copy(twoStickPreset = preset).withJobMap(start, "full")); val halves = JobMap.halfButtons(preset)
            for (job in Job.MAPPABLE - Job.CURSOR_LEFT - Job.CURSOR_RIGHT) for (button in JobMap.BUTTONS) {
                val screen = saved().twoStickMapFor("full"); val where = "$preset $start: ${job.label} on $button"
                val r = jobRow(a, job); r.requestFocusFromTouch(); r.performClick(); idle(20); press(a, button)
                if (button in halves) {
                    assertEquals("$where: nothing changes", start, saved().jobMapFor("full")); assertTrue("$where: ${says(a)}", "types the" in says(a)[0] && says(a)[1] == "Press another button")
                    press(a, KeyEvent.KEYCODE_DPAD_DOWN); continue                       // stops waiting
                }
                val now = saved().twoStickMapFor("full")
                assertEquals(where, button, now.buttonFor(job)); if (button == screen.buttonFor(job)) { assertEquals(where, start, saved().jobMapFor("full")); continue }
                val other = screen.jobFor(button)!!
                assertEquals("$where: the other took its place", screen.buttonFor(job), now.buttonFor(other)); assertTrue("$where: ${says(a)}", says(a)[0].startsWith("${other.label} took "))
                for (j in Job.MAPPABLE - job - other) assertEquals("$where: ${j.label} stayed", screen.buttonFor(j), now.buttonFor(j))
                press(a, X); assertEquals("$where: Undo", start, saved().jobMapFor("full"))
            }
            a.finish(); idle(100)
        }
    }
    @Test fun everyPickWithLbAndRb() = everyPick(TwoStickPreset.BUMPERS)
    @Test fun everyPickWithLtAndRt() = everyPick(TwoStickPreset.TRIGGERS)

    /** A borrowed trigger, pulled as a real one: a button and a signal. It says no once, and the next press just works. */
    @Test fun aBorrowedTriggerIsNoDeadEnd() {
        val a = open(two.copy(twoStickPreset = TwoStickPreset.TRIGGERS)); val shift = jobRow(a, Job.SHIFT)
        shift.requestFocusFromTouch(); idle(50); assertEquals("where it is the rest of the time", "RT in Normal and Split", says(a)[0]); assertFalse(shift.moved)
        shift.performClick(); idle(20); pull(a, 0.6f); pull(a, 1f); press(a, L2); pull(a, 0.8f); pull(a, 0f)
        assertEquals(listOf("LT types the left half", "Press another button"), says(a)); assertTrue(saved().jobMapFor("full").isDefault)
        press(a, Y); assertEquals(Y, saved().jobMapFor("full").buttonFor(Job.SHIFT)); assertTrue("the player moved this one", jobRow(a, Job.SHIFT).moved)
        a.finish()
    }

    /** Type each half: both buttons lit, A goes to their choice, B comes back, and only once. */
    @Test fun theWayToTheirChoiceAndBack() {
        val a = open(two); val card = row(a, "Type each half") as BorrowedRow
        card.requestFocusFromTouch(); idle(50); assertEquals(listOf("LB types the left half", "RB types the right half"), says(a))
        card.performClick(); idle(900); val choice = row(a, SettingsActivity.TWO_STICK_BUTTONS_ROW); choice.requestFocusFromTouch()
        choice.performClick(); idle(400); assertEquals(TwoStickPreset.TRIGGERS, saved().twoStickPreset)
        assertTrue(views(row(a, SettingsActivity.TWO_STICK_BUTTONS_ROW), android.widget.TextView::class.java).any { it.text.toString() == "Symbols and Shift move to LB and RB" })
        press(a, B); idle(600); assertEquals("and it follows the choice", "LT types the left half", (row(a, "Type each half") as BorrowedRow).says[0])
        press(a, B); idle(600); assertTrue("one step up: the Buttons tab", rows(a).any { it.rowTitle == SettingsActivity.WHAT_BUTTONS_DO }); assertFalse(a.isFinishing)
        a.finish()
    }

    /** Replay the tour brings the keyboard's own first tips back. */
    @Test fun replayBringsTheFirstTipsBack() {
        FirstTips.ALL.forEach { java.io.File(context.filesDir, it).createNewFile() }
        val a = open(two); a.rowForCheck("Replay the tour"); row(a, "Replay the tour").performClick(); idle(100)
        assertTrue(FirstTips.ALL.none { java.io.File(context.filesDir, it).exists() }); a.finish()
    }
}
