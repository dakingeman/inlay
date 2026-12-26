package com.example.gridime

import android.content.Intent
import android.os.Looper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import java.time.Duration

/** Help (U32): every answer in "Something not right?" goes to the setting it names, and B comes back to the same answer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w833dp-h421dp-land-369dpi")
class HelpFixesTest {
    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = PictureChoice.HANDHELD, buttonsRowNew = false)
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    @After fun reset() { JobHints.resetForCheck() }
    private fun open(s: KeyboardSettings): SettingsActivity {
        s.save(RuntimeEnvironment.getApplication()); return Robolectric.buildActivity(SettingsActivity::class.java).setup().get().also { idle(600) }
    }
    private fun field(a: SettingsActivity, n: String) = SettingsActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(a)
    @Suppress("UNCHECKED_CAST") private fun rows(a: SettingsActivity) = field(a, "focusableRows") as List<SettingRow>
    private fun lit(a: SettingsActivity) = rows(a).firstOrNull { it.hasFocus() }?.rowTitle
    private fun fixes(a: SettingsActivity) { a.tabsForCheck(5, SettingsActivity.FIX_ROW); idle(400) }

    @Test fun everyAnswerLandsAndComesBack() {
        val to = mapOf("The wrong button types or closes" to ButtonRoles.SETUP, "The keyboard is small and floats" to "TV mode",
            "Too much buzzing" to "Vibration", "How do I fix a typo?" to Job.CURSOR_LEFT.label)
        for ((kind, s) in mapOf("plain" to base, "two sticks" to base.copy(split = true, twoStick = true), "split" to base.copy(split = true), "tv mode" to base.copy(tvMode = TvMode.ON),
            "upright" to base.copy(picture = PictureChoice.VERTICAL, verticalSticks = false), "fewer keys" to base.copy(leanKeys = true), "phone" to base.copy(picture = PictureChoice.AUTO))) {
            val a = open(s)
            for ((row, target) in to) {
                fixes(a)
                rows(a).first { it.rowTitle == row }.performClick(); idle(1500)
                assertEquals("$kind: $row", target, lit(a)?.substringBefore(" · "))
                a.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BUTTON_B))
                a.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BUTTON_B)); idle(800)
                assertEquals("$kind: back from $target", row, lit(a))
            }
            val typo = rows(a).first { it.rowTitle == "How do I fix a typo?" }.rowHint
            assertEquals("$kind: $typo", kind == "two sticks", typo.startsWith("The D-pad"))
            a.finish(); idle(100)
        }
    }

    /** The link fills in the form's own boxes (their ids are in bug_report.yml), and nothing else about the person. */
    @Test fun aReportFillsInTheForm() {
        val a = open(base); fixes(a)
        rows(a).first { it.rowTitle == "Still stuck? Report it" }.performClick(); idle(100)
        val i = shadowOf(a).nextStartedActivity; assertEquals(Intent.ACTION_VIEW, i.action)
        val u = i.data!!; assertTrue("$u", u.toString().startsWith("https://github.com/dakingeman/inlay/issues/new?"))
        assertEquals(setOf("template", "device", "android", "version"), u.queryParameterNames)
        val form = java.io.File("../.github/ISSUE_TEMPLATE/bug_report.yml").readText()
        for (id in u.queryParameterNames - "template") { assertTrue(id, "id: $id" in form); assertTrue(id, !u.getQueryParameter(id).isNullOrBlank()) }
    }

    @Test fun anAynHandheldIsToldAboutItsMouse() {
        assertNull(open(base).let { fixes(it); rows(it).firstOrNull { r -> "mouse" in r.rowTitle } })
        ShadowBuild.setManufacturer("AYN"); ShadowBuild.setModel("Odin2 Portal")
        val a = open(base); fixes(a)
        val r = rows(a).first { "mouse" in it.rowTitle }; assertEquals(Sign.POINTER, r.sign)
    }

    /** About opens on its first row with the logo above it in view, and going down and up again brings the logo back whole. */
    @Test fun aboutStartsWithItsLogo() {
        val a = open(base); a.tabsForCheck(5, "About Inlay"); idle(600)
        val scroll = field(a, "scroll") as android.view.View; assertEquals(0, scroll.scrollY); assertEquals("Get updates automatically", lit(a))
        fun press(k: Int) { a.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, k)); a.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, k)); idle(400) }
        repeat(8) { press(android.view.KeyEvent.KEYCODE_DPAD_DOWN) }; assertTrue("moved", scroll.scrollY > 0)
        repeat(8) { if (lit(a) != "Get updates automatically") press(android.view.KeyEvent.KEYCODE_DPAD_UP) }; idle(600)
        assertEquals("the logo is back", 0, scroll.scrollY)
    }
}
