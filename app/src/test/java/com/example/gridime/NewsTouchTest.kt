package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.RuntimeEnvironment

/** What's new with a finger (Emre, 27 Dec 2026): beside the buttons, never in their way, and never in the way of Android's own back swipe. */
class NewsTouchTest : StageRig() {
    private val RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT
    private fun at(a: StageActivity) = a.pagesForCheck().indexOf(a.shown!!.page)
    private fun send(a: StageActivity, what: Int, x: Float, y: Float) { val t = SystemClock.uptimeMillis(); MotionEvent.obtain(t, t, what, x, y, 0).let { a.dispatchTouchEvent(it); it.recycle() } }
    private fun swipe(a: StageActivity, x0: Float, y0: Float, x1: Float, y1: Float, end: Int = MotionEvent.ACTION_UP) { send(a, 0, x0, y0); for (i in 1..12) { idle(8); send(a, 2, x0 + (x1 - x0) * i / 12, y0 + (y1 - y0) * i / 12) }; send(a, end, x1, y1); idle(400) }
    private fun touch(a: StageActivity, x: Float, y: Float) { send(a, 0, x, y); idle(60); send(a, 1, x, y); idle(40) }
    private fun touch(a: StageActivity, v: View, x: Float, y: Float) { val o = IntArray(2); v.getLocationInWindow(o); touch(a, o[0] + x, o[1] + y) }
    private val dp get() = context.resources.displayMetrics.density
    private fun w(a: StageActivity) = a.window.decorView.width.toFloat()
    private fun h(a: StageActivity) = a.window.decorView.height.toFloat()

    @Test fun swipes() { for (q in listOf("w835dp-h469dp-land-368dpi", "w360dp-h740dp-port-xhdpi")) { RuntimeEnvironment.setQualifiers(q); val a = news(); idle(300); val y = h(a) / 2; val l = w(a) * .2f; val r = w(a) * .8f; val last = a.pagesForCheck().lastIndex
        swipe(a, l, y, r, y); assertEquals("nothing before the cover", 0, at(a)); assertFalse(a.isFinishing)
        for (i in 1..last) { swipe(a, r, y, l, y); assertEquals("one swipe, one page", i, at(a)) }
        swipe(a, r, y, l, y); assertEquals(last, at(a)); assertFalse("a swipe never closes it", a.isFinishing)
        for (i in last - 1 downTo 0) { swipe(a, l, y, r, y); assertEquals(i, at(a)) }; a.finish() } }

    /** From the very sides is Android's own back; up, down, a little, two fingers or a swipe Android took over are nobody's. */
    @Test fun notOurs() { val a = news(); idle(300); tap(a, RIGHT); idle(300); val y = h(a) / 2; val m = w(a) / 2
        swipe(a, 4 * dp, y, m, y); assertEquals(1, at(a)); swipe(a, w(a) - 4 * dp, y, m, y); assertEquals(1, at(a)); swipe(a, 28 * dp, y, m, y); assertEquals(1, at(a))
        swipe(a, m, y * 1.6f, m + 60 * dp, y * .3f); assertEquals(1, at(a)); swipe(a, m, y, m + 30 * dp, y); assertEquals(1, at(a)); swipe(a, m, y, m + 30 * dp, y, MotionEvent.ACTION_CANCEL); assertEquals(1, at(a))
        send(a, 0, m, y); send(a, MotionEvent.ACTION_POINTER_DOWN or (1 shl 8), m, y); send(a, 2, m - 200 * dp, y); send(a, 1, m - 200 * dp, y); idle(300); assertEquals(1, at(a))
        val t = SystemClock.uptimeMillis(); a.dispatchKeyEvent(KeyEvent(t, t, 0, KeyEvent.KEYCODE_BACK, 0)); a.dispatchKeyEvent(KeyEvent(t, t, 1, KeyEvent.KEYCODE_BACK, 0)); idle(300); assertEquals("Android's back goes one page back, as before", 0, at(a)) }

    private fun picture(v: View) = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
    @Test fun tiles() { val a = news(); idle(300); until<TilesHero>(a); val h = a.shown!!.hero as TilesHero; idle(2000)
        fun <T> f(n: String, vararg x: Any): T { val m = TilesHero::class.java.declaredMethods.first { it.name == n }; m.isAccessible = true; @Suppress("UNCHECKED_CAST") return m.invoke(h, *x) as T }
        val places = f<List<RectF>>("places"); assertTrue("the first plays", f<Long>("turn", 0) >= 0)
        for (i in listOf(3, 1, 4, 0, 2)) { val q = places[i]; touch(a, h, q.centerX(), q.centerY()); assertTrue("$i plays at once", f<Long>("turn", i) in 0..120); for (j in places.indices) if (j != i) assertEquals("only one", -1L, f<Long>("turn", j)); idle(900) }
        val now = f<Long>("turn", 2); touch(a, h, places[2].centerX(), places[2].centerY()); assertTrue("playing already: it plays on", f<Long>("turn", 2) > now)
        // the interrupted one goes to rest without a jump
        val q = RectF(places[2]).apply { inset(2f, 2f) }
        fun shot() = picture(h).let { b -> val c = IntArray(q.width().toInt() * q.height().toInt()); b.getPixels(c, 0, q.width().toInt(), q.left.toInt(), q.top.toInt(), q.width().toInt(), q.height().toInt()); b.recycle(); c }
        fun off(x: IntArray, y: IntArray) = x.indices.sumOf { i -> (0..16 step 8).sumOf { kotlin.math.abs((x[i] shr it and 255) - (y[i] shr it and 255)) }.toLong() }
        val before = shot(); val p = places[4]; val o = IntArray(2); h.getLocationInWindow(o); send(a, 0, o[0] + p.centerX(), o[1] + p.centerY()); send(a, 1, o[0] + p.centerX(), o[1] + p.centerY()); val seen = mutableListOf(before); repeat(22) { seen += shot(); idle(16) }
        val whole = off(before, seen.last()); val most = seen.zipWithNext().maxOf { (x, y) -> off(x, y) }; assertTrue("changes $whole, at most $most at once", whole > 0 && most < whole * .45); assertEquals(5, at(a)) }

    @Test fun names() { val a = news(); idle(300); until<WaysHero>(a); val n = a.shown!!.names!!; val w = a.shown!!.hero as WaysHero
        touch(a, n, n.width * .5f, n.height * .5f); assertEquals(1, n.on); assertEquals(WayToType.SPLIT, w.way); idle(4000); assertEquals("it stays where you put it", 1, n.on); touch(a, n, 4 * dp, n.height * .5f); assertEquals(0, n.on); touch(a, n, n.width - 4 * dp, n.height * .5f); assertEquals(2, n.on)
        until<FewerHero>(a); val f = a.shown!!.hero as FewerHero; val m = a.shown!!.names!!; val g = f.kb.focusTargetForCheck()
        touch(a, m, m.width - 4 * dp, m.height * .5f); assertTrue(f.few); touch(a, m, m.width - 4 * dp, m.height * .5f); assertTrue("the same name again", f.few); idle(5000); assertTrue(f.few); touch(a, m, 4 * dp, m.height * .5f); assertFalse(f.few)
        for (i in 1..6) { touch(a, f, f.width * .3f, f.height * .8f); assertEquals("the keyboard itself switches", i % 2 == 1, f.few) }; assertEquals("and no key is pressed", g, f.kb.focusTargetForCheck())
        until<ThemesHero>(a); val t = a.shown!!.names!!; for (i in t.names.indices.reversed()) { touch(a, t, (0 until t.width).filter { t.nameAt(it.toFloat(), 9f) == i }.average().toFloat(), t.height * .5f); assertEquals(i, t.on) } }

    /** The hints below answer a finger with what their button does; a hold is a hold. */
    @Test fun hints() = theHints()
    /** The badges name jobs, so with the buttons the other way round a finger still does what the words say. */
    @Test fun hintsSwapped() { ButtonRoles.setForCheck(true); try { theHints() } finally { ButtonRoles.setForCheck(false) } }
    private fun theHints() { val a = news(); idle(300); fun hint(word: String) { val b = a.shown!!.bar; picture(b).recycle(); for (x in 0 until b.width step 4) if (b.hintAt(x.toFloat())?.any { it is HintPart.Text && word in it.text } == true) return touch(a, b, x + 12f, b.height / 2f).also { idle(300) }; fail("no $word") }
        hint("Show me"); assertEquals(1, at(a)); hint("Next"); assertEquals(2, at(a)); hint("Back"); assertEquals(1, at(a)); hint("to skip"); assertEquals(1, at(a)); assertFalse(a.isFinishing); until<FewerHero>(a); val f = a.shown!!.hero as FewerHero; hint("Switch"); assertTrue(f.few); hint("Switch"); assertFalse(f.few)
        repeat(4) { tap(a, RIGHT); idle(300) }; hint("Done"); assertTrue(a.isFinishing); assertEquals(WhatsNew.VERSION, KeyboardSettings.load(context).whatsNewSeen) }

    /** Nothing takes the focus, so Android has nothing to give it back to at the first press after a finger: it does what it always did. */
    @Test fun thenButtons() { val a = news(); idle(300); val y = h(a) / 2
        for (i in 1 until a.pagesForCheck().size) { swipe(a, w(a) * .7f, y, w(a) * .3f, y); touch(a, w(a) / 2, y); assertNull(a.window.decorView.findFocus()); assertEquals("page $i", 0, ArrayList<View>().also { a.window.decorView.addFocusables(it, View.FOCUS_FORWARD, View.FOCUSABLES_ALL) }.size) }
        until<FewerHero>(news().also { b -> idle(300); touch(b, w(b) / 2, y); tap(b, RIGHT); idle(300); assertEquals(1, at(b)) }) }
}
