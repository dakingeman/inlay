package com.example.gridime

import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.View
import org.junit.After
import org.junit.Assert.assertEquals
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
 * Real key presses into the real keyboard service, for a controller with its own mapping (1.4).
 * Before this, no check sent a mapped key into onKeyDown: the mapping was only tested as data.
 * - Delete on LB: LB deletes, and X (which deleted before) moves the cursor left
 * - another controller, with no mapping of its own, is not touched
 * - the default map does what the keyboard has always done
 * - a trigger given another job works as a button press and as an axis pull, once each
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w827dp-h412dp-land-xhdpi")
class ServiceMappedKeyTest {
    private val L1 = KeyEvent.KEYCODE_BUTTON_L1; private val R1 = KeyEvent.KEYCODE_BUTTON_R1
    private val L2 = KeyEvent.KEYCODE_BUTTON_L2; private val R2 = KeyEvent.KEYCODE_BUTTON_R2
    private val X = KeyEvent.KEYCODE_BUTTON_X; private val Y = KeyEvent.KEYCODE_BUTTON_Y
    private val START = KeyEvent.KEYCODE_BUTTON_START; private val L3 = KeyEvent.KEYCODE_BUTTON_THUMBL
    private val context get() = RuntimeEnvironment.getApplication()

    private val padA = 11      // a controller with its own mapping
    private val padB = 12      // one with none

    /** What the keyboard sent to the app, in order: "key DEL", "key DPAD_LEFT", "text  ". */
    private val sent = mutableListOf<String>()
    private lateinit var service: GridKeyboardService

    private inner class Recorder(view: View) : BaseInputConnection(view, false) {
        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN) sent += "key " + (NAMES[event.keyCode] ?: event.keyCode); return true
        }
        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean { sent += "text $text"; return true }
        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence = "hello".takeLast(n)
        override fun getTextAfterCursor(n: Int, flags: Int): CharSequence = "world".take(n)
        override fun getSelectedText(flags: Int): CharSequence? = null
        override fun performEditorAction(actionCode: Int): Boolean { sent += "action $actionCode"; return true }
    }

    private val NAMES = mapOf(KeyEvent.KEYCODE_DEL to "DEL", KeyEvent.KEYCODE_DPAD_LEFT to "DPAD_LEFT",
        KeyEvent.KEYCODE_DPAD_RIGHT to "DPAD_RIGHT", KeyEvent.KEYCODE_ENTER to "ENTER")

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun start(settings: KeyboardSettings) {
        settings.copy(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION).save(context)
        ButtonRoles.descriptorOf = { id -> mapOf(padA to "pad-a", padB to "pad-b")[id] }
        service = Robolectric.setupService(GridKeyboardService::class.java)
        val view = service.onCreateInputView()
        val ic = Recorder(view)
        set(service, "mInputConnection", ic)                      // the app's text box
        set(service, "mDecorViewVisible", true); set(service, "mWindowVisible", true)   // so the keyboard counts as shown
        service.onStartInputView(EditorInfo().apply { inputType = android.text.InputType.TYPE_CLASS_TEXT }, false)
        idle(100)
        assertTrue("the keyboard counts as shown", service.isInputViewShown)
        sent.clear()
    }

    private fun set(target: Any, field: String, value: Any) {
        var c: Class<*>? = target.javaClass
        while (c != null) {
            val f = runCatching { c!!.getDeclaredField(field) }.getOrNull()
            if (f != null) { f.isAccessible = true; f.set(target, value); return }
            c = c.superclass
        }
        error("no field $field")
    }

    @Before fun clear() = sent.clear()
    @After fun reset() { ButtonRoles.descriptorOf = null; ButtonRoles.setForCheck(false) }

    /** One tap of [code] from controller [device]: down, a moment, up. */
    private fun tap(code: Int, device: Int, hold: Long = 40) {
        val t = SystemClock.uptimeMillis()
        service.onKeyDown(code, KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, 0, device, 0))
        idle(hold)
        service.onKeyUp(code, KeyEvent(t, t + hold, KeyEvent.ACTION_UP, code, 0, 0, device, 0))
        idle(60)
    }

    private val deleteOnLb = JobMap.DEFAULT.with(Job.DELETE, L1)

    @Test fun deleteOnLbDeletesAndXMovesTheCursorLeft() {
        start(KeyboardSettings().withJobMap(deleteOnLb, "pad-a"))
        tap(L1, padA)
        assertEquals("LB deletes", listOf("key DEL"), sent); sent.clear()
        tap(X, padA)
        assertEquals("X moves the cursor left", listOf("key DPAD_LEFT"), sent)
    }

    @Test fun anotherControllerIsNotTouched() {
        start(KeyboardSettings().withJobMap(deleteOnLb, "pad-a"))
        tap(X, padB)
        assertEquals("pad B: X still deletes", listOf("key DEL"), sent); sent.clear()
        tap(L1, padB)
        assertEquals("pad B: LB still moves the cursor left", listOf("key DPAD_LEFT"), sent); sent.clear()
        tap(L1, padA)
        assertEquals("and pad A keeps its own", listOf("key DEL"), sent)
    }

    @Test fun theOldGlobalMappingStillReachesEveryController() {
        start(KeyboardSettings(buttonRemap = ButtonRemap().with(L1, X).save()))
        tap(L1, padA); assertEquals(listOf("key DEL"), sent); sent.clear()
        tap(L1, padB); assertEquals(listOf("key DEL"), sent); sent.clear()
        tap(L1, 0); assertEquals("a press with no controller name too", listOf("key DEL"), sent)
    }

    @Test fun theDefaultMapDoesWhatTheKeyboardAlwaysDid() {
        start(KeyboardSettings())
        tap(X, padA); assertEquals(listOf("key DEL"), sent); sent.clear()
        tap(L1, padA); assertEquals(listOf("key DPAD_LEFT"), sent); sent.clear()
        tap(R1, padA); assertEquals(listOf("key DPAD_RIGHT"), sent); sent.clear()
        tap(Y, padA); assertEquals(listOf("text  "), sent); sent.clear()
        tap(START, padA); assertTrue("Enter does the app's action or a new line: $sent", sent.size == 1 && (sent[0].startsWith("action") || sent[0] == "key ENTER")); sent.clear()
        val size = KeyboardSettings.load(context).sizeLevel
        tap(L3, padA)
        assertEquals("L3 cycles the size", (size + 1) % 3, KeyboardSettings.load(context).sizeLevel)
    }

    @Test fun swappedFunctionsFollowTheMapForEveryButton() {
        // Space on START and Enter on Y: each button now does the other's job.
        start(KeyboardSettings().withJobMap(JobMap.DEFAULT.with(Job.SPACE, START), "pad-a"))
        tap(START, padA); assertEquals("START types a space", listOf("text  "), sent); sent.clear()
        tap(Y, padA); assertTrue("Y is Enter now: $sent", sent.size == 1 && (sent[0].startsWith("action") || sent[0] == "key ENTER"))
    }

    @Test fun aTriggerGivenAnotherJobActsOnceAsAButtonAndAsAnAxis() {
        // Symbols and Shift's triggers hold Delete (LT) ... as a button press (a controller that sends both a button and an axis)
        start(KeyboardSettings().withJobMap(JobMap.DEFAULT.with(Job.DELETE, L2), "pad-a"))
        tap(L2, padA)
        assertEquals("LT deletes once", listOf("key DEL"), sent); sent.clear()
        idle(200)
        // The same pull reported as an axis only
        fun pull(value: Float, device: Int = padA) {
            val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_UNKNOWN })
            val coords = arrayOf(MotionEvent.PointerCoords().apply { setAxisValue(MotionEvent.AXIS_LTRIGGER, value) })
            val t = SystemClock.uptimeMillis()
            val e = MotionEvent.obtain(t, t, MotionEvent.ACTION_MOVE, 1, props, coords, 0, 0, 1f, 1f, device, 0, InputDevice.SOURCE_JOYSTICK, 0)
            service.onGenericMotionEvent(e); e.recycle()
        }
        pull(1f); idle(40); pull(0f); idle(60)
        assertEquals("an axis pull of LT deletes too", listOf("key DEL"), sent); sent.clear()
        // Pad B has no mapping of its own: its LT is still Symbols, so it deletes nothing
        pull(1f, padB); idle(40); pull(0f, padB); idle(60)
        assertEquals("pad B's LT doesn't delete", emptyList<String>(), sent)
    }
}
