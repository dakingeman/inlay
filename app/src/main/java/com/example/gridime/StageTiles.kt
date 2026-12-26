package com.example.gridime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt

/** The smaller news that is easier seen than read. [act]: how long its turn takes. */
enum class Tile(val title: String, val detail: String, val act: Long) {
    SCREENS("Two-screen handhelds", "Fits the top or the bottom", 3700),
    SYMBOLS("More symbols", "A second page of them", 2600),
    SETTINGS("Calmer Settings", "Shorter lists, clear signs", 2600),
    ACCENTS("Accents at your pace", "Choose how long you hold", 2800),
    WALLPAPER("Your wallpaper's colours", "The theme keeps up with it", 3600),
    ENTER("Enter shows its job", "Search, Send or Next", 3600),
}

/**
 * The smaller news as tiles, all one size. They take turns: one moves while the others rest, so the eye always knows where to look.
 * Every tile rests on the picture its turn begins and ends with, so nothing jumps. The two-screen handheld is the one that
 * ends somewhere else: its keyboard goes down to the lower screen once, and stays there.
 */
@SuppressLint("ViewConstructor")
class TilesHero(context: Context, private val tiles: List<Tile>, private val style: ButtonStyle) : Hero(context) {
    /** The two-screen handheld, in the device pictures' own parts, on a tile twice as high. */
    private val device = if (Tile.SCREENS in tiles) DevicePictureView(context).apply { tallBoost = false; maxHeightDp = 999f; inkScale = Design.STAGE_DEVICE_LINE; bare = true; show(DeviceKind.DUAL, style, true) } else null
    init { device?.let { addView(it, LayoutParams(0, 0)) } }
    private var t0 = 0L; private var still = true
    private val t = Paint(Paint.ANTI_ALIAS_FLAG); private val word = Lettering(dp)
    private val pen = BadgePainter(resources.displayMetrics.density)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG); private val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val round = tiles.sumOf { it.act + REST }
    override fun start(still: Boolean) { this.still = still; t0 = now + LEAD; invalidate() }
    /** How far into its turn a tile is, or -1 while it rests. */
    private fun turn(i: Int): Long { val e = now - t0; if (still || e < 0) return -1; val from = tiles.take(i).sumOf { it.act + REST }; return (e % round - from).takeIf { it in 0 until tiles[i].act } ?: -1 }

    /** Its first turn is over (or nothing moves at all). */
    private fun past(i: Int) = still || now - t0 >= tiles.take(i).sumOf { it.act + REST } + tiles[i].act
    internal fun lowerForCheck() = lower

    /** A grid of equal tiles; the handheld's is two of them high, so its picture can be as large as it deserves. */
    private fun places(): List<RectF> { val W = width.toFloat(); val H = height.toFloat(); val n = tiles.size + if (device != null) 1 else 0; val cols = if (H > W * 1.05f || n == 4) 2 else 3; val rows = (n + cols - 1) / cols; val g = min(14 * dp, W * .02f).roundToInt().toFloat(); val w = ((W - g * (cols - 1)) / cols).roundToInt().toFloat(); val h = min((H - g * (rows - 1)) / rows, w * .78f).roundToInt().toFloat(); val top = ((H - h * rows - g * (rows - 1)) / 2).roundToInt().toFloat()
        val free = (0 until rows * cols).toMutableList(); val tall = if (device != null) 0 else -1; if (tall >= 0) { free.remove(tall); free.remove(tall + cols) }
        fun at(i: Int, high: Int = 1) = (i % cols * (w + g)).let { x -> val y = top + i / cols * (h + g); RectF(x, y, x + w, y + h * high + g * (high - 1)) }
        return tiles.map { if (it == Tile.SCREENS) at(tall, 2) else at(free.removeAt(0)) } }
    private fun pictureBox(q: RectF, size: Float, more: Float, quiet: Boolean): RectF { val pad = pad(q); val y = q.bottom - pad - (if (quiet) more * 1.45f else 0f); return RectF(q.left + pad, q.top + pad * 1.1f, q.right - pad, y - size * 1.05f - min(14 * dp, low * .08f)) }
    private var low = 0f
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { val d = device ?: return; val all = places(); low = all.minOf { it.height() }; val (size, more, quiet) = words(all); val q = pictureBox(all[tiles.indexOf(Tile.SCREENS)], size, more, quiet); val a = d.aspectRatio
        val h = min(q.height() - 6 * dp, q.width() / a).roundToInt(); val w = (h * a).roundToInt(); d.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)); val x = (q.centerX() - w / 2f).roundToInt(); val y = (q.top + (q.height() - h) * .35f).roundToInt(); d.layout(x, y, x + d.measuredWidth, y + d.measuredHeight) }
    /** The names' size, the quiet words', and whether there's room for those: the same on every tile. */
    private fun words(all: List<RectF>): Triple<Float, Float, Boolean> { val far = if (width > 850 * dp) 1.18f else 1f; val size = all.mapIndexed { i, q -> sizeFor(tiles[i], q, 15.5f * far * dp) }.min(); val more = size * .86f; return Triple(size, more, all.withIndex().all { (i, q) -> fits(tiles[i], q, more) }) }
    override fun dispatchDraw(c: Canvas) { super.dispatchDraw(c); if (device != null) tiles.indexOf(Tile.SCREENS).let { screens(c, turn(it), past(it)) } }

    override fun onDraw(c: Canvas) { val all = places(); low = all.minOf { it.height() }; val (size, more, quiet) = words(all); val hair = StageInk.line(dp, Design.STROKE_HAIRLINE)
        all.forEachIndexed { i, q -> val tile = tiles[i]; val e = turn(i); val on = if (e < 0) 0f else min(e / 160f, (tile.act - e) / 260f).coerceIn(0f, 1f); val r = min(16 * dp, low * .12f)
            StageInk.card(c, p, q, r, mix(Design.STAGE_TILE, Design.STAGE_TILE_ON, on), mix(Design.STAGE_TILE_EDGE, SettingsStyle.accent, on * .5f), hair)
            val pad = pad(q); var y = q.bottom - pad
            if (quiet) { t.typeface = SettingsStyle.regular; t.textSize = more; t.color = Design.TEXT_SECONDARY; c.drawText(tile.detail, q.left + pad, y - more * .2f, t); y -= more * 1.45f }
            t.typeface = SettingsStyle.medium; t.textSize = size; t.color = Design.TEXT_PRIMARY; c.drawText(tile.title, q.left + pad, y - size * .2f, t)
            if (tile != Tile.SCREENS) { val s = c.save(); paint(c, tile, pictureBox(q, size, more, quiet), e); c.restoreToCount(s) } }
        if (!still) again() }
    private fun pad(q: RectF) = min(18 * dp, low * .115f).roundToInt().toFloat()
    private fun sizeFor(tile: Tile, q: RectF, most: Float): Float { val pad = pad(q); var size = min(most, low.let { if (it > 0) it else q.height() } * .16f); t.typeface = SettingsStyle.medium; t.textSize = size; while (t.measureText(tile.title) > q.width() - 2 * pad - 2 * dp && size > 8 * dp) { size -= dp / 4; t.textSize = size }; return size }
    private fun fits(tile: Tile, q: RectF, size: Float): Boolean { t.typeface = SettingsStyle.regular; t.textSize = size; return low > 96 * dp && t.measureText(tile.detail) <= q.width() - 2 * pad(q) }

    // ---- The pictures. Every one draws in a box, [e] into its turn (-1: resting) -------------------------------------
    private fun paint(c: Canvas, tile: Tile, q: RectF, e: Long) = when (tile) { Tile.ENTER -> enter(c, q, e); Tile.SYMBOLS -> symbols(c, q, e); Tile.ACCENTS -> accents(c, q, e); Tile.SCREENS -> Unit; Tile.SETTINGS -> settings(c, q, e); Tile.WALLPAPER -> wallpaper(c, q, e) }
    private fun step(e: Long, at: Long, ms: Long = 170) = if (e < 0) 0f else ((e - at) / ms.toFloat()).coerceIn(0f, 1f)
    /** Up at [from], down again at [to]. */
    private fun during(e: Long, from: Long, to: Long, ms: Long = 170) = step(e, from, ms) * (1 - step(e, to, ms))
    private fun key(c: Canvas, x: Float, y: Float, w: Float, h: Float, lit: Float = 0f, down: Float = 0f) { val r = h * .2f; val face = mix(Design.STAGE_TILE_KEY, SettingsStyle.accent, lit); val lip = h * .06f; val d = lip * .7f * down; p.style = Paint.Style.FILL; p.color = mix(face, Color.BLACK, .42f); c.drawRoundRect(x, y + d, x + w, y + h, r, r, p); p.color = face; c.drawRoundRect(x, y + d, x + w, y + h - lip + d, r, r, p) }
    private fun glyph(c: Canvas, s: String, x: Float, y: Float, size: Float, colour: Int, a: Float = 1f) { t.typeface = SettingsStyle.medium; t.textSize = size; t.textAlign = Paint.Align.CENTER; t.color = Contrast.withAlpha(colour, (255 * a.coerceIn(0f, 1f)).roundToInt()); c.drawText(s, x, y - (t.ascent() + t.descent()) / 2, t); t.textAlign = Paint.Align.LEFT }
    private fun pen(w: Float, colour: Int, a: Float = 1f) = line.apply { reset(); isAntiAlias = true; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = w; color = Contrast.withAlpha(colour, (255 * a.coerceIn(0f, 1f)).roundToInt()) }

    private class Box(val look: EnterLook, val word: String)
    private val boxes = listOf(Box(EnterLook.SEARCH, "Search"), Box(EnterLook.SEND, "Send"), Box(EnterLook.NEXT, "Next"))
    /** One key, and the word for what it does in the box you're in. */
    private fun enter(c: Canvas, q: RectF, e: Long) { val each = Tile.ENTER.act / 3; val i = if (e < 0) 0 else ((e + each - 200) / each).toInt() % 3; val since = if (e < 200) 9999L else (e - 200) % each; val k = min(q.height() * .8f, q.width() * .3f); val kw = k * 1.25f; val y = q.centerY() - k / 2; val b = (since / 150f).coerceIn(0f, 1f)
        key(c, q.left, y, kw, k, 1f); Icons.enter(c, q.left + kw / 2, y + k * .47f, k * .22f, Icons.line(solid, k / 24f, Contrast.withAlpha(Design.INK_DARK, (255 * (.25f + .75f * b)).roundToInt())), boxes[i].look)
        val x = q.left + kw + k * .4f; var size = k * .56f; val widest = word.width("Search", size); if (widest > q.right - x) size *= (q.right - x) / widest; val w = boxes[i].word; val typed = (since / Design.STAGE_LETTER).toInt(); word.draw(c, w, x, q.centerY() + size * .33f, size, min(typed, w.length), if (typed > w.length) 0f else 1f - (since % Design.STAGE_LETTER) / Design.STAGE_LETTER.toFloat(), cursor = since < 700, faint = false) }

    /**
     * Your screen, close up: the wallpaper, and beside it two rows of the keyboard in exactly the colours Android takes from it
     * (deep ground, quiet keys, one light highlight). The wallpaper changes, and a moment later the keyboard has followed.
     */
    private fun wallpaper(c: Canvas, q: RectF, e: Long) { val all = Design.STAGE_WALLPAPERS; val each = Tile.WALLPAPER.act / 3; val i = if (e < 0) 0 else ((e + each - 250) / each).toInt() % 3; val since = if (e < 250) 9999L else (e - 250) % each; val was = all[(i + 2) % 3]; val to = all[i]
        val f = ease((since / 320f).coerceIn(0f, 1f)); val g = ease(((since - 260) / 320f).coerceIn(0f, 1f))
        fun sky(n: Int) = mix(was[n], to[n], f)
        fun key(n: Int) = mix(was[n], to[n], g)
        val h = min(q.height(), q.width() * .42f); val all0 = StageInk.snap(RectF(q.left, q.centerY() - h / 2, q.right, q.centerY() + h / 2)); val r = h * .17f; val s = c.save(); c.clipPath(Path().apply { addRoundRect(all0, r, r, Path.Direction.CW) })
        // the keyboard: as many keys as fit at one good size
        val split = (all0.left + all0.width() * .4f).roundToInt().toFloat(); p.style = Paint.Style.FILL; p.shader = null; p.color = key(6); c.drawRect(split, all0.top, all0.right, all0.bottom, p)
        val gap = maxOf(2f, (h * .055f).roundToInt().toFloat()); val pad = gap * 2; val kh = ((h - 2 * pad - gap) / 2).toInt().toFloat(); val n = maxOf(3, ((all0.right - split - pad) / (kh * 1.25f + gap)).toInt()); val kw = ((all0.right - split - pad * 2 - gap * (n - 1)) / n).toInt().toFloat(); val kr = kh * .2f
        for (row in 0..1) for (k in 0 until n) { val x = split + pad + k * (kw + gap); val y = all0.top + pad + row * (kh + gap); val on = row == 0 && k == 1; p.color = if (on) key(8) else key(7); c.drawRoundRect(x, y, x + kw, y + kh, kr, kr, p); glyph(c, "${(if (row == 0) "asdfghjkl" else "zxcvbnm,.")[k]}", x + kw / 2, y + kh * .5f, kh * .56f, if (on) Design.INK_DARK else Design.SHOWCASE_KEY_INK) }
        // the wallpaper: a sky, a low sun, three lines of hills
        val l = all0.left; val w = split - l; val t0 = all0.top; c.clipRect(l, t0, split, all0.bottom); p.shader = LinearGradient(0f, t0, 0f, t0 + h * .82f, sky(0), sky(1), Shader.TileMode.CLAMP); c.drawRect(l, t0, split, all0.bottom, p); p.shader = null
        p.color = sky(2); c.drawCircle(l + w * .66f, t0 + h * .44f, h * .13f, p)
        fun hills(colour: Int, a: Float, b: Float, d: Float, z: Float) { p.color = colour; c.drawPath(Path().apply { moveTo(l, t0 + h * a); cubicTo(l + w * .3f, t0 + h * b, l + w * .45f, t0 + h * b, l + w * .62f, t0 + h * d); cubicTo(l + w * .78f, t0 + h * (2 * d - b) , l + w * .9f, t0 + h * z, split, t0 + h * z); lineTo(split, all0.bottom); lineTo(l, all0.bottom); close() }, p) }
        hills(sky(3), .60f, .44f, .56f, .52f); hills(sky(4), .66f, .72f, .74f, .62f); hills(sky(5), .92f, .74f, .84f, .86f); c.restoreToCount(s)
        // one edge round both, so they are one screen
        val hair = StageInk.line(dp, Design.STROKE_HAIRLINE); p.style = Paint.Style.STROKE; p.strokeWidth = hair; p.color = Design.STAGE_SCREEN_EDGE; c.drawRoundRect(RectF(all0).apply { inset(hair / 2, hair / 2) }, r - hair / 2, r - hair / 2, p); p.style = Paint.Style.FILL }

    /** The numbers turn into the signs behind them, and back. */
    private fun symbols(c: Canvas, q: RectF, e: Long) { val n = 4; val k = min(q.height() * .78f, (q.width() - 3 * 6 * dp) / (n + 1.35f)); val g = k * .13f; val y = q.centerY() - k / 2; pen.style = style; pen.scale = 1f; pen.scale = k * .74f / pen.height
        val bw = pen.width(ControllerButton.R2, real = true); val held = during(e, 250, 420, 60) + during(e, 1850, 2020, 60); pen.draw(c, ControllerButton.R2, q.left, q.centerY(), real = true)
        if (held > 0) { val b = RectF(q.left, q.centerY() - pen.height / 2, q.left + bw, q.centerY() + pen.height / 2); p.style = Paint.Style.FILL; p.color = Contrast.withAlpha(SettingsStyle.accent, (Design.STAGE_CUE_LIT * held).roundToInt()); c.drawRoundRect(b, b.height() / 2, b.height() / 2, p) }
        val x0 = q.right - n * k - (n - 1) * g
        for (i in 0 until n) { val f = during(e, 300L + i * 55, 1900L + i * 55, 150); val flash = during(e, 300L + i * 55, 420L + i * 55, 130) + during(e, 1900L + i * 55, 2020L + i * 55, 130); val x = x0 + i * (k + g); key(c, x, y, k, k, flash.coerceAtMost(1f) * .22f)
            glyph(c, "${"7890"[i]}", x + k / 2, y + k * .47f, k * .46f, Design.SHOWCASE_KEY_INK, 1 - 2 * f); glyph(c, "${"{}[]"[i]}", x + k / 2, y + k * .47f, k * .46f, SettingsStyle.accent, 2 * f - 1) } }

    /** Hold e: a line fills under it, short or long, as you like it. */
    private fun accents(c: Canvas, q: RectF, e: Long) { val k = min(q.height() * .8f, q.width() * .3f); val y = q.centerY() - k / 2; val x = q.left; val full = if (e < 0) 0f else step(e, 250, 1000); val done = during(e, 1250, 2500, 140); val hold = if (e in 250..1249) 1f else 0f
        key(c, x, y, k, k, maxOf(hold * .3f, done), maxOf(hold, 0f)); val ink = if (done > .5f) Design.INK_DARK else Design.SHOWCASE_KEY_INK; glyph(c, "e", x + k / 2, y + k * .47f, k * .5f, ink, 1 - done * 2); glyph(c, "é", x + k / 2, y + k * .47f, k * .5f, ink, done * 2 - 1)
        val l = x + k + k * .45f; val r = q.right - 4 * dp; val cy = q.centerY(); val th = 4 * dp; val stop = l + (r - l) * .62f; fun bar(to: Float, colour: Int, a: Float = 1f) { p.style = Paint.Style.FILL; p.color = Contrast.withAlpha(colour, (255 * a).roundToInt()); if (to > l) c.drawRoundRect(l, cy - th / 2, to, cy + th / 2, th / 2, th / 2, p) }
        bar(r, Design.STAGE_TILE_KEY); bar(l + (stop - l) * full, SettingsStyle.accent, 1 - step(e, 2400, 200)); p.color = mix(Design.SHOWCASE_KEY_INK, SettingsStyle.accent, done); c.drawCircle(stop, cy, 7 * dp, p) }

    /**
     * The keyboard on the upper screen: a step and a press. Then it goes down to the lower one, at that screen's size, does the
     * same there, and stays: the next tile's turn. On later rounds it only types, where it is ([past]: the first turn is over).
     */
    private fun screens(c: Canvas, e: Long, past: Boolean) { val d = device ?: return; val first = !past
        lower = if (past) 1f else ease(step(e, 1200, SWAP))
        d.held = when (e) { in 350L..500L -> setOf("Dright"); in 2050L..2200L -> if (past) emptySet() else setOf("Dright"); in 750L..900L, in 2450L..2600L -> setOf("A"); in 3000L..3150L -> setOf("Dleft"); else -> emptySet() }
        if (first) board(c, d.screenInView(0) ?: return, 9, 1 - lower, if (e >= 350) 4 else 3, e in 750L..900L)
        board(c, d.screenInView(1) ?: return, 7, lower, if (e in (if (past) 350L else 2050L)..2999L) 3 else 2, e in 2450L..2600L || past && e in 750L..900L) }
    /** How much of the keyboard is on the lower screen. */
    private var lower = 0f
    private fun ease(f: Float) = Design.EASE_STANDARD.getInterpolation(f)
    /** A tiny Inlay at the foot of the screen [box], [cols] keys wide, on whole pixels. [out]: how much of it is up, the rest is still below the edge. */
    private fun board(c: Canvas, box: RectF, cols: Int, out: Float, at: Int, press: Boolean) { if (out <= 0f) return; val d = device ?: return; val q = RectF(box).apply { offset(d.left.toFloat(), d.top.toFloat()) }
        val m = (q.width() * .045f).roundToInt().toFloat(); val g = maxOf(1f, (q.width() * .126f / cols).roundToInt().toFloat()); val k = ((q.width() - 2 * m - (cols - 1) * g) / cols).toInt().toFloat(); val h = (k * .78f).roundToInt().toFloat(); val all = 4 * h + 3 * g
        val x0 = (q.centerX() - (cols * k + (cols - 1) * g) / 2).roundToInt().toFloat(); val y0 = q.bottom - m - all + (all + m) * (1 - out); val r = h * .24f; val s = c.save(); val hair = StageInk.line(dp, Design.STROKE_HAIRLINE); c.clipRect(q.left + hair, q.top + hair, q.right - hair, q.bottom - hair); p.style = Paint.Style.FILL
        for (row in 0..3) { var i = 0; while (i < cols) { val wide = if (row == 3) (if (i == 2) cols - 4 else if (i == 0 || i == cols - 2) 2 else 1) else 1; val on = row == 1 && i == at; val x = x0 + i * (k + g); val y = y0 + row * (h + g); p.color = if (on) (if (press) mix(SettingsStyle.accent, Color.WHITE, .45f) else SettingsStyle.accent) else Design.STAGE_TILE_KEY; c.drawRoundRect(x, y, x + wide * k + (wide - 1) * g, y + h, r, r, p); i += wide } }
        c.restoreToCount(s) }

    /** The tabs' own signs, lighting one after another. */
    private fun settings(c: Canvas, q: RectF, e: Long) { val signs = listOf(Sign.KEYBOARD, Sign.BUTTONS, Sign.LOOK, Sign.TYPING, Sign.SOUND); val k = min(q.height() * .7f, q.width() / (signs.size * 1.3f)); val g = (q.width() - k * signs.size) / (signs.size - 1); val at = if (e < 0) 0f else ((e - 200) / 400f)
        signs.forEachIndexed { i, s -> val x = q.left + k / 2 + i * (k + g); val on = if (e < 200) (if (i == 0) 1f else 0f) else if (e > 200 + 400L * signs.size) (if (i == 0) step(e, 200L + 400 * signs.size, 160) else 0f) else (1 - kotlin.math.abs(at - i - .5f) * 1.7f + .45f).coerceIn(0f, 1f)
            StageInk.sign(c, x, q.centerY(), k * .34f, mix(Design.STAGE_SIGN_QUIET, SettingsStyle.accent, on), solid, s::draw)
            p.style = Paint.Style.FILL; p.color = Contrast.withAlpha(SettingsStyle.accent, (255 * on).roundToInt()); c.drawRoundRect(x - k * .16f, q.centerY() + k * .58f, x + k * .16f, q.centerY() + k * .58f + 2.5f * dp, 2 * dp, 2 * dp, p) } }
    private companion object { const val LEAD = 900L; const val REST = 350L; const val SWAP = 420L }
}
