package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import kotlin.math.abs

/**
 * The device picture beside the Buttons page and the words under it are one group in the middle of their room
 * (Emre, 26 Dec 2026: "it feels like it's not properly centered on the side"). Measured on what is really drawn.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
open class SettingsPictureMiddleTest {
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun <T> SettingsActivity.part(name: String): T {
        @Suppress("UNCHECKED_CAST") return SettingsActivity::class.java.getDeclaredField(name).apply { isAccessible = true }.get(this) as T
    }
    private fun open(kind: PictureChoice): SettingsActivity {
        KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = kind).save(RuntimeEnvironment.getApplication())
        return Robolectric.buildActivity(SettingsActivity::class.java).setup().get().also {
            idle(600); InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        }
    }
    private fun top(v: View) = IntArray(2).also { v.getLocationInWindow(it) }[1]
    private val devices = PictureChoice.values().filter { it != PictureChoice.AUTO }

    /** As much air above as below, and as far from the line beside the page as from the screen's edge. */
    @Test fun inTheMiddle() {
        for (kind in devices) {
            val a = open(kind); val dp = a.resources.displayMetrics.density
            for (door in listOf(null, SettingsActivity.YOUR_CONTROLLER)) {
                a.tabsForCheck(1, door); idle(1200)
                val root = a.window.decorView; val all = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) }
                val panel = a.part<View>("picturePanel"); val at = IntArray(2).also { panel.getLocationInWindow(it) }
                val from = at[1] + panel.paddingTop - (Design.SPACE_L * dp).toInt(); val to = at[1] + panel.height
                var above = to; var below = 0
                for (y in from until to - (Design.SPACE_L * dp).toInt()) for (x in at[0] + 4 until root.width) {
                    val c = all.getPixel(x, y)
                    if (Color.red(c) + Color.green(c) + Color.blue(c) > 150) { above = minOf(above, y); below = maxOf(below, y) }
                }
                all.recycle()
                val off = ((above - from) - (to - 1 - below)) / dp
                assertTrue("$kind, ${door ?: "the tab"}: $off dp too low or high", abs(off) <= 8f)
                val line = a.positionForCheck?.right?.plus(at[0] - a.part<View>("scroll").width)
                val picture = a.part<DevicePictureView>("guidePicture"); val drawn = picture.drawnRect()!!
                val x = IntArray(2).also { picture.getLocationInWindow(it) }[0]
                if (line != null) assertEquals("$kind: as far from the line as from the edge", x + drawn.left - line, root.width - x - drawn.right, 3f * dp)
            }
            a.finish(); idle(50)
        }
    }

    /** Someone who reads with Android's larger text still gets a real picture beside the page, in the middle. */
    @Test fun largerText() {
        for (font in listOf(1.3f, 2f)) {
            RuntimeEnvironment.setFontScale(font)
            for (kind in devices) {
                val a = open(kind); val dp = a.resources.displayMetrics.density
                a.tabsForCheck(1, null); idle(700)
                val picture = a.part<DevicePictureView>("guidePicture"); val drawn = picture.drawnRect(); val ink = picture.inkShare()
                assertTrue("$kind at $font: no picture left beside the words", drawn != null && drawn.height() >= 70f * dp)
                val panel = a.part<View>("picturePanel"); val words = a.part<View>("pictureCaption")
                val above = top(picture) + drawn!!.top + ink.top * drawn.height() - top(panel) - panel.paddingTop
                val below = top(panel) + panel.height - panel.paddingBottom - top(words) - words.height
                assertEquals("$kind at $font: in the middle", above, below.toFloat(), 8f * dp)
                a.finish(); idle(50)
            }
        }
    }

    /** Going through the rows and the pages behind them moves neither the picture nor its words. */
    @Test fun nothingMoves() {
        for (kind in devices) {
            val a = open(kind); val seen = HashSet<Pair<Int, Int>>()
            for (door in listOf(null, SettingsActivity.YOUR_CONTROLLER, "Sticks and D-pad", "What each button does", "Combinations", null)) {
                if (kind == PictureChoice.REMOTE && door != null && door != SettingsActivity.YOUR_CONTROLLER) continue
                a.tabsForCheck(1, door); idle(700)
                for (i in a.part<List<SettingRow>>("focusableRows").indices) {
                    a.part<List<SettingRow>>("focusableRows")[i].requestFocusFromTouch(); idle(60)
                    seen += top(a.part("guidePicture")) to top(a.part("pictureSlot"))
                }
            }
            assertEquals("$kind: $seen", 1, seen.size)
            a.finish(); idle(50)
        }
    }
}

@Config(sdk = [34], qualifiers = "w640dp-h360dp-land-xhdpi")
class SettingsPictureMiddleSmallTest : SettingsPictureMiddleTest()

@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class SettingsPictureMiddleBigTest : SettingsPictureMiddleTest()
