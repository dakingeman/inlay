package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import kotlin.math.abs

/** A button held to do something shows it at once, says how far it is, and runs back when you let go early (Emre, 27 Dec 2026). One look everywhere. */
class HoldMarkTest : StageRig() {
    private val START = KeyEvent.KEYCODE_BUTTON_START; private val B = KeyEvent.KEYCODE_BUTTON_B
    private fun picture(v: View) = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
    /** How much of your colour this view shows. */
    private fun lit(v: View, bottom: Float = 1f): Int { val b = picture(v); val p = IntArray(b.width * b.height); b.getPixels(p, 0, b.width, 0, 0, b.width, b.height); b.recycle(); val a = SettingsStyle.accent
        return p.drop(((1 - bottom) * v.height).toInt() * v.width).count { c -> c ushr 24 > 250 && (0..16 step 8).all { abs((c shr it and 255) - (a shr it and 255)) < 8 } } }
    private fun save(v: View, n: String) { if (!java.io.File("build/light-shots").exists()) return; java.io.File("build/light-shots-out").apply { mkdirs() }.resolve("$n.png").outputStream().use { picture(v).compress(Bitmap.CompressFormat.PNG, 100, it) } }

    /** Held for a while, let go, held again and to the end. [ms]: when it happens. */
    private fun whole(n: String, v: View, ms: Long, bottom: Float, down: () -> Unit, up: () -> Unit, happened: () -> Boolean) {
        val none = lit(v, bottom); down(); val first = lit(v, bottom); assertTrue("$n: nothing in the first frame", first > none + 20)
        var was = first; val seen = mutableListOf(first); while (seen.size < 10) { idle(ms / 20); val now = lit(v, bottom); assertTrue("$n: grows, $was to $now", now >= was); was = now; seen += now }
        assertTrue("$n: too little to see, $seen", seen.last() > 2 * first); save(v, "hold-$n"); assertFalse(happened())
        up(); idle(48); val back = lit(v, bottom); assertTrue("$n: runs back, not gone at once", back < was && back > none); idle(300); assertEquals("$n: nothing left", none, lit(v, bottom)); idle(ms); assertFalse("$n: let go early, nothing happens", happened())
        // on the way back, pressed again: on from there, and still full just when it happens
        down(); idle(ms * 3 / 4); val high = lit(v, bottom); up(); idle(32); val low = lit(v, bottom); down(); lit(v, bottom).let { assertTrue("$n: goes on from where it was, $it not $low, below $high", it.toFloat() in low * .87f..high.toFloat()) }; idle(ms - 40); assertFalse("$n: too soon", happened()); assertTrue("$n: all but full", lit(v, bottom) > high); idle(60); assertTrue("$n: full, and it happens", happened()); up(); idle(400) }

    @Test fun skippingNews() { val a = news(); idle(300); until<FewerHero>(a); idle(1000); a.shown!!.hero.stop(); idle(600); whole("skip", a.shown!!.bar, 800, 1f, { send(a, START, true) }, { send(a, START, false) }) { a.isFinishing } }
    @Test fun skippingTheWelcome() { val a = welcome(); idle(600); whole("welcome", a.shown!!.bar, 800, 1f, { send(a, START, true) }, { send(a, START, false) }) { a.isFinishing } }

    /** The cover and the last page have Close and Done, and no room is taken for a hold. Held, it says so there too; a tap shows nothing. */
    @Test fun whereNoHintNamesIt() { val a = news(); idle(300); val bar = a.shown!!.bar; val none = picture(bar)
        send(a, START, true); idle(80); assertTrue("a tap changes nothing", picture(bar).sameAs(none)); idle(320); assertTrue(lit(bar) > 200); save(bar, "hold-cover"); assertFalse(a.isFinishing); send(a, START, false); idle(400); assertTrue("back as it was", picture(bar).sameAs(none)) }

    /** The let-go never comes (something opened on top): it runs back, and nothing happens later. */
    @Test fun theLetGoNeverComes() { val a = news(); idle(300); send(a, START, true); idle(300); a.onWindowFocusChanged(false); idle(2000); assertFalse(a.isFinishing); send(a, START, false); idle(100); assertEquals("nor is it a tap", 0, a.shown!!.hero.let { if (it is CoverKeys) 0 else 1 }) }

    private fun call(o: Any, n: String) = SettingsActivity::class.java.getDeclaredMethod(n).apply { isAccessible = true }.invoke(o)
    private fun key(a: SettingsActivity, c: Int, down: Boolean) { val t = android.os.SystemClock.uptimeMillis(); a.dispatchKeyEvent(KeyEvent(t, t, if (down) 0 else 1, c, 0)) }
    private fun settings(full: Boolean = false): SettingsActivity { base.copy(testFullScreen = full).save(context); return Robolectric.buildActivity(SettingsActivity::class.java).setup().get().also { idle(600) } }
    private inline fun <reified T> field(a: Any, n: String) = SettingsActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(a) as T
    @Test fun leavingTheButtonSetup() { val a = settings(); call(a, "startSetup"); idle(600); val v = field<ButtonSetupView>(a, "setup"); whole("setup", v, 800, .1f, { key(a, START, true) }, { key(a, START, false) }) { field<ButtonSetupView?>(a, "setup") == null } }
    /** No repeats from the controller here: full is when it stops, not the next repeat after. */
    @Test fun shotOfTheTest() { org.junit.Assume.assumeTrue(java.io.File("build/light-shots").exists()); for (q in listOf("w835dp-h469dp-land-368dpi", "w360dp-h740dp-port-xhdpi")) for (full in listOf(false, true)) { RuntimeEnvironment.setQualifiers(q); val a = settings(full); call(a, "startButtonTest"); idle(1200); key(a, B, true); idle(400); save(a.window.decorView, "test-$full-${q.take(5)}"); a.finish() } }
    @Test fun stoppingTheButtonTest() { for (full in listOf(false, true)) { val a = settings(full); call(a, "startButtonTest"); idle(900); val v = field<View>(a, "controlBar"); whole("test $full", v, 700, 1f, { key(a, B, true) }, { key(a, B, false) }) { !field<Boolean>(a, "testing") }; a.finish() } }

    /** The settings key, held for Android's keyboard picker, by a finger or with A: a tap shows no fill, a hold fills, let go early it runs back. */
    @Test fun theSettingsKey() { val screen = Robolectric.buildActivity(android.app.Activity::class.java).setup().get(); var held = 0; var used = 0
        for (touch in listOf(true, false)) { val kb = KeyGridView(screen).apply { applySettings(KeyboardSettings()); listener = object : KeyGridView.Listener { override fun onText(text: String) {}; override fun onDelete() {}; override fun onEnter() {}; override fun onTool(tool: Tool) { used++ }; override fun onToolHold(tool: Tool) { held++ }; override fun onClip(index: Int) {} } }
            screen.setContentView(kb, android.view.ViewGroup.LayoutParams(-1, -2)); idle(400); val gear = kb.keyBoxesForCheck().first { it.second.tool == Tool.SETTINGS }.third; held = 0; used = 0
            fun touch(action: Int) = kb.onTouchEvent(android.view.MotionEvent.obtain(0, 0, action, gear.centerX(), gear.centerY(), 0))
            fun down() { if (touch) touch(0) else kb.pressA() }
            fun up() { if (touch) touch(1) else kb.releaseA() }
            touch(0); touch(1); idle(500); used = 0; val rest = picture(kb)
            fun off() = picture(kb).let { b -> var n = 0; for (y in gear.top.toInt() until gear.bottom.toInt()) for (x in gear.left.toInt() until gear.right.toInt()) if (b.getPixel(x, y) != rest.getPixel(x, y)) n++; n }
            down(); idle(80); assertEquals("a tap", 0, off()); idle(180); val some = off(); idle(130); val more = off(); assertTrue("$touch $some $more", some > 100 && more > some * 1.3); up(); idle(500); assertEquals("nothing left", 0, off()); assertEquals(0, held); assertEquals("let go early is a tap, as before", 1, used)
            down(); idle(520); assertEquals(1, held); up(); idle(500); assertEquals(1, used); assertEquals(0, off())
            // another hand presses, or the finger is taken away, meanwhile: neither the picker nor a fill that stays
            down(); idle(300); if (touch) touch(3) else kb.pressA(KeyGridView.HeldBy.LEFT); val then = held; idle(700); if (touch) { assertEquals(0, off()); assertEquals(1, held) } else { kb.releaseA(); idle(100); kb.releaseA(by = KeyGridView.HeldBy.LEFT); idle(600); assertEquals("nothing stays filled", 0, off()) }; assertEquals(1, then) } }

    /** What stands on the fill can be read in every colour. */
    @Test fun everyColour() { for ((n, c) in Palette.accents) assertTrue(n, Contrast.ratio(Contrast.inkFor(c), c) >= 4.5) }
}
