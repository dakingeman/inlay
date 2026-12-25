package com.example.gridime

import android.graphics.*
import android.os.Looper
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*
import java.io.File
import java.time.Duration

/**
 * Not a check: draws the still keyboard in every mode and writes a fingerprint of each picture, and what one redraw throws
 * away in memory, to the folder in INLAY_PROBE. Run it before and after a change that must not alter the pictures, and compare.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class StillPicturesProbe {
    private val context get() = RuntimeEnvironment.getApplication()
    private val out = System.getenv("INLAY_PROBE")?.let { File(it).apply { mkdirs() } }
    private fun idle(ms: Long) {
        val looper = shadowOf(Looper.getMainLooper()); val end = android.os.SystemClock.uptimeMillis() + ms
        while (true) { val next = looper.nextScheduledTaskTime.toMillis(); if (next == 0L || next > end) break; looper.runOneTask() }
        (end - android.os.SystemClock.uptimeMillis()).let { if (it > 0) org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(it)) }
    }
    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = PictureChoice.HANDHELD)
    private val lines = mutableListOf<String>()

    private fun view(s: KeyboardSettings, field: FieldKind = FieldKind.TEXT, tv: Boolean = false): KeyGridView {
        val host = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = KeyGridView(host); v.followsRemap = true; v.applySettings(s.forControls(Controls.of(host, s))); v.setField(field)
        v.listener = object : KeyGridView.Listener {
            override fun onText(text: String) {}; override fun onDelete() {}; override fun onEnter() {}
            override fun onTool(tool: Tool) {}; override fun onClip(index: Int) {}
            override fun onReplaceLast(expected: String, replacement: String) = true
        }
        if (tv) v.setTvMode(true)
        host.setContentView(android.widget.FrameLayout(host).apply { addView(v, android.widget.FrameLayout.LayoutParams(-1, -2)) }); idle(500)
        return v
    }
    private fun shot(name: String, v: KeyGridView) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); b.eraseColor(0xFF335577.toInt()); v.draw(Canvas(b))
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        lines += "$name ${b.width}x${b.height} ${px.contentHashCode()}"
        out?.let { o -> File(o, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        b.recycle()
    }
    private fun all(tag: String, s: KeyboardSettings, tv: Boolean = false) {
        val v = view(s, tv = tv); shot("$tag-letters", v)
        v.moveFocus(1, 0); v.moveFocus(0, 1); idle(400); shot("$tag-moved", v)
        v.setSuggestions(listOf("hello", "help", "held"), "hel"); idle(400); shot("$tag-words", v); v.setSuggestions(emptyList(), "")
        v.setSelecting(true, 12); idle(400); shot("$tag-select", v); v.setSelecting(false, 0)
        v.setClipPreview("copied words here"); idle(300); shot("$tag-clip", v)
        v.setHeldShift(true); idle(400); shot("$tag-rt", v); v.setHeldShift(false); idle(300)
        v.toggleLayer(); idle(400); shot("$tag-symbols", v); v.toggleLayer(); idle(300)
        v.setClips(listOf("one", "two", "three", "four"), 1); v.toggleClips(); idle(400); shot("$tag-clips", v); v.toggleClips(); idle(300)
        if (v.stepTowards("e") != null) { for (i in 0 until 60) if (v.stepTowards("e") != false) break; v.pressA(); idle(900); shot("$tag-accents", v); v.releaseA(); idle(400) }
    }
    private fun done(name: String) { out?.let { File(it, "$name.txt").writeText(lines.joinToString("\n") + "\n") }; println(lines.joinToString("\n")) }

    @Test fun odin() {
        all("grid", base); all("classic", base.copy(layout = KeyLayout.CLASSIC)); all("numrow", base.copy(numberRow = true)); all("lean", base.copy(leanKeys = true)); done("odin")
    }
    @Test fun split() {
        all("split", base.copy(split = true)); all("splitlean", base.copy(split = true, leanKeys = true, numberRow = true)); all("splitsv", base.copy(split = true, language1 = Language.SWEDISH, selectAllButton = true)); done("split")
    }
    @Test fun looks() {
        for (t in listOf(0, 8, 9, 10, 100, 101, 102)) all("tone$t", base.copy(toneIndex = t))
        all("uk", base.copy(language1 = Language.UKRAINIAN, sizeLevel = 2, selectAllButton = true)); done("looks")
    }
    @Test fun boxes() {
        for (f in FieldKind.values()) for (l in listOf(false, true)) shot("box-$f-$l", view(base.copy(leanKeys = l), f))
        for (st in 0..2) shot("tools-$st", view(base.copy(toolStyle = st)))
        shot("empty-clips", view(base).also { it.toggleClips(); idle(400) }); done("boxes")
    }
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun tv() { all("tv", base.copy(tvMode = TvMode.ON), tv = true); done("tv") }
    @Test @Config(qualifiers = "w640dp-h480dp-land-mdpi") fun small() { all("small", base); done("small") }
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun upright() { all("upright", base.copy(numberRow = true)); done("upright") }

    /** Memory one redraw throws away. Only the comparison counts, not the figure itself. */
    @Test fun memory() {
        val mx = java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean; val id = Thread.currentThread().id
        for ((n, s) in listOf("normal" to base, "number row" to base.copy(numberRow = true), "lean" to base.copy(leanKeys = true), "split" to base.copy(split = true),
            "two-stick" to base.copy(split = true, twoStick = true), "clear" to base.copy(toneIndex = 10), "retro" to base.copy(toneIndex = 101))) {
            val v = view(s); val pic = Picture()
            fun frame() { val cv = pic.beginRecording(v.width, v.height); v.draw(cv); pic.endRecording() }
            repeat(200) { frame() }
            val a = mx.getThreadAllocatedBytes(id); val t = LongArray(300) { val q = System.nanoTime(); frame(); System.nanoTime() - q }; val b = mx.getThreadAllocatedBytes(id); t.sort()
            lines += "MEMORY %-12s %.1f KB a redraw, median %.3f ms".format(n, (b - a) / 1024.0 / 300, t[150] / 1e6)
        }
        done("memory")
    }
}

/** New drawings for the eye: Paste with a private copy, and each Enter (writes PNGs only when INLAY_PROBE is set). */
class NewDrawingsProbe : RealKeyboard() {
    @org.junit.Test @org.robolectric.annotation.Config(qualifiers = "w835dp-h469dp-land-368dpi") fun drawings() {
        val dir = System.getenv("INLAY_PROBE") ?: return; make(); open(base)
        fun save(n: String) { val b = android.graphics.Bitmap.createBitmap(grid.width, grid.height, android.graphics.Bitmap.Config.ARGB_8888); grid.draw(android.graphics.Canvas(b))
            java.io.File(dir, "$n.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        for (st in 0..2) { grid.applySettings(base.copy(toolStyle = st)); grid.setClipPreview("hunter2", true); save("private-$st") }
        for (l in EnterLook.values()) { grid.enterLook = l; save("enter-$l") }
        for (n in listOf("Blueprint", "Terminal", "Wallpaper")) { val i = Palette.tones.indexOfFirst { it.name == n }; if (i >= 0) for (sp in listOf(false, true)) { open(base.copy(toneIndex = i, split = sp)); idle(400); save("theme-$n-$sp") } }
        for (lay in KeyLayout.values()) { open(base.copy(layout = lay)); grid.toggleLayer(); idle(400); save("sym-$lay-1"); grid.cycleShift(); idle(400); save("sym-$lay-2") }
    }
}
