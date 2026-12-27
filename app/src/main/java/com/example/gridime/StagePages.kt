package com.example.gridime

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager

/**
 * What's new. An update is this list, and nothing else. What goes where:
 *  - a page of its own: it changes how you use Inlay (at most four)
 *  - a moving [Tile]: easier seen than read
 *  - a line in [SMALL]: a few words are enough
 * For the next update, write a new list and change [WhatsNew.VERSION].
 */
class NewsActivity : StageActivity() {
    override val whatsNew = true
    override val counted get() = pages.size - 1
    override fun counts(i: Int) = i
    override fun make(): List<StagePage> { val c = Controls.of(this, settings); val ways = WayToType.usable(real, settings, JobHints.controller); val st = settings.shownButtonStyle; val pc = WhatsNew.WINDOWS
        val two = WayToType.TWO_STICKS in ways; val found = settings.retroUnlocked; val switch = "{L1} {R1} Switch"
        val paper = Palette.tones.size > Palette.WALLPAPER          // Android gives its wallpaper's colours from version 12 on
        // the cover only promises what this device shows
        val headlines = listOfNotNull(if (two) line(Sign.WAY_TO_TYPE, "Type with both sticks") else null, if (c.remote) null else line(Sign.JOBS, "Button mapping"), if (two || c.remote) null else line(Sign.FEWER_KEYS, "Fewer keys, more room"), line(Sign.THEME, "Two new themes").takeIf { c.remote || !pc }, if (c.remote) line(Sign.FINE_TUNE, "Calmer Settings") else null, if (pc) line(Sign.FLOATS, "Inlay for Windows") else null)
        return listOfNotNull(
            StagePage("What's new", look = Look.COVER, headlines = headlines, keys = listOf("{A} Show me", "{B} Close")) { x, _ -> CoverKeys(x, "1.4") },
            if (ways.size < 2 || !c.sticks) null else StagePage(if (two) "Three ways to type" else "Two ways to type", "Switch any time, even in the middle of a word.", Look.STAGE, News.NEW, ways.map { it.label }, waySigns(ways)) { x, s -> WaysHero(x, s, ways) },
            if (!two) null else StagePage("Type with both sticks", "One stick for each half, so your hands take turns.", Look.HANDS, News.NEW) { x, s -> SticksHero(x, s, "both hands") },
            if (c.remote) null else StagePage("Button mapping", "Move any job to another button. Pick the job, then press the one you want.", Look.SIDE, News.NEW, keys = listOf("{A} Next", "{B} Back", "{Y} Change yours")) { x, s -> JobHero(x, s, st) },
            if (c.remote) null else StagePage("Fewer keys", "What your buttons already do can leave the keyboard.", Look.STAGE, News.NEW, listOf("Every key", "Fewer keys"), keys = listOf(switch, "{A} Next", "{B} Back")) { x, s -> FewerHero(x, s) },
            StagePage("Also new", look = Look.STAGE, news = News.BETTER) { x, _ -> TilesHero(x, Tile.values().filter { if (c.remote) it != Tile.SYMBOLS && it != Tile.SCREENS && (it != Tile.WALLPAPER || paper) else it != (if (paper) Tile.ACCENTS else Tile.WALLPAPER) }, st) },
            StagePage("And the small things", "Thank you for every report.", Look.STAGE) { x, _ -> ListHero(x, small(c.remote, paper)) },
            StagePage("Two new themes", "You'll find them in Settings, under Look.", Look.STAGE, News.NEW, THEMES + (if (found) "Found" else "? ? ?"), ThemesHero.swatch(THEMES), keys = listOf(switch, if (pc || WhatsNew.WINDOWS_SOON) "{A} Next" else "{A} Done", "{B} Back")) { x, s -> ThemesHero(x, s, THEMES, HIDDEN, found) },
            if (!pc && !WhatsNew.WINDOWS_SOON) null else StagePage(NoteHero.TITLE, if (pc) "Inlay now works on your PC, too." else "Inlay is coming to your PC.", Look.LAST, if (pc) News.NEW else News.SOON, foot = "Find it in Settings, under Help.".takeIf { pc && c.remote }, keys = listOfNotNull("{A} Done", "{Y} See it on GitHub".takeIf { pc && !c.remote }, "{B} Back")) { x, _ -> NoteHero(x) },
        ).also { all -> all.subList(1, all.lastIndex).forEach { it.keys += skip } } }          // the cover has Close, the last page Done
    private fun line(s: Sign, words: String): Pair<Mark, String> { val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); val m: Mark = { c, _, x, y, u, ink -> StageInk.sign(c, x, y, 10 * u, ink.color, p, s::draw) }; return m to words }
    override fun press(code: Int) { if (code == KeyEvent.KEYCODE_BUTTON_A && shown?.hero is CoverKeys) { feedback.key(); return next(heard = true) }
        if (code == KeyEvent.KEYCODE_BUTTON_Y && shown?.hero is JobHero) { startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_GO_TO, "What each button does").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_USER_ACTION)); return done() }
        if (code == KeyEvent.KEYCODE_BUTTON_Y && shown?.hero is NoteHero && WhatsNew.WINDOWS && !remote) { KeyboardSettings.load(this).copy(whatsNewSeen = WhatsNew.VERSION).save(this); feedback.confirm()          // the page waits here for you to come back
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(SettingsActivity.WINDOWS_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)) }; return }
        super.press(code) }
    override fun done() { KeyboardSettings.load(this).copy(whatsNewSeen = WhatsNew.VERSION).save(this); feedback.confirm(); finish() }
    companion object {
        private val THEMES = listOf("Blueprint", "Terminal")
        /** How many themes are behind the secret. What's new only ever says how many, never what or where. */
        private const val HIDDEN = 3
        /** Eight at most: what changed, then what you'll notice. */
        internal fun small(remote: Boolean, paper: Boolean = true) = listOf(
            News.BETTER to listOfNotNull(Small(NewsSign.ROW, "Tidier top row", "It lines up with the letters"), Small(NewsSign.LOCK, "Private copies", "Hidden behind a lock"), Small(NewsSign.SOUND, "Cleaner sounds", "One press, one sound"), Small(NewsSign.TIME, "Accents at your pace", "You choose how long to hold").takeIf { !remote && paper }),
            News.FIXED to listOfNotNull(Small(NewsSign.SPACE, "Double spaces", "Gone after a suggested word"), Small(NewsSign.PHONE, "Small phones", "Long words fit again"), Small(NewsSign.PAD, "Switch Pro Controller", "The right stick works").takeIf { !remote }, Small(NewsSign.HOME, "Android's home line", "It no longer covers the keys")))
    }
}

/** Each way of typing's own sign, as the quick switch shows it. */
private fun waySigns(ways: List<WayToType>): Mark = { c, i, cx, cy, u, p -> WaySign.draw(c, cx, cy, u, ways[i], p) }

/**
 * The welcome, first time and every replay (Settings, Help). Your buttons, how you type, then learn it by typing in three
 * short rounds: only the first is needed. On a replay everything starts from what you have, and nothing changes unless you
 * choose something else.
 */
class WelcomeActivity : StageActivity() {
    override val whatsNew = false
    private var look = ButtonStyle.XBOX; private var code = 0; private var device = -1; private var choosing = false; private var way = WayToType.NORMAL; private var replay = false
    private val looks = listOf(ButtonStyle.XBOX, ButtonStyle.PLAYSTATION, ButtonStyle.SWITCH)
    private enum class Part { FIND, WHICH, WAY, BASICS, MORE, FASTER, FIXING, READY }
    private var parts = emptyList<Part>(); private val part get() = parts[at]
    /** Which one types belongs to the first question, and the rounds count for themselves. */
    override val counted get() = parts.count { it == Part.FIND || it == Part.WAY || it == Part.BASICS }
    override fun counts(i: Int) = if (parts[i] == Part.MORE || parts[i] == Part.READY) counted + 1 else parts.take(i + 1).count { it == Part.FIND || it == Part.WAY || it == Part.BASICS }
    private fun ways() = WayToType.usable(real, settings, JobHints.controller)
    override fun onCreate(saved: android.os.Bundle?) { val s = KeyboardSettings.load(this); replay = s.tutorialDone; look = s.shownButtonStyle; way = WayToType.now(real, s, JobHints.controller); super.onCreate(saved) }
    override fun make(): List<StagePage> { look = settings.shownButtonStyle; JobHints.twoStick = way == WayToType.TWO_STICKS
        parts = listOfNotNull(Part.FIND.takeIf { !remote }, Part.WHICH.takeIf { !remote && look == ButtonStyle.SWITCH }, Part.WAY.takeIf { ways().size > 1 && !remote }, Part.BASICS, Part.MORE, Part.FASTER, Part.FIXING.takeIf { !remote }, Part.READY); return parts.map(::page) }
    private val rounds get() = listOfNotNull(Round.BASICS, Round.FASTER, Round.FIXING.takeIf { !remote })
    private fun learn(r: Round) = StagePage(r.title, "", Look.HANDS, count = r.title, keys = listOf("{B} Back", skip)) { x, s -> LessonHero(x, s, way, r, ways()).apply { onDone = { next(heard = true) }; onBack = { back() } } }
    private fun page(s: Part): StagePage = when (s) {
        Part.FIND -> StagePage("Which buttons do you have?", "Find yours, then press the one that's lit.", names = listOf("Xbox", "PlayStation", "Nintendo"), keys = listOf("{DUP} {DDOWN} Find yours", skip)) { x, _ -> FacesHero(x, look) }
        Part.WHICH -> StagePage("Which one should type?", "Press it. The other one goes back.", keys = listOf(skip)) { x, _ -> FacesHero(x, look, setOf(FaceSetup.RIGHT, FaceSetup.BOTTOM), quiet = true) }
        Part.WAY -> StagePage("Pick how you type", "You can switch any time, even mid-word.", Look.STAGE, names = ways().map { it.label }, sign = waySigns(ways()), keys = listOf("{DLEFT} {DRIGHT} Choose", "{A} Next", "{B} Back")) { x, st -> WaysHero(x, st, ways(), way, teaches = false) }
        Part.BASICS -> learn(Round.BASICS); Part.FASTER -> learn(Round.FASTER); Part.FIXING -> learn(Round.FIXING)
        Part.MORE -> StagePage("That's all you need", "You can type now. ${if (remote) "One more short round" else "Two more short rounds"} if you like.", keys = listOf("{A} Keep going", if (remote) "Hold Back to finish" else "{X} Finish here")) { x, _ -> RoundsHero(x, rounds, 1) }
        Part.READY -> StagePage(if (on()) "You're ready" else "One switch left", if (on()) "Open anything with a text box." else "Turn Inlay on and you're ready.", foot = "Play this again any time: Settings, Help.", keys = listOfNotNull(if (on()) "{A} Done" else "{A} Turn Inlay on", "{X} Open Settings".takeIf { !remote })) { x, _ -> YoursHero(x, yours()) }
    }
    /** What's worth knowing about, in the order people ask for it. */
    private fun yours() = listOfNotNull(Triple(Sign.JOBS, "Button mapping", "You choose what each one does").takeIf { !remote }, Triple(Sign.THEME, "Themes and colours", "Make it look like yours"), Triple(Sign.FEWER_KEYS, "Fewer keys", "Let your buttons do more").takeIf { !remote }, Triple(Sign.SOUND, "Sounds", "Clicks, clacks or nothing at all"), Triple(Sign.SIZE, "Size", "Bigger keys, or more room").takeIf { remote })
    private fun on() = runCatching { getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == packageName } }.getOrDefault(false)
    /** The two button questions hear a press as it was sent, before any setup turns it into a job. */
    override fun raw(e: KeyEvent): Boolean { val c = e.keyCode
        // A controller after all, picked up later in the same welcome: its first press brings the question back
        before?.let { if (FaceSetup.isFace(c)) { if (e.action == KeyEvent.ACTION_DOWN) { feedback.confirm(); before = null; holding(it) }; return true } }
        val hero = shown?.hero as? FacesHero ?: return false; if (choosing) return true
        // OK, and not the one Android makes up for a button nobody took: a remote (or a keyboard), so not one of these controllers.
        // It counts when it's let go, so a long press types nothing on the page that comes
        if (part == Part.FIND && (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) && e.flags and KeyEvent.FLAG_FALLBACK == 0 && mayBeRemote()) {
            if (e.action == KeyEvent.ACTION_DOWN) { if (e.repeatCount == 0) { ok = true; hero.pressed(FaceSetup.BOTTOM); feedback.confirm() } } else if (ok) { ok = false; if (!e.isCanceled) { before = settings.picture; holding(PictureChoice.REMOTE) } }
            return true }
        if (part == Part.FIND && e.action == KeyEvent.ACTION_DOWN && c in listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)) { val d = if (c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
            looks.getOrNull(looks.indexOf(look) + d)?.let { look = it; hero.look(it); shown?.names?.show(looks.indexOf(it)); feedback.move() }; return true }
        if (!FaceSetup.isFace(c)) return c != KeyEvent.KEYCODE_BACK
        if (e.action != KeyEvent.ACTION_DOWN || e.repeatCount > 0) return true
        if (part == Part.FIND) { code = c; device = e.deviceId; choosing = true; hero.pressed(FaceSetup.BOTTOM); feedback.confirm(); hero.postDelayed({ choosing = false; found() }, 420) }
        else { val f = sends(); val pos = f.positionOf(c); if (pos != FaceSetup.RIGHT && pos != FaceSetup.BOTTOM) return true; choosing = true; hero.pressed(pos); feedback.confirm(); shown?.say(null, "${name(pos)} types. ${name(FaceSetup.RIGHT + FaceSetup.BOTTOM - pos)} goes back."); keep(f.copy(select = pos, close = if (pos == FaceSetup.RIGHT) FaceSetup.BOTTOM else FaceSetup.RIGHT)); hero.postDelayed({ choosing = false; next(heard = true) }, 900) }
        return true }
    private var ok = false
    /** What was picked before OK said it's a remote. */
    private var before: PictureChoice? = null
    /** Not on a handheld. A TV's own receiver may say it's a built-in controller, which makes a TV look like a handheld nobody knows. */
    private fun mayBeRemote() = Controls.of(this, settings).kind == DeviceKind.CONTROLLER || settings.picture == PictureChoice.AUTO && TvDetect.isTelevision(this) && DevicePicture.knownHandheld(this) == null
    /** The welcome for what you're holding, from its first page. Kept, so Settings and the keyboard follow (Settings, Buttons, What you're holding). */
    private fun holding(p: PictureChoice) { settings = settings.copy(picture = p); settings.save(this); JobHints.sticks = Controls.of(this, settings).sticks; way = WayToType.now(real, settings, JobHints.controller); pages = make(); show(0) }
    /** The bottom button said A: Android's own order. It said B: the letters are swapped, both pairs. */
    private fun sends() = FaceSetup(sends = if (code == KeyEvent.KEYCODE_BUTTON_B) listOf(KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B) else FaceSetup.STANDARD)
    private fun found() { val same = replay && look == settings.shownButtonStyle && sends().sends == settings.face.sends          // the same buttons as before: what you set in Settings stays
        settings = settings.copy(buttonStyle = look); if (look != ButtonStyle.SWITCH && !same) keep(sends()); pages = make(); show(1) }
    private fun keep(f: FaceSetup) { settings = settings.copy(buttonStyle = look).withFace(f, ButtonRoles.descriptor(device)); settings.save(this); ButtonRoles.apply(settings); JobHints.apply(settings); pages = make() }
    override fun press(code: Int) { val h = shown?.hero
        when { h is WaysHero && code == KeyEvent.KEYCODE_DPAD_LEFT -> if (h.step(-1)) feedback.move()
            h is WaysHero && code == KeyEvent.KEYCODE_DPAD_RIGHT -> if (h.step(1)) feedback.move()
            h is WaysHero && code == KeyEvent.KEYCODE_BUTTON_A -> { way = h.way; if (way != WayToType.now(real, settings, JobHints.controller)) { settings = way.on(settings); settings.save(this) }; pages = make(); next() }
            part == Part.MORE && code == KeyEvent.KEYCODE_BUTTON_X -> { feedback.confirm(); show(parts.lastIndex) }
            part == Part.READY && code == KeyEvent.KEYCODE_BUTTON_X -> { seen(); startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_USER_ACTION)); feedback.confirm(); finish() }
            part == Part.READY && code == KeyEvent.KEYCODE_BUTTON_A -> { if (!on()) startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION)); done() }
            code == KeyEvent.KEYCODE_BUTTON_A && part == Part.MORE -> next()
            code == KeyEvent.KEYCODE_BUTTON_B -> back() } }
    /** Held: a question leaves the welcome, as it always did; a round is skipped, and the ones after it are still offered. */
    override fun skipped() { when (part) { Part.BASICS -> next(); Part.FASTER, Part.FIXING, Part.MORE -> { feedback.move(); show(parts.lastIndex) }; else -> done() } }
    private fun name(p: Int) = if (p == FaceSetup.RIGHT) "A" else "B"          // as a Nintendo pad prints them
    private fun seen() = KeyboardSettings.load(this).copy(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION).save(this)
    override fun done() { seen(); feedback.confirm(); finish() }
    override fun onDestroy() { JobHints.twoStick = false; super.onDestroy() }
}
