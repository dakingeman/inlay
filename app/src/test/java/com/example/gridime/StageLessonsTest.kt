package com.example.gridime

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test

/** Does every turn of the welcome the way its own words say, with the buttons that have the jobs now. */
class Learner(private val a: StageActivity, private val press: (Int, Boolean) -> Unit, private val wait: (Long) -> Unit, private val step: Long = 40) {
    val h get() = a.shown!!.hero as LessonHero; private val kb get() = h.kb
    private val s = KeyboardSettings.load(a); private val remote = Controls.of(a, s).remote; private val two = JobHints.twoStick
    /** Where the right button types, A and B are the other way round on the way in. */
    private fun send(code: Int, down: Boolean) = press(if (s.face.select != FaceSetup.RIGHT) code else when (code) { KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_BUTTON_B; KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BUTTON_A; else -> code }, down)
    fun tap(code: Int, hold: Long = 90) { send(code, true); wait(hold); send(code, false); wait(60) }
    private fun code(j: Job) = JobHints.map.buttonFor(j)!!
    private fun half(right: Boolean) = JobMap.halfButtons(s.twoStickPreset)[if (right) 1 else 0]
    private fun walk(what: String, go: () -> Boolean?) { for (i in 0 until 60) when (go()) { true -> return; null -> fail("$what isn't there"); else -> wait(step) }; fail("never got to $what") }
    private var right = false
    private fun to(l: String) { if (two) { right = true; kb.steer(true, 0, 0); if (kb.stepsTo(l) >= 60 || kb.stepTowards(l) == null) { right = false; kb.steer(false, 0, 0) } }; walk(l) { kb.stepTowards(l) } }
    private val typing get() = if (remote) KeyEvent.KEYCODE_DPAD_CENTER else if (two) half(right) else code(Job.TYPE)
    private fun type(l: String, hold: Long = 90) { to(l); wait(120); tap(typing, hold) }
    private fun key(t: KeyType, j: Job) { if (remote) { walk("$t") { kb.stepToKey(t) }; tap(KeyEvent.KEYCODE_DPAD_CENTER) } else tap(code(j)) }
    private fun back() = tap(if (two) KeyEvent.KEYCODE_DPAD_LEFT else code(Job.CURSOR_LEFT))
    fun turn() { when (val t = h.titleForCheck!!) {
        "Type hello" -> for (c in "hello") type("$c")
        "Add the capital Z" -> { key(KeyType.SHIFT, Job.SHIFT); type("z") }
        "Delete the extra d" -> key(KeyType.DELETE, Job.DELETE)
        "Add the space" -> key(KeyType.SPACE, Job.SPACE)
        "Search for it" -> key(KeyType.ENTER, Job.ENTER)
        "Add the é" -> { if (two) to("e"); tap(typing, 1300); if (kb.isAccentsOpen()) tap(typing) }
        "Take the suggestion" -> if (Controls.of(a, s).sticks) tap(code(Job.TAKE_SUGGESTION)) else { walk("the word") { kb.stepToTool(Tool.WORD) }; tap(typing) }
        "Add the 5" -> { key(KeyType.LAYER, Job.SYMBOLS); type("5") }
        "Switch how you type" -> { send(code(Job.SHIFT), true); wait(500); tap(code(Job.KEYBOARD_SIZE)); wait(200); send(code(Job.SHIFT), false) }
        "Fix the typo" -> { back(); type("i") }
        "Copy the 3" -> { tap(code(Job.SELECT_TEXT)); wait(500); back(); if (two) { kb.steer(false, 0, 0); right = false }; walk("Copy") { kb.stepToTool(Tool.COPY) }; tap(typing) }
        "Clear it all" -> { repeat(2) { tap(code(Job.SELECT_TEXT)) }; wait(400); tap(code(Job.DELETE)) }
        "Bring it back" -> { send(code(Job.SHIFT), true); wait(600); tap(code(Job.DELETE)); send(code(Job.SHIFT), false) }
        "Close the keyboard" -> tap(code(Job.CLOSE))
        else -> fail("nobody knows how to do '$t'") } }
    /** A whole round, one turn after the other. */
    fun round(before: (String) -> Unit = {}): List<String> { val me = h; val all = me.lessonsForCheck; for (t in all) { assertEquals("the turns come in order", t, me.titleForCheck); before(t); turn(); wait(if (t == "Close the keyboard") 1900 else 1100) }; assertTrue("on after ${all.last()}: '${me.titleForCheck}' '${me.textForCheck}'", a.shown!!.hero !== me); return all }
}

/** Every turn can be done by doing what it says: on every device, with every way of typing and every kind of buttons. */
class StageLessonsTest : StageRig() {
    private fun all(s: KeyboardSettings): List<String> { s.save(context); val a = org.robolectric.Robolectric.buildActivity(WelcomeActivity::class.java).setup().get(); idle(400); val seen = ArrayList<String>(); val remote = Controls.of(a, s).remote
        for (guard in 0..12) { val h = a.shown!!.hero
            when (h) { is LessonHero -> seen += Learner(a, { c, d -> send(a, c, d) }, ::idle).round(); is YoursHero -> { a.finish(); idle(50); return seen }
                is FacesHero -> { tap(a, if (a.shown!!.page.title.startsWith("Which one")) KeyEvent.KEYCODE_BUTTON_B else KeyEvent.KEYCODE_BUTTON_A); idle(1400) }
                else -> { val ok = JobHints.map.buttonFor(Job.TYPE)!!; tap(a, if (remote) KeyEvent.KEYCODE_DPAD_CENTER else if (KeyboardSettings.load(context).face.select == FaceSetup.RIGHT) KeyEvent.KEYCODE_BUTTON_B else if (JobHints.twoStick) KeyEvent.KEYCODE_BUTTON_A else ok); idle(700) } } }
        fail("stuck on ${a.shown!!.page.title}"); return seen }
    private val fresh = KeyboardSettings(showPreview = false, picture = PictureChoice.HANDHELD)
    @Test fun handheld() = assertEquals(14, all(fresh).size)
    @Test fun splitPlayStation() = assertEquals(14, all(fresh.copy(buttonStyle = ButtonStyle.PLAYSTATION, split = true, picture = PictureChoice.CONTROLLER)).size)
    @Test fun twoSticks() = assertEquals(14, all(fresh.copy(split = true, twoStick = true)).size)
    @Test fun nintendo() = assertEquals(14, all(fresh.copy(buttonStyle = ButtonStyle.SWITCH)).size)
    @Test fun vertical() = all(fresh.copy(picture = PictureChoice.VERTICAL)).let { assertTrue("$it", it.size >= 12) }
    @Test fun remote() = all(fresh.copy(picture = PictureChoice.REMOTE)).let { assertEquals(8, it.size) }

    /** Only a ring, OK and Back, and Inlay took it for a controller (one is paired, or the box doesn't say it's a TV): OK brings the remote's own welcome, to its end. */
    @Test @org.robolectric.annotation.Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun aRemoteBesideAPairedController() { DevicePicture.padsForCheck = 1; try { remoteTakenForAController() } finally { DevicePicture.padsForCheck = null } }
    @Test fun aRemoteOnABoxThatDoesNotSayItIsATv() = remoteTakenForAController()
    /** The TV's own receiver says it's a built-in controller. */
    @Test @org.robolectric.annotation.Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun aRemoteThatLooksBuiltIn() { DevicePicture.padsForCheck = 1; DevicePicture.builtInForCheck = true; try { remoteTakenForAController(DeviceKind.WIDE) } finally { DevicePicture.padsForCheck = null; DevicePicture.builtInForCheck = null } }
    /** The remote was only what was in hand: a controller's first press brings its own question back, and nothing stays behind. */
    @Test @org.robolectric.annotation.Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun aControllerPickedUpLater() { DevicePicture.padsForCheck = 1; try { fresh.copy(picture = PictureChoice.AUTO).save(context); val a = org.robolectric.Robolectric.buildActivity(WelcomeActivity::class.java).setup().get(); idle(400)
        tap(a, KeyEvent.KEYCODE_DPAD_CENTER); idle(600); assertTrue(a.shown!!.hero is LessonHero); assertEquals(PictureChoice.REMOTE, KeyboardSettings.load(context).picture)
        tap(a, KeyEvent.KEYCODE_BUTTON_A); idle(900); assertTrue("asked again, not answered by the same press", a.shown!!.hero is FacesHero); assertEquals(PictureChoice.AUTO, KeyboardSettings.load(context).picture)
        tap(a, KeyEvent.KEYCODE_BUTTON_A); idle(900); assertFalse(a.shown!!.hero is FacesHero); assertEquals(PictureChoice.AUTO, KeyboardSettings.load(context).picture) } finally { DevicePicture.padsForCheck = null } }
    private fun remoteTakenForAController(looks: DeviceKind = DeviceKind.CONTROLLER) { val auto = fresh.copy(picture = PictureChoice.AUTO); auto.save(context); val a = org.robolectric.Robolectric.buildActivity(WelcomeActivity::class.java).setup().get(); idle(400)
        assertEquals(looks, Controls.of(a, auto).kind); assertTrue(a.shown!!.hero is FacesHero)
        fun key(action: Int, repeat: Int = 0, flags: Int = 0) { val t = android.os.SystemClock.uptimeMillis(); a.dispatchKeyEvent(KeyEvent(t, t, action, KeyEvent.KEYCODE_DPAD_CENTER, repeat, 0, 7, 0, flags)) }
        key(KeyEvent.ACTION_UP); key(KeyEvent.ACTION_DOWN, flags = KeyEvent.FLAG_FALLBACK); key(KeyEvent.ACTION_UP, flags = KeyEvent.FLAG_FALLBACK); idle(500); assertTrue("Android's own stand-in for a stick click is no remote", a.shown!!.hero is FacesHero)
        key(KeyEvent.ACTION_DOWN); for (i in 1..9) { idle(60); key(KeyEvent.ACTION_DOWN, i) }; key(KeyEvent.ACTION_UP); idle(500); assertEquals(PictureChoice.REMOTE, KeyboardSettings.load(context).picture)
        var turns = 0; for (guard in 0..6) { val h = a.shown!!.hero; if (h is LessonHero) { assertEquals("the long press typed nothing", "", h.textForCheck.takeIf { turns == 0 } ?: ""); turns += Learner(a, { c, d -> send(a, c, d) }, ::idle).round().size } else { tap(a, KeyEvent.KEYCODE_DPAD_CENTER); idle(700); if (h is YoursHero) break } }
        assertEquals(8, turns); assertTrue(a.isFinishing); assertTrue(KeyboardSettings.load(context).tutorialDone) }
    /** A TV with nothing but its remote is a remote from the start, however it says it's a TV; a handheld's OK changes nothing. */
    @Test @org.robolectric.annotation.Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun aTvStartsWithARemote() = all(fresh.copy(picture = PictureChoice.AUTO)).let { assertEquals(8, it.size) }
    @Test fun aBoxWithTheTvFeatureStartsWithARemote() { org.robolectric.Shadows.shadowOf(context.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, true); assertEquals(8, all(fresh.copy(picture = PictureChoice.AUTO)).size) }
    @Test fun okOnAHandheldChangesNothing() { fresh.save(context); val a = org.robolectric.Robolectric.buildActivity(WelcomeActivity::class.java).setup().get(); idle(400); tap(a, KeyEvent.KEYCODE_DPAD_CENTER); idle(600); assertTrue(a.shown!!.hero is FacesHero); assertEquals(PictureChoice.HANDHELD, KeyboardSettings.load(context).picture) }

    /** Again from Settings: it starts from what you have, says your own buttons, and changes nothing you didn't choose. */
    @Test fun aReplayChangesNothing() { val moved = base.withJobMap(base.jobMapFor(null).with(Job.DELETE, KeyEvent.KEYCODE_BUTTON_L1), null); val face = FaceSetup(select = FaceSetup.RIGHT, close = FaceSetup.BOTTOM); val own = moved.copy(faceSetup = face.save(), buttonStyle = ButtonStyle.XBOX); own.save(context); val before = KeyboardSettings.load(context)
        val a = org.robolectric.Robolectric.buildActivity(WelcomeActivity::class.java).setup().get(); idle(300); assertEquals("your buttons are the first shown", ButtonStyle.XBOX, (a.shown!!.hero as FacesHero).style); tap(a, KeyEvent.KEYCODE_BUTTON_A); idle(900)
        if (a.shown!!.hero is WaysHero) { assertEquals(WayToType.NORMAL, (a.shown!!.hero as WaysHero).way); tap(a, KeyEvent.KEYCODE_BUTTON_B); idle(700) }; val h = a.shown!!.hero as LessonHero; h.jumpForCheck(2); idle(300)
        assertEquals("the button that deletes for you is the one that lights", setOf("LB"), h.hands.held); Learner(a, { c, d -> send(a, c, d) }, ::idle).turn(); idle(200); assertEquals("Metroid", h.textForCheck)
        send(a, KeyEvent.KEYCODE_BUTTON_START, true); idle(1500); send(a, KeyEvent.KEYCODE_BUTTON_START, false); idle(300); assertEquals(before, KeyboardSettings.load(context)) }
    /** In a replay the lit name and the buttons beside it are yours from the very first frame, and still so when you come back. */
    @Test fun aReplayStartsOnYourButtons() { for ((i, look) in listOf(ButtonStyle.XBOX, ButtonStyle.PLAYSTATION, ButtonStyle.SWITCH).withIndex()) { base.copy(buttonStyle = look).save(context)
        val a = org.robolectric.Robolectric.buildActivity(WelcomeActivity::class.java).setup().get(); fun same(w: String) { val v = a.shown!!; assertEquals("$look $w: the buttons", look, (v.hero as FacesHero).style); assertEquals("$look $w: the lit name", i, v.names!!.on) }
        same("at once"); idle(300); same("a moment later"); if (look != ButtonStyle.SWITCH) { tap(a, KeyEvent.KEYCODE_BUTTON_A); idle(900); tap(a, KeyEvent.KEYCODE_BUTTON_B); idle(700); same("on the way back") } } }
    private fun lesson(title: String, s: KeyboardSettings = fresh.copy(tutorialDone = true)): Pair<StageActivity, LessonHero> { s.save(context); val a = org.robolectric.Robolectric.buildActivity(WelcomeActivity::class.java).setup().get(); idle(300)
        for (i in 0..12) { val h = a.shown!!.hero; if (h is LessonHero && title in h.lessonsForCheck) { h.jumpForCheck(h.lessonsForCheck.indexOf(title)); idle(500); return a to h }; if (h is LessonHero) { send(a, KeyEvent.KEYCODE_BUTTON_START, true); idle(1500); send(a, KeyEvent.KEYCODE_BUTTON_START, false) } else tap(a, KeyEvent.KEYCODE_BUTTON_A); idle(900); }
        fail("no lesson $title"); throw IllegalStateException() }
    private fun ends(v: android.view.View): Pair<Int, Int> { val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); val x = (0 until b.width).filter { c -> (0 until b.height step 2).any { android.graphics.Color.alpha(b.getPixel(c, it)) > 20 } }; return x.first() to x.last() }
    /** The space you put in is the space you see: the words stand together, then the second one moves along (Emre, 26 Dec 2026: "Pressing space doesn't do anything"). */
    @Test fun theSpaceShows() { val (a, h) = lesson("Add the space"); val before = ends(h.typing); tap(a, JobHints.map.buttonFor(Job.SPACE)!!); idle(300); val after = ends(h.typing); assertEquals("Mario Kart", h.textForCheck); assertEquals("Mario stays", before.first, after.first); assertTrue("Kart moves along: $before, $after", after.second > before.second + 8) }
    /** No letter moves when the cursor passes it: what's still to come stands where it will be. */
    @Test fun lettersStayPut() { val (a, h) = lesson("Type hello"); val x = ends(h.typing).second; Learner(a, { c, d -> send(a, c, d) }, ::idle).tap(KeyEvent.KEYCODE_BUTTON_A); idle(400); for (t in listOf("h", "he", "hel", "hell")) { (h.typing as TypeLine).write(t); idle(400); assertEquals(t, x.toFloat(), ends(h.typing).second.toFloat(), 1f) } }
    /** The same key asked for again keeps its light, and no small signs come and go between two turns. */
    @Test fun theLightDoesntBlink() { val (_, h) = lesson("Type hello"); val f = KeyGridView::class.java.getDeclaredField("guideAt").apply { isAccessible = true }; val t = f.getLong(h.kb); assertTrue(t > 0); h.start(false); idle(100); assertEquals("asked again", t, f.getLong(h.kb))
        val s = KeyGridView::class.java.getDeclaredField("settings").apply { isAccessible = true }.get(h.kb) as KeyboardSettings; assertFalse(s.showHints) }
    /** Closed means gone: the thin edge goes with the keys (it stayed behind on the Odin, Emre, 26 Dec 2026). */
    @Test fun nothingStaysWhenItCloses() { val (a, h) = lesson("Type hello"); h.closeForCheck(); idle(600); assertEquals(0f, h.alpha, 0f); assertNotNull(a) }
    /** The next page with the same keyboard in the same place: the keyboard stays as it is, only the rest lights up (it went dark for a moment on the Odin, 26 Dec 2026). */
    @Test fun theKeyboardStaysFromPageToPage() { fresh.copy(tutorialDone = true).save(context); val a = org.robolectric.Robolectric.buildActivity(WelcomeActivity::class.java).setup().get(); idle(300); tap(a, KeyEvent.KEYCODE_BUTTON_A); idle(900); assertTrue(a.shown!!.hero is WaysHero)
        fun key(): Int { val v = a.window.decorView; val h = a.shown!!.hero as BoardHero; val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); val at = IntArray(2); h.kb.getLocationInWindow(at); val f = h.kb.focusTargetForCheck(); val x = at[0] + ((f.left + f.width() * .15f) * h.kb.scaleX).toInt(); val y = at[1] + (f.centerY() * h.kb.scaleY).toInt(); return android.graphics.Color.blue(b.getPixel(x, y)) }
        val was = key(); assertTrue("the highlighted key is lit: $was", was > 100); send(a, KeyEvent.KEYCODE_BUTTON_A, true); idle(17); assertTrue(a.shown!!.hero is LessonHero); for (t in 0..6) { assertEquals("${17 + t * 17} ms after the press", was.toFloat(), key().toFloat(), 12f); idle(17) } }
    @Test fun settingsReplaysThisOne() { val f = java.io.File("src/main/java/com/example/gridime/SettingsActivity.kt").readText(); assertFalse("the old tour starts nowhere", "TutorialActivity::class" in f) }
    /** What you type stands beside the picture of what you hold, never inside its screen (Emre, 26 Dec 2026). */
    @Test fun nothingInsideTheHandheld() { KeyboardSettings(tutorialDone = true, showPreview = false, picture = PictureChoice.HANDHELD).save(context); val a = org.robolectric.Robolectric.buildActivity(WelcomeActivity::class.java).setup().get(); idle(300); tap(a, KeyEvent.KEYCODE_BUTTON_A); idle(900); if (a.shown!!.hero is WaysHero) { tap(a, KeyEvent.KEYCODE_BUTTON_A); idle(700) }
        val h = a.shown!!.hero as LessonHero; val p = android.graphics.Rect(); val t = android.graphics.Rect(); h.hands.getGlobalVisibleRect(p); h.typing.getGlobalVisibleRect(t); assertFalse(android.graphics.Rect.intersects(p, t)) }
}
