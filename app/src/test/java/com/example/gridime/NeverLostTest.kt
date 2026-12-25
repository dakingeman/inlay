package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.View
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * U25, "never lost": what the keyboard itself says about two sticks and the way back, on every screen shape. The button on each
 * highlight never touches its letter, the first-time row fits its half, and the way back is written where it covers no key.
 * (What a press does with it is in TwoStickTest.) With -DneverLostOut it also saves the pictures.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class NeverLostTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val out = File(System.getenv("NEVER_LOST_OUT") ?: "none")
    @Before fun pad() { ButtonRoles.setForCheck(false); JobHints.resetForCheck() }
    @After fun reset() = pad()

    private val two = KeyboardSettings(split = true, twoStick = true, autoCaps = false)
    private fun keyboard(s: KeyboardSettings, teach: Boolean = false, held: Boolean = false, next: WayToType? = null): KeyGridView {
        val m = context.resources.displayMetrics
        return KeyGridView(context).apply {
            followsRemap = true; teachHalves = teach; nextWay = { next }; applySettings(s); systemBottom = (24 * m.density).toInt()
            measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            layout(0, 0, measuredWidth, measuredHeight)
            if (held) { setHeldShift(true); org.robolectric.shadows.ShadowLooper.idleMainLooper(600, java.util.concurrent.TimeUnit.MILLISECONDS) }
        }
    }
    private fun drawn(v: KeyGridView, name: String? = null): List<Pair<String, RectF>> {
        val log = mutableListOf<Pair<String, RectF>>(); v.drawLog = log
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); v.drawLog = null
        if (name != null && out.exists()) File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return log
    }

    private fun check() {
        val shape = "${context.resources.configuration.screenWidthDp}x${context.resources.configuration.screenHeightDp}"
        val first = keyboard(two)
        if (!first.twoStickOn) return            // an upright or small screen has no halves
        for (style in listOf(ButtonStyle.XBOX, ButtonStyle.PLAYSTATION, ButtonStyle.SWITCH)) for (preset in TwoStickPreset.values()) for (size in 0..2)
            for (language in listOf(Language.ENGLISH, Language.GERMAN, Language.UKRAINIAN)) for (lean in listOf(false, true)) {
            val s = two.copy(buttonStyle = style, twoStickPreset = preset, sizeLevel = size, language1 = language, leanKeys = lean)
            val at = "$shape $style $preset size $size $language lean $lean"
            val v = keyboard(s, teach = true, next = WayToType.NORMAL)
            if (!v.twoStickOn) continue
            // every key a highlight can be on: its button stays clear of what the key says
            for ((_, key, box) in v.keyBoxesForCheck().distinctBy { it.second.label + it.second.type }) {
                if (key.type != KeyType.CHAR) continue
                v.focusLabelNow(key.label)
                val log = drawn(v); val badge = log.filter { it.first == "badge" && RectF.intersects(it.second, box) }
                val letter = log.first { it.first.startsWith("label:") && box.contains(it.second.centerX(), it.second.centerY()) }.second
                assertTrue("$at ${key.label}: letter inside its key", letter.left >= box.left && letter.right <= box.right)
                badge.forEach { assertTrue("$at ${key.label}: badge on the letter", !RectF.intersects(it.second, letter)); assertTrue("$at ${key.label}: badge inside its key", box.contains(it.second)) }
                if (size == 0 && style == ButtonStyle.XBOX && shape.startsWith("835")) assertEquals("$at ${key.label}: the highlight says its button", 1, badge.size)
            }
            val panels = v.splitPanelsForCheck()
            assertEquals("$at: the first-time row shows", 1f, v.teachingForCheck(), 0f)
            v.teachWidthsForCheck().forEachIndexed { i, w -> assertTrue("$at: the row fits its half", w <= panels[i].width()) }
            drawn(v).firstOrNull { it.first == "waynote" }?.second?.let { n -> panels.forEach { assertTrue("$at: the note covers a key", !RectF.intersects(it, n)) } }
                ?: assertTrue("$at: the way back is in the row instead", v.tipWordsForCheck().first.last() == "Back to Normal")
        }
    }
    @Test fun odin() = check()
    @Test @Config(qualifiers = "w827dp-h412dp-land-xhdpi") fun wide() = check()
    @Test @Config(qualifiers = "w620dp-h540dp-land-xhdpi") fun nearlySquare() = check()
    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun phone() = check()
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun big() = check()

    @Test fun threeTipsAndTheNextWay() {
        fun words(s: KeyboardSettings, next: WayToType?) = keyboard(s, held = true, next = next).tipWordsForCheck().let { it.first to (it.second != null) }
        val one = KeyboardSettings(); val both = one.copy(language2 = Language.GERMAN)
        assertEquals(listOf("Jump word", "Undo", "Split") to false, words(one, WayToType.SPLIT))
        assertEquals(listOf("Jump word", "Undo", "Language", "Split") to false, words(both, WayToType.SPLIT))
        assertEquals("only one way here", listOf("Jump word", "Undo") to false, words(one, null))
        assertEquals("written between the halves", listOf("Jump word", "Undo") to true, words(two, WayToType.NORMAL))
    }

    /** The language on the space bar: nothing with one language, a short code with more, and after a switch the name for a moment. */
    private fun space() {
        val shape = "${context.resources.configuration.screenWidthDp}"
        for (language in Language.values()) for (split in listOf(false, true)) for (size in 0..2) for (middle in listOf(false, true)) {
            val s = KeyboardSettings(split = split, sizeLevel = size, language1 = language, autoCaps = false, spaceCodeMiddle = middle)
            val at = "$shape $language split $split size $size middle $middle"
            fun bars(v: KeyGridView) = v.keyBoxesForCheck().filter { it.second.type == KeyType.SPACE }.map { it.third }.let { bars -> val log = drawn(v)
                bars.map { b -> log.filter { b.contains(it.second.centerX(), it.second.centerY()) && it.first != "pill" } } }
            for (bar in bars(keyboard(s))) assertEquals("$at: one language, only the line", listOf("spaceline"), bar.map { it.first }.filter { it != "badge" })
            val v = keyboard(s.copy(language2 = if (language == Language.ENGLISH) Language.GERMAN else Language.ENGLISH))
            for (bar in bars(v)) {
                val code = bar.first { it.first.startsWith("label:") }; assertEquals(at, "label:${language.short}", code.first)
                if (middle) assertTrue("$at: instead of the line", bar.none { it.first == "spaceline" })
                bar.filter { it !== code }.forEach { assertTrue("$at: ${it.first} on the code", !RectF.intersects(it.second, code.second)) }
            }
            for (bar in bars(keyboard(s.copy(language2 = Language.GERMAN, showLanguageLabel = false)))) assertEquals("$at: turned off", listOf("spaceline"), bar.map { it.first }.filter { it != "badge" })
            v.flashLanguage(); for (bar in bars(v)) assertTrue("$at: the name, just after a switch", bar.any { it.first == "label:${language.label}" || it.first == "label:${language.short}" } && bar.none { it.first == "spaceline" })
        }
        assertEquals("UA", Language.UKRAINIAN.short)
    }
    @Test fun spaceOnTheOdin() = space()
    @Test @Config(qualifiers = "w480dp-h312dp-land-xhdpi") fun spaceOnASmallScreen() = space()
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun spaceUpright() = space()

    @Test fun pictures() {
        org.junit.Assume.assumeTrue(out.exists())
        for ((n, s) in listOf("bumpers" to two, "triggers" to two.copy(twoStickPreset = TwoStickPreset.TRIGGERS), "fewer keys" to two.copy(leanKeys = true))) {
            drawn(keyboard(s), "two sticks $n"); drawn(keyboard(s, teach = true, next = WayToType.NORMAL), "two sticks $n, first time")
            drawn(keyboard(s, held = true, next = WayToType.NORMAL), "two sticks $n, RT held")
        }
        val de = KeyboardSettings(language1 = Language.GERMAN, language2 = Language.ENGLISH, autoCaps = false)
        drawn(keyboard(de), "normal two languages"); drawn(keyboard(de, held = true, next = WayToType.SPLIT), "normal RT held")
        drawn(keyboard(de.copy(split = true)), "split two languages"); drawn(keyboard(de.copy(split = true), held = true, next = WayToType.TWO_STICKS), "split RT held")
        drawn(keyboard(KeyboardSettings(autoCaps = false)), "normal one language")
        drawn(keyboard(de.copy(spaceCodeMiddle = true)), "normal two languages, middle"); drawn(keyboard(de.copy(split = true, language1 = Language.values().first { it.short.startsWith("SV") })), "split swedish")
        val w = (700 * context.resources.displayMetrics.density).toInt()
        val sheet = Bitmap.createBitmap(w, w, Bitmap.Config.ARGB_8888); var y = 0f
        for ((way, lean, usable) in listOf(Triple(WayToType.NORMAL, false, 3), Triple(WayToType.TWO_STICKS, true, 3), Triple(WayToType.NORMAL, false, 1))) {
            val row = WayCardsRow(context, null, way, WayToType.values().take(usable), lean, null) {}
            row.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED); row.layout(0, 0, w, row.measuredHeight)
            Canvas(sheet).apply { translate(0f, y) }.let { row.draw(it) }; y += row.height
        }
        File(out, "cards.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
