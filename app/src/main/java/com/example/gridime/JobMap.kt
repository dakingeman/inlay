package com.example.gridime

import android.content.Context
import android.view.KeyEvent

/**
 * The job map (1.4): which button does which job, for one controller. Built from the defaults ([Job.defaultButton]),
 * the controller's button setup (FaceButtons turns a press into Type / Close / Delete / Space first, so a face
 * code here already means "the button that does that job in your setup") and the controller's saved mapping.
 *
 * Screens and the keyboard ask two questions, and nothing else names a button:
 * - [buttonFor]: which button does this job now (for badges and hints)?
 * - [jobFor]: which job does this button do (for a press)?
 *
 * Rules, kept small and safe:
 * - The twelve mappable jobs are always on exactly one of the twelve mappable buttons. [with] swaps, so nothing is lost.
 * - The D-pad never moves (it keeps moving the highlight), so the keyboard can always be steered.
 * - Immutable. Saved per controller (KeyboardSettings.jobMaps, up to MAX_CONTROLLERS); a controller with nothing of
 *   its own starts from the old global mapping (KeyboardSettings.buttonRemap), which is never thrown away.
 * - Modes ([forMode]) give the effective map for a mode. Two-stick is the only one that moves jobs so far.
 *
 * Nothing here touches Android beyond key-code constants.
 */
class JobMap private constructor(private val at: Map<Job, Int>) {

    private val byButton: Map<Int, Job> = at.entries.associate { (job, button) -> button to job }

    /** The button that does [job] now, or null when it has none (the two-stick halves outside two-stick). */
    fun buttonFor(job: Job): Int? = at[job]

    /** The job a press of [code] does, or null when the button has none. A remote's OK and Back are Type and Close. */
    fun jobFor(code: Int): Job? = byButton[code] ?: when (code) {
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> Job.MOVE_HIGHLIGHT
        KeyEvent.KEYCODE_DPAD_CENTER -> Job.TYPE
        KeyEvent.KEYCODE_BACK -> Job.CLOSE
        else -> null
    }

    /** The buttons of a combination (held, then pressed): they follow the mapping. */
    fun buttonsFor(combo: Combo): Pair<Int?, Int?> = at[combo.held] to at[combo.then]

    /**
     * The code the keyboard acts on for a press of [code]: the out-of-the-box code of the job it does now.
     * Anything that isn't a mappable button (the D-pad, a remote's OK) comes back as it is.
     */
    fun role(code: Int): Int = if (code !in BUTTONS) code else when (val job = byButton[code]) {
        Job.TYPE_LEFT_HALF -> LEFT_HALF
        Job.TYPE_RIGHT_HALF -> RIGHT_HALF
        else -> job?.role ?: code
    }

    /** True when every mappable job is on its own button (the keyboard then behaves exactly as before). */
    val isDefault: Boolean get() = Job.MAPPABLE.all { at[it] == it.defaultButton }

    /**
     * [button] now does [job], and the button that did [job] takes over what [button] did (a swap).
     * Anything that isn't a mappable job on a mappable button, or a button holding a fixed job, changes nothing.
     */
    fun with(job: Job, button: Int): JobMap {
        if (!job.mappable || button !in BUTTONS) return this
        val mine = at[job]?.takeIf { it in BUTTONS } ?: return this      // a job the mode put on the D-pad stays there
        val before = byButton[button] ?: return this
        if (before == job || !before.mappable) return this
        return JobMap(at + (job to button) + (before to mine))
    }

    /** As [screen] (this map as a mode lays it out) shows it, [job] and the job on [button] trade places; the change is made in this map. */
    fun withIn(job: Job, button: Int, screen: JobMap): JobMap =
        screen.jobFor(button)?.takeIf { it.mappable }?.let { with(job, at.getValue(it)) } ?: this

    /**
     * This map on a controller without the buttons in [missing]: each of those gets back the job it has out of the box,
     * so whatever job had been put there moves to a button that exists. Only the missing buttons' own jobs are without one.
     */
    fun without(missing: Set<Int>): JobMap = missing.fold(this) { m, button -> Job.ofRole(button)?.let { m.with(it, button) } ?: m }

    /** The same for a map made on that controller itself: it stands as it is while only jobs that can do without a button lack one. */
    fun ownWithout(missing: Set<Int>): JobMap =
        if (missing.all { b -> byButton[b]?.let { canDoWithout(it, missing) } != false }) this else without(missing)

    /**
     * The effective map for [modes]. Two-stick borrows its two typing buttons and the D-pad on top of this map; the other modes
     * change no jobs. Nothing is saved, so leaving it gives them back. On a controller without the buttons in [missing], a job
     * that loses its button takes a free one in the list's order (so Shift before Keyboard size); what is left over goes without.
     */
    fun forMode(modes: Modes, missing: Set<Int> = emptySet()): JobMap {
        if (!modes.twoStick) return JobMap(at.filterKeys { it.mappable || it == Job.MOVE_HIGHLIGHT })
        val preset = presetOf(modes.preset).filterValues { it !in missing }
        val mine = at.filterKeys { it.mappable || it == Job.MOVE_HIGHLIGHT }
        val taken = preset.values.toSet()
        // Jobs the preset doesn't place keep their button, unless the preset needs it: those take the buttons left free.
        val kept = mine.filterKeys { it !in preset }.filterValues { it !in taken && it !in missing }
        val displaced = Job.MAPPABLE.filter { it !in preset && it !in kept }
        val free = BUTTONS.filter { it !in taken && it !in kept.values }.sortedBy { it in missing }
        // What a borrowed button did goes where that side's text cursor was: left to left, right to right
        val own = listOf(Job.TYPE_LEFT_HALF to Job.CURSOR_LEFT, Job.TYPE_RIGHT_HALF to Job.CURSOR_RIGHT).mapNotNull { (half, cursor) ->
            val job = displaced.firstOrNull { at[it] == preset[half] }; val to = at[cursor]?.takeIf { it in free && it !in missing }
            if (job != null && to != null) job to to else null }.toMap()
        val placed = own + (displaced - own.keys).zip(free - own.values.toSet())
        return JobMap(mine + preset + placed + (Job.MOVE_HIGHLIGHT to DPAD))
    }

    /** The badge for the button that does the job [badge] means out of the box (the keyboard's hints follow the mapping). */
    fun shownButton(badge: ControllerButton): ControllerButton {
        val job = ButtonRemap.KEYS[badge]?.let { Job.ofRole(it) } ?: return badge
        return at[job]?.let { ButtonRemap.BUTTON_OF[it] } ?: badge
    }

    /** "delete:102,symbols:97" (job id:button, moved jobs only, in the list's order; "" when nothing moved). */
    fun save(): String = Job.MAPPABLE.filter { at[it] != it.defaultButton }.joinToString(",") { "${it.id}:${at.getValue(it)}" }

    override fun equals(other: Any?) = other is JobMap && other.at == at
    override fun hashCode() = at.hashCode()
    override fun toString() = "JobMap(${save()})"

    companion object {
        /** The buttons that can be mapped (the same twelve as ButtonRemap), in the order Settings lists their jobs. */
        val BUTTONS: List<Int> = Job.MAPPABLE.map { it.defaultButton!! }

        /** The D-pad as a whole: where Move highlight lives. It never moves. */
        const val DPAD = KeyEvent.KEYCODE_DPAD_UP

        private fun defaults(): Map<Job, Int> = Job.MAPPABLE.associateWith { it.defaultButton!! } + (Job.MOVE_HIGHLIGHT to DPAD)

        /**
         * Can [job] be without a button on a controller that lacks [missing]? The missing buttons' own jobs are, out of the box, and
         * Enter can be, so that one of those gets its button: its key does all of it. No other job: Space also pins a copy and
         * Delete is in Undo, which their keys don't do.
         */
        fun canDoWithout(job: Job, missing: Set<Int>) = job == Job.ENTER || job.defaultButton in missing

        /** Every job on its own button. */
        val DEFAULT = JobMap(defaults())

        // One set of buttons (Emre, 5A): two sticks only borrows two to type with, and the D-pad takes the cursor. Every other
        // button does what it does in Normal, wherever the player put it (U25, he got lost when the buttons moved about).
        private fun borrow(left: Int, right: Int): Map<Job, Int> = mapOf(Job.TYPE_LEFT_HALF to left, Job.TYPE_RIGHT_HALF to right,
            Job.CURSOR_LEFT to KeyEvent.KEYCODE_DPAD_LEFT, Job.CURSOR_RIGHT to KeyEvent.KEYCODE_DPAD_RIGHT)
        private val TRIGGERS_PRESET = borrow(KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2)
        private val BUMPERS_PRESET = borrow(KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1)

        private fun presetOf(preset: TwoStickPreset) = if (preset == TwoStickPreset.BUMPERS) BUMPERS_PRESET else TRIGGERS_PRESET

        /** The two buttons that type the left and the right half in [preset]. Two-stick can't do without them. */
        fun halfButtons(preset: TwoStickPreset): List<Int> =
            listOf(Job.TYPE_LEFT_HALF, Job.TYPE_RIGHT_HALF).map { presetOf(preset).getValue(it) }

        /** What [role] says for the buttons that type a half in two-stick: codes of their own, which no real button sends. */
        const val LEFT_HALF = -101
        const val RIGHT_HALF = -102

        /** A map from [assign] (each mappable job to its button), or the default when it isn't a shuffle of the twelve buttons. */
        fun of(assign: Map<Job, Int>): JobMap {
            val valid = Job.MAPPABLE.all { assign[it] in BUTTONS } && Job.MAPPABLE.map { assign[it] }.toSet().size == Job.MAPPABLE.size
            return if (valid) JobMap(defaults() + assign.filterKeys { it.mappable }) else DEFAULT
        }

        /** Reads [save]'s text. Anything odd (a made-up job, a duplicate, a button twice) reads as nothing moved. */
        fun parse(s: String?): JobMap {
            if (s.isNullOrBlank()) return DEFAULT
            return runCatching {
                val moved = s.split(",").associate { e ->
                    val (id, code) = e.split(":"); (Job.ofId(id.trim())!!) to code.trim().toInt()
                }
                of(defaults() + moved)
            }.getOrDefault(DEFAULT)
        }

        /** The map this controller uses: its own if it has one, otherwise the old global mapping (the starting point for everyone). */
        fun current(settings: KeyboardSettings, descriptor: String?): JobMap = settings.jobMapFor(descriptor)

        fun current(context: Context, descriptor: String?): JobMap = current(KeyboardSettings.load(context), descriptor)
    }
}
