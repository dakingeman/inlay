package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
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
 * Pictures of the three Lean keys layouts, drawn by the real keyboard (mock-up material, not a check: its name ends
 * in Export). Writes to /home/claude/renders/lean when that folder exists. The keyboard sits at the bottom of a
 * stand-in app screen with a text box (typed text, the highlight on G), at the Odin 2 Portal's real size, a vertical
 * handheld and a phone held upright; plus Settings' Buttons tab with the Lean keys row and its note.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class LeanExport {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private val out = File("/home/claude/renders/lean")

    @After fun reset() { ButtonRoles.descriptorOf = null; ButtonRoles.nameFor = null; ButtonRoles.setForCheck(false); JobHints.resetForCheck() }

    private val base get() = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false,
        buttonStyle = ButtonStyle.XBOX, picture = PictureChoice.HANDHELD)

    // ---- the keyboard inside an app screen --------------------------------------------------------------------------

    /** A stand-in app: a search box with typed text, a few results, and the keyboard's space left empty at the bottom. */
    private fun appScreen(w: Int, h: Int, dp: Float, typed: String): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(Color.parseColor("#F4F1EC"))
        p.color = Color.parseColor("#2F5D50"); c.drawRect(0f, 0f, w.toFloat(), 56 * dp, p)
        p.color = Color.WHITE; p.textSize = 20 * dp; c.drawText("Game notes", 20 * dp, 36 * dp, p)
        // the text box
        val box = RectF(16 * dp, 72 * dp, w - 16 * dp, 72 * dp + 48 * dp)
        p.color = Color.WHITE; c.drawRoundRect(box, 10 * dp, 10 * dp, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2 * dp; p.color = Color.parseColor("#2F5D50"); c.drawRoundRect(box, 10 * dp, 10 * dp, p)
        p.style = Paint.Style.FILL; p.color = Color.parseColor("#1D1D1B"); p.textSize = 18 * dp
        c.drawText(typed, box.left + 14 * dp, box.centerY() + 6 * dp, p)
        val cursor = box.left + 14 * dp + p.measureText(typed) + 2 * dp
        c.drawRect(cursor, box.centerY() - 12 * dp, cursor + 2 * dp, box.centerY() + 12 * dp, p)
        // some results behind the keyboard
        p.textSize = 15 * dp
        var y = box.bottom + 36 * dp
        for (line in listOf("Ocarina of Time · Nintendo 64", "Majora's Mask · Nintendo 64", "The Wind Waker · GameCube")) {
            if (y > h - 20 * dp) break
            p.color = Color.parseColor("#4A4A46"); c.drawText(line, 20 * dp, y, p)
            p.color = Color.parseColor("#D8D3CA"); c.drawRect(20 * dp, y + 12 * dp, w - 20 * dp, y + 13 * dp, p)
            y += 40 * dp
        }
        return b
    }

    private fun walk(v: KeyGridView, label: String) { repeat(60) { if (v.stepTowards(label) == true) return } }

    /** The keyboard at the screen's width, at the bottom of the stand-in app, with the highlight on [focus]. */
    private fun appShot(name: String, s: KeyboardSettings, focus: String = "g", typed: String = "ocarina of time", act: (KeyGridView) -> Unit = {}) {
        assumeTrue(out.exists())
        val host = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val frame = android.widget.FrameLayout(host); host.setContentView(frame)
        val v = KeyGridView(host); v.applySettings(s); v.setField(FieldKind.TEXT)
        v.listener = object : KeyGridView.Listener {
            override fun onText(text: String) {}; override fun onDelete() {}; override fun onEnter() {}
            override fun onTool(tool: Tool) {}; override fun onClip(index: Int) {}
            override fun onReplaceLast(expected: String, replacement: String) = true
        }
        val m = context.resources.displayMetrics
        frame.addView(v, android.widget.FrameLayout.LayoutParams(m.widthPixels, -2))
        idle(300); v.requestLayout(); idle(200)
        walk(v, focus); act(v); idle(1500)
        val kb = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); kb.eraseColor(Color.TRANSPARENT)
        v.draw(Canvas(kb))
        val screen = appScreen(m.widthPixels, m.heightPixels, m.density, typed)
        val c = Canvas(screen); c.drawBitmap(kb, 0f, (m.heightPixels - v.height).toFloat(), null)
        File(out, "$name.png").outputStream().use { screen.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("LEAN RENDER $name: keyboard ${v.height / m.density} dp tall")
    }

    private fun lean(v: LeanVariant, split: Boolean = false, more: (KeyboardSettings) -> KeyboardSettings = { it }) =
        more(base.copy(leanKeys = true, leanVariant = v, split = split))

    @Test fun odin() {
        assumeTrue(out.exists())
        appShot("01-odin-normal", base)
        for (v in LeanVariant.values()) appShot("02-odin-${v.short}-${v.name.lowercase()}", lean(v))
        // L2 with the key kept one column wide and a gap at the edge of row 3 instead (for comparing)
        Layouts.fillEnds = false
        try { appShot("02-odin-L2-alt-three_rows-with-edge-gap", lean(LeanVariant.THREE_ROWS)) } finally { Layouts.fillEnds = true }
        appShot("03-odin-split-normal", base.copy(split = true))
        for (v in LeanVariant.values()) appShot("04-odin-split-${v.short}-${v.name.lowercase()}", lean(v, split = true))
        for (v in LeanVariant.values()) appShot("05-odin-${v.short}-numberrow", lean(v) { it.copy(numberRow = true) })
        for (v in LeanVariant.values()) appShot("06-odin-${v.short}-symbols", lean(v)) { it.toggleLayer() }
        for (v in LeanVariant.values()) appShot("07-odin-${v.short}-z-focus", lean(v), focus = "z")
        for (v in LeanVariant.values()) appShot("08-odin-${v.short}-rt-held", lean(v)) { it.setHeldShift(true) }
    }

    @Test @Config(sdk = [34], qualifiers = "w480dp-h640dp-port-xhdpi") fun verticalHandheld() {
        assumeTrue(out.exists())
        val vert = base.copy(picture = PictureChoice.VERTICAL)
        appShot("10-vertical-normal", vert)
        for (v in LeanVariant.values()) appShot("11-vertical-${v.short}-${v.name.lowercase()}", vert.copy(leanKeys = true, leanVariant = v))
    }

    @Test @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi") fun phoneUpright() {
        assumeTrue(out.exists())
        appShot("20-phone-normal", base.copy(split = true))
        appShot("21-phone-L2-three-rows-split-on-but-upright", base.copy(split = true, leanKeys = true, leanVariant = LeanVariant.THREE_ROWS))
    }

    // ---- Settings --------------------------------------------------------------------------------------------------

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
    private fun pad() {
        ButtonRoles.descriptorOf = { id -> if (id == 11) "pad-a" else null }
        ButtonRoles.nameFor = { d -> if (d == "pad-a") "Xbox Wireless Controller" else null }
        JobHints.resetForCheck(); ButtonRoles.setupFor(11)
    }
    private fun open(s: KeyboardSettings): SettingsActivity {
        s.save(context)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(800)
        val i = SettingsActivity::class.java.getDeclaredMethod("getButtonsIndex").apply { isAccessible = true }.invoke(a) as Int
        a.tabsForCheck(i); idle(900)
        return a
    }
    private fun scrollTo(a: SettingsActivity, title: String) { rows(a).first { it.rowTitle == title }.requestFocusFromTouch(); idle(900) }

    @Test fun settings() {
        assumeTrue(out.exists())
        pad()
        // off: the row sits after the job groups, before Combinations, with its hint
        var a = open(base)
        scrollTo(a, "Lean keys"); shot(a, "30-settings-buttons-lean-keys-off")
        // on: press A, the row says so with Undo, and the keyboard (slid up with Y) is already smaller
        press(a, KeyEvent.KEYCODE_BUTTON_Y, wait = 1500)
        shot(a, "31-settings-keyboard-up-before")
        scrollTo(a, "Lean keys")
        press(a, KeyEvent.KEYCODE_BUTTON_A, wait = 900); shot(a, "32-settings-lean-keys-on-note")
        press(a, KeyEvent.KEYCODE_BUTTON_A, wait = 900); shot(a, "33-settings-after-undo")
        a.finish(); idle(200)
        // already on: the plain switch, on
        pad(); a = open(base.copy(leanKeys = true)); scrollTo(a, "Lean keys"); shot(a, "34-settings-lean-keys-on")
        a.finish(); idle(200)
        // a TV remote: a quiet row that says why
        a = open(base.copy(picture = PictureChoice.REMOTE)); scrollTo(a, "Lean keys"); shot(a, "35-settings-lean-keys-tv-remote-quiet")
        a.finish(); idle(200)
    }

    @Test @Config(sdk = [34], qualifiers = "w480dp-h640dp-port-xhdpi") fun settingsVertical() {
        assumeTrue(out.exists())
        pad()
        val a = open(base.copy(picture = PictureChoice.VERTICAL, buttonStyle = ButtonStyle.SWITCH))
        scrollTo(a, "Lean keys"); shot(a, "36-settings-vertical-lean-keys")
        a.finish(); idle(200)
    }
}
