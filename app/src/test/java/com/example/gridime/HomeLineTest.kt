package com.example.gridime

import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Android's thin home line at the bottom of the screen never lies over a key (Emre's Odin, 25 Dec 2026: it covered the
 * bottom keys and cut into the space bar's language), in every way of typing, size, page and screen shape.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeLineTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val metrics get() = context.resources.displayMetrics

    private fun measured(s: KeyboardSettings, line: Int, tv: Boolean = false, page: Int = 0) = KeyGridView(context).apply {
        applySettings(s); if (tv) setTvMode(true); systemBottom = line
        if (page == 1) toggleLayer(); if (page == 2) toggleClips()
        measure(View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun check() {
        val line = Math.round(24 * metrics.density)                       // the strip Android keeps for it
        for (size in 0..2) for (lean in listOf(false, true)) for (page in 0..2) {
            val base = KeyboardSettings(sizeLevel = size, leanKeys = lean)
            val ways = mapOf("Normal" to base, "Split" to base.copy(split = true), "Two sticks" to base.copy(split = true, twoStick = true))
            val heights = ways.map { (name, s) ->
                val v = measured(s, line, page = page); val at = "$name, size $size, fewer keys $lean, page $page, ${metrics.widthPixels}x${metrics.heightPixels}"
                val low = v.keyBoxesForCheck().maxOf { it.third.bottom }
                assertTrue("$at: a key is under the line ($low of ${v.height}, line $line)", low <= v.height - line + 0.6f)
                v.splitPanelsForCheck().forEach { assertTrue("$at: a window is under the line", it.bottom <= v.height - line + 0.6f + 6 * metrics.density) }
                assertTrue("$at: the app keeps its room", v.height <= metrics.heightPixels * 0.6f + 2)
                v.height
            }
            if (!lean) assertEquals("every way is as tall, size $size page $page", 1, heights.toSet().size)
        }
        val tv = measured(KeyboardSettings(), line, tv = true)
        assertTrue("TV mode", tv.tvPanelForTest().bottom <= tv.height - line + 0.6f)
        // no line (three buttons, a hidden line, an older Android): the keyboard ends where it always did
        val none = measured(KeyboardSettings(), 0)
        assertEquals(6 * metrics.density, none.height - none.keyBoxesForCheck().maxOf { it.third.bottom }, 1f)
    }

    @Test @Config(qualifiers = "w835dp-h469dp-land-368dpi") fun odin() = check()
    @Test @Config(qualifiers = "w827dp-h412dp-land-xhdpi") fun wide() = check()
    @Test @Config(qualifiers = "w480dp-h312dp-land-xhdpi") fun smallScreen() = check()
    @Test @Config(qualifiers = "w620dp-h540dp-land-xhdpi") fun nearlySquare() = check()
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun upright() = check()
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun tv() = check()
}
