package com.example.gridime

import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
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
 * 1.4: no screen names a button itself. Every place that says which button does a keyboard job asks the job map of the
 * controller in hand, and changes in the same frame when the mapping changes or another controller is picked up.
 *
 * Pad A has Delete on LB, Shift on Y and Symbols on RB (the owner's case: map Delete to LB, and the Button guide kept the
 * old buttons). Pad B has nothing of its own. Checked: Settings' Buttons tab, its job rows and combinations (the views that are drawn),
 * Try your buttons' captions, the tour's pages and lessons (and the lessons really take the mapped buttons), What's new's
 * words and its picture, and the keyboard's own tips.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w827dp-h412dp-land-xhdpi")
class GuideFollowsMappingTest {
    private val A = KeyEvent.KEYCODE_BUTTON_A; private val Y = KeyEvent.KEYCODE_BUTTON_Y
    private val L1 = KeyEvent.KEYCODE_BUTTON_L1; private val R1 = KeyEvent.KEYCODE_BUTTON_R1
    private val R2 = KeyEvent.KEYCODE_BUTTON_R2
    private val padA = 11; private val padB = 12
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** The owner's mapping: Delete on LB, Shift on Y, Symbols on RB (each a swap, so everything else moves too). */
    private val mapA = JobMap.DEFAULT.with(Job.DELETE, L1).with(Job.SHIFT, Y).with(Job.SYMBOLS, R1)
    private fun tok(job: Job, map: JobMap = mapA) = ButtonRemap.badge(map.buttonFor(job)!!)

    @Before fun pads() {
        ButtonRoles.descriptorOf = { id -> mapOf(padA to "pad-a", padB to "pad-b")[id] }
        ButtonRoles.setForCheck(false); JobHints.resetForCheck()
    }
    @After fun reset() { ButtonRoles.descriptorOf = null; ButtonRoles.setForCheck(false); JobHints.resetForCheck() }

    private fun save(vararg extra: Pair<JobMap, String>) {
        var s = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, language2 = Language.GERMAN, undoCombo = true)
        s = s.withJobMap(mapA, "pad-a")
        for ((m, c) in extra) s = s.withJobMap(m, c)
        s.save(context)
    }
    /** A controller is picked up: what any press from it does first. */
    private fun pick(device: Int) { ButtonRoles.setupFor(device) }
    private fun press(a: android.app.Activity, code: Int, device: Int = padA, wait: Long = 120) {
        val t = SystemClock.uptimeMillis()
        a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, 0, device, 0)); idle(50)
        a.dispatchKeyEvent(KeyEvent(t, t + 50, KeyEvent.ACTION_UP, code, 0, 0, device, 0)); idle(wait)
    }
    private fun field(c: Class<*>, n: String) = c.getDeclaredField(n).apply { isAccessible = true }

    // ---- what is drawn ---------------------------------------------------------------------------------------------
    private fun <T : View> views(v: View, type: Class<T>): List<T> =
        (if (type.isInstance(v)) listOf(type.cast(v)!!) else emptyList()) +
            ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it), type) } } ?: emptyList())
    /** The buttons a row draws, as the badge names ("L1"), in order. */
    private fun drawn(v: View): List<ControllerButton> = views(v, BadgeLineView::class.java).flatMap { it.partsForCheck.filterIsInstance<HintPart.Badge>().map { b -> b.button } }
    private fun names(vararg tokens: String) = tokens.flatMap { HintText.parse(it).filterIsInstance<HintPart.Badge>().map { b -> b.button } }

    private fun openSettings(): SettingsActivity {
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(600)
        return a
    }
    private fun showPage(a: SettingsActivity, title: String) {
        val i = SettingsActivity::class.java.getDeclaredMethod("getButtonsIndex").apply { isAccessible = true }.invoke(a) as Int
        assertTrue("a page called $title", i >= 0)
        SettingsActivity::class.java.getDeclaredMethod("showPage", Int::class.java, Int::class.java, Boolean::class.java)
            .apply { isAccessible = true }.invoke(a, i, 0, false)
    }
    private fun guideRows(a: SettingsActivity) = views(a.window.decorView, GuideRow::class.java)
    private fun jobRows(a: SettingsActivity) = views(a.window.decorView, ButtonMapRow::class.java)

    @Test fun theButtonsTabShowsTheMappedButtonsAndFollowsTheControllerInHand() {
        save(); val a = openSettings()
        showPage(a, "Buttons")
        pick(padA)
        // the rows that are on screen (drawn badges), not just what the page would say
        fun job(j: Job) = jobRows(a).first { it.job == j.defaultButton }
        // a combination is under the picture while you're on the row of the job it ends with
        fun combo(label: String): View {
            job(Combo.values().first { it.label == label }.then).let { if (!it.hasFocus()) it.requestFocusFromTouch() }; idle(200)
            return views(views(a.window.decorView, JobLines::class.java).single(), BadgeLineView::class.java)
                .first { v -> v.partsForCheck.filterIsInstance<HintPart.Text>().any { it.text.trim() == label } }
        }
        assertEquals("Delete is on LB", listOf(ControllerButton.L1), drawn(job(Job.DELETE)))
        assertEquals("Shift is on Y", listOf(ControllerButton.Y), drawn(job(Job.SHIFT)))
        assertEquals("Symbols is on RB", listOf(ControllerButton.R1), drawn(job(Job.SYMBOLS)))
        assertEquals("a capital is Shift and Type", names("{Y} + {A}"), drawn(combo("Capital letter")))
        assertEquals("undo follows both", names(tok(Job.SHIFT) + " + " + tok(Job.DELETE)), drawn(combo("Undo")))
        assertEquals("undo is Shift + LB", names("{Y} + {L1}"), drawn(combo("Undo")))
        assertEquals("the next language follows both", names("{Y} + {R1}"), drawn(combo("Next language")))
        assertEquals("quick symbols follow Symbols and Type", names("{R1} + {A}"), drawn(combo("Quick symbol")))
        assertEquals("the cursor keys moved with the swaps", listOf(ButtonRemap.BUTTON_OF[mapA.buttonFor(Job.CURSOR_LEFT)!!]!!), drawn(job(Job.CURSOR_LEFT)))
        assertEquals(listOf(ButtonRemap.BUTTON_OF[mapA.buttonFor(Job.CURSOR_RIGHT)!!]!!), drawn(job(Job.CURSOR_RIGHT)))
        // every row that names a job asks the map: for each, the drawn badges are the map's
        for (row in guideRows(a)) assertFalse("\"${row.title}\" draws something", drawn(row).isEmpty())
        for (row in jobRows(a)) assertEquals("\"${row.rowTitle}\" shows the map's button", listOf(ButtonRemap.BUTTON_OF[mapA.buttonFor(Job.ofRole(row.job)!!)!!]!!), drawn(row))
        // controller B is picked up: the same page shows its (default) buttons at once, no waiting
        pick(padB)
        assertEquals("B's Delete is on X", listOf(ControllerButton.X), drawn(job(Job.DELETE)))
        assertEquals("B's Shift is on RT", listOf(ControllerButton.R2), drawn(job(Job.SHIFT)))
        assertEquals(names("{R2} + {X}"), drawn(combo("Undo")))
        pick(padA)
        assertEquals("and back to A's", listOf(ControllerButton.L1), drawn(job(Job.DELETE)))
        a.finish(); idle(200)
    }

    @Test fun controllerBIsUntouchedAndResetOnlyResetsTheOneInHand() {
        val mapB = JobMap.DEFAULT.with(Job.SPACE, KeyEvent.KEYCODE_BUTTON_L2)
        save(mapB to "pad-b")
        val a = openSettings(); showPage(a, "Buttons")
        pick(padA)
        fun rows() = views(a.window.decorView, ButtonMapRow::class.java)
        fun badge(job: Job) = drawn(rows().first { it.job == job.defaultButton })
        assertEquals("A's mapping rows show A's buttons", listOf(ControllerButton.L1), badge(Job.DELETE))
        pick(padB)
        assertEquals("B's rows show B's", listOf(ControllerButton.X), badge(Job.DELETE))
        assertEquals(listOf(ControllerButton.L2), badge(Job.SPACE))
        // map Type onto RB with pad B's own press: B's map changes, A's does not
        rows().first { it.job == Job.TYPE.defaultButton }.performClick(); idle(50)
        press(a, R1, padB, 400)
        var saved = KeyboardSettings.load(context)
        assertEquals("B's Type is on RB", R1, saved.jobMapFor("pad-b").buttonFor(Job.TYPE))
        assertEquals("A is as it was", mapA, saved.jobMapFor("pad-a"))
        assertEquals("the old global mapping wasn't touched", "", saved.buttonRemap)
        assertEquals("B's Type row shows it at once", listOf(ControllerButton.R1), badge(Job.TYPE))
        // reset, with B in hand: only B goes back to its own buttons
        val reset = views(a.window.decorView, ActionRow::class.java).first { it.rowTitle == ButtonRemap.RESET_ROW }
        reset.performClick(); idle(300)
        saved = KeyboardSettings.load(context)
        assertTrue("B is back to default", saved.jobMapFor("pad-b").isDefault)
        assertEquals("A keeps its mapping", mapA, saved.jobMapFor("pad-a"))
        assertEquals("B's rows are default again", listOf(ControllerButton.A), badge(Job.TYPE))
        pick(padA)
        assertEquals("A's rows are still A's", listOf(ControllerButton.L1), badge(Job.DELETE))
        a.finish(); idle(200)
    }

    @Test fun tryYourButtonsSaysWhatTheMappedButtonDoes() {
        save(); val a = openSettings(); pick(padA)
        val rows = a.guideCheck()
        assertEquals("LB is Delete now", "Delete", LiveCaption.describe("LB", false, rows).first)
        assertEquals("Y is Shift now, with its combos", "Shift", LiveCaption.describe("Y", false, rows).first)
        assertEquals("Shift held, then LB: Undo", "Undo", LiveCaption.describe("LB", true, rows, shift = JobHints.key("RT")).first)
        assertEquals("RT is Space now (the swap)", "Space", LiveCaption.describe("RT", false, rows).first)
        // and live: Try your buttons, a real press of LB
        SettingsActivity::class.java.getDeclaredMethod("startButtonTest").apply { isAccessible = true }.invoke(a); idle(600)
        press(a, L1)
        val live = field(SettingsActivity::class.java, "liveCaption").get(a) as android.widget.LinearLayout
        val said = views(live, TextView::class.java).joinToString(" | ") { it.text }
        assertTrue("the caption names Delete for LB: $said", said.startsWith("Delete"))
        a.finish(); idle(200)
    }

    // ---- the tour ----------------------------------------------------------------------------------------------------

    private fun openTour(whatsNew: Boolean = false): TutorialActivity {
        TutorialActivity.yourTurn = true
        val intent = Intent(context, TutorialActivity::class.java).putExtra(TutorialActivity.EXTRA_WHATS_NEW, whatsNew)
        return Robolectric.buildActivity(TutorialActivity::class.java, intent).setup().get().also { idle(1500) }
    }
    private fun note(a: TutorialActivity): String = views(a.window.decorView, TextView::class.java).filter { it.visibility == View.VISIBLE }.joinToString(" | ") { it.text }

    @Test fun theTourTeachesTheMappedButtonsAndAcceptsThem() {
        save()
        try {
            val a = openTour()
            press(a, A, padA, 700)                                           // pad A picks up: the tour shows its buttons
            // the pages' rows
            val move = a.pageCheck().first { it.first == "Move and type" }.second
            assertTrue("Delete's row shows LB: $move", "{L1}" in move)
            val faster = a.pageCheck().first { it.first == "Typing faster" }.second
            assertTrue("Shift's row shows Y: $faster", "{Y}" in faster)
            // the first lesson: Shift. Its words and badge name Y, not RT
            assertEquals("Add the capital Z", a.lessonForCheck)
            assertTrue("the step says Y: ${note(a)}", "Tap Y" in note(a))
            assertTrue("and draws Y", ControllerButton.Y in drawn(a.window.decorView))
            // really press Y: it is Shift here
            press(a, Y, padA)
            while (a.stepDemoForCheck("z") == false) Unit
            press(a, A, padA, 200)
            assertEquals("Zelda", a.fieldForCheck)
            idle(1000)
            // the next lesson: Delete, on LB
            assertEquals("Delete the extra d", a.lessonForCheck)
            assertTrue("it says LB: ${note(a)}", "Press LB" in note(a))
            press(a, L1, padA, 200)
            assertEquals("LB deletes", "Metroid", a.fieldForCheck)
            idle(2200)
            // the next lesson: Space, now on RT (the swap with Shift). Y no longer spaces; RT does
            assertEquals("Add the space", a.lessonForCheck)
            assertTrue("it says RT: ${note(a)}", "Press RT" in note(a))
            press(a, Y, padA)
            assertEquals("Y is Shift here, so no space yet", "Mario", a.fieldForCheck.trim().substringBefore("Kart").trim())
            press(a, R2, padA, 200)
            assertEquals("RT is Space", "Mario Kart", a.fieldForCheck)
            a.finish(); idle(200)
        } finally { TutorialActivity.yourTurn = false }
    }

    @Test fun whatsNewSpeaksAndShowsTheMappedButtons() {
        save()
        val a = openTour(whatsNew = true)
        press(a, A, padA, 300)
        val words = a.pageWordsCheck()
        val symbols = words.first { it.first == "Quick symbols" }.second
        assertTrue("Quick symbols says RB (Symbols is on it): $symbols", "Hold RB and press A" in symbols)
        assertFalse("and no longer LT", "LT" in symbols)
        // the page's own picture lights the button that does the job: walk to the page, watch the device
        val titles = a.pageCheck().map { it.first }
        val at = titles.indexOf("Quick symbols")
        assertTrue(at > 0)
        repeat(at - field(TutorialActivity::class.java, "page").getInt(a)) { press(a, A, padA, 300) }
        val stage = field(TutorialActivity::class.java, "showcaseView").get(a)
        val picture = field(stage!!.javaClass, "picture").get(stage) as DevicePictureView
        var lit = emptySet<String>()
        repeat(60) { idle(50); lit = lit + picture.held + picture.holding }
        assertTrue("the device lights RB while Symbols is held (lit: $lit)", "RB" in lit)
        assertFalse("and never LT", "LT" in lit)
        a.finish(); idle(200)
    }

    // ---- the keyboard's own tips ---------------------------------------------------------------------------------------

    @Test fun theKeyboardsTipsFollowTheCombinationsOfTheMap() {
        save()
        val settings = openSettings()                       // its preview is the keyboard that follows the map
        pick(padA)
        val kb = field(SettingsActivity::class.java, "preview").get(settings) as KeyGridView
        fun shown(job: Job) = ButtonRemap.BUTTON_OF[mapA.buttonFor(job)!!]!!
        val chips = kb.shownChipsForCheck()
        // English, German second, undo on: Jump word, Capital, Undo, Language, Accent (then the select-mode tips)
        assertEquals(listOf(shown(Job.CURSOR_LEFT), shown(Job.CURSOR_RIGHT)), chips[0])
        assertEquals("Capital: Shift then Type", listOf(ButtonRemap.BUTTON_OF[mapA.buttonsFor(Combo.CAPITAL).second!!]!!), chips[1])
        assertEquals("Undo", listOf(ButtonRemap.BUTTON_OF[mapA.buttonsFor(Combo.UNDO).second!!]!!), chips[2])
        assertEquals(listOf(ControllerButton.L1), chips[2])
        assertEquals("Language", listOf(ButtonRemap.BUTTON_OF[mapA.buttonsFor(Combo.NEXT_LANGUAGE).second!!]!!), chips[3])
        assertEquals("Accent", listOf(ButtonRemap.BUTTON_OF[mapA.buttonsFor(Combo.NEXT_ACCENT).second!!]!!), chips[4])
        assertEquals("select mode's Done is Close", listOf(shown(Job.CLOSE)), chips[chips.size - 2])
        assertEquals("select mode's Word is Shift", listOf(ControllerButton.Y), chips.last())
        // another controller in hand: the same keyboard shows its default tips straight away
        pick(padB)
        assertEquals(listOf(ControllerButton.X), kb.shownChipsForCheck()[2])
        // a keyboard that doesn't follow (a mock-up) shows the jobs' own badges
        val plain = KeyGridView(context).apply { applySettings(KeyboardSettings.load(context)) }
        assertEquals(listOf(ControllerButton.X), plain.shownChipsForCheck()[2])
    }
}
