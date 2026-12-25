package com.example.gridime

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

/** U27: how long a letter is held before its accents take over, at each of the five steps. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class AccentHoldTimeTest {
    private val looper get() = shadowOf(android.os.Looper.getMainLooper())
    /** Task by task: idleFor runs a whole animation at once. */
    private fun idle(ms: Long) {
        val end = android.os.SystemClock.uptimeMillis() + ms
        while (true) { val next = looper.nextScheduledTaskTime.toMillis(); if (next == 0L || next > end) break; looper.runOneTask() }
        (end - android.os.SystemClock.uptimeMillis()).let { if (it > 0) org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(it)) }
    }

    /** What is in the box after holding e for [ms]. */
    private fun held(step: Int, ms: Long, key: String = "e"): String {
        val host = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val frame = android.widget.FrameLayout(host); host.setContentView(frame); val v = KeyGridView(host); var text = ""
        v.applySettings(KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, accentHold = step))
        v.listener = object : KeyGridView.Listener {
            override fun onText(t: String) { text += t }; override fun onDelete() {}; override fun onEnter() {}
            override fun onTool(tool: Tool) {}; override fun onClip(index: Int) {}
            override fun onReplaceLast(expected: String, replacement: String): Boolean { text = text.dropLast(expected.length) + replacement; return true }
        }
        frame.addView(v, android.widget.FrameLayout.LayoutParams(-1, -2)); idle(500)
        repeat(30) { if (v.stepTowards(key) == true) return@repeat }; idle(300)
        v.pressA(); idle(ms); v.releaseA(); idle(600)
        return text
    }

    private fun everyStep() {
        for (step in 0..4) {
            val at = 350L + 100 * step
            assertEquals("step $step, let go early: the plain letter", "e", held(step, at - 40))
            val late = held(step, at + 40); assertTrue("step $step, held long enough: its accent, not $late", late.length == 1 && late != "e")
        }
    }
    @Test fun eachStepTakesItsTime() = everyStep()
    @Test fun andTheSameWithoutAnimations() {
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.java).invoke(null, 0f)
        try { assertTrue(!android.animation.ValueAnimator.areAnimatorsEnabled()); everyStep() }
        finally { android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.java).invoke(null, 1f) }
    }

    @Test fun savedAndOddValuesAreSafe() {
        val c = RuntimeEnvironment.getApplication()
        assertEquals("nobody's typing changes on update", 0, KeyboardSettings().accentHold)
        KeyboardSettings(accentHold = 3).save(c); assertEquals(3, KeyboardSettings.load(c).accentHold)
        for (odd in listOf(9, -1)) { KeyboardSettings(accentHold = odd).save(c); assertEquals(0, KeyboardSettings.load(c).accentHold) }
    }

    /** The row is there only while Hold for accents is on, and never for a remote. */
    @Test fun theRowComesWithHoldForAccents() {
        fun rows(s: KeyboardSettings): List<String> {
            s.save(RuntimeEnvironment.getApplication()); val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(500)
            a.tabsForCheck(3, "Writing help"); idle(300)
            @Suppress("UNCHECKED_CAST") val r = (SettingsActivity::class.java.getDeclaredField("focusableRows").apply { isAccessible = true }.get(a) as List<SettingRow>).map { it.rowTitle }
            a.finish(); idle(200); return r
        }
        val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false)
        assertEquals(listOf("Hold for accents", "Accent hold time"), rows(base).take(2))
        assertTrue("Accent hold time" !in rows(base.copy(holdAccents = false)))
        assertTrue("Accent hold time" !in rows(base.copy(picture = PictureChoice.REMOTE)))
    }
}
