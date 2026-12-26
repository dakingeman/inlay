package com.example.gridime

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Remember each app's language (1.3; from 1.4 it comes on with a second language): saved on a switch, given back when the app's box opens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LanguagePerAppTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val two = KeyboardSettings(language1 = Language.ENGLISH, language2 = Language.GERMAN, languagePerApp = true)

    @Test fun offByDefaultAndNothingRemembered() {
        assertEquals(false, KeyboardSettings().languagePerApp)
        assertEquals(null, two.copy(languagePerApp = false).rememberLanguage("a.b").languageFor("a.b"))
    }

    @Test fun eachAppGetsItsOwnBack() {
        var s = two.nextLanguage().rememberLanguage("chat.app")            // German in the chat app
        s = s.nextLanguage().rememberLanguage("notes.app")                 // English in the notes app
        assertEquals("chat: German", 1, s.languageFor("chat.app"))
        assertEquals("notes: English", 0, s.languageFor("notes.app"))
        assertEquals("an app never seen: no change", null, s.languageFor("other.app"))
        s.save(context)
        assertEquals("kept across a restart", 1, KeyboardSettings.load(context).languageFor("chat.app"))
    }

    /** A second language brings it, once. Switched off by hand it stays off, whatever happens to the languages, and after a restart too. */
    @Test fun aSecondLanguageBringsIt() {
        val one = KeyboardSettings(); assertEquals("one language: nothing to remember", false, one.withLanguages(one.language1, null).languagePerApp)
        val added = one.withLanguages(Language.GERMAN, null); assertEquals(true, added.languagePerApp)
        assertEquals("the third brings it too", true, one.withLanguages(null, Language.GERMAN).languagePerApp)
        added.copy(languagePerApp = false, languagePerAppChosen = true).save(context); val off = KeyboardSettings.load(context)
        for (s in listOf(off.withLanguages(Language.FRENCH, null), off.withLanguages(Language.GERMAN, Language.FRENCH), off.withLanguages(null, null).withLanguages(Language.GERMAN, null)))
            assertEquals("off stays off", false, s.languagePerApp)
    }

    /** From 1.3: two languages and it's off: that's how they have it. One language: it comes with the second. */
    @Test fun nothingChangesForWhoHadTwo() {
        fun from13(s: KeyboardSettings): KeyboardSettings { s.save(context); val o = org.json.JSONObject(SmallFile.read(context, "settings.json")!!); o.remove("language_per_app_chosen"); SmallFile.write(context, "settings.json", o.toString()); return KeyboardSettings.load(context) }
        val had = from13(KeyboardSettings(language2 = Language.GERMAN)); assertEquals(false, had.languagePerApp)
        assertEquals(false, had.withLanguages(Language.GERMAN, Language.FRENCH).languagePerApp); assertEquals(false, had.withLanguages(null, null).withLanguages(Language.FRENCH, null).languagePerApp)
        assertEquals(true, from13(KeyboardSettings()).withLanguages(Language.GERMAN, null).languagePerApp)
    }

    /** The same through the real page in Settings: step to a second language (English comes first in the list, the one you have), switch it off by hand, take the language away and add it again. */
    @Test fun onTheRealPage() {
        KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false).save(context)
        val a = org.robolectric.Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        fun idle() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500))
        @Suppress("UNCHECKED_CAST") fun row(name: String): SettingRow { idle(); return (SettingsActivity::class.java.getDeclaredField("focusableRows").apply { isAccessible = true }.get(a) as List<SettingRow>).first { it.rowTitle == name } }
        fun press(name: String, key: Int) { row(name).requestFocusFromTouch(); idle(); for (d in 0..1) a.dispatchKeyEvent(android.view.KeyEvent(d, key)); idle() }
        val right = android.view.KeyEvent.KEYCODE_DPAD_RIGHT; val left = android.view.KeyEvent.KEYCODE_DPAD_LEFT
        a.tabsForCheck(3, "More languages")
        repeat(2) { press("Second language", right) }; assertEquals("on with the second language", true, KeyboardSettings.load(context).languagePerApp)
        press("Remember each app's language", android.view.KeyEvent.KEYCODE_BUTTON_A); assertEquals("off by hand", false, KeyboardSettings.load(context).languagePerApp)
        repeat(2) { press("Second language", left) }; assertEquals(1, KeyboardSettings.load(context).languages.size)
        repeat(2) { press("Second language", right) }; val s = KeyboardSettings.load(context); assertEquals(2, s.languages.size); assertEquals("it stays off", false, s.languagePerApp)
    }

    @Test fun aLanguageTurnedOffIsIgnored() {
        val s = two.nextLanguage().rememberLanguage("chat.app").copy(language2 = null)
        assertEquals(null, s.languageFor("chat.app"))
    }

    @Test fun theListStaysSmall() {
        var s = two
        repeat(KeyboardSettings.APP_LANGUAGES_MAX + 10) { s = s.rememberLanguage("app.$it") }
        assertEquals(KeyboardSettings.APP_LANGUAGES_MAX, s.appLanguages.split("|").size)
    }
}
