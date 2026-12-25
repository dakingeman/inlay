package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import java.io.File

/**
 * The keyboard's light (1.4): letters light up as it opens and as the page changes, a new theme spreads, a chunky key goes
 * down. Keys never move or dim, any press ends it in that frame, and what's left is exactly the still keyboard.
 * With INLAY_PROBE set, the frames are saved there.
 */
class KeyboardLightTest : RealKeyboard() {
    private val lt = KeyEvent.KEYCODE_BUTTON_L2; private val rt = KeyEvent.KEYCODE_BUTTON_R2; private val a = KeyEvent.KEYCODE_BUTTON_A
    private val still = base.copy(motion = HighlightMotion.INSTANT)
    private val chunky = Palette.RETRO_BASE + Palette.retroShown.indexOfFirst { (it.look?.lip ?: 0) != 0 }
    private fun look(name: String? = null): IntArray { val b = Bitmap.createBitmap(grid.width, grid.height, Bitmap.Config.ARGB_8888); grid.draw(Canvas(b))
        val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        if (name != null) System.getenv("INLAY_PROBE")?.let { d -> File(d).mkdirs(); File(d, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
        b.recycle(); return px }
    private fun same(what: String, x: IntArray, y: IntArray) { assertEquals("$what: size", x.size, y.size); val n = x.indices.count { x[it] != y[it] }; assertEquals("$what: dots that differ", 0, n) }
    private fun light(px: IntArray) = px.sumOf { (Color.red(it) + Color.green(it) + Color.blue(it)).toLong() } / 1000
    private fun moving() = grid.lightForCheck()
    /** The window goes and comes (longer away than a blink). */
    private fun reopen(away: Long = 500) { service.onWindowHidden(); idle(away); service.onWindowShown() }

    private val shapes = listOf<Pair<String, (KeyboardSettings) -> KeyboardSettings>>("plain" to { it }, "lean" to { it.copy(leanKeys = true) }, "split" to { it.copy(split = true) },
        "two-stick" to { it.copy(split = true, twoStick = true) }, "numbers" to { it.copy(numberRow = true, showHints = false) }, "chunky" to { it.copy(toneIndex = chunky) }, "tv" to { it.copy(tvMode = TvMode.ON) })
    private val screens = listOf("odin" to "w835dp-h469dp-land-368dpi", "small" to "w480dp-h312dp-land-xhdpi", "upright" to "w411dp-h891dp-port-420dpi")

    /** Each one ends as the still keyboard, dot for dot, on every screen and layout, letters and symbols; and really plays before that. */
    private fun endsStill(screen: Pair<String, String>) { RuntimeEnvironment.setQualifiers(screen.second); make()
        for ((n, shape) in shapes) { val at = "${screen.first} $n"
            open(shape(still)); val lt = if (grid.twoStickOn) shape(base).twoStickMapFor("full").buttonFor(Job.SYMBOLS)!! else lt
            val letters = look(); tap(lt, 400); val symbols = look(); tap(lt, 400)
            open(shape(base)); same("$at at rest", letters, look())
            reopen(); assertTrue("$at: the letters light up", moving().any { it.startsWith("opening") }); idle(40); assertTrue("$at is lighter than still", !look("${screen.first}-$n-open").contentEquals(letters)); idle(300); assertEquals("$at", emptyList<String>(), moving()); same("$at opened", letters, look())
            down(lt); up(lt); assertEquals("$at", listOf("page"), moving()); idle(60); assertFalse("$at: the page lights up", look("${screen.first}-$n-page").contentEquals(symbols)); idle(400); assertEquals("$at", emptyList<String>(), moving()); same("$at symbols", symbols, look())
            tap(lt, 400); same("$at back on the letters", letters, look()) } }
    @Test fun odinEndsStill() = endsStill(screens[0])
    @Test fun smallEndsStill() = endsStill(screens[1])
    @Test fun uprightEndsStill() = endsStill(screens[2])

    /** Opening: the keys and the highlight are finished in the first frame, and it only ever gets brighter. */
    @Test fun openingNeverDimsAKey() { make()
        for (tone in listOf(0, chunky, Palette.WALLPAPER)) { open(base.copy(toneIndex = tone)); val end = look()
            fun grounds(px: IntArray) = grid.keyBoxesForCheck().filter { it.second.type != KeyType.GAP && it.first > 0 }.map { val r = it.third; px[(r.bottom - r.height() * 0.2f).toInt() * grid.width + (r.left + r.width() * 0.09f).toInt()] }
            reopen(); val began = SystemClock.uptimeMillis(); var last = -1L; val first = light(look()); var frames = 0
            while (moving().isNotEmpty()) { val px = look(); assertEquals("theme $tone: keys and highlight", grounds(end), grounds(px)); val l = light(px)
                if (light(end) > first) assertTrue("theme $tone gets darker: $last to $l", l >= last) else assertTrue("theme $tone: goes back", last < 0 || l <= last); last = l; idle(16); frames++ }
            val took = SystemClock.uptimeMillis() - began; assertTrue("theme $tone: $took ms, $frames frames", took in 200..280 && frames > 5); same("theme $tone", end, look()) } }

    /** Not for the next text box, nor after a blink away, nor with Remove animations or Instant, nor on Clear. */
    @Test fun opensQuietlyWhenItShould() { make(); open(base)
        fun quiet(what: String) = assertEquals(what, emptyList<String>(), moving())
        reopen(); idle(400); service.onStartInputView(android.view.inputmethod.EditorInfo().apply { inputType = 1 }, false); service.onWindowShown(); quiet("another text box")
        reopen(200); quiet("a blink away"); reopen(); assertTrue(moving().isNotEmpty()); idle(400)
        open(base.copy(motion = HighlightMotion.INSTANT)); reopen(); quiet("Instant"); tap(lt); quiet("Instant, symbols"); tap(lt)
        open(base.copy(toneIndex = Palette.tones.indexOfFirst { it.clear })); reopen(); quiet("Clear")
        android.animation.ValueAnimator::class.java.getDeclaredMethod("setDurationScale", Float::class.java).apply { isAccessible = true }.let { m -> m.invoke(null, 0f)
            try { open(base.copy(toneIndex = chunky)); reopen(); quiet("Remove animations"); down(lt); up(lt); quiet("Remove animations, symbols"); down(a); quiet("Remove animations, a press"); up(a) } finally { m.invoke(null, 1f) } } }

    private fun pull(l: Float, r: Float, x: Float = 0f) { val p = arrayOf(MotionEvent.PointerProperties().apply { id = 0 })
        val c = arrayOf(MotionEvent.PointerCoords().apply { setAxisValue(MotionEvent.AXIS_LTRIGGER, l); setAxisValue(MotionEvent.AXIS_RTRIGGER, r); setAxisValue(MotionEvent.AXIS_HAT_X, x) }); val t = SystemClock.uptimeMillis()
        MotionEvent.obtain(t, t, MotionEvent.ACTION_MOVE, 1, p, c, 0, 0, 1f, 1f, pad, 0, InputDevice.SOURCE_JOYSTICK, 0).let { service.onGenericMotionEvent(it); it.recycle() } }
    /** Any press ends what's playing in that very frame, whatever the buttons are mapped to: button, trigger, D-pad signal or finger. */
    @Test fun aPressEndsIt() { make()
        val maps = listOf(base) + Job.MAPPABLE.flatMapIndexed { i, j -> listOf(JobMap.BUTTONS[i % JobMap.BUTTONS.size], KeyEvent.KEYCODE_BUTTON_L2).distinct().map { base.withJobMap(JobMap.DEFAULT.with(j, it), "full") } } + base.copy(split = true, twoStick = true)
        for ((i, s) in maps.withIndex()) for (b in JobMap.BUTTONS + listOf(KeyEvent.KEYCODE_DPAD_RIGHT)) { open(s); reopen(); idle(30); assertTrue(moving().any { it.startsWith("opening") })
            down(b); assertTrue("map $i, button $b: ${moving()}", moving().none { it.startsWith("opening") }); idle(20); up(b) }
        for ((what, act) in listOf<Pair<String, () -> Unit>>("LT's signal" to { pull(1f, 0f) }, "RT's signal" to { pull(0f, 1f) }, "the D-pad's signal" to { pull(0f, 0f, 1f) },
            "a finger" to { val r = grid.keyBoxesForCheck().first { it.second.label == "g" }.third; touch(MotionEvent.ACTION_DOWN, r) })) {
            open(base); reopen(); idle(30); act(); assertTrue("$what: ${moving()}", moving().none { it.startsWith("opening") }); pull(0f, 0f); idle(300) }
        // the page's light: every button but the one that turns the page again
        for (b in JobMap.BUTTONS + listOf(KeyEvent.KEYCODE_DPAD_RIGHT)) { open(base); down(lt); up(lt); idle(30); assertEquals(listOf("page"), moving()); idle(60); if (b == lt) continue
            down(b); assertTrue("button $b on the symbols: ${moving()}", "page" !in moving()); up(b); idle(300) }
        // one pull that comes as a button and then as a signal doesn't put its own light out
        open(base); down(lt); idle(10); pull(1f, 0f); assertEquals("the same pull twice", listOf("page"), moving()); pull(0f, 0f); up(lt); idle(500)
        open(base); pull(1f, 0f); idle(10); down(lt); assertEquals("the signal first", listOf("page"), moving()) }
    private fun touch(action: Int, r: RectF) { val t = SystemClock.uptimeMillis(); MotionEvent.obtain(t, t, action, r.centerX(), r.centerY(), 0).let { grid.dispatchTouchEvent(it); it.recycle() } }

    /** Symbols: what was there stays as it was, the highlighted label is full at once, and near ?123 comes before far. */
    @Test fun thePageLightsFromItsKey() { make(); open(still); tap(lt, 400); val end = look(); tap(lt, 400); open(base); down(lt); up(lt)
        fun part(px: IntArray, r: RectF) = (r.top.toInt() + 1 until r.bottom.toInt() - 1).flatMap { y -> (r.left.toInt() + 1 until r.right.toInt() - 1).map { px[y * grid.width + it] } }
        val keys = grid.keyBoxesForCheck().filter { it.first > 0 }; val px = look()

        for ((_, k, r) in keys.filter { it.second.type in setOf(KeyType.SPACE, KeyType.ENTER) || it.second.label in setOf(",", ".") }) assertEquals("${k.type} stays", part(end, r), part(px, r))
        val f = grid.focusTargetForCheck(); assertEquals("the highlighted label is full at once", part(end, f), part(px, f))
        idle(80); val mid = look(); val from = keys.first { it.second.type == KeyType.LAYER }.third
        fun left(r: RectF): Double { val e = part(end, r); val m = part(mid, r); return e.indices.sumOf { kotlin.math.abs(Color.green(e[it]) - Color.green(m[it])) }.toDouble() / e.indices.count { Color.green(e[it]) > 150 }.coerceAtLeast(1) }
        val chars = keys.filter { it.second.type == KeyType.CHAR && it.third != f }.sortedBy { kotlin.math.hypot(it.third.centerX() - from.centerX(), it.third.centerY() - from.centerY()) }
        val near = left(chars.first().third); val far = left(chars.last().third); assertTrue("near $near, far $far", near < far * 0.6) }

    /** A chunky key is down in the first frame, stays while held, and comes back up without going past; flat themes keep their squeeze. */
    @Test fun aChunkyKeyStaysDown() { make(); open(base.copy(toneIndex = chunky)); val rest = look()
        fun down1() = moving().any { it.endsWith("key down") }
        down(a); assertTrue(down1()); val low = look("chunky-down"); assertFalse(low.contentEquals(rest)); idle(120); same("held", low, look()); idle(200)
        up(a); val f = grid.focusTargetForCheck(); idle(400); assertFalse("up again", down1()); same("up again", rest, look())
        down(a); idle(5); up(a); idle(25); same("a quick tap is down for a moment", low, look()); idle(400); same("and up", rest, look())
        // where the key's top is, all the way up: never above its place, never back down
        down(a); idle(60); up(a); var last = Float.MAX_VALUE
        while (down1()) { val log = mutableListOf<Pair<String, RectF>>(); grid.drawLog = log; look(); grid.drawLog = null; val top = log.first { it.first == "pill" }.second.top; assertTrue("$top after $last", top <= last && top >= f.top - 0.01f); last = top; idle(16) }
        // by finger, and by both hands
        val r = grid.keyBoxesForCheck().first { it.second.label == "g" }.third; touch(MotionEvent.ACTION_DOWN, r); idle(200); assertTrue("held by a finger", down1()); touch(MotionEvent.ACTION_UP, r); idle(300); assertFalse(down1())
        touch(MotionEvent.ACTION_DOWN, r); touch(MotionEvent.ACTION_CANCEL, r); idle(300); assertFalse(down1())
        down(a); down(KeyEvent.KEYCODE_DPAD_RIGHT); assertFalse("the highlight moved on: that key is up", down1()); up(KeyEvent.KEYCODE_DPAD_RIGHT); up(a)
        down(a); service.onWindowHidden(); assertFalse("the keyboard went: nothing left down", down1()); up(a); service.onWindowShown(); idle(500)
        open(base.copy(toneIndex = chunky, split = true, twoStick = true)); assertTrue(grid.hasHalves); grid.pressHalf(false); idle(100); grid.pressHalf(true); assertEquals(listOf("left key down", "right key down"), moving())
        grid.releaseHalf(false); idle(300); assertEquals("each hand its own key", listOf("right key down"), moving()); grid.releaseHalf(true); idle(300); assertEquals(emptyList<String>(), moving())
        open(base); down(a); assertFalse("flat themes don't", down1()); up(a) }

    /** A new theme spreads from the highlighted key: the old one in the first frame, the new one at the end; never on Clear, off screen, or after another change. */
    @Test fun aThemeSpreads() { RuntimeEnvironment.setQualifiers(screens[0].second); make()
        for ((n, shape) in shapes.filter { it.first !in setOf("chunky", "tv") }) { val old = shape(base); val new = old.copy(toneIndex = 3)
            fun set(s: KeyboardSettings) { grid.applySettings(s.forControls(Controls.of(context, s))); layOut() }
            open(new.copy(motion = HighlightMotion.INSTANT)); val end = look(); open(old); val start = look(); idle(500)
            set(new); assertEquals("$n", listOf("wave"), moving()); val first = look(); assertEquals("$n: first frame", 0, start.indices.count { start[it] != first[it] && Color.alpha(start[it]) == 255 }); idle(120); val mid = look("wave-$n")
            val f = grid.focusTargetForCheck(); val dot = (f.bottom + 1).toInt() * grid.width + f.centerX().toInt(); 
            if (!old.split) assertEquals("$n: old in the far corner", start[1], mid[1]); idle(180); assertEquals("$n: new by the highlight", end[dot], look()[dot])
            idle(500); assertEquals("$n", emptyList<String>(), moving()); same("$n: last frame", end, look())
            set(old); idle(100); down(KeyEvent.KEYCODE_DPAD_RIGHT); up(KeyEvent.KEYCODE_DPAD_RIGHT); assertFalse("a press ends it", "wave" in moving()); idle(400)
            set(old.copy(accentIndex = 3)); assertEquals("only a theme does that", emptyList<String>(), moving())
            set(new.copy(toneIndex = Palette.tones.indexOfFirst { it.clear })); assertEquals("not to Clear", emptyList<String>(), moving()); set(new); assertEquals("nor from it", emptyList<String>(), moving()) } }

    /** Going through the themes in Settings, every single change can be seen spreading (Emre, 25 Dec: "it's just instantly swapping"): the old theme
     *  still in the far corner while a good part of the keyboard has clearly changed. Look-alike dark themes and Clear used to miss it. */
    @Test fun everyThemeIsSeenSpreading() { RuntimeEnvironment.setQualifiers(screens[0].second); make(); open(base); grid.solidBehind = SettingsStyle.background
        val names = Palette.tones.indices.toList() + Palette.retroShown.indices.map { Palette.RETRO_BASE + it }; val missed = mutableListOf<String>()
        fun name(i: Int) = Palette.toneAt(i).name
        fun set(s: KeyboardSettings) { grid.applySettings(s.forControls(Controls.of(context, s))); layOut() }
        fun shown(): IntArray { val b = Bitmap.createBitmap(grid.width, grid.height, Bitmap.Config.ARGB_8888); Canvas(b).let { grid.draw(it); it.drawColor(SettingsStyle.background, android.graphics.PorterDuff.Mode.DST_OVER) }; return IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height); b.recycle() } }
        fun apart(a: Int, b: Int) = (kotlin.math.abs(Color.red(a) - Color.red(b)) + kotlin.math.abs(Color.green(a) - Color.green(b)) + kotlin.math.abs(Color.blue(a) - Color.blue(b))) / 3
        for (shape in listOf(base, base.copy(split = true), base.copy(motion = HighlightMotion.INSTANT))) { val list = names + names.reversed().drop(1); set(shape.copy(toneIndex = list[0])); idle(600)
            for ((x, y) in list.zipWithNext()) { val before = shown(); set(shape.copy(toneIndex = y, themeHighlight = true)); val what = "${name(x)} to ${name(y)}${if (shape.split) ", split" else ""}${if (shape.motion == HighlightMotion.INSTANT) ", Instant" else ""}"
                val first = shown(); assertEquals("$what: starts as the old one", 0, before.indices.count { apart(before[it], first[it]) > 1 })
                val corner = grid.width * (grid.height / 2) + (if (shape.split) grid.width / 20 else 3); var seen = 0f
                repeat(17) { idle(32); val px = shown(); if (apart(px[corner], before[corner]) <= 2) seen = maxOf(seen, before.indices.count { apart(before[it], px[it]) >= 12 } / before.size.toFloat()) }
                if (seen < 0.06f) missed += "$what (${(seen * 100).toInt()} %)"
                idle(200); assertEquals(what, emptyList<String>(), moving()); val end = shown(); set(shape.copy(toneIndex = y, themeHighlight = true, motion = HighlightMotion.INSTANT)); same("$what: ends as the new one", shown(), end) } }
        assertEquals("changes nobody can see", emptyList<String>(), missed)
        // flicking on before one is done: the next starts from what's on screen
        set(base.copy(toneIndex = 1)); idle(120); val mid = shown(); set(base.copy(toneIndex = 2)); val next = shown(); assertEquals("no jump", 0, mid.indices.count { apart(mid[it], next[it]) > 2 }); assertEquals(listOf("wave"), moving()); idle(700)
        // never a flash: on the darkest theme the light stays under a fifth of the highlight's own strength
        set(base.copy(toneIndex = 0)); idle(700); val dark = shown(); set(base.copy(toneIndex = 2)); var most = 0; repeat(34) { idle(16); val px = shown(); most = maxOf(most, apart(px[3], dark[3])) }; assertTrue("$most", most in 12..45)
        // clearly different themes keep the plain spread that was picked
        val bp = names.first { name(it) == "Blueprint" }; set(base.copy(toneIndex = bp)); idle(600); set(base.copy(toneIndex = bp + 1)); assertEquals(0f, grid.waveLightForCheck()!!, 0f) }

    /** A device too slow to draw the spread well shows the new theme at once, and stops trying; one slow frame isn't slow. */
    @Test fun aSlowDeviceSkipsTheSpread() { make(); open(base); fun set(i: Int) { grid.applySettings(base.copy(toneIndex = i).forControls(Controls.of(context, base))); layOut() }
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        fun late(ms: Long) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(ms)); looper.runOneTask() }          // one frame, that much later
        set(1); assertEquals("it plays", listOf("wave"), moving()); idle(48); late(80); assertEquals("one late frame", listOf("wave"), moving()); idle(700)
        set(2); assertEquals(listOf("wave"), moving()); repeat(3) { late(60) }; assertEquals("too slow", emptyList<String>(), moving())
        set(3); assertEquals("and it stops trying", emptyList<String>(), moving()) }
}
