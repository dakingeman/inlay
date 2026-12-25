package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Try your buttons' ten lights (1.4): when they show, what a slip and a pause do, that they rest when nothing changes, and where they sit. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class FollowLightsTest {
    private val up = KeyEvent.KEYCODE_DPAD_UP; private val dn = KeyEvent.KEYCODE_DPAD_DOWN; private val lf = KeyEvent.KEYCODE_DPAD_LEFT; private val rg = KeyEvent.KEYCODE_DPAD_RIGHT
    private val code = listOf(up, up, dn, dn, lf, rg, lf, rg, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_A)
    private lateinit var a: SettingsActivity
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun field(n: String) = SettingsActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(a)
    private fun call(n: String) = SettingsActivity::class.java.getDeclaredMethod(n).apply { isAccessible = true }.invoke(a)
    private fun open(full: Boolean = true, picture: PictureChoice = PictureChoice.HANDHELD) {
        KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, picture = picture, testFullScreen = full, showPreview = false).save(RuntimeEnvironment.getApplication())
        a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(1000); a.tabsForCheck(call("getButtonsIndex") as Int); idle(400); call("startButtonTest"); idle(900) }
    private val lights get() = field("followLights") as FollowLights
    private fun press(k: Int, gap: Long = 200) { val t = SystemClock.uptimeMillis(); a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, k, 0)); idle(40); a.dispatchKeyEvent(KeyEvent(t, t + 40, KeyEvent.ACTION_UP, k, 0)); idle(gap) }
    private fun shown() = lights.lightsForCheck().first > 0f
    private fun lit() = lights.lightsForCheck().second.count { it > 0.5f }

    @Test fun nothingBeforeSix() { open()
        code.take(5).forEach { press(it); assertFalse("five or fewer show nothing", shown()) }; press(code[5]); assertTrue("six do", shown()); assertEquals(6, lit())
        press(code[6]); assertEquals(7, lit()); idle(600); assertEquals("fully there, and resting", 1f, lights.lightsForCheck().first); assertFalse(lights.movingForCheck()) }

    @Test fun rushingOrMashingShowsNothing() { open()
        code.take(8).forEach { press(it, gap = 20); assertFalse("rushed", shown()) }; idle(3500)
        val rnd = java.util.Random(4); repeat(400) { press(code[rnd.nextInt(4)], gap = 100); if (shown()) fail("random presses, after $it") } }

    @Test fun aSlipDrainsThenFadesAndThreeBringThemBack() { open(); code.take(7).forEach { press(it) }; idle(500)
        press(KeyEvent.KEYCODE_BUTTON_X, gap = 0); val mid = lights.lightsForCheck().second; assertTrue("right to left: $mid", mid[6] < mid[0]); idle(500); assertEquals(0, lit()); assertEquals("faint for a moment", 1f, lights.lightsForCheck().first)
        idle(1700); assertFalse("then gone", shown()); code.take(2).forEach { press(it); assertFalse(shown()) }; press(code[2]); assertTrue("three bring them back", shown()); assertEquals(3, lit())
        repeat(4) { press(KeyEvent.KEYCODE_BUTTON_X); idle(2800) }; assertFalse(shown()); code.take(5).forEach { press(it); assertFalse("ten seconds on: from the start again", shown()) }; press(code[5]); assertTrue(shown())
        idle(3100); idle(2300); assertFalse("a pause fades them", shown()); assertFalse(lights.movingForCheck()) }

    @Test fun theyFadeUnderTheRewardAndEndWithTheTest() { open(); code.forEach { press(it, 150) }; idle(1200); assertFalse("the reward has the stage", shown())
        open(); code.take(7).forEach { press(it) }; assertTrue(shown()); call("endButtonTest"); assertFalse("the test is over", shown()) }

    /** On the pictured screen, or under the words for a picture without one; never on the words, never off the page. */
    private fun sits(what: String, picture: PictureChoice, full: Boolean, screen: Boolean) { open(full, picture); code.take(7).forEach { press(it) }; idle(500)
        val dock = field("dock") as View; val b = Bitmap.createBitmap(dock.width, dock.height, Bitmap.Config.ARGB_8888); dock.draw(Canvas(b))
        System.getenv("INLAY_PROBE")?.let { d -> File(d).mkdirs(); File(d, "lights-$what-${if (full) "full" else "page"}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val r = lights.drawnForCheck!!; assertTrue("$what: on the page ($r in ${dock.width} x ${dock.height})", r.left >= 0 && r.top >= 0 && r.right <= dock.width && r.bottom <= dock.height)
        val p = field(if (full) "fullPicture" else "guidePicture") as DevicePictureView; val d = IntArray(2).also(dock::getLocationInWindow); val l = IntArray(2)
        if (screen) { p.getLocationInWindow(l); val s = p.screenInView()!!.apply { offset((l[0] - d[0]).toFloat(), (l[1] - d[1]).toFloat()) }; assertTrue("$what: on its screen ($r in $s)", s.contains(r)) }
        else { val w = field(if (full) "fullCaption" else "liveCaption") as android.view.ViewGroup; w.getLocationInWindow(l); val bottom = l[1] - d[1] + (0 until w.childCount).maxOf { w.getChildAt(it).bottom }; assertTrue("$what: under the words (${r.top} under $bottom)", r.top >= bottom) } }
    @Test fun sitsOnTheOdin() { for (f in listOf(true, false)) { sits("odin-handheld", PictureChoice.HANDHELD, f, true); sits("odin-controller", PictureChoice.CONTROLLER, f, false); sits("odin-vertical", PictureChoice.VERTICAL, f, true) } }
    @Test @Config(qualifiers = "w480dp-h312dp-land-xhdpi") fun sitsOnSmall() { sits("small-handheld", PictureChoice.HANDHELD, true, true); sits("small-controller", PictureChoice.CONTROLLER, true, false) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun sitsOnAPhone() { sits("phone-handheld", PictureChoice.HANDHELD, true, true); sits("phone-controller", PictureChoice.CONTROLLER, true, false) }
}
