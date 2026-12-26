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
