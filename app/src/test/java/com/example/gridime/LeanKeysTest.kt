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
 * Lean keys (1.4 step D, "Three rows"). The rules, then the keyboard itself. (How tall the keys are on every screen
 * is LeanKeySizeTest's job.)
 * - Which keys go: only a key whose job has a button right now, on a controller that has that button; a job that
 *   loses its button brings its key back.
 * - The pages: every letter keeps its exact grid column, nothing is lost but the hidden keys, every row still fills
 *   the grid (no stretching); a plain box folds to three rows with the comma and full stop in the free ends of row 3;
 *   a web address or email box keeps a fourth row, full height, with "/" or "@", ".com" and "."; nothing Smart keys
 *   adds is ever left off.
 * - The drawn keyboard on the Odin, whole and Split: keys inside the view and never overlapping, the highlight never
 *   rests on a gap, every letter can be reached, and the endings tray still opens on ".com".
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LeanKeysTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private val gone = setOf(KeyType.SHIFT, KeyType.DELETE, KeyType.LAYER, KeyType.SPACE, KeyType.ENTER)
    private val lean = Modes(leanKeys = true)

    // ---- which keys go -------------------------------------------------------------------------------------------

    @Test fun theKeysWithAButtonGo() {
        assertEquals(gone, hiddenKeys(JobMap.DEFAULT, lean))
        assertEquals("off: nothing", emptySet<KeyType>(), hiddenKeys(JobMap.DEFAULT, Modes()))
    }

    @Test fun aJobThatLosesItsButtonBringsItsKeyBack() {
        val y = KeyEvent.KEYCODE_BUTTON_Y; val l2 = KeyEvent.KEYCODE_BUTTON_L2; val x = KeyEvent.KEYCODE_BUTTON_X
        // this controller has no Y: Space has no button here, so the space bar stays; the others still go
        val noY = hiddenKeys(JobMap.DEFAULT, lean) { it != y }
        assertFalse("space bar must stay without Y", KeyType.SPACE in noY)
        assertEquals("nothing else changes", gone - KeyType.SPACE, noY)
        // no L2: ?123 stays. no X: Delete stays
        assertFalse(KeyType.LAYER in hiddenKeys(JobMap.DEFAULT, lean) { it != l2 })
        assertFalse(KeyType.DELETE in hiddenKeys(JobMap.DEFAULT, lean) { it != x })
        // no buttons at all: every key stays
        assertEquals(emptySet<KeyType>(), hiddenKeys(JobMap.DEFAULT, lean) { false })
        // moved, not lost: Space moved to RB still hides the space bar, and on a controller without RB the key comes back
        val moved = JobMap.DEFAULT.with(Job.SPACE, KeyEvent.KEYCODE_BUTTON_R1)
        assertTrue(KeyType.SPACE in hiddenKeys(moved, lean))
        assertFalse(KeyType.SPACE in hiddenKeys(moved, lean) { it != KeyEvent.KEYCODE_BUTTON_R1 })
    }

    // ---- the pages -----------------------------------------------------------------------------------------------

    private fun left(row: List<Key>, i: Int) = row.take(i).sumOf { it.weight.toDouble() }.toFloat()
    private fun near(a: Float, b: Float) = kotlin.math.abs(a - b) < 0.002f
    private fun width(row: List<Key>) = row.sumOf { it.weight.toDouble() }.toFloat()
    private fun shown(row: List<Key>) = row.filter { it.type != KeyType.GAP }.map { it.label }

    @Test fun everyPageKeepsEveryKeyThatStaysInItsPlace() {
        var pages = 0
        for (lang in Language.values()) for (layout in KeyLayout.values()) for (field in FieldKind.values()) for (numberRow in listOf(false, true)) for (fold in listOf(true, false)) {
            val column = Layouts.UNITS / lang.columns
            for ((name, normal) in listOf("letters" to Layouts.letterRows(layout, lang, field), "symbols" to Layouts.symbolRows(layout, lang, numberRow))) {
                val symbols = name == "symbols"
                val page = Layouts.lean(normal, gone, column.takeIf { !symbols } ?: 1f, fold, symbols)
                val tag = "$name ${lang.name} $layout $field fold=$fold"
                pages++
                assertEquals("$tag: a folded page has three rows, any other four", if (page.folded) 3 else 4, page.rows.size)
                if (!fold) assertFalse("$tag: asked not to fold", page.folded)
                // every row is as wide as it was: nothing stretched, nothing short
                for ((r, row) in page.rows.withIndex())
                    assertTrue("$tag: row $r is ${width(row)} wide, was ${width(normal[r])}", near(width(row), width(normal[r])))
                // the keys that stay are all still there; hidden ones are not drawn; a gap has no badge
                val before = normal.flatten().filter { it.type !in gone && it.type != KeyType.GAP }
                val after = page.rows.flatten().filter { it.type != KeyType.GAP }
                assertTrue("$tag: a hidden key is drawn", after.none { it.type in gone })
                // rows 0-2 keep every key at its exact column (row 3, folded or not, is where the leftovers go)
                for (r in 0 until 3) for ((i, k) in normal[r].withIndex()) if (k.type !in gone)
                    assertTrue("$tag: ${k.label} moved in row $r", page.rows[r].any { it.type == k.type && it.label == k.label && near(left(page.rows[r], page.rows[r].indexOf(it)), left(normal[r], i)) })
                assertTrue("$tag: a gap has a badge", page.rows.flatten().none { it.type == KeyType.GAP && it.hint != null })
                // nothing but the bottom row's own keys is ever lost
                val bottomLabels = normal[3].filter { it.type == KeyType.CHAR }.map { it.label }
                val lost = before.map { it.label } - after.map { it.label }.toSet()
                assertTrue("$tag: lost $lost", lost.all { it in bottomLabels && it == "," && symbols && page.folded })

                val kept = shown(page.rows.last()).filter { it.isNotEmpty() }
                if (name == "letters" && (field == FieldKind.URL || field == FieldKind.EMAIL)) {
                    // a web or email box can't fold: a fourth, full row with its special key, .com and the full stop
                    assertFalse("$tag: web rows fold", page.folded)
                    assertEquals("$tag", listOf(if (field == FieldKind.URL) "/" else "@", ".com", "."), shown(page.rows[3]))
                    assertTrue("$tag: .com is two columns", page.rows[3].first { it.label == ".com" }.weight > 1.9f * column)
                }
                if (name == "letters" && (field == FieldKind.TEXT || field == FieldKind.NUMBER || field == FieldKind.PHONE)) {
                    if (fold) {
                        assertTrue("$tag: folds", page.folded)
                        // , and . sit right beside the letters on row 3, each filling the end Shift or Delete had
                        val third = page.rows[2].filter { it.type != KeyType.GAP }
                        assertEquals("$tag", ",", third.first().label); assertEquals("$tag", ".", third.last().label)
                        assertTrue("$tag: , fills Shift's end", near(page.rows[2].first().weight, normal[2].first().weight))
                        assertTrue("$tag: . fills Delete's end", near(page.rows[2].last().weight, normal[2].last().weight))
                    } else assertEquals("$tag", listOf(",", "."), kept)
                }
                if (symbols) {
                    if (fold) {
                        assertTrue("$tag: symbols fold", page.folded)
                        assertEquals("$tag: the full stop fills Delete's end", ".", page.rows[2].last().label)
                        assertTrue("$tag", near(page.rows[2].last().weight, 1f))
                    } else assertEquals("$tag", listOf(",", "."), kept)
                }
            }
        }
        println("LeanKeysTest: $pages pages checked")
        assertTrue(pages > 500)
    }

    @Test fun nothingHiddenIsTheNormalPage() {
        val normal = Layouts.letterRows(KeyLayout.GRID, Language.ENGLISH)
        val page = Layouts.lean(normal, emptySet())
        assertEquals(normal, page.rows); assertFalse(page.folded)
    }

    @Test fun aKeyThatStaysKeepsItsPlaceAndTheBoxKeepsFourRows() {
        // Shift has no button (a remap, a controller without R2): its key stays, so row 3 has no free end on the left
        val withShift = gone - KeyType.SHIFT
        val letters = Layouts.letterRows(KeyLayout.GRID)
        assertFalse(Layouts.lean(letters, withShift, 0.1f * 10f).folded)
        // the space bar has no button: the bottom row keeps its place, with gaps where ?123 and Enter were
        val noSpace = Layouts.lean(letters, gone - KeyType.SPACE)
        assertEquals(4, noSpace.rows.size); assertTrue(noSpace.rows[3].any { it.type == KeyType.SPACE })
        assertEquals(listOf(",", "", "."), shown(noSpace.rows[3]))
    }

    @Test fun clipboardCardsMakeRoomForTheGuide() {
        val clips = (1..6).map { "clip $it" }
        val two = Layouts.clipRows(clips); val three = Layouts.clipRows(clips, 3)
        assertEquals(3, two.size); assertEquals(2, three.size)
        assertEquals((0..5).toList(), three.flatten().map { it.index })
        assertTrue(three.all { row -> near(width(row), Layouts.UNITS) })
    }

    // ---- the drawn keyboard --------------------------------------------------------------------------------------

    private val host by lazy { Robolectric.buildActivity(android.app.Activity::class.java).setup().get() }
    private val frame by lazy { android.widget.FrameLayout(host).also { host.setContentView(it) } }
    private var text = ""

    private fun make(s: KeyboardSettings, field: FieldKind = FieldKind.TEXT): KeyGridView {
        val v = KeyGridView(host); v.applySettings(s); v.setField(field)
        text = ""
        v.listener = object : KeyGridView.Listener {
            override fun onText(t: String) { text += t }; override fun onDelete() {}; override fun onEnter() {}
            override fun onTool(tool: Tool) {}; override fun onClip(index: Int) {}
            override fun onReplaceLast(expected: String, replacement: String): Boolean {
                if (!text.endsWith(expected)) return false
                text = text.dropLast(expected.length) + replacement; return true
            }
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
    private fun types(v: KeyGridView) = v.keysForTest().map { it.first }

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
    fun theOdinKeyboardNormalAndSplit() {
        val problems = mutableListOf<String>()
        for (split in listOf(false, true)) for (numberRow in listOf(false, true)) for (lang in listOf(Language.ENGLISH, Language.GERMAN, Language.RUSSIAN)) for (field in FieldKind.values()) {
            val s = base.copy(split = split, numberRow = numberRow, language1 = lang)
            val plain = make(s, field); val plainKeys = plain.keysForTest().toMap()
            val v = make(s.copy(leanKeys = true), field)
            val tag = "${lang.name}/${if (split) "split" else "whole"}${if (numberRow) "/numrow" else ""}/$field"
            if (v.splitOnForCheck() != split) problems += "$tag: split ${v.splitOnForCheck()}"
            val numeric = field == FieldKind.NUMBER || field == FieldKind.PHONE
            if (!numeric) {
                // letters keep their exact place: same left and right edge as on the normal keyboard (Split too); the bottom row's characters are moved on purpose
                for ((k, r) in v.keysForTest()) if (k.startsWith("CHAR:") && k.length == 6 && k[5] !in ",./@") {
                    val was = plainKeys[k] ?: continue
                    if (kotlin.math.abs(was.left - r.left) > 1f || kotlin.math.abs(was.right - r.right) > 1f) problems += "$tag: $k moved sideways ($was -> $r)"
                }
                val shownTypes = types(v).map { it.substringBefore(":") }.toSet()
                for (t in gone) if (t.name in shownTypes) problems += "$tag: $t is still drawn"
                // every letter can be reached, and the highlight stays on keys
                for (letter in lang.rows.joinToString("").map { it.toString() }.distinct()) {
                    v.focusForTest(2, 0); v.resetLayer()
                    var n = 0
                    while (v.stepTowards(letter) == false && n++ < 40) {}
                    if (v.stepTowards(letter) != true) problems += "$tag: can't reach \"$letter\""
                    checkBoard("$tag/$letter", v, problems)
                }
            }
            // a walk over every row, in every direction, on every page
            for (page in 0..2) {
                for (dir in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    v.focusForTest(2, 1)
                    repeat(14) { v.moveFocus(dir.first, dir.second); checkBoard("$tag/page$page walk $dir", v, problems) }
                }
                if (page < 2) { v.toggleLayer(); idle(200); measure(v) }
            }
        }
        println("Lean keys on the Odin, whole and Split: ${problems.size} problems")
        problems.take(30).forEach { println("PROBLEM $it") }
        assertTrue(problems.take(30).joinToString("\n"), problems.isEmpty())
    }

    /** What each box type shows with Lean keys on, and what it costs in height on the Odin (printed for the report). */
    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
    fun everyBoxTypeKeepsItsSpecialKeys() {
        val normalH = heightDp(make(base))
        val sb = StringBuilder()
        for ((name, field) in listOf("plain text" to FieldKind.TEXT, "web address" to FieldKind.URL, "email" to FieldKind.EMAIL, "number" to FieldKind.NUMBER, "phone" to FieldKind.PHONE)) {
            val v = make(base.copy(leanKeys = true), field)
            val letters = if (field == FieldKind.NUMBER || field == FieldKind.PHONE) { v.toggleLayer(); idle(100); measure(v); types(v) } else types(v)
            val first = if (field == FieldKind.NUMBER || field == FieldKind.PHONE) { v.toggleLayer(); v.toggleLayer(); idle(100); measure(v); types(v) } else letters
            sb.append("$name: ${"%.0f".format(heightDp(v))} dp (normal ${"%.0f".format(normalH)}), keys ${first.filter { !it.startsWith("TOOL") && !it.startsWith("CHAR:") || it.length > 6 || it == "CHAR:/" || it == "CHAR:@" || it == "CHAR:," || it == "CHAR:." }.joinToString(" ")}\n")
            when (field) {
                FieldKind.URL -> assertTrue("web box: /, .com, .", listOf("CHAR:/", "CHAR:.com", "CHAR:.").all { it in letters })
                FieldKind.EMAIL -> assertTrue("email box: @, .com, .", listOf("CHAR:@", "CHAR:.com", "CHAR:.").all { it in letters })
                FieldKind.TEXT -> assertTrue("plain box: , and .", listOf("CHAR:,", "CHAR:.").all { it in letters })
                else -> for (d in "0123456789") assertTrue("pad: $d", "CHAR:$d" in first)
            }
            if (field == FieldKind.NUMBER) assertTrue("number pad: - , .", listOf("CHAR:-", "CHAR:,", "CHAR:.").all { it in first })
            if (field == FieldKind.PHONE) assertTrue("phone pad: + * #", listOf("CHAR:+", "CHAR:*", "CHAR:#").all { it in first })
        }
        println("LEAN BOXES on the Odin:\n$sb")
    }

    /** The web endings (.com, .co.uk, .net ...) still open from ".com" in a web or email box, in every language. */
    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
    fun theEndingsTrayStillOpens() {
        for (lang in Language.values()) for (field in listOf(FieldKind.URL, FieldKind.EMAIL)) for (split in listOf(false, true)) {
            val v = make(base.copy(leanKeys = true, split = split, language1 = lang), field)
            var n = 0
            while (v.stepTowards(".com") == false && n++ < 40) {}
            assertTrue("${lang.name}/$field: reach .com", v.stepTowards(".com") == true)
            v.pressA(); idle(900)
            assertTrue("${lang.name}/$field/split=$split: the endings open", v.isAccentsOpen())
            val cells = v.accentCellsForCheck()
            assertEquals("${lang.name}: ${Accents.domains(lang).size} endings", Accents.domains(lang).size, cells.size)
            val view = RectF(0f, 0f, v.width.toFloat(), v.height.toFloat())
            assertTrue("${lang.name}: the tray stays inside the keyboard", cells.all { view.contains(it) })
            v.releaseA(); idle(300)
        }
    }

    /** On the symbols page the comma has no free end: it is one hold of A away on the full stop. */
    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
    fun theCommaIsOneHoldAwayOnTheSymbolsPage() {
        val v = make(base.copy(leanKeys = true)); v.toggleLayer(); idle(100); measure(v)
        assertTrue("." in types(v).map { it.removePrefix("CHAR:") } && "CHAR:," !in types(v))
        var n = 0
        while (v.stepTowards(".") == false && n++ < 40) {}
        assertTrue(v.stepTowards(".") == true)
        v.pressA(); idle(900)
        assertTrue("the punctuation tray opens", v.isAccentsOpen())
        v.releaseA(); idle(300)
    }

    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
    fun switchingOnShrinksAtOnceAndOffBringsItBack() {
        val v = make(base)
        val before = v.height
        v.applySettings(base.copy(leanKeys = true)); idle(100); measure(v)
        assertTrue("shrunk", v.height < before)
        assertEquals(3 + 1, v.rowCountForTest())
        v.applySettings(base); idle(100); measure(v)
        assertEquals("back to the normal height", before, v.height)
        assertEquals(5, v.rowCountForTest())
        // a web box grows back for itself
        v.applySettings(base.copy(leanKeys = true)); idle(100); measure(v)
        v.setField(FieldKind.URL); idle(100); measure(v)
        assertEquals("a web box keeps its four rows", before, v.height)
        v.setField(FieldKind.TEXT); idle(100); measure(v)
        assertTrue("the next plain box is lean again", v.height < before)
    }

    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
    fun theHighlightMovesOffAKeyThatWentAway() {
        for (spot in listOf(3 to 0, 3 to 8, 4 to 0, 4 to 2, 4 to 9)) {
            val v = make(base)
            v.focusForTest(spot.first, spot.second) ?: continue
            v.applySettings(base.copy(leanKeys = true)); idle(100); measure(v)
            val problems = mutableListOf<String>(); checkBoard("from $spot", v, problems)
            assertTrue(problems.joinToString(), problems.isEmpty())
        }
    }

    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
    fun aRemoteNeverGetsLeanKeys() {
        val s = base.copy(leanKeys = true).forControls(Controls(DeviceKind.REMOTE, false))
        assertFalse(s.leanKeys)
        assertTrue(base.copy(leanKeys = true).forControls(Controls(DeviceKind.WIDE, true)).leanKeys)
        assertEquals("a normal keyboard", make(base).height, make(s).height)
    }
}
