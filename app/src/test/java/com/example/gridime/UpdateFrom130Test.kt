package com.example.gridime

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Updating from the public 1.3.0 loses nothing ("so they don't have to redo anything", Emre, 25 Dec 2026).
 * update-from-1.3.0.json was written by 1.3.0's own code (tag v1.3.0): for each setup, the settings file it saved, every
 * value it read back, its theme's name, and what each controller's four face buttons did. Never regenerate it with newer code.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateFrom130Test {
    private val context get() = RuntimeEnvironment.getApplication()
    private val setups = JSONObject(javaClass.classLoader!!.getResourceAsStream("update-from-1.3.0.json")!!.readBytes().toString(Charsets.UTF_8))
    private val names = setups.keys().asSequence().toList()

    @Before fun wallpaper() = Palette.init(context)

    private fun value(s: KeyboardSettings, name: String): String =
        KeyboardSettings::class.java.getDeclaredField(name).apply { isAccessible = true }.get(s).let { (it as? Enum<*>)?.name ?: it.toString() }

    private fun same(name: String, s: KeyboardSettings, how: String = "") {
        val was = setups.getJSONObject(name); val at = name + how; val reads = was.getJSONObject("reads")
        // Themes are kept by their place in a list that grew: the theme itself is what must stay
        assertEquals("$at: theme", was.getString("theme"), Palette.toneAt(s.toneIndex).name)
        assertEquals("$at: the theme to go back to", was.getString("last"), Palette.toneAt(s.lastInlayTone).name)
        reads.keys().forEach { f ->
            if (f == "toneIndex" || f == "lastInlayTone") return@forEach
            // Wallpaper has its own highlight since 1.4: a colour picked before stays the one you see
            if (f == "themeHighlight" && was.getString("theme") == "Wallpaper") { assertFalse("$at: your colour stays", s.themeHighlight); return@forEach }
            assertEquals("$at: $f", reads.get(f).toString(), value(s, f))
        }
    }

    @Test fun everySettingComesAcrossAndStays() {
        assertEquals(25, names.size)
        names.forEach { name ->
            SmallFile.write(context, "settings.json", setups.getJSONObject(name).getJSONObject("file").toString())
            val s = KeyboardSettings.load(context); same(name, s)
            assertFalse("$name: nothing new switched on by itself", s.twoStick || s.leanKeys)
            s.save(context); same(name, KeyboardSettings.load(context), ", saved again")
        }
    }

    @Test fun everyButtonDoesWhatItDid() = names.forEach { name ->
        SmallFile.write(context, "settings.json", setups.getJSONObject(name).getJSONObject("file").toString())
        val s = KeyboardSettings.load(context); val jobs = setups.getJSONObject(name).getJSONObject("jobs")
        ButtonRoles.descriptorOf = { mapOf(11 to "pad-a", 12 to "pad-b")[it] }
        try {
            listOf(11 to "pad-a", 12 to "pad-b", 13 to "").forEach { (device, pad) ->
                assertEquals("$name on ${pad.ifEmpty { "any other controller" }}", jobs.getString(pad),
                    listOf(96, 97, 99, 100).joinToString(",") { "${FaceButtons.code(it, device)}" })
                assertTrue("$name: every job on its own button", s.jobMapFor(pad.ifEmpty { null }).isDefault)
            }
        } finally { ButtonRoles.descriptorOf = null }
    }

    @Test fun openingSettingsChangesNothing() = listOf("everything changed", "A and B swapped", "theme Wallpaper").forEach { name ->
        SmallFile.write(context, "settings.json", setups.getJSONObject(name).getJSONObject("file").put("tutorial_done", true).put("whats_new_seen", WhatsNew.VERSION).toString())
        val before = KeyboardSettings.load(context)
        Robolectric.buildActivity(SettingsActivity::class.java).setup().pause().stop()
        val after = KeyboardSettings.load(context)
        setups.getJSONObject(name).getJSONObject("reads").keys().forEach { assertEquals("$name: $it", value(before, it), value(after, it)) }
    }

    @Test fun aBackupFrom130ComesBackWhole() = listOf("everything changed", "button setup, two controllers", "theme Wallpaper", "theme Black jewel").forEach { name ->
        KeyboardSettings(toneIndex = 3).save(context)
        assertEquals(Backup.Result.RESTORED, Backup.restore(context, JSONObject().put("inlay", 1).put("settings", setups.getJSONObject(name).getJSONObject("file")).toString()))
        same(name, KeyboardSettings.load(context), ", from a backup")
    }
}
