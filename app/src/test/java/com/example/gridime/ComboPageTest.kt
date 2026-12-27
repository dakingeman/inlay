package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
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

/**
 * Settings, Buttons, Combinations, measured on every screen shape, device and text size (Emre, 27 Dec 2026: "readable and
 * scales perfectly for all the other kind of screen formats"): names whole, buttons inside their row and clear of the name,
 * the example big enough to read, on the screen, and clear of the picture. With a folder build/combo-shots it saves pictures.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ComboPageTest {
    private val out = File("build/combo-shots")
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    @Suppress("UNCHECKED_CAST") private fun <T> SettingsActivity.part(n: String) = SettingsActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(this) as T
    private fun all(v: View): List<View> = listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { all(g.getChildAt(it)) } } ?: emptyList())
    private fun box(v: View) = IntArray(2).also { v.getLocationInWindow(it) }.let { android.graphics.Rect(it[0], it[1], it[0] + v.width, it[1] + v.height) }
    @After fun reset() { RuntimeEnvironment.setFontScale(1f); ButtonRoles.setForCheck(false); JobHints.resetForCheck() }

    private class Shape(val name: String, val q: String, val picture: PictureChoice)
    private val shapes = listOf(
        Shape("odin", "w835dp-h469dp-land-368dpi", PictureChoice.HANDHELD), Shape("handheld", "w827dp-h412dp-land-xhdpi", PictureChoice.HANDHELD),
        Shape("small-wide", "w640dp-h360dp-land-xhdpi", PictureChoice.CONTROLLER), Shape("four-three", "w640dp-h432dp-land-xhdpi", PictureChoice.VERTICAL),
        Shape("four-three-small", "w480dp-h312dp-land-xhdpi", PictureChoice.VERTICAL), Shape("pocket", "w472dp-h363dp-land-420dpi", PictureChoice.VERTICAL),
        Shape("near-square", "w620dp-h540dp-land-xhdpi", PictureChoice.TWO_SCREENS), Shape("square", "w480dp-h432dp-land-hdpi", PictureChoice.VERTICAL),
        Shape("phone", "w360dp-h740dp-port-xhdpi", PictureChoice.CONTROLLER), Shape("phone-sideways", "w740dp-h360dp-land-xhdpi", PictureChoice.CONTROLLER),
        Shape("tv", "w960dp-h540dp-land-television-xhdpi", PictureChoice.CONTROLLER), Shape("two-screens", "w827dp-h465dp-land-xhdpi", PictureChoice.TWO_SCREENS))

    private fun check(font: Float, style: ButtonStyle, two: Boolean = false, language: Language = Language.ENGLISH, moved: Boolean = false) { val wrong = mutableListOf<String>()
        for (s in shapes) { RuntimeEnvironment.setQualifiers("+${s.q}"); RuntimeEnvironment.setFontScale(font)
            KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = s.picture, verticalSticks = true, buttonStyle = style, language1 = language, language2 = Language.GERMAN,
                doubleSpacePeriod = true, holdAccents = true, undoCombo = true, rightStick = true, split = two, twoStick = two)
                .let { if (moved) it.withJobMap(JobMap.DEFAULT.with(Job.SHIFT, android.view.KeyEvent.KEYCODE_BUTTON_THUMBL).with(Job.DELETE, android.view.KeyEvent.KEYCODE_BUTTON_L1), null) else it }.save(RuntimeEnvironment.getApplication())
            val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(600); val dp = a.resources.displayMetrics.density
            a.tabsForCheck(1, SettingsActivity.COMBINATIONS); idle(600); val name = "${s.name} $font $style${if (two) " two" else ""}${if (moved) " moved" else ""} $language"
            val rows = a.part<List<View>>("focusableRows").filterIsInstance<ComboRow>(); assertTrue("$name: ${rows.size} rows", rows.size >= 12); val places = HashSet<Int>()
            fun shot(n: String) { if (!out.exists()) return; val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(out, "${name.replace(' ', '-')}-$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; b.recycle() }
            rows.forEachIndexed { i, r -> r.requestFocusFromTouch(); idle(350); val t = "$name, ${r.rowTitle}"
                val words = all(r).filterIsInstance<TextView>().filter { it.isShown }; val badges = all(r).filterIsInstance<BadgeLineView>().single { it.isShown }; val row = box(r); val b = box(badges)
                for (w in words) { val wb = box(w); val l = w.layout; if (l == null || (0 until l.lineCount).any { l.getEllipsisCount(it) > 0 } || l.height > w.height + 1) wrong += "$t: \"${w.text}\" is cut"
                    if (android.graphics.Rect.intersects(wb, b)) wrong += "$t: the buttons are on \"${w.text}\""; if (!row.contains(wb)) wrong += "$t: \"${w.text}\" leaves its row" }
                if (words.first().layout.lineCount > 1 && font <= 1f) wrong += "$t: the name takes ${words.first().layout.lineCount} lines"
                if (!row.contains(b) || !badges.fits) wrong += "$t: the buttons are cut"
                val lines = a.part<View>("jobLines"); val example = all(lines).filterIsInstance<ExampleView>().firstOrNull()?.takeIf { it.isShown }
                if (example == null) { if (words.size < 2 || !words.last().text.contains(r.combo.line)) wrong += "$t: no example anywhere" }
                else { example.draw(Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888))); val e = box(example); val picture = a.part<DevicePictureView>("guidePicture"); val p = box(picture); val d = picture.drawnRect()!!.let { f -> val ink = picture.inkShare(); android.graphics.RectF(f.left, f.top + ink.top * f.height(), f.right, f.top + ink.bottom * f.height()) }; places += p.top + d.top.toInt()
                    if (example.sizeForCheck < Design.TYPE_ROW * dp) wrong += "$t: the example is only ${example.sizeForCheck / dp} dp"
                    if (e.top < p.top + d.bottom + 6 * dp) wrong += "$t: the example is on the picture (${(e.top - p.top - d.bottom) / dp} dp, drawn ${d.toShortString()} in ${p.toShortString()})"
                    val end = all(lines).maxOf { box(it).bottom }; val bar = box(a.part<View>("controlBar")).top; if (end > bar - 4 * dp) wrong += "$t: ends ${(end - bar) / dp} dp past the bar below"
                    all(lines).filterIsInstance<BadgeLineView>().forEach { if (it.height < it.measuredHeight) wrong += "$t: its line is cut" } }
                if (i == 3 || r.rowTitle.startsWith("Switch") || r.rowTitle.endsWith("stick")) shot("$i") }
            if (places.size > 1) wrong += "$name: the picture moves between rows $places"
            a.finish(); idle(50) }
        assertEquals("", wrong.joinToString("\n")) }

    /** What the example promises is what a real text box does with the keyboard's own edits, not what we think it does. */
    @Test fun theExamplesAreTrue() { val rows = ButtonCombos.of(KeyboardSettings(undoCombo = true), WayToType.values().toList(), true)
        fun example(title: String) = rows.single { it.title == title }.example.split(" > ")
        for ((title, act) in listOf<Pair<String, (android.view.inputmethod.InputConnection, android.widget.EditText) -> Unit>>(
            Combo.UNDO.label to { _, e -> e.onKeyShortcut(android.view.KeyEvent.KEYCODE_Z,          // (Ctrl + Z, what TextOps.undo sends; no real window here to carry it)
                android.view.KeyEvent(0, 0, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_Z, 0, android.view.KeyEvent.META_CTRL_ON or android.view.KeyEvent.META_CTRL_LEFT_ON)) }, Hold.WHOLE_WORDS.label to { ic, _ -> TextOps.deleteWordBefore(ic) },
            ButtonCombos.JUMP to { ic, e -> val at = TextOps.wordBoundary(e.text, e.selectionStart, -1); ic.setSelection(at, at) })) {
            val a = Robolectric.buildActivity(android.app.Activity::class.java).setup().get(); val e = android.widget.EditText(a); a.setContentView(e); e.requestFocus(); idle(100)
            val ic = e.onCreateInputConnection(android.view.inputmethod.EditorInfo())!!; val (before, after) = example(title)
            // typed letter by letter, as the keyboard does; the undo example starts from a word just deleted
            "good night".forEach { ic.commitText(it.toString(), 1); idle(120) }
            if (before == "good |") { TextOps.deleteWordBefore(ic); idle(120) }
            fun now() = e.text.toString().let { it.take(e.selectionStart) + "|" + it.drop(e.selectionStart) }
            assertEquals("$title: before", before, now()); act(ic, e); idle(200); assertEquals("$title: after", after, now()); a.finish() } }

    @Test fun xbox() = check(1f, ButtonStyle.XBOX)
    @Test fun playStationMoved() = check(1f, ButtonStyle.PLAYSTATION, moved = true)
    @Test fun nintendoTwoSticks() = check(1f, ButtonStyle.SWITCH, two = true)
    @Test fun largeText() = check(1.3f, ButtonStyle.XBOX)
    @Test fun ukrainian() = check(1f, ButtonStyle.XBOX, language = Language.UKRAINIAN)
}
