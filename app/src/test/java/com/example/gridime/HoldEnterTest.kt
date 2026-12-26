package com.example.gridime

import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import org.junit.Assert.*
import org.junit.Test

/** Hold Enter to send (1.4): what is typed and sent, and in which order, on the real keyboard. */
class HoldEnterTest : RealKeyboard() {
    private val START = KeyEvent.KEYCODE_BUTTON_START; private val A = KeyEvent.KEYCODE_BUTTON_A; private val B = KeyEvent.KEYCODE_BUTTON_B
    private val Y = KeyEvent.KEYCODE_BUTTON_Y; private val X = KeyEvent.KEYCODE_BUTTON_X
    private val LINES = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
    private val CHAT = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION
    /** Everything the app got, in order: text (⏎ a new line as text), "key 66", "action 4". */
    private val got = mutableListOf<String>()
    private var askedApp: () -> Unit = {}

    private fun field(t: Any, n: String): java.lang.reflect.Field { var c: Class<*>? = t.javaClass
        while (c != null) { runCatching { c!!.getDeclaredField(n) }.getOrNull()?.let { it.isAccessible = true; return it }; c = c.superclass }; error("no field $n") }
    private fun chat(s: KeyboardSettings = base, ime: Int = CHAT, kind: Int = LINES) {
        make()
        field(service, "mInputConnection").set(service, object : BaseInputConnection(grid, false) {
            override fun sendKeyEvent(e: KeyEvent): Boolean { if (e.action == KeyEvent.ACTION_DOWN) got += "key ${e.keyCode}"; return true }
            override fun commitText(t: CharSequence?, n: Int): Boolean { got += t.toString().replace("\n", "⏎"); return true }
            override fun performEditorAction(a: Int): Boolean { got += "action $a"; return true }
            override fun getTextBeforeCursor(n: Int, f: Int): CharSequence { askedApp(); return "abc".takeLast(n) }
            override fun getTextAfterCursor(n: Int, f: Int): CharSequence = "def"
            override fun getSelectedText(f: Int): CharSequence? = null
            override fun deleteSurroundingText(b: Int, a: Int): Boolean { got += "del"; return true } })
        info = EditorInfo().apply { inputType = kind; imeOptions = ime }
        field(service, "mInputEditorInfo").set(service, info)
        open(s, kind = kind, ime = ime); got.clear()
    }
    private var info = EditorInfo()
    private fun said(what: String, vararg want: String) { assertEquals(what, want.toList(), got.toList()); got.clear() }
    private fun hold(c: Int, ms: Long) { down(c); idle(ms); up(c); idle(700) }
    /** The highlight walks to the Enter key. */
    private fun toEnter() { val (r, _, _) = grid.keyBoxesForCheck().first { it.second.type == KeyType.ENTER }
        val row = grid.keyBoxesForCheck().filter { it.first == r }; field(grid, "at").get(grid).let { f -> field(f, "row").set(f, r); field(f, "col").set(f, row.indexOfFirst { it.second.type == KeyType.ENTER }) } }

    @Test fun aTapIsANewLineAndAHoldIsSend() {
        chat()
        for (ms in listOf(5L, 60L, 199L, 201L, 500L, 699L)) { hold(START, ms); said("let go at $ms ms", "⏎") }
        for (ms in listOf(705L, 900L, 3000L)) { hold(START, ms); said("held for $ms ms", "action 4") }
        down(START); idle(40); said("nothing yet while it's down"); up(START); said("the new line comes with the let-go, not later", "⏎")
        repeat(5) { down(START); idle(25); up(START); idle(25) }; idle(900); said("five quick ones", "⏎", "⏎", "⏎", "⏎", "⏎")
    }

    @Test fun anyOtherPressPutsTheNewLineInFirst() {
        chat()
        down(START); idle(20); down(Y); idle(30); up(START); up(Y); idle(900); said("Enter, then Space 20 ms later", "⏎", " ")
        down(START); idle(20); down(A); idle(30); up(A); up(START); idle(900); assertEquals("Enter, then a letter", listOf("⏎", 2), listOf(got[0], got.size)); got.clear()
        down(START); idle(20); down(X); idle(30); up(X); up(START); idle(900); said("Enter, then Delete", "⏎", "key 67")
        down(START); idle(20); down(KeyEvent.KEYCODE_BUTTON_L1); up(KeyEvent.KEYCODE_BUTTON_L1); up(START); idle(900); said("Enter, then the cursor", "⏎", "key 21")
        for (c in listOf(KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_DPAD_UP)) {
            down(START); idle(50); down(c); idle(600); up(START); up(c); idle(900); said("Enter, then button $c", "⏎") }
        // a Delete held from before goes on: the new line still comes first, and never Send
        down(X); idle(40); got.clear(); down(START); idle(1200); up(START); up(X); idle(300)
        assertEquals("⏎", got[0]); assertFalse("$got", "action 4" in got)
    }

    @Test fun whateverTakesTheBoxAwayCancels() {
        chat()
        down(START); idle(200); down(B); up(B); idle(50); up(START); idle(900); said("B takes it back"); assertTrue("and the keyboard stays", service.isInputViewShown)
        down(START); idle(200); service.onFinishInputView(false); idle(900); up(START); said("the keyboard goes")
        open(base, kind = LINES, ime = CHAT); got.clear()
        down(START); idle(200); service.onWindowHidden(); idle(900); up(START); said("the window goes")
        down(START); idle(200); service.onStartInputView(info, false); idle(900); up(START); said("another box")
        val t = SystemClock.uptimeMillis(); down(START); idle(200)
        service.onKeyUp(START, KeyEvent(t, t, KeyEvent.ACTION_UP, START, 0, 0, pad, 0, KeyEvent.FLAG_CANCELED)); idle(900); said("the controller goes")
        down(START); idle(200); service.onStartInputView(info, true); idle(100); up(START); idle(900); said("the same box restarted by its app", "⏎")
        // the app restarts its box after Send, with the button still down
        down(START); idle(520); service.onStartInputView(info, true); idle(900); up(START); idle(900); said("still held after Send", "action 4")
    }

    /** The app was busy, and the let-go waits behind it: a tap stays a tap. */
    @Test fun aBusyAppNeverTurnsATapIntoSend() {
        chat()
        askedApp = { askedApp = {}; android.os.Handler(android.os.Looper.getMainLooper()).postAtFrontOfQueue { up(START) } }
        down(START); idle(900); said("the let-go came with the answer", "⏎")
    }

    /** Everywhere else Enter is what it was: on the press, by the same means. */
    @Test fun otherBoxesActOnThePress() {
        val none = EditorInfo.IME_FLAG_NO_ENTER_ACTION
        chat()
        for ((ime, want) in listOf(0 to "key 66", none to "key 66", (none or EditorInfo.IME_ACTION_DONE) to "key 66", (none or EditorInfo.IME_ACTION_NEXT) to "key 66", (none or EditorInfo.IME_ACTION_GO) to "key 66",
            EditorInfo.IME_ACTION_SEND to "action 4", EditorInfo.IME_ACTION_SEARCH to "action 3", EditorInfo.IME_ACTION_GO to "action 2", EditorInfo.IME_ACTION_DONE to "action 6", EditorInfo.IME_ACTION_NEXT to "action 5")) {
            info = EditorInfo().apply { inputType = LINES; imeOptions = ime }; field(service, "mInputEditorInfo").set(service, info)
            open(base, kind = LINES, ime = ime); got.clear()
            down(START); said("box $ime: on the press", want); idle(1000); up(START); idle(500); said("box $ime: and nothing more")
            assertFalse("box $ime: no fill", drawn().any { it.first == "enterfill" })
        }
        // with Shift held it is today's Enter too
        info = EditorInfo().apply { inputType = LINES; imeOptions = CHAT }; field(service, "mInputEditorInfo").set(service, info); open(base, kind = LINES, ime = CHAT); got.clear()
        down(KeyEvent.KEYCODE_BUTTON_R2); idle(30); down(START); said("Shift held: on the press", "key 66"); idle(900); up(START); up(KeyEvent.KEYCODE_BUTTON_R2); idle(300); said("and no Send")
    }

    /** The highlight on the Enter key with A, OK on a remote, a finger, and each half of two sticks. */
    @Test fun everyWayToPressTheEnterKey() {
        chat()
        for (c in listOf(A, KeyEvent.KEYCODE_DPAD_CENTER)) { toEnter(); hold(c, 80); said("$c tapped", "⏎"); hold(c, 700); said("$c held", "action 4") }
        val key = grid.keyBoxesForCheck().first { it.second.type == KeyType.ENTER }.third
        fun touch(a: Int) { val t = SystemClock.uptimeMillis(); MotionEvent.obtain(t, t, a, key.centerX(), key.centerY(), 0).let { grid.onTouchEvent(it); it.recycle() } }
        touch(MotionEvent.ACTION_DOWN); idle(80); touch(MotionEvent.ACTION_UP); idle(600); said("a finger's tap", "⏎")
        touch(MotionEvent.ACTION_DOWN); idle(700); touch(MotionEvent.ACTION_UP); idle(600); said("a finger held", "action 4")
        touch(MotionEvent.ACTION_DOWN); idle(200); touch(MotionEvent.ACTION_CANCEL); idle(600); said("the finger's press taken away")
        down(START); idle(50); touch(MotionEvent.ACTION_DOWN); idle(50); touch(MotionEvent.ACTION_UP); up(START); idle(600); said("two at once: each its own new line", "⏎", "⏎")
    }

    /** Enter on every button it can be given, a trigger that comes twice (as a button and as a signal) included. */
    @Test fun everyButtonEnterCanHave() {
        val spots = Job.entries.filter { it != Job.ENTER }.mapNotNull { it.role }.filter { JobMap.DEFAULT.with(Job.ENTER, it).buttonFor(Job.ENTER) == it }
        assertTrue("$spots", spots.size >= 8)
        for (b in spots) {
            got.clear(); chat(base.withJobMap(JobMap.DEFAULT.with(Job.ENTER, b), "full"))
            hold(b, 80); said("tap on $b", "⏎"); hold(b, 700); said("hold on $b", "action 4")
        }
    }

    @Test fun removeAnimationsStillSends() {
        chat()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 0f)
        try { hold(START, 80); said("tap", "⏎"); hold(START, 699); said("699 ms", "⏎"); hold(START, 720); said("hold", "action 4") }
        finally { android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1f) }
    }
}
