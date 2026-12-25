package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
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

/** The new Settings (U21 to U23), pressed and drawn at the spec's sizes and the Odin's own. Touch build/visuals-trial. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsTrialExport {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi") fun odin() = walk("odin")
    @Test @Config(sdk = [34], qualifiers = "w480dp-h312dp-land-xhdpi") fun small() = walk("480x312", PictureChoice.VERTICAL)
    @Test @Config(sdk = [34], qualifiers = "w620dp-h540dp-land-xhdpi") fun square() = walk("620x540", PictureChoice.VERTICAL, sticks = true)
    @Test @Config(sdk = [34], qualifiers = "w360dp-h640dp-port-xhdpi") fun phone() = walk("360x640", PictureChoice.CONTROLLER)
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi") fun big() = walk("960x540", PictureChoice.CONTROLLER)

    private fun walk(tag: String, picture: PictureChoice = PictureChoice.HANDHELD, sticks: Boolean = false) {
        assumeTrue(File("build/visuals-trial").exists())
        val out = File("build/trial/$tag").apply { deleteRecursively(); mkdirs() }
        KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = picture, verticalSticks = sticks).save(context)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(900)
        var n = 0
        fun shot(name: String) { val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(out, "%02d-$name.png".format(n++)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; b.recycle() }
        fun press(k: Int, wait: Long = 400) { val t = SystemClock.uptimeMillis(); a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, k, 0)); a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, k, 0)); idle(wait) }
        val sv = SettingsActivity::class.java.getDeclaredField("scroll").apply { isAccessible = true }.get(a) as android.widget.ScrollView
        SettingsActivity::class.java.getDeclaredField("setupState").apply { isAccessible = true }.setInt(a, 2)      // Inlay is on: no set-up card
        a.tabsForCheck(0); idle(500)
        @Suppress("UNCHECKED_CAST") (SettingsActivity::class.java.getDeclaredField("focusableRows").apply { isAccessible = true }.get(a) as List<android.view.View>).first().requestFocusFromTouch(); idle(400); shot("keyboard")
        press(KeyEvent.KEYCODE_DPAD_RIGHT); shot("split")
        press(KeyEvent.KEYCODE_DPAD_RIGHT); shot("two-sticks")
        press(KeyEvent.KEYCODE_DPAD_DOWN); press(KeyEvent.KEYCODE_BUTTON_A); shot("fewer-keys")
        press(KeyEvent.KEYCODE_BUTTON_Y, 900); shot("keyboard-up"); press(KeyEvent.KEYCODE_BUTTON_Y, 900)
        press(KeyEvent.KEYCODE_DPAD_UP); repeat(2) { press(KeyEvent.KEYCODE_DPAD_LEFT) }; press(KeyEvent.KEYCODE_BUTTON_R1, 600); shot("buttons")
        repeat(3) { press(KeyEvent.KEYCODE_DPAD_DOWN) }; shot("delete")
        press(KeyEvent.KEYCODE_BUTTON_A); shot("waiting")
        press(KeyEvent.KEYCODE_BUTTON_L1, 900); shot("changed")
        press(KeyEvent.KEYCODE_DPAD_UP); press(KeyEvent.KEYCODE_DPAD_DOWN); shot("back-on-it")
        repeat(8) { press(KeyEvent.KEYCODE_DPAD_DOWN) }; shot("change-size")
        repeat(2) { press(KeyEvent.KEYCODE_DPAD_DOWN) }; press(KeyEvent.KEYCODE_BUTTON_A, 900); shot("all-back")
        press(KeyEvent.KEYCODE_DPAD_DOWN); shot("your-controller")
        sv.scrollTo(0, 99999); idle(200); shot("buttons-end")
    }
}
