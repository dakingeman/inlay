package com.example.gridime

import android.graphics.RectF
import android.view.KeyEvent
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowBuild

/**
 * A handheld with two built-in screens (Emre, 26 Dec 2026: "button mapping all the animations … all of that still works").
 * Android decides which screen the keyboard is on; when that changes it ends the keyboard and starts it again on the other
 * one (InputMethodManagerService, Android 13). That is what [on] does here, from the big screen to the small one and back, with
 * a button still held. The screens are pretend: the Thor's and the Duo's sizes were
 * read out on real ones (github.com/stormpanda/better-dual-screen-assistant, docs/devices); the others' density is a guess.
 * What a real one has to show: which screen the maker's own firmware picks, its pin button, touch and speed.
 */
class TwoScreenHandheldTest : RealKeyboard() {
    private val top = "w833dp-h468dp-land-369dpi"                                                   // AYN Thor and Retroid Pocket Duo: 1920 x 1080
    private val lower = listOf("w538dp-h468dp-land-369dpi", "w640dp-h480dp-land-xhdpi",             // read out on a Thor (1240 x 1080) and a Duo (1280 x 960)
        "w512dp-h384dp-land-xhdpi", "w640dp-h480dp-land-mdpi", "w480dp-h360dp-land-xhdpi")          // the pixels of a Pocket DS, an RG DS and an RG DDS; the density is a guess
    private val bad = linkedSetOf<String>()
    private fun check(ok: Boolean, what: String) { if (!ok) bad += what }

    private val ways = listOf("Normal" to base, "Split" to base.copy(split = true), "Two sticks" to base.copy(split = true, twoStick = true),
        "Fewer keys" to base.copy(leanKeys = true), "Largest" to base.copy(sizeLevel = 2)).map { (n, s) -> n to s.copy(picture = PictureChoice.AUTO) }

    /** The keyboard ends where it is and starts on a screen like [screen]. */
    private fun on(screen: String, s: KeyboardSettings) {
        if (made) { service.onFinishInputView(true); service.onDestroy() }
        RuntimeEnvironment.setQualifiers(screen); make(); made = true; open(s); idle(900); layOut()
    }
    private var made = false
    private fun thor() { ShadowBuild.setManufacturer("AYN"); ShadowBuild.setBrand("AYN"); ShadowBuild.setModel("Thor"); ShadowBuild.setDevice("thor"); ShadowBuild.setProduct("thor") }
    private fun done() = assertTrue(bad.joinToString("\n"), bad.isEmpty())

    /** Every key inside the keyboard, none on another, never more of the screen than it's allowed. */
    @Test fun everyKeyFitsOnBothScreens() { thor()
        for (low in lower) for ((name, s) in ways) for (screen in listOf(top, low, top)) { on(screen, s); val at = "$name on $screen"
            val all = RectF(0f, 0f, grid.width.toFloat(), grid.height.toFloat()); val boxes = grid.keyBoxesForCheck().map { it.third }.filter { it.width() > 0f }
            check(boxes.size > 20, "$at: ${boxes.size} keys"); check(boxes.all { all.contains(it) }, "$at: a key past the edge")
            check(boxes.indices.none { i -> (i + 1 until boxes.size).any { j -> RectF(boxes[i]).run { intersect(boxes[j]) && width() > 1f && height() > 1f } } }, "$at: keys on top of each other")
            check(grid.height <= context.resources.displayMetrics.heightPixels * 0.8f, "$at: ${grid.height} of ${context.resources.displayMetrics.heightPixels} high")
            check(!grid.isTvMode(), "$at: TV mode"); drawn() }
        done() }

    /** The same device has the same sticks on either screen: two sticks keeps both hands. */
    @Test fun theSticksStayOnBothScreens() { thor()
        for (low in lower) for (screen in listOf(top, low)) { RuntimeEnvironment.setQualifiers(screen)
            val c = Controls.of(context, base.copy(picture = PictureChoice.AUTO)); check(c.sticks, "$screen: no sticks (${c.kind})") }
        for (low in lower) { on(top, ways[2].second); check(grid.twoStickOn, "top: two sticks is off"); on(low, ways[2].second)
            // where the halves fit, both hands are there
            if (grid.splitOnForCheck()) check(grid.twoStickOn, "$low: the halves show, two sticks is off") }
        done() }

    /** Settings offers Split on the Thor's and the Duo's lower screen, so it's there at every size (at Largest on a Thor it wasn't). */
    @Test fun splitStaysAtEverySizeOnTheLowerScreen() { thor()
        for (low in lower.take(2)) for (size in 0..2) { on(low, base.copy(split = true, twoStick = true, sizeLevel = size))
            check(SplitRoom.splitPossible(context, Language.ENGLISH), "$low: Settings doesn't offer Split")
            check(grid.splitOnForCheck() && grid.twoStickOn, "$low, size $size: split ${grid.splitOnForCheck()}, two sticks ${grid.twoStickOn}") }
        done() }

    /** Buttons moved by hand do their new job on both, and one held while the keyboard changes screen isn't stuck there. */
    @Test fun movedButtonsWorkOnBothScreens() { thor(); val start = KeyEvent.KEYCODE_BUTTON_START; val y = KeyEvent.KEYCODE_BUTTON_Y; val r2 = KeyEvent.KEYCODE_BUTTON_R2
        for (low in lower) for ((name, s0) in ways) { val s = s0.withJobMap(JobMap.DEFAULT.with(Job.SPACE, start), "full")
            for (screen in listOf(top, low, top)) { on(screen, s); val at = "$name on $screen"; text.setLength(0); text.append("hello")
                tap(start, 900); check("$text" == "hello ", "$at: Space on START typed \"$text\""); check(keys == 0, "$at: and pressed Enter")
                tap(y, 900); check("$text" == "hello " && keys == 1 || "$text" == "hello \n", "$at: Enter on Y gave \"$text\", $keys keys")
                text.setLength(0); text.append("hello"); tap(KeyEvent.KEYCODE_BUTTON_X, 300); check("$text" != "hello" || keys > 1, "$at: X deletes nothing")
                down(r2); idle(60) } }                                                          // still held as the keyboard ends
        done() }

    /** Every movement runs to its end and stops, and changing how you type goes round on both. */
    @Test fun movementFinishesOnBothScreens() { thor(); val r2 = KeyEvent.KEYCODE_BUTTON_R2; val l3 = KeyEvent.KEYCODE_BUTTON_THUMBL
        for (low in lower) for (screen in listOf(top, low, top)) { on(screen, ways[0].second)
            for (turn in 1..4) { down(r2); idle(60); tap(l3, 20); up(r2)
                for (ms in 0..700 step 16) { layOut(); drawn(); idle(16) }
                idle(1500); layOut(); val at = "$screen, change $turn"
                check(grid.lightForCheck().isEmpty(), "$at: still moving: ${grid.lightForCheck()}")
                check(!grid.splitOnForCheck() || grid.apartForCheck == 1f, "$at: the halves stopped at ${grid.apartForCheck}") } }
        done() }

    /** Hold Enter to send, on both. */
    @Test fun holdEnterSendsOnBothScreens() { thor(); val start = KeyEvent.KEYCODE_BUTTON_START
        val chat = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        val send = android.view.inputmethod.EditorInfo.IME_ACTION_SEND or android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION
        for (low in lower) for ((name, s) in ways.filter { it.first != "Largest" }) for (screen in listOf(top, low)) { on(screen, s); open(s, kind = chat, ime = send); idle(300)
            val hold = GridKeyboardService::class.java.getDeclaredField("enterHold").apply { isAccessible = true }.get(service) as EnterHold
            down(start); check(hold.held, "$name on $screen: Enter isn't held"); idle(1200)
            check(EnterHold::class.java.getDeclaredField("sent").apply { isAccessible = true }.getBoolean(hold), "$name on $screen: held, not sent"); up(start); idle(600) }
        done() }
}
