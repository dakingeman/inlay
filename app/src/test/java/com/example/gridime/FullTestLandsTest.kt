package com.example.gridime

import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.ScrollView
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import kotlin.math.abs

/**
 * Try your buttons, full screen: the picture grows out of the small one and lands exactly on it again, on every screen
 * (Emre, 26 Dec 2026: "it kind of lands a little bit lower down … and then kind of jumps up"). Measured from what's on
 * the screen, frame by frame, never from the app's own target.
 */
@RunWith(RobolectricTestRunner::class)
class FullTestLandsTest {
    private val looper get() = shadowOf(Looper.getMainLooper())
    private fun idle(ms: Long) = looper.idleFor(Duration.ofMillis(ms))
    /** One frame, task by task: idleFor runs a whole animation at once. */
    private fun frame() {
        val end = SystemClock.uptimeMillis() + 16
        while (true) { val next = looper.nextScheduledTaskTime.toMillis(); if (next == 0L || next > end) break; looper.runOneTask() }
        (end - SystemClock.uptimeMillis()).let { if (it > 0) ShadowSystemClock.advanceBy(Duration.ofMillis(it)) }
    }
    @After fun reset() { JobHints.resetForCheck() }
    private fun field(a: Any, n: String) = SettingsActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(a)
    private fun call(a: Any, n: String) = SettingsActivity::class.java.getDeclaredMethod(n).apply { isAccessible = true }.invoke(a)

    /** Where [v]'s drawing is on the screen now, every transform on the way included. */
    private fun onScreen(v: DevicePictureView): RectF? = v.drawnRect()?.also { r ->
        var x: View? = v
        while (x != null) { x.matrix.mapRect(r); r.offset(x.left.toFloat(), x.top.toFloat()); x = x.parent as? View; x?.let { r.offset(-it.scrollX.toFloat(), -it.scrollY.toFloat()) } }
    }
    private fun off(a: RectF, b: RectF) = maxOf(abs(a.left - b.left), abs(a.top - b.top), abs(a.right - b.right), abs(a.bottom - b.bottom))

    private val problems = mutableListOf<String>()
    private class Frame(val at: RectF, val big: Boolean)
    private fun frames(a: SettingsActivity, ms: Long): List<Frame> {
        val big = field(a, "fullPicture") as DevicePictureView; val small = field(a, "guidePicture") as DevicePictureView
        val overlay = field(a, "fullOverlay") as View; val out = mutableListOf<Frame>()
        repeat((ms / 16).toInt()) {
            frame(); a.window.decorView.viewTreeObserver.dispatchOnPreDraw()
            val showsBig = overlay.visibility == View.VISIBLE && big.alpha > 0f
            val words = (field(a, "fullCaption") as View).alpha; val veil = (field(a, "fullBackdrop") as View).alpha
            if (showsBig && words > 0f && veil < 0.75f) problems += "the test's words ($words) over the page's (${1f - veil})"
            onScreen(if (showsBig) big else small)?.let { out += Frame(it, showsBig) }
        }
        return out
    }

    private fun lands(name: String, s: KeyboardSettings, scrolled: Boolean = false) {
        s.copy(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, testFullScreen = true).save(RuntimeEnvironment.getApplication())
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(1000)
        a.tabsForCheck(call(a, "getButtonsIndex") as Int); idle(500)
        if (scrolled) { (field(a, "scroll") as ScrollView).scrollBy(0, 60); idle(300) }
        val small = field(a, "guidePicture") as DevicePictureView; val overlay = field(a, "fullOverlay") as View
        val flies = !s.showPreview
        // back after this long, and once more (−1) opened again on the way back
        for (wait in listOf(900L, 256L, 96L, -1L, 0L)) {
            val home = onScreen(small) ?: return
            fun bad(m: String) { problems += "$name, back after $wait ms: $m" }
            call(a, "startButtonTest"); var before = if (wait > 0) frames(a, wait) else emptyList()
            if (wait == -1L) { frames(a, 900); call(a, "endButtonTest"); frames(a, 160); call(a, "startButtonTest"); before = frames(a, 900) }
            if (wait == 900L && flies && a.fullFliesForCheck) before.first().let { if (it.big && off(it.at, home) > home.width() * 0.12f) bad("it doesn't grow out of the small one: ${it.at} from $home") }
            call(a, "endButtonTest"); val back = frames(a, 1100)
            if (overlay.visibility != View.GONE || small.alpha < 1f) { bad("the full screen is still there"); break }
            val end = onScreen(small)!!
            if (off(end, home) > 1f) bad("the small picture itself moved from $home to $end")
            if (!a.fullFliesForCheck || s.showPreview) continue          // it fades in place there: nothing lands
            val whole = before.lastOrNull { it.big }
            if (whole != null && wait >= 900L) back.first().let { if (it.big && off(it.at, whole.at) > maxOf(whole.at.width(), whole.at.height()) * 0.05f) bad("it dips on the first frame: ${whole.at} to ${it.at}") }
            back.lastOrNull { it.big }?.let { if (off(it.at, end) > maxOf(3f, end.width() * 0.02f)) bad("it lands ${it.at.centerY() - end.centerY()} px off: ${it.at}, the picture is at $end") }
            // never away again once it's on its way home
            var last = Float.MAX_VALUE
            for (f in back) { val d = off(f.at, end); if (d > last + 1.5f) { bad("it moves away again, $last to $d px"); break }; last = d }
        }
        a.finish(); idle(200)
    }

    /** In the page instead of full screen: the words under it change, the picture stays put. */
    private fun staysPut(name: String, s: KeyboardSettings) {
        s.copy(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, testFullScreen = false).save(RuntimeEnvironment.getApplication())
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(1000)
        a.tabsForCheck(call(a, "getButtonsIndex") as Int); idle(500)
        val small = field(a, "guidePicture") as DevicePictureView; val home = onScreen(small)
        if (call(a, "getWideScreen") == false) {
            // Too narrow for a test in the page (1.4): it fills the screen whatever was chosen, see the locked row
            call(a, "startButtonTest"); frames(a, 300)
            if ((field(a, "fullOverlay") as View).visibility != View.VISIBLE) problems += "$name: a narrow screen's test isn't full screen"
        } else if (home != null) {
            call(a, "startButtonTest"); frames(a, 300).maxOf { off(it.at, home) }.let { if (it > 1f) problems += "$name, in the page: it moves $it px as the test starts" }
            call(a, "endButtonTest"); frames(a, 300).maxOf { off(it.at, home) }.let { if (it > 1f) problems += "$name, in the page: it moves $it px as the test ends" }
        }
        a.finish(); idle(200)
    }

    private val base = KeyboardSettings(showPreview = false, language2 = Language.GERMAN)
    private fun everyWay(name: String) {
        for (p in listOf(PictureChoice.HANDHELD, PictureChoice.CONTROLLER, PictureChoice.VERTICAL)) lands("$name $p", base.copy(picture = p))
        lands("$name VERTICAL with sticks", base.copy(picture = PictureChoice.VERTICAL, verticalSticks = true, buttonStyle = ButtonStyle.PLAYSTATION))
        lands("$name remote", base.copy(picture = PictureChoice.REMOTE))
        lands("$name hints off", base.copy(picture = PictureChoice.HANDHELD, showHints = false, comboHints = false))
        lands("$name scrolled", base.copy(picture = PictureChoice.HANDHELD), scrolled = true)
        lands("$name keyboard up", base.copy(picture = PictureChoice.HANDHELD, showPreview = true))
        for (p in listOf(PictureChoice.HANDHELD, PictureChoice.CONTROLLER, PictureChoice.VERTICAL, PictureChoice.REMOTE)) staysPut("$name $p", base.copy(picture = p))
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi") fun odin() = everyWay("Odin")
    @Test @Config(sdk = [34], qualifiers = "w480dp-h312dp-land-xhdpi") fun small() = everyWay("small")
    @Test @Config(sdk = [34], qualifiers = "w620dp-h540dp-land-hdpi") fun nearSquare() = everyWay("near-square")
    @Test @Config(sdk = [34], qualifiers = "w411dp-h731dp-port-xhdpi") fun phoneUpright() = everyWay("phone upright")
    @Test @Config(sdk = [34], qualifiers = "w731dp-h411dp-land-xhdpi") fun phoneSideways() = everyWay("phone sideways")
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi") fun television() = everyWay("TV")
}
