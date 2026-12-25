package com.example.gridime

import android.view.KeyEvent

/**
 * Button mapping: which button does which keyboard function, set like a game's controls (Settings → Buttons:
 * pick a job, then press the button you want for it).
 *
 * Since 1.4 this is a thin view over [JobMap] (Jobs.kt, JobMap.kt): the twelve-button, one-global-mapping shape that
 * Settings still uses, and the format older versions saved ("button:job"). The keyboard reads the per-controller JobMap.
 *
 * Example: pick Delete and press L1. L1 now deletes, and X (which deleted before) takes L1's old function,
 * moving the cursor left. Every function is always on exactly one button, so nothing can be lost.
 *
 * Kept small and safe on purpose:
 * - The twelve buttons in [BUTTONS] can be mapped, each with the function it has out of the box ([NAMES]). The D-pad
 *   (and the sticks' pushes) keep moving the highlight, so the keyboard can always be steered.
 * - A function is named by the button that has it out of the box: X's code means Delete. Face buttons are taken
 *   after "Your buttons" (FaceButtons), so a face code means the face button that does that job in your setup.
 * - Giving a button a function swaps it with the button that had that function ([with]).
 * - Only the keyboard uses it (and its hints follow it). Settings and the tour read the buttons as they are, so a
 *   mapping can never lock you out of Settings, where it is undone.
 * - Saved as one short string (see [save]) in the settings file (KeyboardSettings.buttonRemap).
 *
 * Immutable, and nothing here touches Android beyond key-code constants.
 */
class ButtonRemap private constructor(private val map: JobMap) {

    constructor() : this(JobMap.DEFAULT)

    /** The job map behind this (1.4): ButtonRemap is the twelve-button, one-global-mapping view of it. */
    val jobMap: JobMap get() = map

    /** The function a press of [code] does: the code of the button that has it out of the box. Anything else is unchanged. */
    fun role(code: Int): Int = map.role(code)

    /** The button that does [job] now (the other way round from [role]). */
    fun buttonFor(job: Int): Int = Job.ofRole(job)?.let { map.buttonFor(it) } ?: job   // unmoved: its own button

    /** True when nothing was moved (the keyboard then behaves exactly as before). */
    val isIdentity: Boolean get() = map.isDefault

    /**
     * [button] now does [job], and the button that did [job] takes over what [button] did (a swap).
     * Anything that isn't a mappable button changes nothing.
     */
    fun with(button: Int, job: Int): ButtonRemap {
        if (button !in BUTTONS || job !in BUTTONS) return this
        val next = map.with(Job.ofRole(job) ?: return this, button)
        return if (next == map) this else ButtonRemap(next)
    }

    /** The badge for the button that does [job] now (the keyboard's hints follow the mapping). */
    fun shownButton(job: ControllerButton): ControllerButton = map.shownButton(job)

    /** "103:102,102:103" (button:job, moved buttons only, in button order; "" when nothing moved). The old global format. */
    fun save(): String = BUTTONS.filter { map.role(it) != it }.joinToString(",") { "$it:${map.role(it)}" }

    override fun equals(other: Any?) = other is ButtonRemap && other.map == map
    override fun hashCode() = map.hashCode()
    override fun toString() = "ButtonRemap(${save()})"

    companion object {
        /** The buttons that can be mapped, in the order Settings lists their functions. */
        val BUTTONS: List<Int> = JobMap.BUTTONS

        /** Each button's function out of the box, in the same order as [BUTTONS]: what Settings calls them (see Jobs.kt). */
        val NAMES: List<String> = Job.MAPPABLE.map { it.label }

        /** A little more about each function, for its row (same order). */
        val DETAILS: List<String> = Job.MAPPABLE.map { it.hint }

        /** The badge for each mappable button ({X} in hints), and the other way round. */
        val KEYS: Map<ControllerButton, Int> = mapOf(
            ControllerButton.A to KeyEvent.KEYCODE_BUTTON_A, ControllerButton.B to KeyEvent.KEYCODE_BUTTON_B,
            ControllerButton.X to KeyEvent.KEYCODE_BUTTON_X, ControllerButton.Y to KeyEvent.KEYCODE_BUTTON_Y,
            ControllerButton.L1 to KeyEvent.KEYCODE_BUTTON_L1, ControllerButton.R1 to KeyEvent.KEYCODE_BUTTON_R1,
            ControllerButton.L2 to KeyEvent.KEYCODE_BUTTON_L2, ControllerButton.R2 to KeyEvent.KEYCODE_BUTTON_R2,
            ControllerButton.SELECT to KeyEvent.KEYCODE_BUTTON_SELECT, ControllerButton.START to KeyEvent.KEYCODE_BUTTON_START,
            ControllerButton.L3 to KeyEvent.KEYCODE_BUTTON_THUMBL, ControllerButton.R3 to KeyEvent.KEYCODE_BUTTON_THUMBR
        )
        val BUTTON_OF: Map<Int, ControllerButton> = KEYS.entries.associate { (b, k) -> k to b }

        fun name(job: Int): String = NAMES.getOrNull(BUTTONS.indexOf(job)) ?: "?"

        /** "{L1}": a button as a hint badge. */
        fun badge(code: Int): String = BUTTON_OF[code]?.let { "{${it.name}}" } ?: "?"

        /** The names of Settings' rows: the job's own name, so a button is never called two things (also what Find looks for). */
        fun rowTitle(job: Int): String = name(job)
        /** Under the Buttons tab's list: puts this controller's jobs back on their own buttons. */
        const val RESET_ROW = "Put all back"
        /** The old rows were called "Delete button" (a job's name and the word button); Find still knows them by that. */
        fun oldRowTitle(job: Int): String = "${name(job)} button"
        const val OLD_RESET_ROW = "Reset button mapping"

        /** Everyday words for Find, by row name (merged into SettingsFind.WORDS). */
        val FIND_WORDS: Map<String, String> = Job.MAPPABLE.associate {
            rowTitle(it.defaultButton!!) to "remap rebind assign map mapping controls button ${oldRowTitle(it.defaultButton!!)} ${it.alsoCalled}".trim()   // old words (Backspace, Resize) still find it
        } + (RESET_ROW to "remap rebind reassign undo default buttons mapping controls reset buttons this controller put back button mapping")

        /** A shuffle among [BUTTONS], unmoved buttons left out; nothing moved when [map] isn't one. */
        private fun of(map: Map<Int, Int>): ButtonRemap {
            val moved = map.filter { (k, v) -> k != v }
            val valid = moved.keys.all { it in BUTTONS } && moved.values.all { it in BUTTONS } &&
                moved.keys == moved.values.toSet()
            if (!valid) return ButtonRemap()
            // button -> job code, as job -> button
            return ButtonRemap(JobMap.of(BUTTONS.associate { b -> Job.ofRole(map[b] ?: b)!! to b }))
        }

        /** Reads [save]'s text (the old global format). Anything odd (a made-up code, a duplicate, half a swap) reads as nothing moved. */
        fun parse(s: String?): ButtonRemap {
            if (s.isNullOrBlank()) return ButtonRemap()
            return runCatching {
                val pairs = s.split(",").map { e ->
                    val (b, j) = e.split(":"); b.trim().toInt() to j.trim().toInt()
                }
                if (pairs.map { it.first }.toSet().size != pairs.size) ButtonRemap() else of(pairs.toMap())
            }.getOrDefault(ButtonRemap())
        }

        /** A job map as the old view (for the global setting). */
        fun of(map: JobMap): ButtonRemap = ButtonRemap(map)

        // The keyboard asks on every press: the same text gives the same answer without parsing it again.
        @Volatile private var cachedText: String = ""
        @Volatile private var cached: ButtonRemap = ButtonRemap()

        fun cachedParse(s: String): ButtonRemap {
            if (s == cachedText) return cached
            return parse(s).also { cached = it; cachedText = s }
        }
    }
}
