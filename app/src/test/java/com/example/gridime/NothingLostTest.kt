package com.example.gridime

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Nothing was lost in the 1.4 regroup: every row the old Settings had (tabs Device, Look, Typing, Sound & haptics,
 * Button guide, About) is still there, exactly once, on the new tabs (Keyboard, Buttons, Look, Typing,
 * Sound & haptics, Help), on five kinds of device.
 *
 * [OLD] is the old inventory, one line per row: old tab | old title | the devices that showed it
 * (H handheld with sticks, C Clear theme + retro unlocked, V vertical handheld, R TV remote, P phone with no controller)
 * | how it came across | new tab | new title(s).
 * How it came across: same (same tab, same name), moved (same name, another tab), renamed (new name),
 * merged (a Button guide single-button row that became part of a job row on the Buttons tab).
 * Only Button guide rows may be merged, and the list is fixed below ([MERGED]).
 *
 * Nothing is hidden because of another setting (1.4): a row that waits for one (See-through, Remember each app's
 * language, the stick rows of a handheld without sticks, Next language) is still there, quiet, so the flags below say
 * every device that has it. U25 put most rows one step deeper, behind a door on the same tab: the walk opens every door.
 * "My handheld has sticks" is only there for a vertical handheld now (Find still leads to it). What stays away is only what the device can't do (a remote's sticks; "Collection" is the
 * Konami Code's secret, shown only once found). LockedRowsTest checks the quiet rows themselves.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w827dp-h412dp-land-xhdpi")
class NothingLostTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    @After fun reset() { JobHints.resetForCheck() }

    private class Old(val tab: String, val title: String, val on: String, val how: String, val newTab: String, val newTitles: List<String>)

    private val old: List<Old> = OLD.trim().lines().map { l ->
        val p = l.split("|"); Old(p[0], p[1], p[2], p[3], p[4], p[5].split(";"))
    }

    /** Every (tab, row name) on the new Settings for this device, with how many times it appears. */
    private fun rowsOn(s: KeyboardSettings): Map<Pair<String, String>, Int> {
        s.save(context)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(800)
        val pages = SettingsActivity::class.java.getDeclaredMethod("getPages").apply { isAccessible = true }.invoke(a) as List<*>
        val content = SettingsActivity::class.java.getDeclaredField("content").apply { isAccessible = true }.get(a) as ViewGroup
        val seen = HashMap<Pair<String, String>, Int>()
        for (p in pages.indices) for (door in listOf(null) + a.doorsForCheck(p)) {          // the tab, then each page behind it
            a.tabsForCheck(p, door); idle(400)
            val tab = pages[p]!!.javaClass.getDeclaredField("title").apply { isAccessible = true }.get(pages[p]) as String
            fun walk(v: View) {
                if (v is SettingRow) { seen.merge(tab to v.rowTitle.substringBefore(" · "), 1, Int::plus); return }
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(content)
        }
        a.finish(); idle(200)
        return seen
    }

    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, language2 = Language.GERMAN)

    private fun check(device: String, flag: Char, s: KeyboardSettings) {
        val now = rowsOn(s)
        val missing = ArrayList<String>()
        for (o in old.filter { flag in it.on }) for (t in o.newTitles) {
            val n = now[o.newTab to t] ?: 0
            if (n != 1) missing += "${o.tab} > ${o.title}  (${o.how}) should be once at ${o.newTab} > $t, found $n"
        }
        assertTrue("$device: ${missing.size} old rows are not there exactly once:\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    @Test fun aHandheldWithSticksKeepsEveryRow() = check("handheld", 'H', base.copy(picture = PictureChoice.HANDHELD))

    @Test fun clearThemeWithRetroUnlockedKeepsEveryRow() =
        check("clear + retro", 'C', base.copy(picture = PictureChoice.HANDHELD, retroUnlocked = true, toneIndex = Palette.tones.indexOfFirst { it.clear }))

    @Test fun aVerticalHandheldWithoutSticksKeepsEveryRow() = check("vertical", 'V', base.copy(picture = PictureChoice.VERTICAL, verticalSticks = false))

    @Test fun aTvRemoteKeepsEveryRow() = check("remote", 'R', base.copy(picture = PictureChoice.REMOTE))

    @Test fun aPhoneWithNoControllerKeepsEveryRow() = check("phone", 'P', base.copy(picture = PictureChoice.AUTO, language2 = null))

    @Test fun onlyTheButtonGuidesSingleButtonRowsAreMerged() {
        val merged = old.filter { it.how == "merged" }
        assertEquals("the exceptions are listed here, and nowhere else", MERGED, merged.map { it.title }.toSet())
        assertTrue("and all of them were Button guide rows", merged.all { it.tab == "Button guide" })
        val jobs = Job.MAPPABLE.map { it.label }.toSet()
        assertTrue("that became job rows", merged.all { m -> m.newTab == "Buttons" && m.newTitles.all { it in jobs } })
        assertEquals("every old row is in the list once", old.size, old.map { it.tab to it.title }.toSet().size)
    }

    private companion object {
        /** The Button guide's single-button rows: each is now the job row of the same button (Accents is the Type row's hold, Select everything is Select text pressed twice). */
        val MERGED = setOf("Type", "Delete", "Space", "Shift", "Enter", "Close", "Accents", "Symbols", "Take suggestion",
            "Cursor left and right", "Select text", "Select everything", "Keyboard size",
            // and the combinations, each said on the row of the job it ends with (ButtonsTabTest checks they are)
            "Capital letter", "Next accent", "Next language", "Jump word left and right", "Undo")

        val OLD = """
Device|Set up Inlay|CHPRV|moved|Keyboard|Set up Inlay
Device|What you're holding|CHPRV|moved|Buttons|What you're holding
Device|Button icons|CHPV|moved|Buttons|Button icons
Device|Your buttons|CHPV|moved|Buttons|Set up by pressing
Device|Try your buttons|CHPRV|moved|Buttons|Try your buttons
Device|Type button|CHPV|renamed|Buttons|Type
Device|Close button|CHPV|renamed|Buttons|Close
Device|Delete button|CHPV|renamed|Buttons|Delete
Device|Space button|CHPV|renamed|Buttons|Space
Device|Cursor left button|CHPV|renamed|Buttons|Cursor left
Device|Cursor right button|CHPV|renamed|Buttons|Cursor right
Device|Symbols button|CHPV|renamed|Buttons|Symbols
Device|Shift button|CHPV|renamed|Buttons|Shift
Device|Select text button|CHPV|renamed|Buttons|Select text
Device|Enter button|CHPV|renamed|Buttons|Enter
Device|Keyboard size button|CHPV|renamed|Buttons|Change size
Device|Take suggestion button|CHPV|renamed|Buttons|Take suggestion
Device|Reset button mapping|CHPV|renamed|Buttons|Put all back
Device|Stick speed|CHPV|moved|Buttons|Stick speed
Device|Right stick moves the text cursor|CHPV|moved|Buttons|Right stick moves the text cursor
Device|D-pad speed|CHPV|moved|Buttons|D-pad speed
Device|TV mode|CHPRV|moved|Keyboard|TV mode
Device|Hints on keys|CHPV|moved|Buttons|Button hints
Look|Theme|CHPRV|same|Look|Theme
Look|Highlight colour|CHPRV|same|Look|Highlight colour
Look|Custom colour|CHPRV|same|Look|Custom colour
Look|Keyboard size|CHPRV|moved|Keyboard|Keyboard size
Look|Key layout|CHPRV|moved|Keyboard|Key layout
Look|Top row|CHPRV|moved|Keyboard|Top row
Look|Number row|CHPRV|moved|Keyboard|Number row
Look|Split|CHPRV|renamed|Keyboard|How you type
Look|Use the full screen height|CHPRV|moved|Keyboard|Use the full screen height
Look|Key shape|CHPRV|same|Look|Key shape
Look|Highlight style|CHPRV|same|Look|Highlight style
Look|Highlight motion|CHPRV|same|Look|Highlight motion
Look|Font|CHPRV|same|Look|Font
Look|Letter weight|CHPRV|same|Look|Letter weight
Typing|Language|CHPRV|same|Typing|Language
Typing|Second language|CHPRV|same|Typing|Second language
Typing|Third language|CHPRV|same|Typing|Third language
Typing|Remember each app's language|CHPRV|same|Typing|Remember each app's language
Typing|Language on the space bar|CHPRV|same|Typing|Language on the space bar
Typing|Voice typing|CHPRV|same|Typing|Voice typing
Typing|Microphone in the top row|CHPRV|same|Typing|Microphone in the top row
Typing|Word suggestions|CHPRV|same|Typing|Word suggestions
Typing|Learn my words|CHPRV|same|Typing|Learn my words
Typing|Forget my words|CHPRV|same|Typing|Forget my words
Typing|Hold for accents|CHPRV|same|Typing|Hold for accents
Typing|Automatic capitals|CHPRV|same|Typing|Automatic capitals
Typing|Double space for full stop|CHPRV|same|Typing|Double space for full stop
Typing|Tidy spaces|CHPRV|same|Typing|Tidy spaces
Typing|Smart keys|CHPRV|same|Typing|Smart keys
Typing|Select all key|CHPRV|same|Typing|Select all key
Typing|Undo shortcut|CHPV|same|Typing|Undo shortcut
Typing|Remember copied text|CHPRV|same|Typing|Remember copied text
Typing|Clear clipboard history|CHPRV|same|Typing|Clear clipboard history
Sound & haptics|Vibration|CHPRV|same|Sound & haptics|Vibration
Sound & haptics|When moving|CHPRV|same|Sound & haptics|When moving
Sound & haptics|When pressing|CHPRV|same|Sound & haptics|When pressing
Sound & haptics|Try the vibration|CHPRV|same|Sound & haptics|Try the vibration
Sound & haptics|Sound pack|CHPRV|same|Sound & haptics|Sound pack
Sound & haptics|Volume|CHPRV|same|Sound & haptics|Volume
Sound & haptics|Navigation ticks|CHPRV|same|Sound & haptics|Navigation ticks
Sound & haptics|Play in silent mode|CHPRV|same|Sound & haptics|Play in silent mode
Sound & haptics|Try every sound|CHPRV|same|Sound & haptics|Try every sound
Button guide|Type|CHPV|merged|Buttons|Type
Button guide|Delete|CHPV|merged|Buttons|Delete
Button guide|Space|CHPV|merged|Buttons|Space
Button guide|Shift|CHPV|merged|Buttons|Shift
Button guide|Enter|CHPV|merged|Buttons|Enter
Button guide|Close|CHPV|merged|Buttons|Close
Button guide|Capital letter|CHPV|merged|Buttons|Type
Button guide|Accents|CHPV|merged|Buttons|Type
Button guide|Next accent|CHPV|merged|Buttons|Space
Button guide|Symbols|CHPV|merged|Buttons|Symbols
Button guide|Next language|CHPV|merged|Buttons|Symbols
Button guide|Take suggestion|CHPV|merged|Buttons|Take suggestion
Button guide|Cursor left and right|CHPV|merged|Buttons|Cursor left;Cursor right
Button guide|Move the text cursor with the stick|CHPV|renamed|Buttons|Move the cursor with the stick
Button guide|Jump word left and right|CHPV|merged|Buttons|Cursor left;Cursor right
Button guide|Jump a whole word with the stick|CHP|renamed|Buttons|Jump a word with the stick
Button guide|Go to the start or end|CHP|same|Buttons|Go to the start or end
Button guide|Undo|CHPV|merged|Buttons|Delete
Button guide|Select text|CHPV|merged|Buttons|Select text
Button guide|Select everything|CHPV|merged|Buttons|Select text
Button guide|Keyboard size|CHP|merged|Buttons|Change size
About|Turn on Inlay|CHPRV|renamed|Help|Keyboard doesn't show up?
About|Switch keyboard|CHPRV|renamed|Help|Keyboard doesn't show up?
About|Keyboard doesn't show up?|CHPRV|same|Help|Keyboard doesn't show up?
About|Replay the tour|CHPRV|same|Help|Replay the tour
About|What's new in 1.3.0|CHPRV|same|Help|What's new in 1.4.0
About|Back up your settings|CHPRV|renamed|Help|Back up settings
About|Restore from a backup|CHPRV|renamed|Help|Restore from backup
About|Full changelog|CHPRV|renamed|Help|Every change so far
About|Version|CHPRV|renamed|Help|About Inlay
About|Licence and credits|CHPRV|renamed|Help|Fonts;Drawings;Ideas
About|Source code|CHPRV|same|Help|Source code
About|Get updates automatically|CHPRV|same|Help|Get updates automatically
Look|Collection|C|same|Look|Collection
Look|See-through|CHPRV|same|Look|See-through
Device|My handheld has sticks|V|moved|Buttons|My handheld has sticks
Device|Arrow speed|R|moved|Buttons|Arrow speed
Button guide|Move the highlight|R|same|Buttons|Move the highlight
Button guide|Type the highlighted key|R|same|Buttons|Type the highlighted key
Button guide|On a letter: its accents (é, è, ê…)|R|same|Buttons|On a letter: its accents (é, è, ê…)
Button guide|Capitals, numbers and symbols|R|same|Buttons|Capitals, numbers and symbols
Button guide|Close the keyboard|R|same|Buttons|Close the keyboard
Button guide|Space, Delete and Enter are keys on the keyboard itself, so it works with any remote|R|same|Buttons|Space, Delete and Enter are keys on the keyboard itself, so it works with any remote
"""
    }
}
