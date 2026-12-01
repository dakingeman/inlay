package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Looper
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
 * Pictures of Lean keys (Three rows), drawn by the real keyboard (mock-up material, not a check: its name ends in
 * Export). Writes to /home/claude/renders/lean3 when that folder exists (round 3: the web address and email boxes in both ways of folding to three rows). The keyboard sits at the bottom of a
 * stand-in app screen with a text box (typed text, the highlight on one key), at the Odin 2 Portal's real size: a plain
 * text box, a web address box, an email box, the number and phone pads, the symbols page, the clipboard, the endings
 * tray, Split with a web box, and the plain-text keyboard on every screen format (the parts of the contact sheet).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class LeanExport {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private val out = File("/home/claude/renders/lean3")

    private val base get() = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false,
        buttonStyle = ButtonStyle.XBOX, picture = PictureChoice.HANDHELD)
    private val lean get() = base.copy(leanKeys = true)
    private val clips = listOf("retroarch.com", "Level 64", "The Legend of Zelda: Ocarina of Time", "Super Mario World 2", "Chrono Trigger", "Metroid Prime Hunters")

    // ---- the keyboard inside an app screen --------------------------------------------------------------------------

    /** A stand-in app: a titled box with typed text and a few lines behind the keyboard's space. */
    private fun appScreen(w: Int, h: Int, dp: Float, title: String, label: String, typed: String, lines: List<String>, kbTop: Float, caret: Boolean = true): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(Color.parseColor("#F4F1EC"))
        val bar = 48 * dp
        p.color = Color.parseColor("#2F5D50"); c.drawRect(0f, 0f, w.toFloat(), bar, p)
        p.color = Color.WHITE; p.textSize = 18 * dp; c.drawText(title, 16 * dp, bar / 2 + 6 * dp, p)
        p.color = Color.parseColor("#4A4A46"); p.textSize = 13 * dp; c.drawText(label, 18 * dp, bar + 24 * dp, p)
        val box = RectF(16 * dp, bar + 32 * dp, w - 16 * dp, bar + 32 * dp + 44 * dp)
        p.color = Color.WHITE; c.drawRoundRect(box, 10 * dp, 10 * dp, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2 * dp; p.color = Color.parseColor("#2F5D50"); c.drawRoundRect(box, 10 * dp, 10 * dp, p)
        p.style = Paint.Style.FILL; p.color = Color.parseColor("#1D1D1B"); p.textSize = 18 * dp
        c.drawText(typed, box.left + 14 * dp, box.centerY() + 6 * dp, p)
        if (caret) { val x = box.left + 14 * dp + p.measureText(typed) + 2 * dp; c.drawRect(x, box.centerY() - 12 * dp, x + 2 * dp, box.centerY() + 12 * dp, p) }
        p.textSize = 14 * dp
        var y = box.bottom + 34 * dp
        for (line in lines) {
            if (y + 14 * dp > kbTop) break
            p.color = Color.parseColor("#4A4A46"); c.drawText(line, 20 * dp, y, p)
            p.color = Color.parseColor("#D8D3CA"); c.drawRect(20 * dp, y + 11 * dp, w - 20 * dp, y + 12 * dp, p)
            y += 34 * dp
        }
        return b
    }

    private val games = listOf("Chrono Trigger · Super Nintendo", "Ocarina of Time · Nintendo 64", "Metroid Prime · GameCube", "Sonic the Hedgehog · Mega Drive")

    private fun walk(v: KeyGridView, label: String) { repeat(60) { if (v.stepTowards(label) == true) return } }

    /** The keyboard at the screen's width, at the bottom of the stand-in app, with the highlight on [focus]. Returns the keyboard's height in dp. */
    private fun appShot(file: File, s: KeyboardSettings, field: FieldKind = FieldKind.TEXT, typed: String = "Chrono Trigger", label: String = "Game", title: String = "Game notes",
                        focus: String = "g", tv: Boolean = false, act: (KeyGridView) -> Unit = {}): Float {
        val host = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val frame = android.widget.FrameLayout(host); host.setContentView(frame)
        val v = KeyGridView(host); v.applySettings(s); v.setField(field)
        v.listener = object : KeyGridView.Listener {
            private var text = typed
            override fun onText(text: String) {}; override fun onDelete() {}; override fun onEnter() {}
            override fun onTool(tool: Tool) {}; override fun onClip(index: Int) {}
            override fun onReplaceLast(expected: String, replacement: String) = true
        }
        v.setClips(clips, 1)
        if (tv) { v.setTvMode(true); v.setPreview(typed, "", "") }
        val m = context.resources.displayMetrics
        frame.addView(v, android.widget.FrameLayout.LayoutParams(m.widthPixels, -2))
        idle(300); v.requestLayout(); idle(200)
        walk(v, focus); act(v); idle(1500)
        val kb = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); kb.eraseColor(Color.TRANSPARENT)
        v.draw(Canvas(kb))
        val screen = appScreen(m.widthPixels, m.heightPixels, m.density, title, label, typed, games, (m.heightPixels - v.height).toFloat())
        Canvas(screen).drawBitmap(kb, 0f, (m.heightPixels - v.height).toFloat(), null)
        file.parentFile?.mkdirs()
        file.outputStream().use { screen.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("LEAN RENDER ${file.name}: keyboard ${v.height / m.density} dp tall")
        return v.height / m.density
    }
    private fun shot(name: String, s: KeyboardSettings, field: FieldKind = FieldKind.TEXT, typed: String = "Chrono Trigger", label: String = "Game", title: String = "Game notes",
                     focus: String = "g", act: (KeyGridView) -> Unit = {}) {
        assumeTrue(out.exists()); appShot(File(out, "$name.png"), s, field, typed, label, title, focus, act = act)
    }

    /** Draws [body] with a web box folding the given way (the switch is put back afterwards). */
    private fun with(variant: Layouts.LeanWeb, body: () -> Unit) {
        val was = Layouts.leanWeb; Layouts.leanWeb = variant
        try { body() } finally { Layouts.leanWeb = was }
    }

    @Test fun odin() {
        assumeTrue(out.exists())
        val a = Layouts.LeanWeb.KEYS_IN_ROW; val b = Layouts.LeanWeb.HOLD_FULL_STOP
        // W-A "Keys in the row": [/ or @] z..m [.com] [.]
        with(a) {
            shot("01-wa-web-address", lean, FieldKind.URL, "retroarch.com", "Address", "Browser", focus = ".com")
            shot("02-wa-email", lean, FieldKind.EMAIL, "link@hyrule.net", "Email", "Sign in", focus = "@")
            shot("03-wa-endings-tray-open", lean, FieldKind.URL, "retroarch.com", "Address", "Browser", focus = ".com") { it.pressA(); idle(900) }
            shot("07-wa-web-address-split", lean.copy(split = true), FieldKind.URL, "retroarch.com", "Address", "Browser", focus = ".com")
        }
        // W-B "Hold the full stop": [/ or @] z..m [ . wide ]
        with(b) {
            shot("04-wb-web-address", lean, FieldKind.URL, "retroarch.com", "Address", "Browser", focus = ".")
            shot("05-wb-email", lean, FieldKind.EMAIL, "link@hyrule.net", "Email", "Sign in", focus = "@")
            shot("06-wb-full-stop-tray-open", lean, FieldKind.URL, "retroarch.com", "Address", "Browser", focus = ".") { it.pressA(); idle(900) }
            shot("08-wb-web-address-split", lean.copy(split = true), FieldKind.URL, "retroarch.com", "Address", "Browser", focus = ".")
        }
    }

    // ---- the contact sheet: the plain-text Lean keyboard on every screen format (a part each; tools/lean2_sheet.py joins them) ----------

    private fun part(id: String, tv: Boolean = false, sticks: Boolean = false) {
        val dir = File(out, "_parts"); assumeTrue(dir.exists())
        val s = lean.copy(hasSticks = sticks, rightStick = sticks, picture = if (id.startsWith("vertical")) PictureChoice.VERTICAL else PictureChoice.HANDHELD, split = false)
        val h = appShot(File(dir, "$id.png"), s, typed = "Chrono Trigger", focus = "g", tv = tv)
        File(dir, "$id.txt").writeText("%.0f".format(h))
    }

    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi") fun partOdinReal() = part("1-odin-real")
    @Test @Config(sdk = [34], qualifiers = "w827dp-h412dp-land-xhdpi") fun partOdinIdeal() = part("2-odin-ideal")
    @Test @Config(sdk = [34], qualifiers = "w480dp-h640dp-port-xhdpi") fun partVertical() = part("vertical-3-handheld")
    @Test @Config(sdk = [34], qualifiers = "w480dp-h312dp-land-xhdpi") fun partSmall43() = part("4-small-4x3")
    @Test @Config(sdk = [34], qualifiers = "w620dp-h540dp-land-xhdpi") fun partNearSquare() = part("5-near-square")
    @Test @Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi") fun partPhoneSideways() = part("6-phone-sideways")
    @Test @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi") fun partPhoneUpright() = part("7-phone-upright")
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun partTv() = part("8-tv", tv = true)
}
