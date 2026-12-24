package com.example.gridime

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/**
 * The guard (1.4): whatever the mode, the controller and the mapping, the keyboard can always be used.
 * For every allowed combination of modes, on every kind of controller, with a spread of mappings:
 * - every job that exists can be done: by a button the controller really has (after "Your buttons" has turned its
 *   presses into jobs), or by a key on the screen that Lean keys hasn't hidden
 * - no button does two jobs, and no job sits on two buttons
 * - Lean keys only hides a key whose job has a button right now, and only on a controller that really has that button
 * No Android needed: it runs on the plain rules.
 */
class JobReachabilityTest {
    private val L1 = KeyEvent.KEYCODE_BUTTON_L1; private val R1 = KeyEvent.KEYCODE_BUTTON_R1
    private val L2 = KeyEvent.KEYCODE_BUTTON_L2; private val R2 = KeyEvent.KEYCODE_BUTTON_R2
    private val X = KeyEvent.KEYCODE_BUTTON_X; private val Y = KeyEvent.KEYCODE_BUTTON_Y
    private val START = KeyEvent.KEYCODE_BUTTON_START

    /** A kind of controller: what its buttons send, and how "Your buttons" reads its four face buttons. */
    private class Style(val name: String, val kind: InputKind, val setup: FaceSetup, val presses: List<Int>, val missing: Set<Int> = emptySet())

    private val padButtons = listOf(L1, R1, L2, R2, KeyEvent.KEYCODE_BUTTON_SELECT, START, KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR)
    private val dpad = listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)
    private fun pad(name: String, setup: FaceSetup) = Style(name, InputKind.PAD, setup, setup.sends + padButtons + dpad)

    private val styles = listOf(
        pad("xbox", FaceSetup()),
        pad("playstation (sends the same codes; only the badges differ)", FaceSetup()),
        pad("nintendo: sends the printed letters, the right button types", FaceSetup.fromOld(swap = true, typeOnRight = true)),
        pad("nintendo layout positions: right types, bottom closes", FaceSetup(select = FaceSetup.RIGHT, close = FaceSetup.BOTTOM)),
        pad("numbered buttons (BUTTON_1..4), top types", FaceSetup(sends = (KeyEvent.KEYCODE_BUTTON_1..KeyEvent.KEYCODE_BUTTON_4).toList(), select = FaceSetup.TOP, close = FaceSetup.LEFT)),
        Style("small pad: no stick clicks", InputKind.PAD, FaceSetup(), FaceSetup().sends + padButtons + dpad - STICK_CLICKS, STICK_CLICKS),
        Style("remote", InputKind.REMOTE, FaceSetup(), dpad + KeyEvent.KEYCODE_DPAD_CENTER + KeyEvent.KEYCODE_BACK),
        Style("touch / no controller", InputKind.TOUCH, FaceSetup(), emptyList()),
    )

    private val seeded = Random(1_4_0)
    private fun randomMap(): JobMap {
        var m = JobMap.DEFAULT
        repeat(1 + seeded.nextInt(12)) { m = m.with(Job.MAPPABLE[seeded.nextInt(12)], JobMap.BUTTONS[seeded.nextInt(12)]) }
        return m
    }

    /** The mappings to try: the default, the kinds of swap people make (PR #4: Delete on LB, triggers swapped...) and seeded random ones. */
    private val maps: List<Pair<String, JobMap>> = listOf(
        "default" to JobMap.DEFAULT,
        "delete on LB" to JobMap.DEFAULT.with(Job.DELETE, L1),
        "triggers swapped" to JobMap.DEFAULT.with(Job.SYMBOLS, R2),
        "enter on Y" to JobMap.DEFAULT.with(Job.ENTER, Y),
        "space on RB, delete on RT" to JobMap.DEFAULT.with(Job.SPACE, R1).with(Job.DELETE, R2),
        "type on LB, close on RB" to JobMap.DEFAULT.with(Job.TYPE, L1).with(Job.CLOSE, R1),
        "everything reversed" to JobMap.BUTTONS.let { b -> Job.MAPPABLE.zip(b.reversed()).fold(JobMap.DEFAULT) { m, (j, btn) -> m.with(j, btn) } },
    ) + (1..30).map { "random $it" to randomMap() }

    /** What a person can do without a controller: tap a key, or Android's own back. */
    private fun hasKey(job: Job) = job.screenKey != null || job.screenTool != null || job == Job.TYPE || job == Job.CLOSE

    @Test fun everyJobCanAlwaysBeDone() {
        var checked = 0
        for (style in styles) for (modes in ModeTable.allowedFor(style.kind)) for (preset in TwoStickPreset.values()) {
            if (!modes.twoStick && preset != TwoStickPreset.TRIGGERS) continue
            val m = modes.copy(preset = preset)
            for ((mapName, base) in maps) {
                val where = "${style.name} / $m / $mapName"
                if (modes.twoStick && style.missing.isNotEmpty()) continue        // two sticks need two sticks
                val map = base.without(style.missing).forMode(m)
                val hidden = hiddenKeys(map, m) { it !in style.missing }
                // A press as the keyboard reads it: the controller's setup first (FaceSetup.job), then the map.
                val done = style.presses.mapNotNull { map.jobFor(style.setup.job(it)) }.toSet()

                // A remote or a touch screen has no cursor buttons or sticks: what needs a controller isn't asked of them.
                for (job in Job.values().filter { it.activeIn(m) && (style.kind == InputKind.PAD || !it.padOnly) }) {
                    if (map.buttonFor(job) in style.missing) { assertEquals("$where: only a stick click's own job goes without", job.defaultButton, map.buttonFor(job)); if (job == Job.KEYBOARD_SIZE) continue }   // it is in Settings too
                    val byButton = job in done
                    val byKey = !job.padOnly && hasKey(job) && job.screenKey !in hidden
                    assertTrue("$where: ${job.label} has no way to be done", byButton || byKey)
                    if (style.kind == InputKind.PAD && !hasKey(job)) assertTrue("$where: ${job.label} needs a button", byButton)
                }

                // Lean keys: only a key whose job a button really does here
                if (!m.leanKeys) assertTrue("$where: nothing hidden without Lean keys", hidden.isEmpty())
                for (key in hidden) {
                    val jobs = Job.values().filter { it.screenKey == key }
                    assertTrue("$where: $key hidden but no job behind it", jobs.isNotEmpty())
                    for (job in jobs) {
                        assertTrue("$where: $key hidden but ${job.label} has no button", map.buttonFor(job) != null)
                        assertTrue("$where: $key hidden but this controller can't press ${job.label}", job in done)
                    }
                }
                if (style.kind != InputKind.PAD) assertTrue("$where: Lean keys never off a pad", !m.leanKeys)

                // No button does two jobs, no job is on two buttons
                val buttons = Job.values().mapNotNull { map.buttonFor(it) }
                assertEquals("$where: a button does two jobs", buttons.size, buttons.toSet().size)
                for (job in Job.values()) map.buttonFor(job)?.let { assertEquals("$where: ${job.label}", job, map.jobFor(it)) }
                if (style.kind == InputKind.PAD) {
                    val jobsByPress = (style.setup.sends + padButtons - style.missing).map { map.jobFor(style.setup.job(it)) }
                    assertEquals("$where: two buttons do one job", jobsByPress.size, jobsByPress.toSet().size)
                }
                checked++
            }
        }
        println("JobReachabilityTest: $checked combinations checked (styles x allowed modes x mappings)")
        assertTrue("it really looked at a lot", checked > 2000)
    }

    @Test fun twoStickKeepsTheMappingsOtherJobs() {
        // A person's own choices for jobs the preset doesn't place survive two-stick, unless the preset needs their button.
        val own = JobMap.DEFAULT.with(Job.ENTER, Y).with(Job.SELECT_TEXT, X)
        val two = own.forMode(Modes(split = true, twoStick = true))
        assertEquals("Select text stays where it was put", X, two.buttonFor(Job.SELECT_TEXT))
        assertTrue("Enter lost Y to Symbols, so it took a free button", two.buttonFor(Job.ENTER) != Y && two.buttonFor(Job.ENTER) != null)
    }
}
