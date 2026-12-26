package com.example.gridime

import android.os.Build
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.util.ReflectionHelpers

/** A handheld with two screens is one of the family (Emre, 26 Dec 2026): found by itself, chosen by hand, and drawn with every button. */
class TwoScreensTest : SettingsWalk() {
    private val was = listOf("MANUFACTURER", "BRAND", "MODEL").associateWith { ReflectionHelpers.getStaticField<String>(Build::class.java, it) }
    private fun device(maker: String, model: String) = mapOf("MANUFACTURER" to maker, "BRAND" to maker, "MODEL" to model).forEach { (k, v) -> ReflectionHelpers.setStaticField(Build::class.java, k, v) }
    @After fun back() { was.forEach { (k, v) -> ReflectionHelpers.setStaticField(Build::class.java, k, v) }; TvDetect.screensForCheck = null }
    private fun found() = DevicePicture.resolve(context, PictureChoice.AUTO)

    @Test fun knownByName() {
        for ((maker, model) in listOf("AYN" to "Thor", "AYN" to "AYN Thor", "AYN" to "Thor Max", "AYANEO" to "Pocket DS", "AYANEO" to "AYANEO Pocket DS", "Odin" to "AYN Thor", "Anbernic" to "RG DS", "Anbernic" to "RG DDS", "Moorechip" to "Retroid Pocket Duo", "Moorechip" to "Retroid Pocket Duo Lite")) { device(maker, model); assertEquals("$maker $model", DeviceKind.DUAL, found()) }
        // their neighbours keep the picture they had
        for ((maker, model) in listOf("AYN" to "Odin2 Portal", "AYANEO" to "Pocket S", "Retroid" to "Retroid Pocket 5", "Moorechip" to "Retroid Pocket 5")) { device(maker, model); assertEquals("$maker $model", DeviceKind.WIDE, found()) }
        device("Acme", "Thor"); assertEquals("a phone that shares the name", DeviceKind.CONTROLLER, found())
    }
    /** A handheld we've never heard of, by the second screen in its body. A TV on a cable is not one. */
    @Test fun knownByItsScreens() { device("Anbernic", "RG Fold 9")
        assertEquals(DeviceKind.WIDE, found())
        TvDetect.screensForCheck = listOf(TvDetect.Screen(TvDetect.TYPE_INTERNAL, null)); assertEquals(DeviceKind.DUAL, found())
        TvDetect.screensForCheck = listOf(TvDetect.Screen(TvDetect.TYPE_EXTERNAL, TvDetect.CONNECTION_BUILT_IN)); assertEquals(DeviceKind.DUAL, found())
        TvDetect.screensForCheck = listOf(TvDetect.Screen(TvDetect.TYPE_EXTERNAL, TvDetect.CONNECTION_DIRECT)); assertEquals("a TV", DeviceKind.WIDE, found())
        TvDetect.screensForCheck = listOf(TvDetect.Screen(null, null)); assertEquals("Android didn't say", DeviceKind.WIDE, found())
    }
    /** Everything a controller can do, it can do: sticks, both hands, every button on the picture in every style. */
    @Test fun nothingIsMissing() { val s = base.copy(picture = PictureChoice.TWO_SCREENS); s.save(context); assertEquals(PictureChoice.TWO_SCREENS, KeyboardSettings.load(context).picture)
        val c = Controls.of(context, s); assertTrue(c.sticks); assertFalse(c.remote)
        for (b in ButtonStyle.values()) { val v = DevicePictureView(context); v.show(DeviceKind.DUAL, b, true); val dual = v.geoForTest()!!.keys().asSequence().toSet()
            v.show(DeviceKind.WIDE, b, true); assertEquals("$b", v.geoForTest()!!.keys().asSequence().toSet(), dual)
            assertEquals("$b: an upper and a lower screen", 2, DevicePicture.screenBoxes(context, DeviceKind.DUAL, b).size) } }
    /** The close-up: bigger, and still every button; the whole device where that is what you choose. */
    @Test fun closeToTheButtons() { for (b in ButtonStyle.values()) { val v = DevicePictureView(context); v.show(DeviceKind.DUAL, b, true); v.layout(0, 0, 900, 380); val far = v.screenInView(1)!!; v.goClose(true); val near = v.screenInView()!!
            assertTrue("$b: ${near.width()} from ${far.width()}", near.width() > far.width() * 1.3f); val box = DevicePicture.load(context, DeviceKind.DUAL, b, true, close = true)!!.first.documentViewBox; val geo = v.geoForTest()!!
            for (k in geo.keys()) geo.getJSONObject(k).let { g -> if (g.has("y")) assertTrue("$b $k is cut off or faded", g.getDouble("y") >= DevicePicture.CLOSE_FULL && g.getDouble("y") + g.getDouble("h") <= box.bottom) } }
        val a = open(base.copy(picture = PictureChoice.TWO_SCREENS)); a.tabsForCheck(1, null); idle(300); val v = f<DevicePictureView>(a, "guidePicture"); assertTrue(v.close)
        a.tabsForCheck(1, SettingsActivity.YOUR_CONTROLLER); idle(300); assertFalse("choosing the device shows all of it", v.close); a.finish() }
    /** The move between the two: never far in one frame, no redrawing while it runs, and it ends on exactly the picture that stands there without it. */
    @Test fun theGlideIsSmooth() { fun at(on: Boolean) = DevicePictureView(context).also { it.goClose(!on); it.show(DeviceKind.DUAL, ButtonStyle.XBOX, true); it.layout(0, 0, 900, 520) }
        fun look(v: DevicePictureView): IntArray { val b = android.graphics.Bitmap.createBitmap(900, 520, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); return IntArray(900 * 520).also { b.getPixels(it, 0, 900, 0, 0, 900, 520); b.recycle() } }
        /** The same to the eye: nothing sits a whole pixel from where it was (a spot of 10 by 10 pixels would be 25 lighter or darker). */
        fun same(what: String, a: IntArray, b: IntArray) { for (y in 0 until 52) for (x in 0 until 90) { var d = 0; for (j in 0 until 10) for (i in 0 until 10) { val k = (y * 10 + j) * 900 + x * 10 + i; d += (a[k] ushr 24) - (b[k] ushr 24) }; assertEquals("$what, at ${x * 10}, ${y * 10}", 0f, d / 100f, 25f) } }
        for (on in listOf(true, false)) { val v = at(on); val before = look(v); v.goClose(on, glide = true); same("it starts on the picture that was there", before, look(v)); var last = v.drawnRect()!!; var most = 0f; var frames = 0
            while (v.glideLeft > 0) { idle(16); look(v); val r = v.drawnRect()!!; most = maxOf(most, Math.abs(r.top - last.top), Math.abs(r.width() - last.width())); last = r; frames++ }
            val snap = at(on).also { it.goClose(on) }; assertArrayEquals("it ends where it belongs", look(snap), look(v)); assertTrue("$most px in one frame", most < 520 * .06f); assertTrue("$frames frames", frames in 30..40) }
        // turned round half way: on from where it is
        val v = at(true); look(v); v.goClose(true, glide = true); look(v); idle(250); look(v); val mid = v.drawnRect()!!; v.goClose(false, glide = true); look(v); assertEquals("no jump", mid.width(), v.drawnRect()!!.width(), 520 * .06f) }
    /** In Settings the page decides, not the row: close on every page about buttons, whole where you choose the device, and nothing moves while you're on one. */
    @Test fun onePlaceForEachPage() { val a = open(base.copy(picture = PictureChoice.TWO_SCREENS)); a.tabsForCheck(1, null); idle(300); val v = f<DevicePictureView>(a, "guidePicture")
        for (d in listOf(null) + a.doorsForCheck(1)) { a.tabsForCheck(1, d); idle(400); assertEquals("$d", d != SettingsActivity.YOUR_CONTROLLER, v.close); val here = v.drawnRect()
            for (r in rows(a)) { r.requestFocusFromTouch(); idle(30); assertEquals("$d, ${r.rowTitle}", d != SettingsActivity.YOUR_CONTROLLER, v.close); assertEquals("$d, ${r.rowTitle}: it moved", here, v.drawnRect()); assertEquals(0L, v.glideLeft) } }
        a.finish() }
    @Test fun settingsSaysSo() { val a = open(base.copy(picture = PictureChoice.TWO_SCREENS)); a.tabsForCheck(1, null); idle(300)
        assertEquals(DeviceKind.DUAL, f<DevicePictureView>(a, "guidePicture").kind); a.finish() }
    /** On a Thor, Android's strip holds the button for the other screen: a new Inlay leaves it there, and a choice made by hand stays. */
    @Test fun theThorKeepsItsPinButton() { val p = context.getSharedPreferences("none", 0); p.edit().clear().commit()
        device("AYN", "Thor"); assertFalse(fresh().fullHeight); device("AYN", "Odin2 Portal"); assertTrue(fresh().fullHeight)
        device("AYN", "Thor"); base.copy(fullHeight = true).save(context); assertTrue(KeyboardSettings.load(context).fullHeight) }
    /** The lower screen is nearly square, which used to read as an upright handheld without sticks. */
    @Test fun theSameOnBothScreens() { for ((who, screens) in listOf(("AYN" to "AYN Thor") to listOf("w833dp-h468dp-land-369dpi", "w538dp-h468dp-land-369dpi"), ("Moorechip" to "Retroid Pocket Duo") to listOf("w833dp-h468dp-land-369dpi", "w640dp-h480dp-land-320dpi")))
        for (q in screens) { device(who.first, who.second); org.robolectric.RuntimeEnvironment.setQualifiers(q); val c = Controls.of(context, base.copy(picture = PictureChoice.AUTO)); assertEquals("$who $q", DeviceKind.DUAL, c.kind); assertTrue("$who $q: sticks", c.sticks) } }
    /** What's new is drawn bigger than the keyboard: it still shows Split and Two sticks wherever the keyboard has them (a Thor's lower screen). */
    @Test fun whatsNewShowsWhatTheKeyboardCan() { device("AYN", "AYN Thor"); org.robolectric.RuntimeEnvironment.setQualifiers("w538dp-h444dp-land-369dpi"); base.copy(picture = PictureChoice.AUTO).save(context)
        val a = org.robolectric.Robolectric.buildActivity(NewsActivity::class.java).setup().get(); val names = a.pagesForCheck().map { it.title }
        val ways = WaysHero(a, KeyboardSettings.load(a), WayToType.values().toList(), WayToType.SPLIT); ways.measure(android.view.View.MeasureSpec.makeMeasureSpec(1000, 1 shl 30), android.view.View.MeasureSpec.makeMeasureSpec(500, 1 shl 30))
        assertTrue("Split is drawn as one keyboard", ways.kb.measuredWidth >= SplitRoom.need(Layouts.splitHalfUnits(Language.ENGLISH)) * a.resources.displayMetrics.density); a.finish()
        assertTrue("$names", "Type with both sticks" in names) }
    /** The welcome there starts on the way you type, and picking Normal really goes back to it. */
    @Test fun theWelcomeChangesTheWay() { device("AYN", "AYN Thor"); org.robolectric.RuntimeEnvironment.setQualifiers("w538dp-h444dp-land-369dpi"); base.copy(picture = PictureChoice.AUTO, split = true).save(context)
        val a = org.robolectric.Robolectric.buildActivity(WelcomeActivity::class.java).setup().get(); idle(300)
        fun tap(k: Int) { val t = android.os.SystemClock.uptimeMillis(); a.dispatchKeyEvent(android.view.KeyEvent(t, t, 0, k, 0)); idle(90); a.dispatchKeyEvent(android.view.KeyEvent(t, t + 90, 1, k, 0)); idle(800) }
        tap(android.view.KeyEvent.KEYCODE_BUTTON_A); assertEquals(WayToType.SPLIT, (a.shown!!.hero as WaysHero).way)
        tap(android.view.KeyEvent.KEYCODE_DPAD_LEFT); tap(android.view.KeyEvent.KEYCODE_BUTTON_A); assertFalse(KeyboardSettings.load(context).split); a.finish() }
    /** Where Split doesn't fit, a page doesn't draw it either, whatever is saved. */
    @Test fun noHalvesWhereTheyDontFit() { for (q in listOf("w480dp-h312dp-land-xhdpi", "w360dp-h640dp-port-xhdpi")) { org.robolectric.RuntimeEnvironment.setQualifiers(q); base.copy(picture = PictureChoice.HANDHELD, split = true).save(context)
        val a = org.robolectric.Robolectric.buildActivity(NewsActivity::class.java).setup().get(); val h = FewerHero(a, KeyboardSettings.load(a)); h.measure(android.view.View.MeasureSpec.makeMeasureSpec(600, 1 shl 30), android.view.View.MeasureSpec.makeMeasureSpec(600, 1 shl 30))
        assertTrue(q, h.kb.measuredWidth < SplitRoom.need(Layouts.splitHalfUnits(Language.ENGLISH)) * a.resources.displayMetrics.density); a.finish() } }
    private fun fresh(): KeyboardSettings { context.filesDir.walk().filter { it.isFile }.forEach { it.delete() }; return KeyboardSettings.load(context) }
}
