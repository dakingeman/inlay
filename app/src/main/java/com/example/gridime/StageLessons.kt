package com.example.gridime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.KeyEvent
import kotlin.math.min

/**
 * The welcome's lessons: learn the keyboard by typing on it (from the 1.3 tour, whose turns people learnt by).
 *
 * The rules stay the ones picked then:
 *  - a turn is a small goal ("Zelda"), done the moment the text is right, however you got there
 *  - nothing is blocked: a wrong letter really types, and one line says how to put it right
 *  - help comes after a long quiet, never as a demo that takes over; anything can be skipped
 *
 * Everything follows what you have: the words name your buttons with the jobs they do now, the picture is your own device,
 * and with two sticks each stick has its half. A remote gets the turns a remote can do, in its own words.
 */
class Step(val say: String, val pic: String?, val guide: (() -> KeyGridView.Guide?)? = null, val done: () -> Boolean = { false })

class Lesson(val title: String, val before: String, val after: String, val goal: String, val steps: List<Step>, val start: () -> Unit = {},
             /** Done by something other than the text (sent, copied, closed, switched). */ val finish: (() -> Boolean)? = null,
             /** The highlight stays on this letter until its accents are open. */ val lock: Char? = null,
             /** Shift held and Delete bring [goal] back. */ val undo: Boolean = false, /** Close is the answer here. */ val close: Boolean = false)

/** The three short rounds. Only the first is needed to type; the others are offered. */
enum class Round(val title: String, val detail: String) { BASICS("The basics", "Type, delete, space, search"), FASTER("Typing faster", "Accents, words, numbers"), FIXING("Fixing things", "Select, copy, undo") }

class LessonHero(context: Context, private val own: KeyboardSettings, private val way: WayToType, private val round: Round, private val ways: List<WayToType>) : BoardHero(context, bare(way.on(own))) {
    override val hands = DevicePictureView(context).apply { soft = true }
    override val turns get() = list.size
    private val line = TypeLine(context); override val typing get() = line
    private val c0 = Controls.of(context, own); private val remote = c0.remote
    private val two get() = way == WayToType.TWO_STICKS && now2 == WayToType.TWO_STICKS
    private var now2 = way                                  // the switching turn changes it
    var onDone: (() -> Unit)? = null; var onBack: (() -> Unit)? = null
    private var text = ""; private var picked = ""; private var tail = ""; private var prefix = ""
    private var sent = false; private var selecting = false; private var copied = ""; private var closed = false; private var switched = false
    private var shiftHeld = false; private var aDown = false; private var lastSelect = 0L; private var slips = 0; private var idle = 0
    private var busy = false; private var at = -1; private var stepAt = 0
    private val list by lazy { when (round) { Round.BASICS -> basics(); Round.FASTER -> faster(); Round.FIXING -> fixing() } }
    private val lesson get() = list.getOrNull(at)
    internal val lessonsForCheck get() = list.map { it.title }; internal val titleForCheck get() = lesson?.title; internal val textForCheck get() = text + picked + tail

    init { frame() }
    /** One keyboard has a thin edge; two halves stand by themselves. */
    private fun frame() { edged = now2 == WayToType.NORMAL; requestLayout() }

    // ---- The turns ------------------------------------------------------------------------------------------------
    private fun n(j: Job) = JobHints.name(j); private fun b(j: Job) = JobHints.t(j)
    private fun on(t: KeyType, j: Job?) = { KeyGridView.Guide(if (remote) null else j?.let { JobHints.button(it) }, id = "$t") { it.type == t } }
    private fun letter(l: () -> Char?) = { l()?.let { ch -> KeyGridView.Guide(if (remote || two) null else ControllerButton.A, id = "$ch") { (it.type == KeyType.CHAR || it.type == KeyType.DIGIT) && it.label.equals("$ch", true) } } }
    private fun tool(t: Tool, j: Job) = { KeyGridView.Guide(if (remote) null else JobHints.button(j), id = "$t") { it.tool == t && (t != Tool.WORD || it.best) } }
    /** The words for typing a key: your button, or with two sticks the one on its side. */
    private fun type(l: Char?): String = if (remote) "OK" else if (two && l != null) "{${side(l)}}" else b(Job.TYPE)
    private fun side(l: Char) = JobMap.halfButtons(own.twoStickPreset)[if (onRight("$l")) 1 else 0].let { ButtonRemap.BUTTON_OF[it]!!.name }
    private fun typePic(l: Char?) = if (two && l != null) DevicePicture.keyFor(JobMap.halfButtons(own.twoStickPreset)[if (onRight("$l")) 1 else 0]) else "A"
    private fun go(l: Char, start: String = "Go to the") = Step("$start $l and press ${type(l)}", typePic(l), letter { l })

    private fun basics() = listOf(
        Lesson("Type hello", "", "", "hello", "hello".mapIndexed { i, l -> Step(if (two && i == 0) "Each stick has its half. ${type('d')} types left, ${type('k')} right" else "Go to the $l and press ${type(l)}", typePic(l), letter { l }) { text.length > i } }),
        Lesson("Add the capital Z", "", "elda", "Zelda", listOf(
            Step(if (remote) "Go to the Shift key and press OK" else "Tap ${b(Job.SHIFT)} for a capital", "RT", on(KeyType.SHIFT, Job.SHIFT)) { kb.shiftOn || text.startsWith("Z") }, go('z', "Now go to the"))),
        Lesson("Delete the extra d", "Metroidd", "", "Metroid", listOf(Step(if (remote) "Go to the Delete key and press OK" else "Press ${b(Job.DELETE)} once", "X", on(KeyType.DELETE, Job.DELETE)))),
        Lesson("Add the space", "Mario", "Kart", "Mario Kart", listOf(Step(if (remote) "Go to the space bar and press OK" else "Press ${b(Job.SPACE)} from anywhere", "Y", on(KeyType.SPACE, Job.SPACE)))),
        Lesson("Search for it", "Celeste", "", "Celeste", listOf(Step(if (remote) "Go to the Enter key and press OK" else "Press ${b(Job.ENTER)} to search or send", "START", on(KeyType.ENTER, Job.ENTER))), finish = { sent }))

    private fun faster() = listOfNotNull(
        Lesson("Add the é", "Pok", "mon", "Pokémon", listOf(
            Step("Hold ${type('e')} on the e", typePic('e'), { KeyGridView.Guide(if (remote || two) null else ControllerButton.A, dim = true, id = "hold e") { it.type == KeyType.CHAR && it.label == "e" } }) { kb.isAccentsOpen() || text.endsWith("é") },
            Step(if (remote) "Now press OK on the é" else "Let go on the é", typePic('e'))), start = { if (two) { onRight("e").let { r -> kb.steer(r, 0, 0) } }; toLetter("e") }, lock = 'e'),
        Lesson("Take the suggestion", "Tetr", "", "Tetris ", listOf(
            if (JobHints.has(Job.TAKE_SUGGESTION) && !remote) Step("Press ${b(Job.TAKE_SUGGESTION)} for the first word", "RS", tool(Tool.WORD, Job.TAKE_SUGGESTION)) else Step("Go up to the word and press ${type(null)}", "A", tool(Tool.WORD, Job.TYPE))),
            start = { prefix = "Tetr"; kb.setSuggestions(listOf("Tetris", "Tetra", "Tetras"), "Tetr") }),
        Lesson("Add the 5", "Persona ", "", "Persona 5", listOf(
            Step(if (remote) "Go to the ?123 key and press OK" else "Tap ${b(Job.SYMBOLS)} for numbers", "LT", on(KeyType.LAYER, Job.SYMBOLS)) { kb.onSymbols || text.endsWith("5") }, Step("Go to the 5 and press ${type(null)}", "A", letter { '5' }))),
        if (ways.size < 2 || !c0.sticks || !JobHints.has(Job.KEYBOARD_SIZE) || remote) null else Lesson("Switch how you type", "Any time", "", "Any time", listOf(
            Step("Hold ${b(Job.SHIFT)} and keep it down", "RT") { shiftHeld || switched }, Step("Keep holding, and press ${b(Job.KEYBOARD_SIZE)}", "LS")), finish = { switched }))

    private fun fixing() = listOf(
        Lesson("Fix the typo", "Sonc", "", "Sonic", listOf(Step("Press ${b(Job.CURSOR_LEFT)} to go back one", if (two) "Dleft" else "LB") { text == "Son" || text == "Soni" }, go('i', "Now type the"))),
        Lesson("Copy the 3", "Dark Souls 3", "", "Dark Souls 3", listOf(Step("Press ${b(Job.SELECT_TEXT)} to start selecting", "SELECT") { selecting || copied.isNotEmpty() }, Step("Press ${b(Job.CURSOR_LEFT)} to take the 3", if (two) "Dleft" else "LB") { picked == "3" || copied.isNotEmpty() },
            Step("Go up to Copy and press ${type(null)}", "A", tool(Tool.COPY, Job.TYPE))), finish = { copied == "3" }),
        Lesson("Clear it all", "Dark Souls 3", "", "", listOf(Step("Press ${b(Job.SELECT_TEXT)} twice, quickly", "SELECT") { picked == "Dark Souls 3" }, Step("Now press ${b(Job.DELETE)}", "X", on(KeyType.DELETE, Job.DELETE)))),
        Lesson("Bring it back", "Hollow ", "", "Hollow Knight", listOf(Step("Hold ${b(Job.SHIFT)} and keep it down", "RT") { shiftHeld }, Step("Keep holding, and press ${b(Job.DELETE)}", "X", on(KeyType.DELETE, Job.DELETE))), undo = true),
        Lesson("Close the keyboard", "Hades", "", "Hades", listOf(Step("Press ${b(Job.CLOSE)} when you're done", "B")), finish = { closed }, close = true))

    // ---- One after another ----------------------------------------------------------------------------------------
    override fun start(still: Boolean) { if (at < 0) next() else show() }
    private fun next() { at++; val l = lesson ?: return run { onDone?.invoke(); Unit }; busy = false; stepAt = 0; slips = 0; idle = 0; sent = false; selecting = false; picked = ""; copied = ""; closed = false; switched = false; shiftHeld = false; prefix = ""
        if (now2 != way) { now2 = way; dress(bare(way.on(own))); frame() }; kb.resetShift(); kb.resetLayer(); kb.setHeldShift(false); kb.resetAccents(); kb.setSelecting(false, 0); kb.setSuggestions(emptyList(), ""); animate().cancel(); alpha = 1f; translationY = 0f; page.steps?.at = at
        text = l.before; tail = l.after; if (at == 0) toLetter("g"); l.start(); line.goal = l.goal; page.count?.text = if (list.size > 1) "${round.title} · ${at + 1} of ${list.size}" else round.title; page.say(l.title, null); write(); show() }
    private fun write() = line.write(text, picked, tail)
    private fun show(say: Boolean = true) { val s = lesson?.steps?.get(stepAt) ?: return; kb.guide = s.guide?.invoke(); hands.held = setOfNotNull(s.pic?.let { if (it == "Dleft" || two && it in SIDES) it else JobHints.key(it) }); if (say) page.say(null, s.say); quiet() }
    /** One line that answers you, in the place of the step. Then the step again. */
    private fun note(s: String, good: Boolean = false) { page.say(null, s, good); removeCallbacks(again); if (!good) postDelayed(again, NOTE) }
    private val again = Runnable { if (!busy) show() }
    private val help = Runnable { if (!busy && lesson != null) note("Take your time. You can always skip this.") }
    private fun quiet() { removeCallbacks(help); postDelayed(help, QUIET) }
    override fun stop() { super.stop(); removeCallbacks(again); removeCallbacks(help) }
    private fun done() { if (busy) return; busy = true; removeCallbacks(help); kb.guide = null; hands.held = emptySet(); (context as? StageActivity)?.learnt(); note(if (lesson?.close == true) "Any text box brings it back." else NICE[at % NICE.size], good = true); after(if (lesson?.close == true) 1700 else 750) { next() } }
    private fun retry(why: String) { busy = true; note(why, good = true); after(1300) { at--; next() } }

    /** After anything that changed: done, on the way, or how to put it right. */
    private fun check() { val l = lesson ?: return; if (busy) return; val full = text + picked + tail
        if (l.finish?.invoke() ?: (full == l.goal && picked.isEmpty() && !kb.isAccentsOpen() && !aDown)) return done()
        if (l.lock != null) { if (aDown || kb.isAccentsOpen()) return forward(); if (full == l.before + l.lock + l.after) { text = l.before; write(); stepAt = 0; show(); return note(if (remote) "Hold OK a little longer" else "Hold it a little longer") } }
        if (l.finish != null || picked.isNotEmpty() || selecting) return forward()
        val onPath = l.goal.startsWith(text) && l.goal.endsWith(tail) && full.length <= l.goal.length || full == l.before + l.after || l.before.startsWith(text) && l.before.endsWith(text + tail)
        if (onPath) return forward()
        slips++; val undoIt = if (remote) "Delete it" else "${b(Job.DELETE)} deletes it"
        if (slips > 4 || full.length > l.goal.length + 3) return retry("Let's try that again")
        if (full.equals(l.goal, true)) note(if (remote) "A small one. Delete it, then Shift first" else "A small one. ${b(Job.DELETE)} deletes, ${b(Job.SHIFT)} comes first") else if (text.isNotEmpty()) note("That was ${text.last().toString().ifBlank { "a space" }}. $undoIt") }
    private fun forward() { val l = lesson ?: return; val i = l.steps.indexOfFirst { !it.done() }.let { if (it < 0) l.steps.lastIndex else it }; if (i != stepAt) { stepAt = i; removeCallbacks(again); show() } else kb.guide = l.steps[i].guide?.invoke(); quiet() }

    // ---- What the keyboard sends -----------------------------------------------------------------------------------
    override fun typed(text: String?) { if (busy) return; if (picked.isNotEmpty()) { picked = ""; selecting = false; kb.setSelecting(false, 0); if (text != null) this.text += text } else if (text == null) this.text = this.text.dropLast(1) else this.text += text; write(); post { check() } }
    override fun entered() { if (lesson?.steps?.firstOrNull()?.pic == "START") { sent = true; post { check() } } else note("That one sends it. Not yet") }
    override fun took(word: String) { text = text.dropLast(prefix.length) + word + " "; prefix = ""; kb.setSuggestions(emptyList(), ""); write(); post { check() } }
    override fun swapped(expected: String, replacement: String): Boolean { if (!text.endsWith(expected)) return false; text = text.dropLast(expected.length) + replacement; write(); post { check() }; return true }
    override fun used(tool: Tool) { when (tool) { Tool.COPY -> if (picked.isNotEmpty()) copied = picked else note("Select something first"); Tool.SELECT -> select(); else -> Unit }; post { check() } }
    private fun cursor(d: Int) { if (selecting) { if (d < 0 && text.isNotEmpty()) { picked = text.last() + picked; text = text.dropLast(1) } else if (d > 0 && picked.isNotEmpty()) { text += picked.first(); picked = picked.drop(1) }; kb.setSelecting(true, picked.length) }
        else if (d < 0 && text.isNotEmpty()) { tail = text.last() + tail; text = text.dropLast(1) } else if (d > 0 && tail.isNotEmpty()) { text += tail.first(); tail = tail.drop(1) }; write(); post { check() } }
    /** Twice quickly takes everything, at the keyboard's own speed, so it works the same in your apps. */
    private fun select() { val t = now; if (selecting && t - lastSelect < TWICE) { picked = text + picked + tail; text = ""; tail = "" } else if (!selecting) { selecting = true; picked = "" } else { selecting = false; text += picked; picked = ""; if (lesson?.steps?.first()?.say?.contains("twice") == true) note("Nearly. A little quicker") }
        lastSelect = t; kb.setSelecting(selecting, picked.length); write(); post { check() } }

    // ---- Your presses ---------------------------------------------------------------------------------------------
    private var last = Sound.NONE
    override fun sound(code: Int) = last
    private val feel = SticksFeel(this) { r, dx, dy -> if (lesson != null) { if (lesson?.lock == null || kb.isAccentsOpen()) { kb.steer(r, dx, dy); (context as? StageActivity)?.moved() }; quiet() } }
    override fun sticks(e: android.view.MotionEvent) = two && feel.read(e)
    override fun button(code: Int, down: Boolean): Boolean { val l = lesson ?: return true; last = Sound.NONE; val role = JobHints.map.role(code); val key = if (role == JobMap.LEFT_HALF || role == JobMap.RIGHT_HALF) "HALF" else DevicePicture.keyFor(role) ?: return true; val real = DevicePicture.keyFor(code) ?: key
        if (!down) { when (key) { "HALF" -> { aDown = false; kb.releaseHalf(role == JobMap.RIGHT_HALF); post { check() } }; "A" -> { aDown = false; kb.releaseA(remote = remote); post { check() } }; "RT" -> if (shiftHeld) { shiftHeld = false; kb.setHeldShift(false); hands.holding = emptySet(); if (!busy && (l.undo || l.finish != null && !switched)) { stepAt = 0; show() } } }; return true }
        if (key == "B") { if (l.close && !busy) { hands.flash(real); closed = true; shut(); last = Sound.MOVE; check(); return true }; if (kb.isAccentsOpen()) { kb.cancelAccents(); return true }; if (busy) return true; last = Sound.MOVE; if (at > 0) { at -= 2; next() } else onBack?.invoke(); return true }
        if (busy) return true; quiet(); hands.flash(real); last = Sound.KEY; val twoNow = two
        when (key) { "Dup", "Ddown", "Dleft", "Dright" -> { last = Sound.MOVE; val dx = when (key) { "Dleft" -> -1; "Dright" -> 1; else -> 0 }; val dy = when (key) { "Dup" -> -1; "Ddown" -> 1; else -> 0 }
                if (twoNow && dx != 0) cursor(dx) else if (l.lock != null && !kb.isAccentsOpen()) note("Just the ${l.lock} this time") else { kb.moveFocus(dx, dy) } }
            "HALF" -> { aDown = true; kb.pressHalf(role == JobMap.RIGHT_HALF) }
            "A" -> { aDown = true; kb.pressA() }
            "X" -> if (l.undo) { if (shiftHeld) { text = l.goal; tail = ""; write(); check() } else note("Hold ${b(Job.SHIFT)} first and then ${b(Job.DELETE)}") } else kb.pressShortcut("X", KeyType.DELETE, lit = false)
            "Y" -> kb.pressShortcut("Y", KeyType.SPACE, lit = false)
            "START" -> kb.pressShortcut("START", KeyType.ENTER, lit = false)
            "LB", "RB" -> { last = Sound.MOVE; cursor(if (key == "LB") -1 else 1) }
            "SELECT" -> { last = Sound.MOVE; select() }
            "LT" -> { kb.toggleLayer(); post { check() } }
            "RT" -> { last = Sound.MOVE; if (l.undo || l.steps.first().pic == "RT" && l.finish != null) { shiftHeld = true; hands.holding = setOf(real); if (l.undo) kb.setHeldShift(true); check() } else { kb.cycleShift(); post { check() } } }
            "RS" -> kb.wordsForCheck().firstOrNull()?.let { took(it) }
            "LS" -> if (shiftHeld && !switched) { last = Sound.MOVE; now2 = ways[(ways.indexOf(now2) + 1) % ways.size]; dress(bare(now2.on(own))); frame(); switched = true; check() } }
        return true }
    /** The keyboard goes as one piece, its edge with it. (Fading only the keys left the edge standing.) */
    private fun shut() = animate().alpha(0f).translationY(CLOSE_DOWN * dp).setDuration(Design.MOTION_GUIDE).setInterpolator(Design.EASE_STANDARD).withLayer().start()
    internal fun closeForCheck() = shut()
    internal fun jumpForCheck(i: Int) { at = i - 1; next() }
    private companion object { const val NOTE = 2600L; const val QUIET = 14_000L; const val CLOSE_DOWN = 28f; /** No small signs on the keys: they came and went with every step, and only one thing is asked for. */ fun bare(s: KeyboardSettings) = s.copy(wordSuggestions = true, showHints = false); const val TWICE = 350L; val NICE = listOf("Nice.", "That's it.", "Got it.", "Easy."); val SIDES = setOf("LB", "RB", "LT", "RT") }
}

/** Where you are in the three rounds: done, or still to come. */
class RoundsHero(context: Context, private val rounds: List<Round>, private val finished: Int) : Hero(context) {
    private val t = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) { val g = min(12 * dp, height * .04f); val h = min((height - g * (rounds.size - 1)) / rounds.size, 88 * dp); val top = (height - h * rounds.size - g * (rounds.size - 1)) / 2; val r = min(16 * dp, h * .22f); val left = min(h * .98f, width * .25f); val k = min(h * .2f, left * .24f)
        var size = min(h * .25f, 19 * dp); val w = rounds.maxOf { t.typeface = SettingsStyle.regular; t.textSize = size * .84f; val d = t.measureText(it.detail); t.typeface = SettingsStyle.medium; t.textSize = size; maxOf(d, t.measureText(it.title)) }; if (w > width - left - 12 * dp) size *= (width - left - 12 * dp) / w
        rounds.forEachIndexed { i, o -> val q = RectF(0f, top + i * (h + g), width.toFloat(), top + i * (h + g) + h); val past = i < finished; val next = i == finished
            StageInk.card(c, p, q, r, if (next) Design.STAGE_TILE_ON else Design.STAGE_TILE, Design.STAGE_TILE_EDGE, StageInk.line(dp, Design.STROKE_HAIRLINE))
            val x = left * .53f; val y = q.centerY(); if (past) { p.style = Paint.Style.FILL; p.color = SettingsStyle.accent; c.drawCircle(x, y, k, p); p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.strokeWidth = Design.STROKE_STAGE_TICK * dp; p.color = Design.INK_DARK; c.drawLine(x - k * .42f, y + k * .02f, x - k * .1f, y + k * .34f, p); c.drawLine(x - k * .1f, y + k * .34f, x + k * .45f, y - k * .32f, p) }
            else { p.style = Paint.Style.STROKE; p.strokeWidth = StageInk.line(dp, Design.STROKE_ICON); p.color = if (next) SettingsStyle.accent else Design.STAGE_FRAME; c.drawCircle(x, y, k, p) }
            t.typeface = SettingsStyle.medium; t.textSize = size; t.color = if (past) Design.TEXT_SECONDARY else Design.TEXT_PRIMARY; c.drawText(o.title, left, y - size * .22f, t); t.typeface = SettingsStyle.regular; t.textSize = size * .84f; t.color = Design.TEXT_SECONDARY; c.drawText(o.detail, left, y + size * 1.02f, t) } }
}

/** What else is yours to choose, with the signs Settings uses, so you know them when you get there. */
class YoursHero(context: Context, private val rows: List<Triple<Sign, String, String>>) : Hero(context) { override val wordy get() = true
    override val hands = DevicePictureView(context); override val wholeDevice get() = true
    private val t = Paint(Paint.ANTI_ALIAS_FLAG); private val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) { val step = min(height / rows.size.toFloat(), 82 * dp); val top = (height - step * rows.size) / 2; var size = min(step * .28f, 19 * dp); val side = min(step * .68f, width * .16f); val left = side + min(18 * dp, side * .38f)
        t.typeface = SettingsStyle.regular; t.textSize = size * .84f; val w = rows.maxOf { t.measureText(it.third) }; if (w > width - left) size *= (width - left) / w
        rows.forEachIndexed { i, (sign, name, more) -> val y = top + step * (i + .5f); StageInk.tile(c, side / 2, y, side, dp, SettingsStyle.accent, solid, sign::draw)
            t.typeface = SettingsStyle.medium; t.textSize = size; t.color = Design.TEXT_PRIMARY; c.drawText(name, left, y - size * .22f, t); t.typeface = SettingsStyle.regular; t.textSize = size * .84f; t.color = Design.LIGHT_TEXT_SECONDARY; c.drawText(more, left, y + size * 1.02f, t) } }
}
