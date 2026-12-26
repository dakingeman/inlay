package com.example.gridime

import android.view.KeyEvent

/**
 * Face buttons by position, whatever the device reports.
 *
 * Android's rule: BUTTON_A is the bottom face button, B the right, X the left, Y the top, whatever is
 * printed on them. Inlay is built on that rule. Some handhelds can be set to a Nintendo button layout
 * and then report by the printed letter instead (a Retroid Pocket 6 in its retro style: the right
 * button, printed A, sends BUTTON_A). Every press then lands on the opposite partner: left <-> top,
 * right <-> bottom, in every button style (Retroid report and video, 1 Nov 2026).
 *
 * With "Swap A/B and X/Y" on, each press is turned back into its position once, as it arrives, so
 * the keyboard, Settings, the tour and Try your buttons all see positions again. Only the four face
 * buttons change; nothing else, and never what other apps receive.
 */
object FaceButtons {

    /** A press as the job Inlay acts on, by the setup of the controller it came from (one lookup: [ButtonRoles]). */
    fun code(keyCode: Int, deviceId: Int): Int = ButtonRoles.setupFor(deviceId).job(keyCode)

    /** The same event as its job (the event itself when nothing changes). */
    fun event(event: KeyEvent): KeyEvent {
        val mapped = code(event.keyCode, event.deviceId)
        if (mapped == event.keyCode) return event
        return KeyEvent(
            event.downTime, event.eventTime, event.action, mapped, event.repeatCount, event.metaState,
            event.deviceId, event.scanCode, event.flags, event.source
        )
    }

    /** The old two switches (Swap, Type with: Right), as a setup: kept for checks and for moving old settings across. */
    fun code(keyCode: Int, swap: Boolean, typeOnRight: Boolean = ButtonRoles.typeOnRight): Int =
        FaceSetup.fromOld(swap, typeOnRight).job(keyCode)
}

/**
 * Each controller's button setup (1.3, ButtonSetup.kt): where its four face buttons are and which one selects,
 * closes, deletes and is space. Everywhere else in Inlay, ControllerButton.A, {A} and "A" mean the job (select) and
 * B, X, Y the jobs close, delete, space. Only three things deal in positions, and they ask [position]: the badge
 * drawing ({A} shows the button you really press), the controller picture and the Konami Code.
 *
 * Kept small and fast: the setups are read from settings once ([apply]); a press looks up its controller in a tiny
 * cache, then its job in a four-entry list. A controller without its own setup uses the last one made.
 */
object ButtonRoles {
    /** The Settings row (Buttons tab). */
    const val ROW = "Button layout"
    /** Inside it: the setup itself. */
    const val SETUP = "Set up by pressing"

    /** The setup in use now (the last controller pressed): what the badges, the picture and Konami follow. */
    @Volatile var current: FaceSetup = FaceSetup()
        private set
    private var main: FaceSetup = FaceSetup()
    private var byController: Map<String, FaceSetup> = emptyMap()
    private val byDevice = java.util.concurrent.ConcurrentHashMap<Int, FaceSetup>()
    private val byName = java.util.concurrent.ConcurrentHashMap<Int, String>()      // a device's lasting name ("" = none), looked up once

    /** True when the right button selects (the tour's words follow it). */
    val typeOnRight: Boolean get() = current.select == FaceSetup.RIGHT

    fun apply(s: KeyboardSettings) {
        main = s.face; byController = s.faceByController; byDevice.clear(); byName.clear(); current = main
        JobHints.apply(s)                       // the job map in hand may have changed with the settings
    }

    /** The setup for a press from [deviceId]: its own if it was set up, otherwise the last one made. */
    fun setupFor(deviceId: Int): FaceSetup {
        val found = byDevice[deviceId] ?: run {
            val key = descriptor(deviceId)
            (key?.let { byController[it] } ?: main).also { byDevice[deviceId] = it }
        }
        current = found
        val name = byName.getOrPut(deviceId) { descriptor(deviceId) ?: "" }
        if (name.isNotEmpty()) JobHints.inHand(name)           // the screens show this controller's job map
        return found
    }

    /** A controller's lasting name (the same after a restart), or null for none. */
    fun descriptor(deviceId: Int): String? =
        if (deviceId <= 0) null else (descriptorOf ?: ::systemDescriptor)(deviceId)

    private fun systemDescriptor(deviceId: Int): String? = runCatching { android.view.InputDevice.getDevice(deviceId)?.descriptor }.getOrNull()

    /** For a check: stands in for Android's list of controllers. */
    internal var descriptorOf: ((Int) -> String?)? = null

    /**
     * The mappable buttons the controller with this lasting name doesn't have (stick clicks on a small pad, say). Only
     * what Android is sure of: a controller it can't find, or one that isn't a gamepad, is taken to have them all.
     * Face buttons are never listed (Your buttons decides what those send), and a trigger that only reports as an axis counts.
     */
    fun missing(descriptor: String?): Set<Int> {
        if (descriptor == null) return emptySet()
        missingFor?.let { return it(descriptor) }
        return missingBy[descriptor] ?: (systemMissing(descriptor) ?: return emptySet()).also { missingBy[descriptor] = it }
    }

    private val missingBy = java.util.concurrent.ConcurrentHashMap<String, Set<Int>>()

    private fun systemMissing(descriptor: String): Set<Int>? = runCatching {
        val pads = android.view.InputDevice.getDeviceIds().toList().mapNotNull { android.view.InputDevice.getDevice(it) }
            .filter { it.descriptor == descriptor && it.supportsSource(android.view.InputDevice.SOURCE_GAMEPAD) }
        if (pads.isEmpty()) return null
        val keys = JobMap.BUTTONS.filter { !FaceSetup.isFace(it) }.toIntArray()
        missingFrom(keys, pads.map { it.hasKeys(*keys) }) { axis -> pads.any { it.getMotionRange(axis) != null } }
    }.getOrNull()

    /** Of [keys], the ones no part of the controller has ([has]: each part's answer, in the order of [keys]), as a button or as a trigger's axis. */
    internal fun missingFrom(keys: IntArray, has: List<BooleanArray>, hasAxis: (Int) -> Boolean): Set<Int> =
        keys.filterIndexed { i, code ->
            has.none { it[i] } && !when (code) {
                KeyEvent.KEYCODE_BUTTON_L2 -> hasAxis(android.view.MotionEvent.AXIS_LTRIGGER) || hasAxis(android.view.MotionEvent.AXIS_BRAKE)
                KeyEvent.KEYCODE_BUTTON_R2 -> hasAxis(android.view.MotionEvent.AXIS_RTRIGGER) || hasAxis(android.view.MotionEvent.AXIS_GAS)
                else -> false
            }
        }.toSet()

    /** For a check: stands in for what Android says each controller lacks. */
    internal var missingFor: ((String) -> Set<Int>)? = null

    /**
     * Where this controller's right stick is, as its two axes, or null when it has none. Controllers don't agree: most use
     * Z / RZ, but some put the triggers there and the stick on RX / RY. Reading the wrong pair would turn a trigger press
     * into stick moves, so Z / RZ counts only when the triggers have their own axes, and otherwise RX / RY.
     */
    fun rightStick(device: android.view.InputDevice): IntArray? =
        rightStickFrom(device.hasKeys(KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2).all { it }) {
            device.getMotionRange(it, android.view.InputDevice.SOURCE_JOYSTICK) != null
        }

    /** [rightStick] from what Android says: the axes it [has], and whether its triggers are plain buttons ([triggerKeys]: a Switch Pro Controller). */
    internal fun rightStickFrom(triggerKeys: Boolean, has: (Int) -> Boolean): IntArray? {
        val ownTriggers = (has(android.view.MotionEvent.AXIS_LTRIGGER) && has(android.view.MotionEvent.AXIS_RTRIGGER)) ||
            (has(android.view.MotionEvent.AXIS_BRAKE) && has(android.view.MotionEvent.AXIS_GAS))
        return when {
            ownTriggers && has(android.view.MotionEvent.AXIS_Z) && has(android.view.MotionEvent.AXIS_RZ) ->
                intArrayOf(android.view.MotionEvent.AXIS_Z, android.view.MotionEvent.AXIS_RZ)
            has(android.view.MotionEvent.AXIS_RX) && has(android.view.MotionEvent.AXIS_RY) ->
                intArrayOf(android.view.MotionEvent.AXIS_RX, android.view.MotionEvent.AXIS_RY)
            // No trigger axes at all and no other stick: Z / RZ can't be the triggers when those are buttons
            triggerKeys && has(android.view.MotionEvent.AXIS_Z) && has(android.view.MotionEvent.AXIS_RZ) ->
                intArrayOf(android.view.MotionEvent.AXIS_Z, android.view.MotionEvent.AXIS_RZ)
            else -> null
        }
    }

    /** Whether the controller with this lasting name has a right stick. Like [missing], one Android can't tell about is taken to have it. */
    fun hasRightStick(descriptor: String?): Boolean {
        if (descriptor == null) return true
        hasRightStickFor?.let { return it(descriptor) }
        rightStickBy[descriptor]?.let { return it }
        val pads = runCatching {
            android.view.InputDevice.getDeviceIds().toList().mapNotNull { android.view.InputDevice.getDevice(it) }
                .filter { it.descriptor == descriptor && it.supportsSource(android.view.InputDevice.SOURCE_JOYSTICK) }
        }.getOrDefault(emptyList())
        if (pads.isEmpty()) return true
        return pads.any { rightStick(it) != null }.also { rightStickBy[descriptor] = it }
    }
    private val rightStickBy = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    /** For a check: stands in for what Android says about each controller's right stick. */
    internal var hasRightStickFor: ((String) -> Boolean)? = null

    /** The name the controller with this lasting name gives itself ("Xbox Wireless Controller"), or null when it isn't known. */
    fun nameOf(descriptor: String?): String? {
        if (descriptor == null) return null
        nameFor?.let { return it(descriptor) }
        return runCatching {
            android.view.InputDevice.getDeviceIds().asSequence().mapNotNull { id ->
                android.view.InputDevice.getDevice(id)?.takeIf { it.descriptor == descriptor }?.name
            }.firstOrNull()
        }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** For a check: stands in for Android's list of controllers' names. */
    internal var nameFor: ((String) -> String?)? = null

    /** True when this controller hasn't been set up but another one has (Settings offers it once). */
    fun isNewController(deviceId: Int): Boolean {
        if (byController.isEmpty()) return false
        val key = descriptor(deviceId) ?: return false
        return key !in byController
    }

    /** Where a job's button is, as a position: A bottom, B right, X left, Y top. */
    fun position(button: ControllerButton): ControllerButton {
        val job = when (button) {
            ControllerButton.A -> current.select; ControllerButton.B -> current.close
            ControllerButton.X -> current.delete; ControllerButton.Y -> current.space
            else -> return button
        }
        return when (job) { FaceSetup.BOTTOM -> ControllerButton.A; FaceSetup.RIGHT -> ControllerButton.B; FaceSetup.LEFT -> ControllerButton.X; else -> ControllerButton.Y }
    }

    /** The same for the picture's names ("A", "B", "RT"...). */
    fun position(key: String): String = when (key) {
        "A" -> position(ControllerButton.A).name; "B" -> position(ControllerButton.B).name
        "X" -> position(ControllerButton.X).name; "Y" -> position(ControllerButton.Y).name
        else -> key
    }

    /** For a check: the right button selects (true) or the usual setup (false). */
    internal fun setForCheck(on: Boolean) { current = FaceSetup.fromOld(false, on); main = current; byDevice.clear(); byName.clear(); byController = emptyMap() }
}
