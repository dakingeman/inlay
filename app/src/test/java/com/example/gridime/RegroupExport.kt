package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/**
 * Pictures of the Settings regroup, drawn by the app (mock-up material, not a check: its name ends in Export).
 * Writes to /home/claude/renders/regroup2 when that folder exists: the six tabs at the Odin 2 Portal's real size
 * (w835dp-h469dp-land-368dpi, default theme, a handheld with sticks, Xbox icons), the Buttons tab waiting for a
 * button and with Delete moved to LB, with PlayStation icons, and on a vertical handheld.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class RegroupExport {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private val out = File("/home/claude/renders/regroup2")
    private val L1 = KeyEvent.KEYCODE_BUTTON_L1

    @After fun reset() { ButtonRoles.descriptorOf = null; ButtonRoles.nameFor = null; ButtonRoles.setForCheck(false); JobHints.resetForCheck() }

    private fun shot(a: android.app.Activity, name: String) {
        val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b)); File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun press(a: android.app.Activity, code: Int, device: Int = 11, wait: Long = 150) {
        val t = SystemClock.uptimeMillis()
        a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, 0, device, 0)); idle(50)
        a.dispatchKeyEvent(KeyEvent(t, t + 50, KeyEvent.ACTION_UP, code, 0, 0, device, 0)); idle(wait)
    }
    private fun field(a: Any, n: String) = SettingsActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(a)
    @Suppress("UNCHECKED_CAST") private fun rows(a: SettingsActivity) = field(a, "focusableRows") as List<SettingRow>
    private fun <T : View> views(v: View, type: Class<T>): List<T> =
        (if (type.isInstance(v)) listOf(type.cast(v)!!) else emptyList()) +
            ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it), type) } } ?: emptyList())

    private val base get() = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, language2 = Language.GERMAN,
        buttonStyle = ButtonStyle.XBOX, picture = PictureChoice.HANDHELD)

    /** The controller in hand, by name (the pad's own press brings it up, as on a device). */
    private fun pad(name: String) {
        ButtonRoles.descriptorOf = { id -> if (id == 11) "pad-a" else null }
        ButtonRoles.nameFor = { d -> if (d == "pad-a") name else null }
        JobHints.resetForCheck(); ButtonRoles.setupFor(11)
    }
    private fun open(s: KeyboardSettings): SettingsActivity {
        s.save(context)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(800)
        return a
    }
    private fun tab(a: SettingsActivity, title: String) {
        val pages = SettingsActivity::class.java.getDeclaredMethod("getPages").apply { isAccessible = true }.invoke(a) as List<*>
        val i = pages.indexOfFirst { it!!.javaClass.getDeclaredField("title").apply { isAccessible = true }.get(it) == title }
        a.tabsForCheck(i); idle(900)
    }
    private fun scrollTo(a: SettingsActivity, title: String) {
        val row = rows(a).first { it.rowTitle == title }
        row.requestFocusFromTouch(); idle(900)
    }

    @Test fun export() {
        assumeTrue(out.exists())
        // the six tabs, as a handheld with sticks and Xbox icons, one language, the Dark theme: the quiet rows show
        pad("Xbox Wireless Controller")
        var a = open(base.copy(language2 = null))
        for ((i, t) in listOf("Controller", "Buttons", "Look", "Typing", "Sound & haptics", "Help").withIndex()) {
            tab(a, t); rows(a).first().requestFocusFromTouch(); idle(500); shot(a, "${i + 1}-${t.substringBefore(" ").lowercase()}")
        }
        // the Buttons tab: the top (the jobs first), the combinations, and the bottom (setup and reset)
        tab(a, "Buttons")
        scrollTo(a, "Capital letter"); shot(a, "2b-buttons-combinations")
        scrollTo(a, ButtonRemap.RESET_ROW); shot(a, "2c-buttons-bottom-setup-and-reset")
        // Look, with the quiet See-through row in view and focused; then the same row after A (it goes to Theme)
        tab(a, "Look"); scrollTo(a, "See-through"); shot(a, "3b-look-see-through-quiet")
        scrollTo(a, "Strength"); shot(a, "3c-look-custom-colour-quiet")
        scrollTo(a, "Split"); shot(a, "3d-look-split")
        // Typing, with "Remember each app's language" quiet
        tab(a, "Typing"); scrollTo(a, "Remember each app's language"); shot(a, "4b-typing-language-quiet")
        // Help, with the new Search settings row
        tab(a, "Help"); scrollTo(a, "Search settings"); shot(a, "6b-help-search-settings")
        // Find, showing the answer to "transparent keyboard"
        tab(a, "Look"); rows(a).first().requestFocusFromTouch(); idle(300)
        a.openFindForCheck(); idle(1200)
        val type = SettingsActivity::class.java.getDeclaredMethod("findType", String::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        type.invoke(a, "transparent keyboard", false); idle(600); shot(a, "7-find-transparent-keyboard")
        type.invoke(a, "nintendo", false); idle(600); shot(a, "7b-find-nintendo")
        a.closeFindForCheck(); idle(600)
        // a job waiting for its button
        tab(a, "Buttons"); scrollTo(a, "Delete")
        views(a.window.decorView, ButtonMapRow::class.java).first { it.job == Job.DELETE.defaultButton }.performClick(); idle(400)
        shot(a, "2d-buttons-waiting")
        press(a, KeyEvent.KEYCODE_DPAD_DOWN, wait = 400)              // the D-pad cancels
        a.finish(); idle(200)
        // Delete moved to LB: the marks, and Reset waking up
        JobHints.resetForCheck(); pad("Xbox Wireless Controller")
        a = open(base.withJobMap(JobMap.DEFAULT.with(Job.DELETE, L1), "pad-a"))
        ButtonRoles.setupFor(11); tab(a, "Buttons")
        scrollTo(a, "Delete"); shot(a, "2e-buttons-delete-on-lb")
        scrollTo(a, ButtonRemap.RESET_ROW); shot(a, "2f-buttons-delete-on-lb-reset")
        a.finish(); idle(200)
        // the Controller tab on a vertical handheld without sticks: the stick rows stay, quiet
        JobHints.resetForCheck(); pad("Retroid Pocket Classic")
        a = open(base.copy(picture = PictureChoice.VERTICAL, verticalSticks = false))
        tab(a, "Controller"); scrollTo(a, "Stick speed"); shot(a, "1b-controller-vertical-no-sticks")
        a.finish(); idle(200)
    }

    @Test @Config(sdk = [34], qualifiers = "w480dp-h640dp-port-xhdpi") fun verticalHandheld() {
        assumeTrue(out.exists())
        pad("Retroid Pocket Classic")
        val a = open(base.copy(picture = PictureChoice.VERTICAL, verticalSticks = false, buttonStyle = ButtonStyle.SWITCH))
        tab(a, "Buttons"); rows(a).first().requestFocusFromTouch(); idle(500); shot(a, "8-buttons-vertical-top")
        scrollTo(a, ButtonRemap.RESET_ROW); shot(a, "8b-buttons-vertical-bottom")
        a.finish(); idle(200)
    }
}
