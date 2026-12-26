package com.example.gridime

import android.graphics.*
import android.os.Looper
import android.view.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
abstract class OnScreen {
    val context get() = RuntimeEnvironment.getApplication()
    fun idle(ms: Long) {
        val looper = shadowOf(Looper.getMainLooper()); val end = android.os.SystemClock.uptimeMillis() + ms
        while (true) { val next = looper.nextScheduledTaskTime.toMillis(); if (next == 0L || next > end) break; looper.runOneTask() }
        (end - android.os.SystemClock.uptimeMillis()).let { if (it > 0) org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(it)) }
    }
    val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = PictureChoice.HANDHELD)
}

/** Opens the real Settings and walks its rows. */
abstract class SettingsWalk : OnScreen() {
    fun <T> f(a: Any, n: String): T { @Suppress("UNCHECKED_CAST") return SettingsActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(a) as T }
    fun rows(a: SettingsActivity) = f<List<SettingRow>>(a, "focusableRows")
    fun open(s: KeyboardSettings): SettingsActivity { s.save(context)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(900)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false); idle(50); SettingsActivity::class.java.getDeclaredField("setupState").apply { isAccessible = true }.setInt(a, 2); a.tabsForCheck(0); idle(200); return a }
    fun focus(a: SettingsActivity, title: String) { val r = rows(a).firstOrNull { it.rowTitle.substringBefore(" · ") == title } ?: error("no row $title in ${rows(a).map { it.rowTitle }}"); r.requestFocusFromTouch(); idle(900) }
    fun press(a: SettingsActivity, k: Int) { val t = android.os.SystemClock.uptimeMillis(); a.dispatchKeyEvent(KeyEvent(t, t, 0, k, 0)); idle(60); a.dispatchKeyEvent(KeyEvent(t, t + 60, 1, k, 0)); idle(700) }
}
