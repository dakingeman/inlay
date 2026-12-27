package com.example.gridime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.inputmethod.EditorInfo
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** The keyboard itself: turns controller input into typing and editing. */
class GridKeyboardService : InputMethodService(), KeyGridView.Listener {

    private var gridView: KeyGridView? = null
    private val handler = Handler(Looper.getMainLooper())
    private var settings = KeyboardSettings()
    private lateinit var feedback: Feedback
    private lateinit var history: ClipboardHistory

    private var clipboard: ClipboardManager? = null

    // ---- TV mode ---------------------------------------------------------------
    private val displays by lazy { getSystemService(android.hardware.display.DisplayManager::class.java) }

    /** Docking or undocking while the keyboard is up switches TV mode straight away. */
    private val displayListener = object : android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refreshTvMode()
        override fun onDisplayRemoved(displayId: Int) = refreshTvMode()
        override fun onDisplayChanged(displayId: Int) = Unit
    }

    /**
     * TV mode is on when set to On, or on Automatic when this is an Android TV device or a
     * TV / monitor is connected (a docked handheld shows its screen there). A built-in second
     * screen (AYN Thor) doesn't count: see [TvDetect].
     */
    private fun tvModeActive(): Boolean = when (settings.tvMode) {
        TvMode.ON -> true
        TvMode.OFF -> false
        TvMode.AUTO -> TvDetect.automatic(this)
    }

    private fun refreshTvMode() {
        gridView?.setTvMode(tvModeActive())
        updatePreview()
    }

    /** Password boxes never show their text on the big screen: dots instead. */
    private fun isPassword(): Boolean {
        val type = currentInputEditorInfo?.inputType ?: return false
        val v = type and InputType.TYPE_MASK_VARIATION
        return when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> v == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> v == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    /** Feeds the TV preview line with the text around the cursor. */
    private fun updatePreview() {
        val grid = gridView ?: return
        val ic = currentInputConnection ?: return grid.setPreview("", "", "")
        val before = ic.getTextBeforeCursor(PREVIEW_CHARS, 0)?.toString().orEmpty()
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(PREVIEW_CHARS / 2, 0)?.toString().orEmpty()
        fun hide(t: String) = if (isPassword()) "•".repeat(t.length) else t.replace('\n', ' ')
        grid.setPreview(hide(before), hide(selected), hide(after))
    }
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { onClipboardChanged() }

    // Cursor / selection position, kept up to date by Android
    private var selStart = 0
    /** B was pressed with nothing open in the keyboard: close the keyboard when it's let go. */
    private var closeOnBUp = false
    private var selEnd = 0

    // Select mode: L1 / R1 grow or shrink the selection
    private var selecting = false
    private var anchor = 0
    private var movingEnd = 0
    private var lastSelectPress = 0L

    // Held-button repeats
    private val navRepeater = Repeater(handler)
    private val deleteRepeater = Repeater(handler)
    private val cursorRepeater = Repeater(handler)
    private var navDx = 0
    private var navDy = 0

    // D-pad (hat) and left stick
    private val stick = StickDirection()

    // Right stick: moves the text cursor (Settings → Controller → Sticks and D-pad)
    private val rightStick = StickDirection()
    private var rightAxes: IntArray? = null           // which two axes this controller uses for it
    private var rightAxesDevice = -1
    private var rightArmed = false                    // seen resting in the centre at least once
    private var rightDx = 0
    private var rightDy = 0
    private var rightSteps = 0
    private var hatDx = 0
    private var hatDy = 0

    // Two-stick typing: each stick moves the highlight of its own half (the grid says when it's at work)
    private class HalfStick(handler: Handler) {
        val steps = StickDirection(); val repeater = Repeater(handler)
        var x = 0f; var y = 0f                        // where it is now
        var fromX = 0f; var fromY = 0f                // where it was when the accents opened (pointing)
        var picking = false
        fun reset() { steps.reset(); repeater.stop(); x = 0f; y = 0f; picking = false }
    }
    private val leftHalf = HalfStick(handler)
    private val rightHalf = HalfStick(handler)
    private var twoStick = false

    // Triggers. L2 = letters/symbols. R2 tap = shift, R2 hold = modifier.
    private var leftTriggerDown = false
    private var rightTriggerDown = false
    private var lastL2Time = 0L
    private var r2Held = false
    private var r2UsedAsModifier = false
    private var switchingWay = false           // the way to type was just switched, and Shift is still held
    private var ltHeld = false                 // LT down: a key typed meanwhile makes it a quick symbol
    private var ltUsed = false
    private var r2LastRelease = 0L
    private var r2Since = 0L
    private var r2Page: String? = null         // the page Shift went down on

    private var lastSpaceTime = 0L
    private var lastField: FieldKind? = null
    private var bConsumed = false

    // Word suggestions: one word list, for the language in use (loads in the background)
    private var suggester: WordSuggester? = null
    private val userWords by lazy { UserWords(this) }

    /** May this box teach Inlay words? Not for passwords, web addresses, email, numbers, or apps that ask not to. */
    private fun mayLearn(): Boolean {
        val info = currentInputEditorInfo ?: return false
        if (!settings.learnWords || isPassword() || fieldKind(info) != FieldKind.TEXT) return false
        if ((info.inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
        return (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0
    }

    /** Your words for the word being typed, when learning is on. */
    private fun myWords(typed: String): List<String> {
        if (!settings.learnWords) return emptyList()
        val list = suggesterFor(settings.language)
        return userWords.matching(settings.language, typed.replace('’', '\'').lowercase(settings.language.locale)) { list?.knows(it) == true }
    }

    /** Which text box we're in (a new number each time one opens), and the last word typed there, not yet counted. */
    private var box = 0L
    private var pendingWord: String? = null

    /**
     * A word only counts once the next one ends and it's still there, so words you delete or
     * correct straight away are never learned.
     */
    private fun confirmPending(currentWord: String) {
        val pending = pendingWord ?: return
        pendingWord = null
        if (!mayLearn()) return
        val before = currentInputConnection?.getTextBeforeCursor(WORD_LOOKBACK * 2, 0)?.toString() ?: return
        val rest = before.dropLast(currentWord.length).trimEnd(' ', '.', ',', '!', '?', ':', ';', '\n')
        if (rest.endsWith(pending) && (rest.length == pending.length || !rest[rest.length - pending.length - 1].isLetter()))
            userWords.learn(settings.language, pending, box)
    }

    private fun suggesterFor(language: Language): WordSuggester? {
        if (!settings.wordSuggestions) return null
        suggester?.takeIf { it.language == language }?.let { return it }
        return WordSuggester(this, language) { scheduleAppSync(previewOnly = true) }.also { suggester = it }
    }

    // =====================================================================
    // LIFECYCLE
    // =====================================================================
    override fun onCreate() {
        super.onCreate()
        Palette.init(this)
        settings = KeyboardSettings.load(this)
        feedback = Feedback(this).apply { update(settings) }
        history = ClipboardHistory(this).apply { reload() }
        clipboard = getSystemService(ClipboardManager::class.java)
        clipboard?.addPrimaryClipChangedListener(clipListener)
        displays?.registerDisplayListener(displayListener, handler)
    }

    override fun onDestroy() {
        clipboard?.removePrimaryClipChangedListener(clipListener)
        displays?.unregisterDisplayListener(displayListener)
        handler.removeCallbacksAndMessages(null)
        feedback.release()
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        // The keyboard window itself has no background, so the Clear theme can show the app
        // behind it. Every other theme paints its own solid background, so nothing changes there.
        window.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        return KeyGridView(this).also { view ->
            view.followsRemap = true                    // the real keyboard's hints show the mapped buttons
            view.listener = this
            view.feedback = feedback
            view.applySettings(settings.forControls(Controls.of(this@GridKeyboardService, settings)))
            view.setClips(history.all, history.pinnedCount)
            view.onClipsClosed = { settleClipRemoval() }
            wayPill?.dismiss(); wayPill = null
            view.nextWay = ::nextWay
            view.enterHold = enterHold
            view.teachHalves = !note(FirstTips.TWO_STICKS).exists()
            view.onHalvesLearnt = { runCatching { note(FirstTips.TWO_STICKS).createNewFile() } }
            view.onLeanLearnt = { runCatching { note(FirstTips.FEWER_KEYS).writeText(".".repeat(FirstTips.OPENINGS)) } }
            gridView = view
            updateClipPreview()
            view.setTvMode(tvModeActive())
        }
    }

    // =====================================================================
    // VOICE TYPING (1.3): handed to the voice app you have (Google's, or an offline one such as FUTO Voice Input),
    // like most keyboards do. Inlay itself never listens, and needs no internet. The voice app comes back by itself.
    // =====================================================================
    /** The voice typing app to hand off to, and its voice mode, or null when there's none. */
    private fun voiceIme() = VoiceInput.ready(this)

    private fun startVoice() {
        val (id, subtype) = voiceIme() ?: return openSettings(VOICE_ROW)
        runCatching { if (subtype != null) switchInputMethod(id, subtype) else switchInputMethod(id) }
    }

    /** Keep the keyboard visible even though a gamepad counts as a hardware keyboard. */
    override fun onEvaluateInputViewShown(): Boolean {
        super.onEvaluateInputViewShown()
        return true
    }

    // =====================================================================
    // NO FULL-SCREEN TYPING BOX
    // In landscape, Android can cover the app with its own white "extract" text box.
    // We always want to type straight into the app's own field, so this is locked
    // off at three levels, in case a device or app forces it on anyway.
    // =====================================================================

    /** 1. Never ask for full-screen mode. */
    override fun onEvaluateFullscreenMode(): Boolean = false

    /** 2. Even if full-screen is forced on, never show the white text box. */
    override fun onUpdateExtractingVisibility(ei: EditorInfo?) {
        setExtractViewShown(false)
    }

    /** 3. Keep the keyboard window only as tall as the keyboard, never the whole screen. */
    override fun onConfigureWindow(win: Window, isFullscreen: Boolean, isCandidatesOnly: Boolean) {
        super.onConfigureWindow(win, false, isCandidatesOnly)
        win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        updateFullscreenMode()                      // re-check full-screen for every new text box
        Palette.init(this)                          // the wallpaper may have changed since the last box
        autoSpaced = null
        setExtractViewShown(false)
        // Pick up anything changed in the Settings app
        settings = KeyboardSettings.load(this)
        applyFullHeight()                           // "Use the full screen height" may have changed
        // Remember each app's language (when on): this app gets back the one you last used in it
        settings.languageFor(info?.packageName)?.let { i ->
            if (i != settings.activeLanguage) { settings = settings.copy(activeLanguage = i); settings.save(this) }
        }
        feedback.update(settings)
        history.reload()
        userWords.save(); userWords.reload()
        if (!restarting) {
            box++; pendingWord = null
            if (gridView?.teachHalves == false && !note(FirstTips.TWO_STICKS).exists()) gridView?.teachHalves = true       // Replay the tour (Settings) forgot it
        }
        holdSends = EnterHold.offered(info)
        if (!restarting || !holdSends) enterHold.cancel()           // (the same box, restarted by its app: a held Enter goes on)
        gridView?.apply {
            applySettings(settings.forControls(Controls.of(this@GridKeyboardService, settings)))
            settleClipRemoval()
            setClips(history.all, history.pinnedCount)
            closeClips(focusOnHistoryButton = false)
            // A restart of the same box (chat apps after Send) keeps the layer and highlight
            val kind = fieldKind(info)
            if (!restarting || kind != lastField) setField(kind)
            lastField = kind
            setTvMode(tvModeActive())
            enterLook = when (enterAction(info)) {
                null -> EnterLook.NEW_LINE
                EditorInfo.IME_ACTION_SEARCH -> EnterLook.SEARCH
                EditorInfo.IME_ACTION_SEND -> EnterLook.SEND
                EditorInfo.IME_ACTION_NEXT -> EnterLook.NEXT
                EditorInfo.IME_ACTION_DONE -> EnterLook.DONE
                else -> EnterLook.GO                // Go, and anything else an app does with Enter instead of a new line
            }
            placeholder = if (DevicePicture.resolve(this@GridKeyboardService, settings.picture) == DeviceKind.REMOTE)
                "Type with your remote" else "Type with your controller"
        }
        selStart = info?.initialSelStart?.coerceAtLeast(0) ?: 0
        selEnd = info?.initialSelEnd?.coerceAtLeast(0) ?: 0
        exitSelectMode(collapse = false)
        scheduleAppSync()
        updateClipPreview()
    }

    /** Reads what kind of box this is from the app's own description (for smart keys). */
    private fun fieldKind(info: EditorInfo?): FieldKind {
        val type = info?.inputType ?: return FieldKind.TEXT
        val variation = type and InputType.TYPE_MASK_VARIATION
        return when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER -> FieldKind.NUMBER
            // Times and dates need ":" and "/", which the number pad doesn't have
            InputType.TYPE_CLASS_DATETIME -> FieldKind.TEXT
            InputType.TYPE_CLASS_PHONE -> FieldKind.PHONE
            InputType.TYPE_CLASS_TEXT -> when (variation) {
                InputType.TYPE_TEXT_VARIATION_URI -> FieldKind.URL
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> FieldKind.EMAIL
                else -> FieldKind.TEXT
            }
            else -> FieldKind.TEXT
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        userWords.save()
        wayPill?.dismiss()
        resetHeldInputs()
        exitSelectMode(collapse = false)
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        resetHeldInputs()
        gridView?.finishLight()
        windowUp = false; hiddenAt = SystemClock.uptimeMillis()
    }
    // The letters light up only when the keyboard really comes up: not for the next text box, nor when it blinks away and back
    private var windowUp = false
    private var hiddenAt = -Design.LIGHT_REOPEN

    // =====================================================================
    // USE THE FULL SCREEN HEIGHT (1.3, idea from Odin KB; FullHeight.kt): Android 13+'s empty band under the keyboard
    // (gesture navigation) goes, and its room with it. Re-checked on every layout, as Android brings the band back.
    // =====================================================================
    private var fullHeightWatch: android.view.ViewTreeObserver.OnPreDrawListener? = null
    private var bandHidden = false
    private var skippedFrames = 0
    private var navColourWas: Int? = null
    private var homeLine = 0                        // the strip Android keeps for its home line, asked for as the keyboard opens

    override fun onWindowShown() {
        super.onWindowShown()
        applyFullHeight()
        if (!windowUp && SystemClock.uptimeMillis() - hiddenAt >= Design.LIGHT_REOPEN) gridView?.lightUp()
        if (!windowUp) gridView?.let { it.teachLean = remindFewerKeys(it) }
        windowUp = true
    }

    /** Fewer keys: say which buttons do the missing keys, the first few times the keyboard opens (the note is as long as it was opened). */
    private fun remindFewerKeys(grid: KeyGridView): Boolean {
        if (!settings.leanKeys) return false
        val seen = note(FirstTips.FEWER_KEYS)
        if (seen.length() >= FirstTips.OPENINGS) return false
        if (!(grid.teachHalves && grid.twoStickOn)) runCatching { seen.appendText(".") }        // two sticks' line had this one
        return true
    }

    private fun applyFullHeight() {
        val win = window?.window ?: return
        val decor = win.decorView
        if (!FullHeight.wanted(settings)) {
            fullHeightWatch?.let { decor.viewTreeObserver.removeOnPreDrawListener(it) }; fullHeightWatch = null
            gridView?.systemBottom = 0                      // Android keeps the room itself
            if (bandHidden) { FullHeight.showBand(decor); bandHidden = false; decor.requestApplyInsets() }
            navColourWas?.let { @Suppress("DEPRECATION") win.navigationBarColor = it }; navColourWas = null
            if (android.os.Build.VERSION.SDK_INT >= 30) win.setDecorFitsSystemWindows(true)
            return
        }

        // the band's place shows what's behind it (the Clear theme reaches the bottom), with no contrast scrim
        @Suppress("DEPRECATION") run { if (navColourWas == null) navColourWas = win.navigationBarColor; win.navigationBarColor = android.graphics.Color.TRANSPARENT }
        if (android.os.Build.VERSION.SDK_INT >= 29) win.isNavigationBarContrastEnforced = false
        homeLine = FullHeight.lineHeight(this)
        tidyBand(decor)
        // Checked just before every frame is drawn: when Android has brought the band (or its room) back, that frame is
        // skipped and laid out again without it, so a wrong frame never reaches the screen. (On a layout listener, the
        // frame with the band was drawn first: the keyboard jumped up and flickered as it closed. Emre, 8 Nov.)
        if (fullHeightWatch == null) {
            // (at most two frames in a row are skipped, so the keyboard can never stall if Android keeps putting it back)
            val watch = android.view.ViewTreeObserver.OnPreDrawListener {
                val stale = FullHeight.wanted(settings) && tidyBand(decor) && skippedFrames < 2
                skippedFrames = if (stale) skippedFrames + 1 else 0
                !stale
            }
            decor.viewTreeObserver.addOnPreDrawListener(watch); fullHeightWatch = watch
        }
    }

    /**
     * Hides the band; only once it was found is its room taken back (with no band, the room may be a real system bar's).
     * True when something had to change (the frame about to be drawn is then out of date).
     */
    private fun tidyBand(decor: View): Boolean {
        val band = FullHeight.hideBand(decor) ?: return false
        // Once the band is known to be there: the window doesn't make room for it in the first place, so there's no room
        // for Android to put back as the keyboard opens or closes (with no band, the room may be real buttons': kept)
        if (!bandHidden && android.os.Build.VERSION.SDK_INT >= 30) window?.window?.setDecorFitsSystemWindows(false)
        bandHidden = true
        val room = gridView?.let { FullHeight.dropRoomBelow(it, decor) } ?: false
        // Android still draws its thin home line there, over the keys: they stop above it (0 where the line is hidden)
        val line = FullHeight.lineRoom(decor, homeLine); val moved = gridView?.let { it.systemBottom != line } ?: false
        if (moved) gridView?.systemBottom = line
        return band || room || moved
    }

    /** With the band gone, the app is told exactly where the keyboard starts, so it fits above it and every key takes touches. */
    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        if (!bandHidden || !FullHeight.wanted(settings)) return
        val v = gridView ?: return
        if (!v.isShown) return
        val at = IntArray(2); v.getLocationInWindow(at)
        outInsets.contentTopInsets = at[1]
        outInsets.visibleTopInsets = at[1]
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_VISIBLE
    }

    private fun resetHeldInputs() {
        enterHold.cancel()
        settleClipRemoval()
        gridView?.resetAccents()
        gridView?.liftKeys()
        stopNav()
        deleteRepeater.stop()
        cursorRepeater.stop()
        stick.reset()
        stopRightStick()
        rightStick.reset()
        rightArmed = false
        leftHalf.reset()
        rightHalf.reset()
        hatDx = 0
        hatDy = 0
        r2Held = false
        ltHeld = false
        switchingWay = false
        rightTriggerDown = false
        leftTriggerDown = false
        movedTriggersDown.clear()
        movedTriggerUp.clear()
        gridView?.setHeldShift(false)
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int,
        newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        selStart = newSelStart
        selEnd = newSelEnd
        if (selecting) {
            gridView?.setSelecting(true, abs(selEnd - selStart))
            scheduleAppSync(previewOnly = true)
        } else scheduleAppSync()
    }

    /*
     * SPEED: asking the app about its text (is a capital due? what's around the cursor?)
     * makes the keyboard stop and wait until the app answers. It used to ask up to five
     * times after every single letter, right when the app is busiest drawing that letter,
     * and every button press waits in line behind those questions.
     * Now it asks once, a moment after typing stops, and only what's needed:
     * the TV text line is only read when TV mode is actually showing.
     */
    private var syncAutoShift = false
    private val appSync = Runnable {
        if (syncAutoShift) refreshAutoShift()
        syncAutoShift = false
        refreshSuggestions()
        if (gridView?.isTvMode() == true) updatePreview()
    }

    /** The word right before the cursor (letters and apostrophes). */
    private fun wordBeforeCursor(): String {
        val before = currentInputConnection?.getTextBeforeCursor(WORD_LOOKBACK, 0)?.toString().orEmpty()
        return WORD_END.find(before)?.value?.trimStart('\'', '’').orEmpty()
    }

    /**
     * Suggestions for the word being typed. Uses the same "once typing pauses" moment
     * as capitals, so typing never waits for it. None in password, web address, email or number boxes,
     * while text is selected, or in the middle of a word.
     */
    private fun refreshSuggestions() {
        val grid = gridView ?: return
        val info = currentInputEditorInfo
        val textBox = info != null && (info.inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT
        if (!settings.wordSuggestions || !textBox || fieldKind(info) != FieldKind.TEXT || isPassword() || selStart != selEnd) {
            grid.setSuggestions(emptyList(), "")
            return
        }
        val ic = currentInputConnection ?: return grid.setSuggestions(emptyList(), "")
        val typed = wordBeforeCursor()
        val nextChar = ic.getTextAfterCursor(1, 0)?.firstOrNull()
        if (typed.isEmpty() || (nextChar != null && nextChar.isLetter())) {
            grid.setSuggestions(emptyList(), "")
            return
        }
        val words = suggesterFor(settings.language)?.suggest(typed, 3, myWords(typed)).orEmpty()
        grid.setSuggestions(words, typed)
    }

    /** R3 (press the right stick in): take the first suggested word. */
    private fun takeBestWord() {
        val word = gridView?.bestWord() ?: return feedback.off()
        feedback.space()
        onWord(word)
    }

    private fun scheduleAppSync(previewOnly: Boolean = false) {
        if (!previewOnly) syncAutoShift = true
        handler.removeCallbacks(appSync)
        handler.postDelayed(appSync, SYNC_DELAY_MS)
    }

    // =====================================================================
    // ACTIONS FROM THE KEY GRID (sound and vibration are played by the grid)
    // =====================================================================
    override fun onText(text: String) {
        val spaced = autoSpaced; autoSpaced = null
        if (text == " " && spaced != null && !selecting && selStart == selEnd &&
            currentInputConnection?.getTextBeforeCursor(spaced.length, 0)?.toString() == spaced) {
            lastSpaceTime = SystemClock.uptimeMillis()      // it counts as a Space: a quick second one is still a full stop
            return
        }
        if (text == " " && tryDoubleSpacePeriod()) return
        if (selecting) exitSelectMode(collapse = false)
        // A word just ended: learn it, and turn a lone "i" into "I"
        if ((text == " " || text in TIDY_MARKS) && selStart == selEnd) wordEnded()
        if (text in TIDY_MARKS && tryTidyPunctuation(text)) return
        currentInputConnection?.commitText(text, 1)
        scheduleAppSync()
    }

    /**
     * What Inlay itself just typed with a space after it (a word you took, a mark it tidied), until the next key or cursor
     * step. Space right after it is the habit of ending a word, so it adds nothing: the space is already there (1.4).
     */
    private var autoSpaced: String? = null

    private fun wordEnded() {
        val word = wordBeforeCursor()
        if (word.isEmpty()) return
        confirmPending(word)
        if (mayLearn()) pendingWord = word
        if (settings.autoCaps && settings.language == Language.ENGLISH && fieldKind(currentInputEditorInfo) == FieldKind.TEXT && !isPassword()) {
            // "i", "i'm", "i'll", "i'd", "i've" on their own: the capital I English always uses
            if (LONE_I.matches(word)) onReplaceLast(word, "I" + word.drop(1))
        }
    }

    /**
     * "word ." becomes "word. ": a space typed just before . , ! or ? moves after it. Only right
     * after a word (never in web addresses, email or numbers), so "..." and smileys are left alone.
     */
    private fun tryTidyPunctuation(mark: String): Boolean {
        if (!settings.tidyPunctuation || fieldKind(currentInputEditorInfo) != FieldKind.TEXT || isPassword()) return false
        val ic = currentInputConnection ?: return false
        val before = ic.getTextBeforeCursor(2, 0) ?: return false
        if (before.length < 2 || before[1] != ' ' || !before[0].isLetterOrDigit()) return false
        ic.beginBatchEdit()
        ic.deleteSurroundingText(1, 0)
        ic.commitText("$mark ", 1)
        ic.endBatchEdit()
        lastSpaceTime = 0L
        autoSpaced = "$mark "
        scheduleAppSync()
        return true
    }

    override fun onDelete() {
        enterHold.other()                       // a finger still on Delete from before, repeating
        autoSpaced = null
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        if (selecting) exitSelectMode(collapse = false)
        scheduleAppSync()
    }

    /** What Enter does in this box (Search, Go, Send…), or null for a new line. The Enter key and its icon both ask here. */
    private fun enterAction(info: EditorInfo?): Int? {
        val options = info?.imeOptions ?: 0
        val action = options and EditorInfo.IME_MASK_ACTION
        return action.takeIf { (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0 && it != EditorInfo.IME_ACTION_NONE && it != EditorInfo.IME_ACTION_UNSPECIFIED }
    }

    override fun onEnter() {
        autoSpaced = null
        val action = enterAction(currentInputEditorInfo)
        if (action != null) {
            currentInputConnection?.performEditorAction(action)      // Search / Go / Send
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)              // new line
        }
        scheduleAppSync()
    }

    // Hold Enter to send (1.4): only where Enter is a new line and the app names Send as well
    private var holdSends = false
    private val enterHold = EnterHold(handler,
        // As text, not as a key press: a letter typed straight after can't overtake it in the app's own queue
        newLine = { autoSpaced = null; currentInputConnection?.commitText("\n", 1); scheduleAppSync() },
        send = { feedback.send(); autoSpaced = null; currentInputConnection?.performEditorAction(EditorInfo.IME_ACTION_SEND); scheduleAppSync() },
        // Any question will do: the app answers it only after what it was already busy with, a let-go on its way included
        askApp = { currentInputConnection?.getTextBeforeCursor(1, 0) }, changed = ::showEnterHold)
    /** No Enter key on the page: the pill above the keyboard shows the hold instead. Never both. */
    private val enterPill = Runnable { gridView?.let { if (enterHold.held && !it.hasEnterKey) pill(it).show(enterHold, settings.activeAccent) } }
    private fun showEnterHold() {
        gridView?.let { if (it.hasEnterKey) it.invalidate() }
        handler.removeCallbacks(enterPill)
        if (enterHold.held && gridView?.hasEnterKey == false) handler.postDelayed(enterPill, Design.MOTION_PILL_IN - WayPillWindow.READY_MS)
    }

    override fun onEnterDown(by: KeyGridView.HeldBy): Boolean {
        val grid = gridView ?: return false
        if (!holdSends || r2Held || selecting || grid.isClipsOpen()) return false
        if (by == KeyGridView.HeldBy.BUTTON) grid.resetAccents()        // a letter still held won't open its accents over this
        enterHold.press(by)
        return true
    }
    override fun onLetGo(by: KeyGridView.HeldBy, cancelled: Boolean) { if (cancelled) enterHold.cancel(by) else enterHold.letGo(by) }
    override fun onTouchDown() = enterHold.other()

    override fun onTool(tool: Tool) {
        autoSpaced = null
        val ic = currentInputConnection ?: return
        when (tool) {
            Tool.SELECT -> toggleSelectMode()
            Tool.SELECT_ALL -> selectAll()
            Tool.COPY -> {
                copySelection()
                exitSelectMode(collapse = false)
            }
            Tool.CUT -> {
                if (copySelection()) ic.commitText("", 1)
                exitSelectMode(collapse = false)
            }
            Tool.PASTE -> {
                val text = clipText()
                if (text != null) ic.commitText(text, 1) else ic.performContextMenuAction(android.R.id.paste)
                exitSelectMode(collapse = false)
                scheduleAppSync()
            }
            Tool.HISTORY -> gridView?.toggleClips()
            Tool.VOICE -> { feedback.confirm(); startVoice() }
            Tool.WORD -> Unit                    // words come in through onWord
            Tool.SETTINGS -> {
                feedback.confirm()
                openSettings()
            }
        }
    }

    /** The settings key held: Android's keyboard picker (the switcher the full screen height takes off the system band). */
    override fun onToolHold(tool: Tool) {
        if (tool != Tool.SETTINGS) return
        runCatching { getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.showInputMethodPicker() }
    }

    override fun onWord(word: String) {
        val ic = currentInputConnection ?: return
        if (mayLearn()) userWords.learn(settings.language, word, box)     // picked on purpose: counts straight away
        val typed = wordBeforeCursor()
        ic.beginBatchEdit()
        if (typed.isNotEmpty()) ic.deleteSurroundingText(typed.length, 0)
        ic.commitText("$word ", 1)
        ic.endBatchEdit()
        autoSpaced = "$word "
        gridView?.setSuggestions(emptyList(), "")
        scheduleAppSync()
    }

    override fun onReplaceLast(expected: String, replacement: String): Boolean {
        autoSpaced = null
        val ic = currentInputConnection ?: return false
        if (ic.getTextBeforeCursor(expected.length, 0)?.toString() != expected) return false
        ic.beginBatchEdit()
        ic.deleteSurroundingText(expected.length, 0)
        ic.commitText(replacement, 1)
        ic.endBatchEdit()
        scheduleAppSync()
        return true
    }

    override fun onClip(index: Int) {
        val text = history.all.getOrNull(index) ?: return
        if (selecting) exitSelectMode(collapse = false)
        autoSpaced = null
        currentInputConnection?.commitText(text, 1)
        scheduleAppSync()
    }

    /** Settings, opened at the row called [row] when one's given (the microphone with no voice app: Voice typing). */
    private fun openSettings(row: String? = null) {
        requestHideSelf(0)
        startActivity(
            Intent(this, SettingsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .apply { if (row != null) putExtra(SettingsActivity.EXTRA_GO_TO, row) }
        )
    }

    // =====================================================================
    // TYPING HELPERS
    // =====================================================================
    /** Two quick spaces after a word become ". " (when turned on in Settings). */
    private fun tryDoubleSpacePeriod(): Boolean {
        val now = SystemClock.uptimeMillis()
        val quick = now - lastSpaceTime < DOUBLE_PRESS_MS
        lastSpaceTime = now
        if (!settings.doubleSpacePeriod || !quick || selecting) return false
        val ic = currentInputConnection ?: return false
        val before = ic.getTextBeforeCursor(2, 0) ?: return false
        if (before.length < 2 || before[1] != ' ' || !before[0].isLetterOrDigit()) return false
        ic.beginBatchEdit()
        ic.deleteSurroundingText(1, 0)
        ic.commitText(". ", 1)
        ic.endBatchEdit()
        lastSpaceTime = 0L
        scheduleAppSync()
        return true
    }

    /** Hold X: letters speed up, then whole words, like phone keyboards. */
    private fun startDelete() {
        deleteRepeater.start(
            firstDelay = DELETE_DELAY_MS,
            intervalFor = { n -> if (n < DELETE_WORDS_AFTER) max(DELETE_FASTEST_MS, DELETE_START_MS - n * 7L) else DELETE_WORD_MS }
        ) { n ->
            enterHold.other()
            val ic = currentInputConnection ?: return@start
            val hasSelection = selStart != selEnd
            when {
                n == 0 || hasSelection || n < DELETE_WORDS_AFTER -> {
                    if (n == 0) feedback.delete() else feedback.deleteRepeat()
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                }
                else -> {
                    feedback.delete()
                    TextOps.deleteWordBefore(ic)
                }
            }
            if (selecting) exitSelectMode(collapse = false)
            scheduleAppSync()
        }
    }

    /**
     * Hold RT + Y: the letter just before the cursor steps through its accented
     * forms (e → é → è → ê …), so accents never need a touch screen.
     */
    private fun cycleAccent() {
        val ic = currentInputConnection ?: return
        if (selStart != selEnd) return feedback.off()
        val before = ic.getTextBeforeCursor(1, 0)
        val next = before?.firstOrNull()?.let { Accents.next(it, settings.language) }
        if (next == null) {
            feedback.off()                           // nothing to accent: a soft "no"
            return
        }
        feedback.key()
        ic.beginBatchEdit()
        ic.deleteSurroundingText(1, 0)
        ic.commitText(next, 1)
        ic.endBatchEdit()
    }

    private fun undo() {
        feedback.back()                              // a step back, not a switch going off
        currentInputConnection?.let { TextOps.undo(it) }
        scheduleAppSync()
    }

    /**
     * Many apps (search boxes, the Play Store) never ask for capitals, so Android's own
     * check always says "no". For plain text boxes like those, Inlay still starts a new
     * sentence with a capital after . ! or ? and a space. Never at the very start of a box,
     * so usernames and searches don't suddenly get a capital, and never in web address,
     * email, password or number boxes.
     */
    private fun sentenceEnded(ic: android.view.inputmethod.InputConnection, inputType: Int): Boolean {
        if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        val capFlags = InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_CAP_WORDS or
            InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        if (inputType and capFlags != 0) return false            // the app asked: Android's answer stands
        val plain = when (inputType and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_NORMAL, InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT,
            InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE, InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE,
            InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT, InputType.TYPE_TEXT_VARIATION_FILTER -> true
            else -> false
        }
        if (!plain) return false
        val before = ic.getTextBeforeCursor(8, 0)?.toString() ?: return false
        return SENTENCE_END.containsMatchIn(before)
    }

    private fun refreshAutoShift() {
        val grid = gridView ?: return
        val ic = currentInputConnection ?: return
        val inputType = currentInputEditorInfo?.inputType ?: 0
        if (!settings.autoCaps) { grid.setAutoShift(false); return }
        val caps = if (inputType != 0) ic.getCursorCapsMode(inputType) else 0
        grid.setAutoShift(caps != 0 || sentenceEnded(ic, inputType))
    }

    // =====================================================================
    // SELECTION AND CURSOR
    // =====================================================================
    /** Select: one press = select mode on/off, two quick presses = select all. */
    private fun onSelectButton() {
        val now = SystemClock.uptimeMillis()
        if (now - lastSelectPress < DOUBLE_PRESS_MS) {
            lastSelectPress = 0L
            selectAll()
        } else {
            lastSelectPress = now
            toggleSelectMode()
        }
    }

    private fun toggleSelectMode() {
        if (selecting) {
            feedback.off()
            exitSelectMode(collapse = true)
            return
        }
        feedback.on()
        selecting = true
        anchor = selStart
        movingEnd = selEnd
        gridView?.setSelecting(true, abs(selEnd - selStart))
    }

    private fun selectAll() {
        val ic = currentInputConnection ?: return
        feedback.selectAll()
        ic.performContextMenuAction(android.R.id.selectAll)
        selecting = true
        anchor = 0
        movingEnd = TextOps.textLength(ic, selStart, selEnd)
        gridView?.setSelecting(true, movingEnd)
    }

    /** Leaves select mode. [collapse] also clears the highlight, leaving the cursor at its end. */
    private fun exitSelectMode(collapse: Boolean) {
        if (collapse && selecting) {
            val end = max(selStart, selEnd)
            currentInputConnection?.setSelection(end, end)
        }
        selecting = false
        gridView?.setSelecting(false, 0)
    }

    /** Moves the text cursor one step. Returns false at the start or end of the text, where it stays put. */
    private fun moveCursor(dir: Int): Boolean {
        autoSpaced = null
        val ic = currentInputConnection ?: return false
        if (selecting) {
            movingEnd = (movingEnd + dir).coerceIn(0, TextOps.textLength(ic, selStart, selEnd))
            ic.setSelection(min(anchor, movingEnd), max(anchor, movingEnd))
        } else {
            // At either end, one more step would make the app move its focus out of the text box
            // (and the keyboard would close). The cursor just stays there; B is what closes.
            if (atTextEdge(dir)) return false
            sendDownUpKeyEvents(if (dir < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
        }
        return true
    }

    /**
     * True when the cursor (with nothing selected) is at the very start ([dir] < 0) or end ([dir] > 0)
     * of the text. Asks the app directly, so it's right even while a held button repeats quickly.
     * Apps that won't say count as "not at the edge", so moving still works there.
     */
    private fun atTextEdge(dir: Int): Boolean {
        val ic = currentInputConnection ?: return false
        if (!ic.getSelectedText(0).isNullOrEmpty()) return false
        val next = if (dir < 0) ic.getTextBeforeCursor(1, 0) else ic.getTextAfterCursor(1, 0)
        return next != null && next.isEmpty()
    }

    /** R2 + L1 / R1: jump (or select) a whole word. */
    private fun jumpWord(dir: Int) {
        autoSpaced = null
        val ic = currentInputConnection ?: return
        val (text, offset) = TextOps.textAround(ic, selStart, selEnd)
        val from = when {
            selecting -> movingEnd
            dir < 0 -> min(selStart, selEnd)
            else -> max(selStart, selEnd)
        }
        val target = TextOps.wordBoundary(text, from - offset, dir) + offset
        if (selecting) {
            movingEnd = target
            ic.setSelection(min(anchor, target), max(anchor, target))
        } else {
            ic.setSelection(target, target)
        }
    }

    private fun startCursor(dir: Int) {
        cursorRepeater.start(
            firstDelay = CURSOR_DELAY_MS,
            intervalFor = { n -> max(CURSOR_FASTEST_MS, CURSOR_START_MS - n * 8L) }
        ) {
            enterHold.other()
            if (r2Held) {
                r2UsedAsModifier = true
                if (!atTextEdge(dir)) { feedback.move(); jumpWord(dir) }
            } else if (moveCursor(dir)) feedback.move()
        }
    }

    // =====================================================================
    // CLIPBOARD
    // =====================================================================
    private fun copySelection(): Boolean {
        val ic = currentInputConnection ?: return false
        val selected = ic.getSelectedText(0)
        if (selected.isNullOrEmpty()) {
            ic.performContextMenuAction(android.R.id.copy)
            return false
        }
        clipboard?.setPrimaryClip(ClipData.newPlainText("text", selected))
        return true
    }

    private fun clipText(): String? = runCatching {
        val clip = clipboard?.primaryClip
        if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this)?.toString() else null
    }.getOrNull()

    private fun onClipboardChanged() {
        val clip = runCatching { clipboard?.primaryClip }.getOrNull()
        // Password managers mark passwords as private: never keep those
        if (settings.saveClipHistory && !isPrivate(clip)) {
            clipText()?.let {
                settleClipRemoval()
                history.add(it)
                gridView?.setClips(history.all, history.pinnedCount)
            }
        }
        updateClipPreview()
    }

    /** The app that copied it said it's private (a password manager does). */
    private fun isPrivate(clip: android.content.ClipData?) = clip?.description?.extras?.getBoolean(EXTRA_IS_SENSITIVE) == true

    /** Paste shows what it would paste; for a private copy only that there is one, and the words never leave here. */
    private fun updateClipPreview() {
        val private = isPrivate(runCatching { clipboard?.primaryClip }.getOrNull())
        gridView?.setClipPreview(if (private) null else clipText(), private)
    }

    // =====================================================================
    // CONTROLLER BUTTONS
    // =====================================================================
    // Face buttons are turned into their positions as they arrive (FaceButtons); what isn't ours goes on
    // to the app exactly as the device sent it.
    // The job map (JobMap) comes after that: a press does the job its button has on the controller that sent it.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (event.repeatCount == 0) feedback.pressed()
        val code = FaceButtons.code(keyCode, event.deviceId)
        followTwoStick()
        if (isMovedTrigger(code, event.deviceId) && gridView != null && isInputViewShown) {
            if (event.repeatCount > 0 || !movedTrigger(code, true, axis = false)) return true
        }
        return keyDown(roleOf(code, event.deviceId), event, keyCode)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val code = FaceButtons.code(keyCode, event.deviceId)
        if (isMovedTrigger(code, event.deviceId) && gridView != null && isInputViewShown && !movedTrigger(code, false, axis = false)) return true
        return keyUp(roleOf(code, event.deviceId), event, keyCode)
    }

    // Each controller has its own job map. One lookup per controller, kept until the settings change.
    private var mapsOf: KeyboardSettings? = null
    private val jobMaps = HashMap<Int, JobMap>()
    private fun jobMapFor(deviceId: Int): JobMap {
        if (mapsOf !== settings) { jobMaps.clear(); mapsOf = settings }
        return jobMaps.getOrPut(deviceId) { ButtonRoles.descriptor(deviceId).let { if (twoStick) settings.twoStickMapFor(it) else settings.jobMapFor(it) } }
    }

    /** Two-stick typing starts or stops with what's on the screen and in your hands: whatever was held is let go, and the buttons change jobs. */
    private fun followTwoStick() {
        // Mid-switch: the buttons keep their jobs until the Shift that began it is let go (a trigger all the way back up),
        // so round again works, and a trigger still down never types as the half it is about to become
        if (switchingWay && (r2Held || leftTriggerDown || rightTriggerDown || movedTriggersDown.isNotEmpty())) return
        switchingWay = false
        val now = gridView?.twoStickOn == true
        if (now == twoStick) return
        twoStick = now
        jobMaps.clear()
        resetHeldInputs()
    }
    // The hints on the keys follow the pad in use too: FaceButtons.code (the first thing a press does) tells JobHints which one.

    /** The code of the job a press does after mapping (JobMap.role); anything that can't be mapped comes back as it is. */
    private fun roleOf(code: Int, deviceId: Int): Int = jobMapFor(deviceId).role(code)

    /** A trigger mapped to another function (a trigger keeping its own goes the old way, untouched). */
    private fun isMovedTrigger(code: Int, deviceId: Int) =
        (code == KeyEvent.KEYCODE_BUTTON_L2 || code == KeyEvent.KEYCODE_BUTTON_R2) && roleOf(code, deviceId) != code

    /** The controller whose joystick signal is being read (a trigger pulled as an axis has no key event of its own). */
    private var motionDeviceId = -1

    // Many controllers send a trigger twice, as a button and as an axis. LT and RT's own jobs already take one and
    // ignore the other; a trigger doing another function (Delete, say) must too, or it would delete twice.
    // Whichever signal comes first speaks for that press, down and up. Only the other one is ignored for a moment after,
    // never the same one again: two quick pulls (ll in "hello") are two letters.
    private val movedTriggersDown = HashMap<Int, Boolean>()                // the trigger, and whether its axis spoke first
    private val movedTriggerUp = HashMap<Int, Pair<Long, Boolean>>()

    /** True when this down (or up) of a mapped trigger is the first of its pair and should act. */
    private fun movedTrigger(button: Int, down: Boolean, axis: Boolean): Boolean {
        val now = SystemClock.uptimeMillis()
        if (!down) {
            if (movedTriggersDown[button] != axis) return false
            movedTriggersDown.remove(button)
            movedTriggerUp[button] = now to axis
            return true
        }
        val echo = movedTriggerUp[button]?.let { (at, by) -> by != axis && now - at < TRIGGER_DEDUPE_MS } == true
        if (button in movedTriggersDown || echo) return false
        movedTriggersDown[button] = axis
        return true
    }

    /** A trigger pulled or let go (joystick signal): its own job as before, or the function it's mapped to. */
    private fun triggerRole(button: Int, down: Boolean) {
        val deviceId = motionDeviceId
        if (!isMovedTrigger(button, deviceId)) {
            if (button == KeyEvent.KEYCODE_BUTTON_L2) { if (down) onL2() else ltUp() }
            else { if (down) r2Down() else r2Up() }
            return
        }
        if (!movedTrigger(button, down, axis = true)) return
        val now = SystemClock.uptimeMillis()
        val event = KeyEvent(now, now, if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, button, 0)
        if (down) keyDown(roleOf(button, deviceId), event, button) else keyUp(roleOf(button, deviceId), event, button)
    }

    private fun keyDown(keyCode: Int, event: KeyEvent, rawCode: Int): Boolean {
        val grid = gridView
        if (grid == null || !isInputViewShown) return super.onKeyDown(rawCode, event)
        // Held buttons repeat on our own timers, so Android's repeats are ignored
        val first = event.repeatCount == 0
        // Any press ends the keyboard's light at once. (The triggers may come a second time, as a signal, just after the
        // page they opened began to light up: setHeldShift and toggleLayer end it for them.)
        if (first && keyCode != KeyEvent.KEYCODE_BUTTON_L2 && keyCode != KeyEvent.KEYCODE_BUTTON_R2) grid.finishLight()

        // Enter held to send: any other press puts its new line in first, B only takes it back
        if (first && enterHold.held) {
            if (keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BACK) { enterHold.cancel(); feedback.back(); bConsumed = true; return true }
            // (the triggers may come twice, as a button and as a signal: onL2 and r2Down know which one counts)
            if (keyCode in PRESSES) enterHold.other()
        }

        // Accents open: any button except the D-pad, A and B types what's showing, then does its usual job
        if (first && grid.isAccentsOpen() && keyCode !in ACCENT_KEYS) grid.commitAccents()

        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (first) startDpad(0, -1)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (first) startDpad(0, 1)
            KeyEvent.KEYCODE_DPAD_LEFT -> if (first) startDpad(-1, 0)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (first) startDpad(1, 0)

            // Two-stick: these type the key their half's highlight is on
            JobMap.LEFT_HALF, JobMap.RIGHT_HALF -> if (first) {
                if (r2Held) r2UsedAsModifier = true
                if (ltHeld) ltUsed = true
                dpadRun = 0
                grid.pressHalf(right = keyCode == JobMap.RIGHT_HALF)
            }

            // A, or OK on a TV remote: types, and starts the hold for accents
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER -> if (first) {
                if (r2Held) r2UsedAsModifier = true
                if (ltHeld) ltUsed = true
                grid.pressA()                                    // types, and starts the hold for accents
            }
            KeyEvent.KEYCODE_BUTTON_THUMBR -> if (first) takeBestWord()
            KeyEvent.KEYCODE_BUTTON_X -> if (first) { if (!r2Held && !grid.isClipsOpen()) grid.practise(Job.DELETE); onXButton(grid) }
            KeyEvent.KEYCODE_BUTTON_Y -> if (first) {
                if (grid.isClipsOpen()) pinFocusedClip(grid)
                else if (r2Held) {
                    r2UsedAsModifier = true
                    cycleAccent()
                } else {
                    feedback.space()
                    onText(" ")
                    grid.practise(Job.SPACE)
                }
            }
            KeyEvent.KEYCODE_BUTTON_L1 -> if (first) startCursor(-1)
            KeyEvent.KEYCODE_BUTTON_R1 -> if (first) startCursor(1)
            KeyEvent.KEYCODE_BUTTON_L2 -> if (first) onL2()
            KeyEvent.KEYCODE_BUTTON_R2 -> if (first) r2Down()
            KeyEvent.KEYCODE_BUTTON_SELECT -> if (first) onSelectButton()
            KeyEvent.KEYCODE_BUTTON_THUMBL -> if (first) { if (r2Held) switchWay() else cycleSize() }
            KeyEvent.KEYCODE_BUTTON_START -> if (first) {
                feedback.confirm()
                if (!onEnterDown(KeyGridView.HeldBy.BUTTON)) onEnter()
            }

            // B (or a remote's Back) closes the accents, select mode or the clipboard first; otherwise it's Android's Back
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> {
                if (!first && bConsumed) return true
                if (grid.isAccentsOpen()) {
                    grid.cancelAccents()                         // back to the plain letter
                    bConsumed = true
                } else if (selecting || grid.isClipsOpen()) {
                    feedback.back()
                    if (grid.isClipsOpen()) grid.closeClips(focusOnHistoryButton = true)
                    else exitSelectMode(collapse = true)
                    bConsumed = true
                } else {
                    // Nothing open in the keyboard: B closes the keyboard, and the app underneath never
                    // sees the press (Chrome, for one, would otherwise go back or close). Closing happens
                    // when B is let go, so the app doesn't get a stray "B up" either.
                    bConsumed = true
                    closeOnBUp = true
                }
            }

            else -> return super.onKeyDown(rawCode, event)
        }
        return true
    }

    private fun keyUp(keyCode: Int, event: KeyEvent, rawCode: Int): Boolean {
        if (gridView == null || !isInputViewShown) return super.onKeyUp(rawCode, event)
        if (event.isCanceled) enterHold.cancel()                     // the controller went away, or Android took the press back
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> stopDpad()
            JobMap.LEFT_HALF, JobMap.RIGHT_HALF -> gridView?.releaseHalf(right = keyCode == JobMap.RIGHT_HALF)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER -> gridView?.releaseA(remote = keyCode == KeyEvent.KEYCODE_DPAD_CENTER)
            KeyEvent.KEYCODE_BUTTON_START -> onLetGo(KeyGridView.HeldBy.BUTTON)
            KeyEvent.KEYCODE_BUTTON_X -> deleteRepeater.stop()
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1 -> cursorRepeater.stop()
            KeyEvent.KEYCODE_BUTTON_R2 -> r2Up()
            KeyEvent.KEYCODE_BUTTON_L2 -> ltUp()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> {
                val consumed = bConsumed
                bConsumed = false
                if (closeOnBUp) {
                    closeOnBUp = false
                    requestHideSelf(0)                       // the same quiet close as before
                    return true
                }
                return if (consumed) true else super.onKeyUp(rawCode, event)
            }
            else -> if (keyCode !in HANDLED_KEYS) return super.onKeyUp(rawCode, event)
        }
        return true
    }

    private fun onXButton(grid: KeyGridView) {
        when {
            grid.isClipsOpen() -> grid.focusedClipIndex()?.let {
                // X removes the clip, but its place stays a moment as "Removed": X again brings it back
                val r = clipRemoval.pressX(it, SystemClock.uptimeMillis())
                grid.removedClip = clipRemoval.pending
                if (r.undone) feedback.on() else feedback.delete()
                handler.removeCallbacks(clipTick)
                if (clipRemoval.pending != null) handler.postDelayed(clipTick, ClipRemoval.TICK_MS)
            }
            r2Held && settings.undoCombo -> {
                r2UsedAsModifier = true
                undo()
            }
            else -> startDelete()
        }
    }

    /** Y on a clip: pins it (it moves up with the pins and stays) or unpins it; the highlight follows the clip. */
    private fun pinFocusedClip(grid: KeyGridView) {
        if (grid.focusedClipIndex() == grid.removedClip) return     // a removed slot: X brings it back first
        settleClipRemoval()                                         // another pending removal goes through first
        val at = grid.focusedClipIndex() ?: return
        val before = history.pinnedCount
        when (history.togglePin(at)) {
            ClipboardHistory.Pin.PINNED -> { feedback.on(); grid.setClips(history.all, history.pinnedCount); grid.focusClip(before) }
            ClipboardHistory.Pin.UNPINNED -> { feedback.off(); grid.setClips(history.all, history.pinnedCount); grid.focusClip(history.pinnedCount) }
            ClipboardHistory.Pin.FULL -> feedback.back()
            null -> Unit
        }
    }

    /** Removing clips with a way back (see [ClipRemoval]); the history changes for real when it commits. */
    private val clipRemoval = ClipRemoval { index ->
        history.removeAt(index)
        gridView?.apply { removedClip = null; setClips(history.all, history.pinnedCount) }
    }
    private val clipTick = object : Runnable {
        override fun run() {
            val grid = gridView ?: return clipRemoval.commit()
            clipRemoval.tick(grid.focusedClipIndex(), SystemClock.uptimeMillis())
            if (clipRemoval.pending != null) handler.postDelayed(this, ClipRemoval.TICK_MS)
        }
    }
    /** A pending removal goes through now (the clipboard closed, the keyboard went away, a new copy came in). */
    private fun settleClipRemoval() {
        handler.removeCallbacks(clipTick)
        clipRemoval.commit()
    }

    private fun onL2() {
        // Pads that send a trigger twice, as a button and as an axis: a slow pull brings the second one late, and it
        // switched the page (and sounded) again. One pull counts once, however slow
        if (ltHeld) return
        val now = SystemClock.uptimeMillis()
        if (now - lastL2Time < TRIGGER_DEDUPE_MS) return
        lastL2Time = now
        enterHold.other()
        gridView?.commitAccents()
        // Hold RT + LT: next language (when more than one is picked in Settings)
        if (r2Held && settings.languages.size > 1) {
            r2UsedAsModifier = true
            ltHeld = true
            ltUsed = false
            switchLanguage()
            return
        }
        ltHeld = true
        ltUsed = false
        gridView?.quickLayerStart()
    }

    /** LT let go: if a symbol was typed while it was held, back to the letters (a quick symbol). */
    private fun ltUp() {
        if (!ltHeld) return
        ltHeld = false
        if (ltUsed) gridView?.commitAccents()            // a symbol's variants still open: keep the one showing
        gridView?.quickLayerEnd(ltUsed)
    }

    /** RT + LT: the next language in the quick switch. Saved, so it stays after closing. */
    private fun switchLanguage() {
        feedback.on()
        settings = KeyboardSettings.load(this).nextLanguage().rememberLanguage(currentInputEditorInfo?.packageName)
        settings.save(this)
        gridView?.apply {
            applySettings(settings.forControls(Controls.of(this@GridKeyboardService, settings)))
            flashLanguage()
            if (!hasSpaceBar) pill(this).show(settings.language.label)
        }
    }

    /** R2 down: show capitals, then wait to see whether it's a tap or a hold. */
    private fun r2Down() {
        if (r2Held) return
        if (SystemClock.uptimeMillis() - r2LastRelease < TRIGGER_DEDUPE_MS) return
        enterHold.other()
        gridView?.commitAccents()
        r2Held = true
        r2Since = SystemClock.uptimeMillis()
        r2Page = gridView?.page
        r2UsedAsModifier = false
        gridView?.setHeldShift(true)
    }

    /** R2 up: if nothing else was pressed with it, it was a shift tap. */
    private fun r2Up() {
        if (!r2Held) return
        r2Held = false
        val held = SystemClock.uptimeMillis() - r2Since
        r2LastRelease = SystemClock.uptimeMillis()
        gridView?.setHeldShift(false)
        // Only on the page it began on: with LT pressed in between, it would leave a surprise on the other one.
        // A longer hold was a look (at the tips, or the symbols' other line): it leaves Shift as it was.
        if (r2UsedAsModifier || gridView?.page != r2Page || held > SWAP_TAP_MS) return
        gridView?.cycleShift()
    }

    /** L3: normal -> large -> largest -> normal. Up for each size bigger, down for back to normal. */
    private fun cycleSize() {
        settings = KeyboardSettings.load(this).let { it.copy(sizeLevel = (it.sizeLevel + 1) % SIZE_COUNT) }
        if (settings.sizeLevel == 0) feedback.off() else feedback.on()
        settings.save(this)
        gridView?.applySettings(settings.forControls(Controls.of(this@GridKeyboardService, settings)))
    }

    private var wayPill: WayPillWindow? = null
    private fun pill(grid: KeyGridView) = wayPill ?: WayPillWindow(grid).also { wayPill = it }

    /** Shown once, never again: an empty file of its own, so saving a setting (Settings runs apart from the keyboard) can't undo it. */
    private fun note(name: String) = java.io.File(filesDir, name)

    /** Where the quick switch goes from here, for the tips; null when it goes nowhere, or this controller lacks a button for it. */
    private fun nextWay(): WayToType? {
        val pad = JobHints.controller
        val map = if (twoStick) settings.twoStickMapFor(pad) else settings.jobMapFor(pad)
        if (map.buttonsFor(Combo.SWITCH_WAY).toList().any { it == null || it in ButtonRoles.missing(pad) || it in STICK_CLICKS && !Controls.of(this, settings).sticks }) return null
        return WayToType.next(this, settings, pad).takeIf { it != WayToType.now(this, settings, pad) }
    }

    /** Two sticks: the D-pad's presses since something was typed. Several in a row is someone moving the old way: the first-time row comes back, once. */
    private var dpadRun = 0
    private fun countDpad() {
        if (++dpadRun != DPAD_LOST || gridView?.teachHalves != false) return
        if (runCatching { note(FirstTips.TWO_STICKS_AGAIN).createNewFile() }.getOrDefault(false)) gridView?.teachHalves = true
    }

    /** Shift held + Change size: Normal, Split, Two sticks, round again, past what can't be used here. Saved, like the cards in Settings. */
    private fun switchWay() {
        val grid = gridView ?: return
        r2UsedAsModifier = true
        val saved = KeyboardSettings.load(this)
        val usable = WayToType.usable(this, saved, JobHints.controller)
        val now = WayToType.now(this, saved, JobHints.controller)
        val next = WayToType.next(this, saved, JobHints.controller)
        if (next == now) feedback.back() else {
            if (next == WayToType.NORMAL) feedback.off() else feedback.on()
            switchingWay = true
            settings = next.on(saved)
            settings.save(this)
            grid.applySettings(settings.forControls(Controls.of(this, settings)))
        }
        pill(grid).show(next, usable, settings.activeAccent)
    }

    // =====================================================================
    // D-PAD, STICK AND TRIGGERS (joystick signals)
    // =====================================================================
    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (gridView == null || !isInputViewShown) return false
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK)) return false
        motionDeviceId = event.deviceId
        followTwoStick()
        if (event.action == MotionEvent.ACTION_MOVE) {
            val right = rightAxesFor(event)
            // Android bundles joystick samples into one event per screen frame. A quick D-pad or trigger tap can
            // start and end inside one bundle, so every sample is read in order, not just the last one: otherwise
            // fast taps went missing and the highlight seemed to lag behind the D-pad (forevernolv, 1.2 post)
            for (i in 0 until event.historySize) {
                readTriggers({ a -> event.getHistoricalAxisValue(a, i) })
                readDirections({ a -> event.getHistoricalAxisValue(a, i) }, event.getHistoricalEventTime(i), right)
            }
            readTriggers({ a -> event.getAxisValue(a) })
            readDirections({ a -> event.getAxisValue(a) }, event.eventTime, right)
            if (settings.rightStick && !twoStick) readRightStick(event)
        }
        // Claim every joystick sample. If any slipped through, Android would turn
        // it into its own D-pad presses and the highlight would jump twice.
        return true
    }

    /** One joystick sample: [axis] reads an axis's value at that moment. */
    private fun readTriggers(axis: (Int) -> Float) {
        val lt = max(axis(MotionEvent.AXIS_LTRIGGER), axis(MotionEvent.AXIS_BRAKE))
        val rt = max(axis(MotionEvent.AXIS_RTRIGGER), axis(MotionEvent.AXIS_GAS))
        if (!leftTriggerDown && lt > TRIGGER_PRESS) {
            leftTriggerDown = true
            triggerRole(KeyEvent.KEYCODE_BUTTON_L2, true)
        } else if (leftTriggerDown && lt < TRIGGER_RELEASE) {
            leftTriggerDown = false
            triggerRole(KeyEvent.KEYCODE_BUTTON_L2, false)
        }
        if (!rightTriggerDown && rt > TRIGGER_PRESS) {
            rightTriggerDown = true
            triggerRole(KeyEvent.KEYCODE_BUTTON_R2, true)
        } else if (rightTriggerDown && rt < TRIGGER_RELEASE) {
            rightTriggerDown = false
            triggerRole(KeyEvent.KEYCODE_BUTTON_R2, false)
        }
    }

    private fun readDirections(axis: (Int) -> Float, time: Long, right: IntArray?) {
        if (twoStick) return readTwoStick(axis, time, right)
        val stickChanged = stick.update(axis(MotionEvent.AXIS_X), axis(MotionEvent.AXIS_Y), time)
        val hx = hatValue(axis(MotionEvent.AXIS_HAT_X))
        val hy = hatValue(axis(MotionEvent.AXIS_HAT_Y))
        val hatChanged = hx != hatDx || hy != hatDy
        hatDx = hx
        hatDy = hy
        if (!stickChanged && !hatChanged) return
        when {
            hatDx != 0 || hatDy != 0 -> startNav(hatDx, if (hatDx != 0) 0 else hatDy, fromStick = false)
            stick.dx != 0 || stick.dy != 0 -> startNav(stick.dx, stick.dy, fromStick = true)
            else -> stopNav()
        }
    }

    // =====================================================================
    // TWO-STICK TYPING: each stick moves the highlight of its own half, and the D-pad takes over the text cursor
    // =====================================================================
    private fun readTwoStick(axis: (Int) -> Float, time: Long, right: IntArray?) {
        val hx = hatValue(axis(MotionEvent.AXIS_HAT_X))
        val hy = hatValue(axis(MotionEvent.AXIS_HAT_Y))
        if (hx != hatDx || hy != hatDy) {
            hatDx = hx; hatDy = hy
            if (hx != 0 || hy != 0) startDpad(hx, if (hx != 0) 0 else hy) else stopDpad()
        }
        readHalf(false, axis(MotionEvent.AXIS_X), axis(MotionEvent.AXIS_Y), time)
        if (right == null) return
        val x = axis(right[0]); val y = axis(right[1])
        // As for the text cursor: it counts once it has been seen at rest
        if (rightArmed) readHalf(true, x, y, time) else if (abs(x) < 0.2f && abs(y) < 0.2f) rightArmed = true
    }

    /** One stick's sample: it points at a key, or steps from key to key (also through the accents, and on pages without halves). */
    private fun readHalf(right: Boolean, x: Float, y: Float, time: Long) {
        val grid = gridView ?: return
        val half = if (right) rightHalf else leftHalf
        half.x = x; half.y = y
        if (!settings.twoStickPoint || !grid.hasHalves) return stepHalf(right, x, y, time)
        val picking = grid.picksAccent(right)
        if (picking != half.picking) {
            // The stick is still pushed at the letter whose accents just opened: from here on, only what it moves by counts
            half.picking = picking
            half.fromX = x; half.fromY = y
            half.steps.reset(); half.repeater.stop()
        }
        if (picking) stepHalf(right, x - half.fromX, y - half.fromY, time) else grid.aim(right, x, y)
    }

    private fun stepHalf(right: Boolean, x: Float, y: Float, time: Long) {
        val half = if (right) rightHalf else leftHalf
        if (!half.steps.update(x, y, time)) return
        val dx = half.steps.dx; val dy = half.steps.dy
        if (dx == 0 && dy == 0) half.repeater.stop()
        else repeatStick(half.repeater, half.steps) { gridView?.steer(right, dx, dy) }
    }

    /** The D-pad: in two-stick it moves the text cursor, except where there's something to choose (accents, the clipboard, the number pad). */
    private fun startDpad(dx: Int, dy: Int) {
        val grid = gridView ?: return
        if (!twoStick || !grid.hasHalves || grid.isAccentsOpen()) return startNav(dx, dy, fromStick = false)
        if (dx == rightDx && dy == rightDy) return              // some controllers send the D-pad twice, as buttons and as a signal
        startRightStick(dx, dy)
        countDpad()
    }
    private fun stopDpad() {
        stopNav()
        if (twoStick) stopRightStick()
    }

    // =====================================================================
    // RIGHT STICK: the text cursor
    // Sideways = move the cursor (like LB / RB, further = faster; hold RT for whole words).
    // Up / down = a line up or down in long text, otherwise jump to the start or end.
    // In select mode it grows the selection, just like LB / RB.
    // =====================================================================

    /** Which two axes this controller's right stick is on ([ButtonRoles.rightStick]). No right stick found = it simply stays off. */
    private fun rightAxesFor(event: MotionEvent): IntArray? {
        rightAxesForCheck?.let { return it }
        val device = event.device ?: return null
        if (device.id == rightAxesDevice) return rightAxes
        rightAxes = ButtonRoles.rightStick(device)
        rightAxesDevice = device.id
        rightArmed = false
        return rightAxes
    }
    /** For a check: the axes of a pretend controller's right stick. */
    internal var rightAxesForCheck: IntArray? = null

    private fun readRightStick(event: MotionEvent) {
        val axes = rightAxesFor(event) ?: return
        val x = event.getAxisValue(axes[0])
        val y = event.getAxisValue(axes[1])
        // Safety: only start listening once the stick has been seen resting in the middle,
        // so an axis that sits off-centre (a trigger on an odd controller) never moves anything.
        if (!rightArmed) {
            if (abs(x) < 0.2f && abs(y) < 0.2f) rightArmed = true
            return
        }
        if (!rightStick.update(x, y, SystemClock.uptimeMillis())) return
        if (rightStick.dx == 0 && rightStick.dy == 0) stopRightStick()
        else startRightStick(rightStick.dx, rightStick.dy)
    }

    private val rightTick = object : Runnable {
        override fun run() {
            rightStep()
            rightSteps++
            // Sideways and multi-line up / down repeat; a jump to the start or end happens once
            if (rightDy != 0 && !multiLine()) return
            // The D-pad (two-stick) can't be pushed lightly: it keeps the pace of the cursor buttons it stands in for
            if (twoStick) { handler.postDelayed(this, max(CURSOR_FASTEST_MS, CURSOR_START_MS - rightSteps * 8L)); return }
            val pace = RIGHT_SLOWEST_MS - (RIGHT_SLOWEST_MS - RIGHT_FASTEST_MS) * rightStick.strength
            handler.postDelayed(this, max(RIGHT_FASTEST_MS, (pace * 0.94.pow(rightSteps)).toLong()))
        }
    }

    private fun startRightStick(dx: Int, dy: Int) {
        gridView?.commitAccents()
        stopRightStick()
        rightDx = dx
        rightDy = dy
        rightSteps = 0
        rightStep()                                     // the first step is instant
        if (dy == 0 || multiLine()) handler.postDelayed(rightTick, RIGHT_DELAY_MS)
    }

    private fun stopRightStick() {
        handler.removeCallbacks(rightTick)
        rightDx = 0
        rightDy = 0
    }

    private fun rightStep() {
        enterHold.other()
        val ic = currentInputConnection ?: return
        // Up and down in a multi-line box: at the very start or end, the app would move its focus away
        if (rightDx == 0 && !selecting && multiLine() && atTextEdge(rightDy)) return
        if (rightDx != 0 && !selecting && atTextEdge(rightDx)) return
        feedback.move()
        when {
            // In two-stick Shift can be the left stick's own click, under the D-pad's thumb: Symbols held jumps a word too
            rightDx != 0 -> if (r2Held || (twoStick && ltHeld)) {
                if (r2Held) r2UsedAsModifier = true else ltUsed = true
                jumpWord(rightDx)
            } else moveCursor(rightDx)
            selecting || !multiLine() -> {
                // Grow the selection to, or jump the cursor to, the start or the end
                val end = if (rightDy < 0) 0 else TextOps.textLength(ic, selStart, selEnd)
                if (selecting) {
                    movingEnd = end
                    ic.setSelection(min(anchor, end), max(anchor, end))
                } else ic.setSelection(end, end)
            }
            else -> sendDownUpKeyEvents(if (rightDy < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN)
        }
    }

    private fun multiLine(): Boolean =
        (currentInputEditorInfo?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0

    private fun hatValue(v: Float) = if (v > 0.5f) 1 else if (v < -0.5f) -1 else 0

    /** One move right away, a pause, then repeats that gently speed up. */
    private fun startNav(dx: Int, dy: Int, fromStick: Boolean) {
        if (dx == navDx && dy == navDy && navRepeater.isRunning) return
        navDx = dx
        navDy = dy
        if (fromStick) return repeatStick(navRepeater, stick) { gridView?.moveFocus(dx, dy) }
        enterHold.other()
        val base = Design.dpadRepeat(settings.dpadSpeed).toFloat()
        navRepeater.start(Design.dpadDelay(settings.dpadSpeed), { n -> max((base * 0.5f).toLong(), (base * 0.92.pow(n)).toLong()) }) {
            gridView?.moveFocus(dx, dy)
        }
    }

    /**
     * A stick works like a gas pedal: a light push repeats gently, a full push at the chosen Stick speed.
     * The D-pad repeats at its own steady pace (D-pad speed).
     */
    private fun repeatStick(repeater: Repeater, stick: StickDirection, step: () -> Unit) {
        repeater.start(Design.stickDelay(settings.stickSpeed), { n ->
            val interval = Design.stickRepeat(settings.stickSpeed) * (STICK_LIGHT_PUSH - (STICK_LIGHT_PUSH - 1f) * stick.strength)
            max((interval * 0.5f).toLong(), (interval * 0.92.pow(n)).toLong())
        }) { step() }
    }

    private fun stopNav() {
        navRepeater.stop()
        navDx = 0
        navDy = 0
    }

    private companion object {
        /** The Settings row the microphone opens when there's no voice app yet. */
        const val VOICE_ROW = "Voice typing"
        /** Same key as ClipDescription.EXTRA_IS_SENSITIVE, spelled out so it also works before Android 13. */
        private const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"

        // Navigation timing
        // Speed: the first step is always instant; these only set how soon a held
        // direction starts repeating and how fast it goes.
        // Medium matches the D-pad. These are the speeds at a full push.
        /** A light stick push repeats this many times slower than a full push. */
        const val STICK_LIGHT_PUSH = 1.7f

        // Right stick: the text cursor. Repeats speed up the further you push.
        const val RIGHT_DELAY_MS = 230L
        const val RIGHT_SLOWEST_MS = 150L
        const val RIGHT_FASTEST_MS = 30L

        /** How long after typing the keyboard checks the app's text (capitals, TV line). */
        const val SYNC_DELAY_MS = 24L
        /** A word, then . ! or ? and at least one space, right before the cursor. */
        val SENTENCE_END = Regex("""\w[.!?]+[\s]+$""")

        // Hold-to-delete curve
        const val DELETE_DELAY_MS = 320L
        const val DELETE_START_MS = 100L
        const val DELETE_FASTEST_MS = 50L
        const val DELETE_WORDS_AFTER = 20
        const val DELETE_WORD_MS = 160L

        // Hold L1 / R1
        const val CURSOR_DELAY_MS = 300L
        const val CURSOR_START_MS = 90L
        const val CURSOR_FASTEST_MS = 45L

        const val TRIGGER_PRESS = 0.45f
        const val TRIGGER_RELEASE = 0.3f
        const val TRIGGER_DEDUPE_MS = 80L
        const val DPAD_LOST = 4
        /** Shift let go sooner than this is a tap, later it was only a look. */
        const val SWAP_TAP_MS = 400L
        const val DOUBLE_PRESS_MS = 350L
        const val PREVIEW_CHARS = 60
        const val SIZE_COUNT = 3          // Normal, Large, Largest

        val HANDLED_KEYS = setOf(
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_Y,
            KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_SELECT,
            KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_START,
            KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.KEYCODE_DPAD_CENTER
        )

        /** Every button that does something here at once: while Enter is held to send, they put its new line in first. */
        val PRESSES = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1,
            KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR,
            JobMap.LEFT_HALF, JobMap.RIGHT_HALF
        )

        /** The buttons that work the accents while they're open. Everything else types what's showing first. */
        val ACCENT_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BACK
        )

        /** Word suggestions: how far back to look for the word being typed. */
        const val WORD_LOOKBACK = 40
        val WORD_END = Regex("""[\p{L}'’]+$""")
        val LONE_I = Regex("""i(['’](m|ll|d|ve))?""")
        val TIDY_MARKS = setOf(".", ",", "!", "?")
    }
}

/** The keyboard's own first tips: a small file for each says it has been learnt (Settings, another process, deletes them for a second go). */
internal object FirstTips {
    const val TWO_STICKS = "two_sticks_learnt"
    const val TWO_STICKS_AGAIN = "two_sticks_reminded"
    /** Fewer keys: as many dots as the keyboard has opened with its reminder. */
    const val FEWER_KEYS = "fewer_keys_seen"
    const val OPENINGS = 3
    val ALL = listOf(TWO_STICKS, TWO_STICKS_AGAIN, FEWER_KEYS)
}
