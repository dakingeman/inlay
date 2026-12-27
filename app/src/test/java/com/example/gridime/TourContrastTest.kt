package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The light of Inlay for Windows is one for the whole app: a check that ended on the last page would hand it to the next one, under another clock. */
internal fun noWindowsLight() { WindowsLight.come(android.os.SystemClock.uptimeMillis()); WindowsLight.go(); org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(1000)); check(WindowsLight.day(android.os.SystemClock.uptimeMillis()) == null) }

/**
 * The tour and What's new, measured on their real backdrop (the brightest point the light has in its whole
 * round, anywhere on the page), with every preset colour and the colour sliders' extremes:
 * words at least 4.5:1, marks that carry meaning (dots, the cursor, the loop bar, the window's edge) at least 3:1.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TourContrastTest {
    @org.junit.Before fun inlaysOwnLight() { WindowsLight.come(0, now = true); noWindowsLight() }          // as if the check before this one had ended on the last page

    /** The seconds in the light's round when it is brightest somewhere on the page (the same for every highlight), and the one it holds. */
    private val moments: List<Double> by lazy { val l = InlayLight(Design.BRAND_ACCENT)
        fun top(t: Double) = (-8..8).maxOf { x -> (-5..5).maxOf { y -> l.at(x / 9f, y / 10f, t)[0] } }
        (0 until 96).map { it / 4.0 }.sortedByDescending(::top).take(2) + InlayLight.STILL }

    /** The brightest point the light ever has, anywhere on the page, behind words ([Calm]) or, [open], where there are none. */
    private fun brightest(accent: Int, open: Boolean): Int {
        val w = 960; val h = 540
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); var all = Color.BLACK
        for (t in moments) {
            val now = android.os.SystemClock.uptimeMillis(); org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(((t * 1000).toLong() - now).mod(24_000L)))
            Backdrop(accent).apply { setBounds(0, 0, w, h); wanders = true; if (open) calm = Calm(emptyList(), 0f, 0f) }.draw(Canvas(b))
            for (y in 0 until h step 2) for (x in 0 until w step 2) { val c = b.getPixel(x, y); if (Color.luminance(c) > Color.luminance(all)) all = c }
        }
        b.recycle()
        return all or 0xFF000000.toInt()
    }

    private fun accents(): List<Pair<String, Int>> = Palette.accents +
        (0 until 360 step 30).flatMap { hue -> listOf(0, 100).flatMap { s -> listOf(0, 100).map { br ->
            "custom hue $hue strength $s brightness $br" to Palette.customAccent(hue, s, br) } } }

    @Test fun everythingReadsOnTheBackdrop() {
        val problems = mutableListOf<String>()
        val worst = mutableMapOf<String, Double>()
        var where = ""
        fun check(what: String, fg: Int, bg: Int, min: Double) {
            val r = Contrast.ratio(fg, bg)
            worst[what] = minOf(worst[what] ?: 99.0, r)
            if (r < min) problems += "$where$what: ${"%.2f".format(r)} (needs $min)"
        }
        for ((name, accent) in accents()) { val top = if (InlayLight.VERSION == 1) brightest(accent, true) else Backdrop.peak(accent) /* version 1 has no band along the edges: its words are measured on its real pictures, as in lab 31 */; val all = top; val open = Backdrop.open(accent)
            if (InlayLight.VERSION > 1) assertTrue("$name: words are measured on the brightest there is behind them", Color.luminance(top) >= Color.luminance(brightest(accent, false)))
            assertTrue("$name: and out in the open", Color.luminance(open) >= Color.luminance(brightest(accent, true))); for (wn in listOf(false, true)) {
            where = (if (wn) "What's new" else "tour") + ", $name: "
            check("title, even out in the open", Design.TEXT_PRIMARY, open, 4.5)
            // the large buttons a page asks for stand on the open light: the plus is the page's grey, a button's ring is seen against its own black plate
            check("plus between large buttons, in the open", Design.LIGHT_TEXT_SECONDARY, open, 3.0)
            check("ring of a button that's down, on its plate", accent, Contrast.over(Contrast.withAlpha(accent, Design.STAGE_CUE_LIT), Contrast.over(BadgePainter.PLATE, open)), 3.0)
            check("body and row words", Design.LIGHT_TEXT_SECONDARY, top, 4.5)
            val label = TutorialActivity.labelColor(accent, wn)
            if (wn) check("NEW IN tag word on its tint", label, Contrast.over(Contrast.withAlpha(accent, Design.ALPHA_TINT_TAG), top), 4.5)
            else check("WELCOME TOUR label", label, top, 4.5)
            check("page dot not reached", Design.LIGHT_DOT_IDLE, all, 3.0)
            check("current page dot", accent, all, 3.0)
            check("control bar words", Design.LIGHT_TEXT_SECONDARY, all, 4.5)
            check("loop line on the window's edge", accent, Design.TRACK, 3.0)
            // The current row: its marker (a graphic, 3:1) and bright words; the other rows are the body grey above
            check("current-row marker", TutorialActivity.markerColor(accent, wn), top, 3.0)
            check("loop sign", Design.LIGHT_TEXT_SECONDARY, all, 3.0)
            // the window around the text box and keyboard: black, with one solid edge
            check("window edge on the backdrop", Design.TRACK, Color.BLACK, 1.3)
            check("a sentence that says well done", TutorialActivity.labelColor(accent, false), top, 4.5)
            check("a name that isn't lit, on its track", StageNames.quietInk(accent), Contrast.over(Contrast.withAlpha(StageNames.quietInk(accent), Design.STAGE_TRACK), top), 4.5)
            for (n in News.entries) check("the word ${n.word}", n.colour, top, 4.5)
        } }
        where = ""
        // The demo app inside the window: its text box, on the black window
        val box = SettingsStyle.surface
        check("text box words", Design.TEXT_PRIMARY, box, 4.5)
        check("text box placeholder", Design.TEXT_SECONDARY, box, 4.5)
        for ((name, accent) in accents()) {
            check("cursor", accent, box, 3.0)
            check("a lit device button's label (dark ink on your colour)", Design.INK_DARK, accent, 4.5)
            check("selected words", Design.TEXT_PRIMARY, Contrast.over(Contrast.withAlpha(accent, Design.ALPHA_TINT_GLOW), box), 4.5)
            check("sound pack tag", TutorialActivity.fieldTagColor(accent), Contrast.over(Contrast.withAlpha(accent, Design.ALPHA_TINT_TAG), box), 4.5)
            check("HOLD on its capsule", BadgePainter.holdWordColor(accent), Contrast.over(BadgePainter.PLATE, Color.BLACK), 4.5)
        }
        println("Tour contrast, lowest per check:")
        worst.toSortedMap().forEach { (k, v) -> println("  %-40s %.2f".format(k, v)) }
        assertTrue(problems.distinct().joinToString("\n"), problems.isEmpty())
    }
}
