package com.example.gridime

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1.4: no screen names a button itself. A hint that says which button does a keyboard job is written as a job
 * ({job:delete}, JobHints.t(Job.DELETE)) so it follows the job map. This scans the source and fails when a button token
 * ({A}, {X}, {LB}...) is written out in the app's code for anything but the allow-list below: the real buttons of
 * Settings' and the tour's own navigation (A selects, B goes back, Start skips), which never move.
 *
 * Comments are not checked. Add to the list only for navigation, with the reason; a keyboard job goes through the map.
 */
class NoScreenNamesAButtonTest {
    private val token = Regex("""\{(A|B|X|Y|L1|R1|L2|R2|L3|R3|SELECT|START|LB|RB|LT|RT)(x\d)?\}""")

    /** file -> (text of the line that may hold a token, why). Navigation only. */
    private val allowed: Map<String, List<Pair<String, String>>> = mapOf(
        "SettingsActivity.kt" to listOf(
            "Press {START} on any tab" to "Settings' own Start opens Find: the Help tab's Search settings row says so",
            "Hold {B} · Stop" to "Settings' own B ends Try your buttons",
            "Hold {B} to stop" to "the same, in the caption",
            "{A} Go there" to "Find, browsing: Settings' own buttons",
            "{A} Type\", \"{L1} {R1} Choose" to "Find, typing: Settings' own buttons",
            "{L1} {R1} Sections" to "Settings' bottom bar: its own navigation",
            "{L2} {R2} Jump" to "Settings' bottom bar",
            "\"{A} Select\"" to "Settings' bottom bar",
            "{START} Find" to "Settings' bottom bar",
            "{Y} Hide keyboard" to "Settings' bottom bar",
            "\"{B} Close\"" to "Settings' bottom bar",
            "\"{B} Back" to "Settings' bottom bar, one layer in",
            "{X} Undo" to "the Buttons list: Settings' own X takes back the change just made, whatever the keyboard's X does",
        ),
        "TutorialActivity.kt" to listOf(
            "\"{A} \$next\"" to "the tour's own Next",
            "\"{B} Back\"" to "the tour's own Back",
            "{START} Close" to "the tour's own Start: closes What's new",
            "Skip the tour" to "the tour's own Start: skips (held)",
            "{START} Skip this step" to "the tour's own Start: skips a step",
            "{A} Start typing" to "the tour's own A: ends the tour page",
            "{Y} Try those again" to "the tour's own Y on its last page",
            "{A} Try it now" to "the tour's own A: begins a turn",
            "\"Find any setting · in Settings\"" to "Settings' own Find shortcut, not a keyboard job",
        ),
        "JobHints.kt" to listOf(
            "const val RIGHT_STICK" to "the right stick's pushes aren't a job a button can take",
        ),
        "Stage.kt" to listOf(
            "var keys: List<String>" to "the welcome's and What's new's own A and B: next and back",
            "val skip get()" to "the same: holding Start leaves a round, whatever Start does on the keyboard",
            "val bar = ControlBar" to "the same, said for a TV remote",
        ),
        "StagePages.kt" to listOf(
            "keys = listOf" to "the buttons at the foot of their pages: the pages' own (next, back, choose, skip, Change yours)",
            "val switch = " to "the same: the page's own L1 and R1",
            "override val skip get()" to "the same, opened from Settings: holding Start goes back there",
        ),
        "ButtonSetupView.kt" to listOf(
            "Hold {START} Leave" to "the button setup's own Start: leaves it",
        ),
    )

    private fun sources(): List<File> {
        val dir = listOf("app/src/main/java/com/example/gridime", "src/main/java/com/example/gridime").map { File(it) }.first { it.isDirectory }
        return dir.listFiles { f -> f.name.endsWith(".kt") }!!.sortedBy { it.name }
    }

    /** A line without its trailing comment (a `//` that isn't part of a web address). */
    private fun code(line: String): String = line.replace(Regex("""(?<!:)//.*$"""), "")

    /** The lines where a button token is written out in code, outside comments: "File.kt:12: the line". */
    private fun tokenLines(): List<Triple<String, Int, String>> = sources().flatMap { f ->
        var inBlock = false
        f.readLines().mapIndexedNotNull { i, raw ->
            val t = raw.trim()
            val wasBlock = inBlock
            if (t.startsWith("/*")) inBlock = !t.contains("*/")
            else if (inBlock && t.contains("*/")) inBlock = false
            when {
                wasBlock || t.startsWith("/*") || t.startsWith("*") || t.startsWith("//") -> null
                token.containsMatchIn(code(raw)) -> Triple(f.name, i + 1, t)
                else -> null
            }
        }
    }

    @Test fun noScreenNamesAButtonOutsideTheNavigationList() {
        val bad = tokenLines().filter { (file, _, line) -> allowed[file].orEmpty().none { (snippet, _) -> snippet in line } }
        assertTrue(
            "These lines write a button out. A keyboard job must go through the job map (JobHints.t(Job.X) or {job:x}); " +
                "a real navigation button belongs in this test's list with its reason:\n" +
                bad.joinToString("\n") { (f, n, l) -> "  $f:$n  $l" }, bad.isEmpty())
    }

    @Test fun theListIsShortAndEveryEntryIsStillUsed() {
        val lines = tokenLines()
        val unused = allowed.flatMap { (file, list) -> list.filter { (snippet, _) -> lines.none { it.first == file && snippet in it.third } }.map { "$file: ${it.first}" } }
        assertTrue("allow-list entries that no longer match a line (remove them):\n" + unused.joinToString("\n"), unused.isEmpty())
        assertTrue("keep the allow-list small", allowed.values.sumOf { it.size } <= 30)
    }
}
