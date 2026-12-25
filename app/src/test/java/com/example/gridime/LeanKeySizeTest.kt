package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.Looper
import android.view.View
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
import kotlin.math.abs

/**
 * Lean keys never squeezes a key (1.4, round 2). On every screen format a handheld, phone or TV really has:
 *  - SIZE: with Lean keys on, no key on any page (letters, symbols, number pad, clipboard) of any box type (text, web
 *    address, email, number, phone), language, layout, Split on or off, size level and number row is shorter than the
 *    normal keyboard's key on that same page of that same screen (the tool strip and the number row are measured
 *    against their own normal rows); the keyboard is never taller than the normal one (bar 2 % where a short screen gives the saved row to bigger keys); one box keeps one height
 *    across all its pages; and what the box needs is there: a web or email box folds to three rows like a plain one (both ways the
 *    owner is choosing between, "keys in the row" and "hold the full stop"), the number pad keeps four.
 *  - FIT: every key sits inside the view and clear of its neighbours, every label's ink stays inside its own key
 *    and clear of other labels, and every label reads at 4.5 : 1 against its key. Badges are drawn in Xbox,
 *    PlayStation and Nintendo styles.
 * (A web or email box is run once for each way it folds; every other box is the same either way and is run once.)
 * One test per screen format (each is a few seconds' work, so the cloud's time limit is never near).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
abstract class LeanKeyScreens {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private val host by lazy { Robolectric.buildActivity(android.app.Activity::class.java).setup().get() }
    private val frame by lazy { android.widget.FrameLayout(host).also { host.setContentView(it) } }

    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, buttonStyle = ButtonStyle.XBOX)
    private val fields = FieldKind.values().toList()
    private fun numeric(f: FieldKind) = f == FieldKind.NUMBER || f == FieldKind.PHONE
    private val clips = listOf("retroarch.com", "Level 64", "The Legend of Zelda: Ocarina of Time", "Super Mario World 2", "Chrono Trigger", "Metroid Prime Hunters")

    private fun make(s: KeyboardSettings, field: FieldKind, tv: Boolean): KeyGridView {
        val v = KeyGridView(host); v.applySettings(s); v.setField(field)
        if (tv) v.setTvMode(true)
        v.setClips(clips, 1)
        v.listener = object : KeyGridView.Listener {
            override fun onText(text: String) {}; override fun onDelete() {}; override fun onEnter() {}
            override fun onTool(tool: Tool) {}; override fun onClip(index: Int) {}
            override fun onReplaceLast(expected: String, replacement: String) = true
        }
        frame.removeAllViews()
        frame.addView(v, android.widget.FrameLayout.LayoutParams(context.resources.displayMetrics.widthPixels, -2))
        measure(v); return v
    }

    private fun measure(v: KeyGridView) {
        val w = context.resources.displayMetrics.widthPixels
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
    }

    /** The pages a box has, in the order a person meets them: its first page, then each LT press, then the clipboard. */
    private fun pages(field: FieldKind): List<String> = if (numeric(field)) listOf("pad", "letters", "symbols", "clipboard") else listOf("letters", "symbols", "clipboard")

    /** Shows the next page of [field]'s box on [v] (from the one before it). */
    private fun goTo(v: KeyGridView, page: String) {
        when (page) {
            "letters", "symbols" -> { if (v.isClipsOpen()) v.toggleClips(); if (page == "symbols" || v.layerForCheck() != "LETTERS") v.toggleLayer() }
            "clipboard" -> v.toggleClips()
        }
        idle(60); measure(v)
    }

    private class Heights(val tool: Float, val digit: Float?, val key: Float, val keyboard: Int)

    private fun heights(v: KeyGridView): Heights {
        val keys = v.keysForTest()
        fun h(pred: (String) -> Boolean) = keys.filter { pred(it.first) }.map { it.second.height() }
        val tool = h { it.startsWith("TOOL:") }.minOrNull() ?: 0f
        val digit = h { it.startsWith("DIGIT:") }.minOrNull()
        val key = h { !it.startsWith("TOOL:") && !it.startsWith("DIGIT:") }.minOrNull() ?: 0f
        return Heights(tool, digit, key, v.height)
    }

    /** Walks [field]'s pages on a view and records each page's heights (letters, symbols, pad and clipboard are all drawn). */
    private fun walk(v: KeyGridView, field: FieldKind, each: (String, Heights) -> Unit) {
        for (page in pages(field)) {
            if (page != "pad") goTo(v, page)
            each(page, heights(v))
        }
    }

    /** Each way a web box can fold, and the boxes that run for it (the others look the same either way, so they run once). */
    private val variants = Layouts.LeanWeb.values().toList()
    private fun runs(variant: Layouts.LeanWeb, field: FieldKind) = variant == variants.first() || field == FieldKind.URL || field == FieldKind.EMAIL
    private inline fun <T> withVariant(variant: Layouts.LeanWeb, body: () -> T): T {
        val was = Layouts.leanWeb; Layouts.leanWeb = variant
        try { return body() } finally { Layouts.leanWeb = was }
    }

    private fun settings(split: Boolean, level: Int, layout: KeyLayout, lang: Language, numberRow: Boolean, lean: Boolean, style: ButtonStyle = ButtonStyle.XBOX,
                         sticks: Boolean = false) =
        base.copy(split = split, sizeLevel = level, layout = layout, language1 = lang, numberRow = numberRow, leanKeys = lean, buttonStyle = style,
            hasSticks = sticks, rightStick = sticks, picture = PictureChoice.HANDHELD)

    // ---- SIZE ----------------------------------------------------------------------------------------------------

    protected fun size(tv: Boolean = false, sticks: Boolean = false) {
        val problems = mutableListOf<String>(); var combos = 0; var pagesSeen = 0
        var worstRatio = 99f; var rowsSeen = mutableMapOf<String, Int>()
        for (variant in variants) for (field in fields) if (runs(variant, field)) for (lang in Language.values()) for (layout in KeyLayout.values()) for (split in listOf(false, true)) for (level in 0..2)
            for (numberRow in listOf(false, true)) withVariant(variant) {
                val tag = "$variant/$field/${lang.name}/$layout/${if (split) "split" else "whole"}/size$level${if (numberRow) "/numrow" else ""}"
                val normal = mutableMapOf<String, Heights>()
                val nv = make(settings(split, level, layout, lang, numberRow, false, sticks = sticks), field, tv)
                walk(nv, field) { page, h -> normal[page] = h }
                val lv = make(settings(split, level, layout, lang, numberRow, true, sticks = sticks), field, tv)
                combos++
                var boxHeight = -1
                walk(lv, field) { page, h ->
                    pagesSeen++
                    val n = normal.getValue(page)
                    val at = "$tag/$page"
                    // (the two halves stand a hair clear of the screen's edge, taken from their keys so that the keyboard keeps one height in all three ways)
                    val hair = if (split) 2f * context.resources.displayMetrics.density else 0.6f
                    if (h.key < n.key - hair) problems += "$at: a key is ${"%.1f".format(h.key)} px tall, a normal one ${"%.1f".format(n.key)}"
                    if (h.tool < n.tool - 0.6f) problems += "$at: the tool strip is ${h.tool} px, normally ${n.tool}"
                    if (h.digit != null && n.digit != null && h.digit < n.digit - 0.6f) problems += "$at: the number row is ${h.digit} px, normally ${n.digit}"
                    // (on a short screen the keyboard may take the share of the height the row it saved frees, so its keys come out bigger, never smaller)
                    if (h.keyboard > n.keyboard * 1.02f) problems += "$at: the keyboard is ${h.keyboard} px, taller than the normal ${n.keyboard}"
                    if (boxHeight < 0) boxHeight = h.keyboard else if (h.keyboard != boxHeight) problems += "$at: height ${h.keyboard} px, this box's other pages are $boxHeight px"
                    worstRatio = minOf(worstRatio, h.key / n.key)
                }
                // What a box needs: a web address or email box and the number pad keep four rows of normal keys; a plain box saves a row where it can
                val dp = context.resources.displayMetrics.density
                val saved = normal.getValue(pages(field).first()).keyboard - boxHeight
                val kind = when { field == FieldKind.URL || field == FieldKind.EMAIL -> "web"; numeric(field) -> "pad"; else -> "text" }
                if (kind == "pad" && saved != 0) problems += "$tag: a $kind box should keep its four rows but saved $saved px"
                // a web box folds to three rows just as a plain box does: the same height as the plain box on this screen and size
                // (on a TV at Largest the screen's share caps both, so neither saves anything there)
                if (kind == "web") {
                    val plainHeight = make(settings(split, level, layout, lang, numberRow, true, sticks = sticks), FieldKind.TEXT, tv).height
                    if (boxHeight != plainHeight) problems += "$tag: a web box is $boxHeight px tall, a plain box $plainHeight px"
                }
                rowsSeen.merge("$kind saved>0", if (saved > 0) 1 else 0) { a, b -> a + b }
                rowsSeen.merge("$kind total", 1) { a, b -> a + b }
            }
        println("LeanKeySizeTest SIZE: $combos boxes, $pagesSeen pages; smallest lean key is ${"%.3f".format(worstRatio)} x a normal one; saved a row: $rowsSeen; ${problems.size} problems")
        problems.take(25).forEach { println("PROBLEM $it") }
        assertTrue("${problems.size} problems:\n" + problems.take(25).joinToString("\n"), problems.isEmpty())
    }

    // ---- FIT -----------------------------------------------------------------------------------------------------

    private fun lum(c: Int) = Color.luminance(c).toDouble()
    private fun ratio(a: Double, b: Double) = (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)

    /** The label's ink (its most extreme pixels) against the median of a thin ring just outside it (as LegibilityRenderTest measures). */
    private fun legibility(bmp: Bitmap, r: RectF): Double {
        val l = r.left.toInt().coerceIn(0, bmp.width - 1); val t = r.top.toInt().coerceIn(0, bmp.height - 1)
        val rr = r.right.toInt().coerceIn(l + 1, bmp.width); val b = r.bottom.toInt().coerceIn(t + 1, bmp.height)
        val inside = ArrayList<Double>()
        for (y in t until b) for (x in l until rr) inside += lum(bmp.getPixel(x, y))
        val ring = ArrayList<Double>()
        val pad = 4
        for (y in (t - pad).coerceAtLeast(0) until (b + pad).coerceAtMost(bmp.height)) for (x in (l - pad).coerceAtLeast(0) until (rr + pad).coerceAtMost(bmp.width))
            if (x < l - 1 || x > rr || y < t - 1 || y > b) ring += lum(bmp.getPixel(x, y))
        if (inside.isEmpty() || ring.isEmpty()) return 99.0
        inside.sort(); ring.sort()
        val around = ring[ring.size / 2]
        return maxOf(ratio(inside[(inside.size * 0.98).toInt().coerceAtMost(inside.lastIndex)], around), ratio(inside[(inside.size * 0.02).toInt()], around))
    }

    private fun fits(v: KeyGridView, tag: String, problems: MutableList<String>, stats: IntArray) {
        val keys = v.keysForTest()
        val view = RectF(0f, 0f, v.width.toFloat(), v.height.toFloat())
        for ((k, r) in keys) if (r.left < -0.5f || r.top < -0.5f || r.right > view.right + 0.5f || r.bottom > view.bottom + 0.5f) problems += "$tag: $k outside the view at $r"
        for (i in keys.indices) for (j in i + 1 until keys.size) {
            val a = keys[i].second; val b = keys[j].second
            if (RectF.intersects(RectF(a).apply { inset(0.5f, 0.5f) }, RectF(b).apply { inset(0.5f, 0.5f) })) problems += "$tag: ${keys[i].first} overlaps ${keys[j].first}"
        }
        val keyboard = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val log = mutableListOf<Pair<String, RectF>>(); v.drawLog = log; v.draw(Canvas(keyboard)); v.drawLog = null
        val labels = log.filter { it.first.startsWith("label:") || it.first.startsWith("clip:") }
        for ((what, r) in labels) {
            stats[0]++
            val key = keys.firstOrNull { (_, kr) -> kr.contains(r.centerX(), r.centerY()) }?.second
            if (key == null) { problems += "$tag: \"$what\" is on no key at $r"; continue }
            if (r.left < key.left - 0.5f || r.right > key.right + 0.5f || r.top < key.top - 0.5f || r.bottom > key.bottom + 0.5f) problems += "$tag: \"$what\" $r runs outside its key $key"
            if (what.startsWith("label:")) {
                val c = legibility(keyboard, r)
                if (c < 4.5) problems += "$tag: \"$what\" reads at ${"%.2f".format(c)} : 1"
            }
        }
        for (i in labels.indices) for (j in i + 1 until labels.size) if (RectF.intersects(labels[i].second, labels[j].second)) problems += "$tag: \"${labels[i].first}\" touches \"${labels[j].first}\""
        // a badge never sits on a label
        for ((what, r) in log.filter { it.first == "badge" }) for ((l, lr) in labels) if (RectF.intersects(r, lr)) problems += "$tag: a badge touches \"$l\""
        keyboard.recycle()
    }

    protected fun fit(tv: Boolean = false, sticks: Boolean = false) {
        val problems = mutableListOf<String>(); val stats = IntArray(1); var views = 0
        class Case(val s: KeyboardSettings, val field: FieldKind, val tag: String, val variant: Layouts.LeanWeb)
        val cases = mutableListOf<Case>()
        for (variant in variants) {
            // the usual run: every box, three languages (10, 11 and 12 columns), both layouts, Split, the smallest and largest size, Xbox badges
            for (field in fields) if (runs(variant, field)) for (lang in listOf(Language.ENGLISH, Language.GERMAN, Language.RUSSIAN)) for (layout in KeyLayout.values())
                for (split in listOf(false, true)) for (level in listOf(0, 2))
                    cases += Case(settings(split, level, layout, lang, level == 2, true, sticks = sticks), field, "$variant/$field/${lang.name}/$layout/${if (split) "split" else "whole"}/size$level", variant)
            // badges in the other two styles
            for (style in listOf(ButtonStyle.PLAYSTATION, ButtonStyle.SWITCH)) for (field in fields) if (runs(variant, field)) for (split in listOf(false, true))
                cases += Case(settings(split, 0, KeyLayout.GRID, Language.ENGLISH, false, true, style, sticks), field, "$variant/$field/$style/${if (split) "split" else "whole"}", variant)
        }
        val noEndingKey = sortedSetOf<String>()
        for (c in cases) withVariant(c.variant) {
            val v = make(c.s, c.field, tv); views++
            // "keys in the row": where the screen and size leave ".com" no key it can be read on, the full stop holds the endings instead
            if (c.variant == Layouts.LeanWeb.KEYS_IN_ROW && (c.field == FieldKind.URL || c.field == FieldKind.EMAIL) && v.keysForTest().none { it.first == "CHAR:.com" })
                noEndingKey += "${c.s.language1.name}/${c.s.layout}/size${c.s.sizeLevel}"
            for (page in pages(c.field)) {
                if (page != "pad") goTo(v, page)
                fits(v, "${c.tag}/$page", problems, stats)
            }
        }
        println("LeanKeySizeTest FIT: $views boxes, ${stats[0]} labels checked; ${problems.size} problems; web boxes with no .com key (full stop holds the endings): ${noEndingKey.ifEmpty { listOf("none") }}")
        problems.take(25).forEach { println("PROBLEM $it") }
        assertTrue("${problems.size} problems:\n" + problems.take(25).joinToString("\n"), problems.isEmpty())
    }

    // ---- the screens ---------------------------------------------------------------------------------------------
    // Odin 2 Portal as it really reports itself, and as designed; a vertical handheld (without and with sticks), a small 4:3
    // handheld, a near-square one, a phone on its side and upright, and a TV with a controller.


}

/** Two classes, so they run side by side. */
class LeanKeySizeTest : LeanKeyScreens() {
    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi") fun sizeOdinReal() = size()
    @Test @Config(sdk = [34], qualifiers = "w827dp-h412dp-land-xhdpi") fun sizeOdinIdeal() = size()
    @Test @Config(sdk = [34], qualifiers = "w480dp-h640dp-port-xhdpi") fun sizeVerticalNoSticks() = size()
    @Test @Config(sdk = [34], qualifiers = "w480dp-h640dp-port-xhdpi") fun sizeVerticalSticks() = size(sticks = true)
    @Test @Config(sdk = [34], qualifiers = "w480dp-h312dp-land-xhdpi") fun sizeSmall43() = size()
    @Test @Config(sdk = [34], qualifiers = "w620dp-h540dp-land-xhdpi") fun sizeNearSquare() = size()
    @Test @Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi") fun sizePhoneSideways() = size()
    @Test @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi") fun sizePhoneUpright() = size()
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun sizeTv() = size(tv = true)
}
class LeanKeyFitTest : LeanKeyScreens() {
    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi") fun fitOdinReal() = fit()
    @Test @Config(sdk = [34], qualifiers = "w827dp-h412dp-land-xhdpi") fun fitOdinIdeal() = fit()
    @Test @Config(sdk = [34], qualifiers = "w480dp-h640dp-port-xhdpi") fun fitVerticalNoSticks() = fit()
    @Test @Config(sdk = [34], qualifiers = "w480dp-h640dp-port-xhdpi") fun fitVerticalSticks() = fit(sticks = true)
    @Test @Config(sdk = [34], qualifiers = "w480dp-h312dp-land-xhdpi") fun fitSmall43() = fit()
    @Test @Config(sdk = [34], qualifiers = "w620dp-h540dp-land-xhdpi") fun fitNearSquare() = fit()
    @Test @Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi") fun fitPhoneSideways() = fit()
    @Test @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi") fun fitPhoneUpright() = fit()
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun fitTv() = fit(tv = true)
}
