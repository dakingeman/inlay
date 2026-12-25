package com.example.gridime

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.*
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** The real keyboard service on a pretend screen, with a text box ([text] is what's before the cursor) and a pretend controller. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
abstract class RealKeyboard {
    protected val context: android.app.Application get() = RuntimeEnvironment.getApplication()
    protected val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, showPreview = false, picture = PictureChoice.HANDHELD, autoCaps = false)
    protected lateinit var service: GridKeyboardService
    protected lateinit var grid: KeyGridView
    protected val text = StringBuilder()
    protected var keys = 0
    protected var pad = 11
    protected fun idle(ms: Long) {
        val looper = shadowOf(Looper.getMainLooper()); val end = SystemClock.uptimeMillis() + ms
        while (true) { val next = looper.nextScheduledTaskTime.toMillis(); if (next == 0L || next > end) break; looper.runOneTask() }
        (end - SystemClock.uptimeMillis()).let { if (it > 0) org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(it)) }
    }
    private fun fieldOf(t: Any, n: String): java.lang.reflect.Field { var c: Class<*>? = t.javaClass
        while (c != null) { runCatching { c!!.getDeclaredField(n) }.getOrNull()?.let { it.isAccessible = true; return it }; c = c.superclass }; error("no field $n") }
    @Before fun pads() { ButtonRoles.setForCheck(false); JobHints.resetForCheck(); ButtonRoles.descriptorOf = { mapOf(11 to "full", 12 to "small")[it] }
        ButtonRoles.missingFor = { if (it == "small") STICK_CLICKS else emptySet() }; ButtonRoles.hasRightStickFor = { true } }
    @After fun reset() { ButtonRoles.descriptorOf = null; ButtonRoles.missingFor = null; ButtonRoles.hasRightStickFor = null; ButtonRoles.setForCheck(false); JobHints.resetForCheck() }
    protected fun make() {
        java.io.File(context.filesDir, "two_sticks_learnt").createNewFile()          // someone who knows two sticks: no first-time row
        java.io.File(context.filesDir, FirstTips.FEWER_KEYS).writeText(".".repeat(FirstTips.OPENINGS))
        base.save(context); service = Robolectric.setupService(GridKeyboardService::class.java); grid = service.onCreateInputView() as KeyGridView
        Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(android.widget.FrameLayout(context).apply { addView(grid) })
        fieldOf(service, "mInputConnection").set(service, object : BaseInputConnection(grid, false) {
            override fun sendKeyEvent(e: KeyEvent): Boolean { if (e.action == KeyEvent.ACTION_DOWN) keys++; return true }
            override fun commitText(t: CharSequence?, n: Int): Boolean { text.append(t); return true }
            override fun getTextBeforeCursor(n: Int, f: Int): CharSequence = text.takeLast(n)
            override fun getTextAfterCursor(n: Int, f: Int): CharSequence = ""
            override fun getSelectedText(f: Int): CharSequence? = null
            override fun deleteSurroundingText(b: Int, a: Int): Boolean { text.setLength(maxOf(0, text.length - b)); return true } })
        fieldOf(service, "mDecorViewVisible").set(service, true); fieldOf(service, "mWindowVisible").set(service, true)
    }
    protected fun open(s: KeyboardSettings, kind: Int = InputType.TYPE_CLASS_TEXT, device: Int = 11, ime: Int = 0) {
        pad = device; service.onFinishInputView(false); s.save(context)
        service.onStartInputView(EditorInfo().apply { inputType = kind; imeOptions = ime }, false)
        FaceButtons.code(KeyEvent.KEYCODE_BUTTON_A, device); idle(600); layOut(); keys = 0
    }
    protected fun layOut() { val w = context.resources.displayMetrics.widthPixels
        grid.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), 0); grid.layout(0, 0, w, grid.measuredHeight) }
    protected fun down(c: Int) { val t = SystemClock.uptimeMillis(); service.onKeyDown(c, KeyEvent(t, t, KeyEvent.ACTION_DOWN, c, 0, 0, pad, 0)) }
    protected fun up(c: Int) { val t = SystemClock.uptimeMillis(); service.onKeyUp(c, KeyEvent(t, t, KeyEvent.ACTION_UP, c, 0, 0, pad, 0)) }
    protected fun tap(c: Int, wait: Long = 150) { down(c); idle(30); up(c); idle(wait) }
    /** What the keyboard draws now: every word, icon and badge it logs, by name. */
    protected fun drawn(v: KeyGridView = grid): List<Pair<String, RectF>> { val log = mutableListOf<Pair<String, RectF>>(); v.drawLog = log
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); b.recycle(); v.drawLog = null; return log }
}

/** The audit fixes of 1.4 (U17), each on the real keyboard. */
class EverydayFixesTest : RealKeyboard() {
    private val Y = KeyEvent.KEYCODE_BUTTON_Y
    private fun start(t: String) { text.setLength(0); text.append(t) }

    /** Space right after a space Inlay typed itself adds nothing; everywhere else it is a Space as always. */
    @Test fun noDoubleSpaceAfterATakenWord() {
        make(); open(base.copy(doubleSpacePeriod = true, tidyPunctuation = true))
        start("he"); service.onWord("hello"); assertEquals("hello ", "$text"); idle(900); tap(Y, 900); assertEquals("one space after a taken word", "hello ", "$text")
        tap(Y, 900); assertEquals("only the first is swallowed", "hello  ", "$text")
        start("hello "); idle(900); service.onText("."); assertEquals("hello. ", "$text"); idle(900); tap(Y, 900); assertEquals("one space after a tidied mark", "hello. ", "$text")
        start("hello"); tap(Y, 900); assertEquals("plain typing", "hello ", "$text")
        start("he"); service.onWord("hello"); service.onDelete(); start("hello "); idle(900); tap(Y, 900); assertEquals("Delete in between: a Space again", "hello  ", "$text")
        start("he"); service.onWord("hello"); idle(900); tap(KeyEvent.KEYCODE_BUTTON_L1); tap(KeyEvent.KEYCODE_BUTTON_R1); idle(900); tap(Y, 900); assertEquals("the cursor moved in between: a Space again", "hello  ", "$text")
        start("he"); service.onWord("hello"); service.onText("x"); tap(Y, 900); assertEquals("hello x ", "$text")
        start("he"); service.onWord("hello"); open(base); tap(Y, 900); assertEquals("a new box: a Space again", "hello  ", "$text")
        open(base.copy(doubleSpacePeriod = true)); idle(900)
        start("he"); service.onWord("hello"); idle(900); tap(Y, 60); tap(Y, 60); assertEquals("two quick ones are still a full stop", "hello. ", "$text")
    }

    /** A private copy never shows its words, first letters or length, in any style, width or theme; the words are never kept either. */
    @Test fun privateCopiesShowALockOnly() {
        make(); val cb = context.getSystemService(ClipboardManager::class.java)
        fun copy(words: String, private: Boolean) = cb.setPrimaryClip(ClipData.newPlainText("t", words).apply {
            if (private) description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) } })
        for (style in 0..2) for (split in listOf(false, true)) for (size in 0..2) {
            val at = "style $style split $split size $size"
            copy("hunter2", true); open(base.copy(toolStyle = style, split = split, sizeLevel = size))
            val a = drawn(); val seen = a.joinToString { it.first }
            assertFalse("$at shows the words: $seen", "hunter" in seen || "hun" in seen); assertTrue("$at: the lock shows: $seen", a.any { it.first.startsWith("private:") })
            val key = grid.keyBoxesForCheck().first { it.second.tool == Tool.PASTE }.third
            a.filter { it.first.startsWith("private:") || it.first == "label:Paste" || it.first == "toolword:PASTE" }.forEach { assertTrue("$at: ${it.first} leaves the key", key.contains(it.second)) }
            copy("a much longer secret than that one", true); idle(50); assertEquals("$at: the same whatever its length", a, drawn())
            copy("plain", false); idle(50); assertTrue("$at: a plain copy shows as before", drawn().none { it.first.startsWith("private:") })
        }
        open(base); copy("hunter2", true); idle(50); val before = text.length; service.onTool(Tool.PASTE); assertEquals("pasting is unchanged", "hunter2", text.substring(before))
        assertTrue("never kept", ClipboardHistory(context).all.none { "hunter" in it })
    }

    /** Enter's icon says what Enter does, by the same rule as the press. */
    @Test fun enterShowsWhatItDoes() {
        make()
        val none = EditorInfo.IME_FLAG_NO_ENTER_ACTION
        for ((ime, look) in listOf(EditorInfo.IME_ACTION_SEARCH to EnterLook.SEARCH, EditorInfo.IME_ACTION_GO to EnterLook.GO, EditorInfo.IME_ACTION_SEND to EnterLook.SEND,
            EditorInfo.IME_ACTION_NEXT to EnterLook.NEXT, EditorInfo.IME_ACTION_DONE to EnterLook.DONE, EditorInfo.IME_ACTION_PREVIOUS to EnterLook.GO,
            EditorInfo.IME_ACTION_NONE to EnterLook.NEW_LINE, 0 to EnterLook.NEW_LINE, (EditorInfo.IME_ACTION_SEND or none) to EnterLook.NEW_LINE)) {
            open(base, ime = ime); assertEquals("box $ime", look, grid.enterLook)
        }
        // the same box again with another job (a chat box that turns into a search box)
        service.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT; imeOptions = EditorInfo.IME_ACTION_SEARCH }, true)
        assertEquals("a restart follows too", EnterLook.SEARCH, grid.enterLook)
    }

    /** The empty clipboard's note reads on every theme (it was drawn in the highlight's ink: 1.09 : 1). */
    @Test fun theEmptyClipboardNoteReads() {
        make()
        for (t in Palette.tones.indices.filter { !Palette.tones[it].clear } + listOf(100, 101, 102)) for (hl in HighlightStyle.values()) {
            open(base.copy(toneIndex = t, highlightStyle = hl)); grid.setClips(emptyList(), 0); if (!grid.isClipsOpen()) grid.toggleClips(); idle(400)
            val b = Bitmap.createBitmap(grid.width, grid.height, Bitmap.Config.ARGB_8888)
            val log = mutableListOf<Pair<String, RectF>>(); grid.drawLog = log; grid.draw(Canvas(b)); grid.drawLog = null
            val r = log.first { it.first.startsWith("label:Copied text") }.second
            val ground = b.getPixel(r.left.toInt() - 12, r.centerY().toInt()); var best = 1.0
            for (y in r.top.toInt()..r.bottom.toInt()) for (x in r.left.toInt()..(r.left + r.width() / 3).toInt()) best = maxOf(best, Contrast.ratio(b.getPixel(x, y), ground))
            assertTrue("${Palette.toneAt(t).name}, $hl: the note is ${"%.2f".format(best)} : 1", best >= 4.4); b.recycle(); grid.toggleClips()
        }
    }

    /** The top row stands on the letters' columns, in every language, and always fills the row. */
    @Test fun toolsStandOnTheColumns() {
        for (cols in Language.values().map { it.columns }.toSet()) for (all in listOf(false, true)) for (voice in listOf(false, true)) for (split in listOf(false, true)) {
            val row = Layouts.toolRow(all, emptyList(), split, voice, cols); val at = "$cols columns, all=$all voice=$voice split=$split"
            assertEquals(at, 10f, row.sumOf { it.weight.toDouble() }.toFloat(), 0.001f)
            var x = 0f; for (k in row) { x += k.weight * cols / 10f; assertEquals("$at: ${k.tool} ends on a column", Math.round(x).toFloat(), x, 0.001f) }
            assertTrue("$at: Paste keeps two columns", row.first { it.tool == Tool.PASTE }.weight * cols / 10f >= 1.99f)
            if (split) assertEquals("$at: the windows' parts", cols / 2 * 10f / cols, row.take(Layouts.splitIndex(row)).sumOf { it.weight.toDouble() }.toFloat(), 0.001f)
            for (n in 1..3) assertEquals(at, 10f, Layouts.toolRow(all, listOf("one", "two", "three").take(n), split, voice, cols).sumOf { it.weight.toDouble() }.toFloat(), 0.001f)
        }
    }

    /** ...and on the real keyboard: Copy and Settings end where a letter does. */
    @Test fun theDrawnTopRowMeetsTheLetters() { make()
        for (s in listOf(base, base.copy(split = true), base.copy(selectAllButton = true), base.copy(language1 = Language.SWEDISH))) { open(s)
            val boxes = grid.keyBoxesForCheck(); val ends = boxes.filter { it.second.type == KeyType.CHAR }.map { it.third.right }
            for (t in listOf(Tool.CUT, Tool.COPY, Tool.PASTE, Tool.SETTINGS)) { val r = boxes.first { it.second.tool == t }.third.right; assertTrue("split=${s.split} ${s.language1} $t ends at $r, no letter does", ends.any { Math.abs(it - r) < 1.5f }) } }
    }

    /** See-through icons are one line: nowhere is the ink denser than one coat of it. */
    @Test fun iconsHaveNoBrightSpots() {
        val quiet = 0x78FFFFFF
        fun check(name: String, draw: (Canvas, Float, Float, Float, Paint) -> Unit) {
            val b = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888); draw(Canvas(b), 60f, 60f, 20f, Icons.line(Paint(Paint.ANTI_ALIAS_FLAG), 2.3f, quiet))
            val px = IntArray(120 * 120); b.getPixels(px, 0, 120, 0, 0, 120, 120)
            assertTrue("$name: lines crossing are ${px.maxOf { Color.alpha(it) }}, one line is 120", px.maxOf { Color.alpha(it) } <= 122)
        }
        check("mic", Icons::mic); check("clock", Icons::clock); check("gear", Icons::gear); check("select", Icons::select); check("cut", Icons::cut); check("copy", Icons::copy)
        check("paste", Icons::paste); check("delete", Icons::backspace); check("lock", Icons::lock)
        for (l in EnterLook.values()) check("enter $l") { c, x, y, s, p -> Icons.enter(c, x, y, s, p, l) }
    }

    /** Words: Find's real button, Delete's real button, no comma left hanging after a HOLD capsule, and what "private" means. */
    @Test fun wordsMatchTheButtons() {
        fun src(f: String) = File("src/main/java/com/example/gridime/$f.kt").readText()
        assertTrue("Settings opens Find with Start", "KEYCODE_BUTTON_START -> if (first) openFind()" in src("SettingsActivity"))
        assertTrue("the tour says so", "\"Find any setting · in Settings\" to \"{START}\"" in src("TutorialActivity"))
        assertFalse("no fixed X for Delete", ". X deletes it" in src("TutorialActivity"))
        for (f in listOf("SettingsActivity", "TutorialActivity", "WhatsNewShowcase")) {
            assertTrue("$f: a comma straight after a held button hangs on its own", Regex("""(?i)\bhold (\$\{[^}]*\}|\{[^}]*\}),""").find(src(f)) == null)
            assertFalse("$f: Inlay can't know every password", "Passwords are never kept" in src(f))
        }
    }

    /** The View badge: the window behind shows both ends of its line, the lower left corner too. */
    @Test fun theViewBadgeIsWhole() {
        val p = BadgePainter(1f).apply { style = ButtonStyle.XBOX; scale = 6f }
        val b = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888); val c = Canvas(b); p.drawInCorner(c, ControllerButton.SELECT, 800f, 100f)
        val px = IntArray(900 * 900); b.getPixels(px, 0, 900, 0, 0, 900, 900)
        val ink = px.indices.filter { px[it] == Design.BADGE_INK }.map { it % 900 to it / 900 }
        val left = ink.minOf { it.first }; val top = ink.minOf { it.second }; val across = ink.filter { it.second == top + 1 }.maxOf { it.first } - left
        val tall = ink.filter { it.first == left + 1 }.maxOf { it.second } - top
        assertTrue("the back window is ${across} wide but only ${tall} tall", tall > across * 0.9f)
    }
}
