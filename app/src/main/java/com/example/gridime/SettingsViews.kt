package com.example.gridime

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Shared look for the Settings app: black, calm, one focus ring in the highlight colour. */
object SettingsStyle {
    val background: Int = Design.SURFACE_BG
    val surface: Int = Design.SURFACE_CARD
    val surfaceFocused: Int = Design.SURFACE_RAISED
    val track: Int = Design.TRACK
    val textPrimary: Int = Design.TEXT_PRIMARY
    val textSecondary: Int = Design.TEXT_SECONDARY
    val divider: Int = Design.EDGE_DIVIDER
    /**
     * The interface's typeface: Atkinson Hyperlegible Next, the family of the logo's wordmark and the keyboard's
     * letters (one voice everywhere, made so similar letters never look alike). [regular] for reading, [medium] for
     * titles, labels and values at 600, two steps (200) above the text so the difference shows. Loaded by [init];
     * Android's own font stands in until then. To try another family, change [Design.UI_FONT].
     */
    var regular: Typeface = Typeface.DEFAULT
        private set
    var medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        private set

    fun init(context: Context) {
        val base = runCatching { context.resources.getFont(Design.UI_FONT) }.getOrNull() ?: return
        regular = Typeface.create(base, Design.WEIGHT_TEXT, false)
        medium = Typeface.create(base, Design.WEIGHT_STRONG, false)
    }

    /** Every text view under [root] that hasn't chosen its own typeface reads in [regular]. Runs after each layout. */
    fun useFont(root: View) {
        fun walk(v: View) {
            if (v is TextView && (v.typeface == null || v.typeface == Typeface.DEFAULT)) v.typeface = regular
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        root.viewTreeObserver.addOnGlobalLayoutListener { walk(root) }
    }

    /**
     * Your highlight colour. Settings uses it for everything that shows "you are here" or
     * "this is on": the active tab, the focus ring, chosen options, switches and sliders.
     * Text stays white, so the colour only appears where it means something.
     */
    var accent: Int = Design.BRAND_ACCENT   // Inlay teal, the app's default, until settings load
        set(value) {
            field = value
            focusRings.forEach { it.setStroke(ringWidth, value) }
        }
    /** Readable text on top of the accent (white or near-black, picked by contrast). */
    val onAccent: Int get() = Contrast.inkFor(accent)

    /** Every focus ring made so far, so a new colour reaches them all at once. */
    private val focusRings = java.util.Collections.newSetFromMap(java.util.WeakHashMap<GradientDrawable, Boolean>())
    private var ringWidth = 0

    /**
     * True on narrow screens (portrait, small handhelds). Wide controls then sit under
     * their title instead of beside it, so nothing gets squeezed.
     */
    fun isNarrow(context: Context): Boolean = context.resources.configuration.screenWidthDp < 600

    private val argb = ArgbEvaluator()
    fun blend(from: Int, to: Int, t: Float): Int = argb.evaluate(t.coerceIn(0f, 1f), from, to) as Int

    /** Rounded background: filled + accent ring when focused, soft fill when pressed. No fades: two rows never wear the ring at once. */
    fun focusBackground(context: Context, radiusDp: Float): Drawable {
        val dp = context.resources.displayMetrics.density
        ringWidth = (Design.STROKE_FOCUS * dp).roundToInt()
        fun shape(fill: Int, ring: Boolean) = GradientDrawable().apply {
            cornerRadius = radiusDp * dp
            setColor(fill)
            if (ring) {
                setStroke(ringWidth, accent)
                focusRings.add(this)
            }
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), shape(surfaceFocused, ring = true))
            addState(intArrayOf(android.R.attr.state_pressed), shape(surfaceFocused, ring = false))
            addState(intArrayOf(), shape(Color.TRANSPARENT, ring = false))
        }
    }
}

// =========================================================================
// ROWS: Up/Down moves between rows, Left/Right changes the value, A acts
// =========================================================================

/**
 * One settings row. [stacked] puts the control under the text instead of beside it,
 * for controls that need the full width.
 */
abstract class SettingRow(
    context: Context,
    title: String,
    subtitle: String?,
    stacked: Boolean = false
) : LinearLayout(context) {

    companion object {
        /** The least room a row's name gets beside its control before the control moves under it. */
        const val TEXT_MIN_DP = 176f
        /** Button icons used in subtitles. Set by the Settings screen before building rows. */
        var buttonStyle: ButtonStyle = ButtonStyle.XBOX
        /** Sounds and vibration for changes made in Settings. */
        var sounds: Feedback? = null
    }

    /** Called when Left is pressed on a row that has nothing to change. */
    var onLeaveLeft: (() -> Unit)? = null

    /** The row's name as written (Find a setting searches it, and checks find rows by it). */
    val rowTitle: String = title
    /** The row's hint as written, for Find. */
    val rowHint: String = subtitle ?: ""
    /** More words Find may match (a locked row shows how to unlock it as its hint, and keeps what it does here). */
    var findText: String = ""

    /** What the device picture beside this row shows for it (OnPicture); null: nobody has said, and the checks fail on that. */
    open var onPicture: (() -> OnPicture)? = null

    private var flashLook: RowFlash? = null
    /** Find went here: a short flash of your colour, so the eye lands on the row. */
    fun flash() { setWillNotDraw(false); (flashLook ?: RowFlash(this).also { flashLook = it }).start() }

    protected val dp = resources.displayMetrics.density
    protected fun px(v: Float) = (v * dp).roundToInt()
    protected val stackedLayout = stacked
    private val titleView = TextView(context)
    private var subtitleView: View? = null

    /**
     * While the keyboard is open on a short screen, the hint steps aside (every row at once, so nothing jumps), so
     * the setting's name and its control always show together above the keyboard (audit, 30 Oct 2026).
     */
    var compact = false
        set(v) { if (field == v) return; field = v; subtitleView?.visibility = if (v) View.GONE else View.VISIBLE }
    private var control: View? = null
    private lateinit var textsView: LinearLayout

    /** The row's sign, in a column of its own before the name. Every row on a tab has one, pages one step deeper have none. */
    var sign: Sign? = null
        set(v) { field = v; setWillNotDraw(false); textsView.setPadding(if (v == null) 0 else px(Design.SIGN_ROW_ROOM), 0, 0, 0); invalidate() }
    private val signPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }
    /** Another app's own icon, in the sign's place (About's "From the same maker"): its real file, never redrawn. */
    var appIcon: android.graphics.drawable.Drawable? = null
        set(v) { field = v; setWillNotDraw(false); textsView.setPadding(if (v == null) 0 else px(Design.APP_ICON + Design.SPACE_L), 0, 0, 0); minimumHeight = px(Design.APP_ICON + 2 * Design.SPACE_M); invalidate() }
    private fun drawSign(canvas: Canvas) {
        appIcon?.let { val y = textsView.top + (textsView.height - px(Design.APP_ICON)) / 2; it.setBounds(textsView.left, y, textsView.left + px(Design.APP_ICON), y + px(Design.APP_ICON)); it.draw(canvas)
            // a hairline round it, or a dark icon melts into the row
            signPaint.style = Paint.Style.STROKE; signPaint.strokeWidth = 2 * Design.STROKE_HAIRLINE * dp; signPaint.color = Design.EDGE_CARD; val r = Design.APP_ICON * dp * 0.235f
            canvas.drawRoundRect(textsView.left.toFloat(), y.toFloat(), textsView.left + Design.APP_ICON * dp, y + Design.APP_ICON * dp, r, r, signPaint) }
        sign?.draw(canvas, textsView.left + (Design.SIGN_ROW + 0.5f) * dp, textsView.top + textsView.height / 2f, Design.SIGN_ROW * dp,
            Icons.line(signPaint, dp, if (isFocused) SettingsStyle.textPrimary else Contrast.withAlpha(SettingsStyle.textSecondary, Design.ALPHA_SIGN)))
    }

    /**
     * A row with its control beside the name puts the control under the name instead when the name would get less
     * than [TEXT_MIN_DP] (on a phone the Button guide's "Jump a whole word with the stick" ran over seven lines
     * beside its badges; audit, 30 Oct 2026). Decided at every layout, so it follows rotation and screen size.
     */
    private var autoStacked = false

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val c = control
        if (c is DoorValueView && c.value != null) { if (MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED) sayValue(MeasureSpec.getSize(widthSpec) - paddingLeft - paddingRight, c) }
        else if (!stackedLayout && c != null && MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED) {
            val room = MeasureSpec.getSize(widthSpec) - paddingLeft - paddingRight
            c.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            val beside = room - c.measuredWidth - px(Design.SPACE_L)
            // only when the name would really wrap there: "Undo" stays beside its badges on a phone
            textsView.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            val stack = beside < px(TEXT_MIN_DP) && textsView.measuredWidth > beside
            if (stack != autoStacked) { autoStacked = stack; restack(stack) }
        }
        super.onMeasure(widthSpec, heightSpec)
    }

    /** A door whose value doesn't fit beside its name says it in the hint's place, so the row stays two calm lines with the arrow at the end. */
    private fun sayValue(room: Int, c: DoorValueView) {
        val hint = subtitleView as? TextView ?: return
        val any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        c.valueShown = true; c.measure(any, any); titleView.measure(any, any)
        val beside = room - c.measuredWidth - px(Design.SPACE_L) - textsView.paddingLeft
        val fits = beside >= px(TEXT_MIN_DP) && titleView.measuredWidth <= beside
        c.valueShown = fits
        val say = if (fits) rowHint else c.value!!
        if (hint.text.toString() != say) hint.text = say
    }

    private fun restack(stack: Boolean) {
        orientation = if (stack) VERTICAL else HORIZONTAL
        gravity = if (stack) Gravity.START else Gravity.CENTER_VERTICAL
        textsView.layoutParams = if (stack) LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT) else LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        control?.let { v -> v.layoutParams = (v.layoutParams as LayoutParams).apply {
            if (stack) { topMargin = px(Design.SPACE_M); marginStart = 0 } else { topMargin = 0; marginStart = px(Design.SPACE_L) } } }
    }

    /** "Action · detail": the detail after the dot in the quieter subtitle colour and weight. */
    protected fun qualifyTitle() {
        val t = titleView.text.toString(); val i = t.indexOf(" · ")
        if (i < 0) return
        titleView.text = android.text.SpannableString(t).apply {
            setSpan(android.text.style.ForegroundColorSpan(SettingsStyle.textSecondary), i, t.length, 0)
            setSpan(android.text.style.TypefaceSpan(SettingsStyle.regular), i, t.length, 0)
        }
    }

    /** A row with nothing to do right now: its name steps back to the hint's grey (still readable, never faded). */
    protected fun quietTitle() { titleView.setTextColor(SettingsStyle.textSecondary) }

    /** "A Undo", where the row's control was. */
    protected fun undoBadge() = BadgeLineView(context, listOf(HintPart.Badge(ControllerButton.A), HintPart.Text("Undo")),
        buttonStyle, Design.TYPE_ROW, SettingsStyle.accent, badgeScale = Design.BADGE_INLINE)

    /** Changes the row's words in place (for rows that change state, like "Cleared · Undo"). */
    protected fun setTexts(title: String, subtitle: String) {
        titleView.text = title
        (subtitleView as? TextView)?.text = subtitle
    }

    /** Another line under the name (it may hold button badges), for rows whose line changes. */
    protected fun setSubtitle(text: String) {
        subtitleView?.let { textsView.removeView(it) }
        subtitleView = subtitleView(context, text).also {
            it.visibility = if (compact) View.GONE else View.VISIBLE
            textsView.addView(it, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)) }
    }

    init {
        orientation = if (stacked) VERTICAL else HORIZONTAL
        gravity = if (stacked) Gravity.START else Gravity.CENTER_VERTICAL
        isFocusable = true
        isClickable = true
        // Android's own click sound would play on top of the keyboard's sound pack
        isSoundEffectsEnabled = false
        minimumHeight = px(64f)
        background = SettingsStyle.focusBackground(context, Design.RADIUS_ROW)
        setPadding(px(Design.SPACE_L), px(Design.SPACE_M), px(Design.SPACE_L), px(Design.SPACE_M))

        val texts = LinearLayout(context).apply {
            orientation = VERTICAL
            textsView = this
            addView(titleView.apply {
                text = title
                textSize = Design.TYPE_ROW
                typeface = SettingsStyle.medium
                setTextColor(SettingsStyle.textPrimary)
            })
            subtitle?.let {
                addView(subtitleView(context, it).also { v -> subtitleView = v },
                    LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = px(Design.SPACE_XS) })
            }
        }
        addView(texts, if (stacked) LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        else LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        setOnClickListener { activate() }
    }

    private fun subtitleView(context: Context, subtitle: String): View {
        val parts = HintText.parse(subtitle)
        return if (parts.none { it is HintPart.Badge || it is HintPart.Dpad }) {
            TextView(context).apply {
                text = subtitle
                textSize = Design.TYPE_CAPTION
                setTextColor(SettingsStyle.textSecondary)
                setLineSpacing(0f, Design.LINE_CAPTION)
            }
        } else {
            // wraps like a normal hint instead of being cut at the row's edge (audit, 30 Oct 2026)
            BadgeLineView(context, parts, buttonStyle, Design.TYPE_CAPTION, SettingsStyle.textSecondary, badgeScale = Design.BADGE_INLINE, wrap = true)
        }
    }

    protected fun setControl(view: View) {
        control?.let { removeView(it) }
        control = view
        val params = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        if (stackedLayout) params.topMargin = px(Design.SPACE_M) else params.marginStart = px(Design.SPACE_L)
        addView(view, params)
    }

    /** Left (-1) or Right (+1). Returns true if this row used the press. */
    protected open fun step(dir: Int): Boolean = false

    /** A button or a tap. */
    protected open fun activate() = Unit

    /** False for rows that only show information: A does nothing there, so it makes no sound. */
    protected open val interactive: Boolean get() = true

    /** Redraw anything that looks different while focused. */
    protected open fun onFocusLook(focused: Boolean) = Unit

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (!step(-1)) onLeaveLeft?.invoke()
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                step(1)
                return true
            }
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (event.repeatCount == 0 && interactive) activate()          // the row itself stays still, as with the D-pad (Emre, 26 Dec 2026: "it flickers")
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        onFocusLook(gainFocus)
        // found once the row has been visited: it goes as you move on (not the moment the page opens on it)
        if (gainFocus) visited = true else if (newMark && visited) onFound?.invoke()
    }

    /**
     * Something new lives in this row (the Konami Code's themes): the same small spark as on its tab sits after the
     * title, grown in when the page appears, until the row is visited ([onFound]).
     */
    var newMark = false
        set(v) {
            if (field == v) return
            field = v; setWillNotDraw(false)
            if (v) { markIn = 0f; if (isAttachedToWindow) growMark() } else invalidate()
        }
    var onFound: (() -> Unit)? = null
    private var visited = false
    private var markIn = 1f
    private val markPaint = Paint()
    private val markRect = Rect()
    private fun growMark() {
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Design.MOTION_SIGN; startDelay = Design.MOTION_SIGN_DELAY; interpolator = Design.EASE_OUT
            addUpdateListener { markIn = it.animatedValue as Float; invalidate() }
            start()
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (newMark && markIn < 1f) growMark() }
    override fun dispatchDraw(canvas: android.graphics.Canvas) {
        super.dispatchDraw(canvas)
        drawSign(canvas)
        flashLook?.draw(canvas)
        if (!newMark || markIn <= 0f) return
        val layout = titleView.layout ?: return
        markRect.set(0, 0, titleView.width, titleView.height); offsetDescendantRectToMyCoords(titleView, markRect)
        val x = markRect.left + titleView.paddingLeft + layout.getLineWidth(0) + 14f * dp
        val y = markRect.top + titleView.baseline - titleView.textSize * 0.36f
        val g = (markIn / 0.5f).coerceAtMost(1f)
        PixelSpark.draw(canvas, x, y, 1.5f * dp * (0.35f + 0.65f * g), SettingsStyle.accent, g, markPaint)
        if (markIn < 1f) {
            markPaint.style = Paint.Style.STROKE; markPaint.isAntiAlias = true; markPaint.strokeWidth = Design.STROKE_SIGN * dp
            markPaint.color = SettingsStyle.accent; markPaint.alpha = (150 * (1f - markIn)).roundToInt()
            canvas.drawCircle(x, y, (4f + 12f * markIn) * dp, markPaint)
            markPaint.style = Paint.Style.FILL; markPaint.isAntiAlias = false
        }
    }
}

/** The row with its sign: `ToggleRow(…) with Sign.VIBRATION`. */
/** What the picture beside the page shows while you're on this row ([OnPicture]). Asked again after every change. */
internal infix fun <R : SettingRow> R.shows(what: () -> OnPicture): R = apply { onPicture = what }
internal infix fun <R : SettingRow> R.with(sign: Sign): R = apply { this.sign = sign }

/** Pick one of a few options. Left/Right or A to change, or tap an option. */
class ChoiceRow(
    context: Context,
    title: String,
    subtitle: String?,
    options: List<String>,
    selected: Int,
    /** A does this instead of moving to the next option (a row that both picks how and starts something). */
    private val onActivate: (() -> Unit)? = null,
    icons: List<(Canvas, Float, Float, Int) -> Unit>? = null,
    /** True when [onChange] makes its own sound. */
    private val silent: Boolean = false,
    private val onChange: (Int) -> Unit
) : SettingRow(context, title, subtitle, stacked = options.size >= 3 || SettingsStyle.isNarrow(context)) {

    private val segments = SegmentedView(context, options, selected, icons) {
        if (!silent) sounds?.key()
        onChange(it)
    }
    private val count = options.size

    init {
        setControl(segments)
        // Under its title, every picker spans the row, so all pickers line up with one edge instead of three
        // different widths (audit, 30 Oct 2026)
        if (stackedLayout) segments.layoutParams = (segments.layoutParams as LayoutParams).apply { width = LayoutParams.MATCH_PARENT }
    }

    override fun step(dir: Int): Boolean {
        choose((segments.selectedIndex + dir).coerceIn(0, count - 1))
        return true
    }

    override fun activate() { onActivate?.invoke() ?: choose((segments.selectedIndex + 1) % count) }

    private fun choose(index: Int) {
        if (index == segments.selectedIndex) return
        segments.select(index)
        if (!silent) sounds?.key()
        onChange(index)
    }
}

/**
 * Pick one of many options (too many for a segmented pill): the current one sits
 * between two arrows. Left/Right step through them, A moves to the next one.
 * The live keyboard preview shows the result, so no list is needed.
 */
class StepperRow(
    context: Context,
    private val title: String,
    subtitle: String?,
    options: List<String>,
    selected: Int,
    /** One line per option, shown as the subtitle while that option is chosen (optional). */
    private val descriptions: List<String>? = null,
    /** A line shown first instead of the chosen option's (something new to point at); stepping shows the option's again. */
    lead: String? = null,
    /** True when [onChange] makes its own sound (e.g. a sound-pack sample). */
    private val silent: Boolean = false,
    /** A on the option shown: a new line to show under the title, "" when it went somewhere, or null to step on as usual. */
    private val onPress: ((Int) -> String?)? = null,
    private val onChange: (Int) -> Unit
) : SettingRow(context, title, lead ?: descriptions?.getOrNull(selected) ?: subtitle, stacked = SettingsStyle.isNarrow(context)) {

    private val stepper: StepperView = StepperView(context, options, selected, middle = ::pressed) { describe(it); onChange(it) }
    private fun describe(index: Int) { descriptions?.getOrNull(index)?.let { setTexts(title, it) } }
    private fun pressed(): Boolean {
        val line = onPress?.invoke(stepper.selectedIndex) ?: return false
        if (line.isNotEmpty()) { setTexts(title, line); sounds?.key() }
        return true
    }

    init {
        setControl(stepper)
        // Under its title (narrow screens) it spans the row like the pickers do
        if (stackedLayout) stepper.layoutParams = (stepper.layoutParams as LayoutParams).apply { width = LayoutParams.MATCH_PARENT }
    }

    override fun step(dir: Int): Boolean {
        choose(stepper.selectedIndex + dir)
        return true
    }

    override fun activate() { if (!pressed()) choose((stepper.selectedIndex + 1) % stepper.count) }

    private fun choose(index: Int) {
        if (index !in 0 until stepper.count || index == stepper.selectedIndex) return
        stepper.select(index)
        if (!silent) sounds?.key()
        describe(index)
        onChange(index)
    }

    override fun onFocusLook(focused: Boolean) {
        stepper.focused = focused
    }
}

/** On/off switch. Left = off, Right = on, A = flip. */
class ToggleRow(
    context: Context,
    title: String,
    subtitle: String?,
    on: Boolean,
    private val onChange: (Boolean) -> Unit
) : SettingRow(context, title, subtitle) {

    private val switch = SwitchView(context, on)

    init {
        setControl(switch)
    }

    override fun step(dir: Int): Boolean {
        set(dir > 0)
        return true
    }

    override fun activate() = set(!switch.isOn)

    private fun set(on: Boolean) {
        if (on == switch.isOn) return
        switch.set(on)
        if (on) sounds?.on() else sounds?.off()
        onChange(on)
    }
}

/** A value on a scale. Left/Right to adjust, or drag. */
class SliderRow(
    context: Context,
    title: String,
    subtitle: String?,
    min: Int,
    max: Int,
    value: Int,
    private val label: (Int) -> String,
    private val silent: Boolean = false,       // true when onChange plays its own demo
    /** Shown at the slider's end instead of the value's words, when a picture says it better (letter weight). */
    private val sample: WeightSampleView? = null,
    private val onChange: (Int) -> Unit
) : SettingRow(context, title, subtitle, stacked = true) {
    // Always under its title: beside it, the slider squeezed the hint into a narrow column (audit, 30 Oct 2026)

    private val valueText = TextView(context).apply {
        fontFeatureSettings = Design.NUMBERS_TABULAR         // even-width digits: the value doesn't wobble while sliding
        textSize = Design.TYPE_ROW
        typeface = SettingsStyle.medium
        setTextColor(SettingsStyle.textPrimary)
        gravity = Gravity.END
        text = label(value)
    }
    private val slider = SliderView(context, min, max, value) { update(it) }

    init {
        val narrow = true                                    // the slider spans the row, its value at its end
        val control = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // Under its title (narrow screens) the slider spans the row and the value sits at its end,
            // instead of floating in the middle (audit, 28 Oct 2026)
            if (narrow) addView(slider, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)) else addView(slider)
            // The value sits 16 dp after the track, in a column just wide enough for its widest value,
            // so it never floats far from the slider (audit, 29 Oct 2026)
            val widest = (min..max).maxOf { valueText.paint.measureText(label(it)) }
            if (sample != null) { sample.weight = value; addView(sample, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = px(Design.SPACE_L) }) }
            else addView(valueText, LayoutParams(if (narrow) LayoutParams.WRAP_CONTENT else widest.toInt() + 1, LayoutParams.WRAP_CONTENT)
                .apply { marginStart = px(Design.SPACE_L) })
        }
        setControl(control)
        if (narrow) control.layoutParams = (control.layoutParams as LayoutParams).apply { width = LayoutParams.MATCH_PARENT }
    }

    override fun step(dir: Int): Boolean {
        val next = (slider.value + dir).coerceIn(slider.min, slider.max)
        if (next != slider.value) {
            slider.value = next
            if (!silent) sounds?.move()
            update(next)
        }
        return true
    }

    private fun update(v: Int) {
        valueText.text = label(v)
        sample?.weight = v
        onChange(v)
    }
}

/**
 * "Aa" in the keyboard's own font at a letter weight (0 to 10), drawn the way the keys draw it: the variable fonts
 * at 400 + 25 a step, the system font thickened with an outline. A picture of the result says more than "4"
 * (design bible: pictures before paragraphs; audit, 30 Oct 2026).
 */
class WeightSampleView(context: Context, private val font: () -> FontChoice) : View(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, Design.TYPE_TITLE, resources.displayMetrics)
        color = SettingsStyle.textPrimary
        textAlign = Paint.Align.RIGHT
    }
    private val fonts = HashMap<FontChoice, Typeface?>()
    var weight = 0
        set(v) { field = v; invalidate() }

    private fun base(f: FontChoice): Typeface? = fonts.getOrPut(f) {
        when (f) {
            FontChoice.HYPERLEGIBLE -> runCatching { resources.getFont(R.font.atkinson_next) }.getOrNull()
            FontChoice.INTER -> runCatching { resources.getFont(R.font.inter) }.getOrNull()
            FontChoice.SYSTEM -> null
        }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        paint.typeface = base(font()); paint.fontVariationSettings = null
        paint.fontVariationSettings = "'wght' 650"                    // room for the boldest
        val w = paint.measureText("Aa") + 2 * dp
        setMeasuredDimension((w + 1).roundToInt(), (paint.descent() - paint.ascent() + 2 * dp).roundToInt())
    }

    override fun onDraw(canvas: Canvas) {
        val f = base(font())
        paint.typeface = f ?: Typeface.DEFAULT
        paint.fontVariationSettings = null
        if (f != null) { paint.fontVariationSettings = "'wght' ${400 + weight * 25}"; paint.style = Paint.Style.FILL }
        else { paint.style = if (weight > 0) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL; paint.strokeWidth = weight * 0.1f * dp }
        canvas.drawText("Aa", width - dp, height / 2f - (paint.descent() + paint.ascent()) / 2f, paint)
    }
}

/** Colour dots. Left/Right walks through them live; a ring marks the one in focus. */
class SwatchRow(
    context: Context,
    title: String,
    subtitle: String?,
    colours: List<Int>,
    selected: Int,
    /** A first choice before the colours ("Match theme" and the theme's colour); picking it calls [onLead]. */
    lead: Pair<String, Int>? = null,
    leadSelected: Boolean = false,
    private val onLead: () -> Unit = {},
    private val onChange: (Int) -> Unit
) : SettingRow(context, title, subtitle, stacked = true) {

    private val hasLead = lead != null
    private val grid = SwatchGridView(context, colours,
        if (hasLead && leadSelected) 0 else if (selected < 0) -1 else selected + (if (hasLead) 1 else 0), lead) { pick(it) }

    /** Grid picks count the lead: 0 is the lead, colours follow. */
    private fun pick(i: Int) = if (hasLead && i == 0) onLead() else onChange(i - (if (hasLead) 1 else 0))

    init {
        setControl(grid)
    }

    /** For the checks: the Match theme pill's colour, if there is one. */
    internal val leadColourForCheck: Int? = lead?.second

    /** Clears the tick when a custom colour is chosen instead. */
    fun clearSelection() {
        grid.selectedIndex = -1
    }

    override fun step(dir: Int): Boolean {
        val current = grid.selectedIndex
        val next = if (current < 0) (if (dir > 0) 0 else grid.count - 1)
        else (current + dir).coerceIn(0, grid.count - 1)
        if (next != current) {
            grid.selectedIndex = next
            sounds?.move()
            pick(next)
        }
        return true
    }

    override fun onFocusLook(focused: Boolean) {
        grid.showCursor = focused
    }
}

/**
 * Does something when pressed. With [enabled] off the row stays, quiet, and does nothing (Reset this controller when
 * nothing has moved): it keeps its place, so the page never shifts.
 */
class ActionRow(
    context: Context,
    title: String,
    subtitle: String?,
    private val enabled: Boolean = true,
    /** It was just done, and A takes it back. */
    undo: Boolean = false,
    private val onPress: () -> Unit
) : SettingRow(context, title, subtitle) {
    init {
        if (undo) setControl(undoBadge()) else if (enabled) setControl(ChevronView(context)) else quietTitle()
    }

    override val interactive get() = enabled

    override fun activate() {
        if (!enabled) return
        sounds?.confirm()
        onPress()
    }
}

/**
 * A setting that waits for another one (1.4: nothing is hidden because of a setting). It stays in its place, quiet
 * (the name in the hint's grey, no control) with one line saying how to unlock it, and it still takes the focus.
 * A goes to the setting that unlocks it ([onUnlock]); null when nothing can (the screen is too narrow).
 * [hint] is what the row does once unlocked: Find still matches it.
 */
class LockedRow(
    context: Context,
    title: String,
    note: String,
    hint: String,
    private val onUnlock: (() -> Unit)?
) : SettingRow(context, title, note) {
    init { quietTitle(); findText = hint }

    override val interactive get() = onUnlock != null

    override fun activate() {
        val go = onUnlock ?: return
        sounds?.confirm()
        go()
    }
}

/**
 * Pick any colour: a rainbow track, Left/Right steps 10° around the colour wheel.
 * The thumb shows the colour itself.
 */
/**
 * One of the custom colour's sliders (colour, strength, brightness). Its track shows the colours it
 * really makes with the other two as they are now, and its knob is filled with the colour you'll get.
 * Left and right move it a step; held, the row repeats like every other.
 */
class ColourSliderRow(
    context: Context,
    title: String,
    subtitle: String?,
    initial: Int,
    private val max: Int,
    private val stepBy: Int,
    active: Boolean,
    colourAt: (Int) -> Int,
    private val onChange: (Int) -> Unit
) : SettingRow(context, title, subtitle, stacked = true) {

    val slider = ColourSliderView(context, initial, max, active, colourAt) { onChange(it) }

    init {
        // Under its title and across the row, like every slider (audit, 30 Oct 2026)
        setControl(slider)
        slider.layoutParams = (slider.layoutParams as LayoutParams).apply { width = LayoutParams.MATCH_PARENT }
    }

    fun setActive(active: Boolean) {
        slider.active = active
    }

    override fun step(dir: Int): Boolean {
        val v = (slider.value + dir * stepBy).let { if (max == 359) (it + 360) % 360 else it.coerceIn(0, max) }
        if (v == slider.value && slider.active) return true
        slider.value = v
        slider.active = true
        sounds?.move()
        onChange(v)
        return true
    }
}

/** Read-only row with a value on the right. */
/** Long values (credits, licences) sit under the title, so neither gets squeezed (audit, 28 Oct 2026). */
/** A fact: a short value sits at the end of the row; a long one is the row's hint, so it reads like every other hint. */
class InfoRow(context: Context, title: String, value: String) : SettingRow(context, title, value.takeIf { it.length > 28 }) {
    override val interactive get() = false

    init {
        if (value.length <= 28) setControl(TextView(context).apply {
            text = value
            textSize = Design.TYPE_ROW
            setTextColor(SettingsStyle.textSecondary)
        })
    }
}

/** One line of the button guide: what it does, and the buttons that do it. */
private const val PICKER_MIN_DP = 192f

/** The chevron at the end of a row that opens something: the same drawn chevron as the option pickers. */
/** A door's end: what is set behind it, then the chevron. */
class DoorValueView(context: Context, val value: String?) : LinearLayout(context) {
    var valueShown: Boolean
        get() = value != null && getChildAt(0).visibility == View.VISIBLE
        set(v) { val to = if (v) View.VISIBLE else View.GONE; if (value != null && getChildAt(0).visibility != to) getChildAt(0).visibility = to }
    init {
        gravity = Gravity.CENTER_VERTICAL
        if (value != null) addView(TextView(context).apply {
            text = value; textSize = Design.TYPE_CAPTION; setTextColor(SettingsStyle.textSecondary); maxLines = 2; gravity = Gravity.END
            // beside the name; where it doesn't fit, the row says it in the hint's place (SettingRow.sayValue)
            maxWidth = (190f * resources.displayMetrics.density).toInt()
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = (Design.SPACE_S * resources.displayMetrics.density).toInt() })
        addView(ChevronView(context))
    }
}

class ChevronView(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = Design.STROKE_ICON * dp
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = SettingsStyle.textSecondary
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((24 * dp).toInt(), (24 * dp).toInt())
    override fun onDraw(canvas: Canvas) {
        Icons.chevron(canvas, width / 2f, height / 2f, Design.ICON_CHEVRON * dp, paint)
    }
}

/** One combination (ButtonCombos.kt): its name and its buttons; [line] where there's no picture beside it to show the example. */
class ComboRow(context: Context, val combo: ButtonCombo, line: String?) : SettingRow(context, combo.title, line, stacked = SettingsStyle.isNarrow(context)) {
    override val interactive get() = false
    override var onPicture: (() -> OnPicture)? = { OnPicture.hint(combo.buttons) }
    init { minimumHeight = px(56f); setControl(BadgeLineView(context, HintText.parse(combo.buttons), buttonStyle, Design.TYPE_CAPTION, SettingsStyle.textSecondary, badgeScale = Design.BADGE_ROW)) }
}

class GuideRow(
    context: Context,
    val title: String,
    /** The buttons, as hint text ("{R2} + {X}"): the Button guide's picture lights them up. */
    val buttons: String
) : SettingRow(context, title, null) {
    override val interactive get() = false
    override var onPicture: (() -> OnPicture)? = { OnPicture.hint(buttons) }

    init {
        minimumHeight = px(56f)       // a hint list is denser than a settings row (64), still on the grid
        // "Delete · hold to speed up": the action stands out, the detail after the dot is quieter
        qualifyTitle()
        setControl(BadgeLineView(context, HintText.parse(buttons), buttonStyle, Design.TYPE_CAPTION, SettingsStyle.textSecondary, badgeScale = Design.BADGE_ROW))
    }
}

// =========================================================================
// CONTROLS (drawn by hand so they look the same everywhere)
// =========================================================================

/** Pill-shaped option picker with a sliding accent indicator. */
class SegmentedView(
    context: Context,
    private val options: List<String>,
    initial: Int,
    /** A small picture before each label (Typing button: which button it means), drawn in the label's colour. */
    private val icons: List<(Canvas, Float, Float, Int) -> Unit>? = null,
    private val onTap: (Int) -> Unit
) : View(context) {

    private val dp = resources.displayMetrics.density
    var selectedIndex = initial
        private set
    private var indicator = initial.toFloat()
    private var anim: ValueAnimator? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, Design.TYPE_CAPTION, resources.displayMetrics)
        typeface = SettingsStyle.medium
    }
    private val pad = 4f * dp
    private val baseTextSize = text.textSize
    /** Room each option would like: its longest label plus comfortable padding. */
    private val iconRoom get() = if (icons == null) 0f else (ICON_DP + ICON_GAP_DP) * dp
    private val naturalSegment: Float get() = options.maxOf { text.measureText(it) } + 32f * dp + iconRoom
    /** Where each option starts and ends: equal shares, or by the length of their words when the longest needs more than its share. */
    private val edges = FloatArray(options.size + 1)
    /** False when a label is still wider than its own part (checked on every screen size by SettingsTextFitTest). */
    internal val optionsForCheck get() = options
    internal val fits: Boolean get() = options.indices.all { text.measureText(options[it]) + iconRoom <= edges[it + 1] - edges[it] }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        // Measured at full size, then the size that fitted comes back: Android may measure again without a new width, and nothing would shrink it again
        val fitted = text.textSize; text.textSize = baseTextSize
        val natural = (naturalSegment * options.size + 2 * pad).roundToInt()
        text.textSize = fitted
        // On a narrow screen, shrink to the space there is instead of running off the edge
        setMeasuredDimension(resolveSize(natural, widthSpec), (40f * dp).roundToInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // If the labels no longer fit, make the text a little smaller (never below 80 %)
        text.textSize = baseTextSize
        val all = w - 2 * pad; val gap = 12f * dp + iconRoom
        val widest = options.maxOf { text.measureText(it) }
        val room = all / options.size - gap
        val shrink = if (widest > 0f) room / widest else 1f
        if (shrink < 1f) text.textSize = baseTextSize * maxOf(0.8f, shrink)
        edges[0] = pad
        val byWords = shrink < 0.8f
        if (byWords) {          // the largest text on a small phone: as small as it needs, which is still bigger than normal text
            val words = options.sumOf { text.measureText(it).toDouble() }.toFloat()
            text.textSize *= minOf(1f, (all - gap * options.size) / words)
        }
        val spare = (all - options.sumOf { (text.measureText(it) + gap).toDouble() }.toFloat()) / options.size
        options.forEachIndexed { i, label -> edges[i + 1] = edges[i] + if (byWords) text.measureText(label) + gap + spare else all / options.size }
    }

    private fun middle(i: Int) = (edges[i] + edges[i + 1]) / 2f
    /** Edge [i] for a selection that may be between two options. */
    private fun edgeAt(at: Float, end: Int): Float {
        val i = at.toInt().coerceIn(0, options.lastIndex); val j = (i + 1).coerceAtMost(options.lastIndex)
        return edges[i + end] + (edges[j + end] - edges[i + end]) * (at - i)
    }

    fun select(index: Int) {
        if (index == selectedIndex) return
        selectedIndex = index
        anim?.cancel()
        anim = ValueAnimator.ofFloat(indicator, index.toFloat()).apply {
            duration = Design.MOTION_CONTROL
            interpolator = Design.EASE_STANDARD          // moving across: eases in and out
            addUpdateListener {
                indicator = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val r = h / 2f
        fill.color = SettingsStyle.track
        canvas.drawRoundRect(0f, 0f, width.toFloat(), h, r, r, fill)

        fill.color = SettingsStyle.accent
        canvas.drawRoundRect(edgeAt(indicator, 0), pad, edgeAt(indicator, 1), h - pad, r - pad, r - pad, fill)

        val baseline = h / 2f - (text.descent() + text.ascent()) / 2f
        options.forEachIndexed { i, label ->
            val onIndicator = 1f - min(1f, abs(indicator - i))
            text.color = SettingsStyle.blend(SettingsStyle.textPrimary, SettingsStyle.onAccent, onIndicator)
            val icon = icons?.getOrNull(i)
            if (icon == null) canvas.drawText(label, middle(i), baseline, text)
            else {
                // the picture and the word as one centred group
                val group = ICON_DP * dp + ICON_GAP_DP * dp + text.measureText(label)
                val x0 = middle(i) - group / 2f
                icon(canvas, x0 + ICON_DP * dp / 2f, h / 2f, text.color)
                canvas.drawText(label, x0 + ICON_DP * dp + ICON_GAP_DP * dp + text.measureText(label) / 2f, baseline, text)
            }
        }
    }

    companion object {
        const val ICON_DP = 16f
        const val ICON_GAP_DP = 7f
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val index = options.indices.firstOrNull { e.x < edges[it + 1] } ?: options.lastIndex
            if (index != selectedIndex) {
                select(index)
                onTap(index)
            }
        }
        return true
    }
}

/** On/off switch with a sliding knob. */
class SwitchView(context: Context, initial: Boolean) : View(context) {
    private val dp = resources.displayMetrics.density
    var isOn = initial
        private set
    private var position = if (initial) 1f else 0f
    private var anim: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        setMeasuredDimension((50f * dp).roundToInt(), (30f * dp).roundToInt())
    }

    fun set(on: Boolean) {
        isOn = on
        anim?.cancel()
        anim = ValueAnimator.ofFloat(position, if (on) 1f else 0f).apply {
            duration = Design.MOTION_CONTROL
            interpolator = Design.EASE_STANDARD          // the thumb moves across: eases in and out
            addUpdateListener {
                position = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val r = h / 2f
        paint.color = SettingsStyle.blend(Design.SWITCH_OFF_TRACK, SettingsStyle.accent, position)
        canvas.drawRoundRect(0f, 0f, width.toFloat(), h, r, r, paint)
        val knobR = r - 4f * dp
        val x = r + (width - 2 * r) * position
        paint.color = SettingsStyle.blend(Design.SWITCH_OFF_KNOB, SettingsStyle.onAccent, position)
        canvas.drawCircle(x, r, knobR, paint)
    }
}

/** Slider: accent fill on a dark track, draggable by touch. */
class SliderView(
    context: Context,
    val min: Int,
    val max: Int,
    initial: Int,
    private val onDrag: (Int) -> Unit
) : View(context) {

    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbR = 10f * dp

    var value = initial.coerceIn(min, max)
        set(v) {
            field = v.coerceIn(min, max)
            invalidate()
        }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        setMeasuredDimension(resolveSize((200f * dp).roundToInt(), widthSpec), (32f * dp).roundToInt())
    }

    private fun xFor(v: Int): Float {
        val span = width - 2 * thumbR
        return thumbR + span * (v - min) / (max - min).coerceAtLeast(1)
    }

    override fun onDraw(canvas: Canvas) {
        val cy = height / 2f
        val t = 2f * dp
        paint.color = SettingsStyle.track
        canvas.drawRoundRect(thumbR, cy - t, width - thumbR, cy + t, t, t, paint)
        val x = xFor(value)
        paint.color = SettingsStyle.accent
        canvas.drawRoundRect(thumbR, cy - t, x, cy + t, t, t, paint)
        canvas.drawCircle(x, cy, thumbR, paint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val span = (width - 2 * thumbR).coerceAtLeast(1f)
                val fraction = ((e.x - thumbR) / span).coerceIn(0f, 1f)
                val v = (min + fraction * (max - min)).roundToInt()
                if (v != value) {
                    value = v
                    onDrag(v)
                }
            }
        }
        return true
    }
}

/**
 * "‹  Norsk  ›" in a pill, sized for the longest option so it never jumps.
 * An arrow fades out at either end of the list, so you can see there's no more.
 */
class StepperView(
    context: Context,
    private val options: List<String>,
    initial: Int,
    /** A tap between the arrows: true when it did something of its own, false to step on. */
    private val middle: () -> Boolean = { false },
    private val onTap: (Int) -> Unit
) : View(context) {

    private val dp = resources.displayMetrics.density
    val count get() = options.size
    var selectedIndex = initial.coerceIn(0, options.lastIndex)
        private set
    var focused = false
        set(v) {
            field = v
            invalidate()
        }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Design.STROKE_ICON * dp
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        fontFeatureSettings = Design.NUMBERS_TABULAR     // even-width digits: the value doesn't wobble as it changes
        textAlign = Paint.Align.CENTER
        textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, Design.TYPE_CAPTION, resources.displayMetrics)
        typeface = SettingsStyle.medium
        color = SettingsStyle.textPrimary
    }
    private val arrowZone = 36f * dp
    private var slide = 0f            // -1..1 while the new label slides in
    private var anim: ValueAnimator? = null

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        // Every option picker is at least the same width, so pickers line up down a page
        val natural = maxOf(options.maxOf { text.measureText(it) } + 2 * arrowZone + 16f * dp, PICKER_MIN_DP * dp).roundToInt()
        setMeasuredDimension(resolveSize(natural, widthSpec), (40f * dp).roundToInt())
    }

    fun select(index: Int) {
        val dir = if (index > selectedIndex) 1f else -1f
        selectedIndex = index
        anim?.cancel()
        anim = ValueAnimator.ofFloat(dir, 0f).apply {
            duration = Design.MOTION_CONTROL
            interpolator = Design.EASE_STANDARD          // the value slides across: eases in and out
            addUpdateListener {
                slide = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h / 2f
        fill.color = SettingsStyle.track
        canvas.drawRoundRect(0f, 0f, w, h, r, r, fill)

        // Label: slides a little and fades in from the side you moved towards
        val shift = slide * 8f * dp
        text.alpha = ((1f - abs(slide)) * 255).roundToInt()
        val baseline = h / 2f - (text.descent() + text.ascent()) / 2f
        canvas.drawText(options[selectedIndex], w / 2f + shift, baseline, text)
        text.alpha = 255

        // Arrows: bright when focused, dim otherwise, gone at the ends of the list
        val bright = if (focused) SettingsStyle.accent else SettingsStyle.textSecondary
        fun chevron(cx: Float, left: Boolean, visible: Boolean) {
            arrow.color = if (visible) bright else Contrast.withAlpha(SettingsStyle.textSecondary, Design.ALPHA_TINT_SOFT)
            Icons.chevron(canvas, cx, r, Design.ICON_CHEVRON * dp, arrow, left)
        }
        chevron(arrowZone / 2f + 4f * dp, left = true, visible = selectedIndex > 0)
        chevron(w - arrowZone / 2f - 4f * dp, left = false, visible = selectedIndex < options.lastIndex)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val next = when {
                e.x < arrowZone -> selectedIndex - 1
                e.x > width - arrowZone -> selectedIndex + 1
                else -> if (middle()) return true else (selectedIndex + 1) % options.size
            }
            if (next in options.indices && next != selectedIndex) {
                select(next)
                onTap(next)
            }
        }
        return true
    }
}

/** Colour dots in rows of eight (fewer on narrow screens). */
class SwatchGridView(
    context: Context,
    private val colours: List<Int>,
    initial: Int,
    /** An optional first choice before the colours: a pill with its words and a dot of its colour ("Match theme"). */
    private val lead: Pair<String, Int>? = null,
    private val onTap: (Int) -> Unit
) : View(context) {

    private val dp = resources.displayMetrics.density
    private val cell = 40f * dp
    private var columns = MAX_COLUMNS
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = Design.TYPE_CAPTION * resources.displayMetrics.scaledDensity; typeface = SettingsStyle.medium }
    /** How many cells the lead pill takes: its words, its dot and the padding, rounded up to whole cells. */
    private val leadCells: Int get() = lead?.let { ((text.measureText(it.first) + 44f * dp) / cell).toInt() + 1 } ?: 0
    /** Everything you can pick: the lead (if any) first, then the colours. Indices count the lead too. */
    val count: Int get() = colours.size + (if (lead != null) 1 else 0)

    var selectedIndex = initial.coerceIn(-1, count - 1)       // -1 = none chosen
        set(v) {
            field = v
            invalidate()
        }

    var showCursor = false
        set(v) {
            field = v
            invalidate()
        }

    /** The grid slot where pick [i] starts: the lead takes the first [leadCells] slots of the first row. */
    private fun slot(i: Int) = if (lead == null) i else if (i == 0) 0 else leadCells + i - 1
    private val slots get() = colours.size + leadCells
    private val rows get() = (slots + columns - 1) / columns

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val room = if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE
        else MeasureSpec.getSize(widthSpec)
        columns = (room / cell).toInt().coerceIn(maxOf(1, leadCells), MAX_COLUMNS + leadCells)
        setMeasuredDimension((cell * minOf(columns, slots)).roundToInt(), (cell * rows).roundToInt())
    }

    private companion object {
        const val MAX_COLUMNS = 8
    }

    override fun onDraw(canvas: Canvas) {
        val r = 12f * dp
        lead?.let { (words, colour) ->
            // The pill: a soft plate, a dot of the theme's colour (ticked when chosen), its words
            val w = leadCells * cell - 8f * dp; val top = cell / 2f - 16f * dp
            paint.style = Paint.Style.FILL; paint.color = SettingsStyle.track
            canvas.drawRoundRect(4f * dp, top, 4f * dp + w, top + 32f * dp, 16f * dp, 16f * dp, paint)
            val cx = 4f * dp + 16f * dp; val cy = cell / 2f
            paint.color = colour; canvas.drawCircle(cx, cy, 10f * dp, paint)
            if (selectedIndex == 0) {
                paint.style = Paint.Style.STROKE
                Icons.line(paint, dp * Design.ICON_CHECK_WEIGHT, Contrast.inkFor(colour))
                Icons.check(canvas, cx, cy, 10f * dp, paint)
            }
            text.color = SettingsStyle.textPrimary
            canvas.drawText(words, cx + 16f * dp, cy - (text.descent() + text.ascent()) / 2f, text)
            if (selectedIndex == 0 && showCursor) {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = Design.STROKE_FOCUS * dp; paint.color = Color.WHITE
                canvas.drawRoundRect(4f * dp - 3f * dp, top - 3f * dp, 4f * dp + w + 3f * dp, top + 35f * dp, 19f * dp, 19f * dp, paint)
            }
        }
        val first = if (lead != null) 1 else 0
        colours.forEachIndexed { c, colour ->
            val i = c + first
            val at = slot(i)
            val cx = cell * (at % columns) + cell / 2f
            val cy = cell * (at / columns) + cell / 2f
            paint.style = Paint.Style.FILL
            paint.color = colour
            canvas.drawCircle(cx, cy, r, paint)
            if (i == selectedIndex) {
                paint.style = Paint.Style.STROKE
                Icons.line(paint, dp * Design.ICON_CHECK_WEIGHT, Contrast.inkFor(colour))
                Icons.check(canvas, cx, cy, r, paint)
                if (showCursor) {
                    paint.strokeWidth = Design.STROKE_FOCUS * dp
                    paint.color = Color.WHITE
                    canvas.drawCircle(cx, cy, r + 4f * dp, paint)   // a colour dot's focus ring is neutral (white): an accent ring would vanish on the accent swatch
                }
            }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val at = (e.y / cell).toInt() * columns + (e.x / cell).toInt()
            val index = (0 until count).firstOrNull { i -> val st = slot(i); at in st until st + (if (lead != null && i == 0) leadCells else 1) } ?: -1
            if (index >= 0 && index != selectedIndex) {
                selectedIndex = index
                SettingRow.sounds?.move()
                onTap(index)
            }
        }
        return true
    }
}

/**
 * Draws a line of controller badges and words, e.g. "Hold [RT] and press [X]". With [wrap], a line too wide for its
 * room breaks between words (never inside a badge) onto more lines, spaced like a normal two-line hint.
 */
class BadgeLineView(
    context: Context,
    private val parts: List<HintPart>,
    style: ButtonStyle,
    textSizeSp: Float,
    colour: Int,
    badgeScale: Float,
    gapBadgeToBadge: Float = Design.BADGE_GAP,
    gapBadgeToText: Float = Design.BADGE_TEXT_GAP,
    private val wrap: Boolean = false
) : View(context) {

    private val painter = BadgePainter(resources.displayMetrics.density).apply {
        this.style = style
        scale = badgeScale
        this.gapBadgeToBadge = gapBadgeToBadge
        this.gapBadgeToText = gapBadgeToText
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = SettingsStyle.regular
        textAlign = Paint.Align.LEFT
        textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, textSizeSp, resources.displayMetrics)
        color = colour
    }
    private val dp = resources.displayMetrics.density
    private var lines: List<List<HintPart>> = listOf(parts)
    private val rowHeight get() = maxOf(painter.lineHeight(parts), text.descent() - text.ascent())
    private val rowStep get() = rowHeight * Design.LINE_CAPTION

    /** How many lines it was drawn on (for checks). */
    val lineCount get() = lines.size
    /** What it draws (for checks): the words and the buttons, as parsed when it was built. */
    internal val partsForCheck get() = parts
    /**
     * False if a line doesn't fit the room it got. A line is drawn 1 dp in and needs 1 dp after it, so it needs its own
     * width plus 2 dp: with just its width (rounded down) the badges' right edges were cut off in the tour on the Odin
     * (30 Oct 2026). For checks; BadgeInkTest checks the drawn pixels themselves.
     */
    val fits get() = lines.all { painter.measureLine(it, text) + 2 * dp <= width + 0.5f }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val full = painter.measureLine(parts, text) + 2 * dp
        val room = MeasureSpec.getSize(widthSpec)
        lines = if (wrap && MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED && full > room) breakLines(room - 2 * dp) else listOf(parts)
        val widest = lines.maxOf { painter.measureLine(it, text) } + 2 * dp      // see naturalWidth
        // Honour a fixed width from the layout (the tour lines badges up in a column), otherwise wrap
        setMeasuredDimension(
            resolveSize(kotlin.math.ceil(widest).toInt(), widthSpec),
            resolveSize((rowHeight + rowStep * (lines.size - 1) + 4 * dp).roundToInt(), heightSpec)
        )
    }

    /** Fills each line with as many words and badges as fit; words of one text part are split, badges never. */
    private fun breakLines(max: Float): List<List<HintPart>> {
        val tokens = parts.flatMap { p -> if (p is HintPart.Text) p.text.split(" ").filter { it.isNotEmpty() }.map { HintPart.Text(it) } else listOf(p) }
        fun join(line: List<HintPart>): List<HintPart> {
            val out = mutableListOf<HintPart>()
            line.forEach { t -> val last = out.lastOrNull()
                if (t is HintPart.Text && last is HintPart.Text) out[out.lastIndex] = HintPart.Text(last.text + " " + t.text) else out += t }
            return out
        }
        val result = mutableListOf<List<HintPart>>(); var line = mutableListOf<HintPart>()
        for (t in tokens) {
            if (line.isNotEmpty() && painter.measureLine(join(line + t), text) > max) { result += join(line); line = mutableListOf() }
            line += t
        }
        if (line.isNotEmpty()) result += join(line)
        return result
    }

    /**
     * The width this line needs on one line, margins included: the one rule for anyone sizing a badge line by hand
     * (the tour lines its badges up in a column). Measuring the badges alone and rounding cut their right edges off.
     */
    fun naturalWidth(): Int = kotlin.math.ceil(painter.measureLine(parts, text) + 2 * dp).toInt()

    /** In a column wider than this line, sit at its end (next to the words that follow), not at its start. */
    var alignEnd = false
    /** Every line centred (a caption under a picture), wrapped lines too. */
    var alignCentre = false

    override fun onDraw(canvas: Canvas) {
        fun x(line: List<HintPart>) = when {
            alignCentre -> (width - painter.measureLine(line, text)) / 2f
            alignEnd -> width - dp - painter.measureLine(line, text)
            else -> dp                                           // the 1 dp margin each side the width includes
        }
        if (lines.size == 1) { painter.drawLine(canvas, parts, x(parts), height / 2f, text); return }
        lines.forEachIndexed { i, line -> painter.drawLine(canvas, line, x(line), 2 * dp + rowHeight / 2 + i * rowStep, text) }
    }
}

/** Rainbow slider for a custom colour. The thumb is filled with the chosen colour. */
class ColourSliderView(
    context: Context,
    initial: Int,
    private val max: Int,
    initialActive: Boolean,
    /** The colour this slider makes at a value (with the other sliders as they are). */
    var colourAt: (Int) -> Int,
    private val onDrag: (Int) -> Unit
) : View(context) {

    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val thumbR = 12f * dp
    private val trackH = 6f * dp

    var value = initial.coerceIn(0, max)
        set(v) { field = v; invalidate() }

    /** Dimmed while a preset colour is chosen. */
    var active = initialActive
        set(v) { field = v; invalidate() }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        setMeasuredDimension(resolveSize((272f * dp).roundToInt(), widthSpec), (32f * dp).roundToInt())
    }

    override fun onDraw(canvas: Canvas) {
        val cy = height / 2f
        val left = thumbR
        val right = width - thumbR
        // Thirteen stops: smooth enough for the colour wheel, and every stop a colour you can really pick
        val stops = IntArray(13) { colourAt((max * it / 12f).roundToInt()) }
        paint.shader = android.graphics.LinearGradient(left, 0f, right, 0f, stops, null, android.graphics.Shader.TileMode.CLAMP)
        paint.alpha = if (active) 255 else 110
        canvas.drawRoundRect(left, cy - trackH / 2, right, cy + trackH / 2, trackH / 2, trackH / 2, paint)
        paint.shader = null
        paint.alpha = 255

        val x = left + (right - left) * value / max.toFloat()
        paint.color = colourAt(value)
        canvas.drawCircle(x, cy, thumbR, paint)
        ring.color = if (active) Color.WHITE else Contrast.withAlpha(Color.WHITE, Design.ALPHA_INACTIVE)
        ring.strokeWidth = Design.STROKE_FOCUS * dp
        canvas.drawCircle(x, cy, thumbR, ring)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val span = (width - 2 * thumbR).coerceAtLeast(1f)
                val v = (((e.x - thumbR) / span).coerceIn(0f, 1f) * max).roundToInt()
                if (v != value || !active) {
                    value = v
                    active = true
                    onDrag(v)
                }
            }
        }
        return true
    }
}

// =========================================================================
// SET-UP CARD AND UNDO ROW
// =========================================================================

/**
 * Shown at the top of Settings until Inlay is ready: two steps with ticks and one
 * accent button for whatever comes next. It disappears once both are done.
 */
class SetupRow(
    context: Context,
    enabled: Boolean,
    private val onAct: () -> Unit
) : SettingRow(context, "Set up Inlay", "Two quick steps to type with your controller anywhere", stacked = true) {

    init {
        val body = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(step(1, "Turn on Inlay",
                if (enabled) "Done" else "Switch Inlay on in the list that opens",
                done = enabled, current = !enabled), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(step(2, "Make it your keyboard", "Pick Inlay in the list that opens",
                done = false, current = enabled), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                .apply { topMargin = px(Design.SPACE_M) })
            addView(AccentButton(context).apply {
                text = if (enabled) "Choose Inlay" else "Turn on Inlay"
                textSize = Design.TYPE_ROW
                typeface = SettingsStyle.medium
                gravity = Gravity.CENTER
                setPadding(px(Design.SPACE_XL), px(Design.SPACE_M), px(Design.SPACE_XL), px(Design.SPACE_M))
            }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
                .apply { topMargin = px(Design.SPACE_L) })
        }
        setControl(body)
        // The steps use the card's full width (wrapping to the button's width cut their text off, audit 28 Oct 2026)
        body.layoutParams = (body.layoutParams as LayoutParams).apply { width = LayoutParams.MATCH_PARENT }
    }

    private fun step(n: Int, title: String, subtitle: String, done: Boolean, current: Boolean): View =
        LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // A finished step steps back with a grey title and its tick, never by fading (faded words fall under 4.5:1)
            addView(StepDot(context, n, done, current), LayoutParams(px(28f), px(28f)))
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(TextView(context).apply {
                    text = title
                    textSize = Design.TYPE_ROW
                    typeface = SettingsStyle.medium
                    setTextColor(if (done) SettingsStyle.textSecondary else SettingsStyle.textPrimary)
                })
                addView(TextView(context).apply {
                    text = subtitle
                    textSize = Design.TYPE_CAPTION
                    setTextColor(SettingsStyle.textSecondary)
                })
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(Design.SPACE_M) })
        }

    override fun activate() {
        sounds?.confirm()
        onAct()
    }
}

/** A step marker: a tick when done, the number in an accent ring when it's next, grey after that. */
class StepDot(context: Context, private val n: Int, private val done: Boolean, private val current: Boolean) : View(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, Design.TYPE_CAPTION, resources.displayMetrics)
        typeface = SettingsStyle.medium
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) / 2f - dp
        if (done) {
            paint.style = Paint.Style.FILL
            paint.color = SettingsStyle.accent
            canvas.drawCircle(cx, cy, r, paint)
            Icons.line(paint, dp * Design.ICON_CHECK_WEIGHT, SettingsStyle.onAccent)
            Icons.check(canvas, cx, cy, r, paint)
        } else {
            val colour = if (current) SettingsStyle.accent else SettingsStyle.textSecondary
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = Design.STROKE_ICON * dp
            paint.color = colour
            canvas.drawCircle(cx, cy, r, paint)
            text.color = colour
            canvas.drawText(n.toString(), cx, cy - (text.descent() + text.ascent()) / 2f, text)
        }
    }
}

/**
 * An action that can be taken back: after pressing, the row itself says what happened
 * and offers Undo (no pop-up, no "Are you sure?"). [onDo] does the action and returns
 * how to undo it, or null if there was nothing to do.
 */
class UndoActionRow(
    context: Context,
    private val title: String,
    private val subtitle: String,
    private val doneTitle: String,
    private val doneSubtitle: String,
    private val onDo: () -> (() -> Unit)?
) : SettingRow(context, title, subtitle) {

    private var undo: (() -> Unit)? = null

    init {
        showReady()
    }

    private fun showReady() {
        setTexts(title, subtitle)
        setControl(ChevronView(context))
    }

    private fun showDone() {
        setTexts(doneTitle, doneSubtitle)
        setControl(BadgeLineView(context,
            listOf(HintPart.Badge(ControllerButton.A), HintPart.Text("Undo")),
            buttonStyle, Design.TYPE_ROW, SettingsStyle.accent, badgeScale = Design.BADGE_INLINE))
    }

    override fun activate() {
        val pending = undo
        if (pending != null) {
            pending()
            undo = null
            sounds?.off()
            showReady()
        } else {
            undo = onDo()
            if (undo == null) {
                setTexts(title, "Nothing to clear right now")    // say so, rather than doing nothing silently
                sounds?.off()
                return
            }
            sounds?.confirm()
            showDone()
        }
    }
}

/**
 * A mode switch you can take back at once (Lean keys): turning it on does it straight away, and the row itself says so
 * ("Lean keys on") with A to undo. No pop-up and no "Are you sure?": the smallest part Settings already has for this,
 * the note an [UndoActionRow] shows after it acts (its title, its line and the A Undo badge), in a switch row.
 */
class ModeSwitchRow(
    context: Context,
    private val title: String,
    private val subtitle: String,
    on: Boolean,
    private val onNote: String,
    private val onNoteLine: String,
    private val onChange: (Boolean) -> Unit
) : SettingRow(context, title, subtitle) {

    private val switch = SwitchView(context, on)
    private var noting = false

    init { setControl(switch) }

    /** For the checks and pictures: the note is showing. */
    val noteShowing get() = noting
    val isOn get() = switch.isOn

    private fun showNote() {
        noting = true
        setTexts(onNote, onNoteLine)
        setControl(undoBadge())
    }

    private fun showSwitch() {
        noting = false
        setTexts(title, subtitle)
        setControl(switch)
    }

    private fun turn(on: Boolean) {
        if (on == switch.isOn && !noting) return
        switch.set(on)
        if (on) { sounds?.on(); showNote() } else { sounds?.off(); showSwitch() }
        onChange(on)
    }

    /** Left and right are On and Off; Right on the note keeps it on, Left takes it back. */
    override fun step(dir: Int): Boolean {
        if (noting && dir > 0) return true
        turn(dir > 0)
        return true
    }

    /** A turns it on; while the note shows, A is Undo. */
    override fun activate() = turn(!switch.isOn)
}

/** A pill button filled with the current accent; follows colour changes live. */
class AccentButton(context: Context) : TextView(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        fill.color = SettingsStyle.accent
        val h = height.toFloat()
        canvas.drawRoundRect(0f, 0f, width.toFloat(), h, h / 2f, h / 2f, fill)
        if (currentTextColor != SettingsStyle.onAccent) setTextColor(SettingsStyle.onAccent)
        super.onDraw(canvas)
    }
}

/**
 * Four face buttons as a small diamond, one of them filled: "this one". The Typing button choice draws the bottom
 * or the right one, so the choice reads without knowing the words (or the letters, which differ by controller).
 */
object FaceDiamond {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    /** [which]: the position filled, ControllerButton.A bottom, B right, X left, Y top. */
    fun draw(canvas: Canvas, cx: Float, cy: Float, dp: Float, which: ControllerButton, colour: Int) {
        val gap = 5.2f * dp; val r = 2.6f * dp
        for ((b, x, y) in listOf(Triple(ControllerButton.Y, 0f, -1f), Triple(ControllerButton.B, 1f, 0f),
                Triple(ControllerButton.A, 0f, 1f), Triple(ControllerButton.X, -1f, 0f))) {
            paint.color = colour
            if (b == which) { paint.style = Paint.Style.FILL; canvas.drawCircle(cx + x * gap, cy + y * gap, r + 0.6f * dp, paint) }
            else { paint.style = Paint.Style.STROKE; paint.strokeWidth = Design.STROKE_ICON * dp * 0.6f; canvas.drawCircle(cx + x * gap, cy + y * gap, r, paint) }
        }
    }
}
