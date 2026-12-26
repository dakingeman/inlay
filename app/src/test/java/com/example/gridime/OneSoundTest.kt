package com.example.gridime

import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Random

private const val A = KeyEvent.KEYCODE_BUTTON_A
private const val B = KeyEvent.KEYCODE_BUTTON_B
private const val X = KeyEvent.KEYCODE_BUTTON_X
private const val Y = KeyEvent.KEYCODE_BUTTON_Y
private const val L1 = KeyEvent.KEYCODE_BUTTON_L1
private const val R1 = KeyEvent.KEYCODE_BUTTON_R1
private const val L2 = KeyEvent.KEYCODE_BUTTON_L2
private const val R2 = KeyEvent.KEYCODE_BUTTON_R2
private const val L3 = KeyEvent.KEYCODE_BUTTON_THUMBL
private const val R3 = KeyEvent.KEYCODE_BUTTON_THUMBR
private const val START = KeyEvent.KEYCODE_BUTTON_START
private const val SELECT = KeyEvent.KEYCODE_BUTTON_SELECT
private const val UP = KeyEvent.KEYCODE_DPAD_UP
private const val DOWN = KeyEvent.KEYCODE_DPAD_DOWN
private const val LEFT = KeyEvent.KEYCODE_DPAD_LEFT
private const val RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT
private val ALL = listOf(A, B, X, Y, L1, R1, L2, R2, L3, R3, START, SELECT, UP, DOWN, LEFT, RIGHT)

private fun ear(owner: Any) = SoundEar(owner.javaClass.getDeclaredField("feedback").apply { isAccessible = true }.get(owner) as Feedback)

/**
 * One press, one sound, right away (Emre, 26 Dec 2026: "make sure that there are no more weird double sound glitches …
 * they feel cheap"). On the real keyboard: each press by name, then hundreds of random ones.
 */
class OneSoundTest : RealKeyboard() {
    private lateinit var ear: SoundEar
    private fun begin(s: KeyboardSettings = base, kind: Int = InputType.TYPE_CLASS_TEXT, ime: Int = 0) {
        make(); open(s, kind = kind, ime = ime); ear = ear(service); ear.load(); ear.idle(100)
    }
    private fun press(c: Int, held: Long = 40) { down(c); ear.listen(); ear.idle(held); up(c); ear.listen(); ear.idle(40) }
    private fun hears(what: String, vararg want: String, act: () -> Unit) {
        ear.idle(1000); ear.start(); act(); ear.idle(1000); assertEquals("$what: $ear", want.toList(), ear.sounds)
    }

    /** The letter sounds as you press, the accents as they open; letting go or going on with another button adds nothing. */
    @Test fun accentsNeverSoundTwice() {
        begin(); text.append("hello wor")
        fun held(then: () -> Unit) { grid.focusLabelNow("e"); down(A); ear.idle(900); ear.start(); then(); up(A); ear.idle(300) }
        for (ms in listOf(400L, 480L, 700L)) hears("e held $ms ms", "type", "on") { grid.focusLabelNow("e"); press(A, ms) }
        hears("e, and one along", "type", "on", "move", "type") { grid.focusLabelNow("e"); down(A); ear.idle(900); press(RIGHT); up(A) }
        hears("Delete", "delete") { held { press(X) } }
        hears("Space", "space") { held { press(Y) } }
        hears("the cursor", "move") { held { press(L1) } }
        hears("Enter", "confirm") { held { press(START) } }
        hears("B", "back") { held { press(B) } }
        hears("Symbols", "on") { held { press(L2) } }
    }

    /** Up is on and down is off, everywhere: back to normal falls, and undo is a step back. */
    @Test fun soundsSayWhatHappened() {
        begin(base.copy(undoCombo = true)); text.append("hello")
        hears("Large", "on") { press(L3) }; hears("Largest", "on") { press(L3) }; hears("back to normal size", "off") { press(L3) }
        fun way() { down(R2); ear.idle(60); press(L3); up(R2) }
        hears("Split", "on") { way() }; hears("Two sticks", "on") { way() }; hears("back to Normal", "off") { way() }
        hears("undo", "back") { down(R2); ear.idle(60); press(X); up(R2) }
    }

    @Test fun sendHasItsOwnSound() {
        begin(kind = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE, ime = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION)
        hears("a tap", "confirm") { press(START) }
        hears("held until it sends", "confirm", "send") { press(START, 900) }
    }

    /** A pad that sends LT as a button and as an axis: however slow the pull, the page changes once and stays. */
    @Test fun oneSlowPullIsOnePull() {
        begin(base.copy(language2 = Language.GERMAN))
        fun axis(lt: Float) {
            val t = android.os.SystemClock.uptimeMillis()
            val at = MotionEvent.PointerCoords().apply { setAxisValue(MotionEvent.AXIS_LTRIGGER, lt) }
            service.onGenericMotionEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_MOVE, 1, arrayOf(MotionEvent.PointerProperties().apply { id = 0 }),
                arrayOf(at), 0, 0, 1f, 1f, pad, 0, android.view.InputDevice.SOURCE_JOYSTICK, 0)); ear.listen()
        }
        for (gap in listOf(20L, 100L, 250L)) {
            hears("the button first, the axis $gap ms later", "on") { down(L2); ear.idle(gap); axis(1f); ear.idle(80); axis(0f); ear.idle(gap); up(L2) }
            assertEquals("SYMBOLS", grid.layerForCheck()); grid.resetLayer()
            hears("the axis first, the button $gap ms later", "on") { axis(1f); ear.idle(gap); down(L2); ear.idle(80); up(L2); ear.idle(gap); axis(0f) }
            assertEquals("SYMBOLS", grid.layerForCheck()); grid.resetLayer()
            hears("Shift held: the next language, once", "on") { down(R2); ear.idle(60); down(L2); ear.idle(gap); axis(1f); ear.idle(80); axis(0f); up(L2); up(R2) }
        }
    }

    /** A sound still loading plays only while it belongs to the press, and never several at once. */
    @Test fun nothingPlaysLate() {
        val pack = base.copy(soundPack = SoundPack.THOCK)
        begin(); val feedback = GridKeyboardService::class.java.getDeclaredField("feedback").apply { isAccessible = true }.get(service) as Feedback
        fun loading(what: String, wait: Long, vararg want: String, act: () -> Unit) {
            feedback.update(base); feedback.update(pack); ear.idle(300); ear.start(); act(); ear.idle(wait); ear.load(); ear.idle(500)
            assertEquals("$what: $ear", want.toList(), ear.sounds)
        }
        loading("ready soon after", 60, "space") { press(Y) }
        loading("ready much later", 400) { press(Y) }
        loading("three presses while it loads", 20, "confirm") { press(Y, 5); press(X, 5); press(START, 5) }
    }

    /** Whatever is pressed, in whatever order: never two sounds at the same moment. */
    private fun anything(seed: Long, s: KeyboardSettings) {
        begin(s); val r = Random(seed); val done = ArrayDeque<String>()
        repeat(400) { n ->
            if (n % 40 == 0) { open(s); text.setLength(0); text.append("some words here "); ear.load() }
            val c = ALL[r.nextInt(ALL.size)]; val held = listOf(20L, 60L, 420L, 900L)[r.nextInt(4)]
            done += "${KeyEvent.keyCodeToString(c).removePrefix("KEYCODE_")} $held ms"; if (done.size > 6) done.removeFirst()
            ear.idle(120); ear.start(); down(c); ear.listen()
            val two = r.nextInt(4) == 0
            if (two) { ear.idle(200); val d = ALL[r.nextInt(ALL.size)]; done += "with ${KeyEvent.keyCodeToString(d)}"; ear.start(); press(d) }
            ear.idle(held); up(c); ear.listen()
            // with two buttons down, one can repeat just as the other is pressed: those are two things you do
            assertFalse("seed $seed, press $n, after $done: $ear", ear.doubled(if (two) 1 else SoundEar.DOUBLE_MS))
        }
    }
    @Test fun anythingInNormal() = anything(1, base)
    @Test fun anythingInSplit() = anything(2, base.copy(split = true, language2 = Language.GERMAN))
    @Test fun anythingInTwoSticks() = anything(3, base.copy(split = true, twoStick = true))
    @Test fun anythingWithFewerKeys() = anything(4, base.copy(leanKeys = true))
}

/** The same for Settings, with every press going through the window as Android sends it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class OneSoundSettingsTest {
    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = PictureChoice.HANDHELD,
        language2 = Language.GERMAN, retroUnlocked = true)
    private lateinit var a: SettingsActivity
    private lateinit var ear: SoundEar
    @After fun reset() { JobHints.resetForCheck() }

    private fun open() {
        base.save(RuntimeEnvironment.getApplication())
        a = Robolectric.buildActivity(SettingsActivity::class.java).setup().windowFocusChanged(true).get(); ear = ear(a); ear.idle(900)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false); ear.idle(50)
        ear.load(); a.tabsForCheck(0); ear.idle(600)
    }
    private fun <T> part(name: String): T {
        @Suppress("UNCHECKED_CAST") return SettingsActivity::class.java.getDeclaredField(name).apply { isAccessible = true }.get(a) as T
    }
    private fun rows() = part<List<SettingRow>>("focusableRows")
    private fun go(row: String) { rows().first { it.rowTitle == row }.requestFocusFromTouch(); ear.idle(600) }
    private fun down(c: Int, repeat: Int = 0) { SoundEar.press(a.window.decorView, KeyEvent.ACTION_DOWN, c, repeat); ear.idle(1) }
    private fun up(c: Int) { SoundEar.press(a.window.decorView, KeyEvent.ACTION_UP, c); ear.idle(1) }
    private fun hears(what: String, vararg want: String, c: Int) {
        ear.idle(800); ear.load(); ear.start(); down(c); ear.idle(40); up(c); ear.idle(1200); assertEquals("$what: $ear", want.toList(), ear.sounds)
    }

    @Test fun findOpensAndClosesWithOneSound() {
        open()
        hears("Find opens, the keyboard with it", "on", c = START)
        hears("the keyboard down, to look through the matches", "off", c = B)
        hears("up again", "on", c = Y); hears("down", "off", c = B)
        hears("Find closes", "back", c = B)
        hears("Find opens", "on", c = START); hears("a letter", "type", c = A); hears("to the match", "confirm", c = START)
        ear.idle(500); a.tabsForCheck(5); go("Search settings"); hears("Find from its row", "confirm", c = A)
    }

    @Test fun jumpsTabsAndSteps() {
        open()
        hears("a group further", "space", c = R2); hears("and back", "space", c = L2)
        hears("the next tab", "space", c = R1); hears("the tab before", "space", c = L1)
        rows()[1].requestFocusFromTouch(); ear.idle(600)
        hears("a row up", "move", c = UP); hears("up to the tabs", "move", c = UP); hears("down to the page", "move", c = DOWN)
        hears("the keyboard", "on", c = Y)
        hears("Large", "on", c = L3); hears("Largest", "on", c = L3); hears("normal again", "off", c = L3)
        hears("the keyboard away", "off", c = Y)
    }

    /** A row that also shows what it does still makes one sound, and "Try every sound" really is every sound, one run at a time. */
    @Test fun rowsThatPlaySomething() {
        open(); a.tabsForCheck(4); ear.idle(500); go("Fine-tune"); hears("the door", "space", c = A)
        go("Navigation ticks"); hears("off", "off", c = LEFT); hears("on", "on", c = RIGHT)
        go("Try every sound"); ear.start(); down(A); up(A); ear.idle(7000)
        assertEquals("$ear", listOf("confirm", "move", "type", "space", "delete", "on", "off", "lock", "select_all", "confirm", "send", "back"), ear.sounds)
        ear.start(); down(A); up(A); ear.idle(1000); down(UP); up(UP); ear.idle(2000)
        assertEquals("the next press ends it: $ear", listOf("confirm", "move", "type", "move"), ear.sounds)
    }

    /** A theme with sounds of its own is heard in them the moment it's picked, not in the sounds you're leaving. */
    @Test fun aThemeSoundsLikeItself() {
        open(); a.tabsForCheck(2); ear.idle(500); go("Collection")
        ear.start(); down(RIGHT); ear.load(); up(RIGHT); ear.idle(900)
        val own = Palette.toneAt(Palette.RETRO_BASE).ownSound!!
        assertEquals("$ear", listOf("${own.file}_type"), ear.heard.map { it.second })
    }

    /** Android clicks by itself when it moves the highlight, so it never gets to: every D-pad press is taken here, on every page. */
    @Test fun androidNeverClicksOnTop() {
        open(); var short = 0
        for (t in 0 until 6) for (d in listOf(null) + a.doorsForCheck(t)) {
            a.tabsForCheck(t); ear.idle(300); if (d != null) { go(d); down(A); up(A); ear.idle(600) }
            if (part<View>("scroll").let { !it.canScrollVertically(1) && !it.canScrollVertically(-1) }) short++
            val seen = mutableSetOf<String>()
            for (c in listOf(DOWN, DOWN, DOWN, UP, UP, UP, UP, UP, DOWN, LEFT)) {
                assertTrue("tab $t, $d: button $c was left to Android on ${a.window.decorView.findFocus()}", a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, c))); ear.idle(200)
                rows().firstOrNull { it.hasFocus() }?.let { seen += it.rowTitle }
            }
            assertTrue("tab $t, $d: the highlight moves: $seen", seen.size >= minOf(2, rows().size))
        }
        assertTrue("pages too short to scroll were among them", short > 0)
    }

    private fun anything(seed: Long) {
        open(); val r = Random(seed); val done = ArrayDeque<String>(); val app = shadowOf(RuntimeEnvironment.getApplication())
        // mostly moving about and pressing, as people do
        val often = ALL + listOf(DOWN, DOWN, DOWN, UP, A, A, A, LEFT, RIGHT, R1) - listOf(R3, SELECT)
        repeat(350) { n ->
            if (a.isFinishing || n % 70 == 0) { a.finish(); open(); a.tabsForCheck(r.nextInt(6)); ear.idle(300) }
            val c = often[r.nextInt(often.size)]; val at = rows().firstOrNull { it.hasFocus() }?.rowTitle ?: "the tabs"
            done += "${KeyEvent.keyCodeToString(c).removePrefix("KEYCODE_")} on $at"; if (done.size > 5) done.removeFirst()
            ear.idle(if (r.nextInt(3) == 0) 500 else 60); ear.load(); ear.start(); down(c); ear.idle(40); up(c); ear.idle(300)
            assertFalse("seed $seed, press $n, after $done: $ear", ear.doubled())
            while (app.nextStartedActivity != null) Unit
        }
    }
    @Test fun anythingOnce() = anything(1)
    @Test fun anythingTwice() = anything(2)
}

/** And for the tour, where a press can also finish a step. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w827dp-h412dp-land-xhdpi")
class OneSoundTourTest {
    @After fun reset() { TutorialActivity.yourTurn = false; ButtonRoles.setForCheck(false); JobHints.resetForCheck() }

    private fun anything(seed: Long) {
        TutorialActivity.yourTurn = true
        KeyboardSettings(whatsNewSeen = WhatsNew.VERSION).save(RuntimeEnvironment.getApplication())
        var a: TutorialActivity? = null; lateinit var ear: SoundEar; val r = Random(seed); val done = ArrayDeque<String>()
        repeat(300) { n ->
            if (a == null || a!!.isFinishing) { a = Robolectric.buildActivity(TutorialActivity::class.java).setup().get(); ear = ear(a!!); ear.idle(1500); ear.load() }
            val c = (ALL + listOf(A, A, A, RIGHT, RIGHT, START))[r.nextInt(ALL.size + 6)]
            done += KeyEvent.keyCodeToString(c).removePrefix("KEYCODE_"); if (done.size > 6) done.removeFirst()
            ear.idle(150); ear.start()
            a!!.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, c)); ear.listen(); ear.idle(50)
            a!!.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, c)); ear.listen(); ear.idle(if (r.nextInt(3) == 0) 900 else 100)
            assertFalse("seed $seed, press $n, after $done: $ear", ear.doubled())
        }
    }
    @Test fun anythingOnce() = anything(1)
    @Test fun anythingTwice() = anything(2)
}
