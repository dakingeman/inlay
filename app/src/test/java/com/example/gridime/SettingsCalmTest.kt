package com.example.gridime

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Emre, 26 Dec 2026: A made a row "flicker and spaz out", and the highlight "lingers on the previous button or tab". */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w833dp-h421dp-land-369dpi")
class SettingsCalmTest {
    private val a = Robolectric.buildActivity(Activity::class.java).setup().get()
    private fun show(v: View) { a.setContentView(v); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
    private fun pixel(v: View, x: Int, y: Int): Int { val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); return b.getPixel(x, y) }

    @Test fun rowsStandStill() {
        val rows = List(2) { ToggleRow(a, "Row $it", null, true) {} }
        show(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; rows.forEach { it.isFocusableInTouchMode = true; addView(it) } })
        rows[0].requestFocus(); rows.forEach { it.jumpDrawablesToCurrentState() }
        rows[0].dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A))
        assertEquals("A moves the switch, not the row", 1f, rows[0].scaleX, 0f)
        fun ring(r: View) = pixel(r, r.width / 2, 2)
        val on = ring(rows[0]); val off = ring(rows[1]); assertNotEquals(on, off)
        rows[1].requestFocus()
        assertEquals("the ring has left", off, ring(rows[0])); assertEquals("and is there", on, ring(rows[1]))
    }

    @Test fun theTabIsThereAtOnce() {
        val t = TabBar(a, listOf("One", "Two", "Three"), listOf(Sign.SIZE, Sign.THEME, Sign.SOUND)) {}
        show(LinearLayout(a).apply { addView(t, LinearLayout.LayoutParams(-1, -2)) })
        fun lit() = (0 until t.width step 4).filter { pixel(t, it, t.height / 2 - (15 * a.resources.displayMetrics.density).toInt()) == SettingsStyle.accent }
        val one = lit(); t.select(2); val three = lit()
        assertEquals("nothing left of the old one, nothing on its way", emptyList<Int>(), three.filter { it <= one.last() + 40 }); assertNotEquals(0, three.size)
    }
}
