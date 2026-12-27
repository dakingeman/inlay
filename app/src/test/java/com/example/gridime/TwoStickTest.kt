package com.example.gridime

import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
import kotlin.math.cos
import kotlin.math.sin

/**
 * Two-stick typing (1.4), pressed: the real keyboard at the Odin's size, with pretend sticks, triggers and D-pad.
 * Each stick moves on its own half and never leaves it, a button on each side types it, and every key can still be reached.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class TwoStickTest {
    private val L1 = KeyEvent.KEYCODE_BUTTON_L1; private val R1 = KeyEvent.KEYCODE_BUTTON_R1
    private val L2 = KeyEvent.KEYCODE_BUTTON_L2; private val R2 = KeyEvent.KEYCODE_BUTTON_R2
    private val L3 = KeyEvent.KEYCODE_BUTTON_THUMBL; private val R3 = KeyEvent.KEYCODE_BUTTON_THUMBR
    private val A = KeyEvent.KEYCODE_BUTTON_A; private val X = KeyEvent.KEYCODE_BUTTON_X; private val Y = KeyEvent.KEYCODE_BUTTON_Y
    private val DEL = "key ${KeyEvent.KEYCODE_DEL}"
    private val context get() = RuntimeEnvironment.getApplication()
    /** Time passes, one task at a time: idleFor never ends while a held stick keeps the highlight gliding. */
    private fun idle(ms: Long) {
        val looper = shadowOf(Looper.getMainLooper()); val end = SystemClock.uptimeMillis() + ms
        while (true) { val next = looper.nextScheduledTaskTime.toMillis(); if (next == 0L || next > end) break; looper.runOneTask() }
        (end - SystemClock.uptimeMillis()).let { if (it > 0) org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(it)) }
    }

    private val full = 11; private val small = 12; private val oneStick = 13
    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = PictureChoice.HANDHELD,
        autoCaps = false, split = true, twoStick = true, twoStickPreset = TwoStickPreset.TRIGGERS, wordSuggestions = true)
    private val bumpers = base.copy(twoStickPreset = TwoStickPreset.BUMPERS)
    private val point = base.copy(twoStickPoint = true)

    @Before fun pads() {
        ButtonRoles.setForCheck(false); JobHints.resetForCheck()
        ButtonRoles.descriptorOf = { mapOf(full to "full", small to "small", oneStick to "one")[it] }
        ButtonRoles.missingFor = { if (it == "small") setOf(L3, R3) else emptySet() }
        ButtonRoles.hasRightStickFor = { it != "one" }
        java.io.File(context.filesDir, "two_sticks_learnt").createNewFile()          // someone who knows it (theFirstTimeRow starts without)
    }
    @After fun reset() {
        ButtonRoles.descriptorOf = null; ButtonRoles.missingFor = null; ButtonRoles.hasRightStickFor = null
        ButtonRoles.setForCheck(false); JobHints.resetForCheck()
    }

    // ---- The keyboard, and a pretend controller --------------------------------------------------------------------

    private val sent = mutableListOf<String>()
    private lateinit var service: GridKeyboardService
    private val grid get() = get(service, "gridView") as KeyGridView
    /** What is in the box, before the cursor: the accents only open on the letter that is really there. */
    private val box = StringBuilder("hello")
    private inner class Recorder(view: View) : BaseInputConnection(view, false) {
        override fun sendKeyEvent(event: KeyEvent): Boolean { if (event.action == KeyEvent.ACTION_DOWN) sent += "key ${event.keyCode}"; return true }
        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean { sent += "$text"; box.append(text); return true }
        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence = box.takeLast(n)
        override fun getTextAfterCursor(n: Int, flags: Int): CharSequence = "world".take(n)
        override fun getSelectedText(flags: Int): CharSequence? = null
        override fun setSelection(start: Int, end: Int): Boolean { sent += "select $start $end"; return true }
        override fun deleteSurroundingText(before: Int, after: Int): Boolean { sent += "-$before"; box.setLength(maxOf(0, box.length - before)); return true }
    }
    private fun fieldOf(target: Any, name: String): java.lang.reflect.Field {
        var c: Class<*>? = target.javaClass
        while (c != null) { runCatching { c!!.getDeclaredField(name) }.getOrNull()?.let { it.isAccessible = true; return it }; c = c.superclass }
        error("no field $name")
    }
    private fun get(target: Any, name: String): Any? = fieldOf(target, name).get(target)

    /** Opens the keyboard, laid out as wide as the screen, and picks up the controller [device]. */
    private fun open(settings: KeyboardSettings, device: Int = full, kind: Int = android.text.InputType.TYPE_CLASS_TEXT) {
        axes.clear(); sent.clear(); pad = device
        settings.save(context)
        service = Robolectric.setupService(GridKeyboardService::class.java)
        service.rightAxesForCheck = if (device == oneStick) null else intArrayOf(MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ)
        val view = service.onCreateInputView() as KeyGridView
        Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(android.widget.FrameLayout(context).apply { addView(view) })   // in a window: holds count time there
        fieldOf(service, "mInputConnection").set(service, Recorder(view))
        fieldOf(service, "mDecorViewVisible").set(service, true); fieldOf(service, "mWindowVisible").set(service, true)
        service.onStartInputView(EditorInfo().apply { inputType = kind }, false)
        FaceButtons.code(A, device)                                     // the controller in hand
        layOut(); idle(450)
        move()                                                          // the sticks seen at rest
    }
    private fun layOut() {
        val w = context.resources.displayMetrics.widthPixels
        grid.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        grid.layout(0, 0, w, grid.measuredHeight)
        grid.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(w, grid.measuredHeight, android.graphics.Bitmap.Config.ARGB_8888)))
    }

    private var pad = full
    private val axes = HashMap<Int, Float>()
    /** One joystick sample: the axes given change, the others stay where they are. */
    private fun move(vararg to: Pair<Int, Float>) {
        axes.putAll(to)
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_UNKNOWN })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { axes.forEach { (a, v) -> setAxisValue(a, v) } })
        val t = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(t, t, MotionEvent.ACTION_MOVE, 1, props, coords, 0, 0, 1f, 1f, pad, 0, InputDevice.SOURCE_JOYSTICK, 0)
        service.onGenericMotionEvent(e); e.recycle()
    }
    private fun stick(right: Boolean, x: Float, y: Float) =
        if (right) move(MotionEvent.AXIS_Z to x, MotionEvent.AXIS_RZ to y) else move(MotionEvent.AXIS_X to x, MotionEvent.AXIS_Y to y)
    private fun flick(right: Boolean, dx: Int, dy: Int) { stick(right, dx.toFloat(), dy.toFloat()); idle(30); stick(right, 0f, 0f); idle(130) }
    private fun down(code: Int) { val t = SystemClock.uptimeMillis(); service.onKeyDown(code, KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, 0, pad, 0)) }
    private fun up(code: Int) { val t = SystemClock.uptimeMillis(); service.onKeyUp(code, KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, 0, pad, 0)) }
    private fun tap(code: Int) { down(code); idle(40); up(code); idle(20) }
    private fun key(right: Boolean) = grid.halfForCheck(right).third.label
    private fun spot(right: Boolean) = grid.halfForCheck(right).let { it.first to it.second }
    /** The highlight is drawn on the key it's on, inside its own window. */
    private fun assertAtHome(where: String) {
        val panels = grid.splitPanelsForCheck()
        for (right in listOf(false, true)) {
            val (r, c, key) = grid.halfForCheck(right)
            assertNotEquals("$where: never on an empty place", KeyType.GAP, key.type)
            val box = grid.keyBoxesForCheck().filter { it.first == r }[c].third
            assertTrue("$where: ${if (right) "right" else "left"} is inside its own window ($r, $c ${key.label})", panels[if (right) 1 else 0].contains(box.centerX(), box.centerY()))
        }
    }

    // ---- Every combination (Settings, Buttons, Combinations) --------------------------------------------------------

    /** What pressing [what] does with [held] down (null: alone), on a fresh keyboard: the text, the cursor and what is saved. */
    private fun does(s: KeyboardSettings, held: Int?, what: String): List<String> {
        open(s); held?.let { down(it); idle(300) }; sent.clear()          // (longer than a tap of Shift)
        fun way(right: Boolean, y: Boolean, n: Float) { val a = if (right) (if (y) MotionEvent.AXIS_RZ else MotionEvent.AXIS_Z) else if (y) MotionEvent.AXIS_HAT_Y else MotionEvent.AXIS_HAT_X; move(a to n); idle(30); move(a to 0f); idle(30) }
        when (what) { "RS<" -> way(true, false, -1f); "RS>" -> way(true, false, 1f); "RS^" -> way(true, true, -1f); "RSv" -> way(true, true, 1f)
            "D<" -> way(false, false, -1f); "D>" -> way(false, false, 1f); "D^" -> way(false, true, -1f); "Dv" -> way(false, true, 1f); else -> tap(what.toInt()) }
        held?.let { up(it) }; idle(30)
        val now = KeyboardSettings.load(context)
        return sent.toList() + "${now.language} ${now.split} ${now.twoStick} ${now.sizeLevel}"
    }
    private fun listed(s: KeyboardSettings): List<ButtonCombo> { open(s); JobHints.twoStick = s.twoStick; return ButtonCombos.of(s, WayToType.usable(context, s, JobHints.controller), s.rightStick && !JobHints.twoStick) }

    @Test fun everyCombinationIsOnThePage() {
        val all = base.copy(language2 = Language.GERMAN, undoCombo = true, holdAccents = true, doubleSpacePeriod = true, rightStick = true)
        val normal = all.copy(split = false, twoStick = false)
        val moved = JobMap.DEFAULT.with(Job.DELETE, L1).with(Job.SHIFT, Y).with(Job.SYMBOLS, R1).with(Job.KEYBOARD_SIZE, R3)
        val buttons = listOf(A, X, Y, L1, R1, L2, R2, L3, R3, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_START)
        for ((name, s) in listOf("normal" to normal, "moved" to normal.withJobMap(moved, "full"), "two sticks, triggers" to all, "two sticks, bumpers" to all.copy(twoStickPreset = TwoStickPreset.BUMPERS), "nothing extra" to normal.copy(language2 = null, undoCombo = false, rightStick = false))) {
            val page = listed(s); val map = JobHints.map; val two = JobHints.twoStick
            val directions = listOf("RS<", "RS>", "RS^", "RSv") + if (two) listOf("D<", "D>", "D^", "Dv") else emptyList()
            // what the page says: the held button's name, then each one it goes with
            val says = page.filter { " + " in it.buttons }.flatMap { c -> val (held, then) = JobHints.fill(c.buttons).split(" + ")
                (if (JobHints.RIGHT_STICK in c.buttons && "left or right" in c.buttons) listOf("RS<", "RS>") else Regex("\\{\\w+\\}").findAll(then).map { it.value }.toList().map { when (it) { "{DLEFT}" -> "D<"; "{DRIGHT}" -> "D>"; else -> it } }).map { "$held $it" } }.toSet()
            val works = listOf(Job.SHIFT, Job.SYMBOLS).flatMap { h -> val held = map.buttonFor(h)!!
                (buttons.filter { it != held }.map { "$it" } + directions).filter { w ->
                    val alone = does(s, null, w); val with = does(s, held, w)
                    // Symbols held is its page: other letters there are the quick symbol, and the row the highlight is on
                    alone != with }.map { "${ButtonRemap.badge(held)} ${it.toIntOrNull()?.let(ButtonRemap::badge) ?: it}" } }.toSet()
            // Two sticks: the Type button still types, the half used last. The page names the two that type there
            val typesToo = if (two) listOf(Job.SHIFT, Job.SYMBOLS).map { "${ButtonRemap.badge(map.buttonFor(it)!!)} ${ButtonRemap.badge(A)}" }.toSet() else emptySet()
            assertEquals("$name: works, but isn't on the page", emptySet<String>(), works - says - typesToo)
            assertEquals("$name: on the page, but does nothing", emptySet<String>(), says - works)
        }
    }

    /** Held alone and pressed twice, too: every one there is has its line, and one that's switched off hasn't. */
    @Test fun everyHoldIsOnThePage() {
        val s = base.copy(split = false, twoStick = false, language2 = Language.GERMAN, undoCombo = true, holdAccents = true, doubleSpacePeriod = true)
        val titles = listed(s).map { it.title }; assertEquals("each once", titles.distinct(), titles)
        for (h in Hold.values()) assertTrue("${h.label} in $titles", h.label in titles)
        for (c in Combo.values()) assertTrue("${c.label} in $titles", (if (c == Combo.JUMP_WORD_LEFT || c == Combo.JUMP_WORD_RIGHT) ButtonCombos.JUMP else c.label) in titles)
        val off = listed(s.copy(language2 = null, undoCombo = false, holdAccents = false, doubleSpacePeriod = false)).map { it.title }
        assertEquals(emptyList<String>(), off.filter { it in listOf("Undo", "Accents", "Next language", "Full stop and a space") })
        for (l in Language.values()) listed(s.copy(language1 = l)).forEach { c -> if (c.title == "Next accent") { val (a, b) = c.example.split(" > ").map { it.trim('|').last() }; assertEquals("$l", Accents.next(a, l), "$b"); assertTrue("$l has $a", l.rows.any { a in it }) } }
    }

    // ---- The buttons ------------------------------------------------------------------------------------------------

    @Test fun triggersType() {
        open(base)
        assertTrue(grid.twoStickOn)
        val (l, r) = key(false) to key(true)
        assertNotEquals(l, r)
        tap(L2); tap(R2); tap(R2)
        assertEquals("each trigger types its own half", listOf(l, r, r), sent); sent.clear()
        tap(A); assertEquals("A types the half used last", listOf(r), sent); sent.clear()
        tap(X); tap(Y); assertEquals("X deletes, Y is space, as ever", listOf(DEL, " "), sent); sent.clear()
        down(R1); idle(60); tap(L2); tap(R2); up(R1); idle(60); assertEquals("Shift held: capitals", listOf(l.uppercase(), r.uppercase()), sent); assertFalse(grid.shiftOn); sent.clear(); idle(200)
        tap(R1); assertTrue("RB is Shift", grid.shiftOn)
        tap(L2); assertEquals("and the next letter is a capital", listOf(l.uppercase()), sent); sent.clear()
        tap(L1); assertEquals("LB brings the symbols", "SYMBOLS", grid.layerForCheck()); assertAtHome("symbols"); idle(200)
        tap(L1); assertEquals("LETTERS", grid.layerForCheck())
        grid.setSuggestions(listOf("zelda"), "ze"); tap(R3)
        assertTrue("R3 takes the word: $sent", sent.any { it.startsWith("zelda") })
    }

    @Test fun bumpersType() {
        open(bumpers)
        val (l, r) = key(false) to key(true)
        tap(L1); tap(R1); tap(A); assertEquals(listOf(l, r, r), sent); sent.clear()
        tap(X); tap(Y); assertEquals(listOf(DEL, " "), sent); sent.clear()
        tap(R2); assertTrue("RT is Shift", grid.shiftOn); tap(R2); tap(R2)
        tap(L2); assertEquals("LT is Symbols", "SYMBOLS", grid.layerForCheck())
    }

    /** Triggers that only pull as an axis, and ones that send both a button and an axis: one letter a pull, however quick. */
    @Test fun aTriggerPulledIsOneLetterAndTwoQuickOnesAreTwo() {
        open(base); val r = key(true)
        move(MotionEvent.AXIS_RTRIGGER to 1f); idle(40); move(MotionEvent.AXIS_RTRIGGER to 0f); idle(50)
        move(MotionEvent.AXIS_RTRIGGER to 1f); idle(40); move(MotionEvent.AXIS_RTRIGGER to 0f); idle(300)
        assertEquals("the ll in hello", listOf(r, r), sent); sent.clear()
        repeat(2) {
            down(R2); idle(5); move(MotionEvent.AXIS_RTRIGGER to 1f); idle(40)
            up(R2); idle(5); move(MotionEvent.AXIS_RTRIGGER to 0f); idle(50)
        }
        assertEquals("sent twice, typed once each", listOf(r, r), sent)
    }

    /** Fast typing: the next key goes down before the last comes up. Neither is lost, neither opens accents by mistake. */
    @Test fun rollingFromOneHandToTheOther() {
        open(base); while (key(false) != "e") flickTowardsE()
        down(L2); idle(60); down(R2); idle(60); up(L2); idle(60); up(R2)
        assertEquals(listOf("e", key(true)), sent)
        idle(900); assertFalse("nobody held a letter", grid.isAccentsOpen())
    }
    private fun flickTowardsE() { val (r, _) = spot(false); if (r > 1) flick(false, 0, -1) else flick(false, if (key(false) < "e") -1 else 1, 0) }

    @Test fun holdingATriggerOpensItsLettersAccents() {
        for (s in listOf(base, point)) {
            open(s.copy(twoStickPoint = false)); while (key(false) != "e") flickTowardsE()
            down(L2); idle(900)
            assertTrue("held: the accents are open", grid.isAccentsOpen())
            val was = spot(true); flick(true, 1, 0)
            assertTrue("the other stick leaves them open", grid.isAccentsOpen()); assertNotEquals("and still moves its own half", was, spot(true))
            sent.clear(); flick(false, 1, 0); assertTrue("its own stick picks one: $sent", sent.isNotEmpty())
            sent.clear(); down(KeyEvent.KEYCODE_DPAD_RIGHT); idle(30); up(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertTrue("so does the D-pad: $sent", sent.isNotEmpty() && "key ${KeyEvent.KEYCODE_DPAD_RIGHT}" !in sent)
            up(L2); idle(300); assertFalse("let go: kept", grid.isAccentsOpen())
            assertEquals("back on the letter", "e", key(false)); assertAtHome("after accents")
        }
    }

    /** Pointing: a stick still pushed at the e doesn't run through its accents; only moving on from there picks one. */
    @Test fun pointingAtALetterThenItsAccents() {
        open(point); stick(false, 0f, -0.45f); idle(20)
        assertEquals("e", key(false))
        down(L2); idle(900); assertTrue(grid.isAccentsOpen()); sent.clear()
        stick(false, 0.02f, -0.45f); idle(300); assertEquals("nothing picked by a stick that hasn't moved", emptyList<String>(), sent)
        stick(false, 0.6f, -0.45f); idle(40); assertTrue("a push picks", sent.isNotEmpty())
        up(L2); idle(300); assertFalse(grid.isAccentsOpen())
    }

    @Test fun aQuickSymbolGoesBackToBothLetters() {
        open(base); flick(false, 1, 0); flick(true, -1, 0)
        val before = key(false) to key(true)
        down(L1); idle(60); assertEquals("SYMBOLS", grid.layerForCheck())
        tap(R2); up(L1); idle(60)
        assertEquals("LETTERS", grid.layerForCheck()); assertEquals("both halves back where they were", before, key(false) to key(true))
    }

    @Test fun shiftHeldMakesCapitalsWithoutLeavingShiftOn() {
        open(base); down(R1); idle(60); tap(L2); tap(R2); up(R1); idle(60)
        assertEquals(sent.map { it.uppercase() }, sent); assertEquals(2, sent.size); assertFalse(grid.shiftOn)
    }

    @Test fun theDpadMovesTheTextCursor() {
        open(base); val was = spot(false) to spot(true)
        for ((axis, dir, code) in listOf(Triple(MotionEvent.AXIS_HAT_X, -1f, KeyEvent.KEYCODE_DPAD_LEFT), Triple(MotionEvent.AXIS_HAT_X, 1f, KeyEvent.KEYCODE_DPAD_RIGHT))) {
            sent.clear(); move(axis to dir); idle(30); move(axis to 0f); idle(400); assertEquals("as a signal", listOf("key $code"), sent)
            sent.clear(); tap(code); idle(400); assertEquals("as a button", listOf("key $code"), sent)
            sent.clear(); move(axis to dir); down(code); idle(30); up(code); move(axis to 0f); idle(400); assertEquals("sent as both: once", listOf("key $code"), sent)
        }
        sent.clear(); down(KeyEvent.KEYCODE_DPAD_RIGHT); idle(900); up(KeyEvent.KEYCODE_DPAD_RIGHT); val n = sent.size
        assertTrue("held, it goes on ($n)", n > 4); idle(500); assertEquals("and stops", n, sent.size)
        assertEquals("the highlights stayed", was, spot(false) to spot(true))
    }

    // ---- The sticks -------------------------------------------------------------------------------------------------

    @Test fun eachStickStaysOnItsOwnHalf() {
        for (s in listOf(base, point)) for (language in listOf(Language.ENGLISH, Language.SWEDISH)) for (rows in listOf(false, true)) for (lean in listOf(false, true)) {
            open(s.copy(language1 = language, numberRow = rows, leanKeys = lean))
            assertTrue(grid.twoStickOn)
            val rnd = java.util.Random(7)
            repeat(60) {
                val right = rnd.nextBoolean(); val other = spot(!right)
                val a = rnd.nextFloat() * 6.283f; stick(right, cos(a), sin(a)); idle(60L + rnd.nextInt(500)); stick(right, 0f, 0f); idle(130)
                assertEquals("the other half stands still", other, spot(!right))
                assertAtHome("$language numbers $rows lean $lean point ${s.twoStickPoint}")
                if (rnd.nextInt(6) == 0) { val page = grid.layerForCheck(); tap(L1); assertNotEquals(page, grid.layerForCheck()) }
                if (rnd.nextInt(9) == 0) { grid.setSuggestions(if (rnd.nextBoolean()) listOf("zelda") else emptyList(), "ze"); assertAtHome("after new words") }
            }
            layOut()                                     // it still draws
            service.onDestroy()
        }
    }

    /** Every key of each half, by stepping and by pointing, on both pages. */
    @Test fun everyKeyCanBeReached() {
        for (language in listOf(Language.ENGLISH, Language.SWEDISH)) for (rows in listOf(false, true)) for (lean in listOf(false, true)) for (page in 0..1) for (pointing in listOf(false, true)) {
            open(base.copy(twoStickPoint = pointing, language1 = language, numberRow = rows, leanKeys = lean))
            if (page == 1) { tap(L1); assertEquals("SYMBOLS", grid.layerForCheck()) }
            for (right in listOf(false, true)) {
                val panel = grid.splitPanelsForCheck()[if (right) 1 else 0]
                val wanted = grid.keyBoxesForCheck().groupBy { it.first }.flatMap { (r, keys) -> keys.mapIndexedNotNull { c, k -> if (k.second.type != KeyType.GAP && panel.contains(k.third.centerX(), k.third.centerY())) r to c else null } }.toSet()
                val seen = mutableSetOf<Pair<Int, Int>>()
                if (pointing) for (ring in 0..24) for (turn in 0 until 144) {
                    val d = ring / 24f; val a = turn * 6.2832f / 144; grid.aim(right, d * cos(a), d * sin(a)); seen += spot(right)
                } else repeat(wanted.map { it.first }.distinct().size) { repeat(8) { grid.steer(right, 1, 0); seen += spot(right) }; grid.steer(right, 0, 1); seen += spot(right) }
                assertEquals("$language numbers $rows lean $lean page $page pointing $pointing right $right: out of reach", emptySet<Pair<Int, Int>>(), wanted - seen)
                assertEquals("and nothing outside it", emptySet<Pair<Int, Int>>(), seen - wanted)
            }
            service.onDestroy()
        }
    }

    /** A hand that trembles at a key's edge: the highlight doesn't flicker between two keys. */
    @Test fun pointingHoldsStillAtAnEdge() {
        open(point)
        var x = 0f; while (key(true).let { stick(true, x, 0f); it == key(true) }) x += 0.01f
        val on = key(true)
        repeat(20) { stick(true, x + if (it % 2 == 0) 0.03f else -0.03f, 0f); assertEquals(on, key(true)) }
    }

    // ---- Where it isn't on ------------------------------------------------------------------------------------------

    @Test fun withoutItTheKeyboardIsAsBefore() {
        for ((what, s, device) in listOf(Triple("off", base.copy(twoStick = false), full), Triple("no Split", base.copy(split = false), full), Triple("one stick", base, oneStick),
            Triple("no sticks", base.copy(picture = PictureChoice.VERTICAL), full), Triple("TV mode", base.copy(tvMode = TvMode.ON), full))) {
            open(s, device)
            assertFalse(what, grid.twoStickOn)
            tap(L2); assertEquals("$what: LT is Symbols", "SYMBOLS", grid.layerForCheck()); tap(L2)
            tap(X); tap(Y); assertEquals(what, listOf(DEL, " "), sent); sent.clear()
            if (what != "TV mode") { stick(false, 1f, 0f); idle(2500); stick(false, 0f, 0f); assertTrue("$what: one highlight", sent.isEmpty()) }
            service.onDestroy()
        }
    }

    @Test fun aNumberBoxAndTheClipboardHaveOneHighlight() {
        open(base, kind = android.text.InputType.TYPE_CLASS_NUMBER)
        assertEquals("NUMPAD", grid.layerForCheck())
        val was = grid.focusRowForCheck() to grid.focusColForCheck()
        flick(true, 0, 1); assertNotEquals("the right stick moves it too", was, grid.focusRowForCheck() to grid.focusColForCheck())
        tap(L2); tap(R2); assertEquals(2, sent.size); assertEquals("both triggers type it", sent[0], sent[1])
        open(base); grid.toggleClips(); layOut()
        val row = grid.focusRowForCheck(); tap(KeyEvent.KEYCODE_DPAD_DOWN); layOut(); assertTrue("the D-pad moves in the clipboard", grid.focusRowForCheck() != row || grid.isClipsOpen())
        grid.toggleClips(); layOut(); assertAtHome("clipboard closed")
    }

    /** Pick up another controller, or put Split away, with a trigger held: nothing sticks, and the buttons go back to their own jobs. */
    @Test fun itStopsAndStartsWithTheControllerInHand() {
        open(base); down(L2); idle(60); sent.clear()
        pad = oneStick; service.rightAxesForCheck = null; tap(X)
        assertFalse(grid.twoStickOn); assertEquals("X deletes again", listOf(DEL), sent); idle(900); assertFalse(grid.isAccentsOpen())
        pad = full; service.rightAxesForCheck = intArrayOf(MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ); tap(X); assertTrue(grid.twoStickOn)
        sent.clear(); tap(X); assertEquals(listOf(DEL), sent); layOut(); assertAtHome("back")
    }

    /**
     * Every kind of controller, on both layouts. Whatever it lacks, two-stick is either fully there or the keyboard is
     * the normal one, and typing, deleting, spaces, capitals and symbols can all be done.
     */
    @Test fun everyKindOfController() {
        class Kind(val name: String, val missing: Set<Int>, val rightStick: Boolean, val picture: PictureChoice, val triggers: Boolean, val bumpers: Boolean)
        val kinds = listOf(
            Kind("two sticks that click", emptySet(), true, PictureChoice.HANDHELD, true, true),
            Kind("two sticks without clicks", setOf(L3, R3), true, PictureChoice.HANDHELD, true, true),
            Kind("two sticks, no triggers", setOf(L2, R2), true, PictureChoice.HANDHELD, false, true),
            Kind("two sticks, no bumpers", setOf(L1, R1), true, PictureChoice.HANDHELD, true, false),
            Kind("one stick", setOf(R3), false, PictureChoice.HANDHELD, false, false),
            Kind("D-pad only", setOf(L3, R3), false, PictureChoice.VERTICAL, false, false),
            Kind("D-pad only, no triggers either", setOf(L2, R2, L3, R3), false, PictureChoice.VERTICAL, false, false),
            Kind("says it has none of its buttons", setOf(L1, R1, L2, R2, L3, R3, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT), true, PictureChoice.HANDHELD, false, false),
            Kind("TV remote", emptySet(), false, PictureChoice.REMOTE, false, false))
        for (k in kinds) for (s in listOf(base, bumpers).flatMap { listOf(it, it.copy(leanKeys = true)) }) {
            ButtonRoles.missingFor = { k.missing }; ButtonRoles.hasRightStickFor = { k.rightStick }
            val where = "${k.name}, ${s.twoStickPreset.name}, lean ${s.leanKeys}"
            open(s.copy(picture = k.picture)); if (!k.rightStick) service.rightAxesForCheck = null
            val onLetters = grid.keyBoxesForCheck().map { it.second.type }.toSet()
            val two = if (s.twoStickPreset == TwoStickPreset.BUMPERS) k.bumpers else k.triggers
            assertEquals(where, two, grid.twoStickOn)
            val map = if (two) s.twoStickMapFor("full") else s.jobMapFor("full")
            fun there(job: Job) = map.buttonFor(job)?.takeIf { it !in k.missing }
            if (two) for (j in listOf(Job.TYPE_LEFT_HALF, Job.TYPE_RIGHT_HALF)) assertTrue("$where: ${j.label} has a real button", there(j) != null)
            sent.clear(); tap(A); assertEquals("$where: A types", 1, sent.size); sent.clear()
            there(Job.DELETE)?.let { tap(it); assertEquals("$where: deletes", listOf(DEL), sent); sent.clear() }
            there(Job.SPACE)?.let { tap(it); assertEquals("$where: space", listOf(" "), sent); sent.clear() }
            there(Job.SHIFT)?.let { tap(it); assertTrue("$where: Shift", grid.shiftOn) }
            there(Job.SYMBOLS)?.let { tap(it); assertEquals("$where: Symbols", "SYMBOLS", grid.layerForCheck()) }
            // A job without a button always has its key, with Lean keys on too
            for ((job, t) in listOf(Job.DELETE to KeyType.DELETE, Job.SPACE to KeyType.SPACE, Job.SYMBOLS to KeyType.LAYER, Job.SHIFT to KeyType.SHIFT, Job.ENTER to KeyType.ENTER))
                assertTrue("$where: ${job.label} has a button or a key", there(job) != null || t in onLetters)
            if (!two) {
                val was = grid.focusRowForCheck() to grid.focusColForCheck(); tap(KeyEvent.KEYCODE_DPAD_DOWN)
                assertNotEquals("$where: the D-pad moves the highlight", was, grid.focusRowForCheck() to grid.focusColForCheck())
            }
            service.onDestroy()
        }
    }

    // ---- The quick switch: Shift held + Change size -------------------------------------------------------------------

    private fun way() = KeyboardSettings.load(context).let { if (!it.split) "Normal" else if (it.twoStick) "Two sticks" else "Split" }
    /** Holds Shift (a trigger as real ones do: a button and a signal), presses Change size [times] times, lets go. The ways it went through. */
    private fun switch(map: JobMap, times: Int): List<String> {
        val shift = map.buttonFor(Job.SHIFT)!!; val size = map.buttonFor(Job.KEYBOARD_SIZE)!!
        val axis = mapOf(L2 to MotionEvent.AXIS_LTRIGGER, R2 to MotionEvent.AXIS_RTRIGGER)[shift]
        down(shift); axis?.let { move(it to 1f) }; idle(60)
        val seen = List(times) { tap(size); layOut(); move(); way() }
        up(shift); axis?.let { move(it to 0.6f); move(it to 0f) }; idle(120); move(); layOut()
        return seen
    }

    @Test fun shiftHeldAndChangeSizeGoesRoundTheThreeWays() {
        for (preset in TwoStickPreset.values()) {
            open(base.copy(split = false, twoStick = false, twoStickPreset = preset))
            assertEquals("${preset.name}: round and back, Shift held all along", listOf("Split", "Two sticks", "Normal", "Split"), switch(JobMap.DEFAULT, 4))
            assertEquals("nothing typed", emptyList<String>(), sent); assertFalse("no Shift left on", grid.shiftOn)
            assertEquals("and the size stayed", 0, KeyboardSettings.load(context).sizeLevel)
            assertEquals(listOf("Two sticks"), switch(JobMap.DEFAULT, 1)); assertTrue(grid.twoStickOn)
            val typing = JobMap.halfButtons(preset); val (l, r) = key(false) to key(true)
            tap(typing[0]); tap(typing[1]); assertEquals("${preset.name}: and it types with both hands at once", listOf(l, r), sent); sent.clear()
            val two = KeyboardSettings.load(context).twoStickMapFor("full")
            assertEquals("and back from there, on its own buttons", listOf("Normal", "Split", "Two sticks", "Normal"), switch(two, 4))
            assertFalse(grid.twoStickOn); assertEquals(emptyList<String>(), sent)
            tap(X); assertEquals("X deletes again", listOf(DEL), sent)
            service.onDestroy()
        }
    }

    /** U25: LB and RB type and nothing else moves, so held Shift, held Symbols, accents and the switch work as they do in Normal. */
    @Test fun withBumpersNothingElseMoves() {
        assertEquals("what a new player gets", TwoStickPreset.BUMPERS, KeyboardSettings().twoStickPreset)
        open(bumpers.copy(split = false, twoStick = false))
        assertEquals("round and round on the same two buttons", listOf("Split", "Two sticks", "Normal", "Split", "Two sticks", "Normal", "Split", "Two sticks"),
            switch(JobMap.DEFAULT, 8))
        assertTrue(grid.twoStickOn); assertEquals("nothing typed", emptyList<String>(), sent)
        val (l, r) = key(false) to key(true)
        down(R2); idle(60); tap(L1); tap(R1); up(R2); idle(60)
        assertEquals("Shift held: capitals", listOf(l.uppercase(), r.uppercase()), sent); assertFalse("and it lets go", grid.shiftOn); sent.clear()
        tap(L1); tap(R1); assertEquals(listOf(l, r), sent); sent.clear()
        down(L2); idle(60); assertEquals("SYMBOLS", grid.layerForCheck()); tap(L1); up(L2); idle(60)
        assertEquals("Symbols held: one symbol", 1, sent.size); assertNotEquals(l, sent[0]); assertEquals("and back on the letters", "LETTERS", grid.layerForCheck()); sent.clear()
        while (key(false) != "a") flick(false, -1, 0)
        down(L1); idle(900); assertTrue("held: accents", grid.isAccentsOpen()); up(L1); idle(60); tap(KeyEvent.KEYCODE_BUTTON_B); sent.clear()
        tap(X); assertEquals(DEL, sent.last()); sent.clear(); tap(Y); assertEquals(listOf(" "), sent)
    }

    /** U25: the first times, a row says what aims and what types. It goes for good once each half has typed three letters. */
    @Test fun theFirstTimeRow() {
        for (n in listOf("two_sticks_learnt", "two_sticks_reminded")) java.io.File(context.filesDir, n).delete()
        fun row() = grid.apply { layOut(); idle(300); layOut() }.teachingForCheck()
        open(bumpers.copy(twoStick = false)); assertEquals("Split has nothing to learn", 0f, row(), 0f); service.onDestroy()
        open(bumpers); assertEquals(1f, row(), 0f)
        down(R2); idle(400); assertEquals("Shift held: its tips instead, and the way back is written", true, grid.tipWordsForCheck().second != null); up(R2); idle(300)
        down(R2); up(R2); down(R2); up(R2); idle(300)
        // up to the top row: the tools come back before anything there can be pressed
        while (spot(false).first != 0) flick(false, 0, -1); assertEquals("the tools show again", 0f, row(), 0f); flick(false, 0, 1); assertEquals(1f, row(), 0f)
        repeat(5) { tap(L1) }; tap(R1); tap(R1); assertEquals("only one half has practised", 1f, row(), 0f)
        tap(R1); assertEquals("learnt", 0f, row(), 0f); service.onDestroy()
        open(bumpers); assertEquals("and it stays away", 0f, row(), 0f)
        repeat(3) { tap(KeyEvent.KEYCODE_DPAD_LEFT) }; tap(L1); repeat(3) { tap(KeyEvent.KEYCODE_DPAD_LEFT) }; assertEquals("moving the cursor a little", 0f, row(), 0f)
        tap(KeyEvent.KEYCODE_DPAD_LEFT); assertEquals("lost: it comes back", 1f, row(), 0f)
        repeat(3) { tap(L1); tap(R1) }; assertEquals(0f, row(), 0f); repeat(8) { tap(KeyEvent.KEYCODE_DPAD_LEFT) }; assertEquals("once", 0f, row(), 0f)
        service.onDestroy()
        open(bumpers); repeat(8) { tap(KeyEvent.KEYCODE_DPAD_LEFT) }; assertEquals("once, not once each time", 0f, row(), 0f)
    }

    /** U25: a quick capital never flashes the tips; the keys turn into capitals at once. */
    @Test fun theTipsWaitAMoment() {
        open(base.copy(split = false, twoStick = false)); fun tips() = get(grid, "comboFade") as Float
        down(R2); idle(150); assertEquals(0f, tips(), 0f); tap(A); assertEquals("a capital at once", listOf(sent[0].uppercase()), sent); up(R2); idle(500); assertEquals(0f, tips(), 0f)
        down(R2); idle(600); assertEquals(1f, tips(), 0f); up(R2); idle(400); assertEquals(0f, tips(), 0f)
    }

    /** U25: with hints off and a gap too narrow for the note (German), its place is the row above the keys, on its own. */
    @Test fun theWayBackShowsWithHintsOffInANarrowGap() {
        for (two in listOf(false, true)) {
            open(base.copy(language1 = Language.GERMAN, twoStick = two, twoStickPreset = TwoStickPreset.BUMPERS, showHints = false, comboHints = false))
            down(R2); idle(600); val (chips, note) = grid.tipWordsForCheck()
            if (note == null) { assertEquals("two sticks $two", 1, chips.size); assertTrue("$chips", if (two) "Normal" in chips[0] else "Two sticks" in chips[0]); assertEquals(1f, grid.tipsRowForCheck(), 0f) }
            up(R2); idle(500); assertEquals(0f, grid.tipsRowForCheck(), 0f); service.onDestroy()
        }
    }

    /** U25: the row invites you to hold Shift and read, so a hold you let go of leaves Shift as it was. A tap still goes round. */
    @Test fun aLookWithShiftHeldChangesNothing() {
        open(base.copy(split = false, twoStick = false, autoCaps = true)); val before = grid.shiftOn
        down(R2); idle(700); up(R2); idle(100); assertEquals(before, grid.shiftOn); assertEquals(if (before) "ONCE" else "OFF", get(grid, "shiftState").toString())
        val seen = List(3) { tap(R2); idle(120); get(grid, "shiftState").toString() }
        assertEquals("taps go round", setOf("OFF", "ONCE", "LOCK"), seen.toSet())
    }

    /** U25: with Hints on keys off, holding Shift still says the way back between the halves, and nothing else changes. */
    @Test fun theWayBackShowsWithHintsOff() {
        open(base.copy(twoStickPreset = TwoStickPreset.BUMPERS, showHints = false, comboHints = false))
        fun note(): Boolean { val boxes = mutableListOf<Pair<String, android.graphics.RectF>>(); grid.drawLog = boxes; grid.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(grid.width, grid.height, android.graphics.Bitmap.Config.ARGB_8888)))
            grid.drawLog = null; val log = boxes.map { it.first }; assertTrue("no tips over the tools", log.none { "Jump" in it || "Undo" in it }); return "waynote" in log }
        assertFalse(note()); down(R2); idle(600); assertTrue("held", note()); up(R2); idle(500); assertFalse("let go", note())
    }

    /** Only what can be used here: one stick has two ways, TV mode one. Without Shift the button still changes the size. */
    @Test fun theSwitchSkipsWhatCantBeUsed() {
        open(base.copy(split = false, twoStick = false), oneStick)
        assertEquals(listOf("Split", "Normal", "Split"), switch(JobMap.DEFAULT, 3))
        open(base.copy(split = false, twoStick = false, tvMode = TvMode.ON))
        assertEquals(listOf("Normal", "Normal"), switch(JobMap.DEFAULT, 2)); assertEquals(emptyList<String>(), sent); assertFalse(grid.shiftOn)
        tap(L3); assertEquals(1, KeyboardSettings.load(context).sizeLevel); assertEquals("Normal", way())
    }

    /** Whatever was moved where, on both two-stick layouts. */
    @Test fun theSwitchFollowsEverySwap() {
        val jobs = Job.MAPPABLE
        for (a in jobs) for (b in jobs) if (a.ordinal < b.ordinal && (a in SWITCHERS || b in SWITCHERS)) for (preset in TwoStickPreset.values()) {
            val map = JobMap.DEFAULT.with(a, b.defaultButton!!); val where = "${a.label} and ${b.label} swapped, ${preset.name}"
            open(base.copy(split = false, twoStick = false, twoStickPreset = preset).withJobMap(map, "full"))
            assertEquals(where, listOf("Split", "Two sticks"), switch(map, 2)); assertEquals(where, emptyList<String>(), sent)
            assertEquals(where, listOf("Normal", "Split", "Two sticks", "Normal"), switch(KeyboardSettings.load(context).twoStickMapFor("full"), 4))
            assertEquals(where, emptyList<String>(), sent); assertFalse(where, grid.shiftOn); assertEquals(where, "LETTERS", grid.layerForCheck())
            service.onDestroy()
        }
    }

    /** Fewer keys, the first times: the row says which buttons do the missing keys, until Space and Delete were pressed or for three openings. */
    @Test fun fewerKeysSaysItsButtons() {
        val seen = java.io.File(context.filesDir, FirstTips.FEWER_KEYS); val all = listOf("Y Space", "X Delete", "START Enter", "L2 ?123", "R2 Shift")
        val lean = bumpers.copy(split = false, twoStick = false, leanKeys = true)
        fun shown() { service.onWindowShown(); layOut(); idle(300); layOut() }
        fun hidden() { service.onWindowHidden(); idle(300) }
        fun says() = grid.leanWordsForCheck()
        seen.delete(); open(lean.copy(leanKeys = false)); shown(); assertEquals("off", emptyList<String>(), says()); service.onDestroy()
        open(lean); shown(); assertEquals(all, says())
        service.onStartInputView(EditorInfo().apply { inputType = android.text.InputType.TYPE_CLASS_TEXT }, false); assertEquals("another box is no opening", 1L, seen.length())
        tap(Y); layOut(); assertEquals("Space only", all, says()); tap(X); layOut(); idle(300); layOut(); assertEquals("both used", emptyList<String>(), says())
        hidden(); shown(); assertEquals("and it stays away", emptyList<String>(), says()); service.onDestroy()
        seen.delete(); open(lean); repeat(3) { shown(); assertEquals("opening ${it + 1}", all, says()); hidden() }; shown(); assertEquals("the fourth", emptyList<String>(), says()); service.onDestroy()
        seen.delete(); open(lean.copy(showHints = false)); shown(); assertEquals("hints off", emptyList<String>(), says()); service.onDestroy()
        // With Two sticks still to learn, that line comes first and this one waits its turn, uncounted
        java.io.File(context.filesDir, FirstTips.TWO_STICKS).delete(); seen.delete(); open(bumpers.copy(leanKeys = true)); shown()
        assertEquals(emptyList<String>(), says()); assertEquals(1f, grid.teachingForCheck(), 0f); assertEquals(0L, seen.length())
        repeat(3) { tap(L1); tap(R1) }; idle(300); layOut(); idle(300); layOut(); assertEquals(all, says()); service.onDestroy()
        // The buttons are the ones that do it now: with LT and RT typing, and with a moved job
        val triggers = bumpers.copy(leanKeys = true, twoStickPreset = TwoStickPreset.TRIGGERS)
        seen.delete(); open(triggers); shown(); assertEquals(listOf("Y Space", "X Delete", "START Enter", "L1 ?123", "R1 Shift"), says()); service.onDestroy()
        seen.delete(); open(lean.withJobMap(JobMap.DEFAULT.with(Job.DELETE, L1), "full")); shown(); assertEquals("L1 Delete", says()[1])
        tap(Y); tap(L1); layOut(); idle(300); layOut(); assertEquals("learnt with the moved button", emptyList<String>(), says()); service.onDestroy()
        System.getenv("DOORS_OUT")?.let { dir -> for ((name, s) in listOf("triggers" to triggers, "one" to lean, "split" to lean.copy(split = true), "two" to bumpers.copy(leanKeys = true))) {
            seen.delete(); open(s); shown(); val b = android.graphics.Bitmap.createBitmap(grid.width, grid.height, android.graphics.Bitmap.Config.ARGB_8888); grid.draw(android.graphics.Canvas(b))
            java.io.File(dir, "fewer-$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }; service.onDestroy() } }
    }

    /** Fewer keys has no space bar to say the language: a pill says it after a switch. */
    @Test fun theLanguageIsSaidWithoutASpaceBar() {
        for (lean in listOf(false, true)) {
            open(bumpers.copy(leanKeys = lean, language2 = Language.GERMAN)); down(R2); idle(60); tap(L2); up(R2); idle(60)
            assertEquals(Language.GERMAN, KeyboardSettings.load(context).language)
            assertEquals("fewer keys $lean", if (lean) "Deutsch" else null, (get(service, "wayPill") as WayPillWindow?)?.nameForCheck()); service.onDestroy()
        }
    }

    /** Symbols held and the D-pad jumps a word, with either pair. */
    @Test fun symbolsHeldAndTheDpadJumpsAWord() {
        for ((s, symbols) in listOf(base to L1, bumpers to L2)) {
            open(s); down(symbols); idle(60); tap(KeyEvent.KEYCODE_DPAD_LEFT); idle(60); up(symbols); idle(60)
            assertTrue("a whole word, not one letter: $sent", "key ${KeyEvent.KEYCODE_DPAD_LEFT}" !in sent)
            assertEquals("and back on the letters", "LETTERS", grid.layerForCheck())
            tap(KeyEvent.KEYCODE_DPAD_LEFT); assertEquals("without Symbols: one letter", 1, sent.count { it == "key ${KeyEvent.KEYCODE_DPAD_LEFT}" })
            service.onDestroy()
        }
    }

    /** Where the right stick is, from what real controllers report (Android's own key layout files). */
    @Test fun findingTheRightStick() {
        val z = MotionEvent.AXIS_Z; val rz = MotionEvent.AXIS_RZ; val rx = MotionEvent.AXIS_RX; val ry = MotionEvent.AXIS_RY
        val lt = MotionEvent.AXIS_LTRIGGER; val rt = MotionEvent.AXIS_RTRIGGER; val brake = MotionEvent.AXIS_BRAKE; val gas = MotionEvent.AXIS_GAS
        fun find(keys: Boolean, vararg axes: Int) = ButtonRoles.rightStickFrom(keys) { it in axes }?.toList()
        assertEquals("Xbox", listOf(z, rz), find(false, z, rz, lt, rt))
        assertEquals("Bluetooth, brake and gas", listOf(z, rz), find(true, z, rz, brake, gas))
        assertEquals("Switch Pro: its triggers are plain buttons", listOf(z, rz), find(true, z, rz))
        assertEquals("the triggers sit on Z and RZ", listOf(rx, ry), find(true, z, rz, rx, ry))
        assertEquals("one stick, triggers on Z and RZ", null, find(false, z, rz))
        assertEquals("one stick", null, find(true)); assertEquals("one stick, own triggers", null, find(false, lt, rt))
    }

    /** A controller without the buttons of the layout that's picked: Settings says so, and the other layout stays in reach. */
    @Test fun theOtherLayoutStaysInReach() {
        for ((lacks, from, to) in listOf(Triple(setOf(L2, R2), base, TwoStickPreset.BUMPERS), Triple(setOf(L1, R1), bumpers, TwoStickPreset.TRIGGERS))) {
            JobHints.resetForCheck(); ButtonRoles.missingFor = { lacks }
            val a = keyboardTab(from, full)
            assertFalse(WayToType.TWO_STICKS in cards(a).usable)
            row(a, "Buttons that type")!!.performClick(); idle(400)
            assertEquals(to, KeyboardSettings.load(context).twoStickPreset)
            assertTrue("now it can be on", WayToType.TWO_STICKS in cards(a).usable)
            a.finish(); idle(200)
        }
    }

    /** A controller Android can say nothing about (no name): taken to have everything, and it still works. */
    @Test fun aControllerThatSaysNothingAboutItself() {
        open(base, device = 99); assertTrue(grid.twoStickOn)
        val (l, r) = key(false) to key(true); tap(L2); tap(R2); assertEquals(listOf(l, r), sent)
        // ...and if its right stick turns out not to be there, that half is still one touch or one mapping away from typing: the other stays alive
        service.rightAxesForCheck = null; flick(false, 1, 0); sent.clear(); tap(L2); assertEquals(listOf(key(false)), sent)
    }

    // ---- No stick clicks --------------------------------------------------------------------------------------------

    @Test fun withoutStickClicksNothingElseChanges() {
        val two = base.twoStickMapFor("small")
        open(base, small); assertTrue(grid.twoStickOn)
        tap(R1); assertTrue("RB is Shift here too", grid.shiftOn)
        assertEquals("only what lives on a stick click goes without", setOf(Job.KEYBOARD_SIZE, Job.TAKE_SUGGESTION),
            Job.MAPPABLE.filter { two.buttonFor(it) == L3 || two.buttonFor(it) == R3 }.toSet())
    }

    @Test fun aPresetNeedsItsTwoTypingButtons() {
        ButtonRoles.missingFor = { setOf(L2, R2) }
        open(base); assertFalse("no triggers to type with", grid.twoStickOn)
        open(bumpers); assertTrue("bumpers can", grid.twoStickOn)
    }

    // ---- Settings ---------------------------------------------------------------------------------------------------

    private fun <T : View> views(v: View, type: Class<T>): List<T> = (if (type.isInstance(v)) listOf(type.cast(v)!!) else emptyList()) +
        ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it), type) } } ?: emptyList())
    private fun buttonsTab(s: KeyboardSettings, device: Int) = settingsAt("getButtonsIndex", s, device)
    private fun keyboardTab(s: KeyboardSettings, device: Int) = settingsAt("getKeyboardIndex", s, device)
    private fun goTo(a: SettingsActivity, tab: String) { a.tabsForCheck(SettingsActivity::class.java.getDeclaredMethod(tab).apply { isAccessible = true }.invoke(a) as Int, SettingsActivity.WHAT_BUTTONS_DO.takeIf { tab == "getButtonsIndex" }); idle(400) }
    private fun cards(a: SettingsActivity) = row(a, WayCardsRow.TITLE) as WayCardsRow
    private fun turn(a: SettingsActivity, key: Int) { cards(a).requestFocusFromTouch(); idle(200); for (what in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) a.dispatchKeyEvent(KeyEvent(0, 0, what, key, 0, 0, full, 0)); idle(400) }
    private fun settingsAt(tab: String, s: KeyboardSettings, device: Int): SettingsActivity {
        s.save(context); FaceButtons.code(A, device)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(600)
        goTo(a, tab)
        return a
    }
    private fun row(a: SettingsActivity, name: String) = views(a.window.decorView, SettingRow::class.java).firstOrNull { it.rowTitle == name }
    private fun words(v: View) = views(v, android.widget.TextView::class.java).joinToString(" ") { it.text }

    @Test fun theSettingsRow() {
        val off = base.copy(twoStick = false)
        for ((s, device, why) in listOf(Triple(off, oneStick, "Needs a controller with two sticks"),
            Triple(off.copy(tvMode = TvMode.ON), full, "Not in TV mode"), Triple(off.copy(picture = PictureChoice.VERTICAL), full, "Turn on My handheld has sticks first"))) {
            JobHints.resetForCheck()
            val a = keyboardTab(s, device)
            assertFalse("$why: can't be picked", WayToType.TWO_STICKS in cards(a).usable); assertTrue("$why, got ${words(cards(a))}", why in words(cards(a))); a.finish(); idle(200)
        }
        JobHints.resetForCheck()
        val a = keyboardTab(off, full)
        assertEquals(null, row(a, "Buttons that type"))
        turn(a, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("saved", KeyboardSettings.load(context).let { it.twoStick && it.split })
        assertTrue("its layout can be chosen", row(a, "Buttons that type") is ChoiceRow)
        goTo(a, "getButtonsIndex")
        assertTrue("the two that type have their own card", row(a, "Type each half") is BorrowedRow)
        assertEquals("Shift shows where it is now", "{R1}", (row(a, "Shift") as ButtonMapRow).buttons); assertFalse("and nobody moved it", (row(a, "Shift") as ButtonMapRow).moved)
        assertTrue("the cursor is on the D-pad", row(a, "Cursor left") is BorrowedRow)
        assertEquals("Delete keeps its button", "{X}", (row(a, "Delete") as ButtonMapRow).buttons)
        assertEquals("the combinations follow", "{R1} + {X}", a.combosCheck().first { it.first == "Undo" }.second)
        goTo(a, "getKeyboardIndex"); turn(a, KeyEvent.KEYCODE_DPAD_LEFT); goTo(a, "getButtonsIndex")
        assertTrue("off again: the plain list", row(a, "Cursor left") is ButtonMapRow && row(a, "Type each half") == null)
        assertTrue("and nothing was mapped", KeyboardSettings.load(context).jobMapFor("full").isDefault)
        a.finish(); idle(200)
    }

    /** Settings on screen while you swap controllers, with an older Settings still closing: the words follow the one in hand, and it settles. */
    @Test fun settingsFollowsTheControllerInHand() {
        val older = buttonsTab(base, full); val a = buttonsTab(base, oneStick)          // opened with one stick in hand
        FaceButtons.code(A, full); idle(300)
        assertTrue(row(a, "Cursor left") is BorrowedRow)
        FaceButtons.code(A, oneStick); idle(300)
        assertTrue("one stick: the normal buttons", row(a, "Cursor left") is ButtonMapRow)
        FaceButtons.code(A, full); idle(300)
        assertTrue("two sticks again", row(a, "Cursor left") is BorrowedRow)
        base.copy(split = false).save(context); val b = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(400)
        listOf(older, a, b).forEach { it.finish() }; idle(200)
    }

    private companion object { val SWITCHERS = setOf(Job.SHIFT, Job.KEYBOARD_SIZE, Job.SYMBOLS, Job.DELETE) }
}
