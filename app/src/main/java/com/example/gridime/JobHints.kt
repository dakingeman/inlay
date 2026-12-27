package com.example.gridime

/**
 * "No screen names a button itself" (1.4). Every place that tells the user which button does a keyboard job asks here,
 * and so follows the job map of the controller in hand, the moment it changes.
 *
 * Words are written as templates, never as button names:
 * - `{job:delete}` (or [t]) is the badge of the button that does Delete now; `{job:select_text*2}` presses it twice.
 * - `{name:shift}` (or [n]) is that button's printed name in the icons the player picked ("RT", "R2", "ZR").
 * [fill] turns a template into badge tokens ("{L1}") and names; HintText.parse does it for every hint, so any text that
 * is parsed already follows. Tokens such as {A} that are written out belong only to Settings' and the tour's own
 * navigation (NoScreenNamesAButtonTest keeps that list short).
 *
 * The controller in hand is the last one pressed (ButtonRoles.setupFor tells [inHand]); a controller with no map of
 * its own starts from the old global mapping (KeyboardSettings.jobMapFor). Views that show buttons [listen] and redraw
 * when the map in hand changes, whether a button was mapped or another controller was picked up.
 */
object JobHints {
    private var settings: KeyboardSettings = KeyboardSettings()

    /** The lasting name of the controller in hand, or null (none pressed yet, or one with no name: the old global mapping). */
    @Volatile var controller: String? = null
        private set

    private var cachedFor: List<Any?>? = null
    private var cached: JobMap = JobMap.DEFAULT

    /**
     * Settings says two-stick typing is on and can work here, so its words and pictures show the buttons as that lays them out.
     * Only while Settings is in front: the tour and What's new teach on a normal keyboard.
     */
    var twoStick = false
        get() = field && settings.twoStickLacks(controller) == null       // not with a controller that can't
        set(v) { val before = map; field = v; if (map != before) tell() }

    /** The map of the controller in hand, as its buttons work right now. */
    val map: JobMap
        get() {
            val key = listOf(settings.jobMaps, settings.buttonRemap, controller, twoStick, settings.twoStickPreset)
            if (cachedFor != key) { cached = if (twoStick) settings.twoStickMapFor(controller) else settings.jobMapFor(controller); cachedFor = key }
            return cached
        }

    /** Does what you hold have sticks ([Controls])? Told by the screen in front, with the settings: some software claims clicks that aren't there. */
    @Volatile var sticks = true

    /** Has [job] a button here? Without one its hint doesn't name any: Enter is called by its key. */
    fun has(job: Job): Boolean = map.buttonFor(job).let { it != null && it !in ButtonRoles.missing(controller) && (sticks || it !in STICK_CLICKS) }

    /** The icons the player picked (names follow them). */
    val style: ButtonStyle get() = settings.shownButtonStyle

    // Held weakly: a screen keeps its own listener in a field, so it is heard for as long as the screen lives and never keeps it alive.
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<java.lang.ref.WeakReference<() -> Unit>>()
    fun listen(l: () -> Unit) { if (listeners.none { it.get() === l }) listeners.add(java.lang.ref.WeakReference(l)) }
    fun unlisten(l: () -> Unit) { listeners.removeAll { it.get() == null || it.get() === l } }

    /** Settings changed (a button was mapped, reset, restored): redraw if the map in hand is a different one. */
    fun apply(s: KeyboardSettings) {
        val before = map
        settings = s
        if (map != before) tell()
    }

    /** A press came from the controller with this lasting name (null: not one we can name; the one in hand stays). */
    fun inHand(descriptor: String?) {
        if (descriptor == null || descriptor == controller) return
        val before = map; val lacked = ButtonRoles.missing(controller); val twoSticks = ButtonRoles.hasRightStick(controller)
        controller = descriptor
        // the same map, but other buttons (or sticks) to do it with
        if (map != before || ButtonRoles.missing(descriptor) != lacked || ButtonRoles.hasRightStick(descriptor) != twoSticks) tell()
    }

    /** A screen that is gone must never stop the others from redrawing. */
    private fun tell() = listeners.forEach { ref -> ref.get()?.let { runCatching(it) } }

    /** For a check: forget the controller in hand and what was applied. */
    internal fun resetForCheck() { controller = null; settings = KeyboardSettings(); twoStick = false; sticks = true; cachedFor = null; listeners.clear() }

    /** For a check: the controller in hand, set directly (no listeners are told). */
    internal fun setControllerForCheck(descriptor: String?) { controller = descriptor }

    /** The right stick: its pushes move the text cursor and aren't a job a button can take, so they are named here once. */
    const val RIGHT_STICK = "{R3}"

    // ---- Templates -----------------------------------------------------------------------------------------------

    /** The template for the button that does [job] ([presses] times in a row: Select text twice). */
    fun t(job: Job, presses: Int = 1): String = "{job:${job.id}${if (presses > 1) "*$presses" else ""}}"

    /** The template for a combination: the held job, a plus, the job pressed ("{job:shift} + {job:delete}"). */
    fun t(combo: Combo): String = "${t(combo.held)} + ${t(combo.then)}"

    /** Two combinations that share their held button, pressed one or the other ("Hold Shift + Cursor left, Cursor right"). */
    fun t(a: Combo, b: Combo): String = "${t(a.held)} + ${t(a.then)} ${t(b.then)}"

    /** The template for a job's printed name. */
    fun n(job: Job): String = "{name:${job.id}}"

    private val jobToken = Regex("""\{job:([a-z_]+)(?:\*(\d))?\}""")
    private val nameToken = Regex("""\{name:([a-z_]+)\}""")

    /** Templates turned into badge tokens and names, for the controller in hand. Text without templates comes back as it is. */
    fun fill(text: String): String {
        if ('{' !in text) return text
        val m = map
        val st = style
        return text.replace(jobToken) { r ->
            val job = Job.ofId(r.groupValues[1])
            if (job == Job.ENTER && !has(job)) return@replace job.label
            val button = job?.let { m.buttonFor(it) }
            if (button == android.view.KeyEvent.KEYCODE_DPAD_LEFT) return@replace "{DLEFT}"      // two-stick: the cursor's buttons
            if (button == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) return@replace "{DRIGHT}"
            val name = button?.let { ButtonRemap.BUTTON_OF[it] }?.name
            if (name == null) "" else "{$name${r.groupValues[2].takeIf { it.isNotEmpty() }?.let { "x$it" } ?: ""}}"
        }.replace(nameToken) { r -> Job.ofId(r.groupValues[1])?.let { name(it, m, st) } ?: "" }
    }

    // ---- Names and picture keys ----------------------------------------------------------------------------------

    /** The button now doing [job], as the badge names it (A, L1, R3...), or null. */
    fun button(job: Job): ControllerButton? = map.buttonFor(job)?.let { ButtonRemap.BUTTON_OF[it] }

    /** The printed name of the button doing [job] now, in the player's icons: "X", "Square", "LB", "ZL". */
    fun name(job: Job): String = name(job, map, style)

    private fun name(job: Job, m: JobMap, st: ButtonStyle): String =
        if (job == Job.ENTER && !has(job)) job.label else m.buttonFor(job)?.let { ButtonRemap.BUTTON_OF[it] }?.let { printed(it, st) } ?: job.label

    /** A badge's printed name in the player's icons ({A} is the button you really press: "A", "Cross", "B"...). */
    fun printed(b: ControllerButton, st: ButtonStyle = style): String {
        return when (b) {
            ControllerButton.A, ControllerButton.B, ControllerButton.X, ControllerButton.Y -> {
                val at = ButtonRoles.position(b)       // the badge shows the button you really press
                when (st) {
                    ButtonStyle.XBOX -> at.name
                    ButtonStyle.PLAYSTATION -> when (at) { ControllerButton.A -> "Cross"; ControllerButton.B -> "Circle"; ControllerButton.X -> "Square"; else -> "Triangle" }
                    ButtonStyle.SWITCH -> when (at) { ControllerButton.A -> "B"; ControllerButton.B -> "A"; ControllerButton.X -> "Y"; else -> "X" }
                }
            }
            ControllerButton.L1 -> when (st) { ButtonStyle.XBOX -> "LB"; ButtonStyle.PLAYSTATION -> "L1"; ButtonStyle.SWITCH -> "L" }
            ControllerButton.R1 -> when (st) { ButtonStyle.XBOX -> "RB"; ButtonStyle.PLAYSTATION -> "R1"; ButtonStyle.SWITCH -> "R" }
            ControllerButton.L2 -> when (st) { ButtonStyle.XBOX -> "LT"; ButtonStyle.PLAYSTATION -> "L2"; ButtonStyle.SWITCH -> "ZL" }
            ControllerButton.R2 -> when (st) { ButtonStyle.XBOX -> "RT"; ButtonStyle.PLAYSTATION -> "R2"; ButtonStyle.SWITCH -> "ZR" }
            ControllerButton.L3 -> "L3"
            ControllerButton.R3 -> "R3"
            ControllerButton.SELECT -> when (st) { ButtonStyle.XBOX -> "View"; ButtonStyle.PLAYSTATION -> "Create"; ButtonStyle.SWITCH -> "Minus" }
            ControllerButton.START -> "Start"
        }
    }

    /**
     * The device picture's name for the button that does the job [key] means out of the box ("RT" is Shift's own
     * button; with Shift on LB this is "LB"). Anything that isn't a mappable job's button comes back as it is.
     */
    fun key(key: String): String {
        val code = ButtonRemap.KEYS.entries.firstOrNull { DevicePicture.keyFor(it.key) == key }?.value ?: return key
        val job = Job.ofRole(code) ?: return key
        return map.buttonFor(job)?.let { DevicePicture.keyFor(it) } ?: key
    }

    /** The badge the keyboard draws for the job whose button is [shown] (the other way round from the map: a pressed button's job). */
    fun jobButton(shown: ControllerButton): ControllerButton {
        val code = ButtonRemap.KEYS[shown] ?: return shown
        return ButtonRemap.BUTTON_OF[map.role(code)] ?: shown
    }

    /** The other way: the picture's name for a pressed button, as the job it does ("LB" with Delete on LB is "X"). */
    fun jobKey(key: String): String {
        val code = ButtonRemap.KEYS.entries.firstOrNull { DevicePicture.keyFor(it.key) == key }?.value ?: return key
        return DevicePicture.keyFor(map.role(code)) ?: key
    }
}
