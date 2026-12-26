package com.example.gridime

import android.animation.ValueAnimator
import android.os.Handler
import android.os.SystemClock
import android.text.InputType
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo

/**
 * Hold Enter to send (1.4), only in boxes where Enter is a new line and the app offers Send too. A press types nothing yet:
 * letting go is the new line, holding for [HOLD_MS] is Send. Any other press puts the new line in first, so typing keeps its
 * order. Only the press that began the hold can end it, and whatever takes the box away cancels it: a lost let-go never sends.
 *
 * It keeps the time as well as the state, so the Enter key and the pill draw from one clock ([mark]).
 * To take the whole feature out: this file, and everything that names it.
 */
class EnterHold(private val handler: Handler, private val newLine: () -> Unit, private val send: () -> Unit,
    private val askApp: () -> Unit, private val changed: () -> Unit) {
    private var by: KeyGridView.HeldBy? = null
    private var downAt = 0L
    private var endAt = 0L
    private var sent = false
    private val full = Runnable {
        // The let-go may be on its way, stuck behind a busy app: asking the app something waits for it, and the let-go is
        // then read before this second message. So a tap on a slow device never becomes Send
        askApp(); handler.post(fire)
    }
    private val fire = Runnable { if (by != null) { end(true); send() } }

    val held get() = by != null
    /** Android's own "Touch & hold delay", for people who press slowly, moves this too: always well past what counts as a hold there. */
    private var fillMs = Design.MOTION_SEND
    internal val sendAfter get() = Design.MOTION_SEND_WAIT + fillMs

    fun press(by: KeyGridView.HeldBy) {
        other()
        fillMs = ViewConfiguration.getLongPressTimeout().let { if (it > USUAL) it + SLOWER - Design.MOTION_SEND_WAIT else Design.MOTION_SEND }
        this.by = by; downAt = SystemClock.uptimeMillis(); endAt = 0L; sent = false
        handler.postDelayed(full, sendAfter)
        changed()
    }
    fun letGo(by: KeyGridView.HeldBy) { if (by == this.by) other() }
    /** Another press, or anything else that changes the text: the new line goes in first. */
    fun other() { if (held) { end(false); newLine() } }
    fun cancel() { if (held) end(false) }
    fun cancel(by: KeyGridView.HeldBy) { if (by == this.by) cancel() }

    private fun end(sent: Boolean) {
        by = null; this.sent = sent; endAt = SystemClock.uptimeMillis()
        handler.removeCallbacks(full); handler.removeCallbacks(fire)
        changed()
    }

    /** What to draw now: how full, how strong the fill is, and how much of each icon. */
    class Mark(val fill: Float, val strength: Float, val line: Float, val send: Float)

    /** Null when there is nothing to draw but the key as always. */
    fun mark(now: Long = SystemClock.uptimeMillis()): Mark? {
        if (downAt == 0L) return null
        val moves = ValueAnimator.areAnimatorsEnabled()
        val until = if (held) now else endAt
        val f = if (sent) 1f else ((until - downAt - Design.MOTION_SEND_WAIT).toFloat() / fillMs).coerceAtMost(1f)
        if (f < 0f) return null                                     // a tap: over before anything shows
        val leaving = if (held) 0f else (now - endAt - (if (sent) SENT_MS else 0L)).toFloat() / Design.MOTION_FADE
        if (leaving >= 1f || (!moves && leaving > 0f) || (!moves && !held && !sent)) return null
        if (!moves) return Mark(0f, 0f, 0f, 1f)
        // One icon leaves before the other comes, on the way in and on the way back: never two on top of each other
        val back = leaving.coerceAtLeast(0f)
        val line = 1f - ((f - 0.35f) / 0.15f).coerceIn(0f, 1f); val send = ((f - 0.5f) / 0.15f).coerceIn(0f, 1f)
        return Mark(f, 1f - back, line + (1f - line) * (2 * back - 1f).coerceAtLeast(0f), send * (1f - 2 * back).coerceAtLeast(0f))
    }

    /** The pill (Fewer keys), from the same clock: how much of it is there, how full, how far into "sent", how much of Send's icon. */
    class PillMark(val alpha: Float, val fill: Float, val sent: Float, val icon: Float)

    /** Null when it is over. One curve in, one out, and nothing on the way back but the whole pill leaving. */
    fun pillMark(now: Long = SystemClock.uptimeMillis()): PillMark? {
        if (downAt == 0L) return null
        val moves = ValueAnimator.areAnimatorsEnabled()
        val until = if (held) now else endAt
        val fill = if (sent) 1f else ((until - downAt - Design.MOTION_SEND_WAIT).toFloat() / fillMs).coerceIn(0f, 1f)
        val out = if (held) 0f else ((now - endAt - (if (sent) SENT_MS else 0L)).toFloat() / Design.MOTION_FADE)
        if (out >= 1f || (!moves && !held && !sent)) return null
        if (!moves) return PillMark(if (until - downAt < Design.MOTION_SEND_WAIT) 0f else 1f, if (sent) 1f else 0f, if (sent) 1f else 0f, 1f)
        val there = ((until - downAt - Design.MOTION_PILL_IN).toFloat() / Design.MOTION_FADE).coerceIn(0f, 1f)
        fun soft(x: Float) = x * x * (3 - 2 * x)
        return PillMark(soft(there) * (1f - soft(out.coerceAtLeast(0f))), fill, if (sent) soft(((now - endAt) / 90f).coerceIn(0f, 1f)) else 0f, soft(((fill - 0.35f) / 0.3f).coerceIn(0f, 1f)))
    }

    /** How long until [mark] has something new, in ms: 0 the very next frame, -1 never. */
    fun nextIn(now: Long = SystemClock.uptimeMillis()): Long = when {
        held -> (downAt + Design.MOTION_SEND_WAIT - now).coerceAtLeast(0L)
        mark(now) != null -> 0L
        else -> -1L
    }

    companion object {
        /** This box makes a new line on Enter and names Send too. */
        fun offered(info: EditorInfo?): Boolean = info != null && info.inputType != InputType.TYPE_NULL &&
            info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0 && info.imeOptions and EditorInfo.IME_MASK_ACTION == EditorInfo.IME_ACTION_SEND

        /** Sent: the full key stays this long, then fades. */
        const val SENT_MS = Design.MOTION_SENT
        /** Android's own long press is at most this, unless someone chose a longer one; then Send waits [SLOWER] past theirs. */
        const val USUAL = 500
        const val SLOWER = 300L

        /**
         * The fill over [bg]: your highlight colour where that shows. On a key already in it (the highlight is on Enter) a shade
         * or a light of the key instead. The icon ([ink]) keeps 3 : 1 on it, or what it had if that was less.
         */
        fun fill(bg: Int, accent: Int, ink: Int): Int {
            val need = minOf(3.0, Contrast.ratio(ink, bg))
            var best = 0; var shows = 1.0
            for (colour in intArrayOf(accent, android.graphics.Color.BLACK, android.graphics.Color.WHITE)) {
                var a = Design.ALPHA_TINT_GLOW
                while (a > 0 && Contrast.ratio(ink, Contrast.over(Contrast.withAlpha(colour, a), bg)) < need) a -= 6
                if (a <= 0) continue
                val c = Contrast.withAlpha(colour, a); val r = Contrast.ratio(Contrast.over(c, bg), bg)
                if (colour == accent && r >= FILL_SHOWS) return c
                if (r > shows) { best = c; shows = r }
            }
            return best
        }
        /** The filled part stands out from the rest of the key at least this much. */
        const val FILL_SHOWS = 1.25
    }
}
