package com.example.gridime

import android.view.KeyEvent

/**
 * Every keyboard job, defined once (1.4). The keyboard, Settings, the tour and the hints all read this list and the
 * [JobMap], so no screen has to name a button itself: it asks which button does a job right now.
 *
 * One name per job, used everywhere: Type, Close, Delete (not Backspace), Space, Cursor left, Cursor right, Symbols,
 * Shift, Select text, Enter, Change size (not Resize), Take suggestion. The old words stay as Find synonyms.
 *
 * - [id] is what gets saved. It never changes, even if the name does.
 * - [defaultButton] is the button that does the job out of the box (null: none until a mode gives it one).
 *   For the twelve mappable jobs it also doubles as the job's code inside the keyboard (see [JobMap.role]).
 * - [mappable]: the player can move it to another button. The D-pad and the two-stick halves are fixed.
 * - [screenKey] / [screenTool]: the on-screen key that does the same job (Lean keys hides it once a button has the job).
 * - [padOnly]: needs a controller. A touch screen or a remote has no way to do it, and that's fine.
 */
enum class Job(
    val id: String,
    val label: String,
    val hint: String,
    val defaultButton: Int?,
    val mappable: Boolean,
    val screenKey: KeyType? = null,
    val screenTool: Tool? = null,
    val padOnly: Boolean = false,
    /** Old or everyday words that should still find the job in Settings' Find. */
    val alsoCalled: String = "",
) {
    TYPE("type", "Type", "Types the key. Hold for accents", KeyEvent.KEYCODE_BUTTON_A, true),
    CLOSE("close", "Close", "Closes the keyboard, select mode or clipboard", KeyEvent.KEYCODE_BUTTON_B, true),
    DELETE("delete", "Delete", "Deletes. Hold to speed up", KeyEvent.KEYCODE_BUTTON_X, true,
        screenKey = KeyType.DELETE, alsoCalled = "backspace erase"),
    SPACE("space", "Space", "Types a space", KeyEvent.KEYCODE_BUTTON_Y, true, screenKey = KeyType.SPACE),
    CURSOR_LEFT("cursor_left", "Cursor left", "Moves the cursor left. Hold to repeat", KeyEvent.KEYCODE_BUTTON_L1, true, padOnly = true),
    CURSOR_RIGHT("cursor_right", "Cursor right", "Moves the cursor right. Hold to repeat", KeyEvent.KEYCODE_BUTTON_R1, true, padOnly = true),
    SYMBOLS("symbols", "Symbols", "Press for symbols, hold for quick ones", KeyEvent.KEYCODE_BUTTON_L2, true, screenKey = KeyType.LAYER),
    SHIFT("shift", "Shift", "A capital, caps lock, or more symbols", KeyEvent.KEYCODE_BUTTON_R2, true, screenKey = KeyType.SHIFT),
    SELECT_TEXT("select_text", "Select text", "Starts selecting. Twice selects all", KeyEvent.KEYCODE_BUTTON_SELECT, true, screenTool = Tool.SELECT),
    ENTER("enter", "Enter", "New line, Go or Send. Hold to send", KeyEvent.KEYCODE_BUTTON_START, true, screenKey = KeyType.ENTER, alsoCalled = "send message chat new line"),
    KEYBOARD_SIZE("keyboard_size", "Change size", "Cycles normal, large, largest", KeyEvent.KEYCODE_BUTTON_THUMBL, true,
        padOnly = true, alsoCalled = "resize keyboard size"),
    TAKE_SUGGESTION("take_suggestion", "Take suggestion", "Types the first suggested word", KeyEvent.KEYCODE_BUTTON_THUMBR, true, screenTool = Tool.WORD),

    // Not on a button out of the box. Two-stick gives the halves their triggers (see Modes.kt), and the D-pad is never moved.
    TYPE_LEFT_HALF("type_left_half", "Type left half", "Types the key aimed with the left stick", null, false, padOnly = true),
    TYPE_RIGHT_HALF("type_right_half", "Type right half", "Types the key aimed with the right stick", null, false, padOnly = true),
    MOVE_HIGHLIGHT("move_highlight", "Move highlight", "Moves the highlight across the keys", null, false, padOnly = true);

    /** True when the job exists in [modes] (the two-stick halves only in two-stick). */
    fun activeIn(modes: Modes): Boolean = when (this) { TYPE_LEFT_HALF, TYPE_RIGHT_HALF -> modes.twoStick; else -> true }

    /** The code the keyboard acts on for this job (mappable jobs only): the code of the button that has it out of the box. */
    val role: Int? get() = if (mappable) defaultButton else null

    companion object {
        /** The twelve jobs a button can be given, in the order Settings lists them. */
        val MAPPABLE: List<Job> = values().filter { it.mappable }

        /** The job whose code inside the keyboard is [code] (a button's out-of-the-box code), or null. */
        fun ofRole(code: Int): Job? = MAPPABLE.firstOrNull { it.defaultButton == code }

        fun ofId(id: String): Job? = values().firstOrNull { it.id == id }
    }
}

/**
 * Combinations that follow the mapping: a job held, then another job pressed. "Undo" is Shift held and Delete pressed
 * (RT + X out of the box); with Delete on LB it is RT + LB, with no extra work. [JobMap.buttonsFor] gives the pair.
 * Kept as a table so the Button guide, the hints and the tests can all read the same list.
 */
enum class Combo(val label: String, val held: Job, val then: Job) {
    CAPITAL("Capital letter", Job.SHIFT, Job.TYPE),
    UNDO("Undo", Job.SHIFT, Job.DELETE),
    NEXT_ACCENT("Next accent", Job.SHIFT, Job.SPACE),
    JUMP_WORD_LEFT("Jump word left", Job.SHIFT, Job.CURSOR_LEFT),
    JUMP_WORD_RIGHT("Jump word right", Job.SHIFT, Job.CURSOR_RIGHT),
    NEXT_LANGUAGE("Next language", Job.SHIFT, Job.SYMBOLS),
    QUICK_SYMBOL("Quick symbol", Job.SYMBOLS, Job.TYPE),
    SWITCH_WAY("Switch how you type", Job.SHIFT, Job.KEYBOARD_SIZE),
    ;
}
