package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
import kotlin.math.sqrt

/**
 * The signs of Settings (DESIGN_GUIDE.md, section 6): every row on a tab has its own, no two on one tab share one, pages one
 * step deeper have none (but the ones behind Help), and the tabs carry theirs only where all six still fit. (IconSheetTest checks each one's box and centre.)
 * SIGN_OUT=folder saves a picture of every tab, on every screen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingSignsTest {
    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = PictureChoice.HANDHELD, buttonsRowNew = false)
    private fun tone(name: String) = Palette.tones.indexOfFirst { it.name == name }.also { check(it >= 0) { name } }
    private val setups = mapOf(
        "plain" to base, "two sticks" to base.copy(split = true, twoStick = true), "split" to base.copy(split = true), "tv mode" to base.copy(tvMode = TvMode.ON),
        "two languages" to base.copy(language1 = Language.GERMAN, language2 = Language.ENGLISH), "clear" to base.copy(toneIndex = tone("Clear")),
        "retro found" to base.copy(retroUnlocked = true), "retro on" to base.copy(retroUnlocked = true, toneIndex = Palette.RETRO_BASE, themeHighlight = true),
        "remote" to base.copy(picture = PictureChoice.REMOTE), "upright, no sticks" to base.copy(picture = PictureChoice.VERTICAL, verticalSticks = false),
        "fewer keys" to base.copy(leanKeys = true), "own colour" to base.copy(accentIndex = -1))

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    @After fun reset() { JobHints.resetForCheck() }
    private fun open(s: KeyboardSettings): SettingsActivity {
        s.save(RuntimeEnvironment.getApplication()); return Robolectric.buildActivity(SettingsActivity::class.java).setup().get().also { idle(600) }
    }
    private fun field(a: SettingsActivity, n: String) = SettingsActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(a)
    @Suppress("UNCHECKED_CAST") private fun rows(a: SettingsActivity) = field(a, "focusableRows") as List<SettingRow>
    private fun plain(r: SettingRow) = r is GuideRow || r is InfoRow || r is SetupRow || r.rowTitle.startsWith("Test build")
    private fun shot(a: SettingsActivity, name: String) {
        val dir = System.getenv("SIGN_OUT") ?: return
        val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b)); File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; b.recycle()
    }

    private fun check(shape: String, tabsSigned: Boolean) {
        val bad = mutableListOf<String>()
        for ((kind, s) in setups) {
            val a = open(s); val tabs = field(a, "tabs") as TabBar
            for (p in 0 until 6) {
                a.tabsForCheck(p); idle(if (System.getenv("SIGN_OUT") != null) 700 else 100)
                val on = rows(a).filterNot(::plain)
                on.filter { it.sign == null && it.appIcon == null }.forEach { bad += "$kind, tab $p: \"${it.rowTitle}\" has no sign" }
                on.filter { it.sign != null }.groupBy { it.sign }.values.filter { it.size > 1 }.forEach { bad += "$kind, tab $p: ${it.map { r -> r.rowTitle }} share a sign" }
                if (kind == "plain" || kind == "remote" && p == 1 || kind == "clear" && p == 2 || kind == "retro on" && p == 2 || kind == "two sticks" && p == 0) shot(a, "$shape-$kind-$p")
                if (kind == "plain") for (d in a.doorsForCheck(p)) { a.tabsForCheck(p, d); idle(100); if (System.getenv("SIGN_OUT") != null) idle(700); val deep = rows(a)
                    // Help's own pages keep their signs (their rows only open things); every other page one step deeper has none
                    if (p == 5) { shot(a, "$shape-help-${d.filter { it.isLetter() }}"); deep.filterNot(::plain).filter { it.sign == null && it.appIcon == null }.forEach { bad += "$d: \"${it.rowTitle}\" has no sign" } }
                    else deep.filter { it.sign != null }.forEach { bad += "$d: \"${it.rowTitle}\" is one step deeper, it needs no sign" } }
            }
            places(tabs)          // draws the tabs, which is when they decide
            if (kind == "plain" && tabs.signed != tabsSigned) bad += "the tabs' signs: ${tabs.signed}, expected $tabsSigned"
            a.finish(); idle(100)
        }
        assertTrue("$shape\n" + bad.distinct().joinToString("\n"), bad.isEmpty())
    }
    /** What the Odin 2 Portal itself says it is (26 Dec 2026): 2 dp narrower than the size the other checks use, and the tabs lost their signs there. */
    @Test @Config(sdk = [34], qualifiers = "w833dp-h421dp-land-369dpi") fun odinItself() = check("odin itself", true)
    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi") fun odin() = check("odin", true)
    @Test @Config(sdk = [34], qualifiers = "w360dp-h640dp-port-xhdpi") fun phone() = check("phone", false)
    @Test @Config(sdk = [34], qualifiers = "w480dp-h312dp-land-xhdpi") fun small() = check("small", false)
    @Test @Config(sdk = [34], qualifiers = "w620dp-h540dp-land-xhdpi") fun square() = check("square", false)
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi") fun tv() = check("tv", true)
    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi") fun largeText() { RuntimeEnvironment.setFontScale(1.3f); check("large text", false) }

    /** New-sparks on the tabs: a spark takes its tab's sign's place, so the signs stay and no tab moves, while it grows in or once it's gone. */
    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi") fun aSparkBesideASign() {
        val a = open(base); val tabs = field(a, "tabs") as TabBar
        for (m in listOf(setOf(2), setOf(2, 4), setOf(1, 2, 4))) {
            tabs.marks = emptySet(); idle(50); shot(a, "spark-none"); val before = places(tabs)
            tabs.marks = m; tabs.growing = m
            for (g in listOf(0f, .15f, .4f, 1f)) { tabs.markAlpha = 1f; tabs.signAlpha = g; idle(50); shot(a, "spark-${m.size}-$g"); assertTrue("signs stay", tabs.signed); assertEquals("sparks on $m at $g", before, places(tabs)) }
        }
    }

    private fun places(t: TabBar): String { t.draw(Canvas(Bitmap.createBitmap(t.width, t.height, Bitmap.Config.ARGB_8888))); return TabBar::class.java.getDeclaredField("tabRects").apply { isAccessible = true }.get(t).toString() }

    /** Every match in Find shows the sign of its row, else of the page it's on. */
    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi") fun everyMatchInFindHasASign() {
        val a = open(base); val all = a.findIndex()
        assertEquals(emptyList<String>(), all.filter { it.sign == null }.map { it.title })
        fun sign(title: String) = all.first { it.title == title }.sign
        assertEquals(Sign.FONT, sign("Font")); assertEquals("behind a door: the door's", Sign.LANGUAGES, sign("Second language")); assertEquals(Sign.CONTROLLER, sign("Your controller")); assertEquals(Sign.BUTTON_LAYOUT, sign("Button layout"))
        val c = SettingsActivity::class.java
        c.getDeclaredMethod("openFind").apply { isAccessible = true }.invoke(a); idle(700); shot(a, "find-chips")
        for (q in listOf("", "size", "button")) {
            c.getDeclaredField("findQuery").apply { isAccessible = true }.set(a, q); c.getDeclaredMethod("findBrowse", Boolean::class.java).apply { isAccessible = true }.invoke(a, true); idle(700); shot(a, "find-$q")
        }
    }

    /** No two signs look alike: drawn at the size of a row and blurred to 24 by 24, any two share less than [ALIKE] of their ink. */
    @Test @Config(sdk = [34]) fun noTwoLookAlike() {
        val u = 3f; val cell = 96; val g = 24
        val ink = Sign.values().associateWith { sign ->
            val b = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888); sign.draw(Canvas(b), cell / 2f, cell / 2f, Design.SIGN_ROW * u, Icons.line(Paint(Paint.ANTI_ALIAS_FLAG), u, Color.WHITE))
            DoubleArray(g * g).also { o -> for (y in 0 until cell) for (x in 0 until cell) o[y / 4 * g + x / 4] += Color.alpha(b.getPixel(x, y)) / 4080.0; b.recycle() }
        }
        fun dot(a: DoubleArray, b: DoubleArray) = a.indices.sumOf { a[it] * b[it] }
        val pairs = Sign.values().flatMap { a -> Sign.values().filter { it > a }.map { b -> dot(ink.getValue(a), ink.getValue(b)).let { d -> Triple(d / sqrt(dot(ink.getValue(a), ink.getValue(a)) * dot(ink.getValue(b), ink.getValue(b))), a, b) } } }
            .sortedByDescending { it.first }
        pairs.take(6).forEach { println("ALIKE %.2f ${it.second} ${it.third}".format(it.first)) }
        assertTrue(pairs.first().toString(), pairs.first().first < ALIKE)
    }
    private companion object { const val ALIKE = 0.9 }
}
