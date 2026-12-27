package com.example.gridime

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * The signs of Settings (1.4): one beside the name of every tab, of every row on a tab and of every row behind Help, in the line icons' own stroke
 * ([Icons.line]). Each fills one shared box with at most three shapes: wide ones reach 1.0 each side of the centre, tall ones
 * 0.95, round ones 0.93, so they look equally big. Always beside a word, never instead of it, and no loose letters.
 *
 * A row carries its sign as a value ([SettingRow.sign]), so it keeps it whatever it is called and wherever it moves. A new
 * setting on a tab needs one: DESIGN_GUIDE.md, section 6. [dx], [dy]: a shape with a heavy side moves a touch, so it looks centred.
 */
enum class Sign(private val shape: SignPen.() -> Unit, private val dx: Float = 0f, private val dy: Float = 0f) {
    // the tabs
    KEYBOARD({ keys() }),
    BUTTONS({ ring(0.0, -.64, .31); ring(0.0, .64, .31); ring(-.64, 0.0, .31); ring(.64, 0.0, .31) }),
    LOOK({ curve(.12,.93, -.55,1.0, -.95,.52, -.95,0.0, -.95,-.55, -.52,-.95, .05,-.95, .6,-.95, .97,-.57, .97,-.1, .97,.32, .68,.42, .4,.38, .05,.34, .0,.6, .2,.7, .32,.8, .28,.91, .12,.93); dot(-.5, 0.0, .15); dot(-.2, -.47, .15); dot(.37, -.43, .15) }),
    TYPING({ box(-1.0, -.6, 1.0, .6, .3)
        inFront({ addRect(x + 0.1f * s, y - s, x + 0.58f * s, y + s, Path.Direction.CW) }) { line(0.34, -0.93, 0.34, 0.93); line(0.14, -0.93, 0.54, -0.93); line(0.14, 0.93, 0.54, 0.93) } }),
    SOUND({ for ((i, h) in listOf(.24, .62, .95, .5, .24).withIndex()) line(-.92 + i * .46, -h, -.92 + i * .46, h) }),
    HELP({ ring(0.0, 0.0, .95); curve(-.3,-.26, -.3,-.66, .34,-.66, .32,-.24, .31,.02, 0.0,.02, 0.0,.24); dot(0.0, .54, .13) }),
    // Keyboard
    WAY_TO_TYPE({ box(-1.0, -.7, -.15, .7, .28); box(.15, -.7, 1.0, .7, .28) }),
    FEWER_KEYS({ box(-.9, -.9, -.14, -.14, .22); box(.14, -.9, .9, -.14, .22); box(-.9, .14, -.14, .9, .22); line(.2, .52, .84, .52) }),
    TYPING_BUTTONS({ curve(-1.0,-.38, -.98,-.72, -.8,-.86, -.32,-.86); curve(1.0,-.38, .98,-.72, .8,-.86, .32,-.86); curve(-.45,-.42, -.7,-.42, -.82,-.1, -.88,.36, -.95,.98, -.6,.98, -.36,.44); line(-.36,.44, .36,.44); curve(.36,.44, .6,.98, .95,.98, .88,.36, .82,-.1, .7,-.42, .45,-.42); line(.45,-.42, -.45,-.42) }),
    SIZE({ line(-.15,.88, -.88,.88, -.88,.15); line(.15,-.88, .88,-.88, .88,-.15); line(-.84,.84, .84,-.84) }),
    LAYOUT({ box(-.95, -.8, .95, .8, .28); line(-.95, -.22, .95, -.22); line(.12, -.22, .12, .8) }),
    // Buttons
    CONTROLLER({ pad() }),
    BUTTON_LAYOUT({ ring(-.48, .42, .46); ring(.48, -.42, .46); dot(.48, -.42, .46) }),
    COMBINATIONS({ ring(-.62, 0.0, .36); dot(-.62, 0.0, .36); ring(.62, 0.0, .36); line(0.0, -.13, 0.0, .13); line(-.13, 0.0, .13, 0.0) }),
    REMOTE({ box(-.46, -.95, .46, .95, .4); ring(0.0, -.42, .2); line(-.12, .22, .12, .22); line(-.12, .54, .12, .54) }),
    TRY({ ring(-.22, .22, .7); dot(-.22, .22, .36); line(.2, -.68, .28, -.95); line(.56, -.54, .8, -.8); line(.7, -.2, .96, -.28) }),
    HINTS({ curve(-.32,.42, -.32,.12, -.66,.05, -.66,-.34, -.66,-.72, -.36,-.95, 0.0,-.95, .36,-.95, .66,-.72, .66,-.34, .66,.05, .32,.12, .32,.42); line(-.32, .42, .32, .42); line(-.2, .9, .2, .9) }, dy = .03f),
    JOBS({ ring(-.63, -.5, .32); line(.08, -.5, .95, -.5); ring(-.63, .5, .32); line(.08, .5, .95, .5) }, dx = .08f),
    STICKS({ line(-.31,-.93, .31,-.93, .31,-.31, .93,-.31, .93,.31, .31,.31, .31,.93, -.31,.93, -.31,.31, -.93,.31, -.93,-.31, -.31,-.31, -.31,-.93); whole.close(); dot(0.0, 0.0, .15) }),
    ARROWS({ line(-.72, -.66, -.06, 0.0, -.72, .66); line(.1, -.66, .76, 0.0, .1, .66) }),
    // Look
    THEME({ ring(0.0, 0.0, .93); dots.moveTo(x, y - .93f * s); dots.arcTo(RectF(x - .93f * s, y - .93f * s, x + .93f * s, y + .93f * s), -90f, 180f); dots.close() }, dx = -.03f),
    COLOUR({ curve(0.0,-.98, .3,-.55, .72,-.12, .72,.28, .72,.7, .4,.96, 0.0,.96, -.4,.96, -.72,.7, -.72,.28, -.72,-.12, -.3,-.55, 0.0,-.98) }),
    FONT({ box(-.92, -.92, .92, .92, .34); a(0.0, .42, -.46, .46) }),
    OWN_COLOUR({ line(-.9, .9, -.8, .45, .15, -.5, .5, -.15, -.45, .8, -.9, .9); line(-.05, -.7, .7, .05); line(.34,-.34, .74,-.74) }, dx = .06f, dy = -.06f),
    KEYS({ box(-.92, -.88, -.2, -.12, .24); box(.11, -.97, 1.0, -.03, .32, true); box(-.92, .24, .92, .88, .24) }),
    COLLECTION({ box(-.92, -.2, .92, .92, .28); line(-.66, -.56, .66, -.56); line(-.4, -.92, .4, -.92) }),
    SEE_THROUGH({ ring(-.28, -.28, .66); box(-.36, -.36, .93, .93, .26) }),
    // Typing
    LANGUAGE({ ring(0.0, 0.0, .93); whole.addOval(RectF(x - .42f * s, y - .93f * s, x + .42f * s, y + .93f * s), Path.Direction.CW); line(-.93, 0.0, .93, 0.0) }),
    LANGUAGES({ val gx = -.13; ring(gx, gx, .8); whole.addOval(RectF(x + (gx - .36).toFloat() * s, y + (gx - .8).toFloat() * s, x + (gx + .36).toFloat() * s, y + (gx + .8).toFloat() * s), Path.Direction.CW); line(gx - .8, gx, gx + .8, gx)
        inFront({ addCircle(x + .6f * s, y + .6f * s, .58f * s, Path.Direction.CW) }) { line(.6, .24, .6, .96); line(.24, .6, .96, .6) } }),
    SUGGESTIONS({ box(-.95, -.85, .95, .48, .3); line(-.42, .48, -.42, .95, .08, .48); line(-.48, -.38, .48, -.38); line(-.48, .02, .1, .02) }),
    WRITING({ line(-.9, -.7, .9, -.7); line(-.9, -.1, .1, -.1); line(-.9, .5, -.3, .5); line(.1, .5, .42, .82, .95, .2) }),
    VOICE({ val w = .33; box(-w, -.95, w, .2, w); curve(-.74,-.1, -.74,.86, .74,.86, .74,-.1); line(0.0, .62, 0.0, .95) }),
    // Sound & haptics
    VIBRATION({ box(-.45, -.88, .45, .88, .22); line(-.9, -.4, -.9, .4); line(.9, -.4, .9, .4) }),
    SOUND_PACK({ ring(-.58, .6, .3); ring(.5, .4, .3); line(-.28, .6, -.28, -.66, .8, -.88, .8, .4) }),
    VOLUME({ speaker() }),
    FINE_TUNE({ for ((i, k) in listOf(-.66 to .35, 0.0 to -.4, .66 to .15)) { line(-.93, i, k - .24, i); line(k + .24, i, .93, i); ring(k, i, .22) } }),
    // Help
    TOUR({ box(-1.0, -.74, 1.0, .74, .3); line(-.26, -.36, .38, 0.0, -.26, .36, -.26, -.36); whole.close() }),
    WHATS_NEW({ box(-.95, -.42, .95, .02, .16); line(-.74, .02, -.74, .92, .74, .92, .74, .02); line(0.0, -.42, 0.0, .92); curve(0.0,-.42, -.2,-1.05, -.8,-.95, -.55,-.42); curve(0.0,-.42, .2,-1.05, .8,-.95, .55,-.42) }),
    SEARCH({ ring(-.18, -.18, .7); line(.33, .33, .92, .92) }),
    TROUBLE({ box(-1.0, -.7, 1.0, .7, .3); dot(.56, -.24, .125); line(-.56, .29, -.2, .29)
        inFront({ moveTo(x - 1.1f * s, y - .72f * s); lineTo(x - .62f * s, y - 1.2f * s); lineTo(x + 1.1f * s, y + .72f * s); lineTo(x + .62f * s, y + 1.2f * s); close() }) { line(-.82, -.92, .82, .92) } }),
    BACKUP({ line(.2, -.95, -.7, -.95, -.7, .95, .7, .95, .7, -.45, .2, -.95); whole.close(); line(0.0, -.35, 0.0, .5); line(-.32, .2, 0.0, .52, .32, .2) }),
    ABOUT({ box(-.86, -.86, .86, .86, .34); dot(0.0, -.4, .14); line(0.0, -.03, 0.0, .45) }),
    FIX({ ring(0.0, 0.0, .93); ring(0.0, 0.0, .38); line(-.63, -.63, -.3, -.3); line(.63, -.63, .3, -.3); line(-.63, .63, -.3, .3); line(.63, .63, .3, .3) }),
    // the pages behind Help
    SWAP({ line(-.9, -.42, .9, -.42); line(.5, -.85, .92, -.42, .5, 0.0); line(.9, .5, -.9, .5); line(-.5, .08, -.92, .5, -.5, .93) }),
    FLOATS({ box(-1.0, -.8, 1.0, .8, .28); box(-.52, .08, .52, .46, .12, true) }),
    POINTER({ line(-.66, -.9, -.66, .62, -.22, .24, .1, .92, .4, .78, .1, .12, .68, .06, -.66, -.9); whole.close() }, dx = .06f),
    REPORT({ box(-.98, -.72, .98, .72, .26); line(-.62, -.3, 0.0, .16, .62, -.3) }),
    BACK_UP({ line(-.9, .35, -.9, .88, .9, .88, .9, .35); line(0.0, .4, 0.0, -.88); line(-.45, -.45, 0.0, -.9, .45, -.45) }, dy = -.1f),
    RESTORE({ line(-.9, .35, -.9, .88, .9, .88, .9, .35); line(0.0, -.9, 0.0, .38); line(-.45, -.05, 0.0, .4, .45, -.05) }, dy = -.1f),
    UPDATES({ arc(0.0, 0.0, .82, 195.0, 125.0); arc(0.0, 0.0, .82, 15.0, 125.0); line(.72, -.98, .68, -.5, .2, -.54); line(-.72, .98, -.68, .5, -.2, .54) }),
    CHANGES({ dot(-.8, -.62, .15); line(-.35, -.62, .92, -.62); dot(-.8, 0.0, .15); line(-.35, 0.0, .92, 0.0); dot(-.8, .62, .15); line(-.35, .62, .5, .62) }),
    SOURCE({ box(-1.0, -.8, 1.0, .8, .28); line(-.3, -.34, -.62, 0.0, -.3, .34); line(.3, -.34, .62, 0.0, .3, .34) }),
    PC({ box(-1.0, -.86, 1.0, .46, .26); line(0.0, .46, 0.0, .9); line(-.46, .9, .46, .9) }),
    SHARE({ line(.35, -.9, .9, -.9, .9, -.35); line(.86, -.86, -.05, .05); line(-.1, -.7, -.88, -.7, -.88, .88, .7, .88, .7, .1) });

    /** Centred on [cx], [cy], reaching [s] each side; [line] is an [Icons.line] paint. */
    fun draw(c: Canvas, cx: Float, cy: Float, s: Float, line: Paint) = SignPen(c, cx + dx * s, cy + dy * s, s, line).run { shape(); done() }
}

/** What a sign is drawn with: every number is a share of the box, from its centre. */
class SignPen internal constructor(private val c: Canvas, val x: Float, val y: Float, val s: Float, val p: Paint) {
    var whole = Path(); val dots = Path(); val gap = Path(); private val front = Path()
    /** What's drawn from here on lies in front; the shapes behind stop a small way before [gap]. */
    fun inFront(room: Path.() -> Unit, make: SignPen.() -> Unit) { gap.room(); val back = whole; whole = front; make(); whole = back }
    fun line(vararg v: Double) { whole.moveTo(x + v[0].toFloat() * s, y + v[1].toFloat() * s); for (i in 2 until v.size step 2) whole.lineTo(x + v[i].toFloat() * s, y + v[i + 1].toFloat() * s) }
    fun ring(cx: Double, cy: Double, r: Double) = whole.addCircle(x + cx.toFloat() * s, y + cy.toFloat() * s, r.toFloat() * s, Path.Direction.CW)
    fun dot(cx: Double, cy: Double, r: Double) = dots.addCircle(x + cx.toFloat() * s, y + cy.toFloat() * s, r.toFloat() * s, Path.Direction.CW)
    fun box(l: Double, t: Double, r: Double, b: Double, k: Double, solid: Boolean = false) = (if (solid) dots else whole).addRoundRect(x + l.toFloat() * s, y + t.toFloat() * s, x + r.toFloat() * s, y + b.toFloat() * s, k.toFloat() * s, k.toFloat() * s, Path.Direction.CW)
    fun arc(cx: Double, cy: Double, r: Double, from: Double, sweep: Double) = whole.addArc(RectF(x + (cx - r).toFloat() * s, y + (cy - r).toFloat() * s, x + (cx + r).toFloat() * s, y + (cy + r).toFloat() * s), from.toFloat(), sweep.toFloat())
    fun curve(vararg v: Double) { whole.moveTo(x + v[0].toFloat() * s, y + v[1].toFloat() * s); for (i in 2 until v.size step 6) whole.cubicTo(x + v[i].toFloat() * s, y + v[i + 1].toFloat() * s, x + v[i + 2].toFloat() * s, y + v[i + 3].toFloat() * s, x + v[i + 4].toFloat() * s, y + v[i + 5].toFloat() * s) }
    fun done() { c.save(); if (!gap.isEmpty) c.clipOutPath(gap)
        p.style = Paint.Style.STROKE; c.drawPath(whole, p); p.style = Paint.Style.FILL; c.drawPath(dots, p); p.style = Paint.Style.STROKE
        c.restore(); if (!front.isEmpty) c.drawPath(front, p) }
}

internal fun SignPen.pad() { curve(-.45,-.6, -.88,-.6, -1.0,.0, -1.0,.42, -1.0,.86, -.58,.78, -.36,.3); line(-.36,.3, .36,.3); curve(.36,.3, .58,.78, 1.0,.86, 1.0,.42, 1.0,.0, .88,-.6, .45,-.6); line(.45,-.6, -.45,-.6); dot(-.45,-.13,.15); dot(.45,-.13,.15) }
private fun SignPen.keys() { box(-1.0, -.7, 1.0, .7, .3); for (i in 0..3) dot(-.6 + i * .4, -.22, .125); line(-.45, .29, .45, .29) }
internal fun SignPen.speaker() { whole.moveTo(x - s, y - .33f * s); whole.lineTo(x - .62f * s, y - .33f * s); whole.lineTo(x - .12f * s, y - .76f * s); whole.lineTo(x - .12f * s, y + .76f * s); whole.lineTo(x - .62f * s, y + .33f * s); whole.lineTo(x - s, y + .33f * s); whole.close(); arc(-.1, 0.0, .52, -48.0, 96.0); arc(-.1, 0.0, 1.03, -48.0, 96.0) }
private fun SignPen.a(cx: Double, w: Double, t: Double, b: Double) { line(cx - w, b, cx, t, cx + w, b); val m = t + (b - t) * .64; line(cx - w * .62, m, cx + w * .62, m) }
