package com.example.gridime

import android.graphics.RectF
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/**
 * Lean keys (1.4 step D, prototype with three layouts). The rules, then the keyboard itself.
 * - Which keys go: only a key whose job has a button right now, on a controller that has that button; a job that
 *   loses its button brings its key back. Every variant, every mapping: every job stays reachable.
 * - The pages: every letter keeps its exact grid column, nothing is lost but the hidden keys, every row still fills the
 *   grid (no stretching), L2 has exactly three letter rows, and the page heights add up.
 * - The drawn keyboard on the Odin, normal and Split: keys inside the view and never overlapping, the highlight never
 *   rests on a gap, every letter can be reached, hint badges only on keys that are there, and the height saved.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LeanKeysTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private val gone = setOf(KeyType.SHIFT, KeyType.DELETE, KeyType.LAYER, KeyType.SPACE, KeyType.ENTER)
    private fun hiddenFor(v: LeanVariant) = if (v == LeanVariant.KEEP_SPACE) gone - KeyType.SPACE else gone
    private val lean = Modes(leanKeys = true)

    // ---- which keys go -------------------------------------------------------------------------------------------

    @Test fun variantsHideTheRightKeys() {
        for (v in LeanVariant.values()) assertEquals(v.name, hiddenFor(v), hiddenKeys(JobMap.DEFAULT, lean, v))
        assertEquals("off: nothing", emptySet<KeyType>(), hiddenKeys(JobMap.DEFAULT, Modes(), LeanVariant.THREE_ROWS))
    }

    @Test fun aJobThatLosesItsButtonBringsItsKeyBack() {
        val y = KeyEvent.KEYCODE_BUTTON_Y; val l2 = KeyEvent.KEYCODE_BUTTON_L2; val x = KeyEvent.KEYCODE_BUTTON_X
        for (v in LeanVariant.values()) {
            // this controller has no Y: Space has no button here, so the space bar stays; the others still go
            val noY = hiddenKeys(JobMap.DEFAULT, lean, v) { it != y }
            assertFalse("$v: space bar must stay without Y", KeyType.SPACE in noY)
            assertEquals("$v: nothing else changes", hiddenFor(v) - KeyType.SPACE, noY)
            // no L2: ?123 stays. no X: Delete stays
            assertFalse(KeyType.LAYER in hiddenKeys(JobMap.DEFAULT, lean, v) { it != l2 })
            assertFalse(KeyType.DELETE in hiddenKeys(JobMap.DEFAULT, lean, v) { it != x })
            // no buttons at all: every key stays
            assertEquals(emptySet<KeyType>(), hiddenKeys(JobMap.DEFAULT, lean, v) { false })
        }
        // moved, not lost: Space moved to RB still hides the space bar (its job has a button), and the old Y button is free
        val moved = JobMap.DEFAULT.with(Job.SPACE, KeyEvent.KEYCODE_BUTTON_R1)
        assertTrue(KeyType.SPACE in hiddenKeys(moved, lean, LeanVariant.SLIM_BOTTOM))
        // ...but on a controller without RB, the same mapping gives the key back
        assertFalse(KeyType.SPACE in hiddenKeys(moved, lean, LeanVariant.SLIM_BOTTOM) { it != KeyEvent.KEYCODE_BUTTON_R1 })
    }

    // ---- the pages -----------------------------------------------------------------------------------------------

    private fun left(row: List<Key>, i: Int) = row.take(i).sumOf { it.weight.toDouble() }.toFloat()
    private fun near(a: Float, b: Float) = kotlin.math.abs(a - b) < 0.002f

    /** Where each letter starts, in units, by label. */
    private fun letterX(rows: List<List<Key>>): Map<String, Float> =
        rows.flatMap { row -> row.mapIndexedNotNull { i, k -> if (k.type == KeyType.CHAR && k.label.length == 1) k.label to left(row, i) else null } }.toMap()

    @Test fun everyPageKeepsEveryKeyThatStaysInItsPlace() {
        var pages = 0
        for (lang in Language.values()) for (layout in KeyLayout.values()) for (field in FieldKind.values()) for (numberRow in listOf(false, true))
            for (variant in LeanVariant.values()) {
                val column = Layouts.UNITS / lang.columns
                val hidden = hiddenFor(variant)
                for ((name, normal) in listOf("letters" to Layouts.letterRows(layout, lang, field), "symbols" to Layouts.symbolRows(layout, lang, numberRow))) {
                    val page = Layouts.lean(normal, hidden, variant, column)
                    val tag = "$name ${lang.name} $layout $field $variant"
                    pages++
                    assertEquals("$tag: one height per row", page.rows.size, page.heights.size)
                    // every row is as wide as it was (Classic's middle row is a little narrower and centred, as before): nothing stretched,
                    // nothing short; the bottom row of a slim page fills the grid with gaps, so it stays centred
                    for ((r, row) in page.rows.withIndex()) {
                        val was = if (r < 3) normal[r].sumOf { it.weight.toDouble() }.toFloat() else normal[3].sumOf { it.weight.toDouble() }.toFloat()
                        assertTrue("$tag: row $r is ${row.sumOf { it.weight.toDouble() }} wide, was $was", near(row.sumOf { it.weight.toDouble() }.toFloat(), was))
                    }
                    // the keys that stay (all but the hidden types and the bottom row's own keys, which may fold) are all still there
                    val keysBefore = normal.flatten().filter { it.type !in hidden && it.type != KeyType.GAP }
                    val keysAfter = page.rows.flatten().filter { it.type != KeyType.GAP }
                    assertEquals("$tag: keys kept", keysBefore.map { it.type to it.label }.sortedBy { it.second }, keysAfter.map { it.type to it.label }.sortedBy { it.second })
                    assertTrue("$tag: a hidden key is drawn", keysAfter.none { it.type in hidden })
                    // rows 0-2 keep every key at its exact column
                    for (r in 0 until 3) for ((i, k) in normal[r].withIndex()) if (k.type !in hidden)
                        assertTrue("$tag: ${k.label} moved in row $r", page.rows[r].any { it.type == k.type && it.label == k.label && near(left(page.rows[r], page.rows[r].indexOf(it)), left(normal[r], i)) })
                    // no hint badge on a gap; the keys that stay keep theirs
                    assertTrue("$tag: a gap has a badge", page.rows.flatten().none { it.type == KeyType.GAP && it.hint != null })
                    val hintsBefore = normal.flatten().filter { it.type !in hidden && it.hint != null }.map { it.hint }
                    assertEquals("$tag: hints", hintsBefore, page.rows.flatten().filter { it.hint != null }.map { it.hint })
                    // the page's shape
                    when (variant) {
                        LeanVariant.KEEP_SPACE -> assertEquals("$tag", listOf(1f, 1f, 1f, 1f), page.heights)
                        LeanVariant.SLIM_BOTTOM -> assertEquals("$tag", listOf(1f, 1f, 1f, Layouts.SLIM_ROW), page.heights)
                        LeanVariant.THREE_ROWS -> if (name == "letters" && field == FieldKind.TEXT) {
                            assertEquals("$tag: exactly three letter rows", 3, page.rows.size)
                            // , and . sit right beside the letters on row 3
                            val third = page.rows[2].filter { it.type != KeyType.GAP }
                            assertEquals("$tag", ",", third.first().label); assertEquals("$tag", ".", third.last().label)
                        }
                    }
                    if (variant == LeanVariant.KEEP_SPACE && name == "letters" && field == FieldKind.TEXT)
                        assertEquals("$tag: space bar stays between , and .", listOf(",", "", "."), page.rows[3].filter { it.type != KeyType.GAP }.map { it.label })
                    if (variant == LeanVariant.SLIM_BOTTOM && field == FieldKind.TEXT)
                        assertEquals("$tag", listOf(",", "."), page.rows[3].filter { it.type != KeyType.GAP }.map { it.label })
                }
            }
        println("LeanKeysTest: $pages pages checked")
        assertTrue(pages > 500)
    }

    @Test fun nothingHiddenIsTheNormalPageAndFullHeight() {
        val normal = Layouts.letterRows(KeyLayout.GRID, Language.ENGLISH)
        val page = Layouts.lean(normal, emptySet(), LeanVariant.THREE_ROWS)
        assertEquals(normal, page.rows); assertEquals(listOf(1f, 1f, 1f, 1f), page.heights)
    }

    // ---- the drawn keyboard --------------------------------------------------------------------------------------

    private val host by lazy { Robolectric.buildActivity(android.app.Activity::class.java).setup().get() }
    private val frame by lazy { android.widget.FrameLayout(host).also { host.setContentView(it) } }

    private fun make(s: KeyboardSettings, field: FieldKind = FieldKind.TEXT): KeyGridView {
        val v = KeyGridView(host); v.applySettings(s); v.setField(field)
        v.listener = object : KeyGridView.Listener {
            override fun onText(text: String) {}; override fun onDelete() {}; override fun onEnter() {}
            override fun onTool(tool: Tool) {}; override fun onClip(index: Int) {}
            override fun onReplaceLast(expected: String, replacement: String) = true
        }
        frame.removeAllViews()
        frame.addView(v, android.widget.FrameLayout.LayoutParams(context.resources.displayMetrics.widthPixels, -2))
        idle(50); measure(v); return v
    }

    private fun measure(v: KeyGridView) {
        val w = context.resources.displayMetrics.widthPixels
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
    }

    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION)

    private fun heightDp(v: KeyGridView) = v.height / context.resources.displayMetrics.density

    private fun checkBoard(tag: String, v: KeyGridView, problems: MutableList<String>) {
        val keys = v.keysForTest()
        val view = RectF(0f, 0f, v.width.toFloat(), v.height.toFloat())
        for ((k, r) in keys) if (r.left < -0.5f || r.top < -0.5f || r.right > view.right + 0.5f || r.bottom > view.bottom + 0.5f) problems += "$tag: $k outside the view at $r"
        for (i in keys.indices) for (j in i + 1 until keys.size) {
            val a = keys[i].second; val b = keys[j].second
            if (RectF.intersects(RectF(a).apply { inset(0.5f, 0.5f) }, RectF(b).apply { inset(0.5f, 0.5f) })) problems += "$tag: ${keys[i].first} overlaps ${keys[j].first}"
        }
        // the highlight is on a key, never in a gap
        val t = v.focusTargetForCheck()
        if (keys.none { (_, r) -> r.contains(t.centerX(), t.centerY()) }) problems += "$tag: the highlight rests on a gap at $t"
    }

    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
    fun theOdinKeyboardEveryVariantNormalAndSplit() {
        val problems = mutableListOf<String>()
        val normalH = heightDp(make(base))
        val dp = context.resources.displayMetrics.density
        for (split in listOf(false, true)) for (numberRow in listOf(false, true)) for (lang in listOf(Language.ENGLISH, Language.GERMAN, Language.RUSSIAN)) {
            val plain = make(base.copy(split = split, numberRow = numberRow, language1 = lang))
            val plainH = heightDp(plain)
            val plainKeys = plain.keysForTest().toMap()
            for (variant in LeanVariant.values()) {
                val v = make(base.copy(split = split, numberRow = numberRow, language1 = lang, leanKeys = true, leanVariant = variant))
                val tag = "${lang.name}/${if (split) "split" else "whole"}${if (numberRow) "/numrow" else ""}/$variant"
                if (v.splitOnForCheck() != split) problems += "$tag: split ${v.splitOnForCheck()}"
                // height saved: the rows it takes off
                val saved = plainH - heightDp(v)
                val expect = when (variant) { LeanVariant.THREE_ROWS -> 31f + 4f; LeanVariant.SLIM_BOTTOM -> 31f * (1f - Layouts.SLIM_ROW); LeanVariant.KEEP_SPACE -> 0f }
                if (kotlin.math.abs(saved - expect) > 1.5f) problems += "$tag: saved $saved dp, expected $expect"
                // letters keep their exact place: same left and right edge as on the normal keyboard (Split too)
                val keys = v.keysForTest()
                // (the comma and the full stop are the keys that are moved on purpose, except in L3 where they stay)
                for ((k, r) in keys) if (k.startsWith("CHAR:") && k.length == 6 && (variant == LeanVariant.KEEP_SPACE || k[5] != ',' && k[5] != '.')) {
                    val was = plainKeys[k] ?: continue
                    if (kotlin.math.abs(was.left - r.left) > 1f || kotlin.math.abs(was.right - r.right) > 1f) problems += "$tag: $k moved sideways ($was -> $r)"
                }
                val types = keys.map { it.first.substringBefore(":") }.toSet()
                for (t in hiddenFor(variant)) if (t.name in types) problems += "$tag: $t is still drawn"
                if (variant == LeanVariant.KEEP_SPACE && "SPACE" !in types) problems += "$tag: the space bar is gone"
                // every letter can be reached, and the highlight stays on keys
                for (letter in lang.rows.joinToString("").map { it.toString() }.distinct()) {
                    v.focusForTest(2, 0); v.resetLayer()
                    var n = 0
                    while (v.stepTowards(letter) == false && n++ < 40) {}
                    if (v.stepTowards(letter) != true) problems += "$tag: can't reach \"$letter\""
                    checkBoard("$tag/$letter", v, problems)
                }
                // a walk over every row, in every direction
                for (dir in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    v.focusForTest(2, 4)
                    repeat(14) { v.moveFocus(dir.first, dir.second); checkBoard("$tag/walk ${dir}", v, problems) }
                }
                // the symbols page, with its own rows
                v.toggleLayer(); idle(300); measure(v)
                if (kotlin.math.abs(heightDp(v) - heightDp(make(base.copy(split = split, numberRow = numberRow, language1 = lang, leanKeys = true, leanVariant = variant)))) > 1f)
                    problems += "$tag: the symbols page is a different height"
                checkBoard("$tag/symbols", v, problems)
                val symTypes = v.keysForTest().map { it.first.substringBefore(":") }.toSet()
                for (t in hiddenFor(variant)) if (t.name in symTypes) problems += "$tag: $t drawn on symbols"
                for (dir in listOf(1 to 0, 0 to 1, 0 to -1)) { repeat(12) { v.moveFocus(dir.first, dir.second); checkBoard("$tag/symbols walk $dir", v, problems) } }
                v.resetLayer()
            }
        }
        println("Lean keys on the Odin: normal ${normalH} dp; ${problems.size} problems")
        problems.take(40).forEach { println("PROBLEM $it") }
        assertTrue(problems.take(30).joinToString("\n"), problems.isEmpty())
    }

    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
    fun theHeightSavedOnTheOdin() {
        val normal = make(base)
        val h = heightDp(normal)
        for (variant in LeanVariant.values()) {
            val v = make(base.copy(leanKeys = true, leanVariant = variant))
            println("LEAN HEIGHT ${variant.name}: ${heightDp(v)} dp (normal $h, saved ${h - heightDp(v)})")
        }
    }

    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
    fun switchingOnShrinksAtOnceAndOffBringsItBack() {
        val v = make(base)
        val before = v.height
        v.applySettings(base.copy(leanKeys = true, leanVariant = LeanVariant.THREE_ROWS)); idle(100); measure(v)
        assertTrue("shrunk", v.height < before)
        assertEquals(3 + 1, v.rowCountForTest())
        v.applySettings(base); idle(100); measure(v)
        assertEquals("back to the normal height", before, v.height)
        assertEquals(5, v.rowCountForTest())
    }

    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
    fun theHighlightMovesOffAKeyThatWentAway() {
        for (variant in LeanVariant.values()) for (spot in listOf(3 to 0, 3 to 8, 4 to 0, 4 to 2, 4 to 9)) {
            val v = make(base)
            v.focusForTest(spot.first, spot.second) ?: continue
            v.applySettings(base.copy(leanKeys = true, leanVariant = variant)); idle(100); measure(v)
            val problems = mutableListOf<String>(); checkBoard("$variant from $spot", v, problems)
            assertTrue(problems.joinToString(), problems.isEmpty())
        }
    }

    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
    fun aRemoteNeverGetsLeanKeys() {
        val s = base.copy(leanKeys = true).forControls(Controls(DeviceKind.REMOTE, false))
        assertFalse(s.leanKeys)
        assertTrue(base.copy(leanKeys = true).forControls(Controls(DeviceKind.WIDE, true)).leanKeys)
        val v = make(s)
        assertEquals("a normal keyboard", make(base).height, v.height)
    }

    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
    fun web_andEmailBoxesKeepWorkingKeys() {
        for (kind in listOf(FieldKind.URL, FieldKind.EMAIL)) for (variant in LeanVariant.values()) {
            val v = make(base.copy(leanKeys = true, leanVariant = variant), kind)
            val types = v.keysForTest().map { it.first }
            assertTrue("$kind $variant: slash or at", types.any { it == "CHAR:/" || it == "CHAR:@" })
            assertTrue("$kind $variant: .com", "CHAR:.com" in types)
            val problems = mutableListOf<String>(); checkBoard("$kind $variant", v, problems)
            assertTrue(problems.joinToString(), problems.isEmpty())
        }
    }
}
