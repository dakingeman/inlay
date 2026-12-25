package com.example.gridime

/** DIGIT = a key on the optional number row. GAP = an empty word slot in the tool strip (never focused). */
enum class KeyType { CHAR, SHIFT, LAYER, SPACE, ENTER, DELETE, TOOL, CLIP, EMPTY, DIGIT, GAP }
enum class ShiftState { OFF, ONCE, LOCK }
enum class Tool { SELECT, SELECT_ALL, CUT, COPY, PASTE, HISTORY, SETTINGS, WORD, VOICE }
enum class Layer { LETTERS, SYMBOLS, CLIPS, NUMPAD }

/**
 * What kind of text box is being typed into, from the app's own description of it.
 * Smart keys use it: web addresses get "/" and ".com", email boxes get "@" and ".com",
 * numbers and phone numbers open a big number pad.
 */
enum class FieldKind { TEXT, URL, EMAIL, NUMBER, PHONE }

/**
 * One key on the grid.
 * weight = width in units (a full row is 10 units)
 * hint   = the controller badge shown in the key's corner
 * index  = which clipboard item a clip card holds
 * best   = the first word suggestion (drawn as a key, taken with R3)
 */
data class Key(
    val type: KeyType,
    val label: String = "",
    val weight: Float = 1f,
    val tool: Tool? = null,
    val hint: ControllerButton? = null,
    val index: Int = -1,
    val best: Boolean = false
)

/** A gap left by a key Lean keys hid (the highlight never lands on it, and Up and Down step over it). */
val Key.isLeanGap: Boolean get() = type == KeyType.GAP && label == Layouts.LEAN_GAP

/**
 * All keyboard layouts. Change a row here to change the keyboard.
 *
 * The GRID layout lines every key up in 10 columns, the way Microsoft's
 * controller keyboard does, so Up and Down always land on the key directly above
 * or below. CLASSIC keeps the familiar phone stagger.
 */
object Layouts {
    const val UNITS = 10f
    const val MAX_CLIP_CARDS = 6      // 3 rows of 2; the 4th row holds the button guide

    private fun chars(s: String, weight: Float = 1f) = s.map { Key(KeyType.CHAR, it.toString(), weight) }

    /**
     * The tool strip. While a word is being typed, [words] (most likely first) take the place
     * of Cut / Copy / Paste. Always three slots, so one or two words keep their normal size.
     */
    /**
     * [voice]: a voice typing app is there to hand off to (1.3): a microphone joins the icons on the right.
     * [columns]: how many columns the letters have. The tools stand on them (1.4), so each is right above the keys below it.
     * 0: a column is too narrow for a word here, so the words get the shares of the row that they need instead.
     */
    fun toolRow(selectAllButton: Boolean, words: List<String> = emptyList(), split: Boolean = false, voice: Boolean = false, columns: Int = 0): List<Key> {
        if (columns > 0) return toolColumns(selectAllButton, words, split, voice, columns)
        if (split) return splitToolRow(selectAllButton, words, voice)
        val select = Key(KeyType.TOOL, "Select", if (selectAllButton) 1.7f else 1.9f, Tool.SELECT, ControllerButton.SELECT)
        val tail = listOfNotNull(
            if (voice) Key(KeyType.TOOL, "", 0.9f, Tool.VOICE) else null,
            Key(KeyType.TOOL, "", 0.9f, Tool.HISTORY),
            Key(KeyType.TOOL, "", 0.9f, Tool.SETTINGS)
        )
        val icons = tail.sumOf { it.weight.toDouble() }.toFloat()
        val give = icons - 1.8f                                    // what the microphone takes from Paste
        if (words.isNotEmpty()) {
            val slot = (UNITS - select.weight - icons) / 3f
            val slots = (0 until 3).map { i ->
                words.getOrNull(i)?.let {
                    Key(KeyType.TOOL, it, slot, Tool.WORD, if (i == 0) ControllerButton.R3 else null, best = i == 0)
                } ?: Key(KeyType.GAP, weight = slot)
            }
            return listOf(select) + slots + tail
        }
        return if (selectAllButton) {
            listOf(
                select,
                Key(KeyType.TOOL, "All", 1.3f, Tool.SELECT_ALL),
                Key(KeyType.TOOL, "Cut", 1.0f, Tool.CUT),
                Key(KeyType.TOOL, "Copy", 1.2f, Tool.COPY),
                Key(KeyType.TOOL, "Paste", 3.0f - give, Tool.PASTE)
            ) + tail
        } else {
            listOf(
                select,
                Key(KeyType.TOOL, "Cut", 1.2f, Tool.CUT),
                Key(KeyType.TOOL, "Copy", 1.3f, Tool.COPY),
                Key(KeyType.TOOL, "Paste", 3.8f - give, Tool.PASTE)
            ) + tail
        }
    }

    /** The tool strip on the letters' columns: Select two (its badge needs one), Cut, Copy and each icon one, Paste the rest. */
    private fun toolColumns(selectAllButton: Boolean, words: List<String>, split: Boolean, voice: Boolean, columns: Int): List<Key> {
        val column = UNITS / columns
        fun tool(label: String, wide: Int, tool: Tool, hint: ControllerButton? = null) = Key(KeyType.TOOL, label, wide * column, tool, hint)
        fun word(i: Int, wide: Float) = words.getOrNull(i)?.let { Key(KeyType.TOOL, it, wide * column, Tool.WORD, if (i == 0) ControllerButton.R3 else null, best = i == 0) }
            ?: Key(KeyType.GAP, weight = wide * column)
        val tail = listOfNotNull(if (voice) tool("", 1, Tool.VOICE) else null, tool("", 1, Tool.HISTORY), tool("", 1, Tool.SETTINGS))
        // Split: the left window has this many columns (an odd one goes to the right, as with the letters)
        val left = columns / 2
        if (words.isNotEmpty()) {
            val select = tool("Select", 2, Tool.SELECT, ControllerButton.SELECT)
            if (split) return listOf(select, word(0, left - 2f)) + (1..2).map { word(it, (columns - left - tail.size) / 2f) } + tail
            return listOf(select) + (0..2).map { word(it, (columns - 2 - tail.size) / 3f) } + tail
        }
        val all = if (selectAllButton) 1 else 0
        val edit = if (split && left - all >= 6) 2 else 1           // six columns in a window: two each
        val select = if (split) left - all - 2 * edit else 2
        return listOfNotNull(tool("Select", select, Tool.SELECT, ControllerButton.SELECT), if (selectAllButton) tool("All", 1, Tool.SELECT_ALL) else null,
            tool("Cut", edit, Tool.CUT), tool("Copy", edit, Tool.COPY), tool("Paste", columns - select - all - 2 * edit - tail.size, Tool.PASTE)) + tail
    }

    /**
     * The tool strip for Split: each window gets its own part, and both parts are exactly half a row, so nothing
     * straddles the middle. Left: Select, (All), Cut, Copy, or the first word. Right: Paste, or the other words, and
     * the clipboard and Settings icons.
     */
    private fun splitToolRow(selectAllButton: Boolean, words: List<String>, voice: Boolean = false): List<Key> {
        val half = UNITS / 2
        val tail = listOfNotNull(if (voice) Key(KeyType.TOOL, "", 0.9f, Tool.VOICE) else null,
            Key(KeyType.TOOL, "", 0.9f, Tool.HISTORY), Key(KeyType.TOOL, "", 0.9f, Tool.SETTINGS))
        val icons = tail.sumOf { it.weight.toDouble() }.toFloat()
        val select = Key(KeyType.TOOL, "Select", if (selectAllButton) 1.7f else 1.9f, Tool.SELECT, ControllerButton.SELECT)
        if (words.isNotEmpty()) {
            val first = Key(KeyType.TOOL, words[0], half - select.weight, Tool.WORD, ControllerButton.R3, best = true)
            val slot = (half - icons) / 2f
            val rest = (1..2).map { i -> words.getOrNull(i)?.let { Key(KeyType.TOOL, it, slot, Tool.WORD) } ?: Key(KeyType.GAP, weight = slot) }
            return listOf(select, first) + rest + tail
        }
        val left = if (selectAllButton) listOf(select, Key(KeyType.TOOL, "All", 1.1f, Tool.SELECT_ALL),
            Key(KeyType.TOOL, "Cut", 1.0f, Tool.CUT), Key(KeyType.TOOL, "Copy", 1.2f, Tool.COPY))
        else listOf(select, Key(KeyType.TOOL, "Cut", 1.5f, Tool.CUT), Key(KeyType.TOOL, "Copy", 1.6f, Tool.COPY))
        return left + Key(KeyType.TOOL, "Paste", half - icons, Tool.PASTE) + tail
    }

    /**
     * Split: a row made ready for two windows. A space bar (or the empty clipboard's note) that runs across the middle
     * becomes two, one in each window; the right-hand space bar has no badge, since Y already says where space is.
     * Every other key stays as it is: [splitIndex] puts it on the side where the row's middle edge is nearest.
     */
    fun splitRow(row: List<Key>, half: Float? = null): List<Key> {
        val mid = row.fold(0f) { a, k -> a + k.weight } / 2f
        var x = 0f
        val out = ArrayList<Key>(row.size + 1)
        for (k in row) {
            val l = x; val r = x + k.weight; x = r
            if ((k.type == KeyType.SPACE || k.type == KeyType.EMPTY) && l < mid - SPLIT_EPS && r > mid + SPLIT_EPS) {
                out += k.copy(weight = mid - l)
                out += k.copy(weight = r - mid, hint = null, label = if (k.type == KeyType.EMPTY) "" else k.label)
            } else out += k
        }
        if (half == null || out.size < 2) return out
        // Each side fills its own window. With 11 columns a row splits 5 + 6: the five used to sit in a window sized
        // for six, leaving a hole at its edge (Emre, 6 Nov, Swedish). Now the five are a little wider instead, the same
        // in every row, so the columns still line up within each window.
        val at = splitIndex(out)
        val leftSum = out.take(at).sumOf { it.weight.toDouble() }.toFloat()
        val rightSum = out.drop(at).sumOf { it.weight.toDouble() }.toFloat()
        return out.mapIndexed { i, k -> k.copy(weight = k.weight * half / (if (i < at) leftSum else rightSum)) }
    }

    /**
     * Split: how many keys of [row] go in the left window, at the key edge nearest the row's middle (on a tie, the
     * left gets fewer). Always at least one key on each side when there are two or more.
     */
    fun splitIndex(row: List<Key>): Int {
        if (row.size < 2) return row.size
        val mid = row.fold(0f) { a, k -> a + k.weight } / 2f
        var best = 1; var bestD = Float.MAX_VALUE; var x = 0f
        for (i in 0 until row.size - 1) {
            x += row[i].weight
            val d = kotlin.math.abs(x - mid)
            if (d < bestD - SPLIT_EPS) { bestD = d; best = i + 1 }
        }
        return best
    }

    /** Split: the widest half of a language's rows, in units (half a row, or one column more for odd columns). */
    fun splitHalfUnits(language: Language): Float {
        val cols = language.columns
        return if (cols % 2 == 0) UNITS / 2 else ((cols + 1) / 2) * UNITS / cols
    }

    private const val SPLIT_EPS = 0.001f

    /**
     * The letter rows for a language. Every letter is one column wide, so the
     * columns stay straight even when a language needs 11 or 12 of them.
     * Shift and Delete fill the rest of the third row with whole columns.
     */
    fun letterRows(layout: KeyLayout, language: Language = Language.ENGLISH, field: FieldKind = FieldKind.TEXT): List<List<Key>> {
        val cols = language.columns
        val w = UNITS / cols
        val row2 = if (layout == KeyLayout.CLASSIC) language.classicRow2 ?: language.rows[1] else language.rows[1]
        val row3 = language.rows[2]
        val spare = cols - row3.length
        // Grid: Shift gets the smaller half, Delete the bigger one (it's used far more).
        // Classic: both halves equal, like a phone keyboard.
        val shiftCols = if (layout == KeyLayout.GRID) (spare / 2).toFloat() else spare / 2f
        val deleteCols = spare - shiftCols
        val side = if (layout == KeyLayout.GRID) 2f else 1.5f
        val bottom = when (field) {
            // Smart keys: the comma makes way for what that kind of box needs most
            FieldKind.URL -> smartBottomRow("?123", "/", side)
            FieldKind.EMAIL -> smartBottomRow("?123", "@", side)
            else -> bottomRow("?123", space = 10f - 2 * side - 2f, side = side)
        }
        return listOf(
            chars(language.rows[0], w),
            chars(row2, w),
            listOf(shift(shiftCols * w)) + chars(row3, w) + delete(deleteCols * w),
            bottom
        )
    }

    /** The optional number row: a slim bar of 1 to 0 above the letters (and the symbols). */
    fun numberRow(): List<Key> = "1234567890".map { Key(KeyType.DIGIT, it.toString()) }

    /**
     * With the number row on, the numbers are already on top, so the symbols page brings extra symbols instead.
     * [more]: the page as Shift swaps it, with the extra symbols where the numbers were. [swapKey]: with a key for it
     * (not when a button does it and Lean keys leaves its key off, nor with the number row, which shows both already).
     */
    fun symbolRows(layout: KeyLayout, language: Language = Language.ENGLISH, numberRow: Boolean = false, more: Boolean = false, swapKey: Boolean = false): List<List<Key>> {
        val space = if (layout == KeyLayout.GRID) 4f else 5f
        val side = if (layout == KeyLayout.GRID) 2f else 1.5f
        return listOf(
            if (numberRow) chars("~`|\\{}[]<>") else if (more) chars("~^|\\{}[]<>") else chars("1234567890"),
            chars("@#\$%&-+()/"),
            chars("*\"':;!?=" + language.currency) + delete(1f),
            bottomRow(language.lettersKey, space, side).let { if (swapKey && !numberRow) withSwapKey(it, more) else it }
        )
    }

    /**
     * The key that swaps the numbers for more symbols and back. It is Shift's own key (its button, its place in Lean keys), and it
     * shares the ABC key's two columns, so nothing else moves. Classic's ABC is only one and a half: the half that's missing comes off the space bar.
     */
    private fun withSwapKey(row: List<Key>, more: Boolean): List<Key> {
        val abc = row.first(); val short = 2f - abc.weight
        return listOf(abc.copy(weight = 1f), shift(1f).copy(label = if (more) "123" else "[ ]")) +
            row.drop(1).map { if (it.type == KeyType.SPACE) it.copy(weight = it.weight - short) else it }
    }

    /**
     * The number pad: four even columns, like a phone's. The last column holds Delete
     * and Enter, the extra sign depends on the box (minus for numbers, plus and # for phones).
     */
    fun numpadRows(field: FieldKind): List<List<Key>> {
        val phone = field == FieldKind.PHONE
        fun n(s: String) = Key(KeyType.CHAR, s, NUMPAD_KEY)
        return listOf(
            listOf(n("1"), n("2"), n("3"), Key(KeyType.DELETE, weight = NUMPAD_KEY, hint = ControllerButton.X)),
            listOf(n("4"), n("5"), n("6"), n(if (phone) "+" else "-")),
            listOf(n("7"), n("8"), n("9"), n(if (phone) "*" else ",")),
            listOf(Key(KeyType.LAYER, "ABC", NUMPAD_KEY, hint = ControllerButton.L2), n("0"), n(if (phone) "#" else "."),
                Key(KeyType.ENTER, weight = NUMPAD_KEY, hint = ControllerButton.START))
        )
    }

    private const val NUMPAD_KEY = 1.6f     // 4 columns of 1.6 units: a compact block in the middle, not stretched

    /** The clipboard's cards, [perRow] to a row: 2 (three rows, the button guide under them), or 3 when Lean keys leaves room for only three rows (two, and the guide). */
    fun clipRows(clips: List<String>, perRow: Int = 2): List<List<Key>> {
        if (clips.isEmpty()) {
            return listOf(listOf(Key(KeyType.EMPTY, "Copied text will show up here", UNITS)))
        }
        return clips.take(MAX_CLIP_CARDS).chunked(perRow).mapIndexed { r, group ->
            group.mapIndexed { c, text -> Key(KeyType.CLIP, text, UNITS / perRow, index = r * perRow + c) }
        }
    }

    // =====================================================================
    // LEAN KEYS: a page with the keys that have a button left off
    // =====================================================================
    /** A lean page: its rows, and whether it folded into three rows (false: it keeps four, every one a full key tall). */
    class LeanPage(val rows: List<List<Key>>, val folded: Boolean)

    /**
     * How a web address or email box fits its "/" or "@", ".com" and "." into three rows (1.4, round 3; the owner picks one
     * and the other goes). Internal and test-only until then: nothing in Settings switches it.
     *  - KEYS_IN_ROW: row 3 is [/ or @] z x c v b n m [.com] [.]; ".com" and "." take one column each where Delete's two were.
     *  - HOLD_FULL_STOP: row 3 is [/ or @] z x c v b n m [ . wide ]; no ".com" key, hold A on "." for ".com", the endings and the punctuation.
     */
    enum class LeanWeb { KEYS_IN_ROW, HOLD_FULL_STOP }
    @JvmField @Volatile var leanWeb = LeanWeb.KEYS_IN_ROW

    /** What a gap left by a hidden key is called: a GAP key that the highlight never lands on, unlike an empty word slot. */
    const val LEAN_GAP = "lean"
    private fun leanGap(weight: Float) = Key(KeyType.GAP, LEAN_GAP, weight)

    /**
     * [rows] (a letters or symbols page, four rows) with the keys in [hidden] left off. Every key that stays keeps its
     * exact place in the grid: a hidden key becomes a gap of the same width, so the rows are never stretched.
     * What is left of the bottom row (the comma and full stop; in a web or email box also "/" or "@" and ".com"):
     * - [fold] true and it fits: it moves into the free ends of row 3, next to the letters (the first key fills the
     *   end Shift had, the rest fill the end Delete had), so the page has three rows. A web or email box's ".com" and "."
     *   share the end Delete had, one column each (Classic: ".com" a column, the full stop the half left), or ".com" goes and the full stop alone fills it ([leanWeb]).
     *   [symbols]: that page's row 3 has no free end on the left, so only the full stop moves in (hold A on it for the comma).
     * - otherwise it stays a fourth row, a full key tall like every other row (never a slim one), centred. A key that
     *   isn't a character (the space bar, when it has no button) keeps the bottom row where it is, with gaps where
     *   the hidden keys were.
     * [column] is one grid column in units (a language with 11 columns has narrower keys than 10).
     */
    fun lean(rows: List<List<Key>>, hidden: Set<KeyType>, column: Float = 1f, fold: Boolean = true, symbols: Boolean = false, endingMin: Float = 0f): LeanPage {
        if (hidden.isEmpty() || rows.size != 4) return LeanPage(rows, false)
        fun strip(row: List<Key>) = row.map { if (it.type in hidden) leanGap(it.weight) else it }
        val top = rows.take(3).map(::strip)
        val bottom = rows[3]
        if (bottom.none { it.type in hidden }) return LeanPage(top + listOf(bottom), false)
        val left = bottom.filter { it.type !in hidden }
        if (left.isEmpty()) return LeanPage(top, true)
        // A key that isn't a character stays: the bottom row keeps its place, with gaps where the hidden keys were
        if (left.any { it.type != KeyType.CHAR }) return LeanPage(top + listOf(strip(bottom)), false)
        // What is left of the bottom row, at one column per key (a key of 1 is a column wide, .com is two)
        val keys = left.map { it.copy(weight = it.weight * column) }
        if (fold) folded(top[2], keys, symbols, endingMin)?.let { third -> return LeanPage(top.take(2) + listOf(third), true) }
        val width = keys.sumOf { it.weight.toDouble() }.toFloat()
        val pad = (UNITS - width) / 2f
        return LeanPage(top + listOf(listOf(leanGap(pad)) + keys + leanGap(pad)), false)
    }

    /**
     * [third] with [left] in its free ends: the first key beside the letters on the left, the rest beside them on the
     * right, each taking the whole free end. Null if they don't fit. [symbols]: no free end on the left, so the full
     * stop alone goes in the one on the right.
     */
    private fun folded(third: List<Key>, left: List<Key>, symbols: Boolean, endingMin: Float = 0f): List<Key>? {
        val trail = third.last().takeIf { it.isLeanGap && third.size > 1 } ?: return null
        val lead = third.first().takeIf { it.isLeanGap }
        val middle = third.subList(if (lead != null) 1 else 0, third.size - 1)
        val first: Key?; var rest: List<Key>
        if (lead != null) { first = left.first(); rest = left.drop(1) }
        else if (symbols) { first = null; rest = left.filter { it.label == "." } }
        else return null
        // A web or email box: ".com" and "." share the end Delete had, one half each (a column each in Grid), or ".com" goes
        val com = rest.firstOrNull { it.label == WEB_ENDING }
        if (com != null && rest.size == 2 && leanWeb == LeanWeb.KEYS_IN_ROW) {
            if (first != null && first.weight > lead!!.weight + SPLIT_EPS) return null
            // one column each; where the end is only 1.5 columns (Classic) ".com" keeps its whole column and the full stop the half left.
            // [endingMin]: the width ".com" needs to be read at the smallest text size (a phone at Largest); when it can't have that and leave
            // the full stop half a column, the key goes and the full stop holds the endings instead (never a clipped word, never a fourth row)
            val dot = rest.last(); val ending = maxOf(trail.weight / 2f, dot.weight, endingMin)
            if (ending <= trail.weight - dot.weight / 2f + SPLIT_EPS)
                return (if (first != null) listOf(first.copy(weight = lead!!.weight)) else emptyList()) + middle +
                    listOf(com.copy(weight = ending), dot.copy(weight = trail.weight - ending))
        }
        if (com != null) rest = rest - com
        val restWidth = rest.sumOf { it.weight.toDouble() }.toFloat()
        if ((first != null && first.weight > lead!!.weight + SPLIT_EPS) || restWidth > trail.weight + SPLIT_EPS) return null
        val end = if (rest.isEmpty()) listOf(leanGap(trail.weight))
            else rest.dropLast(1) + rest.last().copy(weight = rest.last().weight + trail.weight - restWidth)
        return (if (first != null) listOf(first.copy(weight = lead!!.weight)) else emptyList()) + middle + end
    }

    /** The web ending key of a web or email box's bottom row. */
    const val WEB_ENDING = ".com"

    private fun shift(weight: Float) = Key(KeyType.SHIFT, weight = weight, hint = ControllerButton.R2)
    private fun delete(weight: Float) = Key(KeyType.DELETE, weight = weight, hint = ControllerButton.X)

    /** Web address / email bottom row: the special key, a shorter space bar, ".com", then "." */
    private fun smartBottomRow(layerLabel: String, special: String, side: Float) = listOf(
        Key(KeyType.LAYER, layerLabel, side, hint = ControllerButton.L2),
        Key(KeyType.CHAR, special),
        Key(KeyType.SPACE, "", 10f - 2 * side - 4f, hint = ControllerButton.Y),
        Key(KeyType.CHAR, ".com", 2f),
        Key(KeyType.CHAR, "."),
        Key(KeyType.ENTER, "", side, hint = ControllerButton.START)
    )

    private fun bottomRow(layerLabel: String, space: Float, side: Float) = listOf(
        Key(KeyType.LAYER, layerLabel, side, hint = ControllerButton.L2),
        Key(KeyType.CHAR, ","),
        Key(KeyType.SPACE, "", space, hint = ControllerButton.Y),
        Key(KeyType.CHAR, "."),
        Key(KeyType.ENTER, "", side, hint = ControllerButton.START)
    )
}
