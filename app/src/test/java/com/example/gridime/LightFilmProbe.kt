package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** The keyboard's animations frame by frame (one picture every 16 ms), for a clip. Only with INLAY_PROBE set. */
class LightFilmProbe : RealKeyboard() {
    private val dir get() = System.getenv("INLAY_PROBE")
    private fun film(name: String, frames: Int, also: (Int) -> Unit = {}) { val d = File(dir, name).apply { mkdirs() }
        for (i in 0 until frames) { also(i); val b = Bitmap.createBitmap(grid.width, grid.height, Bitmap.Config.ARGB_8888); grid.draw(Canvas(b)); File(d, "%03d.png".format(i)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; b.recycle(); idle(16) } }
    @Test fun films() { assumeTrue(dir != null); make(); val lt = KeyEvent.KEYCODE_BUTTON_L2; val a = KeyEvent.KEYCODE_BUTTON_A
        open(base); idle(500); service.onWindowHidden(); idle(500); service.onWindowShown(); film("1-open", 30)
        film("2-symbols", 50) { if (it == 6) { down(lt); up(lt) }; if (it == 28) { down(lt); up(lt) } }
        val chunky = Palette.RETRO_BASE + Palette.retroShown.indexOfFirst { (it.look?.lip ?: 0) != 0 }
        open(base.copy(toneIndex = chunky)); film("3-chunky", 50) { when (it) { 6, 26 -> down(a); 9, 34 -> up(a) } }
        val names = Palette.tones.map { it.name }; open(base)
        film("4-wave", 80) { val to = when (it) { 4 -> "Blueprint"; 42 -> "Terminal"; else -> null }; if (to != null) { val s = base.copy(toneIndex = names.indexOf(to), themeHighlight = true); grid.applySettings(s.forControls(Controls.of(context, s))) } } }

    /** The theme change in a few highlight colours, for choosing. */
    @Test fun colours() { assumeTrue(dir != null); org.robolectric.RuntimeEnvironment.setQualifiers("w835dp-h469dp-land-368dpi"); make()
        for (name in listOf("Inlay", "Amber", "Rose", "Lavender")) { val s = base.copy(accentIndex = Palette.accents.indexOfFirst { it.first == name }); open(s.copy(toneIndex = 0)); idle(700)
            film("colour-$name", 100) { val to = when (it) { 6 -> 5; 52 -> 0; else -> null }; if (to != null) grid.applySettings(s.copy(toneIndex = to).forControls(Controls.of(context, s))) } } }
}
