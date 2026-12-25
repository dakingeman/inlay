package com.example.gridime

/**
 * Modes (1.4): switches on the job map, not forks of the keyboard. Each one changes which jobs sit on which buttons
 * or which keys are drawn; the keyboard stays one keyboard. Only the data and the rules live here for now: what each
 * mode does on screen comes later.
 *
 * - Split: the keyboard in two halves (the Split setting).
 * - Lean keys: keys whose job already has a button are left off the screen.
 * - Two-stick: both sticks aim, a trigger types each half (needs Split). See [TwoStickPreset].
 * - Desktop keys: the extra keys a desktop needs.
 * - TV mode: the big-screen layout.
 */
data class Modes(
    val split: Boolean = false,
    val leanKeys: Boolean = false,
    val twoStick: Boolean = false,
    val desktopKeys: Boolean = false,
    val tvMode: Boolean = false,
    /** Which two-stick layout (only matters while [twoStick] is on). */
    val preset: TwoStickPreset = TwoStickPreset.BUMPERS,
) {
    companion object {
        /** Every on/off combination of the five switches (32), in a steady order. */
        val ALL: List<Modes> = (0 until 32).map {
            Modes(split = it and 1 != 0, leanKeys = it and 2 != 0, twoStick = it and 4 != 0, desktopKeys = it and 8 != 0, tvMode = it and 16 != 0)
        }
    }
}

/** The two ways to lay out two-stick: what types, and what the other buttons do. */
enum class TwoStickPreset(val hint: String) {
    /** LT types the left half, RT the right half; LB delete, RB space, L3 shift, R3 take suggestion, Y symbols. */
    TRIGGERS("Shift, Delete and Space move to other buttons"),
    /** LB and RB type, the D-pad moves the text cursor; every other button does what it always does. */
    BUMPERS("Every other button stays where it was"),
}

/** What is plugged in, as far as modes care: a pad with buttons, a TV remote (D-pad, OK, Back) or a touch screen. */
enum class InputKind { PAD, REMOTE, TOUCH }

/**
 * Which combinations of modes are offered, for each kind of input. Everything else is "not offered" (Settings greys
 * the switch out and says why); nothing is ever half on.
 *
 * Rules:
 * - Two-stick needs Split (one stick for each half).
 * - TV mode and two-stick never go together.
 * - Lean keys and two-stick need buttons: never on a remote or a touch screen.
 */
object ModeTable {
    class Row(val modes: Modes, val kind: InputKind, val allowed: Boolean, val why: String?)

    fun why(modes: Modes, kind: InputKind): String? = when {
        modes.twoStick && !modes.split -> "Two-stick needs Split"
        modes.twoStick && modes.tvMode -> "Two-stick doesn't work in TV mode"
        modes.twoStick && kind != InputKind.PAD -> "Two-stick needs a controller"
        modes.leanKeys && kind != InputKind.PAD -> "Fewer keys needs a controller"
        else -> null
    }

    fun allowed(modes: Modes, kind: InputKind): Boolean = why(modes, kind) == null

    /** All 32 combinations for [kind], each allowed or not offered. */
    fun rows(kind: InputKind): List<Row> = Modes.ALL.map { Row(it, kind, allowed(it, kind), why(it, kind)) }

    fun allowedFor(kind: InputKind): List<Modes> = Modes.ALL.filter { allowed(it, kind) }
}

/**
 * The keys Lean keys leaves off the screen: those whose job has a button right now (Symbols, Space, Shift, Delete,
 * Enter, the layout-switch key). Empty unless Lean keys is on. [map] should be the one for the mode ([JobMap.forMode]).
 * A key goes only when its job has a button right now ([JobMap.buttonFor]) and [has] says the controller really has
 * that button (ButtonRoles.missing; everything is assumed to be there for a controller it can't tell). Never a key whose
 * job has no button: the key stays so the job can still be done.
 */
fun hiddenKeys(map: JobMap, modes: Modes, has: (Int) -> Boolean = { true }): Set<KeyType> =
    if (!modes.leanKeys) emptySet()
    else Job.values().filter { job -> job.screenKey != null && map.buttonFor(job)?.let(has) == true }
        .mapNotNull { it.screenKey }.toSet()
