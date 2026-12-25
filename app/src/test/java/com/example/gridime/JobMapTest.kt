package com.example.gridime

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The job map (JobMap.kt, Jobs.kt, Modes.kt):
 * - the default map is exactly today's wiring
 * - giving a job a button swaps, so every job stays on exactly one button; the D-pad never moves
 * - each controller has its own map: mapping A never changes B
 * - the old global mapping is every controller's starting point, and is never lost
 * - saved, read back and backed up; odd text reads as the default
 * - combos follow the mapping; the modes' rules and presets
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JobMapTest {
    private val A = KeyEvent.KEYCODE_BUTTON_A; private val B = KeyEvent.KEYCODE_BUTTON_B
    private val X = KeyEvent.KEYCODE_BUTTON_X; private val Y = KeyEvent.KEYCODE_BUTTON_Y
    private val L1 = KeyEvent.KEYCODE_BUTTON_L1; private val R1 = KeyEvent.KEYCODE_BUTTON_R1
    private val L2 = KeyEvent.KEYCODE_BUTTON_L2; private val R2 = KeyEvent.KEYCODE_BUTTON_R2
    private val SEL = KeyEvent.KEYCODE_BUTTON_SELECT; private val START = KeyEvent.KEYCODE_BUTTON_START
    private val L3 = KeyEvent.KEYCODE_BUTTON_THUMBL; private val R3 = KeyEvent.KEYCODE_BUTTON_THUMBR
    private val context get() = RuntimeEnvironment.getApplication()

    /** Today's wiring (1.3 plus Button mapping), written out by hand, not read from the code under test. */
    private val today = listOf(
        A to Job.TYPE, B to Job.CLOSE, X to Job.DELETE, Y to Job.SPACE, L1 to Job.CURSOR_LEFT, R1 to Job.CURSOR_RIGHT,
        L2 to Job.SYMBOLS, R2 to Job.SHIFT, SEL to Job.SELECT_TEXT, START to Job.ENTER, L3 to Job.KEYBOARD_SIZE, R3 to Job.TAKE_SUGGESTION)

    // ---- The list of jobs ---------------------------------------------------------------------------------------

    @Test fun everyJobIsDefinedOnce() {
        val all = Job.values().toList()
        assertEquals("ids are unique", all.size, all.map { it.id }.toSet().size)
        assertEquals("names are unique", all.size, all.map { it.label }.toSet().size)
        assertEquals(12, Job.MAPPABLE.size)
        assertEquals("the twelve names the owner chose",
            listOf("Type", "Close", "Delete", "Space", "Cursor left", "Cursor right", "Symbols", "Shift", "Select text", "Enter", "Change size", "Take suggestion"),
            Job.MAPPABLE.map { it.label })
        for (j in all) assertTrue("${j.label}: hint of 8 words or fewer", j.hint.split(" ").size <= 8)
        assertTrue("two-stick halves and Move highlight are not mappable", listOf(Job.TYPE_LEFT_HALF, Job.TYPE_RIGHT_HALF, Job.MOVE_HIGHLIGHT).none { it.mappable })
        assertTrue("no old words as names", all.none { "Backspace" in it.label || "Resize" in it.label })
    }

    @Test fun oldWordsStillFindTheRows() {
        assertTrue("backspace" in SettingsFind.WORDS.getValue(ButtonRemap.rowTitle(X)))
        assertTrue("resize" in SettingsFind.WORDS.getValue(ButtonRemap.rowTitle(L3)))
        assertEquals("Delete", ButtonRemap.rowTitle(X)); assertEquals("Change size", ButtonRemap.rowTitle(L3))
        assertTrue("the old row names still find them", "delete button" in SettingsFind.WORDS.getValue("Delete").lowercase())
    }

    // ---- The default map is today's wiring ----------------------------------------------------------------------

    @Test fun theDefaultMapIsTodaysWiring() {
        val m = JobMap.DEFAULT
        assertTrue(m.isDefault); assertEquals("", m.save())
        for ((code, job) in today) {
            assertEquals(job, m.jobFor(code)); assertEquals(code, m.buttonFor(job)); assertEquals("the keyboard acts on the same code", code, m.role(code))
        }
        for (d in listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT))
            assertEquals(Job.MOVE_HIGHLIGHT, m.jobFor(d)).also { assertEquals(d, m.role(d)) }
        assertEquals("a remote's OK types", Job.TYPE, m.jobFor(KeyEvent.KEYCODE_DPAD_CENTER)); assertEquals(KeyEvent.KEYCODE_DPAD_CENTER, m.role(KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals("a remote's Back closes", Job.CLOSE, m.jobFor(KeyEvent.KEYCODE_BACK)); assertEquals(KeyEvent.KEYCODE_BACK, m.role(KeyEvent.KEYCODE_BACK))
        assertNull(m.jobFor(KeyEvent.KEYCODE_BUTTON_MODE))
        assertNull("the halves have no button outside two-stick", m.buttonFor(Job.TYPE_LEFT_HALF))
        for (b in ControllerButton.values()) assertEquals(b, m.shownButton(b))
        assertEquals("the old view agrees", ButtonRemap(), ButtonRemap.of(m))
    }

    // ---- Swaps --------------------------------------------------------------------------------------------------

    @Test fun deleteOnLbSwapsWithCursorLeft() {
        val m = JobMap.DEFAULT.with(Job.DELETE, L1)
        assertEquals(L1, m.buttonFor(Job.DELETE)); assertEquals("X takes L1's job", X, m.buttonFor(Job.CURSOR_LEFT))
        assertEquals(Job.DELETE, m.jobFor(L1)); assertEquals(Job.CURSOR_LEFT, m.jobFor(X))
        assertEquals("the keyboard acts on delete's code for L1", X, m.role(L1)); assertEquals(L1, m.role(X))
        assertEquals(ControllerButton.L1, m.shownButton(ControllerButton.X)); assertEquals(ControllerButton.X, m.shownButton(ControllerButton.L1))
        assertEquals("delete:${L1},cursor_left:${X}".split(",").sorted(), m.save().split(",").sorted())
        assertTrue(!m.isDefault)
    }

    @Test fun everyJobStaysOnExactlyOneButton() {
        var m = JobMap.DEFAULT
        for (b in JobMap.BUTTONS) for (j in Job.MAPPABLE.reversed()) {
            m = m.with(j, b)
            assertEquals("after $j -> $b", j, m.jobFor(b)); assertEquals(b, m.buttonFor(j))
            assertEquals(JobMap.BUTTONS.toSet(), Job.MAPPABLE.map { m.buttonFor(it) }.toSet())
            for (job in Job.MAPPABLE) assertEquals(job, m.jobFor(m.buttonFor(job)!!))
        }
    }

    @Test fun swappingBackIsDefault() {
        val m = JobMap.DEFAULT.with(Job.DELETE, L1).with(Job.DELETE, X)
        assertTrue(m.isDefault); assertEquals("", m.save()); assertEquals(JobMap.DEFAULT, m)
    }

    @Test fun theDpadNeverMovesAndFixedJobsStay() {
        val m = JobMap.DEFAULT
        assertEquals(m, m.with(Job.MOVE_HIGHLIGHT, X)); assertEquals(m, m.with(Job.DELETE, KeyEvent.KEYCODE_DPAD_UP))
        assertEquals(m, m.with(Job.TYPE_LEFT_HALF, X)); assertEquals(m, m.with(Job.DELETE, KeyEvent.KEYCODE_BUTTON_MODE))
        assertEquals(Job.MOVE_HIGHLIGHT, m.with(Job.DELETE, L1).jobFor(KeyEvent.KEYCODE_DPAD_UP))
    }

    // ---- Per controller -----------------------------------------------------------------------------------------

    @Test fun mappingOneControllerNeverChangesAnother() {
        val a = JobMap.DEFAULT.with(Job.DELETE, L1)
        val s = KeyboardSettings().withJobMap(a, "pad-a")
        assertEquals(a, s.jobMapFor("pad-a"))
        assertTrue("B is untouched", s.jobMapFor("pad-b").isDefault)
        assertTrue("no controller name: untouched", s.jobMapFor(null).isDefault)
        val b = JobMap.DEFAULT.with(Job.SHIFT, L3)
        val both = s.withJobMap(b, "pad-b")
        assertEquals(a, both.jobMapFor("pad-a")); assertEquals(b, both.jobMapFor("pad-b"))
        assertEquals("changing A again leaves B alone", b, both.withJobMap(JobMap.DEFAULT, "pad-a").jobMapFor("pad-b"))
        assertTrue(both.withJobMap(JobMap.DEFAULT, "pad-a").jobMapFor("pad-a").isDefault)
    }

    @Test fun sixControllersAreRemembered() {
        var s = KeyboardSettings()
        for (i in 1..7) s = s.withJobMap(JobMap.DEFAULT.with(Job.DELETE, L1), "pad-$i")
        assertEquals(KeyboardSettings.MAX_CONTROLLERS, s.jobMapByController.size)
        assertTrue("the oldest went", "pad-1" !in s.jobMapByController); assertTrue("pad-7" in s.jobMapByController)
    }

    // ---- Migration ----------------------------------------------------------------------------------------------

    @Test fun theOldGlobalMappingIsEveryControllersStart() {
        val old = ButtonRemap().with(L1, X).with(L2, R2)
        val s = KeyboardSettings(buttonRemap = old.save())
        for (pad in listOf("pad-a", "pad-b", null)) {
            val m = s.jobMapFor(pad)
            assertEquals("$pad: Delete on LB", L1, m.buttonFor(Job.DELETE)); assertEquals("$pad: Shift on LT", L2, m.buttonFor(Job.SHIFT))
            for (code in JobMap.BUTTONS) assertEquals("$pad: same answer as before for $code", old.role(code), m.role(code))
        }
        // One controller changes: it gets its own map, the others still start from the old one, and the old text stays.
        val next = s.withJobMap(s.jobMapFor("pad-a").with(Job.SPACE, START), "pad-a")
        assertEquals(START, next.jobMapFor("pad-a").buttonFor(Job.SPACE))
        assertEquals("pad-b still starts from the old mapping", old.jobMap, next.jobMapFor("pad-b"))
        assertEquals("the old global mapping is never lost", old.save(), next.buttonRemap)
        // A controller reset on purpose stays default even though the old mapping isn't.
        assertTrue(s.withJobMap(JobMap.DEFAULT, "pad-a").jobMapFor("pad-a").isDefault)
        assertTrue("old odd text reads as default", KeyboardSettings(buttonRemap = "x:y").jobMapFor("pad-a").isDefault)
    }

    @Test fun aControllerWithoutANameWritesTheOldGlobalMapping() {
        val m = JobMap.DEFAULT.with(Job.DELETE, L1)
        val s = KeyboardSettings().withJobMap(m, null)
        assertEquals(ButtonRemap.of(m).save(), s.buttonRemap)
        assertEquals(m, s.jobMapFor("any")); assertEquals("", s.jobMaps)
    }

    // ---- Saved, read back, backed up ----------------------------------------------------------------------------

    @Test fun savedAndReadBack() {
        val m = JobMap.DEFAULT.with(Job.SYMBOLS, A).with(Job.DELETE, L1).with(Job.KEYBOARD_SIZE, R3)
        assertEquals(m, JobMap.parse(m.save()))
        assertEquals(JobMap.DEFAULT, JobMap.parse("")); assertEquals(JobMap.DEFAULT, JobMap.parse(null))
        for (bad in listOf("x", "delete", "delete:102", "delete:102,cursor_left:", "delete:9999", "move_highlight:102", "delete:102,space:102", "type_left_half:102", "delete:2,type:2"))
            assertEquals("\"$bad\"", JobMap.DEFAULT, JobMap.parse(bad))
    }

    @Test fun survivesTheSettingsFileAndBackup() {
        val a = JobMap.DEFAULT.with(Job.DELETE, L1)
        val b = JobMap.DEFAULT.with(Job.SHIFT, L3)
        val s = KeyboardSettings(tutorialDone = true).withJobMap(a, "pad-a").withJobMap(b, "pad-b").withJobMap(JobMap.DEFAULT, "pad-c")
        s.save(context)
        val back = KeyboardSettings.load(context)
        assertEquals(a, back.jobMapFor("pad-a")); assertEquals(b, back.jobMapFor("pad-b")); assertTrue(back.jobMapFor("pad-c").isDefault)
        assertEquals(s.jobMaps, back.jobMaps)

        val file = Backup.make(context)
        KeyboardSettings().save(context)                                   // everything changed since
        assertTrue(KeyboardSettings.load(context).jobMapFor("pad-a").isDefault)
        assertEquals(Backup.Result.RESTORED, Backup.restore(context, file))
        val restored = KeyboardSettings.load(context)
        assertEquals(a, restored.jobMapFor("pad-a")); assertEquals(b, restored.jobMapFor("pad-b"))
    }

    @Test fun theOldGlobalMappingSurvivesBackupToo() {
        val old = ButtonRemap().with(L1, X)
        KeyboardSettings(tutorialDone = true, buttonRemap = old.save()).save(context)
        val file = Backup.make(context); KeyboardSettings().save(context)
        Backup.restore(context, file)
        assertEquals(old, KeyboardSettings.load(context).remap)
        assertEquals(old.jobMap, KeyboardSettings.load(context).jobMapFor("pad-a"))
    }

    @Test fun currentReadsFromTheSavedSettings() {
        val a = JobMap.DEFAULT.with(Job.ENTER, R3)
        KeyboardSettings(tutorialDone = true).withJobMap(a, "pad-a").save(context)
        assertEquals(a, JobMap.current(context, "pad-a")); assertTrue(JobMap.current(context, "pad-b").isDefault)
        assertEquals(a, JobMap.current(KeyboardSettings.load(context), "pad-a"))
    }

    // ---- Combos follow the mapping ------------------------------------------------------------------------------

    @Test fun combosFollowTheMapping() {
        assertEquals(R2 to X, JobMap.DEFAULT.buttonsFor(Combo.UNDO))
        val m = JobMap.DEFAULT.with(Job.DELETE, L1)
        assertEquals("undo is now Shift + LB", R2 to L1, m.buttonsFor(Combo.UNDO))
        assertEquals("and follows Shift moving too", L1 to R2, m.with(Job.SHIFT, L1).buttonsFor(Combo.UNDO))
        assertEquals(L2 to A, JobMap.DEFAULT.buttonsFor(Combo.QUICK_SYMBOL))
        for (c in Combo.values()) assertNotEquals("${c.label}: two different jobs", c.held, c.then)
    }

    // ---- Modes --------------------------------------------------------------------------------------------------

    /** Emre's 5A: LT and RT are as light as LB and RB. What they did goes up one, to the buttons the cursor left. */
    @Test fun triggersTypePreset() {
        val m = JobMap.DEFAULT.forMode(Modes(split = true, twoStick = true, preset = TwoStickPreset.TRIGGERS))
        assertEquals(L2, m.buttonFor(Job.TYPE_LEFT_HALF)); assertEquals(R2, m.buttonFor(Job.TYPE_RIGHT_HALF))
        assertEquals(L1, m.buttonFor(Job.SYMBOLS)); assertEquals(R1, m.buttonFor(Job.SHIFT))
        assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, m.buttonFor(Job.CURSOR_LEFT)); assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, m.buttonFor(Job.CURSOR_RIGHT))
        for (j in Job.MAPPABLE - listOf(Job.SYMBOLS, Job.SHIFT, Job.CURSOR_LEFT, Job.CURSOR_RIGHT)) assertEquals("$j keeps its button", j.defaultButton, m.buttonFor(j))
        assertEquals(Job.CURSOR_LEFT, m.jobFor(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(Job.MOVE_HIGHLIGHT, m.jobFor(KeyEvent.KEYCODE_DPAD_UP))
    }

    @Test fun bumpersTypePreset() {
        val m = JobMap.DEFAULT.forMode(Modes(split = true, twoStick = true, preset = TwoStickPreset.BUMPERS))
        assertEquals(L1, m.buttonFor(Job.TYPE_LEFT_HALF)); assertEquals(R1, m.buttonFor(Job.TYPE_RIGHT_HALF))
        assertEquals(L2, m.buttonFor(Job.SYMBOLS)); assertEquals(R2, m.buttonFor(Job.SHIFT))
        assertEquals(X, m.buttonFor(Job.DELETE)); assertEquals(Y, m.buttonFor(Job.SPACE)); assertEquals(A, m.buttonFor(Job.TYPE))
        assertEquals(R3, m.buttonFor(Job.TAKE_SUGGESTION))
    }

    /** Only the two that type and the cursor change. Whatever the player moved stays; what a borrowed button did goes to its own side's cursor button. */
    @Test fun twoSticksKeepsEveryButtonThePlayerMoved() {
        val rnd = java.util.Random(25)
        for ((preset, l, r) in listOf(Triple(TwoStickPreset.BUMPERS, L1, R1), Triple(TwoStickPreset.TRIGGERS, L2, R2))) repeat(3000) {
            val mine = JobMap.of(Job.MAPPABLE.zip(JobMap.BUTTONS.shuffled(rnd)).toMap()); val where = "$preset $mine"
            val two = mine.forMode(Modes(split = true, twoStick = true, preset = preset))
            for (job in Job.MAPPABLE - listOf(Job.CURSOR_LEFT, Job.CURSOR_RIGHT)) {
                val was = mine.buttonFor(job)
                if (was != l && was != r) assertEquals("$job in $where", was, two.buttonFor(job)) else assertTrue("$job in $where", two.buttonFor(job) in JobMap.BUTTONS)
                for ((half, cursor) in listOf(l to Job.CURSOR_LEFT, r to Job.CURSOR_RIGHT)) mine.buttonFor(cursor)!!.let {
                    if (was == half && it != l && it != r) assertEquals("$job to its own side in $where", it, two.buttonFor(job)) }
            }
            assertEquals("no button does two jobs", Job.MAPPABLE.size, Job.MAPPABLE.map { two.buttonFor(it) }.toSet().size)
        }
    }

    /** A swap does what the screen says in every way of typing, and never costs a job its button on a controller that lacks some. */
    @Test fun aSwapFollowsTheScreenAndLosesNothing() {
        val rnd = java.util.Random(26); val cursors = setOf(Job.CURSOR_LEFT, Job.CURSOR_RIGHT)
        var made = 0; var refused = 0
        try {
            for (gone in listOf(emptySet(), setOf(L3, R3), setOf(SEL), setOf(SEL, L3, R3))) for (preset in TwoStickPreset.values()) for (two in listOf(false, true)) repeat(700) {
                ButtonRoles.missingFor = { gone }
                val s = KeyboardSettings(twoStickPreset = preset).withJobMap(JobMap.of(Job.MAPPABLE.zip(JobMap.BUTTONS.shuffled(rnd)).toMap()), "pad")
                val screen = s.screenMapFor("pad", two)
                val job = (Job.MAPPABLE - if (two) cursors else emptySet()).filter { screen.buttonFor(it) !in gone }.random(kotlin.random.Random(rnd.nextLong()))
                val button = (JobMap.BUTTONS - gone).filter { screen.jobFor(it)?.mappable == true && it != screen.buttonFor(job) }.random(kotlin.random.Random(rnd.nextLong()))
                val next = s.withSwap(job, button, "pad", two); val where = "$preset two $two without $gone: $job to $button in ${s.jobMapFor("pad")}"
                if (next == null) { refused++; assertTrue("only a controller without some buttons says no: $where", gone.isNotEmpty()); return@repeat }
                made++; val now = next.screenMapFor("pad", two); val other = screen.jobFor(button)!!
                assertEquals(where, button, now.buttonFor(job)); assertEquals(where, screen.buttonFor(job), now.buttonFor(other))
                for (j in Job.MAPPABLE - job - other) assertEquals("$j, $where", screen.buttonFor(j), now.buttonFor(j))
                for (t in listOf(false, true)) for (j in Job.MAPPABLE)
                    if (next.screenMapFor("pad", t).buttonFor(j) in gone) assertTrue("$j lost its button (two $t), $where", s.screenMapFor("pad", t).buttonFor(j) in gone)
            }
        } finally { ButtonRoles.missingFor = null }
        println("aSwapFollowsTheScreen: $made made, $refused refused"); assertTrue("hardly ever refused: $refused of ${made + refused}", refused < (made + refused) / 20)
    }

    @Test fun otherModesChangeNoJobsAndTheMapItselfIsUntouched() {
        val m = JobMap.DEFAULT.with(Job.DELETE, L1)
        for (modes in listOf(Modes(split = true), Modes(leanKeys = true), Modes(desktopKeys = true), Modes(tvMode = true), Modes()))
            assertEquals(m, m.forMode(modes))
        m.forMode(Modes(split = true, twoStick = true))
        assertEquals("forMode builds a new map", L1, m.buttonFor(Job.DELETE)); assertNull(m.buttonFor(Job.TYPE_LEFT_HALF))
        assertEquals("twice is the same as once", m.forMode(Modes(split = true, twoStick = true)),
            m.forMode(Modes(split = true, twoStick = true)).forMode(Modes(split = true, twoStick = true)))
    }

    @Test fun theModeTableRules() {
        assertEquals(32, Modes.ALL.size); assertEquals(32, Modes.ALL.toSet().size)
        for (kind in InputKind.values()) assertEquals(32, ModeTable.rows(kind).size)
        for (m in Modes.ALL) {
            val pad = ModeTable.allowed(m, InputKind.PAD)
            if (m.twoStick && !m.split) assertTrue("two-stick needs split: $m", !pad)
            if (m.twoStick && m.tvMode) assertTrue("tv mode excludes two-stick: $m", !pad)
            for (kind in listOf(InputKind.REMOTE, InputKind.TOUCH)) {
                if (m.leanKeys || m.twoStick) assertTrue("never on $kind: $m", !ModeTable.allowed(m, kind))
                assertEquals("not offered says why", !ModeTable.allowed(m, kind), ModeTable.why(m, kind) != null)
            }
        }
        assertTrue(ModeTable.allowed(Modes(split = true, twoStick = true), InputKind.PAD))
        assertTrue(ModeTable.allowed(Modes(leanKeys = true), InputKind.PAD))
        assertTrue(ModeTable.allowed(Modes(tvMode = true, leanKeys = true), InputKind.PAD))
        assertTrue(ModeTable.allowed(Modes(tvMode = true), InputKind.REMOTE))
        assertTrue("nothing on is always fine", InputKind.values().all { ModeTable.allowed(Modes(), it) })
    }

    @Test fun leanKeysHidesOnlyKeysWhoseJobHasAButton() {
        val keys = setOf(KeyType.LAYER, KeyType.SPACE, KeyType.SHIFT, KeyType.DELETE, KeyType.ENTER)
        assertEquals(keys, hiddenKeys(JobMap.DEFAULT, Modes(leanKeys = true)))
        assertEquals("off: nothing is hidden", emptySet<KeyType>(), hiddenKeys(JobMap.DEFAULT, Modes()))
        // In two-stick every one of those jobs still has a button, so the same keys can go.
        val two = JobMap.DEFAULT.forMode(Modes(split = true, twoStick = true))
        assertEquals(keys, hiddenKeys(two, Modes(split = true, twoStick = true, leanKeys = true)))
    }
}
