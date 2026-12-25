package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/**
 * Pictures of two-stick typing at the Odin 2 Portal's size, drawn by the real keyboard and the real Settings (not a check:
 * its name ends in Export). Writes to the folder in INLAY_RENDERS, when set. B and C are mock-ups: laid over the real drawing.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class TwoStickExport {
    private val out = File(System.getenv("INLAY_RENDERS") ?: "/none")
    private fun idle(ms: Long) {
        val looper = shadowOf(Looper.getMainLooper()); val end = android.os.SystemClock.uptimeMillis() + ms
        while (true) { val next = looper.nextScheduledTaskTime.toMillis(); if (next == 0L || next > end) break; looper.runOneTask() }
        (end - android.os.SystemClock.uptimeMillis()).let { if (it > 0) org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(it)) }
    }
    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false,
        buttonStyle = ButtonStyle.XBOX, picture = PictureChoice.HANDHELD, split = true, twoStick = true)

    private fun save(b: Bitmap, name: String) = File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun keyboard(s: KeyboardSettings): KeyGridView {
        val host = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = KeyGridView(host); v.followsRemap = true; v.applySettings(s)
        host.setContentView(android.widget.FrameLayout(host).apply { addView(v, android.widget.FrameLayout.LayoutParams(-1, -2)) }); idle(500)
        for ((right, label) in listOf(false to "g", true to "i")) {
            fun there() = v.halfForCheck(right).third.label == label
            repeat(6) { repeat(8) { if (!there()) v.steer(right, 1, 0) }; if (!there()) v.steer(right, 0, 1) }
        }
        idle(800); return v
    }
    private fun picture(v: KeyGridView) = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }

    /** The keyboard under a stand-in app with a text box. */
    private fun inApp(kb: Bitmap): Bitmap {
        val m = org.robolectric.RuntimeEnvironment.getApplication().resources.displayMetrics; val dp = m.density
        val b = Bitmap.createBitmap(m.widthPixels, m.heightPixels, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(Color.parseColor("#1B1E22")); p.color = Color.parseColor("#E8E6E1"); p.textSize = 18 * dp; c.drawText("Game notes", 20 * dp, 34 * dp, p)
        val box = RectF(16 * dp, 52 * dp, b.width - 16 * dp, 96 * dp)
        p.color = Color.parseColor("#2A2E34"); c.drawRoundRect(box, 10 * dp, 10 * dp, p); p.color = Color.parseColor("#E8E6E1")
        c.drawText("Chrono Tri", box.left + 14 * dp, box.centerY() + 6 * dp, p)
        c.drawBitmap(kb, 0f, (b.height - kb.height).toFloat(), null)
        return b
    }

    @Test fun highlights() {
        assumeTrue(out.exists())
        val v = keyboard(base); val real = picture(v); check(v.twoStickOn)
        save(inApp(real), "A both the same")
        val b = real.copy(Bitmap.Config.ARGB_8888, true); val dp = v.resources.displayMetrics.density
        for ((right, button) in listOf(false to ControllerButton.L2, true to ControllerButton.R2)) {
            val r = v.halfRectForCheck(right); BadgePainter(dp).drawInCorner(Canvas(b), button, r.right - 3 * dp, r.top + 3 * dp)
        }
        save(inApp(b), "B with the button on each")
        val outline = picture(keyboard(base.copy(highlightStyle = HighlightStyle.OUTLINE)))
        val c = real.copy(Bitmap.Config.ARGB_8888, true); val g = v.halfRectForCheck(false).apply { inset(-2 * dp, -2 * dp) }
        val cut = android.graphics.Rect().also { g.roundOut(it) }
        Canvas(c).drawBitmap(outline, cut, cut, null)
        save(inApp(c), "C the other one an outline")
        save(inApp(picture(keyboard(base.copy(twoStickPreset = TwoStickPreset.BUMPERS)))), "real bumpers type")
    }

    private fun <T : View> views(v: View, type: Class<T>): List<T> = (if (type.isInstance(v)) listOf(type.cast(v)!!) else emptyList()) +
        ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it), type) } } ?: emptyList())

    @Test fun settings() {
        assumeTrue(out.exists())
        for ((name, s, row) in listOf(Triple("settings rows", base, "Two-stick buttons"), Triple("settings jobs", base, "Shift"), Triple("settings no split", base.copy(split = false), "Two-stick typing"),
            Triple("settings combinations", base, "Two-stick typing"))) {
            s.save(org.robolectric.RuntimeEnvironment.getApplication())
            val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(600)
            a.tabsForCheck(SettingsActivity::class.java.getDeclaredMethod("getButtonsIndex").apply { isAccessible = true }.invoke(a) as Int); idle(500)
            val rows = views(a.window.decorView, SettingRow::class.java)
            rows.first { it.rowTitle == row }.requestFocusFromTouch(); idle(900)
            if (name == "settings combinations") { val sc = views(a.window.decorView, android.widget.ScrollView::class.java).first { it.height > 200 }; sc.scrollTo(0, 100000); idle(300) }
            val d = a.window.decorView; save(Bitmap.createBitmap(d.width, d.height, Bitmap.Config.ARGB_8888).also { d.draw(Canvas(it)) }, name)
            a.finish(); idle(300)
        }
    }
}
