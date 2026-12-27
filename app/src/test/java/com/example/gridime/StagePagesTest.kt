package com.example.gridime

import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** Drives the pages of [NewsActivity] and [WelcomeActivity] (Stage.kt) with real presses. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
abstract class StageRig {
    val context get() = RuntimeEnvironment.getApplication()
    /** What the person holds. */
    open val device get() = PictureChoice.HANDHELD
    val base get() = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = device)
    /** One task of the app at a time, so nothing runs past its moment. */
    fun idle(ms: Long) {
        val looper = shadowOf(Looper.getMainLooper()); val end = SystemClock.uptimeMillis() + ms
        while (true) { val next = looper.nextScheduledTaskTime.toMillis(); if (next == 0L || next > end) break; looper.runOneTask() }
        (end - SystemClock.uptimeMillis()).let { if (it > 0) ShadowSystemClock.advanceBy(Duration.ofMillis(it)) }
    }
    fun send(a: StageActivity, code: Int, down: Boolean) { val t = SystemClock.uptimeMillis(); a.dispatchKeyEvent(KeyEvent(t, t, if (down) 0 else 1, code, 0)) }
    fun tap(a: StageActivity, code: Int, hold: Long = 90) { send(a, code, true); idle(hold); send(a, code, false) }
    /** On to the page with this picture. */
    internal inline fun <reified H : Hero> until(a: StageActivity) { for (i in 0..12) { if (a.shown!!.hero is H) return; tap(a, KeyEvent.KEYCODE_DPAD_RIGHT); idle(300) }; fail("no such page") }
    fun news(s: KeyboardSettings = base): NewsActivity { s.save(context); return Robolectric.buildActivity(NewsActivity::class.java).setup().get() }
    fun welcome(): WelcomeActivity { KeyboardSettings(showPreview = false, picture = device).save(context); return Robolectric.buildActivity(WelcomeActivity::class.java).setup().get() }
}

/** What the pages do. */
class StagePagesTest : StageRig() {
    private val A = KeyEvent.KEYCODE_BUTTON_A; private val B = KeyEvent.KEYCODE_BUTTON_B; private val START = KeyEvent.KEYCODE_BUTTON_START
    private fun now() = KeyboardSettings.load(context)
    /** The first round with the right presses, then "Finish here", then the last button. */
    private fun learn(a: StageActivity) { idle(500); Learner(a, { c, d -> send(a, c, d) }, ::idle).round(); assertTrue(a.shown!!.hero is RoundsHero); tap(a, KeyEvent.KEYCODE_BUTTON_X); idle(500); assertTrue(a.shown!!.hero is YoursHero) }
    @Test fun xbox() { val a = welcome(); idle(300); tap(a, A); idle(800); assertTrue("no second question", a.shown!!.hero is WaysHero); tap(a, KeyEvent.KEYCODE_DPAD_RIGHT); idle(200); tap(a, A); learn(a); tap(a, A); idle(300)
        val s = now(); assertTrue(a.isFinishing); assertTrue(s.tutorialDone); assertEquals("1.4.0", s.whatsNewSeen); assertEquals(ButtonStyle.XBOX, s.buttonStyle); assertTrue(s.faceSetUp); assertEquals(FaceSetup.BOTTOM, s.face.select); assertTrue(s.split && !s.twoStick) }
    @Test fun nintendoSwapped() { val a = welcome(); idle(300); repeat(2) { tap(a, KeyEvent.KEYCODE_DPAD_DOWN); idle(60) }; tap(a, B); idle(800); val h = a.shown!!.hero as FacesHero; assertEquals(ButtonStyle.SWITCH, h.style); tap(a, KeyEvent.KEYCODE_BUTTON_X); idle(200); assertTrue("a wrong one does nothing", a.shown!!.hero === h); tap(a, A); idle(1300)
        val f = now().face; assertEquals(FaceSetup.RIGHT, f.select); assertEquals(FaceSetup.BOTTOM, f.close); assertEquals(listOf(100, 99, 96, 97), f.sends); assertTrue(a.shown!!.hero is WaysHero); tap(a, A); idle(500); val l = a.shown!!.hero as LessonHero; l.toLetter("h"); tap(a, A); idle(100); assertEquals("A types", "h", l.textForCheck) }
    @Test fun nintendoBottom() { val a = welcome(); idle(300); repeat(2) { tap(a, KeyEvent.KEYCODE_DPAD_DOWN); idle(60) }; tap(a, A); idle(800); tap(a, A); idle(1300); assertEquals(FaceSetup.BOTTOM, now().face.select); assertEquals(FaceSetup.RIGHT, now().face.close) }
    @Test fun skip() { val a = welcome(); idle(300); val before = now().face; send(a, START, true); idle(900); send(a, START, false); idle(200); assertTrue(a.isFinishing); assertEquals(before, now().face); assertTrue(now().tutorialDone) }
    @Test fun aTapOnStartDoesNotSkip() { val a = welcome(); idle(300); tap(a, START, 200); idle(1500); assertFalse(a.isFinishing) }
    @Test fun from13() { val f = FaceSetup(select = FaceSetup.RIGHT, close = FaceSetup.BOTTOM); base.copy(whatsNewSeen = "1.3.0", faceSetup = f.save()).save(context); val s = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(500)
        assertEquals(NewsActivity::class.java.name, shadowOf(s).nextStartedActivity.component!!.className); assertNull(shadowOf(s).nextStartedActivity); val a = Robolectric.buildActivity(NewsActivity::class.java).setup().get(); idle(300); val n = a.pagesForCheck().size; repeat(n) { tap(a, KeyEvent.KEYCODE_BUTTON_B); idle(300) }; assertTrue(a.isFinishing); assertEquals(f, now().face); assertEquals("1.4.0", now().whatsNewSeen); assertFalse(WhatsNew.shouldShow(now())) }
    @Test fun newPlayer() { KeyboardSettings().save(context); val s = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(300); assertEquals(WelcomeActivity::class.java.name, shadowOf(s).nextStartedActivity.component!!.className) }
    @Test fun theRealSwitch() { val a = news(); idle(300); until<WaysHero>(a); val h = a.shown!!.hero as WaysHero; for (w in listOf(WayToType.SPLIT, WayToType.TWO_STICKS, WayToType.NORMAL)) { send(a, KeyEvent.KEYCODE_BUTTON_R2, true); idle(50); tap(a, KeyEvent.KEYCODE_BUTTON_THUMBL); send(a, KeyEvent.KEYCODE_BUTTON_R2, false); idle(100); assertEquals(w, h.way) }; idle(5000); assertEquals("yours now: it stops showing itself", WayToType.NORMAL, h.way); assertFalse("nothing saved", now().split) }
    @Test fun changeYours() { val a = news(); idle(300); until<JobHero>(a); tap(a, KeyEvent.KEYCODE_BUTTON_L1); idle(200); tap(a, KeyEvent.KEYCODE_BUTTON_Y); idle(200); assertEquals("What each button does", shadowOf(a).nextStartedActivity.getStringExtra(SettingsActivity.EXTRA_GO_TO)); assertTrue(a.isFinishing) }
    @Test fun coverKeepsItsWord() { val a = news(); idle(300); val p = a.pagesForCheck(); for ((promise, page) in listOf("Type with both sticks" to "Type with both sticks", "Button mapping" to "Button mapping", "Inlay for Windows" to "Inlay for Windows")) assertEquals(promise, p.any { it.title == page }, p[0].headlines.any { it.second == promise }) }
    @Test fun theLastThemeOnlySaysHowMany() { val a = news(); idle(300); val i = a.pagesForCheck().indexOfFirst { it.title == "Two new themes" }; repeat(i) { tap(a, KeyEvent.KEYCODE_DPAD_RIGHT); idle(100) }; repeat(2) { tap(a, KeyEvent.KEYCODE_BUTTON_R1); idle(100) }
        assertEquals("And three more", a.shown!!.heading!!.text.toString()); assertEquals("a hint where to begin, and no more", "Start where your buttons light up.", (a.shown!!.line as TextView).text.toString()) }
    /** Found already: a thank-you in the same place, and still not a name. Everyone else sees the page as it was. */
    @Test fun thanksForFinding() { fun last(a: StageActivity): List<String> { idle(300); until<ThemesHero>(a); repeat(2) { tap(a, KeyEvent.KEYCODE_BUTTON_R1); idle(100) }; return listOf(a.shown!!.page.names.last(), a.shown!!.heading!!.text.toString(), (a.shown!!.line as TextView).text.toString()) }
        assertEquals(listOf("Found", "And the three you found", ThemesHero.THANKS), last(news(base.copy(retroUnlocked = true)))); assertEquals(listOf("? ? ?", "And three more", "Start where your buttons light up."), last(news())) }
    /** Every quiet word stands where the light is calm: never on more of it than TourContrastTest measures words on. */
    @Test fun wordsStandInTheCalm() { val light = InlayLight(Design.BRAND_ACCENT); val most = android.graphics.Color.luminance(light.most(0f, Calm.MOST[0], Calm.MOST[1])) + .0004f; val o = FloatArray(2); var seen = 0; val pages = HashSet<String>(); val out = ArrayList<String>()
        for (q in listOf("w833dp-h468dp-land-369dpi", "w360dp-h740dp-port-xxhdpi", "w480dp-h312dp-land-xhdpi", "w620dp-h540dp-land-xhdpi", "w960dp-h540dp-land-television-xhdpi")) { org.robolectric.RuntimeEnvironment.setQualifiers(q)
            val first = welcome(); val more = (1..first.pagesForCheck().lastIndex).map { page -> { Robolectric.buildActivity(WelcomeActivity::class.java, null as android.content.Intent?).create(android.os.Bundle().apply { putInt("page", page) }).start().resume().visible().get() } }; idle(300)
            for (open in listOf<() -> StageActivity>({ news() }, { first }) + more) { val a = open(); idle(300); val n = if (a is NewsActivity) a.pagesForCheck().size else 1; for (i in 0 until n) { val v = a.shown!!; val calm = v.ground.calmForCheck; val w = v.width.toFloat(); val h = v.height.toFloat()
                for (k in 0 until v.childCount) { val s = v.getChildAt(k); if (s === v.ground || s === v.hero && !v.hero.wordy || s === v.hero.hands || s === v.asks || s.width == 0) continue; val pad = if (s === v.bar) 0 else 1; seen++
                    val right = (s as? TextView)?.layout?.let { l -> s.left + (0 until l.lineCount).maxOf { l.getLineRight(it) }.toInt() } ?: s.right; for (x in listOf(s.left + pad, (s.left + right) / 2, right - pad)) for (y in if (s === v.bar) listOf(s.top + s.height / 4, s.bottom) else listOf(s.top + pad, (s.top + s.bottom) / 2, s.bottom - pad)) { calm.at(x / w, y / h, o); if (android.graphics.Color.luminance(light.most(0f, o[0], o[1])) > most) out += "$q, ${v.page.title}, ${s.javaClass.simpleName} at ${x / w}, ${y / h}: ${o.toList()}" } }
                pages += "${v.page.title}"; if (a is NewsActivity) { tap(a, KeyEvent.KEYCODE_DPAD_RIGHT); idle(300) } }; a.finish(); idle(100) } }
        println("calm: $seen places on $pages"); assertTrue("$seen looked at", seen > 200); assertTrue(out.joinToString("\n"), out.isEmpty()) }
    /** The Windows page: Inlay's own key is never beside the pointer while the keyboard is open, as in the Windows app. */
    @Test fun theKeyOrTheKeyboard() { val a = news(); idle(300); until<PcHero>(a); val h = a.shown!!.hero as PcHero; var k = h.keyForCheck; var s = h.showsForCheck; assertEquals("the key is there at first", 1f, k, 0f); var most = 0f; val told = ArrayList<String>()
        repeat(1100) { idle(16); val k2 = h.keyForCheck; val s2 = h.showsForCheck; assertTrue("both at ${it * 16} ms: key $k2, keyboard $s2", k2 == 0f || s2 == 0f); most = maxOf(most, kotlin.math.abs(k2 - k), kotlin.math.abs(s2 - s)); if (s2 == 1f && s < 1f) told += "keyboard"; if (k2 == 1f && k < 1f) told += "key"; k = k2; s = s2 }
        assertEquals("the keyboard comes, then the key comes back", listOf("keyboard", "key"), told.take(2)); assertTrue("nothing jumps: $most in one picture", most < .3f) }
    /** Coming from 1.3 as 1.3 saved it, on every kind of screen: found sees the thanks, everyone else the question, and neither a word of the other. */
    @Test fun eachSeesTheirOwn() { for (found in listOf(true, false, null)) for (q in listOf("w833dp-h468dp-land-369dpi", "w360dp-h740dp-port-xxhdpi", "w480dp-h312dp-land-xhdpi", "w960dp-h540dp-land-television-xhdpi")) { org.robolectric.RuntimeEnvironment.setQualifiers(q)
        base.copy(whatsNewSeen = "1.3.0").save(context); val f = java.io.File(context.filesDir, "settings.json"); val o = org.json.JSONObject(f.readText()); if (found == null) o.remove("retro_unlocked") else o.put("retro_unlocked", found); f.writeText(o.toString())
        val a = Robolectric.buildActivity(NewsActivity::class.java).setup().get(); idle(300); until<ThemesHero>(a); repeat(2) { tap(a, KeyEvent.KEYCODE_BUTTON_R1); idle(100) }; val said = (a.pagesForCheck().flatMap { it.names + it.title + it.line } + a.shown!!.heading!!.text + (a.shown!!.line as? TextView)?.text).map { "$it" }; val short = a.shown!!.line == null; val where = "$found on $q"
        val thanks = listOf("Found", "And the three you found", ThemesHero.THANKS); val ask = listOf("? ? ?", "And three more", ThemesHero.HINT); val (yes, no) = if (found == true) thanks to ask else ask to thanks
        for (w in if (short) yes.take(2) else yes) assertTrue("$where: $w", w in said); for (w in no) assertFalse("$where: $w", w in said); a.finish(); idle(100) } }
    /** What's new can be left from any page the way the tour can, and then it counts as seen. */
    @Test fun skipWhatsNew() { val a = news(base.copy(whatsNewSeen = "1.3.0")); idle(300); repeat(2) { tap(a, KeyEvent.KEYCODE_DPAD_RIGHT); idle(200) }; tap(a, START, 200); idle(1500); assertFalse("a tap doesn't", a.isFinishing); assertEquals(2, a.pagesForCheck().indexOf(a.shown!!.page))
        send(a, START, true); idle(900); send(a, START, false); idle(200); assertTrue(a.isFinishing); assertEquals(WhatsNew.VERSION, now().whatsNewSeen) }
    @Test fun everyPageBetweenSaysHow() { val p = news().pagesForCheck(); assertEquals(p.drop(1).dropLast(1), p.filter { it.keys.last() == "Hold {START} to skip" }) }
    @Test fun windowsIsTheLastPage() { val p = news().pagesForCheck(); assertEquals(WhatsNew.WINDOWS, p.last().title == "Inlay for Windows"); assertEquals("the cover says so too", WhatsNew.WINDOWS, p[0].headlines.any { "Windows" in it.second }) }
    @Test fun everyWayHasItsSign() { val a = news(); assertNotNull(a.pagesForCheck().first { it.title == "Three ways to type" }.sign); assertTrue(welcome().pagesForCheck().filter { it.title == "Pick how you type" }.all { it.sign != null }) }
    /** The jobs change buttons by themselves until you press: then they are yours, as you have them. */
    @Test fun aPressShowsWhatIsYours() { val a = news(); idle(300); until<JobHero>(a); val h = a.shown!!.hero as JobHero; val own = h.mapForCheck(); idle(4000); assertNotEquals("it shows a swap", own, h.mapForCheck()); assertEquals("every button still has one job", own.values.toSet(), h.mapForCheck().values.toSet()); tap(a, KeyEvent.KEYCODE_BUTTON_L1); idle(100); assertEquals(own, h.mapForCheck()); idle(6000); assertEquals("it stops showing itself", own, h.mapForCheck()) }
    /** Everything you can move is on the page: that is what it says. */
    @Test fun everyJobIsThere() { val a = news(); idle(300); until<JobHero>(a); assertEquals(Job.MAPPABLE.toSet(), (a.shown!!.hero as JobHero).mapForCheck().keys) }
    /** Six jobs are on the page; the button of another brings its job in. */
    @Test fun anyButtonAnswers() { val a = news(); idle(300); until<JobHero>(a); val h = a.shown!!.hero as JobHero; assertEquals(6, h.shownForCheck().size); for ((code, button) in listOf(KeyEvent.KEYCODE_BUTTON_L1 to ControllerButton.L1, KeyEvent.KEYCODE_BUTTON_THUMBR to ControllerButton.R3, KeyEvent.KEYCODE_BUTTON_X to ControllerButton.X)) { tap(a, code); idle(50)
        assertTrue("$button", h.mapForCheck().entries.first { it.value == button }.key in h.shownForCheck()) } }
    private fun look(a: StageActivity): android.graphics.Bitmap { val v = a.window.decorView; return android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) } }
    /** How far apart two pictures are at their most different spot (of 255), looked at every fifth pixel. */
    private fun apart(a: android.graphics.Bitmap, b: android.graphics.Bitmap): Int { var m = 0; for (y in 0 until a.height step 5) for (x in 0 until a.width step 5) { val p = a.getPixel(x, y); val q = b.getPixel(x, y); if (p != q) for (s in listOf(0, 8, 16)) m = maxOf(m, kotlin.math.abs((p shr s and 255) - (q shr s and 255))) }; return m }
    /** The cover's light goes round for ever: a round ends on the picture the next one begins with, and no moment jumps. */
    @org.junit.After fun driftAgain() { StageGround.drifts = true }
    @Test fun theCoverLoopsWithoutASeam() = seam(false)
    /** The same with keys pressed now and then: those are meant to be quick, but the round still ends where it began. */
    @Test fun theCoverLoopsWithPresses() { assertTrue("on (U36-1B)", CoverKeys.presses); seam(true) }
    private fun seam(pressed: Boolean) { CoverKeys.presses = pressed; try { round(pressed) } finally { CoverKeys.presses = true } }
    private fun round(pressed: Boolean) { StageGround.drifts = false; val a = news(); idle(CoverKeys.LEAD + CoverKeys.RISE + 200); val one = look(a); var last = one; var most = 0; var moved = 0
        val t0 = android.os.SystemClock.uptimeMillis(); while (true) { val left = CoverKeys.ROUND - (android.os.SystemClock.uptimeMillis() - t0); if (left <= 0) break; idle(minOf(100L, left)); val v = look(a); most = maxOf(most, apart(last, v)); moved = maxOf(moved, apart(one, v)); last = v }
        val late = android.os.SystemClock.uptimeMillis() - t0 - CoverKeys.ROUND; assertTrue("a round ends where it began: ${apart(one, last)}, $late ms late", late < 20 && apart(one, last) <= 2); assertTrue("you can see it move: $moved", moved >= 25); if (pressed) assertTrue("you can see a press: $most", most > 12) else assertTrue("and it never jumps: $most in a tenth of a second", most <= 12) }
    /** On the way to the hidden themes the last keyboard goes altogether: only the dark keys are left, on plain ground. */
    @Test fun nothingBehindTheSecret() { val a = news(); idle(300); until<ThemesHero>(a); idle(700); val h = a.shown!!.hero as ThemesHero; val shots = HashMap<Int, android.graphics.Bitmap>()
        for (from in listOf(0, 1)) { h.stop(); h.wear(from); idle(900); h.wear(2); idle(1200); val v = look(a); shots[from] = v; val at = IntArray(2); h.getLocationInWindow(at); val ground = v.getPixel(at[0] + 3, at[1] + h.kb.top + 40)
            for (y in h.kb.top until h.height step 3) for (x in listOf(.02f, .1f, .2f, .28f, .72f, .8f, .9f, .98f)) assertEquals("from $from at $x, $y", ground, v.getPixel(at[0] + (h.width * x).toInt(), at[1] + y)) } }
    /** Small lines are a whole number of pixels on every screen, and a sign's line grows with the sign. */
    @Test fun linesAreWholePixels() { for (dp in listOf(1f, 1.33f, 1.5f, 2f, 2.3f, 2.625f, 3f, 3.5f)) for (v in listOf(StageInk.line(dp, Design.STROKE_HAIRLINE), StageInk.signLine(8 * dp), StageInk.signLine(16 * dp))) { assertEquals(v.toInt().toFloat(), v, 0f); assertTrue(v >= 1) }; assertTrue(StageInk.signLine(40f) > StageInk.signLine(20f)) }
    /** The two-screen handheld is the kit's own parts: the same buttons and sticks as the wide one, and the upper screen is the one with the keyboard. */
    @Test fun twoScreens() { for (style in ButtonStyle.values()) { val css = DevicePicture.load(context, DeviceKind.DUAL, style)!!.second; val wide = DevicePicture.load(context, DeviceKind.WIDE, style)!!.second; val g = css.getJSONObject("_geo"); val w = wide.getJSONObject("_geo"); for (k in listOf("A", "B", "X", "Y", "LS", "RS", "Dup", "START")) { assertEquals("$style $k", w.getJSONObject(k).getDouble("w"), g.getJSONObject(k).getDouble("w"), .01); assertEquals(wide.getString(k), css.getString(k)) }
        val top = DevicePicture.screenBox(context, DeviceKind.DUAL, style)!!; assertEquals("16:9", 16 / 9f, top.width() / top.height(), .02f)
        val both = DevicePicture.screenBoxes(context, DeviceKind.DUAL, style); assertEquals(2, both.size); assertTrue("the first is the upper one, the hinge between them", both[1].top > both[0].bottom + 20) } }
    /** Which screen a keyboard opens on isn't Inlay's to decide, and nobody has tried it on a real one: the tile shows the handheld and its buttons, and no keyboard on either screen. */
    @Test fun theTwoScreenTilePromisesNoMore() { assertFalse(Regex("top|bottom|lower|upper|pin").containsMatchIn(Tile.SCREENS.detail)); val a = news(); idle(300); until<TilesHero>(a); val v = TilesHero::class.java.getDeclaredField("device").apply { isAccessible = true }.get(a.shown!!.hero) as DevicePictureView
        val lit = LinkedHashSet<String>(); repeat(40) { idle(100); val b = look(a); lit += v.held; val at = IntArray(2); v.getLocationInWindow(at); for (n in 0..1) v.screenInView(n)!!.let { q -> val ground = b.getPixel((at[0] + q.centerX()).toInt(), (at[1] + q.centerY()).toInt()); for (y in listOf(.6f, .75f, .9f)) assertEquals("screen $n", ground, b.getPixel((at[0] + q.left + q.width() * .3f).toInt(), (at[1] + q.top + q.height() * y).toInt())) }; b.recycle() }
        assertTrue("its buttons light: $lit", lit.size >= 4) }
    /** Nothing is promised that isn't there: no wallpaper colours before Android 12, and the way to Inlay for Windows is a real row in Settings. */
    @Test fun noWallpaperPromiseOnOldAndroid() { org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build.VERSION::class.java, "SDK_INT", 30); val tone = Palette::class.java.getDeclaredField("wallpaperTone").apply { isAccessible = true }; tone.set(Palette, null)
        val a = news(); val t = a.pagesForCheck().map { it.title }; assertTrue("$t", t.any { it == "Also new" }); assertTrue(Palette.tones.size <= Palette.WALLPAPER); until<TilesHero>(a); val f = TilesHero::class.java.getDeclaredField("tiles").apply { isAccessible = true }.get(a.shown!!.hero) as List<*>; assertTrue("$f", Tile.WALLPAPER !in f && Tile.ACCENTS in f) }
    @Test fun windowsIsWhereWeSay() = assertEquals(WhatsNew.WINDOWS, "Inlay for Windows" in traces())
    /** Everywhere the app speaks of Inlay for Windows: What's new's pages and cover, and every row Settings has or Find can go to. */
    private fun traces(): List<String> { val n = news(); idle(300); val p = n.pagesForCheck(); val told = p.flatMap { q -> listOf(q.title, q.foot.orEmpty()) + q.headlines.map { it.second } }; n.finish()
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(500); val rows = a.findIndex(); a.finish()
        return (told + rows.flatMap { listOf(it.title, it.text) } + SettingsFind.search(rows, "windows").map { it.title }).filter { t -> listOf("windows", "your pc").any { it in t.lowercase() } } }
    /** One switch for all of it: for a version that goes out before the Windows app is public. */
    @Test fun noTraceOfWindowsWhenOff() { val was = WhatsNew.WINDOWS; SettingsFind.WORDS
        try { WhatsNew.WINDOWS = true; val on = traces(); assertTrue("$on", on.count { it == "Inlay for Windows" } >= 3 && "Send the link to your PC" in on)
            WhatsNew.WINDOWS = false; assertEquals(emptyList<String>(), traces()) } finally { WhatsNew.WINDOWS = was } }
    /** Inlay for Windows: the left stick is what moves the pointer. It leans the pointer's way while that moves, lights up, and rests when it has arrived. */
    @Test fun theStickMovesThePointer() { org.junit.Assume.assumeTrue("its page is off with WhatsNew.WINDOWS", WhatsNew.WINDOWS); val a = news(); idle(300); until<PcHero>(a); val h = a.shown!!.hero as PcHero; val v = h.hands; idle(700); var moved = 0; var rested = 0
        val b = android.graphics.Bitmap.createBitmap(a.window.decorView.width, a.window.decorView.height, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b)
        fun lit(): Boolean { b.eraseColor(0); v.draw(c); val r = v.drawnRect()!!; for (y in r.top.toInt()..r.centerY().toInt() step 2) for (x in r.left.toInt()..r.centerX().toInt() step 2) { val p = b.getPixel(x, y); if (android.graphics.Color.alpha(p) > 200 && android.graphics.Color.blue(p) > 200 && android.graphics.Color.red(p) < 150) return true }; return false }
        repeat(60) { val was = h.pointer(); idle(33); a.window.decorView.draw(c); val now = h.pointer(); val dx = now.x - was.x; val dy = now.y - was.y; val s = v.stickPush["LS"]
            if (kotlin.math.hypot(dx, dy) > 2f) { moved++; assertNotNull("the pointer moves by itself", s); assertTrue("the stick points another way", s!!.x * dx + s.y * dy > 0); if (moved % 6 == 0) assertTrue("a pushed stick is lit", lit()) }
            else if (s == null) rested++ }
        assertTrue("moved $moved", moved > 15); assertTrue("rested $rested", rested > 5) }
    /** A two-screen handheld: the first page with your buttons goes in to them once; after that the picture is there already, on the way back too. */
    @Test fun itGlidesInOnce() { val a = news(base.copy(picture = PictureChoice.TWO_SCREENS)); idle(300); until<WaysHero>(a); tap(a, KeyEvent.KEYCODE_DPAD_RIGHT); val v = a.shown!!.hero.hands!!; assertTrue(v.close); assertTrue("it moves in", v.glideLeft > 500); look(a).recycle(); idle(1100); look(a).recycle(); assertEquals("and is there", 0L, v.glideLeft)
        tap(a, KeyEvent.KEYCODE_DPAD_RIGHT); assertTrue(a.shown!!.hero is JobHero); assertTrue(a.shown!!.hero.hands!!.close); assertEquals("not again", 0L, a.shown!!.hero.hands!!.glideLeft); idle(200); tap(a, KeyEvent.KEYCODE_DPAD_LEFT); assertEquals("nor on the way back", 0L, a.shown!!.hero.hands!!.glideLeft) }
    /** On the Odin the window is taller than Android's own number for it (its bars are hidden here): the page fills what is really there. */
    @Test fun fillsTheRealWindow() { val a = news(); idle(300); until<WaysHero>(a); val root = a.shown!!.parent as ViewGroup; val dp = root.resources.displayMetrics.density; val more = (root.height + 40 * dp).toInt()
        root.layoutParams = root.layoutParams.apply { height = more }; idle(200)
        assertEquals("made for the real height", more / dp, a.shown!!.room.height, 1.5f); assertEquals("still the same page", "Three ways to type", a.shown!!.page.title) }
    @Test fun leavesNothingBehind() { val a = news(); idle(300); repeat(4) { tap(a, KeyEvent.KEYCODE_DPAD_RIGHT); idle(400) }; val root = (a.window.decorView.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0) as android.view.ViewGroup); assertEquals("one page at a time", 1, root.childCount) }
}

/** One press, one sound, right away; and a page that plays by itself is silent. */
class StageSoundTest : StageRig() {
    private lateinit var ear: SoundEar
    private fun hear(a: StageActivity) { ear = SoundEar(StageActivity::class.java.getDeclaredField("feedback").apply { isAccessible = true }.get(a) as Feedback); ear.load(); ear.idle(100) }
    private fun StageActivity.hears(what: String, code: Int, want: String?, then: Long = 1500) {
        ear.start(); send(this, code, true); ear.listen(); val first = ear.sounds.toList(); ear.idle(90); send(this, code, false); ear.idle(then)
        assertEquals("$what, at once: $ear", listOfNotNull(want), first); assertEquals("$what: $ear", listOfNotNull(want), ear.sounds)
    }
    @Test fun whatsNew() { val a = news(); hear(a); ear.start(); ear.idle(4000); assertEquals("the cover plays by itself: $ear", emptyList<String>(), ear.sounds)
        a.hears("Show me", KeyEvent.KEYCODE_BUTTON_A, "type"); fun quiet(what: String, ms: Long) { ear.start(); ear.idle(ms); assertEquals("$what, by itself: $ear", emptyList<String>(), ear.sounds) }
        until<WaysHero>(a); quiet("the ways", 6000); a.hears("RT alone", KeyEvent.KEYCODE_BUTTON_R2, null); a.hears("L3 alone", KeyEvent.KEYCODE_BUTTON_THUMBL, null)
        send(a, KeyEvent.KEYCODE_BUTTON_R2, true); a.hears("RT + L3", KeyEvent.KEYCODE_BUTTON_THUMBL, "move"); send(a, KeyEvent.KEYCODE_BUTTON_R2, false)
        a.hears("Next", KeyEvent.KEYCODE_BUTTON_A, "move"); assertTrue("the newest of the ways comes right after them", a.shown!!.hero is SticksHero); until<JobHero>(a); quiet("the jobs", 11000); a.hears("another button", KeyEvent.KEYCODE_BUTTON_L1, "move"); a.hears("Back", KeyEvent.KEYCODE_BUTTON_B, "back")
        until<FewerHero>(a); quiet("fewer keys", 6000); a.hears("Switch", KeyEvent.KEYCODE_BUTTON_R1, "move"); a.hears("Next", KeyEvent.KEYCODE_BUTTON_A, "move"); assertTrue(a.shown!!.hero is TilesHero); quiet("the tiles, a whole round", 16000)
        until<ThemesHero>(a); quiet("the themes", 7000); a.hears("another theme", KeyEvent.KEYCODE_BUTTON_R1, "move"); if (WhatsNew.WINDOWS) { a.hears("Next", KeyEvent.KEYCODE_BUTTON_A, "move"); assertTrue(a.shown!!.hero is PcHero); quiet("the PC, a whole round", 16000) }; ear.start(); tap(a, KeyEvent.KEYCODE_BUTTON_A); ear.listen(); assertEquals("Done: $ear", listOf("confirm"), ear.sounds) }
    @Test fun welcomed() { val a = welcome(); hear(a); repeat(2) { a.hears("Find yours", KeyEvent.KEYCODE_DPAD_DOWN, "move") }; a.hears("the lit one", KeyEvent.KEYCODE_BUTTON_B, "confirm"); a.hears("which one types", KeyEvent.KEYCODE_BUTTON_A, "confirm"); a.hears("Two halves", KeyEvent.KEYCODE_DPAD_RIGHT, "move"); a.hears("Next", KeyEvent.KEYCODE_BUTTON_A, "move")
        val h = a.shown!!.hero as LessonHero; a.hears("one key along", KeyEvent.KEYCODE_DPAD_RIGHT, "move"); for (c in "hell") { h.toLetter("$c"); ear.idle(100); a.hears("$c", KeyEvent.KEYCODE_BUTTON_A, "type") } }
}

/** Every page, on every kind of screen: no words cut off, nothing off the screen, nothing on top of anything else. */
open class StageFitTest : StageRig() {
    private fun check(a: StageActivity, page: String) { val seen = ArrayList<Pair<String, Rect>>(); val wrong = ArrayList<String>()
        fun walk(v: View) { if (v.visibility != View.VISIBLE) return; val r = Rect()
            if (v is TextView) { v.getGlobalVisibleRect(r); seen += "'${v.text}'" to r; val l = v.layout; if (l != null && l.lineCount > 0 && (l.getEllipsisCount(l.lineCount - 1) > 0 || l.height > v.height + 2 || l.lineCount > v.maxLines)) wrong += "cut off: '${v.text}'" }
            else if (v is Hero || v is StageNames || v is StageKind || v is StageCue || v is TypeLine || v is JobRow || v is StageLines || v is Lockup || v is DevicePictureView || v is BadgeLineView || v is ControlBar) { v.getGlobalVisibleRect(r); if (v is DevicePictureView) v.inkShare().let { k -> val (w, h) = v.width to v.height; r.set(r.left + (k.left * w).toInt(), r.top + (k.top * h).toInt(), r.left + (k.right * w).toInt(), r.top + (k.bottom * h).toInt()) }          // what is drawn, not the empty room round it
                seen += v.javaClass.simpleName to r; if (v !is DevicePictureView && (r.width() < v.width - 2 || r.height() < v.height - 2)) wrong += "off the screen: ${v.javaClass.simpleName}" }
            if (v is ViewGroup && v !is Hero) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(a.window.decorView); for (i in seen.indices) for (j in i + 1 until seen.size) if ("CoverKeys" !in listOf(seen[i].first, seen[j].first) && Rect.intersects(seen[i].second, seen[j].second)) wrong += "${seen[i]} touches ${seen[j]}"
        assertTrue("$page: $wrong", wrong.isEmpty()) }
    @Test fun whatsNew() { val a = news(); idle(1700); check(a, "cover"); for (i in 1 until a.pagesForCheck().size) { tap(a, KeyEvent.KEYCODE_DPAD_RIGHT); repeat(3) { idle(1900); check(a, a.pagesForCheck()[i].title) } } }
    @Test fun welcomed() { val a = welcome(); idle(500); if (a.shown!!.hero !is FacesHero) return; check(a, "find"); repeat(2) { tap(a, KeyEvent.KEYCODE_DPAD_DOWN); idle(300); check(a, "find") }; tap(a, KeyEvent.KEYCODE_BUTTON_A); idle(900); check(a, "which"); tap(a, KeyEvent.KEYCODE_BUTTON_B); idle(300); check(a, "which, picked"); idle(900)
        if (a.shown!!.hero is WaysHero) { check(a, "ways"); tap(a, KeyEvent.KEYCODE_BUTTON_B); idle(700) }; 
        // every turn's first words, and every screen between the rounds
        for (guard in 0..12) { val h = a.shown!!.hero; if (h is LessonHero) { for (i in h.lessonsForCheck.indices) { h.jumpForCheck(i); idle(400); check(a, h.titleForCheck!!) }; h.jumpForCheck(h.lessonsForCheck.size); idle(500) } else { check(a, a.shown!!.page.title); if (h is YoursHero) return; tap(a, KeyEvent.KEYCODE_BUTTON_B); idle(600) } }; fail("the last page never came") }
}
@Config(sdk = [34], qualifiers = "w833dp-h421dp-land-369dpi") class StageFitOdinItselfTest : StageFitTest()
@Config(sdk = [34], qualifiers = "w480dp-h312dp-land-xhdpi") class StageFitSmallTest : StageFitTest()
@Config(sdk = [34], qualifiers = "w360dp-h640dp-port-xhdpi") class StageFitUprightTest : StageFitTest()
@Config(sdk = [34], qualifiers = "w620dp-h540dp-land-xhdpi") class StageFitSquareTest : StageFitTest()
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") class StageFitTvTest : StageFitTest()
/** The smallest 4:3 screen of a two-screen handheld (Anbernic RG DS, our guess of its size). */
@Config(sdk = [34], qualifiers = "w427dp-h320dp-land-xhdpi") class StageFitTinyTest : StageFitTest() { override val device get() = PictureChoice.TWO_SCREENS }
/** The same with a two-screen handheld in your hands: the tallest picture there is. */
@Config(sdk = [34], qualifiers = "w833dp-h421dp-land-369dpi") class StageFitTwoScreensTest : StageFitTest() { override val device get() = PictureChoice.TWO_SCREENS }
@Config(sdk = [34], qualifiers = "w620dp-h540dp-land-xhdpi") class StageFitTwoScreensLowerTest : StageFitTest() { override val device get() = PictureChoice.TWO_SCREENS }
