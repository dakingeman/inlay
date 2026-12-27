package com.example.gridime

import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
 * Your buttons (1.3): the button setup, connected.
 * - Settings: one row; A opens the setup; finishing saves it, and the keyboard, badges and picture follow at once
 * - holding Start leaves it, nothing changed; the old rows are gone
 * - old settings (Swap, Type with: Right) read across as the same setup, nobody's buttons change
 * - the tour asks first, on a controller, once; done there, it isn't asked again
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class YourButtonsTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private val A = KeyEvent.KEYCODE_BUTTON_A; private val B = KeyEvent.KEYCODE_BUTTON_B
    private val X = KeyEvent.KEYCODE_BUTTON_X; private val Y = KeyEvent.KEYCODE_BUTTON_Y
    @After fun reset() { ButtonRoles.setForCheck(false); TutorialActivity.askSetup = false }

    private fun android.app.Activity.press(k: Int, wait: Long = 150) {
        val t = SystemClock.uptimeMillis()
        dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, k, 0)); dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, k, 0)); idle(wait)
    }
    private val done = KeyboardSettings(tutorialDone = true, whatsNewSeen = "1.3", picture = PictureChoice.CONTROLLER)
    private lateinit var settings: org.robolectric.android.controller.ActivityController<SettingsActivity>
    @Suppress("UNCHECKED_CAST")
    private fun rows(a: SettingsActivity) = SettingsActivity::class.java.getDeclaredField("focusableRows").apply { isAccessible = true }.get(a) as List<View>
    /** Settings, A on Set up by pressing: what opens is the welcome's own pages, with only the button questions. */
    private fun openSetup(s: KeyboardSettings = done): org.robolectric.android.controller.ActivityController<WelcomeActivity> {
        s.save(context)
        settings = Robolectric.buildActivity(SettingsActivity::class.java).setup(); val a = settings.get(); idle(600)
        while (shadowOf(context).nextStartedActivity != null) Unit
        a.rowForCheck(ButtonRoles.SETUP); idle(600)
        rows(a).first { (it as? SettingRow)?.rowTitle == ButtonRoles.SETUP }.requestFocusFromTouch(); idle(200)
        a.press(if (s.face.select == FaceSetup.RIGHT) B else A, 400)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val opened = shadowOf(context).nextStartedActivity
        assertEquals("the new setup, never the old one", WelcomeActivity::class.java.name, opened?.component?.className)
        settings.pause()
        return Robolectric.buildActivity(WelcomeActivity::class.java, opened).setup().also { idle(300) }
    }
    /** Back to Settings in Android's own order: it comes to the front before the page behind it is gone. */
    private fun back(w: org.robolectric.android.controller.ActivityController<WelcomeActivity>): SettingsActivity {
        assertTrue("it closes by itself", w.get().isFinishing)
        w.pause(); settings.resume(); w.stop().destroy(); idle(400)
        val a = settings.get()
        assertEquals("on the row it began on", ButtonRoles.SETUP, (rows(a).firstOrNull { it.hasFocus() } as? SettingRow)?.rowTitle)
        assertEquals("What's new wasn't marked as seen", "1.3", KeyboardSettings.load(context).whatsNewSeen)
        return a
    }

    private fun taught(presses: List<Int>, sends: List<Int>, s: KeyboardSettings = done): KeyboardSettings {
        val w = openSetup(s)
        presses.forEachIndexed { i, k -> assertTrue("press ${i + 1} is still asked for", !w.get().isFinishing); w.get().press(k, 500) }
        val a = back(w); val saved = KeyboardSettings.load(context)
        assertTrue("saved", saved.faceSetUp); assertEquals("each where it is", sends, saved.face.sends)
        // The next change made in Settings keeps it (it used to put the old buttons back)
        a.rowForCheck("Button hints"); idle(400); rows(a).first { (it as? SettingRow)?.rowTitle == "Button hints" }.requestFocusFromTouch(); idle(100); a.press(if (saved.face.select == FaceSetup.RIGHT) sends[FaceSetup.RIGHT] else sends[FaceSetup.BOTTOM], 200)
        val after = KeyboardSettings.load(context)
        assertTrue("a setting was changed", after.showHints != saved.showHints || after.comboHints != saved.comboHints)
        assertEquals("and the buttons stay", sends, after.face.sends); assertEquals(saved.buttonStyle, after.buttonStyle)
        return after
    }

    @Test fun theUsualFourTakeTwoPresses() { taught(listOf(A, X), FaceSetup.STANDARD) }
    @Test fun bothPairsSwapped() { taught(listOf(B, Y), listOf(Y, X, A, B)); assertEquals("the bottom one types", FaceSetup.SELECT, FaceButtons.code(B, deviceId = -1)) }
    @Test fun onlyOnePairSwapped() { taught(listOf(A, Y), listOf(Y, X, B, A)); taught(listOf(B, X), listOf(X, Y, A, B)) }
    @Test fun numberedButtonsAreAllAsked() { val n = KeyEvent.KEYCODE_BUTTON_1; taught(listOf(n, n + 1, n + 2, n + 3), listOf(n + 1, n + 2, n + 3, n)) }
    @Test fun whichOneTypesStays() { val right = done.withFace(FaceSetup(select = FaceSetup.RIGHT, close = FaceSetup.BOTTOM), null)
        assertEquals("still the right one", FaceSetup.RIGHT, taught(listOf(A, X), FaceSetup.STANDARD, right).face.select) }
    @Test fun aNintendoPadIsAskedWhichTypes() { val w = openSetup(); repeat(2) { w.get().press(KeyEvent.KEYCODE_DPAD_DOWN) }
        w.get().press(B, 500); w.get().press(Y, 500); assertTrue("the second question", !w.get().isFinishing && !KeyboardSettings.load(context).faceSetUp)
        w.get().press(A, 1000); val a = back(w); val s = KeyboardSettings.load(context)
        assertEquals(ButtonStyle.SWITCH, s.buttonStyle); assertEquals(FaceSetup.RIGHT, s.face.select); assertEquals("Settings shows them", ButtonStyle.SWITCH, SettingRow.buttonStyle); a.finish() }
    @Test fun twoSticksStaysOnBehindIt() { RuntimeEnvironment.setQualifiers("w960dp-h540dp-land-xhdpi"); val w = openSetup(done.copy(split = true, twoStick = true)); w.get().press(A, 500); w.get().press(X, 500); back(w)
        assertTrue("the rows still name the two-stick buttons", JobHints.twoStick) }

    @Test fun holdingStartLeavesNothingChanged() {
        val w = openSetup(); w.get().press(A, 500); w.get().press(A, 100)          // (the same one twice counts once)
        val t = SystemClock.uptimeMillis()
        w.get().dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_START, 0)); idle(1000)
        w.get().dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_START, 0)); idle(100)
        back(w)
        assertTrue("nothing saved", !KeyboardSettings.load(context).faceSetUp)
    }

    /** The screens 1.4 replaced are still in the code (their parts and checks are used), but nothing opens them. */
    @Test fun nothingOpensAnOldScreen() {
        val old = setOf("TutorialActivity.kt", "WhatsNewStage.kt", "ButtonSetupView.kt")
        val ways = Regex("""TutorialActivity::class|\bTutorialActivity\(|\bButtonSetupView\(|\bWhatsNewStage\(|\"[^\"]*TutorialActivity""")
        val main = java.io.File("src/main/java/com/example/gridime").listFiles()!!.filter { it.extension == "kt" }; assertTrue(main.size > 50)
        val found = main.filter { it.name !in old }.flatMap { f -> f.readLines().filter { l -> !l.trim().startsWith("*") && !l.trim().startsWith("//") && ways.containsMatchIn(l) }.map { "${f.name}: ${it.trim()}" } }
        assertEquals("opens a screen from before 1.4", emptyList<String>(), found)
        val manifest = java.io.File("src/main/AndroidManifest.xml").readText(); val at = manifest.indexOf(".TutorialActivity")
        assertTrue("and no other app can", at < 0 || "exported=\"false\"" in manifest.substring(at, manifest.indexOf("/>", at)))
    }

    @Test fun oldSettingsReadAcross() {
        val old = KeyboardSettings(swapFaceButtons = true, typeOnRight = true)
        assertEquals("the same buttons as before", FaceSetup.fromOld(true, true), old.face)
        assertTrue("not counted as set up", !old.faceSetUp)
        val done = old.withFace(FaceSetup(), "pad-1")
        assertTrue("after a setup, the old switches are cleared", !done.swapFaceButtons && !done.typeOnRight && done.faceSetUp)
        assertEquals("and the controller has its own", FaceSetup(), done.faceByController["pad-1"])
    }

    @Test fun theTourAsksFirstOnceOnly() {
        TutorialActivity.askSetup = true
        KeyboardSettings(whatsNewSeen = WhatsNew.VERSION).save(context)
        val t = Robolectric.buildActivity(TutorialActivity::class.java).setup().get(); idle(800)
        assertTrue("a new user on a controller: the setup first", t.setupForCheck != null)
        listOf(X, Y, B, A, A, B).forEach { t.press(it) }; t.press(A, 1200)
        assertNull("done, the tour goes on", t.setupForCheck)
        assertTrue("saved", KeyboardSettings.load(context).faceSetUp)
        val again = Robolectric.buildActivity(TutorialActivity::class.java).setup().get(); idle(800)
        assertNull("not asked again", again.setupForCheck)
    }
}
