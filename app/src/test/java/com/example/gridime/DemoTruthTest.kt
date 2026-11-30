package com.example.gridime

import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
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
 * WHAT YOU SEE IS WHAT HAPPENS, on every page of the tour and What's new (Odin test, 30 Oct 2026: "really" was on show
 * while "republic" was typed). Every page plays for [PLAY_MS] on every device and button style, and the keyboard reports
 * ([KeyGridView.truthCheck]) anything the screen doesn't show:
 *  - a key pressed, or an accent kept, while the highlight on screen is somewhere else
 *  - a word taken that isn't on show, or R3 taking a word that isn't the first one
 *  - a word taken less than [KeyGridView]'s WORD_SEEN_MS after it showed
 * A new What's new page is checked by this the moment it's added: nothing to write for it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w827dp-h412dp-land-xhdpi")
class DemoTruthTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun play(pic: PictureChoice, style: ButtonStyle, sticks: Boolean, whatsNew: Boolean, problems: MutableSet<String>, map: JobMap? = null) {
        val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, buttonStyle = style, picture = pic, verticalSticks = sticks)
        (if (map == null) base else base.withJobMap(map, "pad-a")).save(context)
        JobHints.resetForCheck(); if (map != null) JobHints.setControllerForCheck("pad-a")      // the controller in hand has the mapping
        val ctl = Robolectric.buildActivity(TutorialActivity::class.java,
            Intent(context, TutorialActivity::class.java).putExtra(TutorialActivity.EXTRA_WHATS_NEW, whatsNew)).setup()
        val t = ctl.get()
        val pages = t.pageCheck()
        var page = 0
        t.watchTruth { problems += "$pic${if (sticks) "+sticks" else ""}, $style, ${if (whatsNew) "What's new" else "tour"} \"${pages[page].first}\": $it" }
        val frame = android.graphics.Canvas(android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888))
        for (p in pages.indices) {
            page = p
            // Played in frames, as on a screen: the keyboard is drawn every [FRAME_MS]
            var played = 0L
            while (played < PLAY_MS) { idle(FRAME_MS); played += FRAME_MS; t.drawDemoForCheck(frame) }
            if (p < pages.lastIndex) { val n = SystemClock.uptimeMillis(); t.dispatchKeyEvent(KeyEvent(n, n, 0, KeyEvent.KEYCODE_BUTTON_A, 0)); t.dispatchKeyEvent(KeyEvent(n, n, 1, KeyEvent.KEYCODE_BUTTON_A, 0)) }
        }
        ctl.pause().stop().destroy()
    }

    private fun check(cases: List<Triple<PictureChoice, ButtonStyle, Boolean>>, map: JobMap? = null) {
        val problems = linkedSetOf<String>()
        for ((pic, style, sticks) in cases) for (whatsNew in listOf(false, true)) play(pic, style, sticks, whatsNew, problems, map)
        JobHints.resetForCheck()
        problems.forEach { println("PROBLEM $it") }
        assertTrue("${problems.size} problems:\n" + problems.take(40).joinToString("\n"), problems.isEmpty())
    }

    @Test fun handheldEveryStyle() = check(ButtonStyle.values().map { Triple(PictureChoice.HANDHELD, it, false) })
    @Test fun otherDevices() = check(listOf(Triple(PictureChoice.VERTICAL, ButtonStyle.SWITCH, false), Triple(PictureChoice.VERTICAL, ButtonStyle.XBOX, true),
        Triple(PictureChoice.CONTROLLER, ButtonStyle.PLAYSTATION, false), Triple(PictureChoice.REMOTE, ButtonStyle.XBOX, false)))

    /** 1.4: with the buttons mapped (Delete on LB, Shift on Y, Symbols on RB, Select text on LT) the acted-out pages still show what happens. */
    @Test fun mappedHandheld() = check(listOf(Triple(PictureChoice.HANDHELD, ButtonStyle.XBOX, false)),
        JobMap.DEFAULT.with(Job.DELETE, KeyEvent.KEYCODE_BUTTON_L1).with(Job.SHIFT, KeyEvent.KEYCODE_BUTTON_Y)
            .with(Job.SYMBOLS, KeyEvent.KEYCODE_BUTTON_R1).with(Job.SELECT_TEXT, KeyEvent.KEYCODE_BUTTON_L2))

    companion object { const val PLAY_MS = 24_000L; const val FRAME_MS = 50L }
}
