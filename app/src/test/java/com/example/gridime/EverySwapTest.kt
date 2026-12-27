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

/**
 * Every swap there is, pressed (1.4). Two jobs always swap, so there are 12 x 11 = 132 ways to pick a job and press
 * another job's button, which make 66 different mappings.
 * - Settings: all 132 picks, made on the real Buttons tab, save exactly that swap.
 * - The keyboard: with each of the 66 mappings (and none), all twelve buttons are pressed in the real keyboard, and each
 *   does its one job and nothing else. What each job looks like from outside is written out by hand in [effectOf].
 * - A controller without stick clicks: no pick, and no mapping brought over from elsewhere, can put a job on a button that isn't there,
 *   and Lean keys never hides the key of a job this controller has no button for.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class EverySwapTest {
    private val L3 = KeyEvent.KEYCODE_BUTTON_THUMBL; private val R3 = KeyEvent.KEYCODE_BUTTON_THUMBR
    private val L2 = KeyEvent.KEYCODE_BUTTON_L2; private val R2 = KeyEvent.KEYCODE_BUTTON_R2
    private val Y = KeyEvent.KEYCODE_BUTTON_Y
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private val full = 11; private val small = 12          // a controller with everything, and one without stick clicks
    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = PictureChoice.HANDHELD, autoCaps = false)

    @Before fun pads() {
        ButtonRoles.setForCheck(false); JobHints.resetForCheck()
        ButtonRoles.descriptorOf = { mapOf(full to "full", small to "small")[it] }
        ButtonRoles.missingFor = { if (it == "small") setOf(L3, R3) else emptySet() }; ButtonRoles.hasRightStickFor = { true }
        java.io.File(context.filesDir, FirstTips.TWO_STICKS).createNewFile()          // someone who knows it: the first lesson covers the words
    }
    @After fun reset() { ButtonRoles.hasRightStickFor = null; ButtonRoles.descriptorOf = null; ButtonRoles.missingFor = null; ButtonRoles.setForCheck(false); JobHints.resetForCheck() }

    /** Every pick: a job, and another job's button. */
    private val picks = Job.MAPPABLE.flatMap { job -> JobMap.BUTTONS.filter { it != job.defaultButton }.map { job to it } }
    private fun swapOf(job: Job, button: Int) = JobMap.DEFAULT.with(job, button)

    // ---- Settings ------------------------------------------------------------------------------------------------

    private fun <T : View> views(v: View, type: Class<T>): List<T> =
        (if (type.isInstance(v)) listOf(type.cast(v)!!) else emptyList()) +
            ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it), type) } } ?: emptyList())

    private fun openButtons(): SettingsActivity {
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(600)
        a.tabsForCheck(SettingsActivity::class.java.getDeclaredMethod("getButtonsIndex").apply { isAccessible = true }.invoke(a) as Int, SettingsActivity.WHAT_BUTTONS_DO); idle(400)
        return a
    }
    private fun press(a: SettingsActivity, code: Int, device: Int) {
        val t = SystemClock.uptimeMillis()
        a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, 0, device, 0)); idle(40)
        a.dispatchKeyEvent(KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0, 0, device, 0)); idle(400)
    }
    /** Picks [job]'s row (false: it isn't a live row) and presses [button] on [device]. */
    private fun pick(a: SettingsActivity, job: Job, button: Int, device: Int): Boolean {
        val row = views(a.window.decorView, ButtonMapRow::class.java).firstOrNull { it.job == job.defaultButton } ?: return false
        row.requestFocusFromTouch(); row.performClick(); idle(40)
        press(a, button, device)
        return true
    }
    private fun resetMap(a: SettingsActivity) {
        views(a.window.decorView, ActionRow::class.java).first { it.rowTitle == ButtonRemap.RESET_ROW }.performClick(); idle(150)
    }

    @Test fun everyPickInSettingsSavesThatSwap() {
        assertEquals(132, picks.size)
        base.save(context)
        val a = openButtons(); press(a, KeyEvent.KEYCODE_DPAD_DOWN, full)
        for ((job, button) in picks) {
            val other = Job.ofRole(button)!!
            assertTrue(pick(a, job, button, full))
            val map = KeyboardSettings.load(context).jobMapFor("full")
            assertEquals("${job.label} is on the button pressed", button, map.buttonFor(job))
            assertEquals("${other.label} took its old one", job.defaultButton, map.buttonFor(other))
            for (rest in Job.MAPPABLE - job - other) assertEquals("${rest.label} stayed", rest.defaultButton, map.buttonFor(rest))
            resetMap(a)
            assertTrue("reset", KeyboardSettings.load(context).jobMapFor("full").isDefault)
        }
        a.finish(); idle(200)
    }

    @Test fun noPickLeavesAJobOnAButtonThatIsNotThere() {
        base.save(context)
        val a = openButtons(); press(a, KeyEvent.KEYCODE_DPAD_DOWN, small)
        var made = 0
        for ((job, button) in picks) {
            if (button == L3 || button == R3) continue                    // nobody can press those here
            assertTrue("every job can be picked", pick(a, job, button, small))
            val map = KeyboardSettings.load(context).jobMapFor("small"); if (map.buttonFor(job) == button) made++
            // Enter gives its button to a job that has none (Emre, 27 Dec 2026); nothing else can be left without one
            val gave = job.defaultButton in STICK_CLICKS && button == KeyEvent.KEYCODE_BUTTON_START
            assertEquals("${job.label} on $button: given", gave || job.defaultButton !in STICK_CLICKS, map.buttonFor(job) == button)
            assertEquals("${job.label} on $button: without a button", (STICK_CLICKS.map { Job.ofRole(it)!! }.toSet() - job.takeIf { gave }.let { setOfNotNull(it) } + (if (gave) setOf(Job.ENTER) else emptySet())),
                Job.MAPPABLE.filter { map.buttonFor(it) in STICK_CLICKS }.toSet())
            if (map.isDefault) press(a, KeyEvent.KEYCODE_DPAD_DOWN, small) else resetMap(a)          // (stops waiting; Put all back twice is its Undo)
        }
        assertEquals("the ten jobs with a button here still swap freely, and the two without can have Enter's", 10 * 9 + 2, made)
        a.finish(); idle(200)
    }

    /** The rows of the two stick-click jobs say they have no button; picking up a controller that has them shows it. */
    @Test fun theStickClickJobsSayTheyHaveNoButton() {
        base.save(context)
        val a = openButtons(); press(a, KeyEvent.KEYCODE_DPAD_DOWN, small)
        fun row(name: String) = views(a.window.decorView, SettingRow::class.java).first { it.rowTitle == name }
        for (name in listOf("Change size", "Take suggestion")) assertEquals("$name names no button", "", (row(name) as ButtonMapRow).buttons)
        press(a, KeyEvent.KEYCODE_DPAD_DOWN, full)
        for (name in listOf("Change size", "Take suggestion")) assertTrue("$name has its button again", (row(name) as ButtonMapRow).buttons.isNotEmpty())
        a.finish(); idle(200)
        // An upright handheld with no sticks, whose maker's software says it has the buttons anyway
        base.copy(picture = PictureChoice.VERTICAL, verticalSticks = false).save(context)
        val v = openButtons(); press(v, KeyEvent.KEYCODE_DPAD_DOWN, full)
        fun none() = views(v.window.decorView, ButtonMapRow::class.java).filter { it.buttons.isEmpty() }.map { it.rowTitle }
        assertEquals("the same two there", listOf("Take suggestion", "Change size"), none())
        pick(v, Job.KEYBOARD_SIZE, Y, full); assertTrue("Space needs its button", KeyboardSettings.load(context).jobMapFor("full").isDefault); press(v, KeyEvent.KEYCODE_DPAD_DOWN, full)
        pick(v, Job.KEYBOARD_SIZE, KeyEvent.KEYCODE_BUTTON_START, full); assertEquals("Enter gave its own", listOf("Enter", "Take suggestion"), none())
        assertEquals("and is called by its key", "Enter, hold Enter", JobHints.fill("{job:enter}, hold {name:enter}"))
        // Enter's button given on to Delete, then Enter put back: Delete is never left on a stick click that isn't there
        pick(v, Job.DELETE, KeyEvent.KEYCODE_BUTTON_START, full); views(v.window.decorView, ButtonMapRow::class.java).first { it.rowTitle == "Enter" }.requestFocusFromTouch(); idle(60); press(v, KeyEvent.KEYCODE_BUTTON_X, full)
        assertNothingStranded("Enter put back", KeyboardSettings.load(context).jobMapFor("full"))
        v.finish(); idle(200)
        // The same handheld with a mapping from elsewhere: Space sits on L3. Its row stays live, so Y can have it back
        base.copy(picture = PictureChoice.VERTICAL, verticalSticks = false, buttonRemap = ButtonRemap.of(swapOf(Job.SPACE, L3)).save()).save(context)
        val w = openButtons(); press(w, KeyEvent.KEYCODE_DPAD_DOWN, full)
        assertTrue("Space can be picked", pick(w, Job.SPACE, Y, full))
        assertTrue("and Y takes it back", KeyboardSettings.load(context).jobMapFor("full").isDefault)
        w.finish(); idle(200)
    }

    /** Only the two jobs that live on the stick clicks may be without a button here. */
    private fun assertNothingStranded(where: String, map: JobMap) {
        val lost = Job.MAPPABLE.filter { map.buttonFor(it) == L3 || map.buttonFor(it) == R3 }
        assertEquals("$where: jobs on a button that isn't there", listOf(Job.KEYBOARD_SIZE, Job.TAKE_SUGGESTION), lost)
    }

    // ---- The keyboard --------------------------------------------------------------------------------------------

    private val sent = mutableListOf<String>()
    private lateinit var service: GridKeyboardService
    private val grid get() = get(service, "gridView") as KeyGridView
    private val box = EditorInfo().apply { inputType = android.text.InputType.TYPE_CLASS_TEXT }

    private inner class Recorder(view: View) : BaseInputConnection(view, false) {
        override fun sendKeyEvent(event: KeyEvent): Boolean { if (event.action == KeyEvent.ACTION_DOWN) sent += "key ${event.keyCode}"; return true }
        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean { sent += "text $text"; return true }
        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence = "hello".takeLast(n)
        override fun getTextAfterCursor(n: Int, flags: Int): CharSequence = "world".take(n)
        override fun getSelectedText(flags: Int): CharSequence? = null
        override fun performEditorAction(actionCode: Int): Boolean { sent += "enter"; return true }
    }
    private fun fieldOf(target: Any, name: String): java.lang.reflect.Field {
        var c: Class<*>? = target.javaClass
        while (c != null) { runCatching { c!!.getDeclaredField(name) }.getOrNull()?.let { it.isAccessible = true; return it }; c = c.superclass }
        error("no field $name")
    }
    private fun get(target: Any, name: String): Any? = fieldOf(target, name).get(target)

    private fun startKeyboard(settings: KeyboardSettings) {
        settings.save(context)
        service = Robolectric.setupService(GridKeyboardService::class.java)
        val view = service.onCreateInputView()
        fieldOf(service, "mInputConnection").set(service, Recorder(view))
        showBox()
    }
    /** A fresh text box: shift, symbols, select mode and the highlight all start again. */
    private fun showBox() {
        fieldOf(service, "mDecorViewVisible").set(service, true); fieldOf(service, "mWindowVisible").set(service, true)
        service.onStartInputView(box, false); idle(450)            // longer than a double press, so no press pairs up with the last one
        assertTrue("the keyboard counts as shown", service.isInputViewShown)
    }

    /** One press in a fresh box, and everything it did, as seen from outside. */
    private fun effects(button: Int, device: Int, asAxis: Boolean = false): Set<String> {
        showBox()
        grid.focusLabelNow("g"); grid.setSuggestions(listOf("zelda"), "ze")
        sent.clear()
        val shift = grid.shiftOn; val layer = grid.layerForCheck(); val size = KeyboardSettings.load(context).sizeLevel
        val t = SystemClock.uptimeMillis()
        if (asAxis) pull(button, 1f, device) else service.onKeyDown(button, KeyEvent(t, t, KeyEvent.ACTION_DOWN, button, 0, 0, device, 0))
        idle(40)
        val closing = get(service, "closeOnBUp") as Boolean
        if (asAxis) pull(button, 0f, device) else service.onKeyUp(button, KeyEvent(t, t + 40, KeyEvent.ACTION_UP, button, 0, 0, device, 0))
        idle(60)
        val out = sent.map { if (it.startsWith("text zelda")) "takes zelda" else if (it == "key ${KeyEvent.KEYCODE_ENTER}") "enter" else it }.toMutableList()
        if (closing) out += "closes"
        if (grid.shiftOn != shift) out += "shift"
        if (grid.layerForCheck() != layer) out += "page ${grid.layerForCheck()}"
        if (get(service, "selecting") as Boolean) out += "selecting"
        if (KeyboardSettings.load(context).sizeLevel != size) out += "size"
        assertEquals("nothing happens twice: $out", out.size, out.toSet().size)
        return out.toSet()
    }
    private fun pull(button: Int, value: Float, device: Int) {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_UNKNOWN })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { setAxisValue(if (button == L2) MotionEvent.AXIS_LTRIGGER else MotionEvent.AXIS_RTRIGGER, value) })
        val t = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(t, t, MotionEvent.ACTION_MOVE, 1, props, coords, 0, 0, 1f, 1f, device, 0, InputDevice.SOURCE_JOYSTICK, 0)
        service.onGenericMotionEvent(e); e.recycle()
    }

    /** What each job does, seen from outside. Written by hand: never worked out from the map or the keyboard's code. */
    private val effectOf = mapOf(
        Job.TYPE to "text g", Job.CLOSE to "closes", Job.DELETE to "key ${KeyEvent.KEYCODE_DEL}", Job.SPACE to "text  ",
        Job.CURSOR_LEFT to "key ${KeyEvent.KEYCODE_DPAD_LEFT}", Job.CURSOR_RIGHT to "key ${KeyEvent.KEYCODE_DPAD_RIGHT}",
        Job.SYMBOLS to "page SYMBOLS", Job.SHIFT to "shift", Job.SELECT_TEXT to "selecting", Job.ENTER to "enter",
        Job.KEYBOARD_SIZE to "size", Job.TAKE_SUGGESTION to "takes zelda")

    @Test fun everyButtonDoesItsJobWithEverySwap() {
        val maps = (listOf(null) + picks).map { it to (it?.let { (j, b) -> swapOf(j, b) } ?: JobMap.DEFAULT) }.distinctBy { it.second }
        assertEquals("no swap, and the 66 there are", 67, maps.size)
        var presses = 0
        for ((pick, map) in maps) {
            startKeyboard(base.withJobMap(map, "full"))
            for (button in JobMap.BUTTONS) {
                // By hand: the two jobs of the pick trade buttons, the rest stay
                val own = Job.ofRole(button)!!
                val job = when { pick == null -> own; own == pick.first -> Job.ofRole(pick.second)!!; button == pick.second -> pick.first; else -> own }
                val where = "${pick?.let { "${it.first.label} on ${KeyEvent.keyCodeToString(it.second)}" } ?: "no swap"}: ${KeyEvent.keyCodeToString(button)}"
                assertEquals(where, setOf(effectOf.getValue(job)), effects(button, full)); presses++
                if (button == L2 || button == R2) { assertEquals("$where pulled as an axis", setOf(effectOf.getValue(job)), effects(button, full, asAxis = true)); presses++ }
            }
            service.onDestroy()
        }
        println("EverySwapTest: ${maps.size} mappings, $presses presses")
    }

    /**
     * Every way of typing, every swap and a spread of whole reshuffles, with a full controller and one without stick clicks (Emre, 27 Dec 2026:
     * "make sure that it has all these systems in place … set it up however they want"). Three things have to agree: what the hint on
     * the keyboard says, what the press does, and that no job is lost. Nothing here asks the map what should happen.
     */
    private fun inAWindow() { val w = context.resources.displayMetrics.widthPixels
        Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(android.widget.FrameLayout(context).apply { addView(grid) })
        grid.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); grid.layout(0, 0, w, grid.measuredHeight); idle(100) }
    private fun everyWay(way: WayToType, preset: TwoStickPreset = TwoStickPreset.BUMPERS) { val dice = java.util.Random(27); var presses = 0; val wrong = mutableListOf<String>()
        val mixed = List(25) { JobMap.of(Job.MAPPABLE.zip(JobMap.BUTTONS.shuffled(dice)).toMap()) }
        for (map in (picks.map { (j, b) -> swapOf(j, b) } + JobMap.DEFAULT + mixed).distinct()) for ((pad, name) in listOf(full to "full", small to "small")) {
            startKeyboard(way.on(base.copy(twoStickPreset = preset)).withJobMap(map, name)); inAWindow(); effects(KeyEvent.KEYCODE_DPAD_UP, pad)
            val two = way == WayToType.TWO_STICKS; assertEquals("two sticks is at work", two, grid.twoStickOn)
            val halves = if (!two) emptyList() else if (preset == TwoStickPreset.BUMPERS) listOf(KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1) else listOf(L2, R2)
            val real = JobMap.BUTTONS.filter { pad == full || it != L3 && it != R3 }; val shown = (get(grid, "badges") as BadgePainter).shownAs
            val does = real.associateWith { presses++; effects(it, pad) }; val at = "$way $preset, $name, ${map.save()}"
            for (b in halves) if (does.getValue(b).singleOrNull()?.startsWith("text ") != true) wrong += "$at: ${KeyEvent.keyCodeToString(b)} should type, did ${does[b]}"
            for (job in Job.MAPPABLE) { if (two && (job == Job.CURSOR_LEFT || job == Job.CURSOR_RIGHT)) continue
                val button = ButtonRemap.KEYS.getValue(shown(ButtonRemap.BUTTON_OF.getValue(job.defaultButton!!)))
                if (button !in real) { if (job != Job.KEYBOARD_SIZE && job != Job.TAKE_SUGGESTION && job != Job.ENTER) wrong += "$at: ${job.label} is on a button that isn't there"
                    if (grid.badgeForCheck(ButtonRemap.BUTTON_OF.getValue(job.defaultButton!!))) wrong += "$at: ${job.label}'s hint names a button that isn't there"; continue }
                if (button in halves) wrong += "$at: the hint for ${job.label} names a button that types"
                if (does.getValue(button) != setOf(effectOf.getValue(job))) wrong += "$at: ${job.label}'s hint says ${KeyEvent.keyCodeToString(button)}, which did ${does[button]}" }
            if (two) for ((d, job) in listOf(KeyEvent.KEYCODE_DPAD_LEFT to Job.CURSOR_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT to Job.CURSOR_RIGHT)) if (effects(d, pad) != setOf(effectOf.getValue(job))) wrong += "$at: the D-pad moves the cursor"
            service.onDestroy() }
        println("EverySwapTest $way $preset: $presses presses, ${wrong.size} wrong"); assertTrue("${wrong.size}: " + wrong.take(12).joinToString("\n"), wrong.isEmpty()) }
    @Test fun normalHintsAndPressesAgree() = everyWay(WayToType.NORMAL)
    @Test fun splitHintsAndPressesAgree() = everyWay(WayToType.SPLIT)
    @Test fun twoSticksWithBumpersHintsAndPressesAgree() = everyWay(WayToType.TWO_STICKS)
    @Test fun twoSticksWithTriggersHintsAndPressesAgree() = everyWay(WayToType.TWO_STICKS, TwoStickPreset.TRIGGERS)

    /** No stick clicks (a small controller, or an upright handheld whose software says it has them): the keyboard never names one. */
    @Test fun noHintNamesAStickClickThatIsNotThere() { for ((s, pad, there) in listOf(Triple(base, full, true), Triple(base, small, false), Triple(base.copy(picture = PictureChoice.VERTICAL, verticalSticks = false), full, false))) {
        startKeyboard(s); inAWindow(); effects(KeyEvent.KEYCODE_DPAD_UP, pad); val drawn = grid.badgeForCheck(ControllerButton.R3)
        assertEquals("the first word's badge, ${s.picture}, pad $pad", there, drawn)
        val tip = service.javaClass.getDeclaredMethod("nextWay").apply { isAccessible = true }.invoke(service); if (!there) assertEquals("no tip for a switch it can't press", null, tip)
        // Take suggestion on a button that is there: the badge shows again, with that button
        startKeyboard(s.withJobMap(swapOf(Job.TAKE_SUGGESTION, KeyEvent.KEYCODE_BUTTON_SELECT), if (pad == full) "full" else "small")); inAWindow(); effects(KeyEvent.KEYCODE_DPAD_UP, pad)
        if (pad == full) assertTrue("on Select it is there", grid.badgeForCheck(ControllerButton.R3)); service.onDestroy() } }
    /** Any changes, in every way of typing: X takes the last one back, X puts one job back, Put all back resets, and has its own Undo. */
    @Test fun everyChangeCanBeUndoneInEveryWayOfTyping() { val L1 = KeyEvent.KEYCODE_BUTTON_L1; val X = KeyEvent.KEYCODE_BUTTON_X; val START = KeyEvent.KEYCODE_BUTTON_START; val B = KeyEvent.KEYCODE_BUTTON_B
        for ((way, preset) in WayToType.values().map { it to TwoStickPreset.BUMPERS } + (WayToType.TWO_STICKS to TwoStickPreset.TRIGGERS)) for ((pad, name) in listOf(full to "full", small to "small")) {
            way.on(base.copy(twoStickPreset = preset)).save(context); val a = openButtons(); press(a, KeyEvent.KEYCODE_DPAD_DOWN, pad); val at = "$way $preset $name"
            fun map() = KeyboardSettings.load(context).jobMapFor(name)
            fun x(job: Job) { views(a.window.decorView, ButtonMapRow::class.java).first { it.job == job.defaultButton }.requestFocusFromTouch(); idle(60); press(a, X, pad) }
            pick(a, Job.DELETE, Y, pad); val one = map(); assertEquals("$at: Delete moved", Y, one.buttonFor(Job.DELETE))
            pick(a, Job.CLOSE, KeyEvent.KEYCODE_BUTTON_SELECT, pad); assertNotEquals("$at: a second change", one, map())
            x(Job.CLOSE); assertEquals("$at: X takes back the last change", one, map())
            pick(a, Job.CLOSE, KeyEvent.KEYCODE_BUTTON_SELECT, pad); val two = map()
            x(Job.DELETE); assertEquals("$at: X puts one job back", X, map().buttonFor(Job.DELETE)); assertEquals("$at: and leaves the other", KeyEvent.KEYCODE_BUTTON_SELECT, map().buttonFor(Job.CLOSE))
            pick(a, Job.DELETE, Y, pad); assertEquals(two, map())
            resetMap(a); assertTrue("$at: Put all back", map().isDefault); resetMap(a); assertEquals("$at: and its Undo", two, map()); resetMap(a)
            if (pad == small && way != WayToType.TWO_STICKS) {          // Enter's button given away, then given on: putting Enter back strands nobody
                pick(a, Job.KEYBOARD_SIZE, START, pad); assertEquals("$at: Change size has it", START, map().buttonFor(Job.KEYBOARD_SIZE))
                pick(a, Job.DELETE, START, pad); assertEquals("$at: Delete has it now", START, map().buttonFor(Job.DELETE)); x(Job.ENTER)
                assertEquals("$at: Enter is back", START, map().buttonFor(Job.ENTER)); assertNothingStranded(at, map()) }
            a.finish(); idle(200) } }
    /** A handheld Inlay knows, wrongly read either way: the row says what counts now, and pressing it changes that. */
    @Test fun theSticksSwitchIsNeverDead() { val was = android.os.Build.MODEL; org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build::class.java, "MANUFACTURER", "Retroid"); org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build::class.java, "MODEL", "Retroid Pocket Classic")
        val s = base.copy(picture = PictureChoice.AUTO); assertEquals(DeviceKind.VERTICAL, Controls.of(context, s).kind)
        for ((maker, model, has) in listOf(Triple("Retroid", "Retroid Pocket Classic", false), Triple("Anbernic", "RG 405V", true))) {
            org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build::class.java, "MANUFACTURER", maker); org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build::class.java, "MODEL", model)
            s.save(context); val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(600); fun now() = Controls.of(context, KeyboardSettings.load(context)).sticks
            fun row(): ToggleRow { a.tabsForCheck(SettingsActivity::class.java.getDeclaredMethod("getButtonsIndex").apply { isAccessible = true }.invoke(a) as Int, SettingsActivity.YOUR_CONTROLLER); idle(400)
                return views(a.window.decorView, ToggleRow::class.java).first { it.rowTitle == SettingsActivity.STICKS_ROW } }
            assertEquals(model, has, now()); row().performClick(); idle(400); assertEquals("$model: corrected", !has, now()); row().performClick(); idle(400); assertEquals("$model: and back", has, now()); a.finish(); idle(200) }
        org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build::class.java, "MODEL", was) }

    // ---- The gap: a job on a button that isn't there -------------------------------------------------------------

    /** Exactly how it happened: Keyboard size picked in Settings, Space's button pressed, on a controller with no stick clicks. */
    @Test fun spaceSurvivesPickingKeyboardSizeWithoutStickClicks() {
        base.copy(leanKeys = true).save(context)
        val a = openButtons(); press(a, KeyEvent.KEYCODE_DPAD_DOWN, small)
        pick(a, Job.KEYBOARD_SIZE, Y, small)
        a.finish(); idle(200)
        startKeyboard(KeyboardSettings.load(context))
        assertEquals("the button for Space still types a space", setOf("text  "), effects(Y, small))
    }

    /** A mapping made on another controller (the old one for everybody) reaches this one with every job still on a button it has. */
    @Test fun aMappingFromElsewhereIsPutRightForAControllerWithoutStickClicks() {
        for ((job, button) in picks) {
            val s = base.copy(buttonRemap = ButtonRemap.of(swapOf(job, button)).save())
            assertNothingStranded("${job.label} on $button", s.jobMapFor("small"))
            assertEquals("a controller that has them keeps the swap", swapOf(job, button), s.jobMapFor("full"))
        }
        val both = JobMap.DEFAULT.with(Job.KEYBOARD_SIZE, Y).with(Job.TAKE_SUGGESTION, L3).with(Job.DELETE, R3)
        assertNothingStranded("both stick clicks taken", base.withJobMap(both, "small").jobMapFor("small"))
        startKeyboard(base.withJobMap(both, "small"))
        for (button in JobMap.BUTTONS - L3 - R3) assertEquals("one job each", 1, effects(button, small).size)
    }

    /** Lean keys: a job this controller has no button for keeps its key, from the first press of that controller. */
    @Test fun leanKeysKeepsTheKeyOfAJobWithoutAButton() {
        ButtonRoles.missingFor = { if (it == "small") setOf(L2, R2, L3, R3) else emptySet() }     // a small pad: no triggers either
        startKeyboard(base.copy(leanKeys = true))
        fun types() = grid.keyBoxesForCheck().map { it.second.type }.toSet()
        effects(Y, full); showBox()
        val lean = types()
        assertFalse("everything there: Shift and Symbols are left off", KeyType.SHIFT in lean || KeyType.LAYER in lean)
        effects(Y, small); showBox()
        val kept = types()
        assertTrue("no triggers: Shift and Symbols keep their keys, got $kept", KeyType.SHIFT in kept && KeyType.LAYER in kept)
        assertFalse("Space has a button, so its key still goes", KeyType.SPACE in kept)
    }

    @Test fun aTriggerThatIsOnlyAnAxisIsNotMissing() {
        val keys = intArrayOf(L2, R2, L3, R3)
        val none = listOf(BooleanArray(4))
        assertEquals(setOf(L2, R2, L3, R3), ButtonRoles.missingFrom(keys, none) { false })
        assertEquals("LT as an axis, RT as gas", setOf(L3, R3), ButtonRoles.missingFrom(keys, none) { it == MotionEvent.AXIS_LTRIGGER || it == MotionEvent.AXIS_GAS })
        assertEquals("one part of the controller has the stick clicks", setOf(L2, R2),
            ButtonRoles.missingFrom(keys, none + booleanArrayOf(false, false, true, true)) { false })
    }
}
