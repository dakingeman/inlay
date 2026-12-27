package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Hold Enter to send (1.4): what it looks like, on every theme, way of typing and size. HOLD_OUT=folder saves the pictures. */
class HoldEnterLookTest : RealKeyboard() {
    private val START = KeyEvent.KEYCODE_BUTTON_START
    private val LINES = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
    private val CHAT = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION
    /** Every theme, the hidden ones too. */
    private val themes get() = Palette.tones.indices.toList() + Palette.retro.indices.map { Palette.RETRO_BASE + it }
    private fun chat(s: KeyboardSettings) = open(s, kind = LINES, ime = CHAT)
    private fun picture(behind: Int = Color.WHITE): Bitmap = Bitmap.createBitmap(grid.width, grid.height, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(behind); grid.draw(Canvas(b)) }
    private fun enterKey() = grid.keyBoxesForCheck().firstOrNull { it.second.type == KeyType.ENTER }?.third
    private fun lightEnter(on: Boolean) { fun f(t: Any, n: String): java.lang.reflect.Field { var c: Class<*>? = t.javaClass
            while (c != null) { runCatching { c!!.getDeclaredField(n) }.getOrNull()?.let { it.isAccessible = true; return it }; c = c.superclass }; error(n) }
        val at = f(grid, "at").get(grid); val keys = grid.keyBoxesForCheck(); val e = keys.first { it.second.type == KeyType.ENTER }
        f(at, "row").set(at, if (on) e.first else 1); f(at, "col").set(at, if (on) keys.filter { it.first == e.first }.indexOf(e) else 0); f(grid, "focusReady").set(grid, false) }

    /** The colours: the filled part stands out from the rest, and the icon keeps 3 : 1 on it (or what the key itself gave it). */
    @Test fun theFillShowsAndTheIconReads() {
        make(); val bad = mutableListOf<String>(); var lowShow = 99.0; var lowIcon = 99.0; var n = 0
        val accents = Palette.accents.indices.toList() + listOf(-1)
        for (tone in themes) for (own in listOf(false, true)) for (style in HighlightStyle.entries) for (accent in accents) for (lit in listOf(false, true)) {
            if (!lit && style != HighlightStyle.GLOW) continue                       // the style only shows on the highlighted key
            val s = base.copy(toneIndex = tone, accentIndex = accent, customHue = 60, highlightStyle = style, themeHighlight = own, themeStyle = false)
            grid.applySettings(s); val (bg, col, ink) = grid.enterColoursForCheck(lit); n++
            val c = EnterHold.fill(bg, col, ink); val filled = Contrast.over(c, bg)
            val shows = Contrast.ratio(filled, bg); val icon = Contrast.ratio(ink, filled)
            lowShow = minOf(lowShow, shows); lowIcon = minOf(lowIcon, icon)
            if (shows < 1.2 || icon < minOf(3.0, Contrast.ratio(ink, bg)) - 0.01) bad += "${Palette.toneAt(tone).name} $style accent $accent lit $lit: fill ${"%.2f".format(shows)}, icon ${"%.2f".format(icon)}"
        }
        println("Hold Enter: $n looks, fill lowest ${"%.2f".format(lowShow)}, icon lowest ${"%.2f".format(lowIcon)}")
        assertTrue("${bad.size}\n" + bad.take(40).joinToString("\n"), bad.isEmpty())
    }

    /** On the real keyboard: only the Enter key changes, the fill grows evenly inside it, and afterwards every pixel is back. */
    @Test fun onlyTheEnterKeyChangesAndItAllComesBack() {
        make(); val bad = mutableListOf<String>()
        val looks = buildList {
            for (t in themes) add("theme ${Palette.toneAt(t).name}" to base.copy(toneIndex = t))
            for (h in HighlightStyle.entries) for (k in KeyShape.entries) add("$h $k" to base.copy(highlightStyle = h, keyShape = k))
            for (z in 0..2) for (l in KeyLayout.entries) add("size $z $l" to base.copy(sizeLevel = z, layout = l, numberRow = true))
            add("split" to base.copy(split = true)); add("two sticks" to base.copy(split = true, twoStick = true)); add("tv" to base.copy(tvMode = TvMode.ON))
            for (l in Language.entries) add("$l" to base.copy(language1 = l))
        }
        for ((name, s) in looks) for (lit in listOf(false, true)) {
            val at = "$name, highlight ${if (lit) "on" else "off"} Enter"
            chat(s.copy(wordSuggestions = false)); lightEnter(lit); idle(400); picture().recycle(); idle(600)
            val before = picture(); val key = enterKey() ?: continue
            val pressed = android.os.SystemClock.uptimeMillis(); down(START); idle(100); val tapOnly = drawn().any { it.first == "enterfill" }; if (tapOnly) bad += "$at: a tap already shows"
            var last = 0f; var now: Bitmap? = null; val rates = mutableListOf<Float>()
            for (step in 1..36) { idle(16); drawn().filter { it.first == "enterfill" }.let { f -> if (f.size > 1) bad += "$at: ${f.size} fills"
                f.firstOrNull()?.second?.let { r -> if (r.width() < last) bad += "$at: shrinks"; last = r.width()
                    // even: as wide as the clock says, so full is exactly the moment it sends
                    val t = (android.os.SystemClock.uptimeMillis() - pressed - 200) / 500f; if (t in 0.1f..1f) rates += r.width() / t; if (t > 0.68f && now == null) now = picture()
                    val room = RectF(key).apply { inset(-3f, -3f) }; if (!room.contains(r)) bad += "$at: fill $r leaves the key $key" } } }
            if (rates.size < 3 || rates.max() - rates.min() > 6f) bad += "$at: uneven ${rates.map { it.toInt() }}"
            now!!; var outside = 0; val near = RectF(key).apply { inset(-6f, -6f) }
            val a = IntArray(now.width * now.height); val b = a.copyOf()
            before.getPixels(a, 0, now.width, 0, 0, now.width, now.height); now.getPixels(b, 0, now.width, 0, 0, now.width, now.height)
            var inside = 0
            for (i in a.indices) if (a[i] != b[i]) { if (near.contains((i % now.width).toFloat(), (i / now.width).toFloat())) inside++ else outside++ }
            if (outside > 0) bad += "$at: $outside pixels changed elsewhere"; if (inside < 200) bad += "$at: only $inside pixels changed"
            if (lit == (name.startsWith("theme"))) System.getenv("HOLD_OUT")?.let { d -> File(d).mkdirs(); Bitmap.createBitmap(now, 0, (key.top - 60).toInt().coerceAtLeast(0), now.width, (key.height() + 90).toInt().coerceAtMost(now.height - (key.top - 60).toInt().coerceAtLeast(0)))
                .compress(Bitmap.CompressFormat.PNG, 100, File(d, "$at.png".replace(Regex("[ ,/]+"), "_")).outputStream()) }
            idle(200); up(START); idle(1500)
            val after = picture(); if (!after.sameAs(before)) bad += "$at: not back to what it was"
            // let go early: nothing left either
            down(START); idle(450); up(START); idle(1500); if (!picture().sameAs(before)) bad += "$at: let go early, not back"
            listOf(before, now, after).forEach { it.recycle() }
        }
        println("${looks.size * 2} looks")
        assertTrue("${bad.size}\n" + bad.take(40).joinToString("\n"), bad.isEmpty())
    }

    /** The icon's change, by the clock both the key and the pill draw from. */
    @Test fun theIconChangesOnce() {
        make(); chat(base); val hold = grid.enterHold!!
        down(START); assertNull(hold.mark()); idle(199); assertNull(hold.mark()); idle(2)
        val seen = (0..490 step 10).map { idle(10); hold.mark()!! }
        assertTrue(seen.zipWithNext().all { (a, b) -> b.fill >= a.fill && b.line <= a.line && b.send >= a.send })
        assertTrue("never both at once", seen.none { it.line > 0.01f && it.send > 0.01f }); assertEquals(1f, seen.last().send, 0.01f)
        idle(200); assertEquals("sent: full for a moment", 1f, hold.mark()!!.strength, 0.01f)
        repeat(20) { idle(10); hold.mark()?.let { m -> assertFalse("on the way back neither", m.line > 0.01f && m.send > 0.01f) } }; idle(600); assertNull("then as always", hold.mark()); assertEquals(-1L, hold.nextIn())
    }

    /** No Enter key on the page (Fewer keys): the pill, and never both. */
    @Test fun thePillWhereThereIsNoEnterKey() {
        make(); fun pill(): WayPillWindow? = GridKeyboardService::class.java.getDeclaredField("wayPill").let { it.isAccessible = true; it.get(service) as WayPillWindow? }
        chat(base.copy(leanKeys = true)); assertFalse(grid.hasEnterKey)
        down(START); idle(125); assertNull("a tap shows nothing", pill()?.nameForCheck()); idle(30); assertEquals("Send", pill()?.nameForCheck()); assertTrue(drawn().none { it.first == "enterfill" }); idle(700); up(START); idle(900)
        chat(base); assertTrue(grid.hasEnterKey); val was = pill(); down(START); idle(300); assertTrue(drawn().any { it.first == "enterfill" }); assertSame("no pill with the key", was, pill()); up(START); idle(500)
    }

    /** The pill, frame by frame (1.4, U33: "a little bit choppy and flickers"): it comes once, fills evenly, goes once, and a relaxed tap shows nothing. */
    @Test fun thePillNeverFlickers() {
        make(); fun f(t: Any, n: String): Any? = t.javaClass.getDeclaredField(n).let { it.isAccessible = true; it.get(t) }
        chat(base.copy(leanKeys = true))
        fun run(held: Long): List<Pair<Float, Float>> { val seen = mutableListOf<Pair<Float, Float>>(); val t0 = android.os.SystemClock.uptimeMillis(); down(START); var up = false
            while (android.os.SystemClock.uptimeMillis() - t0 < 1700) { idle(4); if (!up && android.os.SystemClock.uptimeMillis() - t0 >= held) { up(START); up = true }
                val w = f(service, "wayPill"); val open = w != null && (f(w, "popup") as android.widget.PopupWindow).isShowing; val p = w?.let { f(it, "pill") as WayPill }
                seen += if (open) p!!.alpha to (p.mark?.fill ?: 0f) else 0f to 0f }
            return seen }
        for (held in listOf(1500L, 1200L, 720L, 650L, 400L, 260L, 210L)) { val s = run(held); val a = s.map { it.first }; val top = a.indices.maxBy { a[it] }
            assertTrue("$held ms: comes in once", a.take(top + 1).zipWithNext().all { (x, y) -> y >= x }); assertTrue("$held ms: goes once, and stays gone", a.drop(top).zipWithNext().all { (x, y) -> y <= x + 0.001f })
            assertTrue("$held ms: no jump", a.zipWithNext().all { (x, y) -> kotlin.math.abs(x - y) < 0.3f }); assertEquals("$held ms: gone", 0f, a.last(), 0f)
            val fill = s.filter { it.first > 0f }.map { it.second }; val high = fill.indices.maxBy { fill[it] }; assertTrue("$held ms: the fill never goes back on its way", fill.take(high + 1).zipWithNext().all { (x, y) -> y >= x }); assertTrue("$held ms: let go early it runs back once", fill.drop(high).zipWithNext().all { (x, y) -> y <= x })
            assertTrue("$held ms: the fill is even", fill.zipWithNext().all { (x, y) -> y - x < 0.08f && x - y < 0.18f }); assertEquals("$held ms: full only when sent", held > 700, fill.last() == 1f); if (held in 261..699) assertTrue("$held ms: all the way back", fill.last() < .1f) }
        for (held in listOf(40L, 100L, 160L)) assertEquals("a $held ms tap", 0f, run(held).maxOf { it.first }, 0f)
    }
}
