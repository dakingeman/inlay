package com.example.gridime

import android.graphics.*
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The rule for the device picture in Settings (Emre, 26 Dec 2026: "smart rules and checks in the future so I never have to worry"):
 * wherever it stands, on every device, controller and screen, it answers the row you're on, readably, without moving and without work at rest.
 * It walks the real pages, so a new row, page or device is covered the day it's added.
 */
open class PictureRulesTest : SettingsWalk() {
    private val v = PictureChoice.VERTICAL
    private fun setups() = PictureChoice.values().filter { it != PictureChoice.AUTO }.flatMap { p -> ButtonStyle.values().filter { p != PictureChoice.REMOTE || it == ButtonStyle.XBOX }.flatMap { b ->
        (if (p == v) listOf(false, true) else listOf(false)).map { base.copy(picture = p, buttonStyle = b, verticalSticks = it) } } }

    /** A picture file with a screen says so, and one without says so too (a new device can't skip it: [DeviceKind] asks for it). */
    @Test fun everyDeviceSaysWhereItsScreenIs() { for (k in DeviceKind.values()) for (b in ButtonStyle.values()) for (s in listOf(false, true))
        assertEquals("$k $b sticks $s", k.screen != DeviceKind.Screen.BESIDE, DevicePicture.screenBox(context, k, b, s) != null) }

    @Test fun everyRowIsAnsweredWhereYouCanSeeIt() {
        val bad = LinkedHashSet<String>(); var n = 0; var acted = 0; val finest = HashMap<String, Float>()
        for (s in setups()) { val a = open(s); val p = f<DevicePictureView>(a, "guidePicture"); val tv = f<DemoScreen>(a, "demoTv"); val words = f<View>(a, "pictureWords"); val d = a.resources.displayMetrics.density
            for (tab in 0..5) { a.tabsForCheck(tab, null); idle(250)
                for (door in listOf(null) + rows(a).filter { it.javaClass.simpleName == "DoorRow" }.map { it.rowTitle }) { a.tabsForCheck(tab, door); idle(250); if (!p.isShown) continue
                    var where: Pair<Int, Int>? = null
                    for (i in rows(a).indices) { val r = rows(a)[i]; r.requestFocusFromTouch(); idle(500); n++
                        val at = "${s.picture} ${s.buttonStyle}${if (s.verticalSticks) " sticks" else ""} > $tab ${door ?: ""} > ${r.rowTitle}"
                        val says = r.onPicture?.invoke(); if (says == null) { bad += "$at: nobody said"; continue }
                        if (!says.answers && says.because == null) bad += "$at: empty, no reason"
                        // Nothing under your eyes moves when you go from row to row
                        val now = p.height to IntArray(2).also(p::getLocationInWindow).let { it[1] + f<View>(a, "scroll").scrollY * (if (p.parentIn(f(a, "scroll"))) 1 else 0) }
                        if (where != null && where != now) bad += "$at: the picture moved, $where to $now"; where = now
                        val screen = if (p.kind.screen == DeviceKind.Screen.BESIDE) tv.screenForCheck.takeIf { tv.isShown } else p.screenInView()
                        val demo = says.demo
                        if (demo == null) { if (tv.isShown) bad += "$at: a TV with nothing on it"; continue }
                        acted++
                        if (p.kind.screen == DeviceKind.Screen.BESIDE) { tv.draw(Canvas(Bitmap.createBitmap(tv.width, tv.height, Bitmap.Config.ARGB_8888)))
                            if (!tv.isShown) { bad += "$at: acted out, and no screen to see it on"; continue }
                            if (words.isShown) bad += "$at: words on the TV" } else if (tv.isShown) bad += "$at: two screens"
                        val box = if (p.kind.screen == DeviceKind.Screen.BESIDE) tv.screenForCheck else screen!!
                        val fine = MiniInlay.finest(demo, box) / d; val least = if (demo.what == ScreenDemo.What.KEYS) 5f else 7.5f
                        finest.merge("${p.kind} ${if (demo.what == ScreenDemo.What.KEYS) "keys" else "letters"}", fine, ::minOf)
                        if (fine < least) bad += "$at: ${"%.1f".format(fine)} dp, too small to see"
                        if (says.lit.isEmpty()) bad += "$at: acted out by no button" } } }
            a.finish(); idle(50) }
        println("$n rows, $acted acted out; finest dp: ${finest.toSortedMap().map { "${it.key} ${"%.1f".format(it.value)}" }}")
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
    private fun View.parentIn(g: View): Boolean { var q = parent; while (q != null) { if (q === g) return true; q = q.parent }; return false }

    /** One draw a step while it's acted out, none at rest, and none once you're elsewhere. */
    @Test fun aPictureAtRestCostsNothing() { for (s in setups().filter { it.buttonStyle == ButtonStyle.XBOX }) { val a = open(s); val p = f<DevicePictureView>(a, "guidePicture"); val tv = f<DemoScreen>(a, "demoTv")
        val door = if (s.picture == PictureChoice.REMOTE) null else "Sticks and D-pad"; a.tabsForCheck(1, door); idle(300); if (!p.isShown) { a.finish(); continue }
        val r = rows(a).first { it.rowTitle == "D-pad speed" || it.rowTitle == "Arrow speed" }
        r.requestFocusFromTouch()
        idle(400); val waiting = pendingSteps(p); assertTrue("${s.picture}: $waiting timers for one demo", waiting <= 1)
        repeat(20) { p.invalidate(); p.draw(Canvas(Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888))) }
        assertTrue("${s.picture}: redraws pile up timers (${pendingSteps(p)})", pendingSteps(p) <= 1)
        repeat(16) { idle(1000); p.draw(Canvas(Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888))) }
        assertNull("${s.picture}: it rests", p.stepNow()!!.next); assertEquals("${s.picture}: no timer at rest", 0, pendingSteps(p))
        a.tabsForCheck(2, null); idle(400); assertFalse(tv.isShown); assertNull(p.demoNow)
        a.finish(); idle(50) } }
    /** Drawn with care at every size: whole pixels, equal gaps, nothing past the glass or on top of something else, the same margin left and right, the lit key clear on every highlight colour. */
    @Test fun everyScreenIsWellDrawn() { val bad = LinkedHashSet<String>(); var n = 0
        for (s in setups()) { val a = open(s); val p = f<DevicePictureView>(a, "guidePicture"); val tv = f<DemoScreen>(a, "demoTv"); a.tabsForCheck(1, if (s.picture == PictureChoice.REMOTE) null else "Sticks and D-pad"); idle(300)
            if (!p.isShown) { a.finish(); continue }
            rows(a).first { it.rowTitle == "D-pad speed" || it.rowTitle == "Arrow speed" }.requestFocusFromTouch(); idle(500); val beside = p.kind.screen == DeviceKind.Screen.BESIDE
            if (beside) tv.draw(Canvas(Bitmap.createBitmap(tv.width, tv.height, Bitmap.Config.ARGB_8888)))
            val box = if (beside) tv.screenForCheck else p.screenInView()!!; val plan = MiniInlay.plan(box, p.kind.screen == DeviceKind.Screen.OWN_SMALL); n++
            val at = "${s.picture} ${s.verticalSticks}"; val keys = plan.keys.flatten(); fun whole(x: Float) = x == Math.round(x).toFloat()
            if (keys.any { !whole(it.left) || !whole(it.top) || !whole(it.width()) || !whole(it.height()) }) bad += "$at: a key between two pixels"
            val gaps = plan.keys.flatMap { r -> r.zipWithNext { x, y -> y.left - x.right } } + plan.keys.zipWithNext { x, y -> y[0].top - x[0].bottom }
            if (gaps.toSet().size != 1 || gaps[0] < 1f) bad += "$at: uneven gaps ${gaps.toSet()}"
            if (plan.keys.any { it.first().left != plan.keys[0].first().left || it.last().right != plan.keys[0].last().right }) bad += "$at: rows of different lengths"
            if (keys.any { !box.contains(it) }) bad += "$at: a key past the glass"
            if (Math.abs((plan.keys[0][0].left - box.left) - (box.right - plan.keys[0].last().right)) > 1.01f) bad += "$at: off centre"
            // Room to breathe: never crowded against the glass, two clear groups that share their edges, and words that don't fill their field
            val all = keys + plan.field; val air = listOf(all.minOf { it.left } - box.left, box.right - all.maxOf { it.right }, plan.field.top - box.top, box.bottom - all.maxOf { it.bottom })
            if (air.min() < box.height() * 0.11f) bad += "$at: crowded, ${air.map { "%.0f".format(100 * it / box.height()) }} % of the screen's height round it"
            if (Math.abs(air[2] - air[3]) > 2f) bad += "$at: more room above than below, $air"
            if (plan.keys[0][0].top - plan.field.bottom < 2 * gaps[0]) bad += "$at: the field sits on the keys"
            if (plan.field.left != plan.keys[0][0].left || plan.field.right != plan.keys[0].last().right) bad += "$at: the field and the keys don't line up"
            if (MiniInlay.filled(p.demoNow!!, plan) > 0.8f) bad += "$at: the words fill the field, ${MiniInlay.filled(p.demoNow!!, plan)}"
            if (keys.size > 16) bad += "$at: ${keys.size} keys is a crowd"
            a.finish(); idle(50) }
        for (c in Palette.accents.map { it.second }) if (Contrast.ratio(c, Design.PICTURE_KEY) < 1.7) bad += "highlight ${Integer.toHexString(c)}: the lit key is hard to tell, ${Contrast.ratio(c, Design.PICTURE_KEY)}"
        println("$n screens measured"); assertTrue(bad.joinToString("\n"), bad.isEmpty()) }
    /** Steps still waiting in the picture's own queue. */
    private fun pendingSteps(p: DevicePictureView): Int { val q = android.os.Looper.getMainLooper().queue; var m = android.os.MessageQueue::class.java.getDeclaredField("mMessages").apply { isAccessible = true }.get(q) as android.os.Message?
        val step = DevicePictureView::class.java.getDeclaredField("stepped").apply { isAccessible = true }.get(p); val next = android.os.Message::class.java.getDeclaredField("next").apply { isAccessible = true }; var n = 0
        while (m != null) { if (m.callback === step) n++; m = next.get(m) as android.os.Message? }; return n }
}
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") class PictureRulesTvTest : PictureRulesTest()
@Config(sdk = [34], qualifiers = "w620dp-h540dp-land-xhdpi") class PictureRulesSquareTest : PictureRulesTest()
@Config(sdk = [34], qualifiers = "w360dp-h640dp-port-xhdpi") class PictureRulesPhoneTest : PictureRulesTest()
/** The Odin's own window, as the device reports it, not our rounder "Odin" size. */
@Config(sdk = [34], qualifiers = "w833dp-h421dp-land-368dpi") class PictureRulesRealOdinTest : PictureRulesTest()
