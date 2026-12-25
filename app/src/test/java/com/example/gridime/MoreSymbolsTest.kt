package com.example.gridime

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import org.junit.Assert.*
import org.junit.Test

/**
 * Shift on the symbols page swaps the numbers for the symbols that have no other place (1.4), pressed on the real keyboard.
 * Everything is asked by job, never by button name, and every list is read from the app, so a new layout, language, job or
 * preset is checked by itself (Emre, 25 Dec: "the button mapping should never break … for any future update").
 */
abstract class SwapChecks : RealKeyboard() {
    protected val extra = Layouts.symbolRows(KeyLayout.GRID, more = true)[0].joinToString("") { it.label }
    protected val numbers = Layouts.symbolRows(KeyLayout.GRID)[0].joinToString("") { it.label }
    protected fun line() = grid.keyBoxesForCheck().map { it.second }.filter { it.type == KeyType.CHAR }.take(10).joinToString("") { it.label }
    protected fun labels() = grid.keyBoxesForCheck().map { it.second.label }

    /** Every job on every button, on a full controller or one without stick clicks. [part] of [parts]: two test processes share the work. */
    protected fun everyMapping(device: Int, part: Int, parts: Int) { make(); var n = 0; val name = if (device == 11) "full" else "small"
        for (job in Job.MAPPABLE.filterIndexed { i, _ -> i % parts == part }) for (b in JobMap.BUTTONS) {
            if (device == 12 && b in STICK_CLICKS) continue
            val s = base.withJobMap(JobMap.DEFAULT.with(job, b), name); open(s, device = device); val m = s.jobMapFor(name)
            fun has(j: Job) = m.buttonFor(j)?.takeIf { device == 11 || it !in STICK_CLICKS }
            val at = "$name, ${job.label} on $b"; val sh = has(Job.SHIFT) ?: error("$at: no button for Shift"); val sy = has(Job.SYMBOLS) ?: error("$at: no button for Symbols")
            tap(sy); assertEquals(at, numbers, line()); tap(sh); assertEquals("$at: Shift's button swaps", extra, line())
            for (j in Job.MAPPABLE.filter { it !in setOf(Job.SHIFT, Job.SYMBOLS, Job.CLOSE, Job.TYPE, Job.SELECT_TEXT) }) has(j)?.let { tap(it); assertEquals("$at: ${j.label} leaves the line alone", extra, line()) }
            tap(sh); assertEquals("$at: and back", numbers, line()); tap(sh); tap(sy); assertEquals("$at: letters", "LETTERS", grid.page)
            assertFalse("$at: no capital left behind", grid.shiftOn); tap(sh); assertTrue("$at: Shift still makes a capital", grid.shiftOn); tap(sh); tap(sh)
            tap(sy); assertEquals("$at: numbers first again", numbers, line()); n++ }
        assertTrue(n > 0); println("$name: $n mappings") }

    /** Every layout, Number row, Lean, Split, size and kind of box for these languages. */
    protected fun everyLayout(part: Int, parts: Int) { make(); var n = 0; val marks = (33..126).map { it.toChar() }.filter { !it.isLetterOrDigit() }; val v = grid
        fun typed(lang: Language): Set<Char> { val k = v.keyBoxesForCheck().map { it.second }.filter { it.type == KeyType.CHAR || it.type == KeyType.DIGIT }.map { it.label }
            return (k + k.filter { it.length == 1 }.flatMap { Accents.symbolVariants(it[0], lang) ?: Accents.punctuation(it[0]) ?: emptyList() }).joinToString("").toSet() }
        for (lang in Language.values().filterIndexed { i, _ -> i % parts == part }) for (lay in KeyLayout.values()) for (nr in listOf(false, true)) for (lean in listOf(false, true)) for (sp in listOf(false, true)) for (size in 0..2) {
            val s = base.copy(language1 = lang, layout = lay, numberRow = nr, leanKeys = lean, split = sp, sizeLevel = size); v.applySettings(s.forControls(Controls.of(context, s)))
            for (f in FieldKind.values()) { v.setField(f); val at = "$lang $lay numberRow=$nr lean=$lean split=$sp size=$size $f"
                var g = 0; while (!v.onSymbols && g++ < 3) v.toggleLayer(); layOut()
                val a = v.keyBoxesForCheck(); val h = v.height; val before = typed(lang); val foc = v.focusRowForCheck(); v.cycleShift(); val b = v.keyBoxesForCheck()
                assertEquals("$at: the same places", a.map { it.first to it.third }, b.map { it.first to it.third }); assertEquals("$at: the highlight stays", foc, v.focusRowForCheck()); layOut(); assertEquals("$at: the same height", h, v.height)
                assertEquals("$at: nothing is out of reach", emptyList<Char>(), marks.filter { it !in before && it !in typed(lang) })
                assertEquals("$at: the key shows unless Lean leaves it off or there's nothing to swap", !nr && !lean, b.any { it.second.type == KeyType.SHIFT })
                b.forEach { assertTrue("$at: ${it.second.label} is off the keyboard", it.third.left >= -1 && it.third.right <= v.width + 1) }; n++ } }
        println("$n layouts") }
}
class MoreSymbolsMapATest : SwapChecks() { @Test fun full() = everyMapping(11, 0, 2) }
class MoreSymbolsMapBTest : SwapChecks() { @Test fun full() = everyMapping(11, 1, 2) }
class MoreSymbolsMapCTest : SwapChecks() { @Test fun noStickClicks() = everyMapping(12, 0, 1) }
class MoreSymbolsLayoutATest : SwapChecks() { @Test fun layouts() = everyLayout(0, 3) }
class MoreSymbolsLayoutBTest : SwapChecks() { @Test fun layouts() = everyLayout(1, 3) }
class MoreSymbolsLayoutCTest : SwapChecks() { @Test fun layouts() = everyLayout(2, 3) }

class MoreSymbolsTest : SwapChecks() {
    private val lt = KeyEvent.KEYCODE_BUTTON_L2; private val rt = KeyEvent.KEYCODE_BUTTON_R2; private val a = KeyEvent.KEYCODE_BUTTON_A
    private fun axis(l: Float, r: Float) { val p = arrayOf(MotionEvent.PointerProperties().apply { id = 0 }); val c = arrayOf(MotionEvent.PointerCoords().apply { setAxisValue(MotionEvent.AXIS_LTRIGGER, l); setAxisValue(MotionEvent.AXIS_RTRIGGER, r) })
        val t = SystemClock.uptimeMillis(); val e = MotionEvent.obtain(t, t, MotionEvent.ACTION_MOVE, 1, p, c, 0, 0, 1f, 1f, pad, 0, InputDevice.SOURCE_JOYSTICK, 0); service.onGenericMotionEvent(e); e.recycle(); idle(20) }
    private fun hold(b: Int, during: () -> Unit) { down(b); idle(30); during(); up(b); idle(150) }

    @Test fun combinations() { make(); open(base)
        tap(lt); text.setLength(0); hold(rt) { assertEquals("held: the other line at once", extra, line()); tap(a) }; assertEquals("held for one symbol, then back", numbers, line()); assertEquals(1, text.length)
        hold(rt) { idle(900); assertEquals(extra, line()) }; assertEquals("a long look isn't a swap", numbers, line())
        for (b in listOf(KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_L1)) { hold(rt) { tap(b) }; assertEquals("RT with $b keeps its own job", numbers, line()) }
        tap(lt); assertEquals("LETTERS", grid.page)
        // RT held on one page, LT tapped, RT let go: nothing left behind on either
        hold(rt) { tap(lt) }; assertEquals("SYMBOLS", grid.page); assertEquals("no surprise swap", numbers, line())
        hold(rt) { tap(lt) }; assertEquals("LETTERS", grid.page); assertFalse("no surprise capital", grid.shiftOn)
        // quick symbols: LT held, RT tapped, one symbol, LT let go
        hold(lt) { tap(rt); assertEquals(extra, line()); tap(a) }; assertEquals("LETTERS", grid.page); tap(lt); assertEquals(numbers, line())
        // one pull that arrives as a button and as an axis swaps once
        down(rt); axis(0f, 1f); idle(30); up(rt); axis(0f, 0f); idle(200); assertEquals("one pull, one swap", extra, line()); axis(0f, 1f); axis(0f, 0f); idle(200); assertEquals("as an axis only", numbers, line())
        repeat(9) { tap(rt) }; assertEquals(extra, line()); repeat(9) { tap(rt) }; assertEquals(numbers, line())
        // caps lock survives a visit
        tap(lt); tap(rt); tap(rt); assertTrue(grid.shiftOn); val caps = grid.keysForTest().map { it.first }; tap(lt); tap(rt); tap(lt); assertTrue("caps lock kept", grid.shiftOn); assertEquals(caps, grid.keysForTest().map { it.first })
        // RT + LT still switches language, and never swaps
        open(base.copy(language2 = Language.GERMAN)); tap(lt); hold(rt) { tap(lt) }; assertEquals(Language.GERMAN, grid.languageForCheck()); assertEquals("SYMBOLS", grid.page); assertEquals(numbers, line())
        // the clipboard, then a new box
        tap(rt); grid.toggleClips(); tap(rt); grid.toggleClips(); assertEquals("back from the clipboard: numbers", numbers, line()); tap(rt); open(base); tap(lt); assertEquals("a new box starts on the numbers", numbers, line())
        // Number row on: both show already, so RT changes nothing, tapped or held
        open(base.copy(numberRow = true)); tap(lt); val l = labels(); tap(rt); assertEquals(l, labels()); hold(rt) { assertEquals(l, labels()) }; assertFalse("no key for it either", grid.keyBoxesForCheck().any { it.second.type == KeyType.SHIFT }) }

    /** Two-stick, every preset, both controllers, every mapping: Shift is wherever the preset puts it. */
    @Test fun twoStick() { make(); var n = 0
        for (pr in TwoStickPreset.values()) for (dev in listOf(11, 12)) for (job in Job.MAPPABLE) for (b in JobMap.BUTTONS.filter { dev == 11 || it !in STICK_CLICKS }) { val d = if (dev == 11) "full" else "small"
            val s = base.copy(split = true, twoStick = true, twoStickPreset = pr).withJobMap(JobMap.DEFAULT.with(job, b), d); open(s, device = dev); if (!grid.twoStickOn) continue
            val m = s.twoStickMapFor(d); val at = "$pr $d ${job.label} on $b"; val sy = m.buttonFor(Job.SYMBOLS) ?: error("$at: no Symbols"); val sh = m.buttonFor(Job.SHIFT) ?: error("$at: no Shift")
            tap(sy); assertEquals(at, numbers, line()); tap(sh); assertEquals(at, extra, line()); tap(sh); tap(sy); assertEquals(at, "LETTERS", grid.page); n++ }
        assertTrue("two-stick never came on", n > 0); println("$n two-stick mappings") }

    /** A remote or a finger has no Shift button: the key on the page does it, and says which line comes next. */
    @Test fun remoteAndTouch() { make(); open(base.copy(picture = PictureChoice.REMOTE))
        fun press(t: KeyType) { var i = 0; while (grid.stepToKey(t) == false && i++ < 40) idle(20); tap(KeyEvent.KEYCODE_DPAD_CENTER) }
        press(KeyType.LAYER); assertEquals(numbers, line()); assertTrue("[ ]" in labels()); press(KeyType.SHIFT); assertEquals(extra, line()); assertTrue("123" in labels()); press(KeyType.SHIFT); assertEquals(numbers, line())
        val r = grid.keyBoxesForCheck().first { it.second.type == KeyType.SHIFT }.third
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) grid.onTouchEvent(MotionEvent.obtain(0L, 0L, action, r.centerX(), r.centerY(), 0)); assertEquals("a finger too", extra, line()) }
}
