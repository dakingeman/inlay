package com.example.gridime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/**
 * What a button does beyond one press: held, or pressed twice. With [Combo] (two buttons at once) this is every combination
 * the keyboard knows, once, for Settings' Combinations page. TwoStickTest.everyCombinationIsOnThePage presses
 * every pair in the real keyboard: one that does something and isn't here fails it.
 */
enum class Hold(val label: String, val job: Job, val twice: Boolean = false) {
    ACCENTS("Accents", Job.TYPE),
    SEND("Send", Job.ENTER),
    WHOLE_WORDS("Delete whole words", Job.DELETE),
    CAPS_LOCK("Caps lock", Job.SHIFT, twice = true),
    FULL_STOP("Full stop and a space", Job.SPACE, twice = true),
    SELECT_ALL("Select everything", Job.SELECT_TEXT, twice = true),
}

/**
 * One line of the page: what it does and its buttons, as hint text, for the controller in hand. [says]: that in a few words.
 * [example]: before > after, where | is the text cursor and [ ] is selected text; or the [ways] to type, from the one in use.
 */
class ButtonCombo(val group: String, val title: String, val buttons: String, val says: String, val example: String, val ways: List<WayToType> = emptyList()) {
    /** The example in plain letters, for a screen without room for the picture. */
    val plain get() = example.replace(" > ", " → ").replace(Regex("\\[.*]"), "all selected")
    /** All of it in one line, for that screen. */
    val line get() = if (ways.isEmpty()) "$plain · $says" else says
}

object ButtonCombos {
    const val TYPING = "While you type"; const val FIXING = "Move and fix"; const val KEYBOARD = "Change the keyboard"

    /** Is it there right now: both buttons, and what it needs switched on. */
    fun works(c: Combo, s: KeyboardSettings, ways: Int) = JobHints.has(c.held) && JobHints.has(c.then) && when (c) {
        Combo.UNDO -> s.undoCombo
        Combo.NEXT_LANGUAGE -> s.languages.size > 1
        Combo.SWITCH_WAY -> ways > 1
        Combo.NEXT_ACCENT -> accented(s) != null
        else -> true
    }

    /** A letter of this language that has accents, and a word it can end. */
    private fun accented(s: KeyboardSettings): Pair<String, Char>? { val own = s.language.rows.joinToString("")
        return ("eгіе" + own).firstOrNull { it in own && Accents.next(it, s.language) != null }?.let { (if (it == 'e') "caf" else "") to it } }

    /** The whole page, in order. [ways]: the ways to type that can be used here, from the one in use ([WayToType.usable]). [stick]: the right stick moves the text cursor. */
    fun of(s: KeyboardSettings, ways: List<WayToType>, stick: Boolean): List<ButtonCombo> {
        val shift = JobHints.t(Job.SHIFT); val symbols = JobHints.t(Job.SYMBOLS); val two = JobHints.twoStick
        val type = if (two) "${JobHints.t(Job.TYPE_LEFT_HALF)} ${JobHints.t(Job.TYPE_RIGHT_HALF)}" else JobHints.t(Job.TYPE)
        val cursor = "${JobHints.t(Job.CURSOR_LEFT)} ${JobHints.t(Job.CURSOR_RIGHT)}"
        val letter = s.language.rows.joinToString("").let { if ('a' in it) 'a' else it.first() }.toString(); val word = accented(s)
        val jump = "good night| > good |night"; val jumps = "Moves the cursor a whole word"
        fun on(c: Combo) = works(c, s, ways.size)
        fun on(h: Hold) = JobHints.has(h.job)
        return listOfNotNull(
            ButtonCombo(TYPING, Combo.CAPITAL.label, "$shift + $type", "Types the highlighted letter as a capital", "$letter > ${s.language.upper(letter)}").takeIf { on(Combo.CAPITAL) },
            ButtonCombo(TYPING, Hold.CAPS_LOCK.label, JobHints.t(Job.SHIFT, 2), "Capitals until you press Shift again", "hello > HELLO").takeIf { on(Hold.CAPS_LOCK) },
            word?.let { (_, c) -> ButtonCombo(TYPING, Hold.ACCENTS.label, "hold $type", "Opens the letter's accents. Choose one", "$c > ${Accents.variants(c, s.language)!!.drop(1).take(4).joinToString(" ")}") }?.takeIf { s.holdAccents && on(Hold.ACCENTS) },
            word?.let { (w, c) -> ButtonCombo(TYPING, Combo.NEXT_ACCENT.label, JobHints.t(Combo.NEXT_ACCENT), "Each press tries the next one", "$w$c| > $w${Accents.next(c, s.language)}|") }?.takeIf { on(Combo.NEXT_ACCENT) },
            ButtonCombo(TYPING, Combo.QUICK_SYMBOL.label, "$symbols + $type", "One symbol, then back to letters", "ready| > ready?|").takeIf { on(Combo.QUICK_SYMBOL) },
            ButtonCombo(TYPING, Hold.FULL_STOP.label, JobHints.t(Job.SPACE, 2), "Two quick spaces after a word", "done| > done. |").takeIf { s.doubleSpacePeriod && on(Hold.FULL_STOP) },
            ButtonCombo(TYPING, Hold.SEND.label, "hold ${JobHints.t(Job.ENTER)}", "In chats where Enter makes a new line", "on my way| > Sent").takeIf { on(Hold.SEND) },
            ButtonCombo(FIXING, Combo.UNDO.label, JobHints.t(Combo.UNDO), "Takes back the last change", "good | > good night|").takeIf { on(Combo.UNDO) },
            ButtonCombo(FIXING, Hold.WHOLE_WORDS.label, "hold ${JobHints.t(Job.DELETE)}", "Letters first, then whole words", "good night| > good |").takeIf { on(Hold.WHOLE_WORDS) },
            ButtonCombo(FIXING, JUMP, "$shift + $cursor", jumps, jump).takeIf { on(Combo.JUMP_WORD_LEFT) && on(Combo.JUMP_WORD_RIGHT) },
            // In Two sticks, Shift can be the left stick's own click, under the D-pad's thumb: Symbols does it too
            ButtonCombo(FIXING, "$JUMP, other hand", "$symbols + $cursor", jumps, jump).takeIf { two && JobHints.has(Job.SYMBOLS) },
            ButtonCombo(FIXING, "$JUMP with the stick", "$shift + ${JobHints.RIGHT_STICK} left or right", jumps, jump).takeIf { stick && !two && JobHints.has(Job.SHIFT) },
            ButtonCombo(FIXING, Hold.SELECT_ALL.label, JobHints.t(Job.SELECT_TEXT, 2), "Then copy, cut or type over it", "good night| > [good night]").takeIf { on(Hold.SELECT_ALL) },
            ButtonCombo(KEYBOARD, Combo.SWITCH_WAY.label, JobHints.t(Combo.SWITCH_WAY), ways.joinToString(", ") { it.label }, ways.joinToString(" > ") { it.label }, ways).takeIf { on(Combo.SWITCH_WAY) },
            ButtonCombo(KEYBOARD, Combo.NEXT_LANGUAGE.label, JobHints.t(Combo.NEXT_LANGUAGE), "Goes round your languages", "${s.language.label} > ${s.nextLanguage().language.label}").takeIf { on(Combo.NEXT_LANGUAGE) },
        )
    }
    const val JUMP = "Jump a word"
}

/** The example under the picture: what it was, an arrow, what it is now. Still, one line, always as big as fits. */
class ExampleView(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = SettingsStyle.medium }
    private val size = Design.TYPE_HEADER * resources.displayMetrics.scaledDensity
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private var parts = emptyList<String>(); private var ways = emptyList<WayToType>()

    fun show(c: ButtonCombo) { parts = c.example.split(" > "); ways = c.ways; contentDescription = c.plain; requestLayout(); invalidate() }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (size * 1.5f).toInt())

    /** Draws one part from [x], or only measures it ([c] null). Returns its width. */
    private fun part(c: Canvas?, i: Int, x: Float, k: Float): Float {
        val y = height / 2f; val base = y - (text.ascent() + text.descent()) / 2
        if (ways.isNotEmpty()) { val u = dp * k * SIGN; fill.color = if (i == 0) SettingsStyle.textSecondary else SettingsStyle.accent
            c?.let { WaySign.draw(it, x + WaySign.WIDTH * u / 2, y, u, ways[i], fill) }; return WaySign.WIDTH * u }
        val s = parts[i]; val selected = s.startsWith("["); val clean = s.trim('[', ']'); val bar = clean.indexOf('|'); val words = clean.replace("|", "")
        val w = text.measureText(words)
        if (c != null) {
            text.color = if (i == 0) SettingsStyle.textSecondary else SettingsStyle.textPrimary
            if (selected) { fill.color = Contrast.withAlpha(SettingsStyle.accent, Design.ALPHA_TINT_GLOW); c.drawRoundRect(x - 3 * dp, y - text.textSize * .62f, x + w + 3 * dp, y + text.textSize * .62f, 4 * dp, 4 * dp, fill) }
            c.drawText(words, x, base, text)
            if (bar >= 0) { fill.color = SettingsStyle.accent; val at = x + text.measureText(words, 0, bar) + if (bar == words.length) dp else -text.measureText(" ") / 2          // (in the space, never on a letter)
               ; c.drawRoundRect(at - dp * .8f, y - text.textSize * .58f, at + dp * .8f, y + text.textSize * .58f, dp, dp, fill) }
        }
        return w + if (bar == words.length) 2 * dp else 0f
    }

    /** How big the letters came out, in px. */
    internal var sizeForCheck = 0f; private set

    override fun onDraw(c: Canvas) {
        fun all(k: Float): Float { text.textSize = size * k; return parts.indices.sumOf { part(null, it, 0f, k).toDouble() }.toFloat() + (parts.size - 1) * GAP * dp * k }
        val most = all(1f); val k = minOf(1f, (width - 8 * dp) / most); val wide = all(k); sizeForCheck = text.textSize; var x = (width - wide) / 2
        for (i in parts.indices) { x += part(c, i, x, k); if (i == parts.lastIndex) break
            // the arrow: quiet, the same between all of them
            val mid = x + GAP * dp * k / 2; val r = 7 * dp * k; val y = height / 2f
            fill.color = SettingsStyle.textSecondary; fill.style = Paint.Style.STROKE; fill.strokeWidth = Design.STROKE_ICON * dp; fill.strokeCap = Paint.Cap.ROUND
            c.drawLine(mid - r, y, mid + r, y, fill); c.drawLine(mid + r, y, mid + r * .4f, y - r * .6f, fill); c.drawLine(mid + r, y, mid + r * .4f, y + r * .6f, fill)
            fill.style = Paint.Style.FILL; x += GAP * dp * k }
    }
    private companion object { const val GAP = 40f; const val SIGN = 1.4f }
}
