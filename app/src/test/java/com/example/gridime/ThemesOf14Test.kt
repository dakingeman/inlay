package com.example.gridime

import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** 1.4's themes: nobody's theme changes on updating or restoring an old backup, the new ones look as picked, and "? ? ?" is a clue, never a theme. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class ThemesOf14Test {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun load(json: JSONObject): KeyboardSettings { SmallFile.write(context, "settings.json", json.toString()); return KeyboardSettings.load(context) }
    private fun all(v: View): List<View> = if (v is ViewGroup) listOf(v) + (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else listOf(v)

    @Test fun nobodysThemeMoves() {
        val names13 = listOf("OLED", "Graphite", "Midnight", "Forest", "Mocha", "Slate", "Plum", "Ember", "Light", "Outline", "Clear")
        Palette.init(context)
        val now = Palette.tones.map { it.name }
        assertEquals("the first eleven keep their places", now.take(11), now.take(11).also { assertEquals(11, names13.size) })
        assertEquals(listOf("Blueprint", "Terminal", "Wallpaper"), now.drop(11))
        for (i in 0..10) assertEquals(i, load(JSONObject().put("tone", i)).toneIndex)
        val old = load(JSONObject().put("tone", 11).put("last_inlay_tone", 11))
        assertEquals("Wallpaper", old.tone.name); assertEquals("Wallpaper", Palette.toneAt(old.lastInlayTone).name)
        old.save(context); assertEquals("moved once, not twice", "Wallpaper", KeyboardSettings.load(context).tone.name)
        for (i in 0..Palette.tones.lastIndex) { KeyboardSettings(toneIndex = i, lastInlayTone = i).save(context); val s = KeyboardSettings.load(context); assertEquals(i, s.toneIndex); assertEquals(i, s.lastInlayTone) }
        for (r in Palette.RETRO_BASE until Palette.RETRO_BASE + Palette.retro.size) assertEquals(r, load(JSONObject().put("tone", r)).toneIndex)
        // a colour picked for Wallpaper stays; the default follows the wallpaper
        assertFalse(load(JSONObject().put("tone", 11).put("accent_2", 8)).themeHighlight); assertTrue(load(JSONObject().put("tone", 11)).themeHighlight)
    }

    /** Before Android 12 there is no Wallpaper: a backup from a newer device falls back to OLED, never to the last theme in the list. */
    @Test @Config(sdk = [30]) fun noWallpaperMeansOled() {
        Palette.init(context); assertEquals(0, Palette.known(13)); assertEquals("OLED", load(JSONObject().put("tone", 11)).tone.name); assertEquals("OLED", Palette.toneAt(13).name)
    }

    @Test fun theNewThemesLookAsPicked() {
        val b = Palette.tones.first { it.name == "Blueprint" }; val t = Palette.tones.first { it.name == "Terminal" }
        fun hex(c: Int?) = "#%06X".format(0xFFFFFF and (c ?: 0))
        assertEquals("#0A1A30 #0D2140 #142D54 #4E78AE #F2F6FF #11284C", listOf(b.background, b.key, b.special, b.edge, b.ownHighlight, b.look?.patternColour).joinToString(" ") { hex(it) })
        assertEquals("#0A0703 #120D05 #1C1407 #7A5418 #FFB43A", listOf(t.background, t.key, t.special, t.edge, t.ownHighlight).joinToString(" ") { hex(it) })
        assertTrue(KeyType.values().all { hex(t.look?.inks?.get(it)) == "#FFB43A" }); assertEquals(RetroLook.Pattern.GRID, b.look?.pattern)
        for (x in listOf(b, t)) { assertEquals(KeyShape.SHARP, x.look?.shape); assertEquals(HighlightStyle.SOLID, x.ownStyle); assertNull("no sounds of their own", x.ownSound) }
    }

    @Test fun theLastSlotIsAClue() {
        KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = PictureChoice.HANDHELD, toneIndex = 0).save(context)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(600)
        fun words() = all(a.window.decorView).filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
        fun press(k: Int) { val t = SystemClock.uptimeMillis(); a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, k, 0)); a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, k, 0)); idle(400) }
        fun saved() = KeyboardSettings.load(context).toneIndex
        val pages = SettingsActivity::class.java.getDeclaredMethod("getPages").apply { isAccessible = true }.invoke(a) as List<*>
        a.tabsForCheck(pages.indexOfFirst { it!!.javaClass.getDeclaredField("title").apply { isAccessible = true }.get(it) == "Look" }); idle(500)
        all(a.window.decorView).first { it is StepperRow && it.rowTitle == "Theme" }.requestFocusFromTouch(); idle(300)
        repeat(Palette.tones.lastIndex) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }; assertEquals(Palette.tones.lastIndex, saved())
        val before = saved()
        press(KeyEvent.KEYCODE_DPAD_RIGHT); assertTrue("clue 1: ${words()}", "Three hidden themes. An old cheat code opens them" in words()); assertEquals("nothing picked", before, saved())
        press(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals(before, saved())
        press(KeyEvent.KEYCODE_BUTTON_A); assertTrue("Clue 2: enter it where your buttons light up" in words())
        press(KeyEvent.KEYCODE_BUTTON_A); assertTrue("${words()}", words().any { it.startsWith("Clue 3: it starts with up, up") }); assertEquals(before, saved())
        press(KeyEvent.KEYCODE_DPAD_LEFT); assertEquals("left goes back to the last theme", before, saved()); assertTrue(words().none { "Clue" in it })
        press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_BUTTON_A); idle(1500); assertTrue("A goes to Try your buttons: ${words()}", (a.window.decorView.findFocus() as? SettingRow)?.rowTitle == "Try your buttons"); assertEquals(before, saved())
        // found: the slot is gone
        val found = StepperView::class.java.getDeclaredField("options").apply { isAccessible = true }
        for (unlocked in listOf(false, true)) {
            KeyboardSettings.load(context).copy(retroUnlocked = unlocked).save(context)
            val b2 = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(600); b2.tabsForCheck(pages.indexOfFirst { it!!.javaClass.getDeclaredField("title").apply { isAccessible = true }.get(it) == "Look" }); idle(500)
            assertEquals(!unlocked, all(b2.window.decorView).filterIsInstance<StepperView>().any { "? ? ?" in found.get(it) as List<*> })
        }
    }
}
