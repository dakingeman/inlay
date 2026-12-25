package com.example.gridime

import android.view.View
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The keyboard keeps its rows and the places of its keys between redraws (1.4: rebuilding them for every key in every redraw
 * threw away 50 to 500 KB each time). They must never be out of date, whatever changes, and never be rebuilt when nothing did.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class KeptRowsTest {
    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, picture = PictureChoice.HANDHELD, wordSuggestions = true)

    /** One redraw throws away little memory, whatever the layout: 50 KB (Split 500) became about 10 (40). A redraw that works the rows out again shows here. */
    @Test fun aRedrawStaysLight() {
        val mx = java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean; val id = Thread.currentThread().id
        val host = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        for ((s, most) in listOf(base to 20, base.copy(numberRow = true) to 20, base.copy(leanKeys = true) to 20, base.copy(toneIndex = 101) to 20, base.copy(split = true) to 60, base.copy(split = true, twoStick = true) to 60)) {
            val v = KeyGridView(host); v.applySettings(s.forControls(Controls.of(host, s))); v.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), 0); v.layout(0, 0, 1920, v.measuredHeight)
            val pic = android.graphics.Picture(); fun frame() { v.draw(pic.beginRecording(v.width, v.height)); pic.endRecording() }
            repeat(100) { frame() }; val a = mx.getThreadAllocatedBytes(id); repeat(100) { frame() }; val kb = (mx.getThreadAllocatedBytes(id) - a) / 102400
            org.junit.Assert.assertTrue("numbers=${s.numberRow} lean=${s.leanKeys} split=${s.split} theme=${s.toneIndex}: $kb KB a redraw, at most $most", kb <= most)
        }
    }

    @Test fun neverOutOfDate() {
        val host = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = KeyGridView(host)
        host.setContentView(android.widget.FrameLayout(host).apply { addView(v) })
        fun size(w: Int) { v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), 0); v.layout(0, 0, w, v.measuredHeight) }
        fun check(what: String) { assertNull(what, v.keptIsStaleForCheck()) }
        for (s in listOf(base, base.copy(numberRow = true), base.copy(leanKeys = true), base.copy(split = true), base.copy(split = true, twoStick = true),
            base.copy(layout = KeyLayout.CLASSIC, language1 = Language.SWEDISH, split = true, selectAllButton = true), base.copy(sizeLevel = 2, voiceKey = false))) {
            val at = "layout=${s.layout} numbers=${s.numberRow} lean=${s.leanKeys} split=${s.split} two=${s.twoStick} size=${s.sizeLevel}"
            v.applySettings(s.forControls(Controls.of(host, s))); check("$at settings"); size(1920); check("$at laid out")
            for (f in FieldKind.values()) { v.setField(f); check("$at box $f"); size(1920); check("$at box $f laid out"); v.toggleLayer(); check("$at box $f, next page") }
            v.setField(FieldKind.TEXT); size(1920)
            v.setSuggestions(listOf("hello", "help"), "hel"); check("$at words"); v.setSelecting(true, 3); check("$at selecting"); v.setSelecting(false, 0); check("$at done selecting")
            v.setSuggestions(emptyList(), ""); check("$at no words")
            v.setHeldShift(true); check("$at RT held"); v.setHeldShift(false)
            v.setClips(listOf("one"), 0); v.toggleClips(); check("$at clips"); v.setClips(listOf("one", "two", "three"), 1); check("$at more clips"); v.setClips(emptyList(), 0); check("$at no clips"); v.toggleClips(); check("$at clips closed")
            v.dryRun { v.toggleLayer(); check("$at in a dry run") }; check("$at after a dry run")
            v.setTvMode(true); check("$at TV"); size(1920); check("$at TV laid out"); v.setTvMode(false); size(1920)
            size(1300); check("$at narrower"); size(1920); check("$at wide again")
            val before = v.keyBoxesForCheck(); val after = v.keyBoxesForCheck()
            for (i in before.indices) { assertSame("$at: the same key, not a new one", before[i].second, after[i].second); assertSame("$at: the same place, not a new one", before[i].third, after[i].third) }
        }
    }
}
