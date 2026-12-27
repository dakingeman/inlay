package com.example.gridime

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import kotlin.math.abs
import kotlin.math.hypot

/** One last thing (20A): the pointer of Inlay for Windows brings in a note, and the light changes to that app's. */
class StageNoteTest : StageRig() {
    private val A = KeyEvent.KEYCODE_BUTTON_A; private val B = KeyEvent.KEYCODE_BUTTON_B; private val Y = KeyEvent.KEYCODE_BUTTON_Y
    /** Robolectric starts its clock again for every check, but Android's picture clock remembers the latest time it gave out in the check before: forget it. */
    @Before fun fresh() { off(); android.view.animation.AnimationUtils::class.java.getDeclaredField("sAnimationState").apply { isAccessible = true }.get(null).let { (it as ThreadLocal<*>).remove() } }
    @After fun off() { WhatsNew.WINDOWS = true; WhatsNew.WINDOWS_SOON = false; WindowsLight.go(); idle(1000); WindowsLight.day(SystemClock.uptimeMillis()); motion(1f) }
    private fun motion(f: Float) { android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, f) }
    private fun last(): NewsActivity { val a = news(); idle(300); until<NoteHero>(a); return a }
    private val StageActivity.note get() = shown!!.hero as NoteHero
    /** Time goes by as it does on a device, picture after picture. */
    private fun play(ms: Long) { repeat((ms / 16).toInt()) { idle(16) }; idle(ms % 16) }
    private fun look(a: StageActivity): Bitmap { val v = a.window.decorView; return Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) } }
    private fun day() = WindowsLight.day(SystemClock.uptimeMillis())
    private val screens = listOf("w835dp-h469dp-land-368dpi", "w827dp-h412dp-land-xhdpi", "w833dp-h421dp-land-369dpi", "w480dp-h312dp-land-xhdpi", "w427dp-h320dp-land-xhdpi", "w620dp-h540dp-land-xhdpi", "w640dp-h360dp-land-xhdpi", "w915dp-h412dp-land-420dpi", "w472dp-h413dp-land-420dpi", "w1280dp-h800dp-land-mdpi", "w960dp-h540dp-land-television-xhdpi", "w360dp-h640dp-port-xhdpi", "w412dp-h915dp-port-420dpi", "w400dp-h533dp-port-xhdpi", "w800dp-h1280dp-port-mdpi")

    /** A window hangs on its pointer: at one spot, from outside the page to its place, never over the words or the buttons, and then it stands still for good. */
    @Test fun itHangsOnThePointer() { for (q in screens) { RuntimeEnvironment.setQualifiers(q); val a = last(); idle(40); val h = a.note; val n = h.noteForCheck; val v = a.shown!!; val words = v.heading!!.right
            fun apart(ms: Long): Pair<Int, Int> { val p = h.pointer(ms); val w = h.noteAt(ms); return Math.round(p.x) - w.x.toInt() to Math.round(p.y) - w.y.toInt() }
            val grip = apart(NoteHero.LANDS); assertTrue("$q: held by its bar", grip.second in 1 until n.bar && grip.first in n.wide / 5..n.wide / 2)
            assertTrue("$q: it comes from outside", h.left + h.noteAt(NoteHero.SETS_OFF).x >= v.width)
            var was = h.noteAt(NoteHero.SETS_OFF); var most = 0f
            for (ms in NoteHero.SETS_OFF..NoteHero.DONE step 8) { val w = h.noteAt(ms); if (ms <= NoteHero.LETS_GO) { val (x, y) = apart(ms); assertTrue("$q at $ms: $x, $y for $grip", abs(x - grip.first) <= 1 && abs(y - grip.second) <= 1) }
                if (ms >= NoteHero.LANDS) assertTrue("$q: put down it stays", w.x == n.left.toFloat() && w.y == n.top.toFloat())
                assertTrue("$q at $ms: over the buttons", h.top + w.y + n.high < v.height - v.bar.height); if (!v.grid.tall) assertTrue("$q at $ms: over the words", h.left + w.x > words)
                else assertTrue("$q at $ms: over the words", h.top + w.y > v.line!!.bottom); most = maxOf(most, hypot(w.x - was.x, w.y - was.y)); was = w }
            assertTrue("$q: never a jump, $most in 8 ms", most < v.width * .03f); val gone = h.pointer(NoteHero.DONE); assertTrue("$q: the pointer has left", h.left + gone.x > v.width); a.finish(); idle(50) } }

    /** As a hand does it: fastest before the middle, a little short, a small correction, not one straight smooth line; and it ends exactly there. */
    @Test fun itMovesLikeAHand() { val a = android.graphics.PointF(1900f, 700f); val b = android.graphics.PointF(700f, 300f); val way = hypot(1200f, 400f)
        val p = (0L..1150L step 10).map { NoteHero.hand(it, 0, 1150, a, b, .962f, -.055f, .012f) }; val steps = p.zipWithNext { x, y -> hypot(y.x - x.x, y.y - x.y) }
        assertTrue(p.last().x == b.x && p.last().y == b.y); assertTrue(p.first().x == a.x && p.first().y == a.y); val top = steps.indexOf(steps.max()) / steps.size.toFloat(); assertTrue("fastest at $top", top in .25f..45f / 100)
        val short = p[85]; assertTrue("a little short after the reach", hypot(short.x - b.x, short.y - b.y) in way * .008f..way * .04f)
        val beside = p.maxOf { abs((it.x - a.x) * (b.y - a.y) - (it.y - a.y) * (b.x - a.x)) / way }; assertTrue("a slight curve: ${beside / way}", beside in way * .03f..way * .10f)
        val slower = steps.zipWithNext { x, y -> y - x }; assertTrue("never a jerk", slower.all { abs(it) < steps.max() * .16f }) }

    /** Back at any moment: the page before is there at once, the light goes with it, and the next time it plays from the start. */
    @Test fun cutShort() { for (ms in listOf(0L, 400L, 900L, 1300L, 1800L, 2050L, 2300L, 2600L, 3000L, 3600L)) { val a = last(); val from = a.note.msForCheck; play(maxOf(ms - from, 0)); assertTrue("it is at ${a.note.msForCheck}, not $ms", abs(a.note.msForCheck - maxOf(ms, from)) < 60); look(a).recycle(); tap(a, B, 16); assertTrue("at $ms", a.shown!!.hero is ThemesHero); look(a).recycle(); idle(420); assertNull("at $ms the light is Inlay's again", day()); assertEquals(1, (a.shown!!.parent as android.view.ViewGroup).childCount)
            tap(a, A); idle(40); assertTrue("from the start", a.note.msForCheck in 0..200); idle(500); tap(a, A); assertTrue("Done, at any moment", a.isFinishing); assertEquals(WhatsNew.VERSION, KeyboardSettings.load(context).whatsNewSeen); idle(600) } }

    /** What has arrived stays: back from the browser, or from another app, the note is there and nothing plays again. */
    @Test fun toGitHubAndBack() { val c = Robolectric.buildActivity(NewsActivity::class.java); base.copy(whatsNewSeen = "1.3.0").save(context); val a = c.setup().get(); idle(300); until<NoteHero>(a); play(4000); val before = look(a); tap(a, Y);
        val i = shadowOf(a).nextStartedActivity; assertEquals(Intent.ACTION_VIEW, i.action); assertEquals(SettingsActivity.WINDOWS_URL, i.dataString); assertNull("once", shadowOf(a).nextStartedActivity); assertFalse("it waits for you", a.isFinishing); assertEquals("and counts as seen", WhatsNew.VERSION, KeyboardSettings.load(context).whatsNewSeen)
        c.pause().stop(); play(2000); assertNull(day()); c.restart().resume(); play(60); assertEquals(1f, day()!!.all, 0f); val after = look(a); val h = a.note; val o = IntArray(2); h.noteForCheck.getLocationInWindow(o)
        for (x in 40 until h.noteForCheck.wide - 40 step 7) for (y in 40 until h.noteForCheck.high - 40 step 7) assertEquals(before.getPixel(o[0] + x, o[1] + y), after.getPixel(o[0] + x, o[1] + y)) }
    @Test fun aFinger() { val a = last(); play(4000); val b = a.shown!!.bar; look(a).recycle(); val o = IntArray(2); b.getLocationInWindow(o); val x = (0 until b.width step 4).first { b.hintAt(it.toFloat())?.any { p -> p is HintPart.Text && "GitHub" in p.text } == true }
        fun send(what: Int, x: Float, y: Float) { val t = SystemClock.uptimeMillis(); MotionEvent.obtain(t, t, what, x, y, 0).let { a.dispatchTouchEvent(it); it.recycle() } }
        val v = a.window.decorView; send(0, v.width * .7f, v.height * .5f); idle(50); send(1, v.width * .7f, v.height * .5f); assertNull("the note itself is only a note", shadowOf(a).nextStartedActivity); send(0, o[0] + x + 12f, o[1] + b.height / 2f); idle(60); send(1, o[0] + x + 12f, o[1] + b.height / 2f); assertEquals(SettingsActivity.WINDOWS_URL, shadowOf(a).nextStartedActivity.dataString)
        send(0, v.width * .3f, v.height * .5f); for (i in 1..12) { idle(8); send(2, v.width * (.3f + .04f * i), v.height * .5f) }; send(1, v.width * .8f, v.height * .5f); idle(60); assertTrue("a swipe turns the page", a.shown!!.hero is ThemesHero) }

    /** Animations off: all of it is there in the first picture, and nothing ever moves. */
    @Test fun still() { motion(0f); val a = last(); val one = look(a); assertEquals(1f, day()!!.all, 0f); idle(5000); val two = look(a); for (x in 0 until one.width step 9) for (y in 0 until one.height step 9) assertEquals("$x, $y", one.getPixel(x, y), two.getPixel(x, y))
        val n = a.note.noteForCheck; val o = IntArray(2); n.getLocationInWindow(o); assertEquals("the note is there", Design.NOTE_GROUND, one.getPixel(o[0] + n.wide / 2, o[1] + n.high - 12)) }

    /** Coming soon: the page is a promise and nothing more. Off: nothing at all. */
    @Test fun soonAndNever() { WhatsNew.WINDOWS = false; WhatsNew.WINDOWS_SOON = true; val a = last(); val p = a.pagesForCheck(); assertEquals("Inlay is coming to your PC.", p.last().line); assertEquals(News.SOON, p.last().news); assertFalse(p.last().keys.any { "GitHub" in it }); play(4000); tap(a, Y); assertNull(shadowOf(a).nextStartedActivity); assertFalse(a.isFinishing); assertTrue("the cover keeps it a surprise", p[0].headlines.none { "Windows" in it.second }); assertEquals("{A} Next", p[p.lastIndex - 1].keys[1]); a.finish(); idle(600)
        val s = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(400); assertTrue(s.findIndex().none { "Windows" in it.title }); s.finish()
        WhatsNew.WINDOWS_SOON = false; val b = news(); assertTrue(b.pagesForCheck().last().title == "Two new themes" && b.pagesForCheck().last().keys[1] == "{A} Done"); b.finish(); WhatsNew.WINDOWS = true; val c = news(); assertEquals("New, and where to get it", News.NEW to true, c.pagesForCheck().last().let { it.news to it.keys.any { k -> "GitHub" in k } }) }

    /** Every screen, text up to twice its size: the note stands whole in its place, large enough to read, and nothing touches anything. */
    @Test fun fits() = screens.filterIndexed { i, _ -> i % 2 == 0 }.forEach(::fits)
    @Test fun fitsToo() = screens.filterIndexed { i, _ -> i % 2 == 1 }.forEach(::fits)
    private fun fits(q: String) { motion(0f); for (size in listOf(.85f, 1f, 1.3f, 2f)) for (soon in listOf(false, true)) { RuntimeEnvironment.setQualifiers(q); RuntimeEnvironment.setFontScale(size); WhatsNew.WINDOWS = !soon; WhatsNew.WINDOWS_SOON = soon; val where = "$q, text $size, soon $soon"
            base.save(context); val a = Robolectric.buildActivity(NewsActivity::class.java, null as Intent?).create(android.os.Bundle().apply { putInt("page", 99) }).start().resume().visible().get(); idle(100); val v = a.shown!!; val n = a.note.noteForCheck; val note = RectF(n.left.toFloat(), n.top.toFloat(), n.right.toFloat(), n.bottom.toFloat()).apply { offset(v.hero.left.toFloat(), v.hero.top.toFloat()) }
            assertTrue("$where: ${n.sizeForCheck} dp", n.sizeForCheck >= 12f); val edge = v.grid.edge * n.resources.displayMetrics.density; assertTrue("$where: $note in ${v.width}", note.left >= edge - 2 && note.right <= v.width - edge + 2 && note.bottom < v.bar.top)
            val l = NoteView::class.java.getDeclaredField("logo").apply { isAccessible = true }.get(n) as Lockup; assertTrue("$where: the logo is as wide as the headline", l.measuredWidth in n.wide / 2..n.wide)
            for (i in 0 until v.childCount) { val w = v.getChildAt(i); if (w === v.ground || w === v.hero || w === v.bar) continue; val r = RectF(w.left.toFloat(), w.top.toFloat(), w.right.toFloat(), w.bottom.toFloat()); (w as? TextView)?.layout?.let { t -> r.right = w.left + (0 until t.lineCount).maxOf { t.getLineRight(it) }; assertTrue("$where: cut off: ${w.text}", t.getEllipsisCount(t.lineCount - 1) == 0 && t.height <= w.height + 2 && t.lineCount <= w.maxLines) }
                assertFalse("$where: ${(w as? TextView)?.text ?: w.javaClass.simpleName} $r touches the note $note", RectF.intersects(r, note)); assertTrue("$where: over the buttons: ${(w as? TextView)?.text}", r.bottom <= v.bar.top); for (j in 0 until i) { val u = v.getChildAt(j); if (u === v.ground || u === v.hero || u === v.bar) continue; assertFalse("$where: ${(w as? TextView)?.text} touches ${(u as? TextView)?.text}", w.left < u.right && u.left < w.right && w.top < u.bottom && u.top < w.bottom) } }
            a.finish(); idle(30) } }

    /** Its words can be read on either light, at every moment of it: quiet words 4.5 to 1, large ones more. */
    @Test fun readable() { val lights = listOf(Design.BRAND_ACCENT, Color.parseColor("#FFB000"), Color.parseColor("#C8F04B"), Color.parseColor("#FF6FB5"), Color.parseColor("#8F8CFF")).map(::InlayLight); val o = FloatArray(2); val full = WindowsLight.Day(1f, 1f, 1f, 1f, 1f)
        for (q in screens) { RuntimeEnvironment.setQualifiers(q); val a = last(); idle(60); val v = a.shown!!; val w = v.width.toFloat(); val h = v.height.toFloat(); val wide = maxOf(w / h, 1.2f); val calm = v.ground.calmForCheck; var least = 99.0
            for (i in 0 until v.childCount) { val t = v.getChildAt(i); if (t === v.ground || t === v.hero || t === v.bar) continue; val right = (t as? TextView)?.layout?.let { l -> t.left + (0 until l.lineCount).maxOf { l.getLineRight(it) } } ?: t.right.toFloat(); val ink = (t as? TextView)?.currentTextColor ?: Design.NEWS_NEW
                for (x in listOf(t.left.toFloat(), (t.left + right) / 2, right)) for (y in listOf(t.top.toFloat(), (t.top + t.bottom) / 2f, t.bottom.toFloat())) { calm.at(x / w, y / h, o); for (s in 0 until 24 step 2) for (light in lights) for (d in listOf(null, full)) { val c = light.at((x / w - .5f) * wide, y / h - .5f, s.toDouble(), o[0], o[1], d); val ground = Color.rgb((c[1] + 1).toInt(), (c[2] + 1).toInt(), (c[3] + 1).toInt()); least = minOf(least, Contrast.ratio(ink, ground).toDouble()) } } }
            println("$q: $least"); assertTrue("$q: $least", least >= 4.5); a.finish(); idle(500) }
        for ((ink, ground) in listOf(Design.NOTE_TEXT to Design.NOTE_GROUND, Design.TEXT_PRIMARY to Design.NOTE_GROUND, Design.NOTE_NAME to Design.NOTE_BAR, Design.NOTE_SIGNS to Design.NOTE_BAR)) assertTrue(Contrast.ratio(ink, ground) >= 7) }

    /** It is the light Emre locked, shape 1 of the recipe: second, x, y, with the oval, with the bands; the light, what is left of it, how much darker the ground; red, green, blue. */
    private val recipe = """
        0 -0.6 -0.3 0 0 0.89534 1.0 0.0 14.5 71.93 114.85
        0 -0.6 -0.3 0 1 0.89534 0.98829 0.00025 14.63 70.86 113.12
        0 -0.6 -0.3 1 0 0.89534 0.98 0.00222 14.02 69.61 111.36
        0 -0.6 -0.3 1 1 0.89534 0.98 0.00222 14.02 69.61 111.36
        0 0 0 0 0 0.27016 1.0 0.0 15.86 25.26 36.7
        0 0 0 0 1 0.27016 1.0 0.0 15.86 25.26 36.7
        0 0 0 1 0 0.27016 0.49 0.01553 11.21 15.05 21.79
        0 0 0 1 1 0.27016 0.49 0.01553 11.21 15.05 21.79
        0 0.5 0.25 0 0 0.46842 1.0 0.0 16.56 36.57 56.19
        0 0.5 0.25 0 1 0.46842 0.97064 0.00063 16.34 35.49 54.47
        0 0.5 0.25 1 0 0.46842 0.91631 0.00463 15.24 32.83 50.61
        0 0.5 0.25 1 1 0.46842 0.91631 0.00463 15.24 32.83 50.61
        0 0.4 0.45 0 0 0.511 1.0 0.0 15.94 38.71 60.27
        0 0.4 0.45 0 1 0.511 0.5117 0.01053 11.69 20.53 31.41
        0 0.4 0.45 1 0 0.511 0.99845 0.00069 15.77 38.48 59.99
        0 0.4 0.45 1 1 0.511 0.5117 0.01053 11.69 20.53 31.41
        7 -0.6 -0.3 0 0 0.66671 1.0 0.0 17.3 51.8 81.38
        7 -0.6 -0.3 0 1 0.66671 0.98829 0.00025 17.26 51.11 80.27
        7 -0.6 -0.3 1 0 0.66671 0.98 0.00222 16.73 50.16 78.99
        7 -0.6 -0.3 1 1 0.66671 0.98 0.00222 16.73 50.16 78.99
        7 0 0 0 0 0.56842 1.0 0.0 17.6 44.38 68.86
        7 0 0 0 1 0.56842 1.0 0.0 17.6 44.38 68.86
        7 0 0 1 0 0.56842 0.49 0.01553 12.51 22.14 33.69
        7 0 0 1 1 0.56842 0.49 0.01553 12.51 22.14 33.69
        7 0.5 0.25 0 0 0.15117 1.0 0.0 13.78 18.37 25.76
        7 0.5 0.25 0 1 0.15117 0.97064 0.00063 13.6 18.02 25.28
        7 0.5 0.25 1 0 0.15117 0.91631 0.00463 12.67 16.77 23.75
        7 0.5 0.25 1 1 0.15117 0.91631 0.00463 12.67 16.77 23.75
        7 0.4 0.45 0 0 0.40233 1.0 0.0 15.28 31.32 47.94
        7 0.4 0.45 0 1 0.40233 0.5117 0.01053 11.14 17.65 26.6
        7 0.4 0.45 1 0 0.40233 0.99845 0.00069 15.12 31.11 47.69
        7 0.4 0.45 1 1 0.40233 0.5117 0.01053 11.14 17.65 26.6
        16 -0.6 -0.3 0 0 0.74623 1.0 0.0 16.77 58.38 92.38
        16 -0.6 -0.3 0 1 0.74623 0.98829 0.00025 16.77 57.57 91.07
        16 -0.6 -0.3 1 0 0.74623 0.98 0.00222 16.22 56.52 89.63
        16 -0.6 -0.3 1 1 0.74623 0.98 0.00222 16.22 56.52 89.63
        16 0 0 0 0 0.37922 1.0 0.0 16.77 31.57 47.32
        16 0 0 0 1 0.37922 1.0 0.0 16.77 31.57 47.32
        16 0 0 1 0 0.37922 0.49 0.01553 11.7 17.46 25.81
        16 0 0 1 1 0.37922 0.49 0.01553 11.7 17.46 25.81
        16 0.5 0.25 0 0 0.17542 1.0 0.0 14.04 19.5 27.65
        16 0.5 0.25 0 1 0.17542 0.97064 0.00063 13.85 19.12 27.09
        16 0.5 0.25 1 0 0.17542 0.91631 0.00463 12.89 17.78 25.42
        16 0.5 0.25 1 1 0.17542 0.91631 0.00463 12.89 17.78 25.42
        16 0.4 0.45 0 0 0.28125 1.0 0.0 14.2 24.02 35.77
        16 0.4 0.45 0 1 0.28125 0.5117 0.01053 10.49 14.7 21.73
        16 0.4 0.45 1 0 0.28125 0.99845 0.00069 14.04 23.84 35.56
        16 0.4 0.45 1 1 0.28125 0.5117 0.01053 10.49 14.7 21.73""".trimIndent().lines().map { l -> l.trim().split(" ").map { it.toFloat() } }
    @Test fun itIsTheRecipesLight() { org.junit.Assume.assumeTrue(InlayLight.VERSION == 2); val l = InlayLight(Design.BRAND_ACCENT); val c = FloatArray(2); val wide = 1920f / 1080; val full = WindowsLight.Day(1f, 1f, 1f, 1f, 1f)
        for (v in recipe) { val oval = if (v[3] == 1f) listOf(RectF(.5f - .62f / 1.25f / wide, .5f - .28f / 1.25f, .5f + .62f / 1.25f / wide, .5f + .28f / 1.25f)) else emptyList(); Calm(oval, v[4] * .12f, v[4] * .167f, Calm.DAY).at(v[1] / wide + .5f, v[2] + .5f, c)
            assertEquals("left at $v", v[6], c[0], .002f); assertEquals("ground at $v", v[7], c[1], .0003f); val at = l.at(v[1], v[2], v[0].toDouble(), c[0], c[1], full); assertEquals("light at $v", v[5], at[0], .012f); for (i in 0..2) assertEquals("colour $i at $v", v[8 + i], at[1 + i], 1.3f) } }

    /** From one light to the other and back, also turned round on the way: never a jump, whatever your highlight. */
    @Test fun theLightNeverJumps() { for (accent in listOf(Design.BRAND_ACCENT, Color.parseColor("#FFB000"), Color.parseColor("#C8F04B"), Color.parseColor("#FF6FB5"))) { val l = InlayLight(accent); val w = 32; val h = 18; val corners = FloatArray(w * h); fun shot(): FloatArray { val s = ShortArray(w * h * 4); l.paint(s, w, h, 1.78f, 5.0, null, corners, day()); return FloatArray(s.size) { android.util.Half.toFloat(s[it]) * 255 } }
            var was = shot(); var most = 0f; var whole = 0f; val first = was; fun go(ms: Int) = repeat(ms / 8) { idle(8); val n = shot(); most = maxOf(most, n.indices.maxOf { abs(n[it] - was[it]) }); whole = maxOf(whole, n.indices.maxOf { abs(n[it] - first[it]) }); was = n }
            WindowsLight.come(SystemClock.uptimeMillis() + 100); go(1000); WindowsLight.go(); go(600); assertArrayEquals("and all the way back", first, was, .01f); WindowsLight.come(SystemClock.uptimeMillis()); go(260); WindowsLight.go(); go(600); assertArrayEquals(first, was, .01f)
            assertTrue("you see it: $whole", whole > 20); assertTrue("at most $most shades in 8 ms, of $whole", most < whole * .06f) } }
}
