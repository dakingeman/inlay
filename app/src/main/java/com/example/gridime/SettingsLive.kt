package com.example.gridime

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Try your buttons, live: under the picture, what the button you just pressed does while typing. One clear line
 * ("Delete") and a short detail under it ("Hold to delete faster"). Holding RT shows "Hold RT, then:" with its few
 * combos as badges; pressing one names it. Everything comes from the Button guide's own rows, so the two never disagree.
 * Calm by design: one place to look (where your eyes already are), two lines at most, no list of every combo.
 */
class LiveCaption(context: Context, private val quiet: Int = SettingsStyle.textSecondary) : LinearLayout(context) {
    private val dp = resources.displayMetrics.density
    private val title = TextView(context).apply {
        textSize = Design.TYPE_ROW; typeface = SettingsStyle.medium; setTextColor(SettingsStyle.textPrimary); gravity = Gravity.CENTER
    }
    private var detail: android.view.View? = null

    init {
        orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        addView(title, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    /** [line] may hold button badges ("{A} One capital  {X} Undo"); null for none. */
    fun show(what: String, line: String?, style: ButtonStyle) {
        title.text = what
        detail?.let { removeView(it) }; detail = null
        if (line.isNullOrBlank()) return
        val parts = HintText.parse(line)
        val v = if (parts.none { it is HintPart.Badge || it is HintPart.Dpad }) TextView(context).apply {
            text = line; textSize = Design.TYPE_CAPTION; setTextColor(quiet); gravity = Gravity.CENTER
        } else BadgeLineView(context, parts, style, Design.TYPE_CAPTION, quiet, badgeScale = Design.BADGE_INLINE, wrap = true)
            .apply { alignCentre = true }
        addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = (Design.SPACE_XS * dp).toInt() })
        detail = v
    }

    companion object {
        private val MOVES = setOf("Dup", "Ddown", "Dleft", "Dright", "LS")
        private fun cap(s: String) = s.trim().replaceFirstChar { it.uppercase() }

        /**
         * What [key] does, from the Button guide's [rows] (name, buttons): the button on its own, a hold on it, and with
         * RT held ([rtHeld]) its combo. RT itself: what it does, then its combos.
         */
        fun describe(key: String, rtHeld: Boolean, rows: List<Pair<String, String>>, shift: String = JobHints.key("RT")): Pair<String, String?> {
            if (JobHints.twoStick && key != "LS" && key in MOVES) return "Move the text cursor" to null
            if (key in MOVES) return "Move the highlight" to null
            fun keys(b: String) = DevicePicture.keysIn(b)
            fun held(b: String) = DevicePicture.holdKeysIn(b)
            if (rtHeld && key != shift) rows.firstOrNull { keys(it.second) == setOf(shift, key) }?.let { (t, _) ->
                return cap(t.substringBefore(" · ")) to t.substringAfter(" · ", "").takeIf { it.isNotEmpty() }?.let(::cap)
            }
            val alone = rows.filter { keys(it.second) == setOf(key) }
            val plain = alone.firstOrNull { key !in held(it.second) }
            val hold = alone.firstOrNull { key in held(it.second) }
            if (key == shift) {
                // the button combos only ("RT + R3 left or right" belongs to the stick, and reads badly in a line)
                val combos = rows.filter { shift in keys(it.second) && shift in held(it.second) &&
                        Regex("""\{[A-Z0-9]+\}( \{[A-Z0-9]+\})?""").matches(it.second.substringAfter("+").trim()) }
                    .mapNotNull { (t, b) -> (keys(b) - shift).firstOrNull()?.let { k -> b.substringAfter("+").trim() to t.substringBefore(" · ") } }
                    .distinctBy { it.first }.take(4)
                val what = plain?.first?.substringBefore(" · ")?.let(::cap) ?: Job.SHIFT.label
                return what to (if (combos.isEmpty()) null else "Hold it, then: " + combos.joinToString("   ") { (b, t) -> "$b ${shortName(t)}" })
            }
            if (plain == null && hold == null) return "Not used while typing" to null
            val main = plain ?: hold!!
            val name = cap(main.first.substringBefore(" · "))
            val bits = listOfNotNull(main.first.substringAfter(" · ", "").takeIf { it.isNotEmpty() }?.let(::cap),
                hold?.takeIf { it !== main }?.let { "Hold: " + it.first.substringBefore(" · ").lowercase() })
            return name to bits.joinToString(". ").ifEmpty { null }
        }

        /** Combo names short enough to sit four in a line. */
        private fun shortName(t: String) = when {
            t.startsWith(Combo.CAPITAL.label) -> "Capital"
            t.startsWith(Combo.NEXT_ACCENT.label) -> "Accent"
            t.startsWith(Combo.JUMP_WORD_LEFT.label) -> "Jump word"
            t.startsWith(Combo.NEXT_LANGUAGE.label) -> "Language"
            else -> t.substringBefore(" · ").split(" ").take(2).joinToString(" ")
        }
    }
}

/** Buttons: two lines under the picture about the row you're on, a quiet one and one to act on. Either may hold button badges. */
class JobLines(context: Context) : LinearLayout(context) {
    init { orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }

    /** What they say now (checks read it too). */
    var says: List<String> = emptyList()
        private set

    /** A combination: its example, and what it does under it. */
    fun show(c: ButtonCombo, style: ButtonStyle) {
        if (listOf(c.plain, c.says) == says) return
        show(c.says, emptyList(), style); says = listOf(c.plain, c.says)
        addView(ExampleView(context).apply { show(c) }, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        contentDescription = says.joinToString(". ")
    }

    fun show(quiet: String?, main: List<String>, style: ButtonStyle) {
        val now = listOfNotNull(quiet) + main
        if (now == says && childCount > 0) return
        says = now
        removeAllViews()
        fun line(text: String, size: Float, colour: Int) = addView(BadgeLineView(context, HintText.parse(text), style, size, colour, badgeScale = Design.BADGE_INLINE, wrap = true)
            .apply { alignCentre = true }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                if (childCount > 0) topMargin = (Design.SPACE_M * resources.displayMetrics.density).toInt() })
        quiet?.let { line(it, Design.TYPE_CAPTION, SettingsStyle.textSecondary) }
        main.forEach { line(it, Design.TYPE_ROW, SettingsStyle.textPrimary) }
        contentDescription = now.joinToString(". ") { HintText.parse(it).filterIsInstance<HintPart.Text>().joinToString(" ") { p -> p.text } }
    }
}
