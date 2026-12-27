package com.example.gridime

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.os.SystemClock
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The on-screen keyboard: draws the grid, moves the highlight, reports key presses. */
class KeyGridView(context: Context) : View(context) {

    interface Listener {
        fun onText(text: String)
        fun onDelete()
        fun onEnter()
        /** Enter goes down, held by [by]: true when this box waits for the let-go (hold Enter to send, [EnterHold]). */
        fun onEnterDown(by: HeldBy): Boolean = false
        /** What [by] held is let go, or taken away ([cancelled]). */
        fun onLetGo(by: HeldBy, cancelled: Boolean = false) {}
        /** A finger comes down, before anything it does. */
        fun onTouchDown() {}
        fun onTool(tool: Tool)
        /** A tool key held (with A or a finger): only the settings key has a hold, the keyboard picker. */
        fun onToolHold(tool: Tool) {}
        fun onClip(index: Int)
        /** A word suggestion was taken: replace the word being typed with it, plus a space. */
        fun onWord(word: String) {}
        /** Swap the [expected] text just before the cursor for [replacement]. False if it isn't there any more. */
        fun onReplaceLast(expected: String, replacement: String): Boolean = false
    }

    var listener: Listener? = null
    var feedback: Feedback? = null

    /**
     * Tour and What's new only: which button the keyboard just "used", so the device picture can
     * light it. [held] = true / false while a button is held and let go, null for a quick press.
     */
    var onDemoInput: ((key: String, held: Boolean?) -> Unit)? = null

    private fun demoMove(dx: Int, dy: Int) {
        val key = when {
            dx > 0 -> "Dright"
            dx < 0 -> "Dleft"
            dy < 0 -> "Dup"
            dy > 0 -> "Ddown"
            else -> return
        }
        onDemoInput?.invoke(key, null)
    }

    // =====================================================================
    // SIZES
    // =====================================================================
    private val dp = resources.displayMetrics.density
    /** Normal, Large, Largest. (TV use is TV mode, below: not a bigger size.) */
    private val sizeScales = floatArrayOf(1f, 1.2f, 1.4f)
    private var sizeLevel = 0
    /** Normal, Large or Largest (0 to 2): the tour's window measures for it. */
    fun shownSizeLevel() = sizeLevel
    /**
     * Shrinks the keyboard on short screens (small 4:3 handhelds, split screen) so it
     * never covers more than [MAX_SCREEN_SHARE] of the height. 1 = no shrinking needed.
     */
    internal var fit = 1f; private set
    /** Previews (the tour): when the view is narrower than the real keyboard, scale everything down with it. */
    var keepProportions = false
        set(v) { field = v; requestLayout() }
    /**
     * The tour's window sets the keyboard's size directly: one scale for the keys, letters and hints,
     * with the width chosen to match (see TutorialActivity's StagePanel). 0 = not set.
     */
    var previewFit = 0f
        set(v) { if (field != v) { field = v; requestLayout() } }
    /** The strip at the very bottom Android draws its thin home line on, in pixels (0: none, or Android keeps the keyboard clear of it itself). No key goes there. */
    var systemBottom = 0
        set(v) { if (v != field) { field = v; requestLayout(); invalidate() } }
    /** The keyboard's height at scale 1 (the number row adds its own). */
    fun previewUnitHeightPx(level: Int = sizeLevel) = (designHeightDp() + (if (settings.numberRow) NUM_ROW_DP + NUM_ROW_GAP_DP else 0f)) * dp * sizeScales[level]
    /** The keyboard's width at scale 1 in the tour: always [PREVIEW_ASPECT] times the letters' height, so keys keep one pleasant shape. */
    fun previewUnitWidthPx(level: Int = sizeLevel) = PREVIEW_ASPECT * DESIGN_HEIGHT_DP * dp * sizeScales[level]

    /** The TV line's hint while nothing is typed: "controller", or "remote" when that's what you hold. */
    var placeholder = "Type with your controller"
        set(v) { field = v; invalidate() }
    private val scale get() = sizeScales[sizeLevel] * fit
    private fun u(v: Float) = v * dp * scale          // design units -> pixels at this size
    /** Pixels per design unit at this size (the tour draws its loop line along the TV panel with it). */
    internal fun unitForCheck() = u(1f)

    /** The keyboard's height at scale 1 in dp: [DESIGN_HEIGHT_DP], less the key row Lean keys takes off when it has only three. */
    private fun designHeightDp(): Float {
        val rows = leanRows ?: return DESIGN_HEIGHT_DP
        return DESIGN_HEIGHT_DP - (4 * Design.KEY_DP + 3 * Design.SPACE_XS) + (rows * Design.KEY_DP + (rows - 1) * Design.SPACE_XS)
    }
    /** For the checks: the keyboard's height at scale 1 in dp. */
    internal fun designHeightDpForCheck() = designHeightDp()

    private val toolHeight get() = u(26f)
    private val keyHeight get() = u(Design.KEY_DP)
    private val gap get() = u(Design.SPACE_XS)
    private val edge get() = u(EDGE_DP)
    /** Corner badges share the key corner's centre (nested corners), never closer than 3 units to the edge. */
    private val badgeInset get() = u(max(3f, settings.keyShape.radiusDp - BADGE_RADIUS_DP))
    private val corner get() = u((look?.shape ?: settings.keyShape).radiusDp)
    /** A retro theme's console look (null for the others, and on the see-through theme). */
    private var look: RetroLook? = null
    private val maxWidth = 1000f * dp                  // keys stop stretching on very wide screens

    // =====================================================================
    // APPEARANCE (filled in by applySettings)
    // =====================================================================
    private var settings = KeyboardSettings()
    private var colBackground = Color.BLACK
    private var colKey = Color.DKGRAY
    private var colSpecialKey = Color.DKGRAY
    private var colAccent = Color.BLUE
    private var colAccentSoft = Color.BLUE
    private var colGlow = Color.BLUE
    /** What sits behind the keys for contrast maths: the background, or black for the Clear theme. */
    private var colBackdrop = Color.BLACK
    private var colEdge = 0                  // key borders (Outline and Clear themes), 0 = none
    private var specials: Map<KeyType, Int> = emptyMap()   // special keys with a colour of their own (retro themes)
    private var clear = false
    private var chipFill = Contrast.withAlpha(Color.WHITE, Design.ALPHA_FAINT)
    private var chipEdge = Contrast.withAlpha(Color.WHITE, Design.ALPHA_FAINT_STRONG)

    private val badges = BadgePainter(dp)
    /**
     * Its hint badges show the buttons the job map put each job on (JobMap): the real keyboard, the preview in Settings,
     * the tour and What's new all set this. The map is the one of the controller in hand (JobHints), and the badges
     * change in the same frame when it does.
     */
    var followsRemap = false
        set(v) { field = v; followJobMap(settings) }
    private val mapChanged: () -> Unit = {
        if (refreshTwoStick()) requestLayout()
        followJobMap(settings)
        if (settings.leanKeys && buildPages()) requestLayout()       // Lean keys follows the buttons in hand
        else if (settings.leanKeys) { clampFocus(); skipGap(0) }
        invalidate()
    }

    private fun followJobMap(s: KeyboardSettings) {
        val map = if (twoStickOn) s.twoStickMapFor(JobHints.controller) else s.jobMapFor(JobHints.controller)
        badges.shownAs = map.takeIf { followsRemap && !it.isDefault }?.let { m -> { b: ControllerButton -> m.shownButton(b) } } ?: { it }
    }

    /** A button this controller or handheld hasn't got is never named; a job that moved to another button is. */
    private fun there(b: ControllerButton) = badges.shownAs(b).let { (settings.hasSticks || !it.isStick) && ButtonRemap.KEYS[it] !in ButtonRoles.missing(JobHints.controller) }
    internal fun badgeForCheck(b: ControllerButton) = there(b)

    override fun onAttachedToWindow() { super.onAttachedToWindow(); JobHints.listen(mapChanged) }
    override fun onDetachedFromWindow() { JobHints.unlisten(mapChanged); finishLight(); liftKeys(); super.onDetachedFromWindow() }

    /** The tool strip: word suggestions take the place of Cut / Copy / Paste while a word is being typed. */
    /** The microphone comes from the settings alone, so every keyboard drawn (the real one, Settings' preview, the tour)
     *  shows the same top row: a preview must always look like the keyboard you'll get (Emre, 7 Nov). */
    val voiceAvailable get() = settings.voiceKey
    /** Checks: the top row's tools, left to right (the preview must match the real keyboard). */
    internal fun toolsForCheck(): List<Tool?> = toolRow.map { it.tool }
    private val toolRow: List<Key> get() = Layouts.toolRow(settings.selectAllButton, if (showWords) words else emptyList(), splitOn, voiceAvailable,
        if (toolsOnColumns) settings.language.columns else 0)
    /** The top row stands on the letters' columns wherever "Copy" (with its icon, when icons and words show) fits one without shrinking. */
    private val toolsOnColumns: Boolean get() {
        if (columnsOf !== settings || columnsWidth != width || columnsScale != scale || columnsMode != (if (splitOn) 1 else if (tv) 2 else 0) + 3 * toolStyle) {
            columnsOf = settings; columnsWidth = width; columnsScale = scale; columnsMode = (if (splitOn) 1 else if (tv) 2 else 0) + 3 * toolStyle
            val column = (if (splitOn) splitUnitFor(width.toFloat()) else contentWidth() / Layouts.UNITS) * Layouts.UNITS / settings.language.columns
            columnsFit = column >= u(if (toolStyle == 2) TOOL_COLUMN_ICON_DP else TOOL_COLUMN_DP)
        }
        return columnsFit
    }
    /** The columns the tools stand on when the keyboard isn't split (0: none), for parting from there. */
    private val joinedColumns get() = settings.language.columns.takeIf { contentWidth() / it >= u(if (toolStyle == 2) TOOL_COLUMN_ICON_DP else TOOL_COLUMN_DP) } ?: 0
    private var columnsOf: KeyboardSettings? = null
    private var columnsWidth = 0
    private var columnsScale = 0f
    private var columnsMode = 0
    private var columnsFit = false
    private var letterRows = Layouts.letterRows(KeyLayout.GRID)
    // The symbols page, with the numbers on its first line or with the symbols that have no other place
    private var numbersPage = Layouts.symbolRows(KeyLayout.GRID)
    private var extrasPage = numbersPage
    /** A tap on Shift's button (or its key there) swapped the line; leaving the page puts the numbers back. */
    private var more = false
    /** Holding Shift shows the other line for as long as it's held, like capitals on the letters. The number row shows both already. */
    private val symbolRows: List<List<Key>> get() = if (!settings.numberRow && more != heldShift) extrasPage else numbersPage
    // Lean keys: how many rows of full keys this box's pages have (3 when every page folds, else 4; null: not lean).
    // Every page of the box keeps it, so the keyboard never jumps; a key is never shorter than a normal one.
    private var leanRows: Int? = null
    /** Lean keys, web boxes: the width (in units) a one-column ".com" key needs to read at the smallest text size on this screen and size (0 until laid out). */
    private var leanEndingMin = 0f

    /**
     * What a ".com" key needs to be read at [Design.TYPE_MIN]: its word, a little clear each side. Worked out for the right-hand
     * window in Split (the other window's keys are never narrower), in units of the keyboard's width.
     */
    private fun endingMinUnits(): Float {
        if (width <= 0 || !settings.leanKeys) return 0f
        val p = Paint(textPaint).apply { textSize = u(Design.TYPE_MIN) }
        applyFont(p, 400 + settings.letterWeight * 25)
        val stroke = if (customFont == null) settings.letterWeight * 0.1f * dp * scale else 0f
        val needPx = p.measureText(Layouts.WEB_ENDING) + stroke + 2 * u(LABEL_SIDE_DP) + gap
        val unitPx = if (splitOn) splitUnit else contentWidth() / Layouts.UNITS
        return if (unitPx > 0f) needPx / unitPx else 0f
    }

    private var hiddenNow = emptySet<KeyType>()
    /** The keys Lean keys leaves off now: those whose job a button of the controller in hand does right now. */
    private fun leanHidden(): Set<KeyType> {
        if (!settings.leanKeys) return emptySet()
        val modes = Modes(leanKeys = true, tvMode = tv)
        val missing = ButtonRoles.missing(JobHints.controller)
        val map = if (twoStickOn) settings.twoStickMapFor(JobHints.controller) else settings.jobMapFor(JobHints.controller).forMode(modes)
        return hiddenKeys(map, modes) { it !in missing && (settings.hasSticks || it !in STICK_CLICKS) }
    }

    /**
     * Builds the letters and symbols pages for the settings, field and map now. True when the keyboard's height changed.
     * Lean keys: when the keys left over fit the free ends of row 3 on every page of this box, the box has three rows
     * (a web address or email box too: its "/" or "@" and ".com" and "." fit there, see [Layouts.leanWeb]);
     * a box that can't fold (the number pad, a layout or a remap that keeps Shift or Delete) keeps four rows of normal
     * keys instead of squeezing the keys.
     */
    private fun buildPages(): Boolean {
        val before = leanRows
        val kind = if (settings.smartKeys) field else FieldKind.TEXT
        val letters = Layouts.letterRows(settings.layout, settings.language, kind)
        val hidden = leanHidden(); hiddenNow = hidden
        val (symbols, extras) = listOf(false, true).map { Layouts.symbolRows(settings.layout, settings.language, settings.numberRow, more = it, swapKey = KeyType.SHIFT !in hidden) }
        if (hidden.isEmpty()) {
            letterRows = letters; numbersPage = symbols; extrasPage = extras; leanRows = null
        } else {
            val column = Layouts.UNITS / settings.language.columns
            leanEndingMin = endingMinUnits()
            val three = !numeric && Layouts.lean(letters, hidden, column).folded && Layouts.lean(symbols, hidden, symbols = true).folded
            Layouts.lean(letters, hidden, column, fold = three, endingMin = leanEndingMin).let { letterRows = it.rows }
            numbersPage = Layouts.lean(symbols, hidden, fold = three, symbols = true).rows
            extrasPage = Layouts.lean(extras, hidden, fold = three, symbols = true).rows
            leanRows = if (three) 3 else 4
        }
        return before != leanRows
    }

    fun applySettings(s: KeyboardSettings) {
        ButtonRoles.apply(s)
        followJobMap(s)
        toolStyle = s.toolStyle
        val layoutChanged = s.layout != settings.layout || s.language != settings.language || s.smartKeys != settings.smartKeys ||
            s.selectAllButton != settings.selectAllButton || s.numberRow != settings.numberRow || s.split != settings.split ||
            s.leanKeys != settings.leanKeys || s.twoStick != settings.twoStick
        val heightChanged = s.numberRow != settings.numberRow || s.split != settings.split
        resetAccents()
        // Highlight motion doesn't matter here (Instant is about the highlight, and a theme is only picked in Settings); Android's Remove animations does
        val oldLook = if (s.toneIndex != settings.toneIndex && (solidBehind != 0 || !clear && !s.tone.clear) && opening == 1f && isShown && width > 0 && !quiet && spreads && ValueAnimator.areAnimatorsEnabled()) {
            val began = SystemClock.uptimeMillis(); picture().also { spreads = SystemClock.uptimeMillis() - began < Design.LIGHT_SLOW_PICTURE } } else null
        val oldGrounds = grounds()
        val parts = s.split != settings.split && spreads && !quiet && !s.tone.clear && s.toneIndex == settings.toneIndex && !tv && s.tvMode == settings.tvMode &&
            isShown && width > 0 && ValueAnimator.areAnimatorsEnabled()
        settings = s
        if (parts) part(s.split) else if (closing || partAnim != null) settlePart()
        val tone = s.tone
        clear = tone.clear
        if (clear) {
            // See-through: 0 = a dark veil behind the keys, 10 = fully clear.
            // The keys keep a dark tint at every level, so white letters stay readable on anything.
            val t = s.seeThrough.coerceIn(0, 10) / 10f
            colBackground = Contrast.withAlpha(Color.BLACK, ((1f - t) * Design.CLEAR_VEIL * 255).roundToInt())
            colKey = Contrast.withAlpha(Color.BLACK, ((Design.CLEAR_KEY - Design.CLEAR_KEY_FADE * t) * 255).roundToInt())
            colSpecialKey = Contrast.withAlpha(Color.BLACK, ((Design.CLEAR_SPECIAL - Design.CLEAR_KEY_FADE * t) * 255).roundToInt())
            colBackdrop = Color.BLACK
        } else {
            colBackground = tone.background
            colKey = tone.key
            colSpecialKey = tone.special
            colBackdrop = tone.background
        }
        colEdge = tone.edge
        specials = if (clear) emptyMap() else tone.specials
        look = if (clear) null else tone.look
        val chipInk = Contrast.inkFor(colBackdrop)
        // See-through: chips sit on the app behind, which may be white, so they get the special keys' dark tint
        chipFill = if (clear) colSpecialKey else Contrast.withAlpha(chipInk, Design.ALPHA_FAINT)
        chipEdge = Contrast.withAlpha(chipInk, Design.ALPHA_FAINT_STRONG)
        // The highlight must stand out (3:1) on this theme's keys and background: deepened on Light
        // A retro theme's own highlight is chosen for its keys (3:1 on them), so it's used exactly as designed
        val own = s.tone.ownHighlight != null && s.themeHighlight
        colAccent = if (clear || own) s.activeAccent else Contrast.accentOn(s.activeAccent, colKey, colSpecialKey, colBackground)
        colAccentSoft = Contrast.withAlpha(colAccent, Design.ALPHA_TINT_SOFT)
        colGlow = Contrast.withAlpha(colAccent, Design.ALPHA_TINT_GLOW)
        // A retro theme's button shapes only when you ask for them: the icons you picked say which real button to press
        badges.style = s.shownButtonStyle
        val twoHeight = refreshTwoStick()
        val leanHeight = buildPages() || twoHeight
        if (!s.wordSuggestions) words = emptyList()
        if (layer == Layer.NUMPAD && !numeric) layer = Layer.LETTERS     // smart keys just turned off
        val level = s.sizeLevel.coerceIn(0, sizeScales.lastIndex)
        val sizeChanged = level != sizeLevel
        if (sizeChanged) sizeLevel = level
        if (sizeChanged || heightChanged || leanHeight) requestLayout()
        badges.scale = scale
        if (layoutChanged || sizeChanged) preferredCentre = null
        focusReady = false
        eachFocus { settle() }           // the highlight was on a key Lean keys just took off: it moves to the nearest one
        if (spreads) oldLook?.let { spreadFrom(it, oldGrounds) }
        if (comboFade > 0f || teachFade > 0f) wayNext = nextWay?.invoke()          // the way changed with the tips still up
        invalidate()
    }

    // =====================================================================
    // PAINTS AND FONTS
    // =====================================================================
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    // Retro materials (1.3). Each shader is made once and moved onto a key with a matrix, so drawing allocates nothing.
    private val grainPaint = Paint().apply {
        val n = Design.RETRO_GRAIN_TILE; val rnd = java.util.Random(7)       // fixed seed: the same speckle every time
        val px = IntArray(n * n) { val v = rnd.nextGaussian(); if (v > 0) Contrast.withAlpha(Color.WHITE, (v * 90).toInt().coerceAtMost(255)) else Contrast.withAlpha(Color.BLACK, (-v * 120).toInt().coerceAtMost(255)) }
        shader = android.graphics.BitmapShader(android.graphics.Bitmap.createBitmap(px, n, n, android.graphics.Bitmap.Config.ARGB_8888),
            android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
    }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = android.graphics.LinearGradient(0f, 0f, 0f, 1f, intArrayOf(Color.WHITE, Design.RETRO_WHITE_CLEAR), floatArrayOf(0f, 1f), android.graphics.Shader.TileMode.CLAMP)
    }
    private val jewelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = android.graphics.RadialGradient(0f, 0f, 1f, intArrayOf(Contrast.withAlpha(Color.WHITE, Design.RETRO_JEWEL_GLOW), Contrast.withAlpha(Color.WHITE, Design.RETRO_JEWEL_GLOW / 3), Design.RETRO_WHITE_CLEAR),
            floatArrayOf(0f, 0.55f, 1f), android.graphics.Shader.TileMode.CLAMP)
    }
    private val materialMatrix = android.graphics.Matrix()
    private val faceRect = RectF()
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val fontRegular = Typeface.create("sans-serif", Typeface.NORMAL)
    private val fontMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val fontHyperlegible by lazy { runCatching { resources.getFont(R.font.atkinson_next) }.getOrNull() }
    private val fontInter by lazy { runCatching { resources.getFont(R.font.inter) }.getOrNull() }
    private val fontRounded by lazy { runCatching { resources.getFont(R.font.mplus_rounded) }.getOrNull() }

    private val customFont: Typeface?
        get() = if (look?.rounded == true) fontRounded else when (settings.font) {
            FontChoice.HYPERLEGIBLE -> fontHyperlegible
            FontChoice.INTER -> fontInter
            FontChoice.SYSTEM -> null
        }

    /**
     * Sets the chosen font at a weight (400 regular, 500 medium, 600 semibold).
     *
     * Speed: asking a Paint for a new weight builds a brand-new font every time, and
     * Android then has to re-measure every letter from scratch. That ran for every label
     * on every frame and was the main cause of the highlight lagging. Now each font and
     * weight is built once and kept, so a frame only swaps in a ready-made font.
     */
    private fun applyFont(paint: Paint, weight: Int) {
        lastFontWeight = weight
        paint.fontVariationSettings = null                  // free when it's already empty
        val custom = customFont
        paint.typeface = if (custom != null && custom === fontRounded) custom        // one weight, as designed
        else if (custom != null) weighted(custom, weight)
        else if (weight >= 500) fontMedium else fontRegular
    }

    private var lastFontWeight = 400
    private val weightedFonts = HashMap<Typeface, android.util.SparseArray<Typeface>>()
    private val fontMaker = Paint()

    /** The font at this weight, built the first time it's needed and then reused. */
    private fun weighted(base: Typeface, weight: Int): Typeface {
        val made = weightedFonts.getOrPut(base) { android.util.SparseArray() }
        made.get(weight)?.let { return it }
        fontMaker.fontVariationSettings = null
        fontMaker.typeface = base
        fontMaker.fontVariationSettings = "'wght' $weight"
        val derived = fontMaker.typeface
        return (if (derived != null && derived !== base) derived else buildWeighted(base, weight) ?: base).also { made.put(weight, it) }
    }

    /** Backup route for Android versions where a Paint keeps the weight to itself. */
    private fun buildWeighted(base: Typeface, weight: Int): Typeface? = runCatching {
        val resId = if (base === fontInter) R.font.inter else R.font.atkinson_next
        val font = android.graphics.fonts.Font.Builder(resources, resId)
            .setFontVariationSettings("'wght' $weight")
            .setWeight(weight.coerceIn(1, 1000))
            .build()
        Typeface.CustomFallbackBuilder(android.graphics.fonts.FontFamily.Builder(font).build())
            .setSystemFallback("sans-serif")
            .build()
    }.getOrNull()

    // =====================================================================
    // STATE
    // =====================================================================
    private var layer = Layer.LETTERS
        set(v) { if (v != field) more = false; field = v }
    /** The page showing: a tap on Shift only counts on the page it began on. */
    internal val page: String get() = layer.name
    private var layerBeforeClips = Layer.LETTERS
    private var shiftState = ShiftState.OFF
    /** The tour: whether the next letter comes out as a capital. */
    val shiftOn get() = shiftState != ShiftState.OFF
    /** The tour: numbers and symbols showing. */
    val onSymbols get() = layer == Layer.SYMBOLS
    private var heldShift = false          // R2 is held right now
    /** One highlight: the key it's on, and how it's drawn. There is one, or in two-stick typing one for each half. */
    private class Focus {
        var row = 2                        // row 0 is the tool strip
        var col = 4
        var centre: Float? = null
        val rect = RectF()
        val ghost = RectF(); var ghostAlpha = 0f; var ghostAnim: ValueAnimator? = null
        var glide: ValueAnimator? = null
        var press = 1f; var pressAnim: ValueAnimator? = null
        /** A chunky key: how far down it is (1: on its lip), and what holds it there. */
        var down = 0f; var downBy: HeldBy? = null; var downAt = 0L; var upAnim: ValueAnimator? = null
    }
    private val leftFocus = Focus()
    private val rightFocus = Focus()
    /** The highlight that everything below is about. In two-stick, the half last aimed or typed with. */
    private var at = leftFocus
    private var selRow: Int
        get() = at.row
        set(v) { at.row = v }
    private var selCol: Int
        get() = at.col
        set(v) { at.col = v }
    private var selecting = false
    private var selectedCount = 0
    private var clipPreview: String? = null
    /** A private copy (a password): Paste shows a lock and always six dots, never the words or how long they are. */
    private var clipPrivate = false
    /** What Enter does in this box, as its icon says it. */
    var enterLook = EnterLook.NEW_LINE
        set(v) { if (field != v) { field = v; invalidate() } }
    /** Hold Enter to send: the keyboard service gives it, the Enter key draws it. */
    var enterHold: EnterHold? = null
    val hasEnterKey get() = allRows().any { row -> row.any { it.type == KeyType.ENTER } }
    private var clips: List<String> = emptyList()

    /**
     * Column memory: where you were aiming horizontally when you started moving up
     * or down. Keeps vertical moves on a straight line, so Down then Up always
     * returns to the key you left. Any sideways move forgets it.
     */
    private var preferredCentre: Float?
        get() = at.centre
        set(v) { at.centre = v }

    // =====================================================================
    // TWO-STICK TYPING (1.4): in Split, each stick has its own highlight and never leaves its half
    // =====================================================================
    /** Two-stick typing is at work: it's on, Split is really showing, and the controller in hand can do it. The keyboard service asks this. */
    var twoStickOn = false
        private set
    /** The page has two halves to aim in. The number pad and the clipboard have one highlight, which either stick moves. */
    private val halves get() = twoStickOn && (layer == Layer.LETTERS || layer == Layer.SYMBOLS)

    val hasHalves get() = halves

    /**
     * The first times with two sticks (1.4): the row above the keys says over each half which stick aims and which button
     * types, until each half has typed [LEARN_LETTERS] letters. Only the real keyboard turns it on. It gives way to accents and
     * the Shift tips, and to the tools as soon as a highlight steps up to them, so nothing you can't see is ever pressed.
     */
    var teachHalves = false
        set(v) { field = v; learnt.fill(0); invalidate() }
    /** Each half has typed its letters. */
    var onHalvesLearnt: (() -> Unit)? = null
    private val learnt = IntArray(2)
    private val teachingHalves get() = teachHalves && halves && settings.showHints && leftFocus.row != 0 && rightFocus.row != 0

    /**
     * Fewer keys, the first times (1.4): the same row says which buttons do the keys that aren't there, until Space and Delete have
     * each been pressed, or for a few openings (the service counts them). Two sticks' own line comes first.
     */
    var teachLean = false
        set(v) { field = v; practised.clear(); invalidate() }
    var onLeanLearnt: (() -> Unit)? = null
    private val practised = mutableSetOf<Job>()
    private val teachingLean get() = teachLean && settings.showHints && hiddenNow.isNotEmpty() && !(teachHalves && halves) && !selecting &&
        (layer == Layer.LETTERS || layer == Layer.SYMBOLS) && (if (halves) leftFocus.row != 0 && rightFocus.row != 0 else selRow != 0)
    /** The button for [job] was pressed. */
    fun practise(job: Job) {
        if (!teachLean || teachHalves && halves) return
        practised += job
        if (listOf(Job.SPACE, Job.DELETE).all { it in practised || it.screenKey !in hiddenNow }) { teachLean = false; onLeanLearnt?.invoke() }
    }
    private fun leanChips() = listOf(Job.SPACE to "Space", Job.DELETE to "Delete", Job.ENTER to "Enter", Job.SYMBOLS to "?123", Job.SHIFT to "Shift").filter { there(ButtonRemap.BUTTON_OF.getValue(it.first.defaultButton!!)) }
        .filter { it.first.screenKey in hiddenNow }.map { chip(it.first, it.second) }
    internal fun leanWordsForCheck() = if (teachFade > 0f && leanRow) leanChips().map { c -> c.joinToString(" ") { if (it is HintPart.Badge) badges.shownAs(it.button).name else (it as HintPart.Text).text } } else emptyList()

    private val teaching get() = teachingHalves || teachingLean
    /** What the row says, kept while it fades out: the hidden keys' buttons, or the halves. */
    private var leanRow = false
    private var teachFade = 0f
    private var teachAim = 0f
    private var teachAnim: ValueAnimator? = null
    /** Brings the row in or takes it away when [teaching] has changed (asked for by every frame, so nothing else has to). */
    private fun followTeaching() {
        val to = if (teaching) 1f else 0f
        if (to == 1f) leanRow = !teachingHalves
        if (to == teachAim) return
        teachAim = to; teachAnim?.cancel()
        if (to == 1f) wayNext = nextWay?.invoke()
        if (!ValueAnimator.areAnimatorsEnabled() || opening < 1f || !isShown) { teachFade = to; return }
        teachAnim = ValueAnimator.ofFloat(teachFade, to).apply {
            duration = Design.MOTION_FADE; interpolator = Design.ease(arriving = to == 1f)
            addUpdateListener { teachFade = it.animatedValue as Float; invalidate() }
            start()
        }
    }
    /** The button that types the half at [x], itself: not a job's badge, which would follow the mapping. */
    private fun halfButton(right: Boolean) = ButtonRemap.BUTTON_OF.getValue(JobMap.halfButtons(settings.twoStickPreset)[if (right) 1 else 0])
    internal fun teachingForCheck() = teachFade

    /** The way of typing the quick switch goes to from here, or null when there's none (the keyboard service knows). */
    var nextWay: (() -> WayToType?)? = null
    private var wayNext: WayToType? = null
    private fun wayWords(to: WayToType) = if (to == WayToType.NORMAL) "Back to Normal" else to.label

    /** Works out [twoStickOn] again. True when the keyboard's height changed with it (Lean keys leaves off other keys then). */
    private fun refreshTwoStick(): Boolean {
        val now = settings.twoStick && splitOn && settings.twoStickLacks(JobHints.controller) == null
        if (now == twoStickOn) return false
        resetAccents()
        val row = selRow; val col = selCol
        twoStickOn = now
        if (halves) { eachFocus { home() }; goTo(row, col) }
        focusReady = false
        followJobMap(settings)
        return buildPages().also { eachFocus { settle() }; invalidate() }
    }

    /** Runs [block] about [f], then goes back to the highlight it was about. */
    private inline fun <T> on(f: Focus, block: () -> T): T { val was = at; at = f; try { return block() } finally { at = was } }
    /** Runs [block] for every highlight there is, the one in use last. */
    private inline fun eachFocus(block: () -> Unit) { if (twoStickOn) on(if (at === leftFocus) rightFocus else leftFocus, block); block() }

    /** The keys of [row] this highlight can be on: all of them, or its own half's. */
    private fun reach(row: List<Key>): IntRange {
        if (!halves) return row.indices
        val cut = Layouts.splitIndex(row)
        val mine = if (at === rightFocus) cut..row.lastIndex else 0 until cut
        return if (mine.isEmpty()) row.indices else mine
    }
    /** Whether [row] has a key for this highlight (a half of the top bar can be all empty word places). */
    private fun usable(row: List<Key>) = reach(row).any { row[it].type != KeyType.GAP }

    /** The highlight to its starting key: the middle of the keys, or of its half. */
    private fun home() {
        selRow = homeRow
        selCol = if (halves) allRows()[homeRow].let { r -> reach(r).let { (it.first + it.last) / 2 } } else if (layer == Layer.NUMPAD) 1 else 4
        preferredCentre = null
    }
    /** The highlight to [row], [col]. In two-stick that's the highlight of the half that key is in. */
    private fun goTo(row: Int, col: Int) {
        if (halves) at = allRows().getOrNull(row)?.let { if (col < Layouts.splitIndex(it)) leftFocus else rightFocus } ?: at
        selRow = row; selCol = col; preferredCentre = null
    }
    /** The highlight on a key that's there now, after the keys changed around it. */
    private fun settle() {
        clampFocus()
        skipGap(0)
        if (halves && allRows()[selRow].let { !usable(it) }) home()
    }

    /** One step of a stick: the left or right half's highlight (while the accents are open, their half's stick picks one). */
    fun steer(right: Boolean, dx: Int, dy: Int) {
        val f = if (right) rightFocus else leftFocus
        when {
            !halves -> moveFocus(dx, dy)
            f !== at && accentsBusy -> on(f) { step(dx, dy) }          // the other hand is holding a letter for its accents
            else -> { at = f; moveFocus(dx, dy) }
        }
    }

    /**
     * Pointing: where a stick is pushed is the key, across its half ([x], [y]: -1 to 1). At rest that's the middle.
     * A key keeps the highlight until the stick is clearly past its edge, so a hand that trembles never makes it flicker.
     */
    fun aim(right: Boolean, x: Float, y: Float) {
        if (!halves) return
        val f = if (right) rightFocus else leftFocus
        val push = kotlin.math.hypot(x, y)
        val resting = push < AIM_REST
        // The stick's circle spread over the half's rectangle, so its corners can be reached too
        val spread = if (resting) 0f else push / max(kotlin.math.abs(x), kotlin.math.abs(y)) / AIM_FULL
        val ax = (x * spread).coerceIn(-1f, 1f); val ay = (y * spread).coerceIn(-1f, 1f)
        val moved = on(f) {
            clampFocus()
            val rows = allRows()
            val first = rows.indices.first { usable(rows[it]) && !(it == 0 && stripCovered) }
            val middle = homeRow + 0.5f
            val down = if (ay < 0) middle + ay * (middle - first) else middle + ay * (rows.size - middle)
            val r = if (selRow >= first && down > selRow - AIM_KEEP && down < selRow + 1 + AIM_KEEP) selRow else down.toInt().coerceIn(first, rows.lastIndex)
            val row = rows[r]
            val left = if (right) (splitKeysLeft(true) - splitKeysLeft(false)) / splitUnit else 0f
            val across = left + (ax + 1f) / 2f * splitHalf
            fun off(c: Int): Float { val l = keyLeftUnits(row, c); return max(l - across, across - l - row[c].weight) }
            val c = if (r == selRow && row[selCol].type != KeyType.GAP && off(selCol) < AIM_KEEP * row[selCol].weight) selCol
                else reach(row).filter { row[it].type != KeyType.GAP }.minByOrNull { off(it) } ?: selCol
            if (r == selRow && c == selCol) false else {
                if (f === heldFocus) resetAccents()                     // moved off the letter before its accents opened
                selRow = r; selCol = c; preferredCentre = null
                feedback?.move()
                animateFocus()
                true
            }
        }
        if (moved && !resting && !accentsBusy) at = f
    }

    /** Types the key a half's highlight is on, and starts the hold for accents, as A does. */
    fun pressHalf(right: Boolean) {
        val f = if (right) rightFocus else leftFocus
        if (halves && f !== at) {
            if (accentsBusy) { commitAccents(); resetAccents() }        // the other hand's letter is done
            at = f
        }
        if (teachHalves && halves && allRows().getOrNull(f.row)?.getOrNull(f.col)?.type == KeyType.CHAR) {
            learnt[if (right) 1 else 0]++
            if (learnt.all { it >= LEARN_LETTERS }) { teachHalves = false; onHalvesLearnt?.invoke() }
        }
        pressA(if (right) HeldBy.RIGHT else HeldBy.LEFT)
    }
    fun releaseHalf(right: Boolean) = releaseA(by = if (right) HeldBy.RIGHT else HeldBy.LEFT)

    /** What a press on a key is held with. Only that one's release ends the hold (in two-stick the next key goes down before the last comes up). */
    enum class HeldBy { TYPE, LEFT, RIGHT, TOUCH, BUTTON }
    private var heldBy = HeldBy.TYPE
    /** The highlight the held letter (or its open accents) belongs to. */
    private var heldFocus: Focus? = null
    /** A letter is held for its accents, or they are open. */
    private val accentsBusy get() = accents?.let { aHeld || it.open } == true
    /** The accents are open and this half's stick picks one. */
    fun picksAccent(right: Boolean) = halves && accents?.open == true && at === (if (right) rightFocus else leftFocus)
    /** For the checks: where a half's highlight is (row, column) and what key that is. */
    internal fun halfForCheck(right: Boolean): Triple<Int, Int, Key> = (if (right) rightFocus else leftFocus).let { Triple(it.row, it.col, allRows()[it.row][it.col]) }
    internal fun halfRectForCheck(right: Boolean) = RectF((if (right) rightFocus else leftFocus).rect)
    internal fun activeIsRightForCheck() = at === rightFocus

    /**
     * The rows on screen now. Everything that draws, moves or presses asks for them, many times in one redraw, so they're
     * worked out once and kept until one of the things they're made from is another one ([rowsFrom]).
     */
    private fun allRows(): List<List<Key>> {
        val now = rowsNow
        now[0] = settings; now[1] = layer; now[2] = letterRows; now[3] = symbolRows; now[4] = clips; now[5] = leanRows
        now[6] = splitOn; now[7] = if (showWords) words else null; now[8] = field; now[9] = toolsOnColumns
        var same = keptRows.isNotEmpty()
        for (i in now.indices) if (now[i] !== rowsFrom[i]) { rowsFrom[i] = now[i]; same = false }
        if (!same) keptRows = makeRows()
        return keptRows
    }
    /** Checks: what's kept is what working it out again gives. Null when it is, else what's out of date. */
    internal fun keptIsStaleForCheck(): String? {
        val rows = allRows()
        if (rows != makeRows()) return "rows"
        rows.forEachIndexed { r, row -> row.indices.forEach { c -> if (keyRect(r, row, c) != makeKeyRect(r, row, c)) return "the place of key $r, $c" } }
        return null
    }
    private val rowsNow = arrayOfNulls<Any>(10)
    private val rowsFrom = arrayOfNulls<Any>(10)
    private var keptRows: List<List<Key>> = emptyList()

    private fun makeRows(): List<List<Key>> {
        val body = (if (hasNumberRow) listOf(Layouts.numberRow()) else emptyList()) + when (layer) {
            Layer.LETTERS -> letterRows
            Layer.SYMBOLS -> symbolRows
            Layer.CLIPS -> Layouts.clipRows(clips, if (leanRows == 3) (if (splitOn) 4 else 3) else 2)
            Layer.NUMPAD -> Layouts.numpadRows(field)
        }
        // Split: a space bar across the middle becomes two (the tool strip comes ready-made for two windows)
        return listOf(toolRow) + if (splitOn) body.map { Layouts.splitRow(it, splitHalf) } else body
    }

    // =====================================================================
    // NUMBER ROW, WORD SUGGESTIONS, HOLD-A ACCENTS
    // =====================================================================
    /** The number row shows on the letters and symbols pages (the number pad and clipboard have their own layouts). */
    private val hasNumberRow get() = settings.numberRow && (layer == Layer.LETTERS || layer == Layer.SYMBOLS)
    /** The row the highlight starts on: the middle of the letters. */
    private val homeRow get() = if (hasNumberRow) 3 else 2

    private var words: List<String> = emptyList()
    private var wordPrefix = ""
    /** Words only on the letters page and never in select mode (Cut and Copy matter then). */
    private val showWords get() = words.isNotEmpty() && layer == Layer.LETTERS && !selecting && settings.wordSuggestions
    private var stripFade = 1f
    private var stripAnim: ValueAnimator? = null

    /** Called by the service when typing pauses: [list] most likely first, [prefix] = the word being typed. */
    fun setSuggestions(list: List<String>, prefix: String) {
        if (list == words && prefix == wordPrefix) return
        val before = showWords
        if (list != words) wordsSince = android.os.SystemClock.uptimeMillis()
        keepStripFocus {
            words = list
            wordPrefix = prefix
        }
        if (before != showWords) fadeStripIn()
        invalidate()
    }

    /** For the checks: the word suggestions on show now (none while the strip shows the tools). */
    internal fun wordsForCheck(): List<String> = if (showWords) words else emptyList()

    /**
     * For the checks ("what you see is what happens", 30 Oct 2026): told whenever the tour or What's new does something
     * the screen doesn't show, such as a key pressed while the highlight is elsewhere, a word taken that isn't on show,
     * or one taken before it could be read.
     */
    internal var truthCheck: ((String) -> Unit)? = null
    private var wordsSince = 0L
    /** A word is taken: it must be on show, and have been for [WORD_SEEN_MS]. */
    private fun checkWordSeen(word: String) {
        val report = truthCheck ?: return
        if (!showWords || word !in words) { report("the word \"$word\" was taken but isn't on show (showing: ${if (showWords) words else "the tools"})"); return }
        val seen = android.os.SystemClock.uptimeMillis() - wordsSince
        if (seen < WORD_SEEN_MS) report("the word \"$word\" was taken $seen ms after it showed (at least $WORD_SEEN_MS)")
    }
    /** The tour takes the first word with R3 (no highlight on it): it must be the first word on show. */
    fun noteBestWordTaken(word: String) {
        if (truthCheck == null || quiet) return
        if (showWords && words.firstOrNull() != word) truthCheck?.invoke("R3 took \"$word\" but the first word on show is \"${words.firstOrNull()}\"")
        checkWordSeen(word)
    }

    /** The word R3 takes, or null when none is showing. */
    fun bestWord(): String? = if (showWords && !teaching) words.firstOrNull() else null

    /** For the tour and What's new: move the highlight onto the first suggested word. */
    fun focusBestWord() {
        val i = allRows()[0].indexOfFirst { it.best }
        if (i < 0) return
        goTo(0, i)
        animateFocus()
    }

    /** When the strip changes under the highlight, keep it on whatever is now in the same place. */
    private inline fun keepStripFocus(change: () -> Unit) {
        val foci = if (twoStickOn) listOf(leftFocus, rightFocus) else listOf(at)
        val centres = foci.map { f -> on(f) {
            if (selRow == 0 && accents?.open != true) centreOf(allRows()[0], selCol.coerceIn(0, allRows()[0].lastIndex)) else null } }
        change()
        foci.forEachIndexed { i, f -> centres[i]?.let { centre -> on(f) {
            selCol = nearestCol(allRows()[0], centre)
            settle()
            animateFocus()
        } } }
    }

    /** [col], one step past either end of [keys] coming in at the other. */
    private fun around(col: Int, keys: IntRange) = if (col < keys.first) keys.last else if (col > keys.last) keys.first else col

    /** Empty word slots are never focused: step past them (towards the first word when there's no direction). */
    private fun skipGap(dir: Int) {
        val row = allRows().getOrNull(selRow) ?: return
        if (row.getOrNull(selCol)?.type != KeyType.GAP) return
        val best = row.indexOfFirst { it.best }
        val d = if (dir != 0) dir else if (selCol < best) 1 else -1
        val keys = reach(row)
        repeat(row.size) { if (row[selCol].type == KeyType.GAP) selCol = around(selCol + d, keys) }
    }

    private fun fadeStripIn() {
        stripAnim?.cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) { stripFade = 1f; return }
        stripAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Design.MOTION_FADE
            interpolator = easeOut
            addUpdateListener {
                stripFade = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    // ---- Hold A for accents ------------------------------------------------------------
    /*
     * One thumb at a time, so A and B are never needed together:
     *  - Hold A on a letter: it's typed at once. Keep holding and its accents rise into the strip.
     *  - Moved with the D-pad while still holding? Let go of A = type the highlighted accent.
     *  - Let go without moving (a controller): the accents close and the plain letter stays (first feedback, 31 Oct 2026).
     *  - Let go without moving on a TV remote: they stay open (one thumb for OK and the arrows). Arrows choose, OK types,
     *    Back cancels.
     *  - Any other button types what's showing, then does its usual job (the service handles that).
     */
    /** [weights]: a tray of mixed cells (the full stop's, in a Lean web box) gives each cell its share of the width: a web ending two shares, a mark one. */
    private class AccentState(val list: List<String>, val keyRect: RectF, val wide: Boolean = false, val weights: List<Float>? = null) {
        var progress = 0f          // 0..1: first half fades the strip out, second half fades the accents in
        var open = false
        var index = 0
        var sticky = false
        var moved = false
    }

    private var accents: AccentState? = null
    private var aHeld = false
    private var accentAnim: ValueAnimator? = null
    private val accentHold = Runnable { revealAccents() }

    fun isAccentsOpen() = accents?.open == true
    /** The accents are open and the highlight has moved along them since (the tour's card follows this). */
    fun accentsMoved() = accents?.let { it.open && it.moved } == true

    /** A pressed (the service calls this on the first A down). */
    fun pressA(by: HeldBy = HeldBy.TYPE) {
        onDemoInput?.invoke("A", true)
        val other = by != heldBy
        aHeld = true; heldBy = by; heldFocus = at
        val a = accents
        if (a != null && a.open) {
            if (a.sticky || other) closeAccents(keep = true, heard = other)       // (the other hand's letter sounds next)
            if (!other) return
        }
        if (other) heldTool = null
        if (a != null) { resetAccents(); aHeld = true }
        clampFocus()
        val rows = allRows()
        val key = rows[selRow][selCol]
        if (holdsTool(key)) { startToolHold(key); return }       // the settings key waits: a tap opens Settings, a hold the keyboard picker
        val typed = press(key, by)
        if (typed == null || !settings.holdAccents || key.type != KeyType.CHAR) return
        // ".com" in web and email boxes: its endings, each in a cell two columns wide
        val wide = typed == ".com"
        if (typed.length != 1 && !wide) return
        // Lean keys, "hold the full stop": a web or email box without a .com key opens its endings, then the marks, from the full stop
        val webDot = typed == "." && layer == Layer.LETTERS && holdsWebEndings()
        val list = when {
            webDot -> Accents.webStop(settings.language)
            wide -> Accents.domains(settings.language)
            layer == Layer.LETTERS -> Accents.variants(typed[0], settings.language) ?: Accents.punctuation(typed[0])   // . → , ? ! …
            // € → $ £ ¥, - → – —, …; and, when Lean keys has no room for the comma on this page, the full stop offers it
            layer == Layer.SYMBOLS -> Accents.symbolVariants(typed[0], settings.language)
                ?: if (symbolRows.none { row -> row.any { it.label == "," } }) Accents.punctuation(typed[0]) else null
            else -> null
        } ?: return
        accents = AccentState(list, keyRect(selRow, rows[selRow], selCol), wide, if (webDot) list.map { if (it.length > 1) 2f else 1f } else null)
        postDelayed(accentHold, Design.accentWait(settings.accentHold, ValueAnimator.areAnimatorsEnabled()))
    }

    /** A web address or email box whose letters page has no ".com" key (Lean keys, "hold the full stop"): its full stop holds the endings. */
    private fun holdsWebEndings(): Boolean {
        val kind = if (settings.smartKeys) field else FieldKind.TEXT
        return settings.leanKeys && (kind == FieldKind.URL || kind == FieldKind.EMAIL) && letterRows.none { row -> row.any { it.label == Layouts.WEB_ENDING } }
    }

    /** A released. */
    /** A let go ([remote]: OK on a TV remote, where the accents stay open to choose with the arrows). */
    fun releaseA(remote: Boolean = false, by: HeldBy = HeldBy.TYPE) {
        listener?.onLetGo(by)
        letUp(by)
        if (by != heldBy) return                  // the other hand has typed since: its hold goes on
        onDemoInput?.invoke("A", false)
        aHeld = false
        endToolHold()
        val a = accents ?: return
        if (a.open) {
            when {
                remote && !a.moved -> { a.sticky = true; invalidate() }
                // Let go: whatever you're on is kept, the first accent included (é for Pokémon: Emre, 6 Nov). The plain
                // letter is the tray's first cell, so it's one move away
                // It sounded as it opened, so letting go right there adds nothing; one you moved to is typed now
                else -> closeAccents(keep = true, heard = !a.moved)
            }
        } else fadeAccentsOut()
    }

    /** B while the accents are open: back to the plain letter. */
    fun cancelAccents() = closeAccents(keep = false)

    /** Another button while the accents are open: keep what's showing and carry on. That button makes the sound. */
    fun commitAccents() {
        if (isAccentsOpen()) closeAccents(keep = true, heard = true)
    }

    /** Silently forget the accents (new text box, keyboard hidden, settings changed). */
    fun resetAccents() {
        removeCallbacks(accentHold)
        heldTool = null
        accentAnim?.cancel()
        accentAnim = null
        val wasShowing = accents?.let { it.open || it.progress > 0f } == true
        accents = null
        aHeld = false
        // The highlight was up in the accents: straight back onto its key, so nothing is left behind
        if (wasShowing) snapFocus()
    }

    /** The highlight jumps onto its key at once (no glide), and the keyboard redraws. */
    private fun snapFocus() {
        focusAnim?.cancel()
        if (!quiet && width > 0 && focusReady) { clampFocus(); focusRect.set(targetRect()) }
        invalidate()
    }

    /** For the checks: where the highlight is drawn, and where it should be. */
    internal fun focusRectForCheck() = RectF(focusRect)
    internal fun focusTargetForCheck() = targetRect()

    private fun revealAccents() {
        val a = accents ?: return
        if (!aHeld) return fadeAccentsOut()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            // "Remove animations" is on: they simply appear
            a.progress = 1f
            openAccents()
            return
        }
        accentAnim?.cancel()
        accentAnim = ValueAnimator.ofFloat(a.progress, 1f).apply {
            duration = ACCENT_REVEAL_MS
            interpolator = Design.EASE_OUT
            addUpdateListener {
                a.progress = it.animatedValue as Float
                invalidate()
                if (a.progress >= 1f && !a.open) openAccents()
            }
            start()
        }
    }

    private fun openAccents() {
        val a = accents ?: return
        if (a.open) return
        if (listener?.onReplaceLast(a.list[0], a.list[1]) != true) return resetAccents().also { invalidate() }
        a.open = true
        a.index = 1
        feedback?.on()
        // Straight onto the accent: a glide from the held key up to the tray read as the keyboard navigating there
        // by itself (Odin test, 30 Oct 2026). Moving between accents still glides.
        animateFocus(snap = true)
    }

    private fun chooseAccent(index: Int, heard: Boolean = false) {
        val a = accents ?: return
        if (!a.open || index == a.index || index !in a.list.indices) return
        if (listener?.onReplaceLast(a.list[a.index], a.list[index]) != true) return resetAccents().also { animateFocus() }
        a.index = index
        if (aHeld) a.moved = true
        if (!heard) feedback?.move()
        animateFocus()
    }

    /** [heard]: no sound of its own, because the accent has had it or the press that closes them is about to. */
    private fun closeAccents(keep: Boolean, heard: Boolean = false) {
        accents?.let { a -> if (keep && a.open && !quiet) truthCheck?.let { report ->
            if (!cellRect(a, a.index).contains(focusRect.centerX(), focusRect.centerY()))
                report("the accent \"${a.list.getOrNull(a.index)}\" was kept while the highlight showed somewhere else") } }
        val a = accents ?: return
        if (!a.open) return resetAccents()
        if (!keep && a.index != 0) listener?.onReplaceLast(a.list[a.index], a.list[0])
        if (!heard) { if (keep) feedback?.key() else feedback?.back() }
        a.open = false
        a.sticky = false
        pulse()
        fadeAccentsOut()
        animateFocus(snap = true)               // back on the key at once, as the tray fades
    }

    /** Fades the accents away and brings the strip back. */
    private fun fadeAccentsOut() {
        removeCallbacks(accentHold)
        val a = accents ?: return
        accentAnim?.cancel()
        if (!ValueAnimator.areAnimatorsEnabled() || a.progress <= 0f) {
            accents = null
            invalidate()
            return
        }
        accentAnim = ValueAnimator.ofFloat(a.progress, 0f).apply {
            duration = Design.MOTION_FADE
            interpolator = Design.ease(arriving = false)
            addUpdateListener {
                a.progress = it.animatedValue as Float
                if (a.progress <= 0f && accents === a) accents = null
                invalidate()
            }
            start()
        }
    }

    /** Hand-over, never overlap: the strip fades out first, then the accents fade in. */
    private fun stripOut(a: AccentState?) = if (a == null) 0f else min(1f, a.progress * 2f)
    private fun accentAlpha(a: AccentState?) = if (a == null) 0f else max(0f, a.progress * 2f - 1f)

    /** One accent cell: in the tool strip, one letter column wide, the first accent straight above the held key. */
    /** A web ending's size in its cell: the word suggestions' size, smaller only when it wouldn't fit (".com.br"). */
    private fun wideSize(text: String, cellW: Float): Float {
        val p = Paint(textPaint).apply { textSize = u(Design.TYPE_KEY_WORD) }
        applyFont(p, 400 + settings.letterWeight * 25)
        val room = cellW - 2 * u(LETTER_SIDE_DP); val tw = p.measureText(text)
        return if (tw > room && tw > 0f) Design.TYPE_KEY_WORD * room / tw else Design.TYPE_KEY_WORD
    }

    private fun cellRect(a: AccentState, i: Int): RectF {
        // Split: the tray stays inside the window the letter is in, in that window's own column width
        val (from, span) = if (splitOn) {
            val right = a.keyRect.centerX() > width / 2f
            splitKeysLeft(right) to splitHalf * splitUnit
        } else contentLeft() to contentWidth()
        // ...and when a letter has more accents than a window has columns, the cells share the window's width
        val colW = if (splitOn) splitUnit * Layouts.UNITS / settings.language.columns else contentWidth() / settings.language.columns
        val weights = a.weights
        if (weights != null) {
            // mixed cells: a share each, a column to a share unless that would run past the window
            val unit = min(colW, span / weights.sum())
            val start = (a.keyRect.centerX() - weights[0] * unit - weights[1] * unit / 2f).coerceIn(from, max(from, from + span - weights.sum() * unit))
            val before = weights.take(i).sum() * unit
            val top = rowTop(0) + (1f - easeOut.getInterpolation(accentAlpha(a))) * u(5f)
            return RectF(start + before + gap / 2f, top, start + before + weights[i] * unit - gap / 2f, top + toolHeight)
        }
        val cols = if (a.wide) 2f else 1f
        val w = min(cols * colW, span / a.list.size)
        val total = a.list.size * w
        val left = (a.keyRect.centerX() - 1.5f * w).coerceIn(from, max(from, from + span - total))
        // Each accent is a key the full height of the tool strip's slot, so the tray keeps the same gap to the
        // keys as every other row (the "Keys" look, chosen 30 Oct 2026; cells were inset in an outlined tray before)
        val top = rowTop(0) + (1f - easeOut.getInterpolation(accentAlpha(a))) * u(5f)
        return RectF(left + i * w + gap / 2f, top, left + (i + 1) * w - gap / 2f, top + toolHeight)
    }

    /** The colour a key really shows (see-through keys sit on black). */
    private fun solid(c: Int): Int = if (Color.alpha(c) == 255) c else Contrast.over(c, if (clear) Color.BLACK else colBackdrop)

    /**
     * What a colour looks like at its lightest, for choosing ink on it. On the see-through theme the app
     * behind can be white, so words are measured against the key over white (the hardest case for white
     * ink); on the other themes it's simply the colour on the keyboard's own background.
     */
    private fun seen(c: Int): Int = if (!clear) solid(c) else Contrast.over(c, Contrast.over(colBackground, Color.WHITE))

    /** Accent cells are lifted one step towards white on dark themes so they stand out. Light keys are already white. */
    private fun lifted(c: Int): Int {
        val b = solid(c)
        return if (Contrast.inkFor(b) == Color.WHITE) Contrast.over(Contrast.withAlpha(Color.WHITE, Design.ALPHA_FAINT_STRONG), b) else b
    }

    /**
     * The accent layer ("Keys", chosen 30 Oct 2026): the keyboard dims; each accent is a key in the tool strip's
     * slot, the plain letter first and quieter; the held key keeps a soft ring in your colour, so the only lit
     * thing is the accent A will type. Solid themes dim towards their own background, Clear dims with black.
     */
    private fun drawAccentLayer(canvas: Canvas, rows: List<List<Key>>) {
        val a = accents ?: return
        val alpha = accentAlpha(a)
        if (alpha <= 0f) return
        val full = RectF(0f, 0f, width.toFloat(), height.toFloat())
        val saved = canvas.saveLayerAlpha(full, (alpha * 255).roundToInt())
        labelTag = "tray"
        fillPaint.color = if (clear) Contrast.withAlpha(Color.BLACK, Design.SCRIM_ACCENTS_CLEAR) else Contrast.withAlpha(colBackdrop, Design.SCRIM_ACCENTS)
        if (tv) canvas.drawRoundRect(tvPanel(), u(20f), u(20f), fillPaint) else canvas.drawRect(full, fillPaint)
        // the held key: its own key, with a soft ring in your colour (the highlight belongs to the accent)
        fillPaint.color = solid(colKey)
        canvas.drawRoundRect(a.keyRect, corner, corner, fillPaint)
        // Your colour at full strength (a softened ring fell below 3 : 1 on dark themes, 30 Oct 2026): it stays the
        // quieter of the two by being a ring, where the accent you're on is filled
        ringPaint.color = heldRing(); ringPaint.strokeWidth = u(Design.STROKE_FOCUS)
        val hi = ringPaint.strokeWidth / 2f
        canvas.drawRoundRect(RectF(a.keyRect).apply { inset(hi, hi) }, corner - hi, corner - hi, ringPaint)
        drawLetter(canvas, a.list[0], a.keyRect.centerX(), a.keyRect.centerY(), Contrast.inkFor(solid(colKey)), keyW = a.keyRect.width())
        val cr = min(corner, toolHeight / 2f)
        a.list.indices.forEach { i ->
            val rc = cellRect(a, i)
            logRect(canvas, "cell", rc)
            fillPaint.color = if (i == 0) solid(colSpecialKey) else lifted(colKey)
            canvas.drawRoundRect(rc, cr, cr, fillPaint)
            if (colEdge != 0 && !clear) {
                ringPaint.color = colEdge; ringPaint.strokeWidth = u(Design.STROKE_HAIRLINE)
                canvas.drawRoundRect(RectF(rc).apply { inset(u(0.5f), u(0.5f)) }, cr, cr, ringPaint)
            }
        }
        // The highlight rides with its accent key while the tray rises (unless it's gliding between accents)
        if (a.open && focusAnim?.isRunning != true) focusRect.set(cellRect(a, a.index))
        if (a.open) drawHighlight(canvas, cr)
        a.list.forEachIndexed { i, ch ->
            val rc = cellRect(a, i)
            val focused = a.open && i == a.index
            val bg = if (focused) focusFill else if (i == 0) solid(colSpecialKey) else lifted(colKey)
            val ink = Contrast.inkFor(bg)
            drawLetter(canvas, ch, rc.centerX(), rc.centerY(), if (i == 0 && !focused) Contrast.withAlpha(ink, Design.ALPHA_INK_SOFT) else ink,
                if (a.wide || (a.weights != null && ch.length > 1)) wideSize(ch, rc.width()) else Design.TYPE_KEY_TRAY)
        }
        if (a.open && settings.showHints) {
            // On the space bar. Split has one in each window: the hint goes on the one beside the tray (or the other,
            // when that window has none, as in a web address box)
            val spaces = rows.flatMapIndexed { r, row -> row.indices.filter { row[it].type == KeyType.SPACE }.map { keyRect(r, row, it) } }
            val side = a.keyRect.centerX() > width / 2f
            val chosen = if (!splitOn) spaces else (spaces.filter { (it.centerX() > width / 2f) == side }.ifEmpty { spaces.take(1) })
            chosen.forEach { drawChips(canvas, it, solid(colBackdrop), accentChips(a)) }
        }
        labelTag = "label"
        canvas.restoreToCount(saved)
    }

    /**
     * The held letter's ring: your colour where it shows at 3 : 1 against both its key and the dimmed keyboard
     * around it, otherwise the key's own ink (on Clear over a bright app, some colours vanished into the grey).
     */
    private fun heldRing(): Int {
        val held = solid(colKey); val around = dimmedAroundTray()
        return listOf(colAccent, Contrast.inkFor(held)).firstOrNull { Contrast.ratio(it, held) >= 3.0 && Contrast.ratio(it, around) >= 3.0 }
            ?: listOf(colAccent, Contrast.inkFor(held)).maxByOrNull { min(Contrast.ratio(it, held), Contrast.ratio(it, around)) }!!
    }

    /** The keyboard under the accent layer's dim; on Clear the hardest case, a white app behind. */
    private fun dimmedAroundTray(): Int =
        if (clear) Contrast.over(Contrast.withAlpha(Color.BLACK, Design.SCRIM_ACCENTS_CLEAR), Color.WHITE)
        else Contrast.over(Contrast.withAlpha(colBackdrop, Design.SCRIM_ACCENTS), solid(colBackdrop))

    /**
     * Test hook: every colour pair the accent tray and number row show, as (what, ink, background), for the
     * contrast check. The held ring is measured against its key and against the dimmed keyboard around it.
     */
    internal fun trayColoursForTest(): List<Triple<String, Int, Int>> {
        val cell = lifted(colKey); val plain = solid(colSpecialKey)
        val dimmed = dimmedAroundTray()
        val held = solid(colKey)
        val ring = heldRing()
        val digit = seen(colKey)
        return listOf(
            Triple("accent letter", Contrast.inkFor(cell), cell),
            Triple("plain letter", Contrast.over(Contrast.withAlpha(Contrast.inkFor(plain), Design.ALPHA_INK_SOFT), plain), plain),
            Triple("chosen accent", Contrast.inkFor(focusFill), focusFill),
            Triple("held letter", Contrast.inkFor(held), held),
            Triple("held ring on its key", ring, held),
            Triple("held ring on the dimmed keyboard", ring, dimmed),
            Triple("digit", Contrast.over(Contrast.withAlpha(Contrast.inkFor(digit), Design.ALPHA_INK_STRONG), digit), digit),
        )
    }

    private fun accentChips(a: AccentState): List<List<HintPart>> = when {
        a.sticky -> listOf(
            chip(Job.TYPE, "Type"),
            chip(Job.CLOSE, "Cancel")
        )
        // (held with a trigger: the button is under your finger, so the words are enough)
        a.moved -> listOf(if (heldBy == HeldBy.TYPE) chip(Job.TYPE, "Let go to type") else listOf(HintPart.Text("Let go to type")))
        else -> listOf(
            listOf(HintPart.Text("D-pad to choose")),
            if (heldBy == HeldBy.TYPE) chip(Job.TYPE, "Let go to keep it open") else listOf(HintPart.Text("Let go to type"))
        )
    }

    /**
     * The optional number row ("Keys", chosen 30 Oct 2026): a slim key for every digit, in the letters' key colour
     * and shape, lined up with the letter columns. It was one bar with dividers, a look nothing else used.
     */
    private fun drawNumberBar(canvas: Canvas, rows: List<List<Key>>) {
        if (!hasNumberRow) return
        val row = rows[1]
        val r = numberKeyRadius
        for (i in row.indices) {
            val k = keyRect(1, row, i)
            fillPaint.color = colKey; canvas.drawRoundRect(k, r, r, fillPaint)
            if (colEdge != 0) {
                ringPaint.color = colEdge; ringPaint.strokeWidth = u(Design.STROKE_HAIRLINE)
                canvas.drawRoundRect(RectF(k).apply { inset(u(0.5f), u(0.5f)) }, r - u(0.5f), r - u(0.5f), ringPaint)
            }
        }
    }

    /** The digit keys' corners follow your key shape, never rounder than a pill. */
    private val numberKeyRadius get() = min(corner, numRowHeight / 2f)

    /** A hairline between the two plain word suggestions (the first one already sits on a key). */
    private fun drawWordDividers(canvas: Canvas, strip: List<Key>) {
        if (!showWords) return
        fillPaint.color = Contrast.withAlpha(Contrast.inkFor(colBackdrop), Design.ALPHA_FAINT_STRONG)
        val h = toolHeight * 0.4f
        for (i in 1 until strip.size) {
            if (strip[i].tool == Tool.WORD && strip[i - 1].tool == Tool.WORD && !strip[i].best && !strip[i - 1].best) {
                val x = keyRect(0, strip, i).left - gap / 2f
                val top = rowTop(0)
                canvas.drawRect(x - u(0.5f), top + (toolHeight - h) / 2f, x + u(0.5f), top + (toolHeight + h) / 2f, fillPaint)
            }
        }
    }

    // =====================================================================
    // TV MODE: a compact floating keyboard with a big line showing what you type
    // =====================================================================
    private var tv = false
    fun isTvMode(): Boolean = tv
    private var previewBefore = ""
    private var previewSelected = ""
    private var previewAfter = ""

    fun setTvMode(on: Boolean) {
        if (tv == on) return
        tv = on
        focusReady = false
        requestLayout()
        invalidate()
    }

    /** The text around the cursor, from the app's text box (dots for passwords). */
    fun setPreview(before: String, selected: String, after: String) {
        previewBefore = before
        previewSelected = selected
        previewAfter = after
        if (tv) invalidate()
    }

    /**
     * The preview line: big enough to read from the sofa, so you never have to find the
     * app's own (often small, far away or hidden) text box. The cursor and selection show too.
     */
    private fun drawPreview(canvas: Canvas) {
        val box = RectF(contentLeft(), contentTop, contentLeft() + contentWidth(), contentTop + previewHeight)
        fillPaint.color = Contrast.withAlpha(Contrast.inkFor(colBackdrop), Design.ALPHA_FAINT)
        canvas.drawRoundRect(box, u(10f), u(10f), fillPaint)
        val ink = Contrast.inkFor(colBackdrop)
        textPaint.textSize = u(TV_PREVIEW_TEXT_DP)
        applyFont(textPaint, 500)
        coverMissingGlyphs(textPaint, previewBefore + previewSelected + previewAfter)
        textPaint.textAlign = Paint.Align.LEFT
        val padX = u(12f)
        val room = box.width() - 2 * padX
        // Keep the cursor in view: trim the text before it from the left if needed
        var before = previewBefore
        val selW = textPaint.measureText(previewSelected)
        while (before.isNotEmpty() && textPaint.measureText(before) + selW > room * 0.8f) before = before.drop(1)
        val baseline = box.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        var x = box.left + padX
        val boxBg = Contrast.over(fillPaint.color, solid(colBackdrop))
        if (previewBefore.isEmpty() && previewSelected.isEmpty() && previewAfter.isEmpty()) {
            // Readable (4.5 : 1) and starting after the cursor, never under it (audit, 28 Oct 2026)
            textPaint.color = quietInk(ink, boxBg, 90)
            canvas.drawText(placeholder, x + u(6f), baseline, textPaint)
        }
        textPaint.color = ink
        canvas.drawText(before, x, baseline, textPaint)
        x += textPaint.measureText(before)
        if (previewSelected.isNotEmpty()) {
            fillPaint.color = Contrast.withAlpha(colAccent, Design.ALPHA_TINT_GLOW)
            canvas.drawRoundRect(x - u(1f), box.top + u(7f), x + selW + u(1f), box.bottom - u(7f), u(4f), u(4f), fillPaint)
            canvas.drawText(previewSelected, x, baseline, textPaint)
            x += selW
        } else {
            fillPaint.color = colAccent
            canvas.drawRect(x + u(1f), box.top + u(8f), x + u(3f), box.bottom - u(8f), fillPaint)
            x += u(4f)
        }
        // NEW: the rest of the first suggested word, faint, right after the cursor (only at the end of the text)
        val best = bestWord()
        if (best != null && previewSelected.isEmpty() && previewAfter.isBlank() && accents == null &&
            wordPrefix.isNotEmpty() && best.length > wordPrefix.length && best.startsWith(wordPrefix, ignoreCase = true)) {
            textPaint.color = quietInk(ink, boxBg, 90)
            canvas.drawText(best.substring(wordPrefix.length), x - u(3f), baseline, textPaint)
        }
        textPaint.color = ink              // text after the cursor is ordinary text, as in the tour's text box
        canvas.save()
        canvas.clipRect(box.left, box.top, box.right - padX, box.bottom)
        canvas.drawText(previewAfter, x, baseline, textPaint)
        canvas.restore()
        textPaint.textAlign = Paint.Align.CENTER
    }

    /** After a quick language switch the name shows on the space bar for a moment, even when hidden. */
    private var languageFlashUntil = 0L

    /** Called after RT + LT changed the language. */
    /** Fewer keys leaves the space bar off. */
    val hasSpaceBar get() = allRows().any { r -> r.any { it.type == KeyType.SPACE } }

    fun flashLanguage() {
        languageFlashUntil = SystemClock.uptimeMillis() + LANGUAGE_FLASH_MS
        invalidate()
        postDelayed({ invalidate() }, LANGUAGE_FLASH_MS - Design.MOTION_FADE)   // the fade then drives itself
        postDelayed({ invalidate() }, LANGUAGE_FLASH_MS + 20)
    }

    /** The kind of text box in use (set by the keyboard service for every new box). */
    private var field = FieldKind.TEXT
    private val numeric get() = settings.smartKeys && (field == FieldKind.NUMBER || field == FieldKind.PHONE)

    /**
     * A new text box: smart keys follow its kind, and number boxes open on the number pad.
     */
    fun setField(kind: FieldKind) {
        field = kind
        resetAccents()
        words = emptyList()
        if (buildPages()) requestLayout()
        layer = if (numeric) Layer.NUMPAD else Layer.LETTERS
        eachFocus { home() }                                // middle of the keys
        focusReady = false
        clampFocus()
        invalidate()
    }

    private fun rowWidth(row: List<Key>) = row.fold(0f) { sum, k -> sum + k.weight }

    private fun centreOf(row: List<Key>, col: Int): Float = keyLeftUnits(row, col) + row[col].weight / 2f

    /**
     * The key under [centre]; on an exact tie, the one to the left. In the gap between Split's windows (or past a
     * short row's end) it's the nearest key, so up and down always land somewhere sensible.
     */
    private fun nearestCol(row: List<Key>, centre: Float): Int {
        val keys = reach(row)
        var best = keys.last; var bestD = Float.MAX_VALUE
        for (i in keys) {
            if (row[i].isLeanGap) continue                  // Lean keys left this spot empty: the highlight goes to the nearest key
            val l = keyLeftUnits(row, i); val r = l + row[i].weight
            if (centre >= l - 0.001f && centre < r - 0.001f) return i
            val d = if (centre < l) l - centre else centre - r
            if (d < bestD - 0.001f) { bestD = d; best = i }
        }
        return best
    }

    /**
     * Where a key starts, in units from the left edge of the keys (a unit is a tenth of a full row). One answer
     * for drawing, touch and moving up and down, so they can never disagree.
     * Normal: the row is centred. Split: the left half hugs the inner edge of the left window and the right half
     * the inner edge of the right one, so the columns stay straight in every language.
     */
    private fun keyLeftUnits(row: List<Key>, col: Int): Float {
        if (!splitOn) {
            var x = (Layouts.UNITS - rowWidth(row)) / 2f
            for (i in 0 until col) x += row[i].weight
            return x
        }
        val at = Layouts.splitIndex(row)
        var leftWidth = 0f
        for (i in 0 until at) leftWidth += row[i].weight
        var x = 0f
        for (i in 0 until col) x += row[i].weight
        return if (col < at) splitHalf - leftWidth + x
        else (splitKeysLeft(right = true) - splitKeysLeft(right = false)) / splitUnit + x - leftWidth
    }

    private fun clampFocus() {
        val rows = allRows()
        selRow = selRow.coerceIn(0, rows.lastIndex)
        selCol = selCol.coerceIn(reach(rows[selRow]))
    }

    private val capitals get() = layer == Layer.LETTERS && (shiftState != ShiftState.OFF || heldShift)

    /** Capitals for single letters only: ".com" stays lowercase, like web addresses are. */
    private fun displayLabel(key: Key): String =
        if (capitals && key.label.length == 1) settings.language.upper(key.label) else key.label

    // =====================================================================
    // ANIMATION
    // =====================================================================
    private val focusRect get() = at.rect
    /** Subtle: where the highlight just was, fading out (it is already on the new key). */
    private val ghostRect get() = at.ghost
    private var focusReady = false

    /**
     * Keys to point at (the tour shows which key a button row is about: X on Delete, Y on the space bar):
     * every key whose corner badge is one of these buttons gets a soft tint, fading in and out.
     */
    var spotlight: Set<ControllerButton> = emptySet()
        set(v) {
            if (field == v) return
            val from = if (v.isEmpty()) spotFade else 0f
            if (v.isNotEmpty()) field = v
            spotAnim?.cancel()
            if (!ValueAnimator.areAnimatorsEnabled()) { spotFade = if (v.isEmpty()) 0f else 1f; if (v.isEmpty()) field = v; invalidate(); return }
            spotAnim = ValueAnimator.ofFloat(from, if (v.isEmpty()) 0f else 1f).apply {
                duration = Design.MOTION_FADE; interpolator = Design.ease(arriving = v.isNotEmpty())
                addUpdateListener { spotFade = it.animatedValue as Float; invalidate() }
                if (v.isEmpty()) addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(a: android.animation.Animator) { if (spotFade <= 0f) field = emptySet() }
                })
                start()
            }
        }
    private var spotFade = 0f
    private var spotAnim: ValueAnimator? = null

    /** Test hook: where the highlight ("pill") and each corner badge ("badge") were drawn. Off (null) in the app. */
    internal var drawLog: MutableList<Pair<String, RectF>>? = null
    /** Test hook: moves the highlight straight to [row], [col] (no animation) and returns that key's rectangle. */
    internal fun focusForTest(row: Int, col: Int): RectF? {
        val rows = allRows()
        val r = rows.getOrNull(row) ?: return null
        if (col !in r.indices || r[col].type == KeyType.GAP || r[col].type == KeyType.EMPTY) return null
        goTo(row, col); focusReady = false
        return keyRect(row, r, col)
    }
    /** Logs [r] as it really lands on screen, through any scaling the canvas has at that moment. */
    private fun logRect(canvas: Canvas, tag: String, r: RectF) {
        val log = drawLog ?: return
        val m = android.graphics.Matrix()
        @Suppress("DEPRECATION") canvas.getMatrix(m)
        log += tag to RectF(r).also { m.mapRect(it) }
    }
    /** Test hook: where a word or letter's ink landed, tagged "label:" + the text. */
    private fun logText(canvas: Canvas, text: String, x: Float, y: Float) {
        if (drawLog == null || text.isBlank()) return
        val path = Path(); textPaint.getTextPath(text, 0, text.length, x, y, path)
        val r = RectF(); path.computeBounds(r, true)
        logRect(canvas, "$labelTag:$text", r)
    }
    /** "label" for the keyboard's own words; "tray" while the accent layer draws over it, so checks tell them apart. */
    private var labelTag = "label"
    /** Test hook: every key on screen now, with what it is. */
    internal fun keysForTest(): List<Pair<String, RectF>> = allRows().flatMapIndexed { r, row ->
        row.indices.filter { row[it].type != KeyType.GAP && row[it].type != KeyType.EMPTY }.map { c -> "${row[c].type}:${row[c].label}" to keyRect(r, row, c) }
    }
    internal fun rowCountForTest() = allRows().size
    internal fun rowSizeForTest(row: Int) = allRows()[row].size
    internal val gapForTest get() = gap
    private val focusAnim get() = at.glide
    private val pressScale get() = at.press
    private var comboFade = 0f             // 0 = tool strip, 1 = RT combo chips
    /** The tips over the tools. With Hints on keys off only the way back shows, here just where the gap has no room for it (U25). */
    private val tipsFade get() = if (comboFade > 0f && (settings.comboHints || splitOn && wayNote() == null)) comboFade else 0f
    internal fun tipsRowForCheck() = tipsFade
    private var comboAnim: ValueAnimator? = null
    private val tips = android.os.Handler(android.os.Looper.getMainLooper())
    private val showTips = Runnable { wayNext = nextWay?.invoke(); fadeCombo(true) }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    private companion object {
        val ICON_TOOLS = setOf(Tool.SELECT, Tool.CUT, Tool.COPY, Tool.PASTE)
        /** A top-row icon's half size, against the words' text size: about a capital letter's height. */
        const val LOCK_TO_TEXT = 0.42f       // the private copy's lock, and its six dots a step apart
        const val DOT_STEP = 0.38f
        const val SECRET_DOTS = 6
        const val SECRET_GAP = 0.24f          // between the lock and the dots, in letter heights
        const val ICON_TO_TEXT = 0.52f
        const val TOOL_COLUMN_DP = 46f       // a letter column this wide holds the top row's longest word ("Copy") at full size
        const val TOOL_COLUMN_ICON_DP = 70f  // ...and with its icon
        /** The least time a word suggestion is on show before the tour takes it (a reader sees where it came from). */
        const val WORD_SEEN_MS = 600L
        const val LANGUAGE_FLASH_MS = 1400L
        // TV mode (Android TV design guide: ~3 m viewing distance, 5 % safe area)
        const val TV_WIDTH_DP = 600f          // compact keyboard, centred
        const val TV_SAFE_SIDE = 0.05f
        const val TV_SAFE_BOTTOM = 0.05f
        const val TV_SCREEN_SHARE = 0.55f     // leave the game visible
        const val TV_PREVIEW_DP = 34f
        const val TV_PREVIEW_TEXT_DP = 18f
        const val TOOL_MIN_FIT = 0.7f        // the top row's shared word size never goes below this
        const val LABEL_MIN_FIT = 0.85f      // a key's word shrinks at most this far to keep clear of its badge
        const val EDGE_DP = SplitRoom.EDGE_DP  // the keyboard's own margin round its keys
        const val SPLIT_UNIT_DP = SplitRoom.UNIT_DP
        const val SPLIT_MIN_UNIT_DP = SplitRoom.MIN_UNIT_DP
        const val SPLIT_MIN_GAP_DP = SplitRoom.MIN_GAP_DP
        const val SPLIT_MARGIN_DP = SplitRoom.MARGIN_DP
        const val TV_PANEL_PAD = 10f          // the floating TV panel's padding round the keys, on every side
        const val LEAD_AHEAD = 1.3f
        const val LIFT_SCALE = 1.07f
        /** Space above and below the accent cells inside their tray. */
        /** BadgePainter's circle radius at scale 1. */
        const val BADGE_RADIUS_DP = 6.5f
        /** Height of the keyboard at size 1, in dp (edges, tool strip, four key rows, gaps). */
        const val DESIGN_HEIGHT_DP = 178f
        /** The keyboard never takes more than this share of the screen height. */
        const val MAX_SCREEN_SHARE = 0.6f
        const val PREVIEW_MIN_FIT = 0.75f
        /** The tour keyboard's width : height (without the number row). Wider than a phone's, flatter than the real one on a handheld. */
        const val PREVIEW_ASPECT = 3.1f
        const val PREVIEW_FLOOR_FIT = 0.4f      // the smallest a demo keyboard gets when its height is limited (it always fits)
        /** The number row is as slim as the tool strip, plus one gap. */
        const val NUM_ROW_DP = 26f
        const val NUM_ROW_GAP_DP = 6f
        /** What a clip waiting to be removed says in its place. */
        const val REMOVED_LABEL = "Removed"
        /** The smallest a Shift, Delete or Enter icon gets to keep its badge; any smaller and the badge steps aside. */
        const val ICON_MIN_SCALE = 0.85f
        /** The least room between a letter and its key's side. */
        const val LETTER_SIDE_DP = 2f
        const val LABEL_SIDE_DP = 3f         // a word on a one-column key keeps this much clear each side
        const val GHOST_FROM = 0.55f        // Subtle: the spot the highlight left starts at this strength, then fades
        /** Hold A: nothing shows at first, so quick taps never flash the accents (Design.accentWait); then the strip hands over to them over this long. */
        const val ACCENT_REVEAL_MS = Design.MOTION_REVEAL
    }

    private var lastMoveAt = 0L
    private val easeOut = Design.EASE_OUT

    /**
     * Glides the highlight to the selected key.
     *  - Instant: jumps.
     *  - Subtle: one smooth glide that settles softly.
     *  - Fluid: the leading edge arrives a touch before the trailing edge, so the
     *    highlight stretches very slightly in the direction of travel, then settles.
     * While a direction is held, each glide gets shorter so the highlight never lags
     * behind the repeats. A wrap from one edge to the other snaps instead of sweeping.
     */
    private fun animateFocus(wrapped: Boolean = false, snap: Boolean = false) {
        if (quiet) return                  // a dry run: nothing moves on screen
        clampFocus()
        if (width == 0 || !focusReady) {
            invalidate()
            return
        }
        val f = at                         // each frame below belongs to this highlight, whichever is in use by then
        val to = targetRect()
        val from = RectF(focusRect)
        if (from != to) lift(f)            // off a chunky key: it's up again at once
        focusAnim?.cancel()

        val now = SystemClock.uptimeMillis()
        val sinceLast = now - lastMoveAt
        lastMoveAt = now

        if (settings.motion == HighlightMotion.INSTANT || wrapped || snap) {
            focusRect.set(to)
            if (wrapped && settings.motion != HighlightMotion.INSTANT) pulse(from = Design.PRESS_SQUEEZE_WRAP)
            invalidate()
            return
        }

        val fluid = settings.motion == HighlightMotion.FLUID
        if (!fluid) {
            // Subtle (the default): the highlight is on the new key in the very first frame, nothing trails behind the
            // press; the spot it left fades out quickly, so the eye still sees where it came from (Emre, 8 Nov: "the
            // instant a button gets pressed, it reacts"). Fluid keeps its glide, for those who like it.
            ghostRect.set(from); focusRect.set(to)
            f.ghostAnim?.cancel()
            f.ghostAnim = ValueAnimator.ofFloat(GHOST_FROM, 0f).apply {
                duration = Design.MOTION_GHOST; interpolator = easeOut
                addUpdateListener { f.ghostAlpha = it.animatedValue as Float; invalidate() }
                start()
            }
            invalidate()
            return
        }
        val movingRight = to.centerX() > from.centerX()
        val movingDown = to.centerY() > from.centerY()
        // Speed: the very first frame already shows the highlight most of the way at the
        // new key, so the eye never waits for it. The glide only polishes the last bit.
        from.set(
            lerp(from.left, to.left, Design.MOTION_FOCUS_JUMP),
            lerp(from.top, to.top, Design.MOTION_FOCUS_JUMP),
            lerp(from.right, to.right, Design.MOTION_FOCUS_JUMP),
            lerp(from.bottom, to.bottom, Design.MOTION_FOCUS_JUMP)
        )
        focusRect.set(from)
        invalidate()
        f.glide = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = sinceLast.coerceIn(Design.MOTION_FOCUS_MIN, Design.MOTION_FOCUS)
            interpolator = null                       // edges are eased individually below
            addUpdateListener {
                val t = it.animatedValue as Float
                val base = easeOut.getInterpolation(t)
                // Fluid: the leading edge runs ~30 % ahead in time, then both settle together
                val lead = if (fluid) easeOut.getInterpolation(minOf(1f, t * LEAD_AHEAD)) else base
                f.rect.set(
                    lerp(from.left, to.left, if (movingRight) base else lead),
                    lerp(from.top, to.top, if (movingDown) base else lead),
                    lerp(from.right, to.right, if (movingRight) lead else base),
                    lerp(from.bottom, to.bottom, if (movingDown) lead else base)
                )
                invalidate()
            }
            start()
        }
    }

    private fun pulse(from: Float = Design.PRESS_SQUEEZE, by: HeldBy? = null) {
        if (quiet) return
        val f = at
        if (from == Design.PRESS_SQUEEZE && lipHeight > 0f && selRow > 0 && ValueAnimator.areAnimatorsEnabled()) return pushDown(f, by)
        f.pressAnim?.cancel()
        f.pressAnim = ValueAnimator.ofFloat(from, 1f).apply {
            duration = Design.MOTION_PRESS
            interpolator = easeOut
            addUpdateListener {
                f.press = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    // =====================================================================
    // THE KEYBOARD'S LIGHT AND THE CHUNKY KEYS (1.4)
    // Light moves, keys don't: letters light up as the keyboard opens and as the page changes, a new theme spreads over
    // the old one. The only thing that moves is a chunky key, because it's pressed. Any press ends them in that frame.
    // =====================================================================
    private var opening = 1f; private var openAnim: ValueAnimator? = null
    private var pageLight: PageLight? = null; private var pageAnim: ValueAnimator? = null
    private var wave: Wave? = null; private var waveAnim: ValueAnimator? = null

    /** A page's labels lighting up from ([x], [y]); the ones in [still] were there before and don't change. */
    private class PageLight(val x: Float, val y: Float, val far: Float, val still: Set<RectF>) { var ms = 0f }
    /** The theme before, as a picture, giving way from ([x], [y]). */
    private class Wave(val old: android.graphics.Bitmap, val x: Float, val y: Float, val glow: Float) {
        var at = 0f; var last = SystemClock.uptimeMillis(); var slow = 0
        val paint = Paint(); val shader = android.graphics.BitmapShader(old, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        val light = Paint()
    }

    private fun lightMoves() = !quiet && settings.motion != HighlightMotion.INSTANT && ValueAnimator.areAnimatorsEnabled()
    private fun play(ms: Long, ease: android.animation.TimeInterpolator?, frame: (Float) -> Unit) = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = ms; interpolator = ease
        addUpdateListener { frame(it.animatedValue as Float); invalidate() }
        start()
    }
    private fun farthest(x: Float, y: Float) = kotlin.math.hypot(max(x, width - x), max(y, height - y))

    /** The keyboard's window opens: keys and highlight are there, letters and icons go from faint to full. */
    fun lightUp() {
        if (clear || !lightMoves()) return
        openAnim?.cancel()
        openAnim = play(Design.LIGHT_OPEN, null) {
            val x = ((it * Design.LIGHT_OPEN + Design.LIGHT_OPEN_HEAD) / (Design.LIGHT_OPEN + Design.LIGHT_OPEN_HEAD)).coerceIn(0f, 1f)
            opening = if (it >= 1f) 1f else x * x * x * (x * (6f * x - 15f) + 10f)
        }
    }

    /** The keys of the page showing, by place: what [lightPage] compares the next one with. */
    private fun pageKeys(): Map<RectF, Key>? = if (!lightMoves() || width == 0) null else HashMap<RectF, Key>().also { m ->
        allRows().let { rows -> rows.forEachIndexed { r, row -> row.forEachIndexed { c, key -> m[keyRect(r, row, c)] = key } } } }
    /** A new page: the labels that changed light up, from the ?123 key outwards (or your highlight, where Lean keys has hidden it). */
    private fun lightPage(before: Map<RectF, Key>?) {
        if (before == null) return
        val from = RectF(targetRect()); val still = HashSet<RectF>()
        allRows().let { rows -> rows.forEachIndexed { r, row -> row.forEachIndexed { c, key ->
            val rect = keyRect(r, row, c)
            if (r == 0 || before[rect] == key) still += rect
            if (key.type == KeyType.LAYER) from.set(rect)
        } } }
        val light = PageLight(from.centerX(), from.centerY(), farthest(from.centerX(), from.centerY()), still)
        pageLight = light
        pageAnim = play(Design.LIGHT_KEY + Design.LIGHT_REACH, null) {
            light.ms = it * (Design.LIGHT_KEY + Design.LIGHT_REACH); if (it >= 1f) pageLight = null
        }
    }

    /** How strongly a key's label shows now. */
    private fun labelLight(rect: RectF, focused: Boolean): Float {
        val p = pageLight
        if (p == null || focused || rect in p.still) return opening
        val t = (p.ms - Design.LIGHT_REACH * kotlin.math.hypot(rect.centerX() - p.x, rect.centerY() - p.y) / p.far) / Design.LIGHT_KEY
        return opening * lerp(Design.LIGHT_KEY_FROM, 1f, easeOut.getInterpolation(t.coerceIn(0f, 1f)))
    }
    /** Everything drawn on the keys from here on, at this strength: the paints' own, so no picture layer is needed. */
    private fun inkAt(strength: Float) {
        val step = (strength * LIGHT_STEPS).roundToInt()
        val f = if (step >= LIGHT_STEPS) null else lightSteps[step] ?: android.graphics.PorterDuffColorFilter(
            Contrast.withAlpha(Color.BLACK, 255 * step / LIGHT_STEPS), android.graphics.PorterDuff.Mode.DST_IN).also { lightSteps[step] = it }
        if (f === badges.strength) return
        textPaint.colorFilter = f; iconPaint.colorFilter = f; hintPaint.colorFilter = f; fillPaint.colorFilter = f; badges.strength = f
    }
    private val lightSteps = arrayOfNulls<android.graphics.ColorFilter>(LIGHT_STEPS)

    /** False once this device has shown it's too slow for a spread to look good. */
    private var spreads = true
    /** The keyboard as it looks this moment. */
    private fun picture() = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888).also { val c = Canvas(it); onDraw(c); if (solidBehind != 0) c.drawColor(solidBehind, android.graphics.PorterDuff.Mode.DST_OVER) }
    /** The two colours that fill the keyboard, as they're seen. */
    private fun grounds() = intArrayOf(colBackground, colKey).map { if (Color.alpha(it) == 255) it else Contrast.over(it, solidBehind or Color.BLACK) }
    /** How much light the spread carries on its edge: all of it between themes too alike to see one replace the other, none between clearly different ones. */
    private fun edgeLight(old: List<Int>): Float {
        val apart = old.zip(grounds()).maxOf { (a, b) -> (kotlin.math.abs(Color.red(a) - Color.red(b)) + kotlin.math.abs(Color.green(a) - Color.green(b)) + kotlin.math.abs(Color.blue(a) - Color.blue(b))) / 3f }
        return ((Design.LIGHT_WAVE_APART - apart) / (Design.LIGHT_WAVE_APART - Design.LIGHT_WAVE_ALIKE)).coerceIn(0f, 1f)
    }
    private fun spreadFrom(old: android.graphics.Bitmap, oldGrounds: List<Int>) {
        waveAnim?.cancel()
        val from = targetRect(); val w = Wave(old, from.centerX(), from.centerY(), edgeLight(oldGrounds))
        wave = w
        waveAnim = play(Design.LIGHT_WAVE, Design.EASE_WAVE) {
            w.at = it; if (it >= 1f) wave = null
            val now = SystemClock.uptimeMillis(); if (now - w.last > Design.LIGHT_SLOW_FRAME) w.slow++; w.last = now
            if (wave != null && w.slow >= Design.LIGHT_SLOW_FRAMES) { spreads = false; wave = null; waveAnim?.cancel() }
        }
    }
    /** The old theme over the new one, cut away by a soft circle that grows from the highlighted key. One rectangle, no layer. */
    private fun drawWave(canvas: Canvas) {
        val w = wave ?: return
        if (w.old.width != width || w.old.height != height) { wave = null; return }       // the keyboard changed size meanwhile
        val edge = u(Design.LIGHT_WAVE_EDGE); val front = max(1f, w.at * (farthest(w.x, w.y) + edge)); val inner = max(0f, front - edge)
        val at = FloatArray(WAVE_STOPS) { (inner + (front - inner) * it / (WAVE_STOPS - 1)) / front }
        val mask = IntArray(WAVE_STOPS) { val t = ((at[it] * front - front + edge) / edge).coerceIn(0f, 1f); Contrast.withAlpha(Color.BLACK, (255 * t * t * (3 - 2 * t)).roundToInt()) }
        w.paint.shader = android.graphics.ComposeShader(w.shader, android.graphics.RadialGradient(w.x, w.y, front, mask, at, android.graphics.Shader.TileMode.CLAMP), android.graphics.PorterDuff.Mode.DST_IN)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), w.paint)
        // Fades in and out at the ends, so the first and last frames are exactly the two themes
        val glow = w.glow * (Design.LIGHT_WAVE_FADE * min(w.at, 1f - w.at)).coerceIn(0f, 1f); if (glow <= 0f) return
        // A rounded swell, not a peak: no bright line to catch the eye
        val back = front - u(Design.LIGHT_WAVE_TAIL)
        val from = max(0f, back) / front
        val spots = FloatArray(WAVE_STOPS) { from + (1f - from) * it / (WAVE_STOPS - 1) }
        val shine = IntArray(WAVE_STOPS) { val s = kotlin.math.sin(Math.PI * (spots[it] * front - back) / (front - back)).toFloat(); Contrast.withAlpha(colAccent, (Design.LIGHT_WAVE_GLOW * glow * s * s).roundToInt()) }
        w.light.shader = android.graphics.RadialGradient(w.x, w.y, front, shine, spots, android.graphics.Shader.TileMode.CLAMP)
        val saved = canvas.save()
        if (tv) canvas.clipPath(Path().apply { addRoundRect(tvPanel(), u(20f), u(20f), Path.Direction.CW) }) else if (splitOn) canvas.clipPath(splitPanelsPath())
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), w.light)
        canvas.restoreToCount(saved)
    }
    internal fun waveLightForCheck() = wave?.glow

    /** A press: whatever is still lighting up is done, in this frame. Keys being held stay down. */
    fun finishLight() {
        if (quiet) return
        for (a in arrayOf(openAnim, pageAnim, waveAnim, partAnim)) if (a?.isStarted == true) a.end()
        for (f in arrayOf(leftFocus, rightFocus)) if (f.downBy == null) lift(f)
    }

    /** For the checks: what is still lighting up, spreading or down. */
    internal fun lightForCheck() = listOfNotNull("opening $opening".takeIf { opening < 1f }, "page".takeIf { pageLight != null }, "wave".takeIf { wave != null }, "parting".takeIf { partAnim != null },
        "left key down".takeIf { leftFocus.down > 0f }, "right key down".takeIf { rightFocus.down > 0f })
    /** The theme's lip under its keys (0: flat keys). */
    private val lipHeight get() = if ((look?.lip ?: 0) != 0) u(Design.RETRO_LIP_DP) else 0f
    /** [f]'s key goes down onto its lip, and stays while [by] holds it (null: a tap). */
    private fun pushDown(f: Focus, by: HeldBy?) {
        if (by == null && f.downBy != null) return             // a repeat while it's held
        f.upAnim?.cancel()
        f.down = 1f; f.downBy = by; f.downAt = SystemClock.uptimeMillis()
        if (by == null) comeUp(f)
        invalidate()
    }
    private fun letUp(by: HeldBy) { for (f in arrayOf(leftFocus, rightFocus)) if (f.downBy == by) comeUp(f) }
    private fun comeUp(f: Focus) {
        f.downBy = null
        val speed = kotlin.math.sqrt(Design.KEY_UP_STIFFNESS)
        f.upAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Design.KEY_UP; interpolator = null
            startDelay = max(0L, Design.KEY_DOWN_MIN - (SystemClock.uptimeMillis() - f.downAt))
            addUpdateListener { val t = it.animatedValue as Float; val x = speed * t * Design.KEY_UP / 1000f
                f.down = if (t >= 1f) 0f else (1f + x) * kotlin.math.exp(-x); invalidate() }
            start()
        }
    }
    private fun lift(f: Focus) { if (f.down == 0f) return; f.upAnim?.cancel(); f.down = 0f; f.downBy = null; invalidate() }
    /** Every key up, whatever held it (the keyboard closes, or a controller goes). */
    fun liftKeys() { lift(leftFocus); lift(rightFocus) }
    /** How far down the key at ([r], [c]) is, in pixels. */
    private fun downAt(r: Int, c: Int): Float {
        if (leftFocus.down == 0f && rightFocus.down == 0f) return 0f
        val f = if (at.row == r && at.col == c) at else if (halves) (if (at === leftFocus) rightFocus else leftFocus).takeIf { it.row == r && it.col == c } else null
        return (f?.down ?: 0f) * lipHeight
    }

    private fun fadeCombo(show: Boolean) {
        comboAnim?.cancel()
        comboAnim = ValueAnimator.ofFloat(comboFade, if (show) 1f else 0f).apply {
            duration = Design.MOTION_FADE
            interpolator = Design.ease(arriving = show)
            addUpdateListener {
                comboFade = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    // =====================================================================
    // CALLED BY THE KEYBOARD SERVICE
    // =====================================================================
    /**
     * Runs [block] (D-pad steps for the tour's demos) without anything showing: the highlight is put
     * back where it was afterwards, and nothing lights, sounds or animates. The tour uses it to work
     * out how long a demo's run takes before playing it.
     */
    fun <T> dryRun(block: () -> T): T {
        if (quiet) return block()          // already inside one: carry on from where it is
        val row = selRow; val col = selCol; val centre = preferredCentre
        val was = Triple(layer, layerBeforeClips, shiftState); val wasMore = more
        val sel = selecting to selectedCount
        val (fb, ls, demoIn) = Triple(feedback, listener, onDemoInput)
        // Presses are walked through too (a ?123 press changes where the next key is), silently
        feedback = null; listener = null; onDemoInput = null
        quiet = true
        try { return block() } finally {
            selRow = row; selCol = col; preferredCentre = centre
            layer = was.first; layerBeforeClips = was.second; shiftState = was.third; more = wasMore
            selecting = sel.first; selectedCount = sel.second
            feedback = fb; listener = ls; onDemoInput = demoIn
            quiet = false
        }
    }

    /** One D-pad step towards the first key of [type] (Shift, ?123). True when it's there, null if there's none. */
    fun stepToKey(type: KeyType, wrap: Boolean = false): Boolean? {
        val rows = allRows()
        val r = rows.indexOfFirst { row -> row.any { it.type == type } }
        if (r < 0) return null
        val c = rows[r].indexOfFirst { it.type == type }
        clampFocus()
        if (selRow != r) { moveFocus(0, if (r > selRow) 1 else -1); return false }
        if (selCol != c) { moveFocus(sideways(rows[r].size, c, wrap), 0); return false }
        return true
    }
    private var quiet = false

    fun moveFocus(dx: Int, dy: Int) {
        if (quiet) {                       // a dry run: the same move, nothing shown
            moveFocusQuietly(dx, dy)
            return
        }
        finishLight()
        demoMove(dx, dy)
        val a = accents
        if (a != null && a.open) {
            // Accents open: left and right choose, up and down do nothing
            if (dx != 0) chooseAccent((a.index + dx).coerceIn(0, a.list.lastIndex))
            return
        }
        if (a != null) resetAccents().also { invalidate() }     // moving away before they opened
        step(dx, dy)
    }

    /** One step of the highlight itself. */
    private fun step(dx: Int, dy: Int) {
        val rows = allRows()
        var wrapped = false
        if (dx != 0) {
            val keys = reach(rows[selRow])
            wrapped = selCol + dx !in keys
            selCol = around(selCol + dx, keys)
            preferredCentre = null
            skipGap(dx)
        } else if (dy != 0) {
            val target = preferredCentre ?: centreOf(rows[selRow], selCol)
            preferredCentre = target
            val next = rowAfter(selRow, dy, rows.size)
            wrapped = if (dy < 0) next > selRow else next < selRow
            selRow = next
            selCol = nearestCol(rows[selRow], target)
            skipGap(0)
        }
        feedback?.move()
        animateFocus(wrapped)
    }

    /**
     * While RT is held the hint chips cover the top bar, so its tools can't be seen: the highlight steps over that
     * row as if it weren't there (it used to glide about under the chips, and A would use a tool you couldn't see).
     */
    private val stripCovered get() = heldShift && settings.comboHints
    private fun rowAfter(from: Int, dy: Int, count: Int): Int {
        var next = (from + dy + count) % count
        if (next == 0 && stripCovered && count > 1) next = (next + dy + count) % count
        if (halves) allRows().let { rows -> repeat(count) { if (!usable(rows[next])) next = (next + dy + count) % count } }
        return next
    }
    internal fun focusRowForCheck() = selRow
    internal fun focusColForCheck() = selCol
    /** The tour: the letter the highlight is on, as shown (null on anything that isn't a letter or digit). */
    fun focusedLetter(): String? {
        val rows = allRows(); clampFocus()
        val key = rows.getOrNull(selRow)?.getOrNull(selCol) ?: return null
        return if (key.type == KeyType.CHAR || key.type == KeyType.DIGIT) displayLabel(key) else null
    }
    internal fun languageForCheck() = settings.language

    private fun moveFocusQuietly(dx: Int, dy: Int) {
        val rows = allRows()
        if (dx != 0) {
            val size = rows[selRow].size
            selCol = (selCol + dx + size) % size
            preferredCentre = null
            skipGap(dx)
        } else if (dy != 0) {
            val target = preferredCentre ?: centreOf(rows[selRow], selCol)
            preferredCentre = target
            selRow = rowAfter(selRow, dy, rows.size)
            selCol = nearestCol(rows[selRow], target)
            skipGap(0)
        }
    }

    /** Where the highlight should be: on a key, or on an accent while they're open. */
    private fun targetRect(): RectF {
        val a = accents
        if (a != null && a.open && at === heldFocus) return cellRect(a, a.index)
        clampFocus()
        val rows = allRows()
        return keyRect(selRow, rows[selRow], selCol)
    }

    /**
     * One D-pad step towards the key with this label (" " = the space bar) on the current layer.
     * Returns true when the highlight is already on it, null if the key isn't on this layer.
     * Used by the tour to type real words.
     */
    fun stepTowards(label: String, wrap: Boolean = false): Boolean? {
        val rows = allRows()
        var targetRow = -1
        var targetCol = -1
        rows.forEachIndexed { r, row ->
            row.forEachIndexed { c, key ->
                val hit = if (label == " ") key.type == KeyType.SPACE else if (label == "⌫") key.type == KeyType.DELETE
                else (key.type == KeyType.CHAR || key.type == KeyType.DIGIT) && displayLabel(key).equals(label, ignoreCase = true)
                if (hit && targetRow < 0) { targetRow = r; targetCol = c }
            }
        }
        if (targetRow < 0) return null
        clampFocus()
        if (selRow != targetRow) { moveFocus(0, if (targetRow > selRow) 1 else -1); return false }
        if (selCol != targetCol) { moveFocus(sideways(rows[selRow].size, targetCol, wrap), 0); return false }
        return true
    }

    /** Left or right towards [targetCol]; with [wrap], whichever way is shorter going round the row's edge. */
    private fun sideways(size: Int, targetCol: Int, wrap: Boolean): Int {
        if (!wrap) return if (targetCol > selCol) 1 else -1
        val right = (targetCol - selCol + size) % size
        return if (right <= size - right) 1 else -1
    }

    /** Demos: how many D-pad steps [stepTowards] will take to reach [label] from here (0 = already on it). */
    internal fun stepsTo(label: String, wrap: Boolean = false): Int = countSteps { stepTowards(label, wrap) }

    /** Demos: how many D-pad steps to the first key of [type] (the Delete key, say). */
    internal fun stepsToKey(type: KeyType, wrap: Boolean = false): Int = countSteps { stepToKey(type, wrap) }

    private fun countSteps(step: () -> Boolean?): Int {
        // a dry run: nothing drawn, no device input, and everything put back
        val r0 = selRow; val c0 = selCol; val p0 = preferredCentre; val q0 = quiet; var n = 0
        quiet = true
        try { while (n < 60 && step() == false) n++ } finally { quiet = q0; selRow = r0; selCol = c0; preferredCentre = p0 }
        return n
    }

    /** One D-pad step towards a tool in the top row (Copy, the clipboard clock…). True when it's there. */
    fun stepToTool(tool: Tool): Boolean? {
        val rows = allRows()
        val r = rows.indexOfFirst { row -> row.any { it.type == KeyType.TOOL && it.tool == tool } }
        if (r < 0) return null
        val c = rows[r].indexOfFirst { it.type == KeyType.TOOL && it.tool == tool }
        clampFocus()
        if (selRow != r) { moveFocus(0, if (r > selRow) 1 else -1); return false }
        if (selCol != c) { moveFocus(if (c > selCol) 1 else -1, 0); return false }
        return true
    }

    /**
     * Demos: a face button's shortcut (X Delete, Y Space, Start Enter). The device lights [button] and the key
     * acts, while the highlight stays where it is. [lit] false: a held button repeating, without lighting again.
     */
    fun pressShortcut(button: String, type: KeyType, lit: Boolean = true) {
        if (lit) onDemoInput?.invoke(button, null)
        when (type) {
            KeyType.DELETE -> { feedback?.delete(); listener?.onDelete() }
            KeyType.SPACE -> { feedback?.space(); listener?.onText(" ") }
            KeyType.ENTER -> { feedback?.confirm(); listener?.onEnter() }
            else -> Unit
        }
    }

    /** Demos: [button] held down or let go, as the device picture shows it. */
    fun holdButton(button: String, down: Boolean) { onDemoInput?.invoke(button, down) }

    fun pressSelected() {
        onDemoInput?.invoke("A", null)
        clampFocus()
        if (!quiet) truthCheck?.let { report ->
            val rows = allRows()
            val key = rows[selRow][selCol]
            val what = if (key.tool == Tool.WORD) "the word \"${key.label}\"" else "\"${displayLabel(key)}\""
            // (a highlight waiting to be placed is drawn on its key in the very next frame)
            if (focusReady && !keyRect(selRow, rows[selRow], selCol).contains(focusRect.centerX(), focusRect.centerY()))
                report("$what was pressed while the highlight showed somewhere else")
            if (key.tool == Tool.WORD) checkWordSeen(key.label)
        }
        press(allRows()[selRow][selCol])
    }

    /** R2 tap: off -> next letter only -> caps lock -> off. */
    /** RT, or the Shift key itself ([fromKey]: that's the key being pressed, not RT). */
    fun cycleShift(fromKey: Boolean = false) {
        if (!fromKey) onDemoInput?.invoke("RT", null)
        if (layer == Layer.SYMBOLS && !settings.numberRow) {
            more = !more
            if (more) feedback?.on() else feedback?.off()
            invalidate()
        }
        if (layer != Layer.LETTERS) return
        shiftState = when (shiftState) {
            ShiftState.OFF -> ShiftState.ONCE.also { feedback?.on() }
            ShiftState.ONCE -> ShiftState.LOCK.also { feedback?.lock() }
            ShiftState.LOCK -> ShiftState.OFF.also { feedback?.off() }
        }
        invalidate()
    }

    /** Back to lowercase, hints gone at once (used by the tour between pages). */
    fun resetShift() {
        shiftState = ShiftState.OFF
        heldShift = false
        tips.removeCallbacks(showTips)
        comboAnim?.cancel()
        comboFade = 0f
        invalidate()
    }

    /** R2 held: capitals on the keys at once; the RT combos fade in over the tool strip a moment later ([Design.TIPS_WAIT_MS]). */
    fun setHeldShift(on: Boolean) {
        if (heldShift == on) return
        if (on) finishLight()
        onDemoInput?.invoke("RT", on)
        heldShift = on
        tips.removeCallbacks(showTips)
        if (!settings.comboHints && !splitOn) comboFade = 0f
        else if (on) tips.postDelayed(showTips, Design.TIPS_WAIT_MS) else if (comboFade > 0f) fadeCombo(false)
        // On the top bar when the chips come over it: down onto the row below, so the highlight is always on something you can see
        if (on) eachFocus { if (stripCovered && selRow == 0 && allRows().size > 1 && (accents?.open != true)) {
            val rows = allRows(); val target = preferredCentre ?: centreOf(rows[0], selCol)
            preferredCentre = target; selRow = 1; selCol = nearestCol(rows[1], target); skipGap(0)
            animateFocus()
        } }
        invalidate()
    }

    /** Demos: back to the letters, without a sound. */
    fun resetLayer() {
        if (layer == Layer.LETTERS) return
        layer = Layer.LETTERS
        clampFocus()
        invalidate()
    }

    /** Demos: the highlight onto the first key of [type] (Shift, say), which has no letter to look for. */
    fun focusKey(type: KeyType) {
        allRows().forEachIndexed { r, row ->
            val c = row.indexOfFirst { it.type == type }
            if (c >= 0) { goTo(r, c); animateFocus(); return }
        }
    }

    /** Demos: the highlight straight onto the key labelled [label] (no glide), for a picture of one moment. */
    internal fun focusLabelNow(label: String) {
        allRows().forEachIndexed { r, row ->
            val c = row.indexOfFirst { (it.type == KeyType.CHAR || it.type == KeyType.DIGIT) && displayLabel(it).equals(label, ignoreCase = true) }
            if (c >= 0) { goTo(r, c); animateFocus(snap = true); return }
        }
    }

    /** LT, or the ?123 key itself ([fromKey]: that's the key being pressed, not LT). */
    fun toggleLayer(fromKey: Boolean = false) {
        if (!fromKey) onDemoInput?.invoke("LT", null)
        val foci = if (twoStickOn) listOf(leftFocus, rightFocus) else listOf(at)
        val centres = foci.map { f -> on(f) { clampFocus(); centreOf(allRows()[selRow], selCol) } }
        if (!fromKey) finishLight()                       // (the ?123 key's own press has, and it may be on its way down)
        val before = pageKeys()
        layer = when (layer) {
            // Text boxes: letters <-> symbols. Number boxes go round all three:
            // number pad -> letters -> symbols -> number pad, so every character is reachable.
            Layer.LETTERS -> Layer.SYMBOLS.also { feedback?.on() }
            Layer.SYMBOLS -> (if (numeric) Layer.NUMPAD else Layer.LETTERS).also { feedback?.off() }
            Layer.NUMPAD -> Layer.LETTERS.also { feedback?.on() }
            Layer.CLIPS -> Layer.LETTERS.also { feedback?.off() }
        }
        foci.forEachIndexed { i, f -> on(f) {
            clampFocus()
            selCol = nearestCol(allRows()[selRow], centres[i])
            preferredCentre = null
            if (twoStickOn) settle()
            animateFocus()
        } }
        lightPage(before)
    }

    // Quick symbols (1.3, MaestroLiendre): hold LT, press A on a symbol, let go, and you're back on your letter, like
    // RT for one capital. A tap on LT still just swaps the layer, exactly as before.
    private var quickFrom: Pair<Layer, List<Triple<Focus, Int, Int>>>? = null
    /** LT down: the next layer as always, remembering where you were. */
    fun quickLayerStart() {
        quickFrom = layer to (if (twoStickOn) listOf(leftFocus, rightFocus) else listOf(at)).map { Triple(it, it.row, it.col) }
        toggleLayer()
    }
    /** LT let go: after typing with it held ([used]), straight back to the layer and key you came from. */
    fun quickLayerEnd(used: Boolean) {
        val from = quickFrom ?: return
        quickFrom = null
        if (!used || layer == from.first || layer == Layer.CLIPS) return
        finishLight(); val before = pageKeys()
        layer = from.first
        feedback?.off()
        from.second.forEach { (f, row, col) -> on(f) {
            selRow = row; selCol = col
            clampFocus()
            preferredCentre = null
            animateFocus()
        } }
        lightPage(before)
    }
    internal fun layerForCheck() = layer.name

    fun isClipsOpen() = layer == Layer.CLIPS

    fun toggleClips() {
        if (layer == Layer.CLIPS) {
            closeClips(focusOnHistoryButton = true)
            feedback?.off()
        } else {
            openClips()
        }
    }

    private fun openClips() {
        layerBeforeClips = layer
        layer = Layer.CLIPS
        selRow = 1
        selCol = 0
        preferredCentre = null
        feedback?.on()
        animateFocus()
    }

    fun closeClips(focusOnHistoryButton: Boolean) {
        if (layer != Layer.CLIPS) return
        onClipsClosed?.invoke()
        layer = layerBeforeClips
        home()
        if (focusOnHistoryButton) goTo(0, toolRow.indexOfFirst { it.tool == Tool.HISTORY })
        animateFocus()
    }

    /** The highlight onto clip [index] in the clipboard (a pinned clip moved, and the highlight goes with it). */
    fun focusClip(index: Int) {
        if (layer != Layer.CLIPS) return
        allRows().forEachIndexed { r, row ->
            val c = row.indexOfFirst { it.type == KeyType.CLIP && it.index == index }
            if (c >= 0) { selRow = r; selCol = c; preferredCentre = null; animateFocus(); return }
        }
    }

    fun focusedClipIndex(): Int? {
        if (layer != Layer.CLIPS) return null
        clampFocus()
        val key = allRows()[selRow][selCol]
        return if (key.type == KeyType.CLIP) key.index else null
    }

    /** The clip shown as a "Removed" slot, waiting a moment so X can bring it back (see [ClipRemoval]). */
    var removedClip: Int? = null
        set(v) { field = v; invalidate() }

    /** Told when the clipboard closes, whatever closed it (a pending removal goes through then). */
    var onClipsClosed: (() -> Unit)? = null

    /** How many clips, from the top, are pinned (they carry a pin and stay; see [ClipboardHistory]). */
    var pinnedClips = 0
        private set
    fun setClips(list: List<String>, pinned: Int = 0) {
        clips = list.toList(); pinnedClips = pinned.coerceIn(0, clips.size)
        if (layer == Layer.CLIPS) clampFocus()
        invalidate()
    }

    fun setAutoShift(shouldCapitalise: Boolean) {
        if (shiftState == ShiftState.LOCK) return
        val target = if (shouldCapitalise) ShiftState.ONCE else ShiftState.OFF
        if (shiftState != target) {
            shiftState = target
            invalidate()
        }
    }

    fun setSelecting(on: Boolean, count: Int) {
        val before = showWords
        keepStripFocus {
            selecting = on
            selectedCount = count
        }
        if (before != showWords) fadeStripIn()
        invalidate()
    }

    fun setClipPreview(text: String?, private: Boolean = false) {
        clipPrivate = private
        clipPreview = text?.takeIf { !private }
            ?.replace('\n', ' ')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { if (it.length > 16) it.take(16) + "…" else it }
        invalidate()
    }

    /** Presses a key. Returns the text it typed (letters, symbols and digits), otherwise null. */
    private fun press(key: Key, by: HeldBy? = null): String? {
        if (key.type == KeyType.GAP) return null
        finishLight()
        pulse(by = by)
        when (key.type) {
            KeyType.CHAR, KeyType.DIGIT -> {
                feedback?.key()
                val text = displayLabel(key)
                if (!heldShift && layer == Layer.LETTERS && shiftState == ShiftState.ONCE && key.type == KeyType.CHAR) {
                    shiftState = ShiftState.OFF
                }
                invalidate()
                listener?.onText(text)
                return text
            }
            KeyType.SPACE -> {
                feedback?.space()
                listener?.onText(" ")
            }
            KeyType.ENTER -> {
                feedback?.confirm()
                if (by == null || listener?.onEnterDown(by) != true) listener?.onEnter()
            }
            KeyType.DELETE -> {
                feedback?.delete()
                listener?.onDelete()
            }
            KeyType.SHIFT -> cycleShift(fromKey = true)
            KeyType.LAYER -> toggleLayer(fromKey = true)
            KeyType.TOOL -> when (key.tool) {
                Tool.HISTORY -> toggleClips()
                Tool.PASTE -> {
                    feedback?.confirm()
                    listener?.onTool(Tool.PASTE)
                }
                Tool.CUT, Tool.COPY -> {
                    feedback?.key()
                    listener?.onTool(key.tool)
                }
                Tool.WORD -> {
                    feedback?.space()
                    listener?.onWord(key.label)
                }
                // Select, select all and settings play their own sounds
                else -> key.tool?.let { listener?.onTool(it) }
            }
            KeyType.CLIP -> {
                if (key.index == removedClip) return null      // a removed slot pastes nothing: X brings it back
                feedback?.confirm()
                listener?.onClip(key.index)
                closeClips(focusOnHistoryButton = false)
            }
            KeyType.EMPTY, KeyType.GAP -> Unit
        }
        return null
    }

    // =====================================================================
    // SIZE AND POSITIONS
    // =====================================================================
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        // Height at the chosen size, before any shrinking: 6+26+4+4×31+3×4+6 = 178 dp
        // (TV mode adds the preview line and keeps a safe margin at the bottom of the screen)
        val screenHeight = resources.displayMetrics.heightPixels.toFloat()
        val tvExtraDp = if (tv) TV_PREVIEW_DP + Design.SPACE_XS + 2 * (TV_PANEL_PAD + 1f - EDGE_DP) else 0f
        val numberRowDp = if (settings.numberRow) NUM_ROW_DP + NUM_ROW_GAP_DP else 0f
        val designHeight = (designHeightDp() + tvExtraDp + numberRowDp) * dp * sizeScales[sizeLevel]
        val share = if (tv) TV_SCREEN_SHARE else MAX_SCREEN_SHARE
        // (the line's room is inside the share too, so the app never loses more of the screen to a big keyboard)
        var newFit = min(1f, (screenHeight * share - max(0f, systemBottom - EDGE_DP * dp)) / designHeight)
        if (keepProportions && !tv && previewFit > 0f) {
            newFit = previewFit
        } else if (keepProportions && !tv) {
            // A preview narrower than the real keyboard: shrink the height to match, so the
            // keys keep their real shape and the hints their real size relative to the keys
            val realWidth = min(resources.displayMetrics.widthPixels.toFloat(), maxWidth)
            val given = MeasureSpec.getSize(widthSpec).toFloat()
            // ...but never below 3/4, so letters and hints stay readable in a small preview
            if (given > 0f && given < realWidth) newFit = min(newFit, max(PREVIEW_MIN_FIT, given / realWidth))
            // ...and never taller than the space it's given (the tour's stage)
            if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) {
                val room = MeasureSpec.getSize(heightSpec).toFloat()
                if (room > 0f) newFit = min(newFit, max(PREVIEW_FLOOR_FIT, room / designHeight))
            }
        }
        if (newFit != fit) {
            fit = newFit
            badges.scale = scale
            focusReady = false
        }
        val wasSplit = splitOn
        splitOn = splitFits(MeasureSpec.getSize(widthSpec).toFloat())
        if (wasSplit != splitOn) { focusReady = false; preferredCentre = null; clampFocus() }
        // Two-stick starts or stops with Split. With Lean keys that can change the rows, so the height is worked out once more
        if (refreshTwoStick() && !measuringAgain) {
            measuringAgain = true
            try { return onMeasure(widthSpec, heightSpec) } finally { measuringAgain = false }
        }
        val h = bodyTop + bodyHeight + (if (tv) u(TV_PANEL_PAD) + u(1f) else edge) + tvBottomMargin() + splitLift + lineRoom
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), h.roundToInt())
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        // Lean keys: a ".com" key's width follows the screen and the size (known only now), so the page is built again when it changed
        if (settings.leanKeys && kotlin.math.abs(endingMinUnits() - leanEndingMin) > 0.005f) { buildPages(); clampFocus(); skipGap(0); invalidate() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        focusReady = false
    }

    private fun contentWidth() =
        if (tv) min(width * (1f - 2 * TV_SAFE_SIDE), u(TV_WIDTH_DP))      // compact: shorter D-pad trips
        else min(width - 2 * edge, maxWidth)
    private fun contentLeft() = (width - contentWidth()) / 2f

    /** Top of the keys area: in TV mode the preview line sits above the tool strip. */
    private val keysTop get() = contentTop + if (tv) previewHeight + gap else 0f
    /** Where the content starts. In TV mode the floating panel's padding and its edge sit above it, inside the view. */
    private val contentTop get() = if (tv) u(TV_PANEL_PAD) + u(1f) else edge
    private val previewHeight get() = u(TV_PREVIEW_DP)

    /** TV mode keeps clear of the screen's bottom edge (about 5 %, Android TV's safe area). */
    /** What the keyboard's own margin under the keys lacks to clear Android's line: the same in every way of typing. */
    private val lineRoom get() = max(0f, systemBottom - if (tv) tvBottomMargin() else edge)
    private fun tvBottomMargin() = if (tv) resources.displayMetrics.heightPixels * TV_SAFE_BOTTOM else 0f

    /*
     * Rows: the tool strip, the optional number row, then four equal slots. The keyboard is the
     * same height on every page (letters, symbols, number pad, clipboard), so it never jumps when
     * you switch. Pages without the number row (number pad, clipboard) get slightly taller keys.
     */
    private val numRowHeight get() = u(NUM_ROW_DP)
    /** A little more air under the number row than between key rows, so it reads as its own shelf. */
    private val numRowGap get() = u(NUM_ROW_GAP_DP)
    private val bodyTop get() = keysTop + toolHeight + gap
    /** The keys' frame: four full rows, or the three Lean keys leaves. Every page keeps it, so the keyboard never jumps. */
    private val frameRows get() = leanRows ?: 4
    private val bodyHeight get() = (if (settings.numberRow) numRowHeight + numRowGap else 0f) + frameRows * keyHeight + (frameRows - 1) * gap - splitLift
    private val numberRowSpace get() = if (hasNumberRow) numRowHeight + numRowGap else 0f
    /** A full key's height: the frame shared out between its rows (the same on every page). */
    private val slotHeight get() = (bodyHeight - numberRowSpace - (frameRows - 1) * gap) / frameRows

    private fun bodyIndex(r: Int) = r - if (hasNumberRow) 2 else 1
    private fun rowTop(r: Int): Float = when {
        r == 0 -> keysTop
        hasNumberRow && r == 1 -> bodyTop
        else -> bodyTop + numberRowSpace + bodyIndex(r) * (slotHeight + gap)
    }

    private fun rowHeight(r: Int) = when {
        r == 0 -> toolHeight
        hasNumberRow && r == 1 -> numRowHeight
        else -> slotHeight
    }

    /** The bottom slot, wherever the rows above end (the clipboard's button guide sits there). */
    private fun lastSlotTop() = bodyTop + bodyHeight - slotHeight

    /** For the checks: the floating TV panel, which must sit wholly inside the view. */
    internal fun tvPanelForTest() = tvPanel()

    private fun tvPanel(): RectF {
        // Even padding, so the nested corners stay parallel; the whole panel and its edge stay inside the view
        val pad = u(TV_PANEL_PAD)
        return RectF(contentLeft() - pad, contentTop - pad, contentLeft() + contentWidth() + pad, bodyTop + bodyHeight + pad)
    }

    /** Where a key is. Kept until the rows, the size or the place change; the answer is shared, so never change it (copy it first). */
    private fun keyRect(r: Int, row: List<Key>, col: Int): RectF {
        val rows = allRows()
        if (rows.getOrNull(r) !== row) return makeKeyRect(r, row, col)
        if (rectsOf !== rows || rectsWidth != width || rectsScale != scale || rectsTv != tv || rectsPart != apart) {
            keptRects = rows.mapIndexed { i, keys -> keys.indices.map { makeKeyRect(i, keys, it) } }
            rectsOf = rows; rectsWidth = width; rectsScale = scale; rectsTv = tv; rectsPart = apart
        }
        return keptRects[r][col]
    }
    private var keptRects: List<List<RectF>> = emptyList()
    private var rectsOf: List<List<Key>>? = null
    private var rectsWidth = 0
    private var rectsScale = 0f
    private var rectsTv = false
    private var rectsPart = 1f

    private fun makeKeyRect(r: Int, row: List<Key>, col: Int): RectF {
        val unit = if (splitOn) splitUnit else contentWidth() / Layouts.UNITS
        val origin = if (splitOn) splitKeysLeft(right = false) else contentLeft()
        val x = origin + keyLeftUnits(row, col) * unit
        val top = rowTop(r)
        val rect = RectF(x + gap / 2f, top, x + row[col].weight * unit - gap / 2f, top + rowHeight(r))
        // Parting: the tools stand in other places in Split, so each goes there from its own place on the normal keyboard
        if (r == 0 && splitOn && apart < 1f) {
            val whole = Layouts.toolRow(settings.selectAllButton, if (showWords) words else emptyList(), false, voiceAvailable, joinedColumns)
            val i = whole.indexOfFirst { it.type == row[col].type && it.tool == row[col].tool && it.label == row[col].label }
            if (i >= 0 && row[col].type == KeyType.TOOL) {
                val u = contentWidth() / Layouts.UNITS; val l = contentLeft() + ((Layouts.UNITS - rowWidth(whole)) / 2f + rowWidth(whole.take(i))) * u
                rect.left = between(l + gap / 2f, rect.left); rect.right = between(l + whole[i].weight * u - gap / 2f, rect.right)
            }
        }
        return rect
    }

    /** The whole tool strip's band (both windows in Split): for fading it as one. */
    private fun stripRect() =
        if (splitOn) RectF(splitKeysLeft(false), rowTop(0), splitKeysLeft(true) + splitHalf * splitUnit, rowTop(0) + toolHeight)
        else RectF(contentLeft(), rowTop(0), contentLeft() + contentWidth(), rowTop(0) + toolHeight)

    /** The tool strip as it's seen: one band, or one per window in Split. */
    private fun stripParts(): List<RectF> = if (!splitOn) listOf(stripRect()) else listOf(false, true).map { right ->
        RectF(splitKeysLeft(right), rowTop(0), splitKeysLeft(right) + splitHalf * splitUnit, rowTop(0) + toolHeight)
    }

    // =====================================================================
    // SPLIT: two windows, one at each side of the screen
    // =====================================================================
    /**
     * Split shows only where it fits: wide screens held sideways, never in TV mode (TV has its own floating panel).
     * Turned on in a narrow place (an upright handheld, a small preview), the keyboard is simply the normal one.
     */
    private var splitOn = false
    private var measuringAgain = false
    /** Previews that must show the normal keyboard (the tour's demos) turn this off. */
    var allowSplit = true
        set(v) { if (field != v) { field = v; requestLayout(); invalidate() } }
    internal fun splitOnForCheck() = splitOn
    /** Split or TV mode: the keyboard leaves gaps for the app to show through (Settings mustn't fill them with black). */
    val seeThrough: Boolean get() = splitOn || tv
    /**
     * In its own window (an app's keyboard) split and TV mode clear what's under them, so the app shows. Inside a
     * page (Settings) that would cut a hole through the page to the empty window behind (a black gap: Emre, 6 Nov),
     * so the page's keyboard turns it off and leaves the gap to what's drawn behind it.
     */
    var clearsBehind = true
    /** The solid colour behind a sample inside a page (0: an app is behind). With it, a new theme can spread to and from Clear too. */
    var solidBehind = 0
    /** Split: the space between the two windows, where the app shows (null when not split). */
    fun splitGap(): RectF? = if (!splitOn) null else splitPanel(false).let { l -> val r = splitPanel(true); RectF(l.right, l.top, r.left, l.bottom) }

    /** The widest half of any row, in units: half a row, or one column more in languages with odd columns. */
    private val splitHalf get() = Layouts.splitHalfUnits(settings.language)
    private val splitMargin get() = u(SPLIT_MARGIN_DP)
    /** The room under the two windows. It comes out of the keys (about a dp and a half each), so the keyboard is as tall
     *  as the normal one and the app behind never moves when you switch (1.4). */
    private val splitLift get() = if (splitOn) splitMargin * apart else 0f

    /**
     * A unit's width in Split: keys about twice as wide as tall, smaller only when the screen needs it.
     * The gap between the windows is the one the normal size has, at every size (Emre, 4 Nov: Large and Largest
     * squeezed it to the minimum, which looked odd). So bigger sizes make the keys taller and the letters bigger,
     * and the windows keep their place.
     */
    private fun splitUnitFor(w: Float): Float {
        // The gap the normal size has on this screen (keys at their natural width, or narrower if the screen needs it)
        val sidesNormal = 2 * (SPLIT_MARGIN_DP + 2 * EDGE_DP) * dp
        val normalUnit = min(SPLIT_UNIT_DP * dp, (w - sidesNormal - SPLIT_MIN_GAP_DP * dp) / (2 * splitHalf))
        val gapNormal = w - sidesNormal - 2 * splitHalf * normalUnit
        // ...kept at this size: the keys take whatever width is left beside it
        return (w - 2 * (splitMargin + 2 * edge) - gapNormal) / (2 * splitHalf)
    }
    private val splitUnit get() = between(contentWidth() / (2 * splitHalf), splitUnitFor(width.toFloat()))
    private fun between(joined: Float, split: Float) = if (apart == 1f) split else joined + (split - joined) * apart

    /**
     * Parting (1.4): the keyboard opens into its two halves, and closes up again, as one calm movement. [apart] is how far
     * it has come: 0 the halves touch, exactly where the normal keyboard's keys are, 1 they stand at the sides. Every place in
     * Split is worked out from it, so keys, words and highlight are drawn sharp at each step and nothing is stretched. While it
     * closes the keyboard still counts as split ([closing]), and turns into the normal one in the frame the halves meet.
     * A press finishes it at once ([finishLight]), so typing never waits. Too slow a device for it ([spreads]): it's simply there.
     */
    private var apart = 1f
    private var closing = false
    private var partAnim: ValueAnimator? = null
    private fun part(open: Boolean) {
        val from = if (partAnim != null) apart else if (open) 0f else 1f
        val running = partAnim; partAnim = null; running?.cancel()
        if (!open && !splitOn) return settlePart()          // it was turned on, but never fitted here
        closing = !open; apart = from
        var last = 0L; var slow = 0
        partAnim = play(Design.PART_MS, Design.EASE_STANDARD) {
            apart = from + ((if (open) 1f else 0f) - from) * it; focusReady = false
            val now = SystemClock.uptimeMillis(); if (last > 0L && now - last > Design.LIGHT_SLOW_FRAME) slow++; last = now
            if (slow >= Design.LIGHT_SLOW_FRAMES) spreads = false
            if (it >= 1f || !spreads) settlePart()
        }
    }
    private fun settlePart() {
        val running = partAnim; partAnim = null
        apart = 1f; focusReady = false
        if (closing) { closing = false; requestLayout() }
        running?.cancel(); invalidate()
    }
    internal val apartForCheck get() = if (splitOn) apart else 0f

    private fun splitFits(w: Float) = (settings.split || closing) && allowSplit && !tv &&
        resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE &&
        // a floor in real dp: Large and Largest narrow their keys to fit, a hair past it where the normal size only just fits (a Thor's lower screen)
        (splitUnitFor(w) >= SPLIT_MIN_UNIT_DP * dp * fit || w >= SplitRoom.need(splitHalf) * dp)

    /** The left edge of a window's keys. The windows sit in the bottom corners, the app showing between them. */
    private fun splitKeysLeft(right: Boolean) =
        between(contentLeft(), splitMargin + edge).let { if (!right) it else width - it - splitHalf * splitUnit }

    /** A window's panel: its keys with the keyboard's usual margin round them, its top flush with the view's top. */
    private fun splitPanel(right: Boolean): RectF {
        val outer = between(0f, splitMargin); val inner = splitKeysLeft(false) + splitHalf * splitUnit + edge
        val bottom = height - splitLift - lineRoom * apart
        return if (right) RectF(width - inner, 0f, width - outer, bottom) else RectF(outer, 0f, inner, bottom)
    }
    internal fun splitPanelsForCheck() = if (splitOn) listOf(splitPanel(false), splitPanel(true)) else emptyList()
    /** Demos: the split panels' corner and their hairline's colour and width, so a picture of them matches the real ones. */
    internal fun splitPanelCornerForDemo() = splitPanelCorner
    internal fun panelRingForDemo() = Contrast.withAlpha(Contrast.inkFor(colBackdrop), Design.ALPHA_FAINT_STRONG) to u(Design.STROKE_HAIRLINE)

    /** Nested corners stay parallel: the panel's corner is the keys' corner plus the margin between them. */
    private val splitPanelCorner get() = (corner + edge) * apart

    private fun splitPanelsPath() = Path().apply {
        val c = splitPanelCorner
        addRoundRect(splitPanel(false), c, c, Path.Direction.CW)
        addRoundRect(splitPanel(true), c, c, Path.Direction.CW)
    }

    // =====================================================================
    // DRAWING
    // =====================================================================
    override fun onDraw(canvas: Canvas) {
        if (tv) {
            // TV mode: a floating panel; the app or game stays visible around it
            if (clearsBehind) canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.SRC)
            val panel = tvPanel()
            fillPaint.color = if (clear) colBackground else Contrast.withAlpha(colBackground, Design.PANEL_TV)
            canvas.drawRoundRect(panel, u(20f), u(20f), fillPaint)
            ringPaint.color = Contrast.withAlpha(Contrast.inkFor(colBackdrop), Design.ALPHA_FAINT_STRONG)
            ringPaint.strokeWidth = u(Design.STROKE_HAIRLINE)
            canvas.drawRoundRect(panel, u(20f), u(20f), ringPaint)
            drawPreview(canvas)
        } else if (splitOn) {
            // Split: two windows, the app showing between them. Everything after this is kept inside the windows.
            if (clearsBehind) canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.SRC)
            val panels = splitPanelsPath()
            fillPaint.color = colBackground
            canvas.drawPath(panels, fillPaint)
            ringPaint.color = Contrast.withAlpha(Contrast.inkFor(colBackdrop), (Design.ALPHA_FAINT_STRONG * apart).roundToInt())
            ringPaint.strokeWidth = u(Design.STROKE_HAIRLINE)
            val c = splitPanelCorner; val hi = ringPaint.strokeWidth / 2f
            listOf(false, true).forEach { canvas.drawRoundRect(RectF(splitPanel(it)).apply { inset(hi, hi) }, c - hi, c - hi, ringPaint) }
            splitClip = canvas.save()
            canvas.clipPath(panels)
            drawPattern(canvas)
        } else {
            // SRC replaces what's there, so a see-through background really is see-through
            canvas.drawColor(colBackground, android.graphics.PorterDuff.Mode.SRC)
            drawPattern(canvas)
        }
        eachFocus { clampFocus() }
        val rows = allRows()
        if (!focusReady) {
            eachFocus { focusRect.set(targetRect()) }
            focusReady = true
        }
        val a = accents
        // The tool strip steps aside for the RT chips and for the accents, and fades in after a change
        followTeaching()
        val stripAlpha = (1f - max(max(tipsFade, teachFade), stripOut(a))).coerceIn(0f, 1f) * stripFade

        // 0. The number row's bar
        drawNumberBar(canvas, rows)
        // 0b. See-through: the tool strip gets a plate like the special keys, so its words and icons read on any app behind
        if (clear && stripAlpha > 0f) {
            fillPaint.color = fade(colSpecialKey, stripAlpha)
            stripParts().forEach { canvas.drawRoundRect(it, corner, corner, fillPaint) }
        }

        // 0c. Retro top bars: the pattern stops short of each word and icon, so they read cleanly
        // (not the black console's X: a broad, quiet shape, not lines through the words)
        if (!clear && stripAlpha > 0f && look?.pattern?.let { it != RetroLook.Pattern.NONE && it != RetroLook.Pattern.X } == true) drawClearings(canvas, rows[0], stripAlpha)

        // 1. Key backgrounds
        rows.forEachIndexed { r, row ->
            if (r == 0 && stripAlpha <= 0f) return@forEachIndexed
            row.forEachIndexed { c, key ->
                val bg = backgroundFor(key) ?: return@forEachIndexed
                fillPaint.color = if (r == 0) fade(bg, stripAlpha) else bg
                val down = downAt(r, c)
                val rect = keyRect(r, row, c).let { if (down > 0f) RectF(it).apply { top += down } else it }
                drawKeyShape(canvas, rect, fillPaint.color, r == 0, stripAlpha, jewel = isJewel(key, bg), down = down)
                // Key borders: on every key, but not on tool-strip buttons (they have no key shape), except the first word
                if (colEdge != 0 && (key.type != KeyType.TOOL || key.best)) {
                    ringPaint.color = if (r == 0) fade(colEdge, stripAlpha) else colEdge
                    ringPaint.strokeWidth = u(Design.STROKE_HAIRLINE)
                    val inset = ringPaint.strokeWidth / 2f
                    canvas.drawRoundRect(RectF(rect).apply { inset(inset, inset) }, corner - inset, corner - inset, ringPaint)
                }
            }
        }
        // 1b. Keys the tour points at (the button row being shown): a soft tint of your colour, never the
        // highlight's solid fill, so the key you're on stays obvious
        if (spotlight.isNotEmpty() && spotFade > 0f) rows.forEachIndexed { r, row ->
            if (r == 0 && stripAlpha <= 0f) return@forEachIndexed
            row.forEachIndexed { c, key ->
                if (key.hint == null || key.hint !in spotlight) return@forEachIndexed
                fillPaint.color = Contrast.withAlpha(colAccent, (Design.ALPHA_TINT_SOFT * spotFade).roundToInt())
                canvas.drawRoundRect(keyRect(r, row, c), corner, corner, fillPaint)
            }
        }
        if (stripAlpha > 0f) {
            val s = canvas.saveLayerAlpha(stripRect(), (stripAlpha * 255).roundToInt())
            drawWordDividers(canvas, rows[0])
            canvas.restoreToCount(s)
        }

        // 2. The gliding highlight, in the chosen style (while the accents are open it sits on their tray)
        // ...and none on the empty clipboard's note: it isn't something to pick (audit, 30 Oct 2026)
        val onNote = rows.getOrNull(selRow)?.getOrNull(selCol)?.type == KeyType.EMPTY
        val highlightHidden = a != null && a.open
        // (two-stick: the other half's highlight first, and it stays while this half's accents are open)
        val drawn = if (halves) listOf(if (at === leftFocus) rightFocus else leftFocus, at) else listOf(at)
        drawn.forEach { f -> on(f) {
            val hidden = highlightHidden && f === heldFocus
            if (f.ghostAlpha > 0f && !hidden) {
                fillPaint.color = Contrast.withAlpha(focusFill, ((focusFill ushr 24) * f.ghostAlpha).roundToInt())
                canvas.drawRoundRect(ghostRect, corner, corner, fillPaint)
            }
            if (!hidden && !onNote) drawHighlight(canvas)
        } }

        drawEnterHold(canvas, rows, if (highlightHidden) emptyList() else drawn)
        drawToolHold(canvas, rows, if (highlightHidden) emptyList() else drawn)

        // 3. Labels, icons, badges
        iconPaint.strokeWidth = u(Design.STROKE_ICON)
        rows.forEachIndexed { r, row ->
            val alpha = if (r == 0) stripAlpha else 1f
            if (alpha <= 0f) return@forEachIndexed
            val layerSaved = if (alpha < 1f) canvas.saveLayerAlpha(stripRect(), (alpha * 255).roundToInt()) else -1
            row.forEachIndexed { c, key ->
                // (the empty clipboard's note is never lit, so its words keep the colour that reads on the ground)
                val focused = key.type != KeyType.EMPTY && drawn.any { it.row == r && it.col == c && !(highlightHidden && it === heldFocus) }
                val place = keyRect(r, row, c); val down = downAt(r, c)
                val rect = if (down > 0f) RectF(place).apply { offset(0f, down / 2f) } else place    // centred on what shows of the key
                inkAt(labelLight(place, focused))
                if (focused && style == HighlightStyle.LIFT) {
                    // Lift: the content moves out with the lifted key by exactly the same step, so badges stay
                    // inside it on every key width (scaling made the space bar's badge overshoot, 28 Oct 2026)
                    val g = liftGrow(rect)
                    drawKeyContent(canvas, key, RectF(rect).apply { inset(-g, -g) }, focused = true)
                } else {
                    drawKeyContent(canvas, key, rect, focused)
                }
            }
            if (layerSaved >= 0) canvas.restoreToCount(layerSaved)
        }
        inkAt(1f)

        // 3b. NEW: the accents, over a dimmed keyboard
        drawAccentLayer(canvas, rows)

        // 3c. The first times with two sticks: what aims and what types, over each half
        val teach = teachFade * (1f - max(tipsFade, stripOut(a)))
        if (teach > 0f && (leanRow || splitOn)) {
            val saved = canvas.saveLayerAlpha(stripRect(), (teach * 255).roundToInt())
            if (leanRow) drawChipsIn(canvas, stripParts(), leanChips())
            else stripParts().forEachIndexed { i, area -> drawChips(canvas, area, colBackdrop, teachChips(i == 1)) }
            canvas.restoreToCount(saved)
        }

        // 4. RT combo chips, faded in over the tool strip (never over the accents: those come first)
        if (tipsFade > 0f && accents == null) {
            val saved = canvas.saveLayerAlpha(stripRect(), (tipsFade * 255).roundToInt())
            drawChipsIn(canvas, stripParts(), comboChips())
            canvas.restoreToCount(saved)
        }

        // 5. Button guide under the clipboard cards
        if (layer == Layer.CLIPS && settings.showHints) {
            val top = lastSlotTop()
            val guide: List<List<HintPart>> = if (clips.isEmpty() && removedClip == null) listOf(
                    chip(Job.CLOSE, "Back")
                ) else if (removedClip != null && focusedClipIndex() == removedClip) listOf(
                    chip(Job.DELETE, "Undo"),
                    chip(Job.CLOSE, "Back")
                ) else listOfNotNull(
                    chip(Job.TYPE, "Paste"),
                    // Y pins (or unpins) the clip you're on; with the pins full, only a pinned clip offers it
                    focusedClipIndex()?.let { i -> when {
                        i < pinnedClips -> chip(Job.SPACE, "Unpin")
                        pinnedClips < ClipboardHistory.MAX_PINS -> chip(Job.SPACE, "Pin")
                        else -> null
                    } },
                    chip(Job.DELETE, "Remove"),
                    chip(Job.CLOSE, "Back")
                )
            clipGuideForCheck = drawChipsIn(canvas, if (splitOn) stripParts().map { RectF(it.left, top, it.right, top + slotHeight) }
                else listOf(RectF(contentLeft(), top, contentLeft() + contentWidth(), top + slotHeight)), guide) to guide.size
        }
        // 6. The tour's guide: the one key your turn is about (the dimming inside the windows, the badge over everything,
        // so a split window's edge never cuts it)
        drawGuide(canvas, rows, badges = false)
        if (splitClip >= 0) { canvas.restoreToCount(splitClip); splitClip = -1 }
        drawWayNote(canvas, max(comboFade, if (leanRow) 0f else teachFade) * (1f - stripOut(a)) * apart)
        drawGuide(canvas, rows, badges = true)
        drawWave(canvas)
    }

    /**
     * The tour (1.3): the one key a turn is about. It gets a breathing outline in your colour and, when there is
     * one, its button sits big on its corner, so the button shows up where it acts (Emre, 6 Nov: "how to use the
     * controller to use the keyboard"). While a guide shows, the other keys' small corner badges step back, so
     * there's one thing to look at.
     */
    /** [id]: the same key asked for again keeps its light, instead of fading in once more. */
    class Guide(val button: ControllerButton?, val dim: Boolean = false, val id: String? = null, val match: (Key) -> Boolean)
    var guide: Guide? = null
        set(v) { if (v?.id == null || v.id != field?.id) guideAt = SystemClock.uptimeMillis(); field = v; invalidate() }
    private var guideAt = 0L
    /** For the checks: where the guide's badge was drawn last, and the room it had. */
    internal var guideBadgeForCheck: RectF? = null
    private fun drawGuide(canvas: Canvas, rows: List<List<Key>>, badges: Boolean) {
        val g = guide ?: run { guideBadgeForCheck = null; return }
        val now = SystemClock.uptimeMillis()
        val inT = ((now - guideAt) / Design.MOTION_GUIDE.toFloat()).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }          // eases in, never pops
        // it breathes from its own beginning, so it never starts halfway through a breath
        val phase = ((now - guideAt) % Design.SETUP_PULSE_MS) / Design.SETUP_PULSE_MS.toFloat()
        val pulse = 0.5f - 0.5f * kotlin.math.cos(2 * Math.PI * phase).toFloat()
        // [dim]: everything but the key steps into the dark, so it's plain that this one's all you need (not while
        // its accents are up: they're what you look at then)
        if (!badges && g.dim && accents?.open != true) {
            val saved = canvas.save()
            rows.forEachIndexed { r, row -> row.forEachIndexed { c, key -> if (key.type != KeyType.GAP && g.match(key)) canvas.clipOutRect(RectF(keyRect(r, row, c)).apply { inset(-u(4f), -u(4f)) }) } }
            fillPaint.color = Contrast.withAlpha(colBackground, (GUIDE_DIM * inT).toInt())
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fillPaint)
            canvas.restoreToCount(saved)
        }
        rows.forEachIndexed { r, row -> row.forEachIndexed { c, key ->
            if (key.type == KeyType.GAP || !g.match(key)) return@forEachIndexed
            if (accents?.open == true) return@forEachIndexed
            val rect = RectF(keyRect(r, row, c)).apply { inset(-u(2.5f), -u(2.5f)) }
            if (!badges) return@forEachIndexed
            ringPaint.color = Contrast.withAlpha(colAccent, ((150 + 105 * pulse) * inT).toInt())
            ringPaint.strokeWidth = u(Design.STROKE_FOCUS + 0.8f * pulse)
            canvas.drawRoundRect(rect, corner + u(2.5f), corner + u(2.5f), ringPaint)
            val b = g.button ?: return@forEachIndexed
            // The button on the key's corner, centred on it, and sized from the key (never more than ~45% of its height),
            // so it reads at a glance without covering the key's own letter or word, on a phone as on a handheld
            // (Emre, 6 Nov: badges cut off or over the keys). The top strip has no room above: its keys get it on
            // their lower corner instead.
            val was = this.badges.scale
            val keyH = rect.height() - u(5f)
            val keyW = min(rect.width(), keyH * 1.4f) - u(5f)             // a wide key (Space) doesn't make it bigger
            val fit = min(keyH * GUIDE_KEY_SHARE, keyW * GUIDE_KEY_WIDTH) / (2 * this.badges.radius / was)
            this.badges.scale = min(was * GUIDE_BADGE, fit) * (0.85f + 0.15f * inT)
            val bw = this.badges.width(b); val bh = 2 * this.badges.radius
            val onStrip = r == 0
            val pad = u(3f) + u(Design.STROKE_FOCUS)
            val right = (rect.right + bw / 2f).coerceAtMost(width - pad)
            val top = (if (onStrip) rect.bottom - bh / 2f else rect.top - bh / 2f).coerceIn(pad, height - pad - bh)
            guideBadgeForCheck = RectF(right - bw - u(3f), top - u(3f), right + u(3f), top + bh + u(3f))
            fillPaint.color = Contrast.withAlpha(colBackground, (235 * inT).toInt())
            canvas.drawRoundRect(right - bw - u(3f), top - u(3f), right + u(3f), top + bh + u(3f), bh / 2 + u(3f), bh / 2 + u(3f), fillPaint)
            val saved = canvas.saveLayerAlpha(right - bw - u(4f), top - u(4f), right + u(4f), top + bh + u(4f), (255 * inT).toInt())
            this.badges.drawInCorner(canvas, b, right, top)
            canvas.restoreToCount(saved)
            this.badges.scale = was
        } }
        postInvalidateOnAnimation()
    }

    /** The canvas state saved before Split's windows clip the drawing (-1: no clip). */
    private var splitClip = -1

    /**
     * Chips in one area, or shared between Split's two windows: the first half (rounded up) on the left, the rest
     * on the right, so none ever falls into the gap between them.
     */
    /** Draws [chips] across [areas]; returns how many fitted (a row drops chips from its end when there's no room). */
    private fun drawChipsIn(canvas: Canvas, areas: List<RectF>, chips: List<List<HintPart>>): Int {
        if (areas.size == 1 || chips.size < 2) { drawChips(canvas, areas[0], colBackdrop, chips); return badges.lastShown }
        val cut = (chips.size + 1) / 2
        drawChips(canvas, areas[0], colBackdrop, chips.take(cut)); val first = badges.lastShown
        drawChips(canvas, areas[1], colBackdrop, chips.drop(cut))
        return first + badges.lastShown
    }
    /** The clipboard's guide last drawn: chips shown, chips wanted (the checks want every one to fit). */
    internal var clipGuideForCheck = 0 to 0

    /** A retro theme's ground: ridges along the top (Grey brick) or fine stripes all over (Gloss white). */
    private fun drawPattern(canvas: Canvas) {
        val l = look ?: return
        if (l.stripBand != 0) { fillPaint.color = l.stripBand; canvas.drawRect(0f, 0f, width.toFloat(), stripRect().bottom, fillPaint) }
        fillPaint.color = l.patternColour
        val line = u(if (l.patternLine > 0f) l.patternLine else Design.STROKE_HAIRLINE)
        fun gapOr(dp: Float) = u(if (l.patternGap > 0f) l.patternGap else dp)
        when (l.pattern) {
            RetroLook.Pattern.RIDGES, RetroLook.Pattern.STRIPES -> {
                val (gap, until) = if (l.pattern == RetroLook.Pattern.RIDGES) gapOr(Design.RETRO_RIDGE_GAP_DP) to stripRect().bottom
                    else gapOr(Design.RETRO_STRIPE_GAP_DP) to height.toFloat()
                var y = gap * 0.6f
                while (y < until) { canvas.drawRect(0f, y, width.toFloat(), y + line, fillPaint); y += gap }
            }
            // The grey console's back and sides: upright ribs along the top bar
            RetroLook.Pattern.RIBS -> {
                val gap = gapOr(Design.RETRO_RIB_GAP_DP); val until = stripRect().bottom
                var x = gap * 0.6f
                while (x < width) { canvas.drawRect(x, 0f, x + line, until, fillPaint); x += gap }
            }
            // The black console's lid: a raised X from corner to corner (it shows between the keys)
            RetroLook.Pattern.X -> {
                val w = width.toFloat(); val h = height.toFloat(); val band = h * Design.RETRO_X_BAND
                val saved = canvas.save()
                for (dir in listOf(1f, -1f)) {
                    canvas.save()
                    canvas.rotate(dir * Math.toDegrees(kotlin.math.atan2(h.toDouble(), w.toDouble())).toFloat(), w / 2f, h / 2f)
                    canvas.drawRect(-w, h / 2f - band / 2f, 2 * w, h / 2f + band / 2f, fillPaint)
                    canvas.restore()
                }
                canvas.restoreToCount(saved)
            }
            // The cube's side vent: a fine square grid behind the top row
            RetroLook.Pattern.GRID -> {
                val gap = gapOr(Design.RETRO_GRID_GAP_DP); val until = stripRect().bottom
                var y = gap * 0.6f
                while (y < until) { canvas.drawRect(0f, y, width.toFloat(), y + line, fillPaint); y += gap }
                var x = gap * 0.6f
                while (x < width) { canvas.drawRect(x, 0f, x + line, until, fillPaint); x += gap }
            }
            RetroLook.Pattern.NONE -> {}
        }
        if (l.grain > 0) { grainPaint.alpha = l.grain; grainMatrix(); canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), grainPaint) }
    }

    /**
     * A clearing behind each top bar word and icon, in the bar's own colour (like a label space moulded into the
     * plastic): ridges, ribs, the vent grid and the X never run through the words. Fades with the words.
     */
    private fun drawClearings(canvas: Canvas, row: List<Key>, alpha: Float) {
        val l = look ?: return
        fillPaint.color = fade(if (l.stripBand != 0) l.stripBand else colBackground, alpha)
        val pad = u(Design.RETRO_CLEARING_PAD_DP)
        row.forEachIndexed { c, key ->
            if (key.type != KeyType.TOOL || backgroundFor(key) != null) return@forEachIndexed
            val rect = keyRect(0, row, c)
            val (halfW, halfH) = when (key.tool) {
                Tool.HISTORY, Tool.SETTINGS, Tool.VOICE -> u(6f) * 1.2f to u(6f) * 1.2f
                else -> {
                    val word = key.tool == Tool.WORD
                    textPaint.textSize = u(if (word) Design.TYPE_KEY_WORD else Design.TYPE_KEY_LABEL * toolFit()); applyFont(textPaint, 500)
                    textPaint.measureText(key.label) / 2f to textPaint.textSize * 0.62f
                }
            }
            val w = min(halfW + pad, rect.width() / 2f - u(2f)); val h = halfH + pad * 0.5f
            canvas.drawRoundRect(rect.centerX() - w, rect.centerY() - h, rect.centerX() + w, rect.centerY() + h, h, h, fillPaint)
        }
    }

    /** The speckle's grain in dp, so it looks the same on every screen. */
    private fun grainMatrix() {
        materialMatrix.setScale(u(Design.RETRO_GRAIN_DP), u(Design.RETRO_GRAIN_DP)); grainPaint.shader.setLocalMatrix(materialMatrix)
    }

    /** Lit see-through plastic (the black console's jewel, its controller's buttons): only on keys that take dark ink. */
    private fun isJewel(key: Key, bg: Int) = look?.jewels?.contains(key.type) == true && Contrast.inkFor(bg) != Color.WHITE

    /**
     * One key's background. Plain themes: a rounded key. Retro looks add a soft shadow under it (white tiles), a
     * darker lip along its bottom (chunky old buttons) and a glossy top half.
     */
    private fun drawKeyShape(canvas: Canvas, rect: RectF, colour: Int, strip: Boolean, stripAlpha: Float, jewel: Boolean = false, down: Float = 0f) {
        val l = look
        if (l == null || strip) { canvas.drawRoundRect(rect, corner, corner, fillPaint); return }
        if (l.shadow) {
            fillPaint.color = Design.RETRO_SHADOW
            canvas.drawRoundRect(rect.left, rect.top + u(2f), rect.right, rect.bottom + u(2f), corner, corner, fillPaint)
        }
        val lip = u(Design.RETRO_LIP_DP) - down          // pushed down, that much less of it shows
        if (l.lip != 0) {
            fillPaint.color = Contrast.over(Contrast.withAlpha(Color.BLACK, Design.RETRO_LIP_SHADE), colour)
            canvas.drawRoundRect(rect, corner, corner, fillPaint)
            fillPaint.color = colour
            canvas.drawRoundRect(rect.left, rect.top, rect.right, rect.bottom - lip, corner, corner, fillPaint)
        } else { fillPaint.color = colour; canvas.drawRoundRect(rect, corner, corner, fillPaint) }
        if (l.gloss != 0) {
            fillPaint.color = l.gloss
            val inset = u(2f); val bottom = rect.top + rect.height() * 0.48f
            canvas.drawRoundRect(rect.left + inset, rect.top + inset, rect.right - inset, bottom, corner - inset, corner - inset, fillPaint)
        }
        val face = faceRect.apply { set(rect); if (l.lip != 0) bottom -= lip }
        if (jewel && l.flatJewel) {
            // Flat, but blended: the jewel's light as one soft glow from the middle, fading out well before the edge
            // (Emre, 5 Nov: the lighter block inside a rim looked like shapes stacked on each other)
            materialMatrix.setScale(face.width() * 0.55f, face.height() * 1.1f); materialMatrix.postTranslate(face.centerX(), face.centerY())
            jewelPaint.shader.setLocalMatrix(materialMatrix); jewelPaint.alpha = Design.RETRO_JEWEL_SOFT
            canvas.drawRoundRect(face, corner, corner, jewelPaint); jewelPaint.alpha = 255
        } else if (jewel) {
            // A bright centre, stretched to the key's shape, and a darker rim where the light doesn't reach
            materialMatrix.setScale(face.width() * 0.62f, face.height() * 0.9f); materialMatrix.postTranslate(face.centerX(), face.centerY() - face.height() * 0.08f)
            jewelPaint.shader.setLocalMatrix(materialMatrix)
            canvas.drawRoundRect(face, corner, corner, jewelPaint)
            ringPaint.color = Contrast.over(Contrast.withAlpha(Color.BLACK, Design.RETRO_JEWEL_RIM), colour); ringPaint.strokeWidth = u(Design.STROKE_JEWEL_RIM)
            val i = u(0.75f)
            canvas.drawRoundRect(face.left + i, face.top + i, face.right - i, face.bottom - i, corner - i, corner - i, ringPaint)
        }
        if (l.sheen != 0) {
            materialMatrix.setScale(1f, face.height() * 0.6f); materialMatrix.postTranslate(0f, face.top)
            sheenPaint.shader.setLocalMatrix(materialMatrix); sheenPaint.alpha = Color.alpha(l.sheen)
            canvas.drawRoundRect(face, corner, corner, sheenPaint)
        }
        if (l.grain > 0 && !jewel) { grainPaint.alpha = l.grain; grainMatrix(); canvas.drawRoundRect(face, corner, corner, grainPaint) }  // lit plastic is smooth
        if (l.bevel != 0) {
            // The lit top edge: a hairline that follows the top corners and fades out down the sides
            val c = corner; val line = u(Design.STROKE_HAIRLINE)
            canvas.save(); canvas.clipRect(face.left, face.top, face.right, face.top + c + line)
            ringPaint.color = l.bevel; ringPaint.strokeWidth = line
            canvas.drawRoundRect(face.left + line / 2f, face.top + line / 2f, face.right - line / 2f, face.bottom - line / 2f, c, c, ringPaint)
            canvas.restore()
        }
        fillPaint.color = colour
    }

    private fun fade(colour: Int, alpha: Float) =
        Contrast.withAlpha(colour, (Color.alpha(colour) * alpha).roundToInt().coerceIn(0, 255))

    private val shiftLook: ShiftState
        get() = if (heldShift && shiftState == ShiftState.OFF) ShiftState.ONCE else shiftState

    private fun backgroundFor(key: Key): Int? = when (key.type) {
        KeyType.CLIP -> if (key.index == removedClip) null else colKey   // a removed clip leaves an empty place
        KeyType.CHAR -> colKey
        KeyType.SPACE -> specials[KeyType.SPACE] ?: colKey      // Grey brick: the controller's dark grey
        KeyType.EMPTY, KeyType.GAP -> null
        KeyType.DIGIT -> null                                // drawn by drawNumberBar: slim keys, their own radius
        KeyType.TOOL -> when {
            key.tool == Tool.WORD && key.best -> colKey      // the first word sits on a key you can press
            key.tool == Tool.WORD -> null
            key.tool == Tool.SELECT && selecting -> colAccentSoft
            key.tool == Tool.HISTORY && layer == Layer.CLIPS -> colAccentSoft
            else -> null
        }
        KeyType.SHIFT -> if (key.label.isNotEmpty()) specials[KeyType.LAYER] ?: colSpecialKey else when (shiftLook) {
            ShiftState.OFF -> specials[KeyType.SHIFT] ?: colSpecialKey
            ShiftState.ONCE -> colAccentSoft
            ShiftState.LOCK -> colAccent
        }
        else -> specials[key.type] ?: colSpecialKey
    }

    /** [ink] made quiet (about half strength) but never below 4.5 : 1 on [bg] (Light theme, design audit 28 Oct 2026). */
    private fun quietInk(ink: Int, bg: Int, start: Int = 120): Int {
        var a = start
        // A little over 4.5, so the drawn letters (soft edges, the see-through theme's shadow) still measure 4.5 (LegibilityRenderTest)
        val target = if (clear) 4.9 else 4.6
        while (a < 255 && Contrast.ratio(Contrast.over(Contrast.withAlpha(ink, a), bg), bg) < target) a += 5
        return Contrast.withAlpha(ink, a.coerceAtMost(255))
    }

    /** The colour actually visible behind a key's label. */
    private val style get() = settings.activeHighlightStyle

    /**
     * The fill of the highlighted key, per style (after Android TV's focus system):
     *  - Glow:    accent fill with a soft accent halo (default)
     *  - Solid:   accent fill, nothing else. The simplest
     *  - Outline: the key stays dark but lifts one tone, with a crisp accent ring around it
     *  - Lift:    the key rises: accent-tinted surface, grows ~7 %, small accent bar underneath
     */
    private val focusFill: Int
        get() = when (style) {
            HighlightStyle.GLOW, HighlightStyle.SOLID -> colAccent
            HighlightStyle.OUTLINE -> Contrast.over(Contrast.withAlpha(Color.WHITE, Design.ALPHA_FAINT_STRONG), colKey)
            HighlightStyle.LIFT -> liftFill
        }

    /**
     * Lift's tinted surface: the softest tint of the highlight (from 35 %) that still stands out 3:1 from the
     * keys around it, so a lifted key is easy to spot from a distance on every theme. Where even a strong tint
     * can't (the Light theme), it stops at 70 % and the accent bar under the label carries the contrast.
     */
    private val liftFill: Int
        get() {
            var a = Design.ALPHA_TINT_GLOW
            while (a < Design.ALPHA_LIFT_MAX) {
                val c = Contrast.over(Contrast.withAlpha(colAccent, a), colKey)
                if (Contrast.ratio(c, colKey) >= 3.0) return c
                a += 8
            }
            return Contrast.over(Contrast.withAlpha(colAccent, Design.ALPHA_LIFT_MAX), colKey)
        }

    /** How far a lifted key grows on each side: the same small step for every key, at most a quarter of the gap. */
    private fun liftGrow(r: RectF) = min(r.height() * (LIFT_SCALE - 1f) / 2f, gap / 4f)

    private fun highlightGrow() = if (style == HighlightStyle.LIFT) liftGrow(focusRect) else 0f
    /** The highlight's own shape, as it is drawn this moment (pressed, lifted, down on its lip). */
    private fun highlightRect(): RectF {
        val cx = focusRect.centerX()
        val cy = focusRect.centerY()
        // Lift grows the key, but by the same small step on every side and never more than a
        // quarter of the gap, so wide keys (space, enter) don't reach their neighbours
        val grow = highlightGrow()
        val hw = focusRect.width() / 2f * pressScale + grow
        val hh = focusRect.height() / 2f * pressScale + grow
        return RectF(cx - hw, cy - hh + at.down * lipHeight, cx + hw, cy + hh)
    }

    private fun drawHighlight(canvas: Canvas, radius: Float = corner) {
        val grow = highlightGrow()
        val pill = highlightRect(); val cx = pill.centerX()
        val down = at.down * lipHeight
        logRect(canvas, "pill", pill)
        val r = min(radius + grow, pill.height() / 2f)

        // Rings sit on the key's own edge, never outside it: an outside ring fills the gap and
        // touches the next key (design audit, 28 Oct 2026). Nested corners share a centre.
        val halo = style == HighlightStyle.GLOW || tv
        if (halo) {
            // Glow: a soft accent ring on the key's edge, a hairline of the key showing, then the fill.
            // TV mode always adds it, thicker, so the highlight reads from across the room.
            val ringW = u(if (tv) Design.RING_GLOW_TV else Design.RING_GLOW)
            ringPaint.color = if (tv) Contrast.withAlpha(colAccent, Design.ALPHA_GLOW_TV) else colGlow
            ringPaint.strokeWidth = ringW
            val half = ringW / 2f
            canvas.drawRoundRect(RectF(pill).apply { inset(half, half) }, max(0f, r - half), max(0f, r - half), ringPaint)
        }
        val fillInset = if (halo) u(if (tv) Design.RING_GLOW_TV else Design.RING_GLOW) + u(Design.RING_GAP) else 0f
        val fillR = max(0f, r - fillInset)
        fillPaint.color = focusFill
        canvas.drawRoundRect(RectF(pill).apply { inset(fillInset, fillInset) }, fillR, fillR, fillPaint)

        when (style) {
            HighlightStyle.OUTLINE -> {
                // A crisp accent ring on the key's own edge (the lifted key fills the inside), heavy enough to read from a distance
                val ringW = u(Design.RING_OUTLINE)
                ringPaint.color = colAccent
                ringPaint.strokeWidth = ringW
                val half = ringW / 2f
                canvas.drawRoundRect(RectF(pill).apply { inset(half, half) }, max(0f, r - half), max(0f, r - half), ringPaint)
            }
            HighlightStyle.LIFT -> {
                // A short accent bar under the label, like a lit indicator
                val barW = pill.width() * 0.28f
                val barH = u(2.5f)
                // Low enough to clear descenders (g, p, y) on every key height (audit, 28 Oct 2026)
                val barY = pill.bottom - u(2.5f)
                fillPaint.color = colAccent
                canvas.drawRoundRect(cx - barW / 2, barY - barH, cx + barW / 2, barY, barH, barH, fillPaint)
            }
            else -> Unit
        }
        if (down > 0f) {                                 // down in its well there's a little less light
            fillPaint.color = Contrast.withAlpha(Color.BLACK, (Design.KEY_DOWN_SHADE * at.down).roundToInt())
            canvas.drawRoundRect(pill, r, r, fillPaint)
        }
        // See-through: the app behind can be any colour, even white. A dark hairline on the highlight's own
        // edge (a two-tone edge) keeps it standing out on light and dark alike (ClearThemeTest)
        if (clear) {
            ringPaint.color = Contrast.withAlpha(Design.INK_DARK, Design.CLEAR_FOCUS_EDGE)
            ringPaint.strokeWidth = u(Design.STROKE_HAIRLINE)
            val half = ringPaint.strokeWidth / 2f
            canvas.drawRoundRect(RectF(pill).apply { inset(half, half) }, max(0f, r - half), max(0f, r - half), ringPaint)
        }
    }

    private fun visibleBg(key: Key, focused: Boolean): Int {
        if (focused) return focusFill
        if (key.type == KeyType.DIGIT) return seen(colKey)          // digits sit on their own slim keys
        // On the see-through theme the tool strip sits on its own plate (drawn in onDraw)
        // A retro top bar's own band sits behind the tool words (Grey brick's raised back bar)
        val band = look?.stripBand ?: 0
        val bg = backgroundFor(key) ?: return if (clear) seen(colSpecialKey) else if (band != 0 && key.type == KeyType.TOOL) band else colBackdrop
        return if (clear) seen(bg) else if (Color.alpha(bg) == 255) bg else Contrast.over(bg, colBackdrop)
    }

    /** The accent colour if readable on this background, otherwise plain ink. */
    private fun accentOn(bg: Int): Int =
        if (Contrast.ratio(colAccent, bg) >= 3.0) colAccent else Contrast.inkFor(bg)

    private val undoOnDelete get() = heldShift && settings.undoCombo

    private fun inkOn(key: Key, bg: Int, focused: Boolean): Int =
        look?.inks?.get(key.type)?.takeIf { !focused && Contrast.ratio(it, bg) >= Design.RETRO_INK_MIN } ?: Contrast.inkFor(bg)

    private fun drawKeyContent(canvas: Canvas, key: Key, rect: RectF, focused: Boolean) {
        val bg = visibleBg(key, focused)
        // A retro key's own label colour (the PlayStation's symbols) when it reads; plain ink otherwise
        val ink = inkOn(key, bg, focused)
        // Quiet words (tools, the other suggestions): soft, but never under 4.5:1 on what's really behind them
        // (retro grounds are mid-tones and patterned, so their quiet words get the same 4.5 : 1 promise)
        val soft = if (clear || look != null) quietInk(ink, bg, Design.ALPHA_INK_SOFT) else Contrast.withAlpha(ink, Design.ALPHA_INK_SOFT)
        val cx = rect.centerX()
        val cy = rect.centerY()
        val s = u(6f)

        // Icons (shift, delete, enter) step left, out of the corner badge's way, on keys too narrow for both
        // to sit centred (the ZR badge sat on the shift arrow on vertical handhelds, audit 28 Oct 2026)
        // Two sticks: each highlight carries the button that types it, so "how do I press this?" is answered on the key itself
        // (not in the top bar, whose words fill their places)
        val types = focused && halves && key.type != KeyType.TOOL && settings.showHints && guide == null
        val hint = if (types) halfButton(rect.centerX() > width / 2f) else if (settings.showHints && guide == null) key.hint?.takeIf(::there) else null
        val badgeW = hint?.let { badges.width(it, real = types) } ?: 0f
        var iconS = s
        var iconYields = false
        var iconHalfW = s * 1.35f
        var iconHalfH = s * 1.3f
        var iconCx = cx
        var iconCy = cy
        // Badges follow a Round key's corner when there's room; on narrow keys they keep the tight inset
        val inset = if (hint != null && rect.width() - badgeW - 2 * iconHalfW - u(10f) < 2 * badgeInset) u(3f) else badgeInset
        if (hint != null) {
            val badgeLeft = rect.right - inset - badgeW
            val badgeBottom = rect.top + inset + 2 * badges.radius
            if (cy - iconHalfH < badgeBottom + u(2f)) {
                // First step left; if the key is too narrow for that, also step down below the badge
                iconCx = max(rect.left + u(4f) + iconHalfW, min(cx, badgeLeft - u(3f) - iconHalfW))
                if (iconCx + iconHalfW > badgeLeft - u(1f)) {
                    // Below the badge; on a key too short for that too (Shift one key wide on a phone in Turkish,
                    // Russian or Ukrainian; audit, 30 Oct 2026) the icon gets just small enough to fit under it
                    // (a little; if it would have to shrink more than that, the badge steps aside instead and the
                    // icon stays whole and centred, as words do. Holding RT still shows its tips)
                    val room = rect.bottom - u(3f) - (badgeBottom + u(2f))
                    val k = if (room < 2 * iconHalfH) room / (2 * iconHalfH) else 1f
                    if (k < ICON_MIN_SCALE) {
                        iconYields = true; iconCx = cx; iconCy = cy
                    } else {
                        if (k < 1f) {
                            iconS = s * k; iconHalfW *= k; iconHalfH *= k
                            iconCx = max(rect.left + u(4f) + iconHalfW, min(cx, badgeLeft - u(3f) - iconHalfW))
                        }
                        iconCy = min(rect.bottom - u(3f) - iconHalfH, max(cy, badgeBottom + u(2f) + iconHalfH))
                    }
                }
            }
        }
        // Words on the key keep clear of the badge the same way (drawLabel reads these two)
        badgeYields = false
        labelKey = rect
        labelBadge = hint?.let { RectF(rect.right - inset - badgeW, rect.top + inset, rect.right - inset, rect.top + inset + 2 * badges.radius) }
        if (key.type == KeyType.SHIFT || key.type == KeyType.DELETE || key.type == KeyType.ENTER)
            logRect(canvas, "icon", RectF(iconCx - iconHalfW, iconCy - iconHalfH, iconCx + iconHalfW, iconCy + iconHalfH))

        when (key.type) {
            // The number pad's digits are bigger: its keys are a compact block, not a stretched row
            KeyType.CHAR -> {
                val text = displayLabel(key)
                // Lean keys, ".com" on a one-column key: a word's size (shrunk to fit, never under the smallest text size)
                if (leanRows == 3 && layer != Layer.NUMPAD && text.length > 1) drawLetter(canvas, text, cx, cy, ink, wordKeySize(text, rect.width()))
                else drawLetter(canvas, text, cx, cy, ink, if (layer == Layer.NUMPAD) Design.TYPE_KEY_DIGIT else Design.TYPE_KEY, rect.width())
            }
            // The number row: smaller and a touch quieter than letters
            // (on Clear only as quiet as 4.5 : 1 allows: over a white app the fixed step fell to 4.1, 30 Oct 2026)
            KeyType.DIGIT -> drawLabel(canvas, key.label, cx, cy, if (focused) ink else if (clear) quietInk(ink, bg, Design.ALPHA_INK_STRONG) else Contrast.withAlpha(ink, Design.ALPHA_INK_STRONG), Design.TYPE_KEY_ACCENT, 500)
            KeyType.GAP -> Unit
            KeyType.LAYER -> drawLabel(canvas, key.label, cx, cy, ink, Design.TYPE_KEY_LABEL, 600)
            KeyType.SPACE -> {
                if (selecting && settings.showHints) {
                    drawChips(canvas, rect, bg, selectChips())
                    return                                  // the chips replace the Y badge
                }
                if (accents?.open == true && settings.showHints) return     // the accent hints use the space bar
                // Which language only matters with more than one: then its short code, and always the line, the space bar's own sign.
                // After a switch the whole name for a moment (its code where the bar is too small, and in Split over 8 letters:
                // Emre, 6 Nov), fading into the rest over its last frames.
                val language = settings.language
                val quiet = quietInk(ink, seen(bg)); val shows = if (splitOn) apart else 1f
                val left = languageFlashUntil - SystemClock.uptimeMillis()
                val name = if (left <= 0) null else language.label.takeIf { labelFits(it, rect) && (!splitOn || it.length <= SPLIT_NAME_MAX) } ?: language.short
                val nameAlpha = if (name == null) 0f else if (left >= Design.MOTION_FADE || !ValueAnimator.areAnimatorsEnabled()) 1f
                    else 1f - Design.EASE_IN.getInterpolation(1f - left.toFloat() / Design.MOTION_FADE)
                if (nameAlpha < 1f) {
                    val code = language.short.takeIf { settings.showLanguageLabel && settings.languages.size > 1 && (!splitOn || rect.centerX() > width / 2f) }   // Split: said once, on the right
                    val half = rect.width() * 0.12f
                    textPaint.textSize = u(Design.TYPE_CHIP); applyFont(textPaint, 600)
                    val codeW = code?.let { textPaint.measureText(it) } ?: 0f
                    val middle = code != null && rect.left + u(SPACE_CODE_SIDE_DP) + codeW + u(6f) > cx - half   // a short bar has no room beside the line
                    if (!middle) {
                        iconPaint.color = fade(soft, 1f - nameAlpha)
                        iconPaint.style = Paint.Style.STROKE
                        canvas.drawLine(cx - half, cy + s * 0.5f, cx + half, cy + s * 0.5f, iconPaint)
                        logRect(canvas, "spaceline", RectF(cx - half, cy + s * 0.5f - 1, cx + half, cy + s * 0.5f + 1))
                    }
                    if (code != null) drawLabel(canvas, code, if (middle) cx else rect.left + u(SPACE_CODE_SIDE_DP) + codeW / 2, cy, fade(quiet, (1f - nameAlpha) * shows),
                        if (middle) Design.TYPE_KEY_LABEL else Design.TYPE_CHIP, if (middle) 500 else 600)
                }
                if (name != null) {
                    drawLabel(canvas, name, cx, cy, fade(quiet, nameAlpha * shows), Design.TYPE_KEY_LABEL, 500)
                    if (nameAlpha < 1f) postInvalidateOnAnimation()
                }
            }
            KeyType.SHIFT -> if (key.label.isNotEmpty()) drawLabel(canvas, key.label, cx, cy, ink, Design.TYPE_KEY_LABEL, 600) else drawShift(canvas, iconCx, iconCy, iconS, focused, bg, ink)
            KeyType.DELETE -> if (undoOnDelete) drawUndo(canvas, iconCx, iconCy, iconS, ink) else drawBackspace(canvas, iconCx, iconCy, iconS, ink)
            KeyType.ENTER -> drawEnter(canvas, iconCx, iconCy, iconS, ink)
            KeyType.TOOL -> drawTool(canvas, key, rect, s, focused, bg, ink, soft)
            KeyType.CLIP -> drawClip(canvas, key, rect, ink)
            KeyType.EMPTY -> drawLabel(canvas, key.label, cx, cy, soft, Design.TYPE_KEY_LABEL, 400)
        }

        if (iconYields && hint != null) logRect(canvas, "yield:${key.type}", rect)
        if (hint != null && !badgeYields && !iconYields) {
            hint.let {
                val right = rect.right - inset
                val left = badges.drawInCorner(canvas, it, right, rect.top + inset, real = types)
                logRect(canvas, "badge", RectF(left, rect.top + inset, right, rect.top + inset + 2 * badges.radius))
            }
        }
        labelKey = null; labelBadge = null
    }

    // ---- Hint chips ---------------------------------------------------------

    /** Shown over the tool strip while RT is held. */
    /**
     * The tips while Shift is held: each is a combination from the Combo table (Jobs.kt), the job pressed and a short word.
     * The badge is the job's own and the painter shows the button that does it now (JobMap.buttonsFor gives the same pair),
     * so a mapped keyboard tips the mapped buttons.
     */
    private fun comboChips(): List<List<HintPart>> = listOfNotNull(
        // One rule, "hold Shift and a button does its bigger version". Not here: the capital (the keys already show it) and the
        // accent (holding A does it); both still work, and Buttons lists them. Chips that don't fit are dropped from the end.
        if (settings.comboHints) cursorChip("Jump word") else null,
        if (settings.comboHints && settings.undoCombo) chip(Combo.UNDO, "Undo") else null,
        if (settings.comboHints && settings.languages.size > 1) chip(Combo.NEXT_LANGUAGE, "Language") else null,
        wayNext?.takeIf { wayNote() == null }?.let { chip(Combo.SWITCH_WAY, if (splitOn) wayWords(it) else it.label) }
    )

    /** The first times with two sticks, over one half: its stick aims, its button types (and the way on, where the note has no room). */
    private fun teachChips(right: Boolean): List<List<HintPart>> = listOfNotNull(
        listOf(HintPart.Badge(if (right) ControllerButton.R3 else ControllerButton.L3, real = true), HintPart.Text("aims"),
            HintPart.Badge(halfButton(right), real = true), HintPart.Text("types")),
        wayNext?.takeIf { right && wayNote() == null }?.let { wayButtons + HintPart.Text(wayWords(it)) }
    )
    private val wayButtons get() = listOf(badge(Combo.SWITCH_WAY.held), HintPart.Text("+"), badge(Combo.SWITCH_WAY.then))

    /** Split: where the way on is written, in the empty space between the halves. Null when there's none, or it's too narrow. */
    private fun wayNote(): RectF? {
        val next = wayNext ?: return null; val gap = splitGap() ?: return null
        hintPaint.textSize = u(Design.TYPE_CHIP); applyFont(hintPaint, 500)
        val w = max(badges.measureLine(wayButtons, hintPaint), hintPaint.measureText(wayWords(next))) + 2 * u(WAY_NOTE_PAD_DP)
        return if (w > gap.width() - 2 * edge) null else RectF(gap.centerX() - w / 2, gap.bottom - u(WAY_NOTE_HEIGHT_DP), gap.centerX() + w / 2, gap.bottom)
    }
    /** The way back (1.4), always written down where it covers no key: the two real buttons, and where they take you. Never pressed, only read. */
    private fun drawWayNote(canvas: Canvas, alpha: Float) {
        if (alpha <= 0f) return
        val box = wayNote() ?: return
        val saved = canvas.saveLayerAlpha(box, (alpha * 255).roundToInt())
        val r = u(WAY_NOTE_PAD_DP); val line = u(Design.STROKE_HAIRLINE)
        fillPaint.color = Design.SURFACE_CARD; canvas.drawRoundRect(box, r, r, fillPaint)
        ringPaint.color = Design.EDGE_CARD; ringPaint.strokeWidth = line
        canvas.drawRoundRect(RectF(box).apply { inset(line / 2, line / 2) }, r, r, ringPaint)
        hintPaint.color = Design.TEXT_PRIMARY
        badges.drawLine(canvas, wayButtons, box.centerX() - badges.measureLine(wayButtons, hintPaint) / 2, box.top + box.height() * 0.32f, hintPaint)
        val words = wayWords(wayNext!!)
        hintPaint.color = Design.TEXT_SECONDARY
        canvas.drawText(words, box.centerX() - hintPaint.measureText(words) / 2, box.top + box.height() * 0.7f - (hintPaint.ascent() + hintPaint.descent()) / 2, hintPaint)
        canvas.restoreToCount(saved)
        logRect(canvas, "waynote", box)
    }
    internal fun teachWidthsForCheck() = listOf(false, true).map { r -> hintPaint.textSize = u(Design.TYPE_CHIP); applyFont(hintPaint, 500); badges.chipWidth(teachChips(r)[0], hintPaint) }
    /** Checks: the words of the tips, as they'd be drawn now, and whether the note between the halves stands. */
    internal fun tipWordsForCheck() = comboChips().map { c -> c.filterIsInstance<HintPart.Text>().joinToString(" ") { it.text } } to wayNote()

    /** A tip for the job pressed in [combo], in a short word. */
    private fun chip(combo: Combo, word: String) = listOf(badge(combo.then), HintPart.Text(word))
    /** A tip for [job] on its own. */
    private fun chip(job: Job, word: String, presses: Int = 1) = listOf(badge(job, presses), HintPart.Text(word))
    /** A tip for the two cursor buttons (in two-stick, the D-pad's left and right). */
    private fun cursorChip(word: String) = (if (twoStickOn) listOf(HintPart.Dpad('L'), HintPart.Dpad('R'))
        else listOf(badge(Job.CURSOR_LEFT), badge(Job.CURSOR_RIGHT))) + HintPart.Text(word)
    /** The job's own badge (what the keyboard draws on a key): [BadgePainter.shownAs] swaps in the button the map gave it. */
    private fun badge(job: Job, presses: Int = 1) = HintPart.Badge(ButtonRemap.BUTTON_OF.getValue(job.defaultButton!!), presses)

    /** For checks: the buttons the tips show, one list per chip (as drawn: the mapped buttons). */
    internal fun shownChipsForCheck(): List<List<ControllerButton>> =
        (comboChips() + selectChips()).map { chip -> chip.filterIsInstance<HintPart.Badge>().map { badges.shownAs(it.button) } }

    /** Shown on the space bar in select mode, most useful first. */
    private fun selectChips(): List<List<HintPart>> = listOfNotNull(
        cursorChip("Extend"),
        if (!settings.selectAllButton) chip(Job.SELECT_TEXT, "All", presses = 2) else null,
        chip(Job.CLOSE, "Done"),
        chip(Job.SHIFT, "Word")
    )

    private fun drawChips(canvas: Canvas, area: RectF, background: Int, chips: List<List<HintPart>>) {
        hintPaint.textSize = u(Design.TYPE_CHIP)
        hintPaint.color = Contrast.withAlpha(Contrast.inkFor(background), Design.ALPHA_INK_STRONG)
        applyFont(hintPaint, 500)
        badges.drawChipRow(canvas, chips, area, hintPaint, chipFill, chipEdge)
    }

    // ---- Keys ---------------------------------------------------------------

    private fun drawTool(
        canvas: Canvas, key: Key, rect: RectF, s: Float,
        focused: Boolean, bg: Int, ink: Int, soft: Int
    ) {
        val cx = rect.centerX()
        val cy = rect.centerY()
        val active = (key.tool == Tool.SELECT && selecting) || (key.tool == Tool.HISTORY && layer == Layer.CLIPS)
        val colour = when {
            focused -> ink
            active -> accentOn(bg)
            else -> soft
        }
        when (key.tool) {
            // the same size as the icons for Select, Cut, Copy and Paste
            Tool.HISTORY -> drawClock(canvas, cx, cy, u(Design.TYPE_KEY_LABEL) * ICON_TO_TEXT, colour)
            Tool.SETTINGS -> drawGear(canvas, cx, cy, u(Design.TYPE_KEY_LABEL) * ICON_TO_TEXT, colour)
            Tool.VOICE -> Icons.mic(canvas, cx, cy, u(Design.TYPE_KEY_LABEL) * ICON_TO_TEXT, icon(colour))
            Tool.WORD -> {
                // A suggested word, in your letter font. The first one sits on a key with its RS badge;
                // the others are plain, softer text.
                val weight = if (key.best) 600 else 500
                val wordColour = if (focused || key.best) ink else soft
                textPaint.textSize = u(Design.TYPE_KEY_WORD)
                applyFont(textPaint, weight)
                // The word centres in the room the RS badge leaves (not the whole key), so a long first word
                // keeps all its letters on narrow keyboards (4:3 screens, the tour); it only moves when the badge shows
                var badgeRoom = if (key.best && settings.showHints && there(ControllerButton.R3) && guide == null) badges.width(ControllerButton.R3) + u(3f) else 0f
                // A word you'd take should be readable whole: first it gets a little smaller, then the RS badge steps
                // aside, and only then is it cut ("re…" for "republic" on a phone; audit, 30 Oct 2026)
                val w = textPaint.measureText(key.label)
                var size = Design.TYPE_KEY_WORD
                fun fits(room: Float) = w * LABEL_MIN_FIT <= room
                if (badgeRoom > 0f && !fits(rect.width() - u(12f) - badgeRoom) && fits(rect.width() - u(12f))) {
                    badgeRoom = 0f; badgeYields = true; labelBadge = null
                }
                val room = rect.width() - u(12f) - badgeRoom
                if (w > room && fits(room)) size *= room / w
                drawLabel(canvas, if (fits(room)) key.label else ellipsize(key.label, room), cx - badgeRoom / 2f, cy, wordColour, size, weight)
            }
            else -> {
                val text = when (key.tool) {
                    // The count only if it fits next to the corner badge; the word never overlaps anything
                    Tool.SELECT -> if (selecting) toolLabelThatFits(rect, "Selecting · $selectedCount", "Selecting", "Select") else "Select"
                    Tool.PASTE -> clipPreview?.let { toolLabelThatFits(rect, "Paste  “$it”", "Paste", badge = key.hint) } ?: "Paste"
                    else -> key.label
                }
                val size = Design.TYPE_KEY_LABEL * toolFit()
                // On a key too narrow for the word and its badge (Select on a phone at Largest), the badge steps aside
                key.hint?.takeIf { settings.showHints }?.let { b ->
                    textPaint.textSize = u(size); applyFont(textPaint, 500)
                    // the same room drawLabel works with: from the key's padding to 3 dp short of the badge
                    if (textPaint.measureText(text) > rect.width() - u(4f) - badgeInset - badges.width(b) - u(3f)) { badgeYields = true; labelBadge = null }
                }
                // a count that changes as you select: even-width digits, so "Selecting · 9" → "10" doesn't wobble
                if (key.tool == Tool.SELECT && selecting) textPaint.fontFeatureSettings = Design.NUMBERS_TABULAR
                if (toolStyle > 0 && key.tool in ICON_TOOLS) drawToolWithIcon(canvas, key, rect, cy, colour, size)
                else if (key.tool == Tool.PASTE && clipPrivate) {
                    textPaint.textSize = u(size); applyFont(textPaint, 500)
                    val w = textPaint.measureText(text); val gap = u(Design.BADGE_TEXT_GAP + 3f)
                    val dots = w + gap + secretWidth(true) <= rect.width() - 2 * u(6f)
                    val total = w + gap + secretWidth(dots); val x0 = cx - total / 2f
                    drawLabel(canvas, text, x0 + w / 2f, cy, colour, size, 500)
                    drawSecret(canvas, x0 + w + gap, cy, colour, dots)
                } else drawLabel(canvas, text, cx, cy, colour, size, 500)
                textPaint.fontFeatureSettings = null
            }
        }
    }

    // A private copy: a lock and six dots, sized by the word beside them ([textPaint] has its size already).
    private fun secretWidth(dots: Boolean) = textPaint.textSize * (LOCK_TO_TEXT * 1.44f + if (dots) SECRET_DOTS * DOT_STEP + SECRET_GAP else 0f)
    private fun drawSecret(canvas: Canvas, x: Float, cy: Float, colour: Int, dots: Boolean) {
        val size = textPaint.textSize; val s = size * LOCK_TO_TEXT
        Icons.lock(canvas, x + s * 0.72f, cy, s, icon(colour))
        fillPaint.color = colour
        if (dots) for (i in 0 until SECRET_DOTS) canvas.drawCircle(x + s * 1.44f + size * (SECRET_GAP + DOT_STEP * (i + 0.5f)), cy, size * 0.12f, fillPaint)
        logRect(canvas, if (dots) "private:dots" else "private:lock", RectF(x, cy - s, x + secretWidth(dots), cy + s))
    }

    /** Whether every tool's word fits beside its icon in this row (then [toolStyle] 2 shows them). */
    private fun toolWordsFit(sizeDp: Float): Boolean {
        val row = allRows().firstOrNull() ?: return false
        if (toolWordsFor.same(row, width, scale, sizeDp)) return toolWordsFor.answer > 0f
        val paint = Paint(textPaint).apply { textSize = u(sizeDp) }; applyFont(paint, 500)
        val s = paint.textSize * ICON_TO_TEXT; val gap = u(Design.BADGE_TEXT_GAP + 3f)
        val fits = row.withIndex().all { (c, key) ->
            if (key.type != KeyType.TOOL || key.tool !in ICON_TOOLS) return@all true
            val badgeRoom = key.hint?.takeIf { settings.showHints }?.let { badges.width(it) + badgeInset + u(Design.BADGE_TEXT_GAP) } ?: 0f
            2 * s + gap + paint.measureText(key.label) <= keyRect(0, row, c).width() - 2 * u(5f) - badgeRoom
        }
        toolWordsFor.keep(row, width, scale, sizeDp, if (fits) 1f else 0f)
        return fits
    }
    private val toolWordsFor = Fit()

    /** A size worked out for a row at a width and a scale, kept until one of those is another one. The row stands for the settings and the page too: they make new rows. */
    private class Fit {
        var answer = 0f; private var row: Any? = null; private var width = 0; private var scale = 0f; private var size = 0f
        fun same(r: Any, w: Int, s: Float, z: Float) = row === r && width == w && scale == s && size == z
        fun keep(r: Any, w: Int, s: Float, z: Float, a: Float) { row = r; width = w; scale = s; size = z; answer = a }
    }

    /** The top row's tools as words (0, as always), icons (1) or icons and words (2). */
    var toolStyle = 0
        set(v) { field = v; invalidate() }

    /**
     * Select, Cut, Copy or Paste with its icon ([toolStyle] 1: the icon, plus the count or what Paste would paste;
     * 2: the icon and the word). The icon is the words' height and colour, and the whole stays clear of the badge.
     */
    private fun drawToolWithIcon(canvas: Canvas, key: Key, rect: RectF, cy: Float, colour: Int, sizeDp: Float) {
        textPaint.textSize = u(sizeDp); applyFont(textPaint, 500)
        val s = textPaint.textSize * ICON_TO_TEXT
        val gap = u(Design.BADGE_TEXT_GAP + 3f)
        val badgeRoom: Float = key.hint?.takeIf { settings.showHints && !badgeYields }?.let { badges.width(it) + badgeInset + u(Design.BADGE_TEXT_GAP) } ?: 0f
        // Icons and words only where every word fits beside its icon; otherwise the whole row is icons (never a mix)
        val toolStyle = if (toolStyle == 2 && !toolWordsFit(sizeDp)) 1 else toolStyle
        logRect(canvas, "toolkey:${key.tool}", RectF(rect))
        val roomFor = RectF(rect.left + 2 * s + gap, rect.top, rect.right, rect.bottom)
        val secret = key.tool == Tool.PASTE && clipPrivate
        val paste = if (toolStyle == 2) textPaint.measureText("Paste") + gap else 0f
        // no room for everything: first the dots go, then the word; the lock always stays
        val dots = secret && roomFor.width() - 2 * u(6f) >= paste + secretWidth(true)
        val words = when (key.tool) {
            Tool.PASTE -> if (!secret) null else if (toolStyle == 2 && roomFor.width() - 2 * u(6f) >= paste + secretWidth(dots)) "Paste" else ""
            else -> null
        } ?: when (key.tool) {
            Tool.SELECT -> if (selecting) (if (toolStyle == 2) toolLabelThatFits(roomFor, "Selecting · $selectedCount", "$selectedCount") else "$selectedCount")
                else if (toolStyle == 2) "Select" else ""
            Tool.PASTE -> clipPreview?.let { if (toolStyle == 2) toolLabelThatFits(roomFor, "Paste  “$it”", "Paste", badge = key.hint)
                else toolLabelThatFits(roomFor, "“$it”", "", badge = key.hint) } ?: if (toolStyle == 2) "Paste" else ""
            else -> if (toolStyle == 2) key.label else ""
        }
        textPaint.textSize = u(sizeDp); applyFont(textPaint, 500)
        val tw = if (words.isEmpty()) 0f else textPaint.measureText(words)
        val total: Float = 2 * s + (if (words.isEmpty()) 0f else gap + tw) + (if (secret) gap + secretWidth(dots) else 0f)
        // centred on the key, unless that would reach the badge: then centred in the room left of it
        var x0 = rect.centerX() - total / 2f
        if (x0 + total > rect.right - badgeRoom) x0 = (rect.left + rect.right - badgeRoom) / 2f - total / 2f
        val icx = x0 + s
        val p = icon(colour)
        when (key.tool) {
            Tool.SELECT -> Icons.select(canvas, icx, cy, s, p)
            Tool.CUT -> Icons.cut(canvas, icx, cy, s, p)
            Tool.COPY -> Icons.copy(canvas, icx, cy, s, p)
            else -> Icons.paste(canvas, icx, cy, s, p)
        }
        if (secret) drawSecret(canvas, x0 + total - secretWidth(dots), cy, colour, dots)
        logRect(canvas, "toolicon:${key.tool}", RectF(icx - s, cy - s, icx + s, cy + s))
        if (words.isNotEmpty()) {
            textPaint.color = colour; textPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(words, x0 + 2 * s + gap, cy - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
            logRect(canvas, "toolword:${key.tool}", RectF(x0 + 2 * s + gap, cy + textPaint.ascent() / 2f, x0 + 2 * s + gap + tw, cy - textPaint.ascent() / 2f))
            textPaint.textAlign = Paint.Align.CENTER
        }
    }

    /**
     * One size for every word in the top row (Select, Cut, Copy, Paste): each used to shrink on its own, so "Copy"
     * came out smaller than "Cut" beside it on a phone at Largest (audit, 30 Oct 2026). The size is the one the
     * tightest word needs (badges step aside rather than shrink the row); drawLabel then has nothing left to do.
     */
    private fun toolFit(): Float {
        val row = allRows().firstOrNull() ?: return 1f
        if (toolFor.same(row, width, scale, 0f)) return toolFor.answer
        val paint = Paint(textPaint).apply { textSize = u(Design.TYPE_KEY_LABEL) }
        applyFont(paint, 500)
        var f = 1f
        row.forEachIndexed { c, key ->
            if (key.type != KeyType.TOOL || key.tool == Tool.WORD || key.tool == Tool.HISTORY || key.tool == Tool.SETTINGS) return@forEachIndexed
            val rect = keyRect(0, row, c)
            // 1 dp more each side than drawLabel keeps, so drawLabel never has to shrink one word on its own
            val room = rect.width() - 2 * u(5f)
            val w = paint.measureText(key.label)
            if (w > room && w > 0f) f = min(f, room / w)
        }
        f = max(f, TOOL_MIN_FIT)
        toolFor.keep(row, width, scale, 0f, f)
        return f
    }
    private val toolFor = Fit()

    private fun drawClip(canvas: Canvas, key: Key, rect: RectF, ink: Int) {
        val pad = u(10f)
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = u(Design.TYPE_KEY_LABEL)
        textPaint.color = ink
        applyFont(textPaint, 400)
        // A clip waiting to be removed: its place stays, quietly saying so (X brings it back)
        if (key.index == removedClip) {
            val y = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
            // Quiet when the highlight is elsewhere; full ink on the highlight, so it reads on any colour
            val onIt = layer == Layer.CLIPS && focusedClipIndex() == key.index
            textPaint.color = if (onIt) ink else Contrast.withAlpha(ink, Design.ALPHA_INK_SOFT)
            canvas.drawText(REMOVED_LABEL, rect.left + pad, y, textPaint)
            logRect(canvas, "label:$REMOVED_LABEL", RectF(rect.left + pad, rect.top, rect.left + pad + textPaint.measureText(REMOVED_LABEL), rect.bottom))
            textPaint.textAlign = Paint.Align.CENTER
            return
        }
        val oneLine = key.label.replace('\n', ' ').trim()
        // a pinned clip: a pin at the right, in the words' colour, and the words make room for it
        val pinned = key.index < pinnedClips
        val pinS = textPaint.textSize * 0.5f
        if (pinned) {
            val pcx = rect.right - pad - pinS * 0.7f
            Icons.pin(canvas, pcx, rect.centerY(), pinS, icon(ink))
            logRect(canvas, "pin:${key.index}", RectF(pcx - pinS * 0.62f, rect.centerY() - pinS, pcx + pinS * 0.62f, rect.centerY() + pinS))
        }
        val available = max(0f, rect.width() - 2 * pad - if (pinned) pinS * 1.4f + u(6f) else 0f)
        val fits = textPaint.breakText(oneLine, true, available, null)
        val shown = if (fits < oneLine.length) oneLine.take(max(0, fits - 1)) + "…" else oneLine
        val y = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(shown, rect.left + pad, y, textPaint)
        logRect(canvas, "clip:${key.index}", RectF(rect.left + pad, y + textPaint.ascent(), rect.left + pad + textPaint.measureText(shown), y + textPaint.descent()))
        logRect(canvas, "card:${key.index}", RectF(rect))
        textPaint.textAlign = Paint.Align.CENTER
    }

    /** Shortens [text] with "…" until it fits [room] (textPaint must already have its size and font). */
    private fun ellipsize(text: String, room: Float): String {
        if (textPaint.measureText(text) <= room) return text
        var t = text
        while (t.length > 1 && textPaint.measureText("$t…") > room) t = t.dropLast(1)
        return "$t…"
    }

    /** A multi-letter key's label (".com" on a one-column key): the word size, smaller to fit its key, never under [Design.TYPE_MIN]. */
    private fun wordKeySize(text: String, keyW: Float): Float {
        val p = Paint(textPaint).apply { textSize = u(Design.TYPE_KEY_WORD) }
        applyFont(p, 400 + settings.letterWeight * 25)
        val room = keyW - 2 * u(LABEL_SIDE_DP); val tw = p.measureText(text)
        return if (tw > room && tw > 0f) max(Design.TYPE_MIN, Design.TYPE_KEY_WORD * room / tw) else Design.TYPE_KEY_WORD
    }

    /** Letters: the chosen font, at the chosen weight. */
    private fun drawLetter(canvas: Canvas, text: String, cx: Float, cy: Float, colour: Int, sizeDp: Float = Design.TYPE_KEY, keyW: Float = 0f) {
        textPaint.color = colour
        textPaint.textSize = u(sizeDp) * letterFit(sizeDp, keyW)
        applyFont(textPaint, 400 + settings.letterWeight * 25)
        coverMissingGlyphs(textPaint, text)
        shadowForClear(textPaint)
        if (customFont == null && settings.letterWeight > 0) {
            // The system font can't change weight smoothly, so thicken the outline instead
            textPaint.style = Paint.Style.FILL_AND_STROKE
            textPaint.strokeWidth = settings.letterWeight * 0.1f * dp * scale
        }
        val y = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        // A badge in the corner (two sticks: the button that types): the letter steps left of it; where it can't, the badge goes
        var x = cx
        val badge = labelBadge?.takeIf { labelKey?.contains(cx, cy) == true }
        if (badge != null) {
            val half = textPaint.measureText(text) / 2f; val aside = min(cx, badge.left - u(3f) - half)
            if (aside - half >= labelKey!!.left + u(3f)) x = aside else badgeYields = true
        }
        canvas.drawText(text, x, y, textPaint)
        logText(canvas, text, x, y)
        textPaint.style = Paint.Style.FILL
        textPaint.strokeWidth = 0f
    }

    /**
     * How much the letters shrink so the widest one on the keyboard fits its key with [LETTER_SIDE_DP] each side:
     * 1 almost always. On a small phone at Largest, W, Æ, Ж, Щ and Ю ran past their keys (audit, 30 Oct 2026).
     * One factor for every letter on screen, so a W is never smaller than the M beside it. Cached per state.
     */
    private fun letterFit(sizeDp: Float, keyW: Float): Float {
        if (keyW <= 0f) return 1f
        val kept = if (capitals) capitalsFor else lettersFor
        if (kept.same(allRows(), keyW.toInt(), scale, sizeDp)) return kept.answer
        val paint = Paint(textPaint).apply { textSize = u(sizeDp); style = Paint.Style.FILL }
        applyFont(paint, 400 + settings.letterWeight * 25)
        val stroke = if (customFont == null) settings.letterWeight * 0.1f * dp * scale else 0f
        // single letters only: ".com" in web boxes is a CHAR key too, and shrank every letter to its size
        val widest = allRows().flatten().filter { it.type == KeyType.CHAR && displayLabel(it).codePointCount(0, displayLabel(it).length) == 1 }.maxOfOrNull {
            val t = displayLabel(it); coverMissingGlyphs(paint, t); paint.measureText(t) + stroke
        } ?: 0f
        val room = keyW - 2 * u(LETTER_SIDE_DP)
        val f = if (widest > room && widest > 0f) room / widest else 1f
        kept.keep(allRows(), keyW.toInt(), scale, sizeDp, f)
        return f
    }
    private val lettersFor = Fit()
    private val capitalsFor = Fit()

    /**
     * Hyperlegible has no Cyrillic letters (and no ₺ ₽ ₴). For those, switch to Inter,
     * which has them all, instead of letting Android mix in a font that doesn't match.
     */
    private fun coverMissingGlyphs(paint: Paint, text: String) {
        if (settings.font != FontChoice.HYPERLEGIBLE) return
        val inter = fontInter ?: return
        val missing = glyphCache.getOrPut(text) {
            val probe = Paint(paint).apply { typeface = fontHyperlegible }
            text.any { !it.isWhitespace() && !probe.hasGlyph(it.toString()) }
        }
        if (missing) paint.typeface = weighted(inter, lastFontWeight)   // keeps the chosen letter weight
    }

    /** Which labels Hyperlegible can't draw, worked out once per label (not every frame). */
    private val glyphCache = HashMap<String, Boolean>()

    /** The first of these labels that fits a tool key, clear of its corner badge. The last one is used regardless. */
    /**
     * The longest of [options] that fits beside the key's corner badge. Measured with the badge this key
     * really shows (its width differs per button style) and the corner inset of the chosen key shape;
     * the label is centred, so it keeps that room on both sides. CombinationsTest checks every case.
     */
    private fun toolLabelThatFits(rect: RectF, vararg options: String, badge: ControllerButton? = ControllerButton.SELECT): String {
        textPaint.textSize = u(Design.TYPE_KEY_LABEL)
        applyFont(textPaint, 500)
        val side = if (settings.showHints && badge != null) badges.width(badge) + badgeInset + u(Design.BADGE_TEXT_GAP) else u(6f)
        val room = rect.width() - 2 * side
        return options.firstOrNull { textPaint.measureText(it) <= room } ?: options.last()
    }

    /** True when a space-bar label fits with room to spare (short space bars in web boxes, narrow screens). */
    private fun labelFits(text: String, rect: RectF): Boolean {
        textPaint.textSize = u(Design.TYPE_KEY_LABEL)
        applyFont(textPaint, 500)
        return textPaint.measureText(text) <= rect.width() - 2 * u(18f)       // clear of the corner badge
    }

    /** On the Clear theme a soft dark shadow keeps letters crisp over busy pictures. */
    private fun shadowForClear(paint: Paint) {
        if (clear) paint.setShadowLayer(u(2f), 0f, u(0.5f), Contrast.withAlpha(Color.BLACK, Design.SHADOW_CLEAR))
        else paint.clearShadowLayer()
    }

    /** The key being drawn and its corner badge, so its words keep clear of the badge (set in drawKeyContent). */
    private var labelKey: RectF? = null
    private var labelBadge: RectF? = null
    /** Set when a key's word needs the badge's room: that key shows no badge this frame. */
    private var badgeYields = false

    /**
     * A word on a key, centred. On a key too narrow for the word and its corner badge side by side (phones
     * held upright, small handhelds, the largest size) the word first steps left, out of the badge's way,
     * then shrinks a little (to [LABEL_MIN_FIT] at most), and last steps down below the badge. It never
     * leaves its key. CombinationsTest checks every language, size, style and screen.
     */
    private fun drawLabel(canvas: Canvas, text: String, cx: Float, cy: Float, colour: Int, sizeDp: Float, weight: Int) {
        textPaint.color = colour
        textPaint.textSize = u(sizeDp)
        applyFont(textPaint, weight)
        coverMissingGlyphs(textPaint, text)
        shadowForClear(textPaint)
        var x = cx
        var y = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        val key = labelKey
        if (key != null && key.contains(cx, cy)) {
            val pad = u(4f)
            var badge = labelBadge
            fun place() {
                val w = textPaint.measureText(text)
                val b = badge
                val right = if (b != null && y + textPaint.descent() > b.top && y + textPaint.ascent() < b.bottom) b.left - u(3f) else key.right - pad
                if (w > right - (key.left + pad))
                    textPaint.textSize = max(u(sizeDp) * LABEL_MIN_FIT, textPaint.textSize * (right - key.left - pad) / w)
                val w2 = textPaint.measureText(text)
                x = max(key.left + pad + w2 / 2f, min(cx, right - w2 / 2f))
            }
            place()
            // Still in the badge's way: below it instead
            val b0 = badge
            if (b0 != null && x + textPaint.measureText(text) / 2f > b0.left - u(1f) && y + textPaint.ascent() < b0.bottom) {
                y = min(key.bottom - u(2f) - textPaint.descent(), b0.bottom + u(1f) - textPaint.ascent())
                x = cx; place()
            }
            // No room for both at all (a short key in the tool strip): the word is what the key does, so the
            // badge steps aside on this key (the Button guide still lists it)
            val w = textPaint.measureText(text)
            if (b0 != null && x + w / 2f > b0.left - u(1f) && y + textPaint.descent() > b0.top && y + textPaint.ascent() < b0.bottom) {
                badgeYields = true
                logRect(canvas, "yield:$text", key)
                y = cy - (textPaint.descent() + textPaint.ascent()) / 2f
                textPaint.textSize = u(sizeDp)
                badge = null; place()
            }
            // Wider than the key itself (TV mode at the largest size on a phone): smaller, never outside
            val w3 = textPaint.measureText(text)
            if (w3 > key.width() - 2 * pad) {
                textPaint.textSize *= (key.width() - 2 * pad) / w3
                x = cx
            }
        }
        canvas.drawText(text, x, y, textPaint)
        logText(canvas, text, x, y)
    }

    // =====================================================================
    // ICONS: one family. Same stroke, round caps and joins, fit a 2.4 s box.
    // =====================================================================

    /** Shift: outline = off, filled on tinted key = next letter / RT held, bar on solid key = caps lock. */
    // The icons themselves live in Icons.kt (one family for the keyboard, Settings and the tour)
    private fun drawShift(canvas: Canvas, cx: Float, cy: Float, s: Float, focused: Boolean, bg: Int, ink: Int) {
        iconPaint.color = if (!focused && shiftLook == ShiftState.ONCE) accentOn(bg) else ink
        Icons.shift(canvas, cx, cy, s, shiftLook, iconPaint)
    }

    private fun icon(ink: Int) = iconPaint.apply { color = ink; style = Paint.Style.STROKE }
    private fun drawBackspace(canvas: Canvas, cx: Float, cy: Float, s: Float, ink: Int) = Icons.backspace(canvas, cx, cy, s, icon(ink))
    private fun drawUndo(canvas: Canvas, cx: Float, cy: Float, s: Float, ink: Int) = Icons.undo(canvas, cx, cy, s, icon(ink))
    private fun drawEnter(canvas: Canvas, cx: Float, cy: Float, s: Float, ink: Int) {
        val m = enterHold?.mark() ?: return Icons.enter(canvas, cx, cy, s, icon(ink), enterLook)
        if (m.line > 0f) Icons.enter(canvas, cx, cy, s, icon(fade(ink, m.line)), enterLook)
        if (m.send > 0f) Icons.enter(canvas, cx, cy, s, icon(fade(ink, m.send)), EnterLook.SEND)
    }

    /** Checks: what is behind the Enter key's icon, the highlight colour, and the icon's own. */
    internal fun enterColoursForCheck(lit: Boolean) = Key(KeyType.ENTER).let { k -> val bg = visibleBg(k, lit); Triple(bg, colAccent, inkOn(k, bg, lit)) }

    /** Hold Enter to send: the key fills from its left edge, under the icon and inside the key's own shape (the highlight's, when it's lit). */
    private fun drawEnterHold(canvas: Canvas, rows: List<List<Key>>, lit: List<Focus>) {
        val hold = enterHold?.takeIf { hasEnterKey } ?: return       // Fewer keys: the pill shows it, and the keyboard has nothing to redraw
        when (val wait = hold.nextIn()) { -1L -> return; 0L -> postInvalidateOnAnimation(); else -> postInvalidateDelayed(wait) }
        val m = hold.mark()?.takeIf { it.fill > 0f } ?: return
        fillKey(canvas, rows, lit, m.fill, m.strength, "enterfill") { it.type == KeyType.ENTER }
    }
    /** The settings key, held for Android's keyboard picker: the same fill, once it's more than a tap. */
    private fun drawToolHold(canvas: Canvas, rows: List<List<Key>>, lit: List<Focus>) {
        if (toolMark.moves) postInvalidateOnAnimation()
        val f = (toolMark.level() - TOOL_TAP) / (1 - TOOL_TAP); if (f > 0f) fillKey(canvas, rows, lit, f, 1f, "toolfill", ::holdsTool)
    }
    private fun fillKey(canvas: Canvas, rows: List<List<Key>>, lit: List<Focus>, fill: Float, strength: Float, name: String, which: (Key) -> Boolean) {
        rows.forEachIndexed { r, row -> row.forEachIndexed { c, key ->
            if (!which(key)) return@forEachIndexed
            val f = lit.firstOrNull { it.row == r && it.col == c }
            var radius = corner; val down = downAt(r, c)
            val shape = if (f == null) RectF(keyRect(r, row, c)).apply { top += down; bottom -= lipHeight - down } else on(f) { highlightRect() }
            if (f != null) {
                radius = min(corner + on(f) { highlightGrow() }, shape.height() / 2f)
                // inside the highlight's own ring, so the ring stays whole
                val ring = max(if (style == HighlightStyle.GLOW || tv) u(if (tv) Design.RING_GLOW_TV else Design.RING_GLOW) + u(Design.RING_GAP) else 0f,
                    if (style == HighlightStyle.OUTLINE) u(Design.RING_OUTLINE) else 0f)
                shape.inset(ring, ring); radius = max(0f, radius - ring)
            }
            val bg = visibleBg(key, f != null)
            fillPaint.color = fade(EnterHold.fill(bg, colAccent, inkOn(key, bg, f != null)), strength)
            val x = shape.left + shape.width() * fill
            logRect(canvas, name, RectF(shape).apply { right = x })
            canvas.save(); canvas.clipRect(shape.left, shape.top, x, shape.bottom)
            canvas.drawRoundRect(shape, radius, radius, fillPaint)
            canvas.restore()
        } }
    }
    private fun drawClock(canvas: Canvas, cx: Float, cy: Float, r: Float, colour: Int) = Icons.clock(canvas, cx, cy, r, icon(colour))
    private fun drawGear(canvas: Canvas, cx: Float, cy: Float, r: Float, colour: Int) = Icons.gear(canvas, cx, cy, r, icon(colour))

    // =====================================================================
    // TOUCH
    // =====================================================================
    // Touch (1.3, Emre): a tapped key takes the highlight at once (it doesn't glide over from the last one), and a held
    // Delete repeats like a held X. (Space doesn't repeat: two quick spaces make a full stop.)
    private var touchRepeat: Runnable? = null
    private fun stopTouchRepeat() { touchRepeat?.let { removeCallbacks(it) }; touchRepeat = null }
    private fun startTouchRepeat(key: Key) {
        stopTouchRepeat()
        var n = 0
        val r = object : Runnable {
            override fun run() { press(key); n++; postDelayed(this, if (n < TOUCH_REPEAT_FAST_AFTER) TOUCH_REPEAT_MS else TOUCH_REPEAT_FAST_MS) }
        }
        touchRepeat = r
        postDelayed(r, TOUCH_REPEAT_START_MS)
    }
    /** Checks: every key's box, row by row (What's new's split animation moves each key from one layout to the other). */
    internal fun keyBoxesForCheck(): List<Triple<Int, Key, RectF>> = allRows().let { rows ->
        rows.indices.flatMap { r -> rows[r].indices.map { c -> Triple(r, rows[r][c], keyRect(r, rows[r], c)) } } }
    /** Checks: the accent tray's cells while it's open (empty otherwise). */
    internal fun accentCellsForCheck(): List<RectF> = accents?.let { a -> a.list.indices.map { cellRect(a, it) } } ?: emptyList()

    // The settings key's hold (1.3): a tap opens Settings as before, holding it opens Android's keyboard picker (the
    // switcher the full screen height takes away from the system strip). It waits for the let-go to tell the two apart.
    private val toolMark = HoldMark(this, TOOL_HOLD_MS, ::invalidate) { toolHoldFired = true; feedback?.confirm(); heldTool?.tool?.let { listener?.onToolHold(it) } }
    private var heldTool: Key? = null
        set(v) { field = v; if (v != null) toolMark.press() else toolMark.letGo() }
    private var toolHoldFired = false
    private fun holdsTool(key: Key) = key.type == KeyType.TOOL && key.tool == Tool.SETTINGS
    private fun startToolHold(key: Key) { heldTool = key; toolHoldFired = false }
    /** Let go: a short press does what a tap always did; after a hold, nothing more. */
    private fun endToolHold() {
        val key = heldTool ?: return
        heldTool = null
        if (!toolHoldFired) press(key)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
            letUp(HeldBy.TOUCH); listener?.onLetGo(HeldBy.TOUCH, cancelled = e.actionMasked == MotionEvent.ACTION_CANCEL)
        }
        if (e.actionMasked == MotionEvent.ACTION_UP) { stopTouchRepeat(); endToolHold(); return true }
        if (e.actionMasked == MotionEvent.ACTION_CANCEL) { stopTouchRepeat(); heldTool = null; return true }
        if (e.actionMasked != MotionEvent.ACTION_DOWN) return true
        listener?.onTouchDown()
        // Accents open: tap one to type it, tap anywhere else to keep the plain letter
        accents?.takeIf { it.open }?.let { a ->
            val hit = a.list.indices.firstOrNull { i ->
                val rc = cellRect(a, i)
                e.x >= rc.left - gap / 2 && e.x <= rc.right + gap / 2 && e.y >= rc.top - gap && e.y <= rc.bottom + gap / 2
            }
            if (hit != null) {
                chooseAccent(hit, heard = true)
                closeAccents(keep = true)
            } else closeAccents(keep = false)
            return true
        }
        val rows = allRows()
        for (r in rows.indices) {
            for (c in rows[r].indices) {
                val rect = keyRect(r, rows[r], c)
                val hit = e.x >= rect.left - gap / 2 && e.x <= rect.right + gap / 2 &&
                    e.y >= rect.top - gap / 2 && e.y <= rect.bottom + gap / 2
                if (hit) {
                    if (rows[r][c].type == KeyType.GAP) return true
                    if (r == 0 && teaching) { goTo(r, c); animateFocus(snap = true); return true }      // first the tools come back, then a touch uses them
                    goTo(r, c)
                    animateFocus(snap = true)
                    if (holdsTool(rows[r][c])) { startToolHold(rows[r][c]); return true }
                    press(rows[r][c], HeldBy.TOUCH)
                    if (rows[r][c].type == KeyType.DELETE) startTouchRepeat(rows[r][c])
                    return true
                }
            }
        }
        return true
    }
}

/** Split's sizes and room check, shared by the keyboard and Settings (which shows the switch only where Split fits). */
object SplitRoom {
    const val EDGE_DP = 6f          // the keyboard's own margin round its keys (every layout, not only Split)
    const val UNIT_DP = 65f         // a unit (a tenth of a row) at normal size: keys about twice as wide as tall
    const val MIN_UNIT_DP = 44f     // narrower than this and Split isn't offered: letters and badges get cramped
    const val MIN_GAP_DP = 48f      // the least room between the windows, so they read as two
    const val MARGIN_DP = 6f        // the windows keep this clear of the screen's sides and bottom

    /** The width Split needs at the normal size, in dp, with halves of [half] units. */
    fun need(half: Float) = 2 * (half * MIN_UNIT_DP + 2 * EDGE_DP + MARGIN_DP) + MIN_GAP_DP

    /**
     * Whether this screen, held as it is now, has room for Split at the normal size. Larger sizes fit too: their
     * keys narrow a little to make room.
     */
    fun splitPossible(context: Context, language: Language): Boolean {
        val c = context.resources.configuration
        if (c.orientation != android.content.res.Configuration.ORIENTATION_LANDSCAPE) return false
        return c.screenWidthDp >= need(Layouts.splitHalfUnits(language))
    }
}

// Two-stick, pointing. A stick nearer the middle than this is at rest; pushed this far it's at the edge (few sticks reach
// a full 1); and a key keeps the highlight this share of its size past its edge.
private const val AIM_REST = 0.15f
private const val AIM_FULL = 0.92f
private const val AIM_KEEP = 0.18f

/** A finger held on Delete: it starts repeating after this long, then every [TOUCH_REPEAT_MS], faster after a while. */
private const val TOUCH_REPEAT_START_MS = 420L
/** Holding the settings key this long opens the keyboard picker instead of Settings. */
private const val TOOL_HOLD_MS = 500L
/** Up to here (about 120 ms) it may still be a tap, and nothing shows. */
private const val TOOL_TAP = 0.34f
private const val TOUCH_REPEAT_MS = 75L
private const val TOUCH_REPEAT_FAST_MS = 40L
private const val TOUCH_REPEAT_FAST_AFTER = 12

/** Split: the longest language name the space bar shows in full; longer ones show their code (SV · FI, PT, UK). */
private const val LEARN_LETTERS = 3            // two sticks: what each half types before the first-time row goes
private const val WAY_NOTE_PAD_DP = 14f; private const val WAY_NOTE_HEIGHT_DP = 58f
private const val SPACE_CODE_SIDE_DP = 12f
private const val SPLIT_NAME_MAX = 8

// The light: how many strengths a label has on its way up (each kept once made), and the points the wave's soft edge is drawn through
private const val LIGHT_STEPS = 64
private const val WAVE_STOPS = 7

/** The tour's guide badge, against the keys' own corner badges. */
private const val GUIDE_BADGE = 2.3f
/** The guide badge is at most this share of its key's height. */
private const val GUIDE_KEY_SHARE = 1.0f
/** ...and at most this share of its width (narrow keys on an upright phone). */
private const val GUIDE_KEY_WIDTH = 0.7f
/** How dark the rest of the keyboard goes when a turn wants one key only. */
private const val GUIDE_DIM = 170
