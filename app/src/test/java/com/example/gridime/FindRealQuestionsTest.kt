package com.example.gridime

import android.os.Looper
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/**
 * Find answers what people really asked (1.4, success = "no more users asking how to do something that's already in
 * the app"). Each phrasing below was asked on Reddit or GitHub by someone who wanted a thing Inlay already had, or came
 * out of the first-time-user tree test. The right row has to be the TOP result, on a plain default setup: one language,
 * the Dark theme (so See-through is still locked), a handheld with sticks. Prints a table of query -> top 3.
 *
 * [Q.wants]: the titles that are right (a row's name before any " · "); [Q.tab]: right when the top result is on that tab.
 * [Q.where]: the tab the right row must be on, when two rows share a name (Keyboard size is a setting and a job).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class FindRealQuestionsTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private class Q(val query: String, val wants: Set<String> = emptySet(), val tab: String? = null, val where: String? = null)
    private fun q(query: String, vararg wants: String, where: String? = null) = Q(query, wants.toSet(), where = where)
    private fun tab(query: String, tab: String) = Q(query, tab = tab)

    private val questions = listOf(
        q("number row", "Number row"),
        q("numbers above letters", "Number row"),
        q("transparent keyboard", "See-through"),
        q("see through", "See-through"),
        q("move cursor", "Cursor left", "Cursor right", "Right stick moves the text cursor", "Move the cursor with the stick"),
        q("fix a typo", "How do I fix a typo?", "Cursor left", "Cursor right", "Right stick moves the text cursor", "Move the cursor with the stick"),
        q("default keyboard", "Keyboard doesn't show up?"),
        q("make inlay my keyboard", "Keyboard doesn't show up?", "Set up Inlay"),
        q("switch keyboard", "Keyboard doesn't show up?"),
        q("bigger keyboard", "Keyboard size", where = "Keyboard"),
        q("bigger keys", "Keyboard size", where = "Keyboard"),
        q("pick a suggestion", "Take suggestion"),
        q("autocomplete", "Word suggestions"),
        q("symbols", "Symbols"),
        q("hold for symbols", "Type", "Symbols"),
        q("floating keyboard", "TV mode"),
        q("floating", "TV mode"),
        q("keyboard is small", "Keyboard size", "TV mode", where = "Keyboard"),
        tab("remap", "Buttons"),
        q("swap a and b", "Button layout"),
        q("nintendo layout", "Button layout"),
        q("nintendo", "Button layout"),
        q("undo", "Undo", "Undo shortcut"),
        q("dual stick", "How you type"), q("split keyboard", "How you type"), q("hide keys", "Fewer keys"), q("lean", "Fewer keys"),
        q("combo", "Combinations", "Type", "Space", "Symbols", "Delete", "Change size", "Cursor left", "Cursor right"), q("switch how you type", "Switch how you type", "Change size", "How you type"),
        q("reset buttons", "Put all back"), q("reset this controller", "Put all back"), q("jump word", "Jump a word", "Jump a word with the stick", "Cursor left", "Cursor right"),
        q("next accent", "Next accent", "Space"), q("capital letter", "Capital letter", "Type", "Automatic capitals", "Shift"),
        q("caps lock", "Caps lock", "Shift"),
        tab("vibration", "Sound & haptics"),
        q("sounds off", "Volume"),
        q("mute", "Volume"),
        q("clicking", "Volume"),
        q("accents", "Accents", "Hold for accents"),
        q("copy paste", "Select text", "Remember copied text"),
        q("voice", "Voice typing"),
        q("backup", "Back up settings"),
        q("search", "Search settings"),
        q("changelog", "Every change so far"), q("report a problem", "Still stuck? Report it"), q("bug", "Still stuck? Report it"), q("licence", "About Inlay"), q("restore", "Restore from backup"), q("updates", "Get updates automatically"),
        q("turn on inlay", "Set up Inlay", "Keyboard doesn't show up?"),
    )

    @Test fun realQuestionsFindTheRightRowFirst() {
        KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = PictureChoice.HANDHELD).save(context)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(800)
        val index = a.findIndex()
        a.finish(); idle(200)
        val table = StringBuilder("\nquery | top 3 (tab)\n")
        val misses = mutableListOf<String>()
        var first = 0
        for (q in questions) {
            val found = SettingsFind.search(index, q.query, 3)
            table.append("%-26s| %s\n".format(q.query, found.joinToString("  ·  ") { "${it.title.substringBefore(" · ")} (${it.where.substringBefore(" ›")})" }))
            val top = found.firstOrNull()
            val ok = top != null && (top.title.substringBefore(" · ") in q.wants && (q.where == null || top.where.startsWith(q.where)) ||
                q.tab != null && top.where.startsWith(q.tab))
            if (ok) first++ else misses += "\"${q.query}\" should find ${q.wants.ifEmpty { setOf("a row on ${q.tab}") }} first; got ${found.map { it.title.substringBefore(" · ") }}"
        }
        println(table)
        println("Find real questions: $first of ${questions.size} have the right row on top")
        assertTrue(misses.joinToString("\n"), misses.isEmpty())
    }
}
