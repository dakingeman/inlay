package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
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

/** Pictures of every tab and every page behind a door, to look at (DOORS_OUT). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DoorsExport {
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun run(name: String, s: KeyboardSettings = base, only: Int? = null) {
        val out = System.getenv("DOORS_OUT"); assumeTrue(out != null)
        s.save(RuntimeEnvironment.getApplication())
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(1000)
        for (p in 0 until 6) if (only == null || p == only) for ((i, d) in (listOf(null) + a.doorsForCheck(p)).withIndex()) {
            a.tabsForCheck(p, d); idle(300); a.currentFocus ?: a.window.decorView.requestFocusFromTouch(); idle(900)
            val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
            File(out!!, "$name-$p$i.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        a.finish(); idle(200)
    }
    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, language2 = Language.GERMAN, language3 = Language.FRENCH, buttonStyle = ButtonStyle.PLAYSTATION)
    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi") fun odin() = run("odin")
    @Test @Config(sdk = [34], qualifiers = "w480dp-h312dp-land-xhdpi") fun small() = run("small")
    @Test @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi") fun phone() = run("phone")
    @Test @Config(sdk = [34], qualifiers = "w620dp-h540dp-land-xhdpi") fun square() = run("square")
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun tv() = run("tv", base.copy(picture = PictureChoice.REMOTE))
}
