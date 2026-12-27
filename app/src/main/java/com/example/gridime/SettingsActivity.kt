package com.example.gridime

import android.animation.ValueAnimator
import android.graphics.Rect
import android.app.Activity
import android.media.AudioManager
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.core.view.doOnPreDraw
import kotlin.math.roundToInt

/**
 * The Settings app, built for a controller:
 *  - LB / RB switch between the section tabs at the top
 *  - Up / Down moves between settings, Left / Right changes one, A acts
 *  - Y shows or hides the live keyboard preview
 *  - B closes
 * The bar at the bottom always shows these, in your chosen button style.
 */
class SettingsActivity : Activity() {
    /** Back up and restore (1.3): Android's file picker hands back where to write, or what to read. */
    @Deprecated("Activity results, the plain way: SettingsActivity is a plain Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            REQUEST_BACKUP -> Toast.makeText(this, if (Backup.write(this, uri)) "Backed up" else "Couldn't save the backup there", Toast.LENGTH_SHORT).show()
            REQUEST_RESTORE -> when (Backup.read(this, uri)) {
                Backup.Result.RESTORED -> { Toast.makeText(this, "Restored", Toast.LENGTH_SHORT).show(); recreate() }
                Backup.Result.NOT_A_BACKUP -> Toast.makeText(this, "That file isn't an Inlay backup", Toast.LENGTH_LONG).show()
                Backup.Result.UNREADABLE -> Toast.makeText(this, "Couldn't read that file", Toast.LENGTH_LONG).show()
            }
        }
    }


    private lateinit var settings: KeyboardSettings
    private lateinit var feedback: Feedback
    private lateinit var tabs: TabBar
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private lateinit var preview: KeyGridView
    /** What the picked device can press (see [Controls]): rows, hints and the guide follow it. */
    private val controls get() = Controls.of(this, settings)
    private lateinit var sheet: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var bottomFade: View
    private lateinit var dock: FrameLayout
    private lateinit var findPanel: FindPanel
    private lateinit var controlBar: ControlBar
    // NEW: the Button guide's device picture. Beside the page on wide screens, above it on narrow ones.
    private lateinit var guidePicture: DevicePictureView
    // Try your buttons, full screen: a second picture drawn at full size (never the small one stretched)
    private lateinit var fullOverlay: FrameLayout
    private lateinit var fullBackdrop: View
    private lateinit var fullPicture: DevicePictureView
    /** The picture and its caption as one group, centred on the screen (the caption never sits on the picture). */
    private lateinit var fullColumn: LinearLayout
    private var fullShown = false
    private var keyboardWasUp = false
    // The Konami Code's reward (on the device's screen, or lifted out of it)
    private lateinit var secretScreen: SecretScreen
    private lateinit var followLights: FollowLights
    private val lookIndex get() = pages.indexOfFirst { it.title == "Look" }
    private val konami by lazy { KonamiCode(this) { secretFound() }.also { k -> k.buzz = { settings.vibration }; k.onStep = followLights::follow
        k.loudness = {
            val am = getSystemService(android.media.AudioManager::class.java)
            val silent = am != null && am.ringerMode != android.media.AudioManager.RINGER_MODE_NORMAL
            if (silent && !settings.soundInSilent) 0f else settings.soundVolume / 10f
        }
        if (KonamiCode.hasLab(this)) k.onProblem = { controlBar.show(settings.shownButtonStyle, listOf(it.take(120))) } } }
    private lateinit var picturePanel: LinearLayout
    private lateinit var pictureBlock: LinearLayout
    private lateinit var pictureStage: FrameLayout
    /** Beside the page: the picture stands on a fixed-height stage (see pictureStage). */
    private var pictureOnStage = false
    private lateinit var pictureTitle: android.widget.TextView
    private lateinit var pictureCaption: android.widget.TextView
    /** Try your buttons, live: what the last button does, under the picture (and at the bottom in full screen). */
    private lateinit var liveCaption: LiveCaption
    private lateinit var pictureWords: LinearLayout
    private lateinit var pictureSlot: FrameLayout
    /** A setting acted out for a device without a screen (a controller, a remote). */
    private lateinit var demoTv: DemoScreen
    private lateinit var jobLines: JobLines
    private lateinit var fullCaption: LiveCaption
    private val buttonsIndex get() = pages.indexOfFirst { it.title == "Buttons" }
    private val keyboardIndex get() = pages.indexOfFirst { it.title == "Keyboard" }
    private val helpIndex get() = pages.indexOfFirst { it.title == "Help" }
    /** Landscape with room for the page and the picture side by side. */
    /** The picture's column beside the page: narrower on small screens, so the rows keep room. */
    private val pictureColumnDp get() = minOf(PICTURE_PANEL_DP * TourScale.of(resources.configuration), resources.configuration.screenWidthDp * 0.36f)
    private val wideScreen get() = resources.configuration.screenWidthDp >= SIDE_PICTURE_MIN_DP &&
        resources.configuration.screenWidthDp > resources.configuration.screenHeightDp
    private var currentPage = 0
    private var focusableRows: List<SettingRow> = emptyList()
    /** Where each group on the page starts, as an index into [focusableRows] (LT / RT jump between them). */
    private var sectionStarts: List<Int> = emptyList()

    private val dp by lazy { resources.displayMetrics.density }
    private fun px(v: Float) = (v * dp).roundToInt()

    /** A group of rows under a small label. An empty [title] is a group with no label (the page's last row, Reset this controller). */
    private class Section(val title: String, val rows: List<SettingRow>, /** Above the card, read and never picked (About's logo and version). */ val top: View? = null)
    private class Page(val title: String, val sign: Sign, val build: () -> List<Section>)

    /**
     * A door (U25): a tab shows its few everyday rows, and the rest sits one step deeper behind a row like this. It says
     * what is set in there ([value]); A opens the page, B comes back to this row. [build] makes the rows afresh each time.
     */
    private inner class DoorRow(title: String, sign: Sign, hint: String, value: String? = null, val build: () -> List<Section>) :
        SettingRow(this@SettingsActivity, title, hint) {
        init { setControl(DoorValueView(context, value)); this.sign = sign }
        override fun activate() { slideFrom = 1; feedback.space(); val at = scroll.scrollY; showPage(currentPage, focusIndex = 0, animate = true, door = rowTitle); leftAt = at }
    }
    /** The door that's open, by its name; null on the tab itself. */
    private var currentDoor: String? = null
    /** Where the tab was scrolled to when you went through a door: B puts it back exactly there. */
    private var leftAt: Int? = null

    /** The rows of a tab, or of the page behind one of its doors (null when the tab has no such door right now). */
    private fun sectionsOf(index: Int, door: String? = null): List<Section>? {
        val tab = pages[index].build().let { if (index == 0) listOfNotNull(setupSection()) + it else it }.filter { it.rows.isNotEmpty() }
        if (door == null) return tab
        return doorsIn(tab).firstOrNull { it.rowTitle == door }?.build?.invoke()?.filter { it.rows.isNotEmpty() }
    }
    private fun doorsIn(tab: List<Section>) = tab.flatMap { it.rows }.filterIsInstance<DoorRow>()

    private val pages: List<Page> by lazy {
        listOf(
            Page("Keyboard", Sign.KEYBOARD, this::keyboardPage),
            Page("Buttons", Sign.BUTTONS, this::buttonsPage),
            Page("Look", Sign.LOOK, this::lookPage),
            Page("Typing", Sign.TYPING, this::typingPage),
            Page("Sound & haptics", Sign.SOUND, this::feedbackPage),
            Page("Help", Sign.HELP, this::helpPage)
        )
    }

    // =====================================================================
    // LIFECYCLE
    // =====================================================================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Black system bars on Android 14 and older (the Odin 2 Portal runs 13). Android 15+
        // ignores these and draws the app behind the bars, which is fine on a black screen.
        @Suppress("DEPRECATION")
        window.statusBarColor = SettingsStyle.background
        @Suppress("DEPRECATION")
        window.navigationBarColor = SettingsStyle.background
        Palette.init(this)
        SettingsStyle.init(this)
        settings = KeyboardSettings.load(this).copy(showPreview = false)    // opens with the keyboard put away
        SettingsStyle.accent = settings.activeAccent
        JobHints.apply(settings); JobHints.sticks = controls.sticks
        JobHints.twoStick = twoStickHere()
        // The volume buttons change the same volume the sounds play at (media),
        // so what you set here is exactly what you hear on the keyboard.
        volumeControlStream = AudioManager.STREAM_MUSIC
        feedback = Feedback(this).apply { update(settings) }
        SettingRow.buttonStyle = settings.shownButtonStyle
        SettingRow.sounds = feedback
        // Updating from before 1.3 (Emre, 8 Nov): the button setup is new, and a Swap A/B and X/Y choice simply carried
        // over, so people who wanted their own buttons may never hear of it. The Your buttons row (on Device, the page
        // Settings opens on) carries the spark and says so until it's visited. Controllers only: a remote has no setup.
        if (savedInstanceState == null && WhatsNew.shouldShow(settings) && WhatsNew.isBefore(settings.whatsNewSeen, 1, 3) && !controls.remote) {
            settings = settings.copy(buttonsRowNew = true); KeyboardSettings.load(this).copy(buttonsRowNew = true).save(this)
        }
        setupState = currentSetupState()
        setContentView(buildScreen().also { muteSystemSounds(it); SettingsStyle.useFont(it) })
        showPage(0, focusIndex = 0, animate = false)
        JobHints.listen(mapInHandChanged)
        intent?.getStringExtra(EXTRA_GO_TO)?.let { goToNamed(it) }
        // First time ever: the one-minute tour (skippable). Settings is right behind it.
        if (!settings.tutorialDone && savedInstanceState == null) {
            startActivity(Intent(this, WelcomeActivity::class.java))
        } else if (WhatsNew.shouldShow(settings) && savedInstanceState == null) {
            // First open after an update: the highlights, once
            startActivity(Intent(this, NewsActivity::class.java))
        }
        // Android 16 no longer sends Back as a button: it comes in here, and goes the same way as B and a remote's Back
        if (android.os.Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) {
            if (testing) endButtonTest()
            else { val t = SystemClock.uptimeMillis(); for (what in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) dispatchKeyEvent(KeyEvent(t, t, what, KeyEvent.KEYCODE_BACK, 0)) }
        }
        // A soft tick whenever the focus moves to another row (console-style)
        window.decorView.viewTreeObserver.addOnGlobalFocusChangeListener { old, new ->
            // (the tabs count too). The press may have had its own sound already, a jump or a page opening: then no tick
            if (old != null && (new is SettingRow || new === tabs) && !rebuilding) feedback.followed()
            // Buttons: the picture lights the button of the job (or the buttons of the combination) you're on
            if (!testing) answerOnPicture(new as? SettingRow)
            if (new is SettingRow && !rebuilding) {
                // Moved on from a job just given another button: its Undo is over (X still puts it back)
                if (lastSwap?.job != (new as? ButtonMapRow)?.job && lastSwap != null) { lastSwap = null; if (!wideScreen) (old as? ButtonMapRow)?.let { o -> Job.ofRole(o.job)?.let { o.setLine(jobLine(it)) } } }
            }
            refreshJobLines(new as? SettingRow); refreshControlBar()
            // Keyboard up: the row you moved to glides to the middle of the space above it
            if (new is SettingRow && settings.showPreview && !sliding && !rebuilding) scroll.post { placeFocused(animate = true) }
        }
    }

    /**
     * Leaving with Home or Recents closes Settings completely, and it never shows up in
     * Recents (see the manifest). Some handhelds (the Odin 2 Portal among them) don't just
     * close an app you swipe away there, they force-stop it, and Android answers a
     * force-stopped keyboard by switching back to the default keyboard. With nothing to
     * swipe away, that can't happen.
     */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        finishAndRemoveTask()
    }

    /**
     * Screens Settings opens itself (Android's keyboard list, GitHub, Obtainium) are marked
     * as "not the user leaving", so opening them doesn't close Settings behind them.
     */
    override fun startActivity(intent: Intent, options: Bundle?) {
        super.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION), options)
    }
    /** The same for screens that hand something back: the file picker for Back up and Restore. Without the mark,
     *  opening the picker counted as leaving, so Settings closed and took the picker with it (Emre, 7 Nov). */
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        super.startActivityForResult(intent.addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION), requestCode, options)
    }


    override fun onPause() {
        super.onPause()
        rebuilding = true                         // (this page is on its way out: it doesn't change under your eyes)
        try { JobHints.twoStick = false } finally { rebuilding = false }      // the tour and What's new teach on a normal keyboard
    }

    override fun onDestroy() {
        JobHints.unlisten(mapInHandChanged)
        sheetAnim?.cancel()
        if (SettingRow.sounds === feedback) SettingRow.sounds = null     // a newer Settings may own it now
        feedback.release()
        super.onDestroy()
    }

    /**
     * What the keyboard here shows. While finding, it types in English, whatever your languages: the settings are
     * named in English, so that's what Find can match (Emre, 6 Nov). Only the keyboard here: nothing is saved, and
     * your languages are back the moment Find closes.
     */
    private fun previewSettings(): KeyboardSettings = if (!finding) settings
        else settings.copy(language1 = Language.ENGLISH, language2 = null, language3 = null, activeLanguage = 0)

    /** Save, then show the change on the preview straight away. */
    private fun update(changed: KeyboardSettings) {
        // The typing button moving right redraws every {A} and {B} too (they show the button you really press)
        val styleChanged = changed.shownButtonStyle != settings.shownButtonStyle ||
            changed.face != settings.face
        val accentChanged = changed.activeAccent != settings.activeAccent   // a retro theme's own colour counts too
        // Picking or leaving the Clear theme shows or hides its See-through slider
        val clearChanged = changed.tone.clear != settings.tone.clear
        // Picking the remote (or leaving it) changes the Button guide's sections
        val pictureChanged = changed.picture != settings.picture || changed.verticalSticks != settings.verticalSticks
        // A second language brings "Remember each app's language" (and one alone takes it away), straight away
        val languagesChanged = (changed.languages.size >= 2) != (settings.languages.size >= 2)
        // TV mode on locks Split (and off frees it), right on the same page
        val tvChanged = (changed.tvMode == TvMode.ON) != (settings.tvMode == TvMode.ON)
        // Two-stick typing gives the buttons other jobs: the rows about buttons follow, right on the same page
        val twoStickChanged = changed.twoStick != settings.twoStick || changed.twoStickPreset != settings.twoStickPreset || changed.split != settings.split
        settings = changed
        ButtonRoles.apply(settings); JobHints.sticks = controls.sticks
        rebuilding = true                         // (the page is rebuilt once, below)
        try { JobHints.twoStick = twoStickHere() } finally { rebuilding = false }
        if (accentChanged) {
            SettingsStyle.accent = settings.activeAccent
            invalidateAll(window.decorView)
        }
        settings.save(this)
        feedback.update(settings)
        preview.applySettings(previewSettings().forControls(controls))
        refreshGuidePicture()
        // Show TV mode on the preview when it's set to On, with a sample line of text
        preview.setTvMode(settings.tvMode == TvMode.ON)
        preview.setPreview("ocarina of time", "", "")
        if (pictureChanged) { tabs.remote = controls.remote; tabs.findKey = !controls.remote; refreshControlBar() }
        if ((clearChanged || pictureChanged || languagesChanged || tvChanged || twoStickChanged) && !styleChanged) {
            val focused = focusableRows.indexOfFirst { it.hasFocus() }.coerceAtLeast(0)
            showPage(currentPage, focusIndex = focused, animate = false)
        }
        if (styleChanged) {
            // Button icons appear all over Settings: redraw them in the new style
            SettingRow.buttonStyle = settings.shownButtonStyle
            tabs.style = settings.shownButtonStyle
            refreshControlBar()
            val focused = focusableRows.indexOfFirst { it.hasFocus() }.coerceAtLeast(0)
            showPage(currentPage, focusIndex = focused, animate = false)
        }
    }

    // ---- Your buttons (1.3): the button setup (ButtonSetup.kt) ---------------------------------------------------
    // One row: a small picture of what each button does now, and A to set up again. The setup covers the whole page:
    // left, top, right, bottom, then Select and Close. Hold Start leaves it; nothing changes until it finishes.
    private var setup: ButtonSetupView? = null
    private var setupDevice = -1
    internal val setupForCheck get() = setup

    private fun yourButtonsRow(): SettingRow {
        val newOne = lastFaceDevice >= 0 && ButtonRoles.isNewController(lastFaceDevice)
        val hint = if (newOne) "A new controller: show Inlay its buttons" else "If a button does the wrong thing"
        val told = settings.buttonsRowNew && !newOne
        return ActionRow(this, ButtonRoles.SETUP, if (told) "New: show Inlay your four face buttons" else hint) { startSetup() }.apply {
            if (newOne || told) newMark = true
            if (told) onFound = { newMark = false; settings = settings.copy(buttonsRowNew = false); settings.save(this@SettingsActivity) }
        }
    }

    // ---- Button mapping: pick a job, then press the button for it (ButtonRemap.kt) -------------------------------
    // The button that had the job takes the other one's (a swap), so every job stays on some button.
    // Only the keyboard follows this; Settings and the tour keep the buttons as they are, so it can always be undone here.
    // Each controller has its own map (JobHints): the Buttons tab shows, and writes, the one in hand (the last controller pressed).
    /**
     * The map in hand changed (a button was mapped or reset, or another controller was picked up): everything that
     * names a button redraws now, the page rebuilt in place in the same frame, the focus kept where it was.
     */
    private val mapInHandChanged: () -> Unit = {
        // (While Try your buttons runs the page stays put; each press reads the guide's rows afresh, so its words follow anyway)
        if (setup == null && !testing && !rebuilding && !isDestroyed && ::tabs.isInitialized && focusableRows.isNotEmpty()) {
            val waiting = mapping?.rowTitle                      // a row waiting for its button keeps waiting, on the new page
            showPage(currentPage, focusIndex = focusableRows.indexOfFirst { it.hasFocus() }.coerceAtLeast(0), animate = false)
            if (waiting != null) {
                mapping = focusableRows.filterIsInstance<ButtonMapRow>().firstOrNull { it.rowTitle == waiting }?.also { it.listen(true) }
            }
        }
    }

    /** The row waiting for a button, and since when (the A that started it is still being let go). */
    private var mapping: ButtonMapRow? = null
    private var mappingSince = 0L
    /** After a button is taken: its own let-go, and a trigger's twin signal, mustn't reach Settings. */
    private var mappingEatUp = -1
    private var mappingQuietUntil = 0L
    /** Why the last button pressed can't be taken, while the row waits for another. */
    private var refused: String? = null
    private var refusedAt = 0L
    private val mappingTimeout = Runnable { endMapping(); feedback.back() }

    private fun startMapping(row: ButtonMapRow) {
        endMapping()
        mapping = row
        mappingSince = SystemClock.uptimeMillis()
        row.listen(true); refreshJobLines(row)
        scroll.postDelayed(mappingTimeout, MAPPING_WAIT_MS)
    }

    /** Stops waiting, the row showing its button again. */
    private fun endMapping() {
        scroll.removeCallbacks(mappingTimeout)
        val row = mapping ?: return
        row.listen(false)
        mapping = null; refused = null
        if (row.hasFocus()) refreshJobLines(row)
    }

    /** A button that can't be taken: nothing changes, the row says why and keeps waiting (a trigger's twin signal says it once). */
    private fun refuse(button: Int, why: String) {
        val row = mapping ?: return; val now = SystemClock.uptimeMillis()
        if (button == KeyEvent.KEYCODE_BUTTON_L2) jumpLt = true
        if (button == KeyEvent.KEYCODE_BUTTON_R2) jumpRt = true
        if (refused != why || now - refusedAt > MAPPING_QUIET_MS) feedback.off()
        refused = why; refusedAt = now
        row.setLine("$why · press another button"); refreshJobLines(row)
        scroll.removeCallbacks(mappingTimeout); scroll.postDelayed(mappingTimeout, MAPPING_WAIT_MS)
    }

    /** [button] pressed while waiting: it gets the row's function, and the job it does right now takes the row's button (a swap). */
    private fun takeMapping(button: Int, raw: Int, deviceId: Int) {
        val row = mapping ?: return; val job = Job.ofRole(row.job) ?: return
        // The controller that pressed the button gets the mapping (its own, or the old global one if it has no name)
        val controller = ButtonRoles.descriptor(deviceId) ?: JobHints.controller
        val two = twoStickHere() && settings.twoStickLacks(controller) == null
        val screen = settings.screenMapFor(controller, two); val was = screen.buttonFor(job); val other = screen.jobFor(button)
        val next = if (was == button) null else {
            if (other != null && !other.mappable) return refuse(button, "${buttonName(button)} types the ${if (other == Job.TYPE_LEFT_HALF) "left" else "right"} half")
            settings.withSwap(job, button, controller, two, gone(controller)) ?: return refuse(button, if (was in gone(controller)) "${other?.label} needs its button" else "This controller has no button to spare for that")
        }
        endMapping()
        mappingEatUp = raw
        mappingQuietUntil = SystemClock.uptimeMillis() + MAPPING_QUIET_MS
        if (button == KeyEvent.KEYCODE_BUTTON_L2) jumpLt = true          // its axis mustn't jump a section
        if (button == KeyEvent.KEYCODE_BUTTON_R2) jumpRt = true
        feedback.confirm()
        if (next != null) {
            putBack = null
            lastSwap = Swap(row.job, controller, settings.jobMapFor(controller), 
                if (was !in gone(controller)) "${other?.label} took ${was?.let { ButtonRemap.badge(it) }}" else if (other == Job.ENTER) "Enter is on its key now" else "${other?.label} has no button now")
            saveButtons(next.jobMapFor(controller), controller)
        }
        showRowAgain(row.rowTitle, flash = true)
    }

    /** The one place that saves which button does what: a change, Put back, Put all back and Undo. */
    private fun saveButtons(map: JobMap, controller: String?) = update(settings.withJobMap(map, controller))

    /** A press while a row waits (or just after): null when it's not for Button mapping. */
    private fun mappingKey(raw: KeyEvent): Boolean? {
        val now = SystemClock.uptimeMillis()
        if (mapping == null) {
            if (raw.action == KeyEvent.ACTION_UP && raw.keyCode == mappingEatUp) { mappingEatUp = -1; return true }
            if (now < mappingQuietUntil && (raw.keyCode == KeyEvent.KEYCODE_BUTTON_L2 || raw.keyCode == KeyEvent.KEYCODE_BUTTON_R2)) return true
            return null
        }
        if (raw.downTime < mappingSince || raw.action != KeyEvent.ACTION_DOWN || raw.repeatCount > 0) return true
        val code = FaceButtons.code(raw.keyCode, raw.deviceId)
        when {
            code in ButtonRemap.BUTTONS -> takeMapping(code, raw.keyCode, raw.deviceId)
            raw.keyCode in MAPPING_CANCEL -> { endMapping(); feedback.back() }
        }
        return true
    }

    /** Triggers that only report as an axis can be picked too. */
    private fun mappingMotion(event: android.view.MotionEvent): Boolean {
        if (mapping == null) return SystemClock.uptimeMillis() < mappingQuietUntil
        if (!event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)) return true
        fun v(a: Int) = event.getAxisValue(a)
        val lt = maxOf(v(android.view.MotionEvent.AXIS_LTRIGGER), v(android.view.MotionEvent.AXIS_BRAKE))
        val rt = maxOf(v(android.view.MotionEvent.AXIS_RTRIGGER), v(android.view.MotionEvent.AXIS_GAS))
        if (lt < 0.3f) jumpLt = false
        if (rt < 0.3f) jumpRt = false
        when {                                          // (once a pull: jumpLt and jumpRt say it was heard)
            lt > 0.45f && !jumpLt -> takeMapping(KeyEvent.KEYCODE_BUTTON_L2, -1, event.deviceId)
            rt > 0.45f && !jumpRt -> takeMapping(KeyEvent.KEYCODE_BUTTON_R2, -1, event.deviceId)
            kotlin.math.abs(v(android.view.MotionEvent.AXIS_HAT_X)) > 0.5f || kotlin.math.abs(v(android.view.MotionEvent.AXIS_HAT_Y)) > 0.5f ->
                { endMapping(); feedback.back() }
        }
        return true
    }

    /** The last controller a face button came from (so a new one can be offered its own setup). */
    private var lastFaceDevice = -1

    private fun startSetup() {
        if (setup != null || controls.remote) return
        keyboardWasUp = settings.showPreview
        if (keyboardWasUp) togglePreview(heard = true)
        val v = ButtonSetupView(this, settings.face).apply { accent = settings.activeAccent }
        v.onDone = { result -> finishSetup(result) }; v.hold = leaveSetup
        setup = v
        // The whole screen, over the bottom bar too (its Select and Close would only confuse while you choose them)
        (findViewById<View>(android.R.id.content) as ViewGroup).addView(v, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        v.alpha = 0f; v.animate().alpha(1f).setDuration(Design.MOTION_FADE).start()
        refreshControlBar()
    }

    private fun finishSetup(result: FaceSetup?) {
        val v = setup ?: return
        setup = null
        if (result != null) { feedback.confirm(); update(settings.withFace(result, ButtonRoles.descriptor(setupDevice)).copy(buttonsRowNew = false)) } else feedback.back()
        v.animate().alpha(0f).setDuration(Design.MOTION_FADE).withEndAction { (v.parent as? ViewGroup)?.removeView(v) }.start()
        val bringBack = keyboardWasUp; keyboardWasUp = false
        if (bringBack && !settings.showPreview) togglePreview(heard = true)
        showRowAgain(ButtonRoles.SETUP, flash = result != null)
        refreshControlBar()
    }

    /** A press while the setup shows: raw, as the device sent it. Hold Start leaves (never a face button: they're answers). */
    private fun setupKey(raw: KeyEvent): Boolean {
        val v = setup ?: return false
        if (raw.keyCode == KeyEvent.KEYCODE_BUTTON_START) {
            if (raw.action == KeyEvent.ACTION_DOWN && raw.repeatCount == 0) {
                leaveSetup.press()
            } else if (raw.action == KeyEvent.ACTION_UP) leaveSetup.letGo()
            return true
        }
        if (raw.action == KeyEvent.ACTION_DOWN && raw.repeatCount == 0) {
            if (FaceSetup.isFace(raw.keyCode)) setupDevice = raw.deviceId
            v.press(raw.keyCode)
            feedback.move()
        }
        return true
    }
    private val leaveSetup by lazy { HoldMark(scroll, Design.SETUP_LEAVE_HOLD_MS, { setup?.invalidate() }) { setup?.leave() } }

    /** The page again with the highlight on [title] (its answer and sentence just changed). */
    private fun showRowAgain(title: String, flash: Boolean) {
        showPage(currentPage, focusIndex = focusableRows.indexOfFirst { it.hasFocus() }.coerceAtLeast(0), animate = false)
        val i = focusableRows.indexOfFirst { (it as? SettingRow)?.rowTitle == title }
        (focusableRows.getOrNull(i) as? SettingRow)?.let { row -> row.post { row.requestFocus(); if (flash) row.flash() } }
    }

    /** Redraws every view, so a new accent colour shows everywhere at once. */
    private fun invalidateAll(view: View) {
        view.invalidate()
        if (view is ViewGroup) for (i in 0 until view.childCount) invalidateAll(view.getChildAt(i))
    }

    // =====================================================================
    // SET-UP: is Inlay switched on, and is it the keyboard in use?
    // =====================================================================
    private fun inlayEnabled(): Boolean = runCatching {
        getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == packageName }
    }.getOrDefault(true)

    private fun inlayActive(): Boolean = runCatching {
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.startsWith("$packageName/") == true
    }.getOrDefault(true)

    private var setupState = 0          // 0 = needs turning on, 1 = needs choosing, 2 = ready

    private fun currentSetupState() = when {
        !inlayEnabled() -> 0
        !inlayActive() -> 1
        else -> 2
    }

    /** Coming back from Android's keyboard list or picker: update the card (or let it go). */
    private fun refreshSetup() {
        val now = currentSetupState()
        if (now == setupState) return
        val finished = now == 2
        setupState = now
        if (currentPage == 0 && currentDoor == null) showPage(0, focusIndex = 0, animate = false)
        else if (currentPage == helpIndex) reshowPage()          // its door says whether Inlay is on
        if (finished) feedback.lock()          // a small "all set" moment
    }

    override fun onResume() {
        super.onResume()
        // The tour saves "seen" itself; take that on board so our next save keeps it
        val saved = KeyboardSettings.load(this)
        val changedElsewhere = saved.sizeLevel != settings.sizeLevel || saved.activeLanguage != settings.activeLanguage ||
            saved.split != settings.split || saved.twoStick != settings.twoStick
        settings = settings.copy(tutorialDone = saved.tutorialDone, whatsNewSeen = saved.whatsNewSeen, sizeLevel = saved.sizeLevel,
            activeLanguage = saved.activeLanguage, split = saved.split, twoStick = saved.twoStick)
        JobHints.twoStick = twoStickHere()        // put away while the tour was in front
        if (changedElsewhere) {
            // The size, the language or the way to type was changed on the keyboard meanwhile: show it here too
            preview.applySettings(previewSettings().forControls(controls))
            if (currentPage == keyboardIndex) {
                val focused = focusableRows.indexOfFirst { it.hasFocus() }.coerceAtLeast(0)
                showPage(currentPage, focusIndex = focused, animate = false)
            }
        }
        refreshSetup()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) { leaveSetup.letGo(); stopHold.letGo() }          // the let-go goes to someone else
        if (hasFocus) {
            refreshSetup()                     // the keyboard picker is a pop-up, so there's no onResume
            scroll.postDelayed({ refreshSetup() }, 300)    // Android can take a moment to note the new keyboard
        }
    }

    private fun setupSection(): Section? {
        if (setupState == 2) return null
        val enabled = setupState >= 1
        return Section("Get started", listOf(
            SetupRow(this, enabled) {
                if (!enabled) startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                else getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
            }
        ))
    }

    // =====================================================================
    // SCREEN
    // =====================================================================
    private fun buildScreen(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SettingsStyle.background)
        }

        tabs = TabBar(this, pages.map { it.title }, pages.map { it.sign }) { index ->
            slideFrom = if (index > currentPage) 1 else -1
            switchPage(index)
        }.apply {
            style = settings.shownButtonStyle
            id = View.generateViewId()
            remote = controls.remote
            onKeyboard = { togglePreview() }
            onDown = { focusableRows.firstOrNull()?.requestFocus() }
            onBack = { goBack() }
            findKey = !controls.remote
            onFind = { openFind() }
            // While the tabs have the focus they stay in view, even with the keyboard up
            setOnFocusChangeListener { _, _ -> if (sheetAnim == null) applySheet(sheetProgress) }
        }
        tabs.setBackgroundColor(SettingsStyle.background)       // it lies over the page's top, which scrolls under it
        // new things not seen yet: Look's themes, Sound & haptics' theme sounds
        // The Buttons tab carries the spark for people updating from before the button setup: its Your buttons row is there
        tabs.marks = setOfNotNull(lookIndex.takeIf { settings.secretNew }, soundIndex.takeIf { settings.secretSoundNew },
            buttonsIndex.takeIf { settings.buttonsRowNew && !controls.remote })

        // Content column: centred, never wider than a comfortable reading width
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, px(Design.SPACE_XL))
        }
        val sidePadding = px(Design.SPACE_XL)
        val contentWidth = minOf(resources.displayMetrics.widthPixels - 2 * sidePadding, px(MAX_CONTENT_WIDTH))
        val column = FrameLayout(this).apply {
            addView(content, FrameLayout.LayoutParams(contentWidth, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
            setPadding(sidePadding, 0, sidePadding, 0)
        }
        scroll = object : ScrollView(this) {
            /**
             * Where a focused row scrolls to. With the keyboard preview open the visible area is
             * small, so the row you're on sits in the middle of it (like Android TV menus): its
             * words are never cut off or lost in the soft fade at the edges. Without the preview,
             * Android's usual "just enough" scrolling, which never makes the page jump.
             */
            override fun computeScrollDeltaToGetChildRectOnScreen(rect: Rect): Int {
                // While the keyboard slides, togglePreview moves the page in step with it.
                // Android's own scroll would react a frame late and fight it (the jumping on quick presses).
                // With the keyboard up (or sliding), placeFocused decides where the row goes: one voice only
                if (sheetAnim != null || settings.showPreview || childCount == 0) return 0
                // A row that shows whole, below the tabs and clear of the soft fades, stays put. One that
                // would be cut off (even a little) brings the page round so it sits in the middle of the
                // view, whole, with room to see what's next. Never just part of a row.
                val edge = px(Design.SPACE_XL)
                val top = scrollY + paddingTop + edge
                val bottom = scrollY + height - edge
                if (rect.top >= top && rect.bottom <= bottom) return 0
                val room = bottom - top
                val delta = if (rect.height() > room) {
                    if (rect.top < top) rect.top - top else rect.bottom - bottom   // taller than the view: its nearer edge
                } else rect.centerY() - (top + bottom) / 2
                val maxScroll = ((getChildAt(0)?.height ?: 0) + paddingTop - height).coerceAtLeast(0)
                val wanted = (scrollY + delta).coerceIn(0, maxScroll)
                // Going up near the top, go all the way (the page ends exactly as it opened, headings in
                // view), as long as the row still shows whole there
                return if (delta < 0 && wanted < px(TOP_SNAP_DP) && rect.bottom <= height - edge) -scrollY else wanted - scrollY
            }
            // A smooth scroll still running from before the slide must not pull the page back
            override fun computeScroll() { if (sheetAnim == null) super.computeScroll() }
            // Where you are on the page: drawn by the page itself, so it moves in the same frame as the rows
            override fun dispatchDraw(canvas: android.graphics.Canvas) { super.dispatchDraw(canvas); drawPagePosition(this, canvas) }
            override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) { super.onScrollChanged(l, t, oldl, oldt); if (t != oldt) pagePositionMoved(this) }
        }.apply {
            isVerticalScrollBarEnabled = false
            isSmoothScrollingEnabled = true
            // Content softly fades out at the top and bottom edges instead of being cut off
            // The soft edges are our own (under the tabs and at the bottom): Android's would draw a band
            // across the rows now that the page scrolls under the tabs
            isVerticalFadingEdgeEnabled = false
            addView(column)
        }
        guidePicture = DevicePictureView(this).apply {
            accent = settings.activeAccent
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        // Beside the page the picture and its words are one group in the middle of their room. The stage is exactly as tall
        // as what is drawn, without the blank edge some pictures have, so the words are equally close under every device and
        // there's as much air above the group as below it. The two-screen handheld stands equally tall close and whole:
        // nothing around it moves while it glides.
        pictureStage = FrameLayout(this).apply {
            clipChildren = false          // the two-screen handheld moves between two sizes here
            addView(guidePicture, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        }
        pictureBlock = object : LinearLayout(this) {
            private var stageKey = ""
            private var belowMost = 0
            init { clipChildren = false }
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val w = MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.AT_MOST)
                val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                var below = 0
                for (i in 1 until childCount) {
                    val c = getChildAt(i)
                    if (c.visibility == View.GONE) continue
                    c.measure(w, free)
                    below += c.measuredHeight + ((c.layoutParams as? LinearLayout.LayoutParams)?.topMargin ?: 0)
                }
                val lp = pictureStage.layoutParams; val stands = guidePicture.layoutParams as FrameLayout.LayoutParams
                stands.height = ViewGroup.LayoutParams.WRAP_CONTENT; stands.bottomMargin = 0
                if (pictureOnStage && MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED) {
                    // The words are measured first; the most they've needed at this size is kept, so a caption one
                    // line longer for another picture doesn't nudge the stage either
                    val key = "${MeasureSpec.getSize(widthMeasureSpec)}x${MeasureSpec.getSize(heightMeasureSpec)} ${controls.kind}"
                    if (key != stageKey) { stageKey = key; belowMost = 0 }
                    belowMost = maxOf(belowMost, below)
                    val room = (MeasureSpec.getSize(heightMeasureSpec) - belowMost).coerceAtLeast(0)
                    val near = DevicePicture.closeUps && controls.kind == DeviceKind.DUAL
                    val ink = guidePicture.inkShare(near)
                    val tall = minOf(guidePicture.heightAt(MeasureSpec.getSize(widthMeasureSpec), near), room * PICTURE_AIR / ink.height())
                    stands.height = tall.toInt(); stands.bottomMargin = -((1f - ink.bottom) * tall).roundToInt()
                    lp.height = (ink.height() * tall).roundToInt()
                } else lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
                // The slot keeps room for the tallest thing that takes the words' place. The words are what you see most,
                // so the group is centred by them, and the rest hangs below as far as there's room
                val left = MeasureSpec.getSize(heightMeasureSpec) - measuredHeight
                if (pictureOnStage && left > 0 && pictureSlot.visibility != View.GONE)
                    setMeasuredDimension(measuredWidth, measuredHeight - minOf(left, pictureSlot.measuredHeight - pictureTitle.measuredHeight - px(Design.SPACE_S) - pictureCaption.measuredHeight).coerceAtLeast(0))
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(pictureStage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            // Under the picture: what Inlay is set up for (plain words, nothing to press)
            pictureTitle = android.widget.TextView(wordsContext).apply {
                textSize = Design.TYPE_ROW
                typeface = SettingsStyle.medium
                setTextColor(SettingsStyle.textPrimary)
                gravity = Gravity.CENTER
                visibility = View.GONE
            }
            pictureCaption = android.widget.TextView(wordsContext).apply {
                visibility = View.GONE
                textSize = Design.TYPE_CAPTION
                setTextColor(SettingsStyle.textSecondary)
                gravity = Gravity.CENTER
                setLineSpacing(0f, Design.LINE_CAPTION)
                breakStrategy = android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED      // centred lines of about the same length
            }
            pictureWords = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(pictureTitle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                addView(pictureCaption, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(Design.SPACE_S) })
            }
            // Beside a list of jobs: two lines about the row you're on, in the same place. The slot always keeps the taller one's
            // room (and never gets smaller again at this size), so the picture stays where it is while you move
            jobLines = JobLines(wordsContext).apply { visibility = View.GONE }
            // Try your buttons in the page: its words take the same place, so the picture doesn't move
            liveCaption = LiveCaption(wordsContext).apply { visibility = View.INVISIBLE }
            demoTv = DemoScreen(context).apply { picture = guidePicture; guidePicture.tv = this; visibility = View.INVISIBLE }
            pictureSlot = object : FrameLayout(context) {
                private var most = 0; private var mostWidth = 0; private var mostFor: DeviceKind? = null
                override fun onMeasure(w: Int, h: Int) {
                    super.onMeasure(w, h)
                    if (!pictureOnStage || mostWidth != measuredWidth || mostFor != controls.kind) { most = if (pictureOnStage) tallestJob(measuredWidth) else 0; mostWidth = measuredWidth; mostFor = controls.kind }
                    most = maxOf(most, measuredHeight)
                    if (pictureOnStage) setMeasuredDimension(measuredWidth, most)
                }
            }.apply { addView(pictureWords); addView(jobLines); addView(liveCaption); addView(demoTv) }
            addView(pictureSlot, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(Design.SPACE_M) })
        }
        picturePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            clipChildren = false
            padPicture(0)
            visibility = View.GONE
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(scroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            addView(picturePanel, LinearLayout.LayoutParams(px(pictureColumnDp), ViewGroup.LayoutParams.MATCH_PARENT))
        }
        refreshGuidePicture()

        preview = KeyGridView(this).apply {
            isFocusable = false
            clearsBehind = false                     // inside the page: never cut a hole through it to the empty window
            solidBehind = SettingsStyle.background
            followsRemap = true                      // its hints show the buttons the job map has now, like the real keyboard
            feedback = this@SettingsActivity.feedback
            applySettings(settings.forControls(controls))
        }
        // The keyboard panel: solid (so nothing shows through, even with the Clear theme),
        // with a soft fade on top where the page meets it
        val bg = SettingsStyle.background
        sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(View(context).apply {
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(bg and 0x00FFFFFF, bg))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(SHEET_FADE_DP)))
            addView(FrameLayout(context).apply {
                setBackgroundColor(bg)
                addView(preview, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            visibility = if (settings.showPreview) View.VISIBLE else View.INVISIBLE
        }
        dock = FrameLayout(this).apply {
            clipChildren = true
            addView(body, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // The page's soft bottom edge, which hands over to the keyboard's own as it comes up
            bottomFade = View(context).apply {
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(bg and 0x00FFFFFF, bg))
            }
            addView(bottomFade, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(EDGE_FADE_DP), Gravity.BOTTOM))
            addView(sheet, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
            // The tabs lie over the top of the page, so they can slide away while the keyboard is up.
            // A soft edge hangs under them and travels with them.
            topBar = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(tabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                addView(View(context).apply {
                    background = android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(bg, bg and 0x00FFFFFF))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(EDGE_FADE_DP)))
            }
            addView(topBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
            // Find covers the whole page and the tabs above the keyboard (its height is set as it opens)
            findPanel = FindPanel(context).apply { visibility = View.GONE }
            addView(findPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
            fullBackdrop = View(context).apply { setBackgroundColor(SettingsStyle.background) }
            fullPicture = DevicePictureView(context).apply {
                maxHeightDp = 4000f; tallBoost = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            fullCaption = LiveCaption(context, Design.LIGHT_TEXT_SECONDARY).apply { visibility = View.GONE; gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL }
            // The picture, then its caption under it, centred together. The caption's slot is as tall as its longest
            // words (set as the test starts), so the picture never moves when the words change (Emre, 8 Nov: the words
            // sat on the bottom of the upright handhelds)
            fullColumn = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(px(Design.SPACE_XL), px(Design.SPACE_L), px(Design.SPACE_XL), px(Design.SPACE_L))
                addView(fullPicture, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                addView(fullCaption, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = px(Design.SPACE_L) })
            }
            fullOverlay = FrameLayout(context).apply {
                visibility = View.GONE
                addView(fullBackdrop, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                addView(fullColumn, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            addView(fullOverlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            followLights = FollowLights(context).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; place = ::lightsPlace }
            addView(followLights, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            secretScreen = SecretScreen(context).apply { visibility = View.INVISIBLE; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
            addView(secretScreen, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        scroll.clipToPadding = false
        tabs.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top == oldBottom - oldTop) return@addOnLayoutChangeListener
            // The page starts below the tabs, and scrolls up underneath them
            scroll.setPadding(0, bottom - top, 0, 0)
            picturePanel.padPicture(bottom - top)
            applySheet(sheetProgress)
        }
        root.addView(dock, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        sheetProgress = if (settings.showPreview) 1f else 0f
        // Whenever the panel's size changes (first layout, number row on or off), keep it and the page's room in step
        sheet.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top == oldBottom - oldTop || sheetAnim != null) return@addOnLayoutChangeListener
            applySheet(sheetProgress)
            setPageRoom(if (settings.showPreview) bottom - top else 0)
        }

        controlBar = ControlBar(this)
        root.addView(controlBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        refreshControlBar()
        labCrashReport(root)
        return root
    }

    private fun refreshControlBar() {
        // One layer in, the tabs step aside for the way back and the page's name (Emre, 25 Dec 2026: "it should be obvious")
        tabs.deeper(currentDoor?.let { backTo()!! to it })
        if (testing) {
            controlBar.show(settings.shownButtonStyle, listOf("Testing your buttons", if (controls.remote) "Hold Back · Stop" else "Hold {B} · Stop"))
            return
        }
        if (finding) {
            controlBar.show(settings.shownButtonStyle, if (findBrowsing) listOf("{A} Go there", "{Y} Type", "{B} Close")
                else listOf("{A} Type", "{L1} {R1} Choose", "{START} Go there", "{B} Hide keyboard"))
            return
        }
        if (controls.remote) {
            controlBar.show(settings.shownButtonStyle, listOf(if (currentDoor != null) "Ring · Move" else "Ring · Move, up for sections", "OK · Select", backTo()?.let { "Back · To $it" } ?: "Back · Close"), short = backTo()?.let { "Back · Go back" })
            return
        }
        // The tabs at the top show {L1} {R1} and {START} Find. With the keyboard up they fold into a thin line,
        // so then the bar says both again
        val up = settings.showPreview
        controlBar.show(
            settings.shownButtonStyle,
            listOfNotNull(
                if (up) "{L1} {R1} Sections" else null,
                if (sectionStarts.size > 1) "{L2} {R2} Jump" else null,      // up and down one group on the page
                "{A} Select",
                if (up) "{START} Find" else null,
                if (movedRow() != null) (if (swapOn(movedRow()?.job) != null) "{X} Undo" else "{X} Put back") else if (up) "{Y} Hide keyboard" else "{Y} Show keyboard",
                backTo()?.let { "{B} Back to $it" } ?: "{B} Close"
            ), short = backTo()?.let { "{B} Back" }
        )
    }

    /** The name of the page B goes back to; null on a tab, where B closes Settings. */
    private fun backTo(): String? = cameFrom?.let { (page, door, _) -> door ?: pages[page].title } ?: currentDoor?.let { pages[currentPage].title }

    /** The job row you're on, when it isn't on its own button: X puts it back. */
    private fun movedRow() = (focusableRows.firstOrNull { it.hasFocus() } as? ButtonMapRow)?.takeIf { (it.moved || swapOn(it.job) != null) && mapping == null }

    private fun switchPage(index: Int) {
        if (index == currentPage && currentDoor == null) return
        // A page change is a bigger step than moving between rows: the pack's
        // space-bar sound, lower and fuller than the navigation tick.
        feedback.space()
        showPage(index, focusIndex = 0, animate = true, door = null)
    }

    /** B: one step back, to the door you came through; on a tab it closes Settings. */
    private fun goBack() {
        cameFrom?.let { (page, door, row) ->
            feedback.back(); slideFrom = -1
            showPage(page, focusIndex = 0, animate = true, door = door, on = row)
            return
        }
        val door = currentDoor ?: return close()
        feedback.back()
        slideFrom = -1
        val at = leftAt
        showPage(currentPage, focusIndex = 0, animate = true, door = null, on = door)
        // before the page's first frame, so it opens where you left it
        if (at != null && !settings.showPreview) scroll.doOnPreDraw { scroll.scrollTo(0, at) }
    }

    /** The row that brought you to the page you're on (its tab, door and name): B goes back to it once. Any other way on forgets it. */
    private var cameFrom: Triple<Int, String?, String>? = null
    private var rebuilding = false
    private var slideFrom = 1

    /**
     * Shows a tab, or the page behind one of its [door]s. A page rebuilt in place (a setting changed) keeps the door it's behind.
     * The highlight goes straight to the row named [on], or else to [focusIndex]: never to one row and then another, since
     * the first one's ring would be seen fading out (Emre, 25 Dec 2026: "that jumping I don't like").
     */
    private fun showPage(index: Int, focusIndex: Int, animate: Boolean, door: String? = if (index == currentPage) currentDoor else null, on: String? = null) {
        rebuilding = true
        val onTabs = tabs.hasFocus()          // asked first: taking the old rows away can hand the focus to the tabs
        val behind = door?.let { sectionsOf(index, it) }
        val sections = behind ?: sectionsOf(index)!!
        val opened = door.takeIf { behind != null }
        if (index != currentPage || opened != currentDoor) { atMystery = false; clue = 0; lastSwap = null; putBack = null; cameFrom = null; leftAt = null }
        currentPage = index
        currentDoor = opened
        tabs.select(index)
        // Look opened: the new themes have been seen, the sign goes
        if (index in tabs.marks) {
            tabs.marks = tabs.marks - index
            // Buttons' own spark stays on its Your buttons row until that row has been visited
            if (index == lookIndex) { settings = settings.copy(secretNew = false); settings.save(this) }
            else if (index == soundIndex) { settings = settings.copy(secretSoundNew = false); settings.save(this) }
        }
        content.removeAllViews()

        // Buttons names the controller in hand, above its picture
        buttonsHeader = null
        if (opened == null && index == buttonsIndex && !controls.remote) {
            buttonsHeader = PageHeader(this, buttonsTitle())
                .also { content.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)) }
        }
        placeGuidePicture(index, animate)
        val rows = mutableListOf<SettingRow>()
        val starts = mutableListOf<Int>()
        sections.forEach { section ->
            if (section.top != null) content.addView(section.top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            else if (section.title.isNotEmpty()) content.addView(SectionHeader(this, section.title))
            else content.addView(View(this), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(Design.SPACE_XL)))
            starts += rows.size
            val card = SettingsCard(this)
            section.rows.forEach { row ->
                row.id = View.generateViewId()
                card.addRow(row)
                rows += row
            }
            content.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        // Up on the first row / Down on the last stays put instead of leaving the page
        rows.firstOrNull()?.let { it.nextFocusUpId = tabs.id }
        rows.lastOrNull()?.let { it.nextFocusDownId = it.id }
        focusableRows = rows
        sectionStarts = starts
        if (settings.showPreview && scroll.height > 0 && shortWithKeyboard()) rows.forEach { (it as? SettingRow)?.compact = true }

        if (animate) scroll.scrollTo(0, 0)
        muteSystemSounds(content)
        // Moving through the tabs (a remote): the focus stays on them; otherwise the page's row takes it
        if (!onTabs || on != null) {
            (rows.firstOrNull { it.rowTitle == on } ?: rows.getOrNull(focusIndex.coerceIn(0, rows.lastIndex.coerceAtLeast(0))))?.requestFocus()
            content.jumpDrawablesToCurrentState()          // its ring is there in the page's first frame
        }
        rebuilding = false
        refreshControlBar()
        // Keyboard up: the new page's row sits above it too (once the page has its size)
        if (settings.showPreview && !sliding) scroll.post { placeFocused(animate = false) }

        if (animate) {
            // The new page comes up from 40 %, never from blank, so moving through tabs quickly doesn't flash dark
            // between them (Emre, 8 Nov: changing tabs was a strain on the eyes); a change mid-way picks up from there
            content.animate().cancel()
            content.alpha = PAGE_FROM_ALPHA
            content.translationX = px(8f * slideFrom).toFloat()
            content.animate().alpha(1f).translationX(0f).setDuration(Design.MOTION_PAGE)
                .setInterpolator(Design.EASE_OUT).start()
        } else { content.animate().cancel(); content.alpha = 1f; content.translationX = 0f }
    }

    /**
     * For the words under the picture. Someone who reads with Android's larger text gets it here as well, but beside the page
     * only as large as the height allows: else the words push the picture out of its own column. The rows keep the full size.
     */
    private val wordsContext: android.content.Context by lazy {
        val asked = resources.configuration.fontScale
        val most = 1f + ((resources.configuration.screenHeightDp - WORDS_PLAIN_BELOW_DP) / WORDS_GROW_DP).coerceAtLeast(0f)
        if (!wideScreen || asked <= most) this else android.view.ContextThemeWrapper(this, 0).also {
            it.applyOverrideConfiguration(android.content.res.Configuration().apply { fontScale = most })
            it.theme.setTo(theme)
        }
    }

    /** The picture's room: under the tabs, and as far from the line beside the page as from the screen's edge, where the tabs end too. */
    private fun LinearLayout.padPicture(tabs: Int) = setPadding(px(Design.SPACE_XS), tabs + px(Design.SPACE_L), px(Design.SPACE_L), px(Design.SPACE_L))

    /**
     * The Button guide's picture: beside the page on wide screens (it stays put while the rows
     * scroll), at the top of the page on narrow ones. Other pages get the full width back.
     */
    private fun placeGuidePicture(index: Int, animate: Boolean) {
        (pictureBlock.parent as? ViewGroup)?.removeView(pictureBlock)
        val onGuide = index == buttonsIndex
        val beside = onGuide && wideScreen
        picturePanel.visibility = if (beside) View.VISIBLE else View.GONE
        // The words under the picture need room too: the block measures them first (roomBelowPx)
        // On a screen with more room than the Odin the picture grows with it, by the tour's own rule, so it never
        // looks lost on a big screen (a vertical handheld on a 1080p screen at a small display size was tiny)
        val grow = TourScale.of(resources.configuration)
        guidePicture.maxHeightDp = grow * if (beside) PICTURE_DEVICE_DP else if (controls.kind == DeviceKind.DUAL && currentDoor == YOUR_CONTROLLER) PICTURE_NARROW_DUAL_DP else PICTURE_NARROW_DP
        // One rule: the pages about buttons are close to them, the one where you choose the device shows all of it. It glides between the two and else stays put
        if (onGuide) guidePicture.goClose(DevicePicture.closeUps && currentDoor != YOUR_CONTROLLER, glide = beside && animate)
        guidePicture.tallBoost = beside   // beside the page a tall picture (vertical) may grow, as far as the room above its words allows
        pictureOnStage = beside
        guidePicture.held = emptySet(); guidePicture.holding = emptySet(); guidePicture.stickSway = emptyMap(); guidePicture.stickPush = emptyMap()
        refreshPictureCaption(index)
        if (beside) picturePanel.addView(pictureBlock, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // (behind a door on a short screen the page starts with its rows: the picture is on the tab)
        else if (onGuide && (currentDoor == null || resources.configuration.screenHeightDp >= PICTURE_IN_DOOR_MIN_DP)) content.addView(pictureBlock, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = px(Design.SPACE_L)
        })
        // The page column narrows to make room for the picture, and widens again without it
        val side = px(Design.SPACE_XL)
        val available = resources.displayMetrics.widthPixels - (if (beside) px(pictureColumnDp) else 0)
        content.layoutParams = (content.layoutParams as FrameLayout.LayoutParams).apply {
            width = minOf(available - 2 * side, px(MAX_CONTENT_WIDTH))
        }
        scroll.translationX = if (beside) sheetProgress * px(pictureColumnDp) / 2f else 0f
    }

    /** The picture answers to the row you're on (OnPicture). A demo that is already running for the same setting goes on. */
    private fun answerOnPicture(row: SettingRow?) {
        val a = row?.onPicture?.invoke() ?: OnPicture()
        guidePicture.answer(a)
        if (::demoTv.isInitialized) demoTv.visibility = if (controls.kind.screen != DeviceKind.Screen.BESIDE) View.GONE else if (a.demo != null) View.VISIBLE else View.INVISIBLE   // no room kept for a TV that never comes
        wordsUnderPicture()
    }
    /** The words under the picture show unless something else has their place: a job's lines, the test's, or the small TV. */
    private fun wordsUnderPicture() { if (::demoTv.isInitialized) pictureWords.visibility = if (testing || demoTv.visibility == View.VISIBLE || jobLines.visibility == View.VISIBLE) View.INVISIBLE else View.VISIBLE }
    /** The demo for a setting: the same one while nothing about it changed, so coming back to a row, or a redraw, doesn't start it over. */
    private fun demo(what: ScreenDemo.What, by: String): ScreenDemo {
        val stick = by != "D-pad"; val d = if (stick) Design.stickDelay(settings.stickSpeed) else Design.dpadDelay(settings.dpadSpeed)
        val e = if (stick) Design.stickRepeat(settings.stickSpeed) else Design.dpadRepeat(settings.dpadSpeed)
        val small = controls.kind.screen == DeviceKind.Screen.OWN_SMALL
        return lastDemo?.takeIf { it.what == what && it.by == by && it.delay == d && it.every == e && it.small == small } ?: ScreenDemo(what, d, e, by, small).also { lastDemo = it }
    }
    private var lastDemo: ScreenDemo? = null
    /** Every button on this picture, softly ringed: "any of these". */
    private fun everyButton() = OnPicture(ring = if (controls.remote) setOf("A", "B") + OnPicture.ARROWS else OnPicture.ALL.filter { controls.sticks || it !in OnPicture.STICKS }.toSet() + OnPicture.ARROWS)
    private fun faceButtons() = OnPicture(lit = OnPicture.FACES)
    /** The buttons whose job was moved are lit, the others ringed. */
    private fun jobsOnPicture(): OnPicture {
        val map = settings.jobMapFor(JobHints.controller)
        val moved = Job.MAPPABLE.filter { map.buttonFor(it) != it.defaultButton }.flatMap { DevicePicture.keysIn(t(it)) }.toSet()
        return OnPicture(lit = moved, ring = everyButton().ring - moved - OnPicture.ARROWS)
    }
    /** The buttons the keys carry a hint of, as Button hints stands: with All, holding Shift adds its tips. */
    private fun hintsOnPicture() = if (!settings.showHints) OnPicture.nothing("off: no key shows a button") else {
        val keys = listOf(Job.SPACE, Job.DELETE, Job.ENTER, Job.SYMBOLS, Job.SHIFT).flatMap { DevicePicture.keysIn(t(it)) }.toSet()
        OnPicture(lit = keys, holding = if (settings.comboHints) DevicePicture.keysIn(t(Job.SHIFT)) else emptySet()) }
    private val notHere = OnPicture.nothing("this handheld hasn't got that part")

    private fun refreshGuidePicture() {
        guidePicture.accent = settings.activeAccent
        guidePicture.show(controls.kind, settings.shownButtonStyle, controls.sticks)
        if (!testing) answerOnPicture(currentFocus as? SettingRow)
    }

    // =====================================================================
    // KEYBOARD PREVIEW: a solid panel that slides up over the bottom of the page
    // (like a real keyboard appearing), while the page scrolls the row you're on into view.
    //
    // Nothing is re-measured or re-laid-out while it moves: the panel is laid out once at full
    // size and only slides (a translation), and the page only scrolls. Resizing views every
    // frame is what made quick presses ghost and jump. This is how Android's own keyboard
    // animation and bottom sheets do it. A second press turns round from wherever it is.
    // =====================================================================
    private var sheetAnim: ValueAnimator? = null
    /** True while the keyboard slides in or out. */
    private var sliding = false
    /** 0 = hidden, 1 = fully up. Also halfway through a slide. */
    private var sheetProgress = 0f

    /** The panel's full height (keyboard plus the soft fade above it), even before it's laid out. */
    private fun sheetFullHeight(): Int {
        if (sheet.height > 0) return sheet.height
        sheet.measure(View.MeasureSpec.makeMeasureSpec(dock.width.coerceAtLeast(1), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        return sheet.measuredHeight
    }

    /** Room below the last row, so every row can scroll up above the keyboard. */
    private fun setPageRoom(px: Int) {
        val column = scroll.getChildAt(0) ?: return
        if (column.paddingBottom != px) column.setPadding(column.paddingLeft, column.paddingTop, column.paddingRight, px)
    }

    /**
     * Puts the panel where [p] says. The keyboard is always shown at its real size; the tabs slide
     * up out of the way instead, giving the page their room (L1 and R1 still switch sections, and
     * the control bar names the one you're in). Cheap: no layout, only moves.
     */
    private fun applySheet(p: Float) {
        sheetProgress = p
        val full = sheetFullHeight()
        sheet.translationY = (1f - p) * full
        // With the keyboard up the tabs fold into a slim line of bars (TabBar.collapse) as the bar slides up,
        // leaving just that line and its soft edge in view. One movement, one element: nothing appears from
        // behind anything. While the tabs have the focus (a remote moving through them) they stay whole.
        val fold = if (tabs.hasFocus()) 0f else p
        tabs.collapse = fold
        topBar.translationY = -fold * (tabs.height - tabs.foldedHeightPx)
        bottomFade.alpha = 1f - p
        // The Button guide's picture keeps to the space above the keyboard, and fades as the keyboard takes it
        picturePanel.translationY = -p * full / 2f
        picturePanel.alpha = (1f - p * 1.6f).coerceIn(0f, 1f)
        // ...and the page glides to the middle of the screen, so no empty half is left behind (audit, 28 Oct 2026)
        scroll.translationX = if (picturePanel.visibility == View.VISIBLE) p * px(pictureColumnDp) / 2f else 0f
    }

    /**
     * Where the page scrolls so the focused row sits whole in the middle of the space above the
     * keyboard (the tabs are out of the way then). A row taller than all of that space keeps its
     * bottom, where its switch, chips or slider are, in view. Null when nothing is focused.
     */
    private fun keyboardTarget(maxScroll: Int): Int? {
        val rect = focusedRect() ?: return null
        rect.offset(0, scroll.paddingTop)                       // page coordinates -> the scroll's
        return fit(rect, top = px(TabBar.FOLDED_DP + EDGE_FADE_DP), bottom = scroll.height - sheetFullHeight(), maxScroll = maxScroll, fade = px(EDGE_FADE_DP))
    }

    /** A screen too short for whole rows above the keyboard: rows hide their hints while it's open. */
    private fun shortWithKeyboard(): Boolean =
        scroll.height - sheetFullHeight() - px(TabBar.FOLDED_DP + EDGE_FADE_DP) < px(COMPACT_ROOM_DP)

    /** Hints in or out on every row of the page, then lays the page out at once, so the next scroll target is right. */
    private fun compactRows(on: Boolean) {
        var changed = false
        focusableRows.forEach { r -> (r as? SettingRow)?.let { if (it.compact != on) { it.compact = on; changed = true } } }
        if (!changed || scroll.width == 0) return
        scroll.measure(View.MeasureSpec.makeMeasureSpec(scroll.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(scroll.height, View.MeasureSpec.EXACTLY))
        scroll.layout(scroll.left, scroll.top, scroll.right, scroll.bottom)
    }

    /** One animation moves the panel, the tabs and the page together, from wherever they are. */
    private fun animateSheet(p1: Float, scroll1: Int, ms: Long, end: (() -> Unit)? = null) {
        sheetAnim?.let { it.removeAllListeners(); it.cancel() }
        // Stop any scroll still gliding, so only this moves the page. The zero-speed fling replaces
        // the glide, and computeScroll uses it up at once (else it would fire afterwards: a jump)
        scroll.fling(0)
        scroll.computeScroll()
        val p0 = sheetProgress
        val s0 = scroll.scrollY
        sheetAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = Design.EASE_STANDARD
            addUpdateListener {
                val f = it.animatedValue as Float
                applySheet(p0 + (p1 - p0) * f)
                scroll.scrollTo(0, (s0 + (scroll1 - s0) * f).roundToInt())
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (sheetAnim !== animation) return
                    sheetAnim = null
                    end?.invoke()
                }
            })
            start()
        }
    }

    /** L3 with the keyboard up: the next size, saved, with the Size row showing it (normal -> large -> largest -> normal). */
    private fun cycleSizeHere() {
        val next = (settings.sizeLevel + 1) % 3                          // Normal, Large, Largest (the Size row)
        if (next == 0) feedback.off() else feedback.on()
        update(settings.copy(sizeLevel = next))
        if (currentPage == keyboardIndex) {
            val focused = focusableRows.indexOfFirst { it.hasFocus() }.coerceAtLeast(0)
            showPage(currentPage, focusIndex = focused, animate = false)
        }
    }

    /** [heard]: part of something else that has its own sound (Find opening, the button test), so it stays silent. */
    private fun togglePreview() = togglePreview(heard = false)
    private fun togglePreview(heard: Boolean) {
        val show = !settings.showPreview
        if (!heard) { if (show) feedback.on() else feedback.off() }
        settings = settings.copy(showPreview = show)
        settings.save(this)
        refreshControlBar()

        val full = sheetFullHeight()
        sheet.visibility = View.VISIBLE
        // Hints step aside (or come back) first, so every position below is worked out on the final layout
        compactRows(show && shortWithKeyboard())
        val column = scroll.getChildAt(0) ?: return
        val contentHeight = column.height - column.paddingBottom       // the page without the keyboard room
        val pad = scroll.paddingTop
        // A shorter trip takes less time, so turning round mid-slide feels as quick as it looks
        val ms = (Design.MOTION_PANEL * kotlin.math.abs((if (show) 1f else 0f) - sheetProgress).coerceIn(0.35f, 1f)).toLong()
        sliding = true
        if (show) {
            setPageRoom(full)
            val target = keyboardTarget(maxScroll = contentHeight + full + pad - scroll.height) ?: scroll.scrollY
            animateSheet(1f, target, ms) {
                sliding = false
                // The room below the page exists now: settle exactly (a scroll can't go past the old end)
                scroll.post { placeFocused(animate = false) }
            }
        } else {
            // The tabs come back and the page gets its room back: keep the row you're on in view, just enough
            val fade = px(Design.SPACE_XL)
            var target = scroll.scrollY
            focusedRect()?.let { rect ->
                rect.offset(0, pad)
                target = target.coerceAtMost(rect.top - pad - fade).coerceAtLeast(rect.bottom - scroll.height + fade)
            }
            target = target.coerceIn(0, (contentHeight + pad - scroll.height).coerceAtLeast(0))
            animateSheet(0f, target, ms) {
                sliding = false
                sheet.visibility = View.INVISIBLE
                setPageRoom(0)
            }
        }
    }

    /** Keyboard up: the focused row goes to the middle of the space above it. */
    private fun placeFocused(animate: Boolean) {
        if (!settings.showPreview || sliding) return
        val column = scroll.getChildAt(0) ?: return
        val target = keyboardTarget(maxScroll = column.height + scroll.paddingTop - scroll.height) ?: return
        if (animate) animateSheet(1f, target, Design.MOTION_CONTROL)
        else {
            sheetAnim?.let { it.removeAllListeners(); it.cancel() }
            sheetAnim = null
            applySheet(1f)
            scroll.scrollTo(0, target)
        }
    }

    /**
     * For the checks: how much of the focused row is hidden under the tabs, the soft fades or the
     * screen's edge, in pixels (0 when it shows whole). Only without the keyboard preview.
     */
    internal fun focusedRowHiddenPx(): Int {
        val rect = focusedRect() ?: return 0
        rect.offset(0, scroll.paddingTop)                    // the page starts below the tabs
        val fade = px(EDGE_FADE_DP)
        val top = scroll.scrollY + scroll.paddingTop + fade
        val bottom = scroll.scrollY + scroll.height - fade
        if (rect.height() > bottom - top) return 0
        // At the very top the page is as it opened: its first card starts right under the tabs
        return maxOf(0, if (scroll.scrollY == 0) 0 else top - rect.top, rect.bottom - bottom)
    }

    /** The focused row, in page coordinates. */
    private fun focusedRect(): Rect? {
        val focused = currentFocus ?: window.decorView.findFocus() ?: return null
        val column = scroll.getChildAt(0) as? ViewGroup ?: return null
        val rect = Rect()
        focused.getDrawingRect(rect)
        return runCatching { column.offsetDescendantRectToMyCoords(focused, rect); rect }.getOrNull()
    }

    /**
     * The scroll position that shows [rect] whole, centred between [top] and [bottom] (on screen,
     * relative to the page's top edge). A row taller than even that space keeps its bottom, where
     * its switch, chips or slider are, in view.
     */
    private fun fit(rect: Rect, top: Int, bottom: Int, maxScroll: Int, fade: Int = 0): Int {
        val target = when {
            rect.height() <= bottom - top -> rect.centerY() - (top + bottom) / 2
            rect.height() <= bottom - (top - fade) -> rect.top - (top - fade)    // whole, using the soft edge: flush under the tabs
            else -> rect.bottom - bottom
        }
        return target.coerceIn(0, maxScroll.coerceAtLeast(0))
    }

    // =====================================================================
    // CONTROLLER
    // =====================================================================
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val first = event.repeatCount == 0
        when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_L1 -> if (first) { slideFrom = -1; switchPage((currentPage - 1 + pages.size) % pages.size) }
            KeyEvent.KEYCODE_BUTTON_R1 -> if (first) { slideFrom = 1; switchPage((currentPage + 1) % pages.size) }
            KeyEvent.KEYCODE_BUTTON_Y -> if (first) togglePreview()
            KeyEvent.KEYCODE_BUTTON_X -> if (first) movedRow()?.let { putJobBack(it) }
            KeyEvent.KEYCODE_BUTTON_START -> if (first) openFind()
            // (unless the same pull has come in as an axis already: one pull, one jump, however slow)
            KeyEvent.KEYCODE_BUTTON_L2 -> if (first) { keyLt = true; if (!jumpLt) jumpSection(-1) }
            KeyEvent.KEYCODE_BUTTON_R2 -> if (first) { keyRt = true; if (!jumpRt) jumpSection(1) }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (first) goBack()
            // The left stick resizes the keyboard shown here, as it does in an app (Emre, 5 Nov: it did nothing here)
            KeyEvent.KEYCODE_BUTTON_THUMBL -> if (first && settings.showPreview) cycleSizeHere()
            in UNUSED_PAD_KEYS -> Unit          // taken, so Android doesn't turn it into an A press
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        if (keyCode in UNUSED_PAD_KEYS) true else super.onKeyUp(keyCode, event)

    /**
     * Up from the first row goes to the tabs (how a remote switches sections). The page's scroll
     * view would otherwise take the key and only look for a row inside the page.
     */
    override fun dispatchKeyEvent(raw: KeyEvent): Boolean {
        if (raw.action == KeyEvent.ACTION_DOWN) feedback.pressed()          // held and repeating counts each time: every step ticks
        else if (raw.keyCode == KeyEvent.KEYCODE_BUTTON_L2) keyLt = false
        else if (raw.keyCode == KeyEvent.KEYCODE_BUTTON_R2) keyRt = false
        // Face buttons by position, before anything else sees them (FaceButtons)
        // The button setup reads every press as it arrives, before anything turns it into a job
        if (setup != null) return setupKey(raw)
        mappingKey(raw)?.let { return it }
        if (FaceSetup.isFace(raw.keyCode) && raw.action == KeyEvent.ACTION_DOWN) lastFaceDevice = raw.deviceId
        val event = FaceButtons.event(raw)
        // Another controller was picked up: the Buttons tab says whose buttons these are
        buttonsHeader?.let { h -> buttonsTitle().let { t -> if (h.title != t) h.rename(t) } }
        if (testing && testKey(event)) return true
        if (finding) { findKey(event); return true }
        if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP && event.action == KeyEvent.ACTION_DOWN &&
            focusableRows.firstOrNull()?.hasFocus() == true) {
            tabs.requestFocus()
            return true
        }
        return super.dispatchKeyEvent(event) || moveHighlight(event)
    }

    /**
     * The D-pad where no view takes it: a page too short to scroll, or down from the tabs. Android would move the
     * highlight there itself, with a click of its own on top of Inlay's tick (it ignores muteSystemSounds for this one).
     */
    private fun moveHighlight(event: KeyEvent): Boolean {
        val dir = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> View.FOCUS_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> View.FOCUS_DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> View.FOCUS_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> View.FOCUS_RIGHT
            else -> return false
        }
        if (event.action != KeyEvent.ACTION_DOWN || !event.hasNoModifiers()) return false
        val from = window.decorView.findFocus() ?: return false          // nothing lit yet: Android picks the first, silently
        from.focusSearch(dir)?.takeIf { it !== from }?.requestFocus(dir)
        return true
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) feedback.pressed()
        return super.dispatchTouchEvent(event)
    }

    private var closing = false

    // ---- Find a setting (Start) -------------------------------------------------------------------------
    // Two ways to use it: typing (keyboard up; the buttons work as on the keyboard, Y is space) and browsing (keyboard
    // down, the D-pad goes through the matches; Y brings the keyboard back). B goes back one step: typing -> browsing -> closed.
    private var finding = false
    private var findBrowsing = false
    private var findQuery = ""
    private var findEntries: List<SettingsFind.Entry> = emptyList()
    private var keyboardBeforeFind = false
    private var findHat = 0 to 0

    /** Every row Find can go to, on every tab (built fresh each time, so it matches what's switched on). */
    internal fun findIndex(): List<SettingsFind.Entry> = pages.indices.flatMap { i ->
        fun entries(sections: List<Section>, door: DoorRow?) = sections.flatMap { s -> s.rows.map { it to s.title } }.mapIndexedNotNull { at, (row, group) ->
            if (!SettingsFind.searchable(row)) null
            else SettingsFind.Entry(i, at, row.rowTitle, listOfNotNull(pages[i].title, door?.rowTitle).joinToString(" › "),
                "${row.rowHint} ${row.findText} $group".trim(), guide = row is GuideRow, door = door?.rowTitle, isDoor = row is DoorRow,
                sign = row.sign ?: door?.sign ?: pages[i].sign)
        }
        val tab = sectionsOf(i)!!
        entries(tab, null) + doorsIn(tab).flatMap { d -> entries(d.build().filter { it.rows.isNotEmpty() }, d) }
    }.let { all ->
        // Shown only for a vertical handheld, but still found: it goes to the choice that brings it up, and says so
        if (controls.remote || all.any { it.title == STICKS_ROW }) all
        else all + all.first { it.title == HOLDING_ROW }.let { it.copy(title = STICKS_ROW, where = "Pick Vertical first: ${it.where}") }
    }

    /** [heard]: opened from a row, whose own sound says it. */
    private fun openFind() = openFind(heard = false)
    private fun openFind(heard: Boolean) {
        if (finding || controls.remote) return
        if (!heard) feedback.on()
        finding = true; findBrowsing = false; findQuery = ""
        findEntries = findIndex()
        keyboardBeforeFind = settings.showPreview
        preview.applySettings(previewSettings().forControls(controls))           // English while finding
        if (!settings.showPreview) togglePreview(heard = true)
        preview.listener = object : KeyGridView.Listener {
            override fun onText(text: String) = findType(findQuery + text)
            override fun onDelete() = findType(findQuery.dropLast(1))
            override fun onEnter() = findGo()
            override fun onTool(tool: Tool) {}
            override fun onClip(index: Int) {}
            // Accents: the keyboard swaps the letter it just typed for the one you pick (it used to say no, so the
            // accents closed as soon as they opened: Emre, 6 Nov)
            override fun onReplaceLast(expected: String, replacement: String): Boolean {
                if (!findQuery.endsWith(expected)) return false
                findType(findQuery.dropLast(expected.length) + replacement); return true
            }
        }
        findPanel.field.typing = true
        findPanel.chips = true
        sizeFindPanel()
        findType("")
        findPanel.alpha = 0f; findPanel.visibility = View.VISIBLE
        findPanel.animate().alpha(1f).setDuration(Design.MOTION_FADE).start()
        scroll.animate().alpha(0f).setDuration(Design.MOTION_FADE).start()          // the page steps back while you search
        picturePanel.animate().alpha(0f).setDuration(Design.MOTION_FADE).start()
        refreshControlBar()
    }

    /** The panel covers everything above the keyboard (or the whole page while browsing). */
    private fun sizeFindPanel() {
        val room = (dock.height - if (findBrowsing) 0 else sheetFullHeight()).coerceAtLeast(0)
        findPanel.layoutParams = findPanel.layoutParams.apply { height = room }
        findPanel.fit(room)
    }

    /** As many matches as fit: above the keyboard while typing (at least one), more while browsing (at most eight). */
    private fun findRoom() = if (!findBrowsing) findPanel.chipsThatFit(dock.width) else ((dock.height - px(110f)) / px(44f)).coerceIn(3, 8)

    private fun findType(q: String, keepPick: Boolean = false) {
        findQuery = q
        findPanel.show(q, SettingsFind.search(findEntries, q, findRoom()), keepPick)
    }

    /** Keyboard down to browse the matches, or up again to type. */
    private fun findBrowse(browse: Boolean) {
        if (findBrowsing == browse) return
        findBrowsing = browse
        if (browse) feedback.off() else feedback.on()
        stopFindNav()
        if (settings.showPreview == browse) togglePreview(heard = true)
        findPanel.field.typing = !browse
        findPanel.chips = !browse
        sizeFindPanel()
        findType(findQuery, keepPick = true)
        refreshControlBar()
    }

    /** The press that closes it makes the sound (back, or going to a match), before this. */
    private fun closeFind(thenShow: Boolean = keyboardBeforeFind) {
        if (!finding) return
        finding = false; findBrowsing = false
        stopFindNav()
        preview.applySettings(previewSettings().forControls(controls))           // your languages again
        preview.listener = null
        preview.setHeldShift(false); preview.resetShift(); preview.resetLayer(); preview.cancelAccents()
        findPanel.animate().alpha(0f).setDuration(Design.MOTION_FADE).withEndAction { findPanel.visibility = View.GONE }.start()
        scroll.animate().alpha(1f).setDuration(Design.MOTION_FADE).start()
        picturePanel.animate().alpha(1f).setDuration(Design.MOTION_FADE).start()
        if (settings.showPreview != thenShow) togglePreview(heard = true)
        refreshControlBar()
    }

    /**
     * Goes to the match that's picked: its tab, then the page glides (eased, not a jump) until the row sits in the
     * middle of the view, and the row lights up softly in your colour, holds, and fades.
     */
    private fun findGo() {
        val e = findPanel.results.getOrNull(findPanel.picked) ?: return
        feedback.confirm()
        closeFind()
        goTo(e)
    }

    /** Opened at a row by name (the keyboard's microphone with no voice app: "Voice typing"). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_GO_TO)?.let { goToNamed(it) }
    }

    private fun goToNamed(title: String) {
        val e = findIndex().firstOrNull { it.title == title } ?: return
        scroll.post { goTo(e) }
    }

    private fun goTo(e: SettingsFind.Entry) {
        cameFrom = null
        slideFrom = if (e.page > currentPage || e.page == currentPage && e.door != null) 1 else -1
        showPage(e.page, focusIndex = e.row, animate = e.page != currentPage || e.door != currentDoor, door = e.door)
        scroll.postDelayed({
            if (currentPage != e.page || currentDoor != e.door) return@postDelayed          // gone on already
            val row = focusableRows.getOrNull(e.row) ?: return@postDelayed
            // Opened from the keyboard's microphone the window may still think it's being touched: the row takes the
            // highlight either way, so it's lit and one A away
            if (!row.requestFocus()) row.requestFocusFromTouch()
            if (!settings.showPreview) focusedRect()?.let { r ->
                val max = ((scroll.getChildAt(0)?.height ?: 0) + scroll.paddingTop - scroll.height).coerceAtLeast(0)
                val to = (r.centerY() + scroll.paddingTop - (scroll.paddingTop + scroll.height) / 2).coerceIn(0, max)
                val from = scroll.scrollY
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = FIND_GLIDE_MS; interpolator = Design.EASE_STANDARD
                    addUpdateListener { scroll.scrollTo(0, (from + (to - from) * (it.animatedValue as Float)).roundToInt()) }
                    addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: android.animation.Animator) { row.flash() }
                    })
                    start()
                }
            } else { placeFocused(animate = true); row.flash() }
        }, maxOf(Design.MOTION_PAGE, Design.MOTION_PANEL) + FIND_SETTLE_MS)
    }

    private fun findKey(event: KeyEvent) {
        val down = event.action == KeyEvent.ACTION_DOWN
        val first = down && event.repeatCount == 0
        if (findBrowsing) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> if (down && findPanel.pick(-1)) feedback.move()
                KeyEvent.KEYCODE_DPAD_DOWN -> if (down && findPanel.pick(1)) feedback.move()
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BUTTON_START -> if (first) findGo()
                KeyEvent.KEYCODE_BUTTON_Y -> if (first) findBrowse(false)
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (first) { feedback.back(); closeFind() }
            }
            return
        }
        when (event.keyCode) {
            // Held, it repeats at the keyboard's own pace (it used to move once and stop: Emre, 6 Nov)
            KeyEvent.KEYCODE_DPAD_UP -> findNav(0, -1, down, first)
            KeyEvent.KEYCODE_DPAD_DOWN -> findNav(0, 1, down, first)
            KeyEvent.KEYCODE_DPAD_LEFT -> findNav(-1, 0, down, first)
            KeyEvent.KEYCODE_DPAD_RIGHT -> findNav(1, 0, down, first)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER -> if (first) preview.pressA() else if (!down) preview.releaseA()
            KeyEvent.KEYCODE_BUTTON_X -> if (down) { feedback.delete(); findType(findQuery.dropLast(1)) }
            KeyEvent.KEYCODE_BUTTON_R2 -> preview.setHeldShift(down)
            KeyEvent.KEYCODE_BUTTON_L2 -> if (first && !findLt) preview.toggleLayer()        // (one pull, sent as a button and as an axis)
            KeyEvent.KEYCODE_BUTTON_L1 -> if (first && findPanel.pick(-1)) feedback.move()
            KeyEvent.KEYCODE_BUTTON_R1 -> if (first && findPanel.pick(1)) feedback.move()
            KeyEvent.KEYCODE_BUTTON_START -> if (first) findGo()
            // While typing, the buttons do what they do on the keyboard: Y is space (Emre, 5 Nov), and B hides the
            // keyboard, as it does everywhere you type, so the matches can be browsed with the D-pad
            KeyEvent.KEYCODE_BUTTON_Y -> if (first) { feedback.space(); findType("$findQuery ") }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (first) findBrowse(true)
        }
    }

    private val findRepeater by lazy { Repeater(android.os.Handler(mainLooper)) }
    private var findNavAt = 0 to 0
    /** One move now, then repeats while held; let go (or another direction) stops it. */
    private fun findNav(dx: Int, dy: Int, down: Boolean, first: Boolean) {
        if (!down) { if (findNavAt == dx to dy) stopFindNav(); return }
        if (!first && findRepeater.isRunning) return                // Android's own repeats: ours already run
        findNavAt = dx to dy
        findRepeater.start(Design.dpadDelay(settings.dpadSpeed), { Design.dpadRepeat(settings.dpadSpeed) }) { preview.moveFocus(dx, dy) }
    }
    private fun stopFindNav() { findRepeater.stop(); findNavAt = 0 to 0 }

    /** A D-pad that reports as a hat, and triggers that report as axes, while finding (every bundled sample, in order). */
    private fun findMotion(event: android.view.MotionEvent) {
        if (!event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)) return
        fun hat(v: Float) = if (v > 0.5f) 1 else if (v < -0.5f) -1 else 0
        for (i in (0 until event.historySize).map<Int, Int?> { it } + listOf(null)) {
            fun v(a: Int) = if (i == null) event.getAxisValue(a) else event.getHistoricalAxisValue(a, i)
            val now = hat(v(android.view.MotionEvent.AXIS_HAT_X)) to hat(v(android.view.MotionEvent.AXIS_HAT_Y))
            if (now != findHat) {
                if (now == (0 to 0)) stopFindNav()
                else if (findBrowsing) { if (now.second != 0 && findPanel.pick(now.second)) feedback.move() }
                else findNav(now.first, if (now.first != 0) 0 else now.second, down = true, first = true)
            }
            findHat = now
            if (findBrowsing) continue
            val rt = maxOf(v(android.view.MotionEvent.AXIS_RTRIGGER), v(android.view.MotionEvent.AXIS_GAS))
            val lt = maxOf(v(android.view.MotionEvent.AXIS_LTRIGGER), v(android.view.MotionEvent.AXIS_BRAKE))
            if (!findRt && rt > 0.45f) { findRt = true; preview.setHeldShift(true) } else if (findRt && rt < 0.3f) { findRt = false; preview.setHeldShift(false) }
            if (!findLt && lt > 0.45f) { findLt = true; if (!keyLt) preview.toggleLayer() } else if (findLt && lt < 0.3f) findLt = false
        }
    }
    private var findRt = false
    private var findLt = false

    /**
     * LT / RT: up or down one group on the page (LB / RB already change tabs), to the group's first row. From the
     * tabs, RT goes into the page. The first and last groups stay put, with no wrap, so it never surprises.
     */
    internal fun jumpSection(dir: Int) {
        // Some pads send a trigger as a button and as an axis at once: one pull, one jump (as on the keyboard)
        val now = android.os.SystemClock.uptimeMillis()
        if (dir == lastJumpDir && now - lastJumpAt < JUMP_DEDUPE_MS) return
        lastJumpDir = dir; lastJumpAt = now
        val rows = focusableRows
        if (rows.isEmpty() || sectionStarts.isEmpty()) return
        val at = rows.indexOfFirst { it.hasFocus() }
        val target = if (at < 0) (if (dir > 0) 0 else return)
        else {
            val current = sectionStarts.indexOfLast { it <= at }
            // Inside a group, LT first goes to the top of that group, as Page Up does
            if (dir < 0 && at > sectionStarts[current]) sectionStarts[current]
            else sectionStarts.getOrNull(current + dir) ?: return
        }
        feedback.pressed()                      // a trigger that comes as an axis has no key press to say so
        feedback.space()
        rows[target].requestFocus()
    }

    /** Triggers that report as axes (the Odin's), with the same press and release points as the keyboard. */
    private fun readJumpTriggers(event: android.view.MotionEvent) {
        if (!event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)) return
        fun read(i: Int?) : Pair<Float, Float> {
            fun v(a: Int) = if (i == null) event.getAxisValue(a) else event.getHistoricalAxisValue(a, i)
            return maxOf(v(android.view.MotionEvent.AXIS_LTRIGGER), v(android.view.MotionEvent.AXIS_BRAKE)) to
                maxOf(v(android.view.MotionEvent.AXIS_RTRIGGER), v(android.view.MotionEvent.AXIS_GAS))
        }
        for (i in (0 until event.historySize).map<Int, Int?> { it } + listOf(null)) {
            val (lt, rt) = read(i)
            if (!jumpLt && lt > 0.45f) { jumpLt = true; if (!keyLt) jumpSection(-1) } else if (jumpLt && lt < 0.3f) jumpLt = false
            if (!jumpRt && rt > 0.45f) { jumpRt = true; if (!keyRt) jumpSection(1) } else if (jumpRt && rt < 0.3f) jumpRt = false
        }
    }
    private var jumpLt = false
    private var jumpRt = false
    /** The triggers held down as buttons (some pads send both at once). */
    private var keyLt = false
    private var keyRt = false
    private var lastJumpDir = 0
    private var lastJumpAt = 0L

    /** Play the pack's "back" sound, then close once it has had time to ring out. */
    private fun close() {
        if (closing) return
        closing = true
        feedback.back()
        scroll.postDelayed({ finish() }, CLOSE_DELAY_MS)
    }

    /** Settings speaks with the keyboard's sound pack only, never Android's own clicks. */
    private fun muteSystemSounds(view: View) {
        view.isSoundEffectsEnabled = false
        if (view is ViewGroup) for (i in 0 until view.childCount) muteSystemSounds(view.getChildAt(i))
    }

    // =====================================================================
    // PAGES
    // =====================================================================

    /**
     * A row that waits for another setting (1.4: nothing is hidden because of a setting). It sits where it always sat,
     * quiet, with [note] saying how to unlock it; A goes to the row called [unlock]. [hint] is what it does once on.
     */
    private fun locked(title: String, hint: String, note: String, unlock: String?) =
        LockedRow(this, title, note, hint, unlock?.let { u -> { jumpToRow(u) } })

    /**
     * A goes to the setting that unlocks a quiet row, or that Help names: its tab, the page glides there, the row flashes
     * (like Find). [back]: the tab, door and row that B returns to.
     */
    private fun jumpToRow(title: String, back: Triple<Int, String?, String>? = null) {
        goTo(findIndex().firstOrNull { it.title.substringBefore(" · ") == title } ?: return)
        if (back != null) { cameFrom = back; refreshControlBar() }
    }

    private fun lookPage(): List<Section> {
        val custom = settings.accentIndex < 0
        val themeColour = settings.tone.ownHighlight
        val matched = themeColour != null && settings.themeHighlight
        val swatches = SwatchRow(this, "Highlight colour", "The selection glow, in Settings too",
            Palette.accents.map { it.second }, if (matched) -1 else settings.accentIndex,
            // A retro theme brings its own colour: "Match theme" is the first choice (picked by default), any colour after it mixes
            lead = themeColour?.let { "Match theme" to it }, leadSelected = matched,
            onLead = { update(settings.copy(themeHighlight = true)); reshowPage() }) {
            update(settings.copy(accentIndex = it, themeHighlight = false))
            if (custom || matched) reshowPage()          // the door below says whether your own colour is in use
        }
        val font = ChoiceRow(this, "Font", "Hyperlegible is the easiest to read",
            FontChoice.values().map { it.label }, settings.font.ordinal) { update(settings.copy(font = FontChoice.values()[it])) }
        return listOf(Section("", themeRows() + listOfNotNull((seeThroughRow() with Sign.SEE_THROUGH).takeIf { settings.tone.clear }, swatches with Sign.COLOUR, font with Sign.FONT,
            DoorRow("Your own colour", Sign.OWN_COLOUR, "Mix a highlight colour of your own", if (custom && !matched) "In use" else null, this::ownColourPage),
            DoorRow("Keys and highlight", Sign.KEYS, "Key shape, how the highlight looks and moves, bolder letters", null, this::keysAndHighlightPage))))
    }

    private fun ownColourPage(): List<Section> {
        val custom = settings.accentIndex < 0
        // The custom colour: three sliders, shown once "Custom" is picked (the presets stay one simple row).
        // Each slider's track shows the colours it makes with the other two as they are now.
        fun colour(h: Int = settings.customHue, st: Int = settings.customStrength, b: Int = settings.customBrightness) =
            Palette.customAccent(h, st, b)
        val customRows = mutableListOf<ColourSliderRow>()
        fun refreshTracks() = customRows.forEach { it.slider.invalidate() }
        val matched = settings.tone.ownHighlight != null && settings.themeHighlight
        val hueRow = ColourSliderRow(this, "Custom colour", "Left and right move around the colour wheel",
            settings.customHue, 359, 10, active = custom, colourAt = { colour(h = it) }) {
            update(settings.copy(accentIndex = -1, customHue = it, themeHighlight = false)); refreshTracks()
            if (!custom || matched) reshowPage()
        }
        customRows += hueRow
        if (custom) {
            customRows += ColourSliderRow(this, "Strength", "Soft to vivid", settings.customStrength, 100, 5, active = true,
                colourAt = { colour(st = it) }) { update(settings.copy(customStrength = it)); refreshTracks() }
            customRows += ColourSliderRow(this, "Brightness", "Deeper to lighter. Always light enough to read", settings.customBrightness, 100, 5,
                active = true, colourAt = { colour(b = it) }) { update(settings.copy(customBrightness = it)); refreshTracks() }
        }
        // Custom colour's three sliders: live once Custom is picked; before that, quiet rows that say what to pick first
        val colourHint = "Left and right move around the colour wheel"
        val colourRows: List<SettingRow> = when {
            matched -> listOf(
                locked("Custom colour", colourHint, "Match theme is on. Pick a colour in Highlight colour first", "Highlight colour"),
                locked("Strength", "Soft to vivid", "Pick a colour in Highlight colour first", "Highlight colour"),
                locked("Brightness", "Deeper to lighter. Always light enough to read", "Pick a colour in Highlight colour first", "Highlight colour"))
            custom -> customRows
            else -> listOf(hueRow,
                locked("Strength", "Soft to vivid", "Pick Custom colour first", "Custom colour"),
                locked("Brightness", "Deeper to lighter. Always light enough to read", "Pick Custom colour first", "Custom colour"))
        }
        return listOf(Section("", colourRows))
    }

    /** See-through belongs to the Clear theme (Inlay's own set: the retro themes have no Clear): under Theme while Clear is on, else quiet behind its door. */
    private fun seeThroughRow(): SettingRow {
        val seeThroughHint = "How much shows through. Lower reads easier"
        return when {
            settings.tone.clear -> SliderRow(this, "See-through", seeThroughHint, 0, 10, settings.seeThrough, { it.toString() }) {
                update(settings.copy(seeThrough = it))
            }
            settings.retroTheme -> locked("See-through", seeThroughHint, "Set Collection to Inlay, then pick Clear", "Collection")
            else -> locked("See-through", seeThroughHint, "Pick the Clear theme to use this", "Theme")
        }
    }

    private fun keysAndHighlightPage(): List<Section> {
        val sample = WeightSampleView(this) { settings.font }
        return listOf(
        Section("", listOfNotNull(
            ChoiceRow(this, "Key shape", "How rounded the keys are",
                KeyShape.values().map { it.label }, settings.keyShape.ordinal) {
                update(settings.copy(keyShape = KeyShape.values()[it]))
            },
            // A retro theme's own style comes first as "Match theme", like its colour and sounds
            settings.tone.ownStyle.let { own -> val lead = if (own != null) 1 else 0
                ChoiceRow(this, "Highlight style", "How the selected key is marked. Solid is simplest",
                    listOfNotNull(if (own != null) "Match theme" else null) + HighlightStyle.values().map { it.label },
                    if (own != null && settings.themeStyle) 0 else settings.highlightStyle.ordinal + lead) {
                    update(if (own != null && it == 0) settings.copy(themeStyle = true)
                        else settings.copy(highlightStyle = HighlightStyle.values()[it - lead], themeStyle = false))
                } },
            ChoiceRow(this, "Highlight motion", "Subtle traces, Fluid glides, Instant jumps",
                HighlightMotion.values().map { it.label }, settings.motion.ordinal) {
                update(settings.copy(motion = HighlightMotion.values()[it]))
            },
            SliderRow(this, "Letter weight", "How bold the letters are", 0, 10, settings.letterWeight,
                { it.toString() }, sample = sample) {
                update(settings.copy(letterWeight = it))
            },
            seeThroughRow().takeIf { !settings.tone.clear }
        ))
        )
    }

    /** Language pickers for the quick switch: "None" first, then every language. */
    private fun extraLanguageOptions() = listOf("None") + Language.values().map { it.label }
    private fun extraIndex(l: Language?) = l?.let { it.ordinal + 1 } ?: 0
    private fun extraFrom(index: Int): Language? = if (index == 0) null else Language.values()[index - 1]

    /** The words for a setting, by what you hold: a controller with sticks, one without, or a remote. */
    private fun say(sticks: String, noSticks: String = sticks, remote: String = noSticks) =
        if (controls.remote) remote else if (controls.sticks) sticks else noSticks

    /**
     * Voice typing: whether the microphone will show, and what to do if it won't. Ready (a voice app is on),
     * installed but off (A opens Android's keyboard list), or none yet (A opens FUTO Voice Input's page).
     */
    private fun voiceRow(): SettingRow {
        VoiceInput.readyName(this)?.let { return InfoRow(this, "Voice typing", "Ready. The top-row microphone uses $it") }
        VoiceInput.installedOnly(this)?.let { info ->
            val name = runCatching { info.loadLabel(packageManager).toString() }.getOrDefault("your voice app")
            return ActionRow(this, "Voice typing", "Adds a microphone. Turn on $name in Android's keyboard list") {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        }
        return ActionRow(this, "Voice typing", "Adds a microphone. Install a voice app like FUTO Voice Input (free, offline)") {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(VoiceInput.GET_URL))) }
        }
    }

    /** "All on", or how many of a door's switches are off. */
    private fun offCount(vararg on: Boolean) = on.count { !it }.let { if (it == 0) "All on" else "$it off" }

    private fun typingPage() = listOf(
        Section("", listOf(
            StepperRow(this, "Language", "For Italian, Polish and more: pick English, hold a letter",
                Language.values().map { it.label }, settings.language1.ordinal) {
                update(settings.copy(language1 = Language.values()[it], activeLanguage = 0))
            } with Sign.LANGUAGE,
            DoorRow("More languages", Sign.LANGUAGES, "Type in up to three and switch as you go",
                listOfNotNull(settings.language2, settings.language3).joinToString(", ") { it.label }.ifEmpty { "None" }, this::moreLanguagesPage)
        )),
        Section("", listOf(
            ToggleRow(this, "Word suggestions", say(
                    if (JobHints.has(Job.TAKE_SUGGESTION)) "Likely words in the top row. ${t(Job.TAKE_SUGGESTION)} takes the first" else "Likely words in the top row. Move up, press ${t(Job.TYPE)}",
                    "Likely words in the top row. Move up, press ${t(Job.TYPE)}",
                    "Likely words in the top row. Move up, press OK"),
                settings.wordSuggestions) {
                update(settings.copy(wordSuggestions = it))
            } with Sign.SUGGESTIONS,
            DoorRow("Writing help", Sign.WRITING, "Accents, capitals, full stops, learnt words", settings.run { offCount(holdAccents, autoCaps, doubleSpacePeriod, tidyPunctuation, smartKeys, learnWords) }, this::writingHelpPage),
            DoorRow("Voice, copy and paste", Sign.VOICE, "Talk instead of typing, copied text, undo", null, this::voiceAndClipboardPage)
        ))
    )

    private fun moreLanguagesPage() = listOf(
        Section("", listOf(
            StepperRow(this, "Second language", say("Switch: hold ${t(Job.SHIFT)} and press ${t(Job.SYMBOLS)}",
                    remote = "Optional. Needs a controller to switch"),
                extraLanguageOptions(), extraIndex(settings.language2)) {
                update(settings.withLanguages(extraFrom(it), settings.language3))
            },
            StepperRow(this, "Third language", "Optional. Switching goes through them in turn",
                extraLanguageOptions(), extraIndex(settings.language3)) {
                update(settings.withLanguages(settings.language2, extraFrom(it)))
            },
            if (settings.languages.size < 2) locked("Remember each app's language", "Each app reopens in its last language",
                "Add a second language first", "Second language")
            else ToggleRow(this, "Remember each app's language",
                "Each app reopens in its last language", settings.languagePerApp) {
                update(settings.copy(languagePerApp = it, languagePerAppChosen = true, appLanguages = if (it) settings.appLanguages else ""))
            },
            ToggleRow(this, "Language on the space bar", "With two or more languages. Off, it only shows after a switch",
                settings.showLanguageLabel) {
                update(settings.copy(showLanguageLabel = it))
            }
        )),
    )

    private fun writingHelpPage() = listOf(
        Section("", listOfNotNull(
            ToggleRow(this, "Hold for accents", say("Hold ${t(Job.TYPE)} for é, ñ and more. Works on . and .com too",
                    remote = "Hold OK on a letter for é, ñ, ü. OK types, Back cancels"),
                settings.holdAccents) {
                update(settings.copy(holdAccents = it))
                reshowPage()          // how long to hold comes and goes with it
            },
            // For anyone whose letters turn into accents by accident (asked for in a fork). A remote's OK keeps its own pace
            if (!settings.holdAccents || controls.remote) null
            else SliderRow(this, "Accent hold time", "How long to hold a letter before its accents open",
                0, 4, settings.accentHold, { HOLD_LABELS[it] }) {
                update(settings.copy(accentHold = it))
            },
            ToggleRow(this, "Automatic capitals", "Capitals for sentences and I. Never in addresses or passwords",
                settings.autoCaps) {
                update(settings.copy(autoCaps = it))
            },
            ToggleRow(this, "Double space for full stop", say("Press ${t(Job.SPACE)} twice to type \". \"", remote = "Press Space twice to type \". \""),
                settings.doubleSpacePeriod) {
                update(settings.copy(doubleSpacePeriod = it))
            },
            ToggleRow(this, "Tidy spaces", "Fixes \"word .\" to \"word. \"",
                settings.tidyPunctuation) {
                update(settings.copy(tidyPunctuation = it))
            },
            ToggleRow(this, "Smart keys", "Extra keys for addresses, email and numbers",
                settings.smartKeys) {
                update(settings.copy(smartKeys = it))
            }
        )),
        Section("Learnt words", listOf(
            ToggleRow(this, "Learn my words", "Your common words come first. Stays on this device",
                settings.learnWords) {
                update(settings.copy(learnWords = it))
            },
            UndoActionRow(this, "Forget my words", "Clears the words Inlay has learnt",
                "Your words are forgotten", "Press again to bring them back") {
                UserWords.forgetWithUndo(this)
            }
        )),
    )

    private fun voiceAndClipboardPage() = listOf(
        Section("Voice", listOf(
            voiceRow(),
            ToggleRow(this, "Microphone in the top row", "Opens your voice app, or brings you here", settings.voiceKey) {
                update(settings.copy(voiceKey = it))
            }
        )),
        Section("Shortcuts", listOfNotNull(
            ToggleRow(this, "Select all key", say("When off, press ${t(Job.SELECT_TEXT, 2)} instead", remote = "A top-row key that selects everything"),
                settings.selectAllButton) {
                update(settings.copy(selectAllButton = it))
            },
            if (controls.remote) null else ToggleRow(this, "Undo shortcut", "Hold ${t(Job.SHIFT)} and press ${t(Job.DELETE)} to undo",
                settings.undoCombo) {
                update(settings.copy(undoCombo = it))
            }
        )),
        Section("Clipboard", listOf(
            ToggleRow(this, "Remember copied text",
                // pins are a controller's Y; a remote has no Y (the clipboard there is paste only)
                if (Controls.of(this, settings).remote) "Your last ${Layouts.MAX_CLIP_CARDS} copies stay on this device. Copies marked as private are never kept"
                else "Last ${Layouts.MAX_CLIP_CARDS} copies, on this device. ${t(Job.SPACE)} pins one. Copies marked as private are never kept",
                settings.saveClipHistory) {
                update(settings.copy(saveClipHistory = it))
            },
            UndoActionRow(this, "Clear clipboard history", "Removes your saved copies from this device",
                "Clipboard history cleared", "Press again to bring it back") {
                ClipboardHistory.clearWithUndo(this)
            }
        )),
    )

    private fun feedbackPage() = listOf(
        Section("", listOf(
            ToggleRow(this, "Vibration", "A light buzz as you move and type", settings.vibration) {
                update(settings.copy(vibration = it))
            } with Sign.VIBRATION,
            // One row, no switch: a theme with sounds of its own starts on them (the pack says so), and picking
            // any other pack is mixing and matching. Picking the theme's own again goes back to following the theme.
            settings.tone.ownSound.let { own -> val lead = if (own != null) 1 else 0
                StepperRow(this, "Sound pack", null,
                listOfNotNull(if (own != null) "Match theme" else null) + SoundPack.listed(settings.retroUnlocked).map { it.label },
                if (own != null && settings.themeSound) 0 else SoundPack.listed(settings.retroUnlocked).indexOf(settings.soundPack).coerceAtLeast(0) + lead,
                descriptions = listOfNotNull(own?.description) + SoundPack.listed(settings.retroUnlocked).map { it.description }, silent = true,
                lead = if (settings.secretSoundRowNew) "New: three retro sound packs, one for each retro theme" else null) {
                update(if (own != null && it == 0) settings.copy(themeSound = true)
                    else settings.copy(soundPack = SoundPack.listed(settings.retroUnlocked)[it - lead], themeSound = false))
                // A short phrase in the new pack: two letters, space, a letter, Enter
                feedback.sample()
            }.apply {
                // like the Theme row: the spark waits on the row until the highlight reaches it
                newMark = settings.secretSoundRowNew
                onFound = { newMark = false; settings = settings.copy(secretSoundRowNew = false); settings.save(this@SettingsActivity) } } with Sign.SOUND_PACK },
            SliderRow(this, "Volume", "Slide to Off to mute every sound",
                0, 10, settings.soundVolume, this::offOr, silent = true) {
                val next = settings.copy(soundVolume = it)
                feedback.update(next); feedback.key()                   // heard at the new volume, before the rest is redrawn
                update(next)
            } with Sign.VOLUME,
            DoorRow("Fine-tune", Sign.FINE_TUNE,
                if (!settings.soundInSilent && Feedback.silentNow(this)) "Your device is on silent, so the sounds are muted. You can change that here"
                else "Strength, ticks, silent mode, and try them all", null, this::fineTunePage)
        ))
    )

    private fun fineTunePage() = listOf(
        Section("Vibration", listOf(
            SliderRow(this, "When moving", "A light tick for each key you pass",
                0, 10, settings.moveStrength, this::offOr, silent = true) {
                val next = settings.copy(moveStrength = it)
                feedback.update(next); feedback.move()
                update(next)
            },
            SliderRow(this, "When pressing", "A firmer tap when you type",
                0, 10, settings.pressStrength, this::offOr, silent = true) {
                val next = settings.copy(pressStrength = it)
                feedback.update(next); feedback.key()
                update(next)
            },
            ActionRow(this, "Try the vibration", "Plays a key press, a trigger and caps lock") {
                feedback.tryOut(listOf(feedback::key, feedback::on, feedback::lock))
            }
        )),
        Section("Sound", listOf(
            ToggleRow(this, "Navigation ticks", "A soft tick as the highlight moves",
                settings.moveSounds) {
                update(settings.copy(moveSounds = it))
            },
            ToggleRow(this, "Play in silent mode",
                // Muted right now by silent mode: say so here, so no sound never looks like a fault
                if (!settings.soundInSilent && Feedback.silentNow(this)) "Your device is on silent, so the sounds are muted. Turn this on to hear them"
                else "Sounds play even when your device is on silent",
                settings.soundInSilent) {
                update(settings.copy(soundInSilent = it))
            },
            ActionRow(this, "Try every sound", "Plays each one at its real volume") {
                feedback.tryOut(listOf(
                    feedback::move, feedback::key, feedback::space, feedback::delete, feedback::on,
                    feedback::off, feedback::lock, feedback::selectAll, feedback::confirm, feedback::send, feedback::back
                ))
            }
        ))
    )

    /**
     * The rows that say which buttons make a combination, and how Try your buttons names a button. Built from the job
     * map ([JobHints]), so nothing here says which button does what.
     *
     * - [all]: every row, in the old Button guide's order, for Try your buttons ([guideCheck]) to read what a press does.
     * - [combos] and [sticks]: the rows the Buttons tab shows. A single button's row is the job's own row there, so
     *   it isn't shown twice.
     */
    private class GuideRows(val all: List<GuideRow>, val combos: List<SettingRow>, val sticks: List<SettingRow>)

    private fun typingGuide(): GuideRows {
        // [combos] and [sticks] are what the Buttons tab shows: a combination that waits for a setting stays, as a quiet row
        val combos = mutableListOf<SettingRow>(); val sticks = mutableListOf<SettingRow>()
        fun combo(row: GuideRow) = row.also { combos += it }
        fun stick(row: GuideRow) = row.also { sticks += it }
        val basics = listOf(
            GuideRow(this, "${Job.TYPE.label} · the highlighted key", t(Job.TYPE)),
            GuideRow(this, "${Job.DELETE.label} · hold to speed up", t(Job.DELETE)),
            GuideRow(this, Job.SPACE.label, t(Job.SPACE)),
            GuideRow(this, "${Job.SHIFT.label} · tap twice for caps lock. On the symbols, more symbols", t(Job.SHIFT)),
            GuideRow(this, "${Job.ENTER.label} · Search · Go", t(Job.ENTER)),
            GuideRow(this, "Send, in chats where Enter makes a new line", "hold ${t(Job.ENTER)}"),
            GuideRow(this, "${Job.CLOSE.label} · the keyboard, select mode or the clipboard", t(Job.CLOSE))
        )
        val halves = if (!JobHints.twoStick) emptyList() else listOf(Job.TYPE_LEFT_HALF, Job.TYPE_RIGHT_HALF).map { GuideRow(this, it.label, t(it)) }
        val letters = mutableListOf(combo(GuideRow(this, Combo.CAPITAL.label, JobHints.t(Combo.CAPITAL))))
        if (settings.holdAccents) letters += GuideRow(this, "Accents · hold, then choose", "hold ${t(Job.TYPE)}")
        letters += combo(GuideRow(this, "${Combo.NEXT_ACCENT.label} · press again for more", JobHints.t(Combo.NEXT_ACCENT)))
        letters += GuideRow(this, if (settings.smartKeys) "${Job.SYMBOLS.label} · letters in number-only boxes" else "${Job.SYMBOLS.label} · numbers and punctuation", t(Job.SYMBOLS))
        letters += combo(GuideRow(this, Combo.QUICK_SYMBOL.label, JobHints.t(Combo.QUICK_SYMBOL)))
        if (settings.languages.size > 1)
            letters += combo(GuideRow(this, "${Combo.NEXT_LANGUAGE.label} · ${settings.languages.joinToString(" → ") { it.label }}", JobHints.t(Combo.NEXT_LANGUAGE)))
        else combos += locked(Combo.NEXT_LANGUAGE.label, "Switches to your next language", "Add a second language first", "Second language")
        val words = if (!settings.wordSuggestions) emptyList() else listOf(if (!controls.remote && JobHints.has(Job.TAKE_SUGGESTION))
            GuideRow(this, "${Job.TAKE_SUGGESTION.label} · the first suggested word", t(Job.TAKE_SUGGESTION))
            else GuideRow(this, Job.TAKE_SUGGESTION.label, "up, then ${t(Job.TYPE)}"))
        val typo = mutableListOf(
            GuideRow(this, "${Job.CURSOR_LEFT.label} and right", "${t(Job.CURSOR_LEFT)} ${t(Job.CURSOR_RIGHT)}"),
            combo(GuideRow(this, "${Combo.JUMP_WORD_LEFT.label} and right", JobHints.t(Combo.JUMP_WORD_LEFT, Combo.JUMP_WORD_RIGHT)))
        )
        if (JobHints.twoStick) {
            // The right stick has its own half to move in, so the D-pad has the text cursor
            typo += stick(GuideRow(this, "Move the highlight on each half", "its own stick") shows { OnPicture(lit = OnPicture.STICKS, sway = OnPicture.STICKS.associateWith { true }) })
            typo += stick(GuideRow(this, "Go to the start or end · a line in long text", "{DUP} {DDOWN}"))
        }
        // The right stick is fixed (its pushes aren't a job to move), so it is named by JobHints and not by a button's job
        else if (!controls.remote && !(settings.rightStick && controls.sticks)) {
            // one quiet row stands for the three: they come together with the switch that moves the cursor
            sticks += if (controls.sticks) locked("Move the cursor with the stick", "Move the text cursor, jump a word, go to the start or end",
                "Turn on Right stick moves the text cursor first", "Right stick moves the text cursor") shows { OnPicture(ring = setOf("RS")) }
            else locked("Move the cursor with the stick", "Move the text cursor, jump a word, go to the start or end",
                "Turn on My handheld has sticks first", "My handheld has sticks") shows { notHere }
        }
        if (settings.rightStick && controls.sticks && !JobHints.twoStick) {
            typo.add(1, stick(GuideRow(this, "Move the cursor with the stick", "${JobHints.RIGHT_STICK} left or right") shows { OnPicture(lit = setOf("RS"), demo = demo(ScreenDemo.What.LETTERS, "RS")) }))
            typo += stick(GuideRow(this, "Jump a word with the stick", "${t(Job.SHIFT)} + ${JobHints.RIGHT_STICK} left or right")
                shows { DevicePicture.keysIn(t(Job.SHIFT)).let { OnPicture(lit = it + "RS", holding = it, demo = demo(ScreenDemo.What.WORDS, "RS")) } })
            typo += stick(GuideRow(this, "Go to the start or end · a line in long text", "${JobHints.RIGHT_STICK} up or down") shows { OnPicture(lit = setOf("RS"), demo = demo(ScreenDemo.What.ENDS, "RS")) })
        }
        if (settings.undoCombo) typo += combo(GuideRow(this, Combo.UNDO.label, JobHints.t(Combo.UNDO)))
        else combos += locked(Combo.UNDO.label, "Undoes the last change", "Turn on Undo shortcut first", "Undo shortcut")
        val copy = listOf(
            GuideRow(this, Job.SELECT_TEXT.label, t(Job.SELECT_TEXT)),
            GuideRow(this, "Select everything", t(Job.SELECT_TEXT, 2))
        )
        val keyboard = if (!controls.remote && JobHints.has(Job.KEYBOARD_SIZE)) listOf(GuideRow(this, "${Job.KEYBOARD_SIZE.label} · Normal, Large, Largest", t(Job.KEYBOARD_SIZE))) else emptyList()
        return GuideRows(basics + halves + letters + words + typo + copy + keyboard, combos, sticks)
    }

    /** A TV remote has a ring, OK and Back: the keyboard's own keys do the rest. Shown as it always was. */
    private fun remoteGuide(): List<SettingRow> = listOf(
        GuideRow(this, "Move the highlight", "the ring"),
        GuideRow(this, "Type the highlighted key", "OK"),
        GuideRow(this, "On a letter: its accents (é, è, ê…)", "hold OK"),
        GuideRow(this, "Capitals, numbers and symbols", "Shift or ?123 key, then OK"),
        GuideRow(this, "Close the keyboard", "Back"),
        InfoRow(this, "Space, Delete and Enter are keys on the keyboard itself, so it works with any remote", "") shows { OnPicture.nothing("about the keyboard's own keys") }
    )

    /**
     * The Keyboard tab: first, since how you type shapes the rest. The three ways as picture cards, Fewer keys (it works
     * with all three), the two typing buttons when they matter, then how big the keyboard is and which keys it has.
     */
    private fun keyboardPage(): List<Section> {
        val c = controls
        val pad = JobHints.controller
        val blocked = WayToType.values().associateWith { it.blocked(this, settings, pad) }
        // Split's reason holds for Two sticks as well, so one line says it for both
        val why = blocked[WayToType.SPLIT]?.let { WayCardsRow.ONLY_NORMAL to it } ?: blocked[WayToType.TWO_STICKS]?.let { "Two sticks" to it }
        // This controller lacks the typing buttons of the layout that's picked, but has the other one's: the choice stays in reach
        val otherButtons = c.sticks && !c.remote && settings.twoStickLacks(pad) != null &&
            TwoStickPreset.values().any { settings.copy(twoStickPreset = it).twoStickLacks(pad) == null }
        val unlock = why?.second?.second ?: TWO_STICK_BUTTONS_ROW.takeIf { why != null && otherButtons && blocked[WayToType.SPLIT] == null }
        val now = WayToType.now(this, settings, pad)
        val cards = WayCardsRow(this, why?.let { (who, w) -> "$who: ${w.first}" }, now, WayToType.values().filter { blocked[it] == null },
            fewerKeys(), unlock?.let { u -> { jumpToRow(u) } }) { update(it.on(settings)) }
        // Only Normal can work here and nothing in Settings changes that (an upright phone, a small screen): no choice of three
        // to look at first, just one quiet line at the end that says why
        val onlyNormal = blocked[WayToType.SPLIT]?.takeIf { it.second == null }
        return listOf(
            Section("", listOfNotNull((cards with Sign.WAY_TO_TYPE).takeIf { onlyNormal == null }, null)
                + twoStickRows(now == WayToType.TWO_STICKS || otherButtons) + (fewerKeysRow(c) { cards.fewerKeys = fewerKeys() } with Sign.FEWER_KEYS)),
            Section("", listOfNotNull(
                ChoiceRow(this, "Keyboard size", if (!controls.remote && JobHints.has(Job.KEYBOARD_SIZE)) say("Also on the keyboard: press ${t(Job.KEYBOARD_SIZE)}") else "How big the keys are",
                    listOf("Normal", "Large", "Largest"), settings.sizeLevel.coerceIn(0, 2)) {
                    update(settings.copy(sizeLevel = it))
                } with Sign.SIZE,
                DoorRow("Keys and layout", Sign.LAYOUT, "Number row, top row, straight or classic, TV mode", settings.layout.label, this::keysAndLayoutPage),
                onlyNormal?.let { LockedRow(this, WayCardsRow.ONLY_NORMAL, it.first, "", null) with Sign.WAY_TO_TYPE }
            )),
            // Test builds only: a page to type in, so the real keyboard can be tried from here
            Section("Test build", if (!packageName.endsWith(".preview")) emptyList() else listOf(
                ActionRow(this, "Test build: type here", "Opens a page to try the keyboard on") {
                    startActivity(Intent().setClassName(this, "com.example.gridime.TypeHereActivity")) },
                ActionRow(this, "Test build: pretend chat", "Hold Enter to send. Nothing leaves this page") {
                    startActivity(Intent().setClassName(this, "com.example.gridime.ChatHereActivity")) }))
        )
    }

    private fun keysAndLayoutPage() = listOf(Section("", listOfNotNull(
                ToggleRow(this, "Number row", "A slim 1 to 0 row above the letters",
                    settings.numberRow) {
                    update(settings.copy(numberRow = it))
                },
                ChoiceRow(this, "Key layout", "Grid lines keys up in straight columns",
                    KeyLayout.values().map { it.label }, settings.layout.ordinal) {
                    update(settings.copy(layout = KeyLayout.values()[it]))
                },
                // 1.3: Words stays the default, so nobody's keyboard changes until they pick (Emre, 8 Nov)
                ChoiceRow(this, "Top row", "Words, icons or both on Select, Cut, Copy, Paste",
                    listOf("Words", "Icons", "Icons and words"), settings.toolStyle.coerceIn(0, 2)) {
                    update(settings.copy(toolStyle = it))
                },
                // Android 13 and newer draw an empty strip under keyboards (a hide arrow and a keyboard switcher)
                if (android.os.Build.VERSION.SDK_INT < FullHeight.FROM_SDK) null else ToggleRow(this, FullHeight.ROW,
                    FullHeight.hint("Hides Android's empty strip. Hold the settings key to switch keyboards"), settings.fullHeight) {
                    update(settings.copy(fullHeight = it))
                },
                ChoiceRow(this, "TV mode", "Floating keyboard, big text. Auto on TVs",
                    TvMode.values().map { it.label }, settings.tvMode.ordinal) {
                    update(settings.copy(tvMode = TvMode.values()[it]))
                }
    )))

    private fun fewerKeys() = settings.forControls(controls).leanKeys

    private fun hold(i: Int) = update(settings.copy(picture = PictureChoice.values()[i]))

    /** What you're holding (and why Automatic chose it), its icons, its sticks and D-pad, and the hints on the keys. */
    private fun yourControllerPage(): List<Section> {
        val c = controls
        return listOf(
            Section("", listOfNotNull(
                // Six names side by side need a wide screen to stay readable; anywhere else one at a time, and the picture shows it
                (if (resources.configuration.screenWidthDp >= SIX_NAMES) ChoiceRow(this, HOLDING_ROW, DevicePicture.why(this, settings.picture),
                    PictureChoice.values().map { it.label }, settings.picture.ordinal, onChange = this::hold)
                else StepperRow(this, HOLDING_ROW, DevicePicture.why(this, settings.picture),
                    PictureChoice.values().map { it.label }, settings.picture.ordinal, onChange = this::hold)) shows { OnPicture.nothing("the picture is the answer: it becomes what you pick") },
                // Only for a vertical handheld, right under the choice that brings it up
                if (c.kind != DeviceKind.VERTICAL) null
                else ToggleRow(this, STICKS_ROW,
                    "Turn on if yours has them. Most don't", c.sticks) {
                    // On Automatic a handheld Inlay knows answers for itself: your own answer is then a Vertical one, picked by you
                    val known = settings.picture == PictureChoice.AUTO && DevicePicture.knownHandheld(this) != null
                    update(settings.copy(verticalSticks = it, picture = if (known) PictureChoice.VERTICAL else settings.picture))
                } shows { if (controls.sticks) OnPicture(lit = OnPicture.STICKS) else OnPicture.nothing("off: the picture has no sticks") },
                if (!wideScreen) locked(TEST_WHERE_ROW, "How big the test gets", "Always full screen on a screen this narrow", null) shows this::everyButton
                else ChoiceRow(this, TEST_WHERE_ROW, "How big the test gets",
                    listOf("In the page", "Full screen"), if (settings.testFullScreen) 1 else 0) { update(settings.copy(testFullScreen = it == 1)) } shows this::everyButton
            ))
        )
    }

    /** Button layout (1.4): what's printed on the four buttons, which one types, and the setup by pressing. */
    private fun buttonLayoutPage(): List<Section> { val c = controls; val face = settings.face
        val names = when (settings.shownButtonStyle) { ButtonStyle.SWITCH -> listOf("B", "A"); ButtonStyle.PLAYSTATION -> listOf("Cross", "Circle"); else -> listOf("A", "B") }
        return listOf(Section("", listOfNotNull(
                // A theme with button shapes of its own (Grey brick) adds "Match theme": never chosen for you, since
                // your icons say which real button to press
                if (c.remote) null else settings.tone.look?.badges.let { themed -> val lead = if (themed != null) 1 else 0
                    ChoiceRow(this, "Button icons", "Match the labels on your buttons",
                    listOfNotNull(if (themed != null) "Match theme" else null) + ButtonStyle.values().map { it.label },
                    if (themed != null && settings.themeIcons) 0 else settings.buttonStyle.ordinal + lead) {
                    update(if (themed != null && it == 0) settings.copy(themeIcons = true)
                        else settings.copy(buttonStyle = ButtonStyle.values()[it - lead], themeIcons = false))
                } shows this::faceButtons },
                // Bottom or right. Someone who picked another pair in the setup keeps it: that's only changed there
                if (setOf(face.select, face.close) != setOf(FaceSetup.BOTTOM, FaceSetup.RIGHT)) null
                else ChoiceRow(this, "Type with", "The other one closes the keyboard", names, if (face.select == FaceSetup.RIGHT) 1 else 0) { i ->
                    val (type, close) = if (i == 1) FaceSetup.RIGHT to FaceSetup.BOTTOM else FaceSetup.BOTTOM to FaceSetup.RIGHT
                    update(settings.withFace(settings.face.copy(select = type, close = close), ButtonRoles.descriptor(lastFaceDevice)))
                } shows this::typesAndCloses,
                yourButtonsRow() shows this::everyButton))) }
    /** The button that types is lit, the one that closes has the ring. (The picture knows where the two sit in this layout.) */
    private fun typesAndCloses() = OnPicture(lit = setOf("A"), ring = setOf("B"))
    /** What's printed on the button that types. */
    private fun typesNow(): String = settings.face.select.let { p -> when (settings.shownButtonStyle) {
        ButtonStyle.SWITCH -> listOf("Y", "X", "A", "B"); ButtonStyle.PLAYSTATION -> listOf("Square", "Triangle", "Circle", "Cross"); else -> listOf("X", "Y", "B", "A") }[listOf(FaceSetup.LEFT, FaceSetup.TOP, FaceSetup.RIGHT, FaceSetup.BOTTOM).indexOf(p).coerceAtLeast(0)] }

    private fun sticksPage(): List<Section> {
        val c = controls
        // How fast a held D-pad keeps going (asked for in a fork, and by fast D-pad typists); Medium is the old pace
        val dpad = SliderRow(this, if (c.remote) "Arrow speed" else "D-pad speed",
            if (c.remote) "How fast a held arrow repeats" else "How fast a held D-pad repeats",
            0, 4, settings.dpadSpeed, { STICK_LABELS[it] }) {
            update(settings.copy(dpadSpeed = it))
        }.apply { if (c.remote) sign = Sign.ARROWS } shows { OnPicture(lit = setOf("Dright"), demo = demo(ScreenDemo.What.KEYS, "D-pad")) }          // with a remote it sits on the tab itself
        return listOf(
            Section("", (if (c.sticks) listOf<SettingRow>(
            SliderRow(this, "Stick speed", "Left stick speed. Lighter pushes go slower",
                0, 4, settings.stickSpeed, { STICK_LABELS[it] }) {
                update(settings.copy(stickSpeed = it))
            } shows { OnPicture(lit = setOf("LS"), demo = demo(ScreenDemo.What.KEYS, "LS")) },
            dpad,
            ToggleRow(this, "Right stick moves the text cursor", "Push ${JobHints.RIGHT_STICK} sideways. Further goes faster",
                settings.rightStick) {
                update(settings.copy(rightStick = it))
            } shows { if (settings.rightStick) OnPicture(lit = setOf("RS"), demo = demo(ScreenDemo.What.LETTERS, "RS")) else OnPicture(ring = setOf("RS")) }
            // A remote has no sticks at all (they stay away); a vertical handheld without sticks waits for its switch
            ) else if (c.remote) listOf(dpad) else listOf(
                locked("Stick speed", "Left stick speed. Lighter pushes go slower", "Turn on My handheld has sticks first", "My handheld has sticks") shows { notHere },
                dpad,
                locked("Right stick moves the text cursor", "Push ${JobHints.RIGHT_STICK} sideways. Further goes faster",
                    "Turn on My handheld has sticks first", "My handheld has sticks") shows { notHere }
            )) + (if (c.remote) emptyList() else typingGuide().sticks))
        )
    }

    /**
     * The Buttons tab (1.4): everything about the buttons in one place, for the controller in hand. One rule: you only ever
     * move up and down a list. Try your buttons, the twelve jobs (one line each: its name, its button), Put all back, then the
     * controller itself. The picture lights the button of the row you're on, with two lines under it about that row (jobLines).
     * A remote has no buttons to move, so it keeps the TV remote guide.
     */
    private fun buttonsPage(): List<Section> {
        val c = controls
        val tryRow = ActionRow(this, "Try your buttons", if (c.remote) "Press OK, Back or the ring. Hold Back to stop" else "Press anything, see what it does") { startButtonTest() } with Sign.TRY shows this::everyButton
        val holding = when (c.kind) { DeviceKind.CONTROLLER -> "Controller"; DeviceKind.WIDE -> "Handheld"; DeviceKind.VERTICAL -> "Vertical"; DeviceKind.REMOTE -> "Remote"; DeviceKind.DUAL -> "Two screens" }
        val yours = DoorRow(YOUR_CONTROLLER, if (c.remote) Sign.REMOTE else Sign.CONTROLLER, "What you're holding", holding, this::yourControllerPage) shows this::faceButtons
        // The spark on this door points at the setup inside it, until that row has been visited (see yourButtonsRow)
        val layout = DoorRow(ButtonRoles.ROW, Sign.BUTTON_LAYOUT, "Which one types, which one closes", "${typesNow()} types", this::buttonLayoutPage)
            .apply { newMark = !c.remote && (settings.buttonsRowNew || lastFaceDevice >= 0 && ButtonRoles.isNewController(lastFaceDevice)) } shows this::typesAndCloses
        // A remote has one speed to set: a row, not a door with one row behind it
        if (c.remote) return listOf(Section("", listOf(yours, tryRow) + sticksPage().flatMap { it.rows }), Section("TV remote", remoteGuide()))
        val moved = settings.jobMapFor(JobHints.controller).let { map -> Job.MAPPABLE.count { map.buttonFor(it) != it.defaultButton } }
        // On the tab itself, not behind a door: Emre looked for it and couldn't find it (25 Dec 2026). One choice, since the
        // tips while you hold Shift only make sense with the badges on (two switches said that less clearly)
        val hints = ChoiceRow(this, "Button hints", "Shown on the keys. All adds tips while you hold ${t(Job.SHIFT)}",
            listOf("Off", "Buttons", "All"), if (!settings.showHints) 0 else if (settings.comboHints) 2 else 1) {
            update(settings.copy(showHints = it > 0, comboHints = it == 2))
        } with Sign.HINTS shows this::hintsOnPicture
        return listOf(Section("", listOf(layout,
            DoorRow(WHAT_BUTTONS_DO, Sign.JOBS, "See them all, move any of them", if (moved == 0) "Standard" else "$moved moved", this::jobsPage) shows this::jobsOnPicture,
            yours, tryRow, hints,
            DoorRow("Sticks and D-pad", Sign.STICKS, "How fast they move, and the text cursor", STICK_LABELS[if (c.sticks) settings.stickSpeed else settings.dpadSpeed], this::sticksPage) shows { OnPicture(lit = (if (c.sticks) OnPicture.STICKS else emptySet()) + OnPicture.ARROWS) })))
    }

    /** The buttons [controller] hasn't got: what Android says, and the stick clicks of a handheld without sticks, whatever its software says. */
    private fun gone(controller: String?) = ButtonRoles.missing(controller) + if (controls.sticks) emptySet() else STICK_CLICKS

    /** The twelve jobs, one line each: its name and its button. A, then the button you want. */
    private fun jobsPage(): List<Section> {
        // One set of buttons: [map] is what the player saved, and with two sticks on the rows show where each job is right now
        val map = settings.jobMapFor(JobHints.controller); val two = JobHints.twoStick
        val missing = gone(JobHints.controller)
        fun job(j: Job): SettingRow {
            val button = map.buttonFor(j) ?: j.defaultButton!!
            val now = if (two) JobHints.map.buttonFor(j) ?: button else button
            return when {
                two && (j == Job.CURSOR_LEFT || j == Job.CURSOR_RIGHT) -> "The D-pad moves the cursor while Two sticks is on".let {
                    BorrowedRow(this, j.label, if (wideScreen) null else it, t(j), listOf(it), null) }
                // (a job whose button isn't there can still be given one: Enter's, which has a key that does all of it)
                else -> ButtonMapRow(this, j.defaultButton!!, now, if (wideScreen) null else jobLine(j), button != j.defaultButton, now !in missing) { row -> startMapping(row) }
            }
        }
        val undo = resetUndo()
        return listOf(
            Section("", if (!two) emptyList() else listOf(BorrowedRow(this, HALVES_ROW, "Two sticks borrows these two", "${t(Job.TYPE_LEFT_HALF)} ${t(Job.TYPE_RIGHT_HALF)}",
                listOf(Job.TYPE_LEFT_HALF to "left", Job.TYPE_RIGHT_HALF to "right").map { (j, side) -> "${JobHints.name(j)} types the $side half" }) {
                jumpToRow(TWO_STICK_BUTTONS_ROW, Triple(buttonsIndex, WHAT_BUTTONS_DO, HALVES_ROW)) })),
            Section(PICK_SECTION, listOf(Job.TYPE, Job.SPACE, Job.DELETE, Job.ENTER, Job.SHIFT, Job.SYMBOLS, Job.CURSOR_LEFT, Job.CURSOR_RIGHT,
                Job.TAKE_SUGGESTION, Job.SELECT_TEXT, Job.KEYBOARD_SIZE, Job.CLOSE).map(::job)),
            Section("", listOf(
                ActionRow(this, ButtonRemap.RESET_ROW,
                    if (undo != null) "Done. Every job is on its own button" else if (map.isDefault) "Every job is on its own button" else "Puts every job back on its own button",
                    enabled = undo != null || !map.isDefault, undo = undo != null) {
                    endMapping(); lastSwap = null
                    val controller = JobHints.controller; val now = settings.jobMapFor(controller); val back = resetUndo()
                    putBack = if (back == null) controller to now else null
                    if (back != null || !now.isDefault) saveButtons(back ?: JobMap.DEFAULT, controller)
                } shows this::jobsOnPicture))
        )
    }

    /**
     * Fewer keys (1.4; saved as leanKeys): leaves off the keyboard the keys whose job a button already does. On a TV remote
     * (no buttons to take the jobs) it is a quiet row that says why. Turning it on shrinks the keyboard here at once
     * (update() redraws the preview, [changed] the cards) and the row says so, with Undo.
     */
    private fun fewerKeysRow(c: Controls, changed: () -> Unit): SettingRow {
        val hint = "Hides keys your buttons already do"
        if (!ModeTable.allowed(Modes(leanKeys = true), if (c.remote) InputKind.REMOTE else InputKind.PAD))
            return locked(FEWER_KEYS_ROW, hint, "Needs a controller with buttons", null)
        return ModeSwitchRow(this, FEWER_KEYS_ROW, hint, settings.leanKeys,
            onNote = "Fewer keys on", onNoteLine = "The keyboard is smaller now") {
            if (it) java.io.File(filesDir, FirstTips.FEWER_KEYS).delete()          // the keyboard says again which buttons do the missing keys
            update(settings.copy(leanKeys = it)); changed() }
    }

    /** The printed name of the button (or the D-pad) with this code. */
    private fun buttonName(code: Int) = ButtonRemap.BUTTON_OF[code]?.let { JobHints.printed(it) } ?: "the D-pad"

    /** On, and nothing but the controller in hand could stop it (JobHints knows that one, and follows it from press to press). */
    private fun twoStickHere() = settings.twoStick && settings.split && settings.tvMode != TvMode.ON && controls.sticks && !controls.remote &&
        SplitRoom.splitPossible(this, settings.language)

    /** Which buttons type each half, while Two sticks is on (or while picking the other two would make it work on this controller). */
    private fun twoStickRows(shown: Boolean): List<SettingRow> {
        if (!shown) return emptyList()
        val pairs = listOf(TwoStickPreset.BUMPERS, TwoStickPreset.TRIGGERS)
        return listOfNotNull(
            ChoiceRow(this, TWO_STICK_BUTTONS_ROW,
                // The Odin's own shortcut (an app can't stop it): said here, where LB and RB are picked, so it's no riddle
                if (isAyn() && settings.twoStickPreset == TwoStickPreset.BUMPERS) "Holding both for a second opens ${aynName()} mouse" else borrowedHint(),
                pairs.map { p -> JobMap.halfButtons(p).joinToString(" and ") { buttonName(it) } }, pairs.indexOf(settings.twoStickPreset)) {
                update(settings.copy(twoStickPreset = pairs[it])) } with Sign.TYPING_BUTTONS,
            // Test builds only: both ways of aiming, to feel on the Odin before one is picked
            if (!packageName.endsWith(".preview")) null else ChoiceRow(this, "Two-stick aim (test)", "Step from key to key, or point straight at one",
                listOf("Step", "Point"), if (settings.twoStickPoint) 1 else 0) { update(settings.copy(twoStickPoint = it == 1)) })
    }

    /** What the typing pair does to the other buttons, from the map: "Symbols and Shift move to LB and RB". */
    private fun borrowedHint(): String {
        val pad = JobHints.controller; val mine = settings.jobMapFor(pad); val two = settings.twoStickMapFor(pad)
        val aside = (Job.MAPPABLE - Job.CURSOR_LEFT - Job.CURSOR_RIGHT).filter { mine.buttonFor(it) != two.buttonFor(it) }.sortedBy { JobMap.halfButtons(settings.twoStickPreset).indexOf(mine.buttonFor(it)) }
        return if (aside.isEmpty()) "Every other button stays where it was"
            else "${aside.joinToString(" and ") { it.label }} move${if (aside.size == 1) "s" else ""} to ${aside.joinToString(" and ") { buttonName(two.buttonFor(it)!!) }}"
    }

    /**
     * "Buttons for Odin2 Portal": a handheld Inlay knows, by its own name. Its built-in buttons can't be trusted to say what
     * they are (the Odin 2 Portal's call themselves "Xbox Wireless Controller"), so a controller's name for itself shows only
     * where you're holding a controller; anything less sure is "your controller".
     */
    private fun buttonsTitle() = "Buttons for ${DevicePicture.handheldInHand(this)
        ?: (if (controls.kind == DeviceKind.CONTROLLER) ButtonRoles.nameOf(JobHints.controller) else null) ?: "your controller"}"
    private var buttonsHeader: PageHeader? = null


    /** The template for the button that does [job] now (JobHints): Settings never names a keyboard job's button itself. */
    private fun t(job: Job, presses: Int = 1) = JobHints.t(job, presses)

    /** Under the picture on the Buttons tab: what Inlay is set up for. */
    private fun refreshPictureCaption(index: Int = currentPage) {
        if (!::pictureCaption.isInitialized) return
        val device = index == buttonsIndex
        pictureSlot.visibility = if (device) View.VISIBLE else View.GONE
        pictureTitle.visibility = if (device) View.VISIBLE else View.GONE
        if (!device) { pictureCaption.text = ""; pictureCaption.visibility = View.GONE; return }
        pictureCaption.visibility = View.VISIBLE
        val c = controls
        val (title, body) = setUpFor(c)
        pictureTitle.text = title
        pictureCaption.text = body
        // the test's words keep their room while they wait, whichever is taller
        if (!testing) { liveCaption.show("Press any button", howToStop(), settings.shownButtonStyle); liveCaption.visibility = View.INVISIBLE }
    }

    // ---- The two lines under the picture (1.4) ---------------------------------------------------------------------
    /** The last button given to a job here: the map before it, so X can take it back while you're still on its row. */
    private class Swap(val job: Int, val controller: String?, val before: JobMap, val took: String)
    private var lastSwap: Swap? = null
    /** The swap just made to [job], if it was made on the controller in hand (an Undo never crosses controllers). */
    private fun swapOn(job: Int?) = lastSwap?.takeIf { it.job == job && it.controller == JobHints.controller }
    /** The controller Put all back was pressed for, and its map before, while the row offers Undo. */
    private var putBack: Pair<String?, JobMap>? = null
    private fun resetUndo() = putBack?.takeIf { it.first == JobHints.controller && settings.jobMapFor(it.first).isDefault }?.second

    /** The combinations [j]'s button is the second half of, that work with the settings as they are. */
    private fun combosOf(j: Job) = Combo.values().filter { it.then == j && JobHints.has(it.held) && JobHints.has(j) && when (it) {
        Combo.UNDO -> settings.undoCombo
        Combo.NEXT_LANGUAGE -> settings.languages.size > 1
        Combo.SWITCH_WAY -> WayToType.usable(this, settings, JobHints.controller).size > 1
        else -> true
    } }.map { "${JobHints.fill("hold ${JobHints.t(it)}")} ${it.label}" }

    /** Where there's no room for the picture beside the list, the row says it itself: its combination, or its hint. */
    private fun jobLine(j: Job): String {
        val swap = swapOn(j.defaultButton)
        return if (swap != null) "${swap.took} · {X} Undo" else steppedAside(j) ?: noButton(j) ?: combosOf(j).firstOrNull() ?: j.hint
    }

    /** What a job without a button here can do. */
    private fun noButton(j: Job) = if (JobHints.has(j)) null else if (j == Job.ENTER) "Its key on the keyboard does it"
        else if (JobHints.has(Job.ENTER)) "Can take ${t(Job.ENTER)} from Enter" else "Enter's button is already taken"

    /** Two sticks borrowed this job's button: where it is the rest of the time. */
    private fun steppedAside(j: Job): String? {
        val button = settings.jobMapFor(JobHints.controller).buttonFor(j) ?: return null
        return if (!JobHints.twoStick || JobHints.map.buttonFor(j) == button || button in gone(JobHints.controller)) null else "${buttonName(button)} in Normal and Split"
    }

    /** What stands under the picture for a job while nothing is going on. */
    private fun linesOf(j: Job): Pair<String?, List<String>> = noButton(j)?.let { j.hint to listOf(it) } ?: combosOf(j).let { (steppedAside(j) ?: j.hint.takeIf { _ -> it.size < 2 }) to it }

    /** The room the longest of them needs at this width: kept from the start, so a narrow screen doesn't move the picture when you reach that row. */
    private fun tallestJob(width: Int): Int {
        if (controls.remote) return 0
        val probe = JobLines(wordsContext)
        return Job.MAPPABLE.maxOf { j ->
            linesOf(j).let { (quiet, main) -> probe.show(quiet, main, settings.shownButtonStyle) }
            probe.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            probe.measuredHeight
        }
    }

    private fun refreshJobLines(at: SettingRow?) {
        val shown = wideScreen && !testing
        if (at is BorrowedRow && shown) {
            jobLines.visibility = View.VISIBLE; pictureWords.visibility = View.INVISIBLE
            return jobLines.show(null, at.says, settings.shownButtonStyle)
        }
        val row = at as? ButtonMapRow
        val j = row?.let { Job.ofRole(it.job) }.takeIf { shown }
        jobLines.visibility = if (j != null) View.VISIBLE else View.GONE
        // (INVISIBLE, not GONE: it keeps its room)
        wordsUnderPicture()
        if (j == null) return
        val swap = swapOn(row?.job)
        val (quiet, main) = when {
            mapping === row && refused != null -> refused to listOf("Press another button")
            mapping === row -> "Press the new button" to listOf("D-pad Cancel")
            swap != null -> swap.took to listOf("{X} Undo")
            else -> linesOf(j)
        }
        jobLines.show(quiet, main, settings.shownButtonStyle)
    }

    /** X on a job that was moved: takes back the swap just made, or puts the job on its own button again. */
    private fun putJobBack(row: ButtonMapRow) {
        val j = Job.ofRole(row.job) ?: return
        val swap = swapOn(row.job)
        lastSwap = null; putBack = null
        feedback.back()
        val controller = if (swap != null) swap.controller else JobHints.controller
        // (its own button may not be there, or be in use by a job that needs one: then the rest finds its place too)
        saveButtons(swap?.before ?: settings.jobMapFor(controller).with(j, row.job).ownWithout(gone(controller)), controller)
        showRowAgain(row.rowTitle, flash = true)
    }

    /** What Inlay is set up for, and what that changes, in plain words. */
    private fun setUpFor(c: Controls): Pair<String, String> = when {
        c.remote -> "Set up for a TV remote" to
            "Everything works with the ring, OK and Back. Button hints are hidden"
        c.kind == DeviceKind.VERTICAL && !c.sticks -> "Set up for a vertical handheld" to
            "Your button icons on the keys. Without sticks, pick suggested words with the D-pad"
        else -> "Set up for ${when (c.kind) { DeviceKind.CONTROLLER -> "a controller"; DeviceKind.WIDE -> "a handheld"; DeviceKind.DUAL -> "a two-screen handheld"; else -> "a vertical handheld with sticks" }}" to
            "Your button icons on the keys. ${if (twoStickHere()) "Each stick aims its own half" else "The right stick moves the text cursor and picks words"}"
    }

    // ---- Try your buttons: every press lights up on the picture -------------------------
    /** Try your buttons, live: what [key] does while typing, under the picture (from the Button guide's own rows). */
    private fun showWhatItDoes(key: String) {
        val shift = JobHints.key("RT")                   // Shift's button now: it need not be RT
        val rtHeld = shift in guidePicture.holding && key != shift
        val (what, line) = LiveCaption.describe(key, rtHeld, guideCheck())
        listOf(liveCaption, fullCaption).forEach { it.show(what, line, settings.shownButtonStyle) }
    }

    private var testing = false
    private var guideShown: Set<String> = emptySet()
    /** Hold B (Back on a remote) to stop. */
    private val stopHold by lazy { HoldMark(scroll, BUTTON_TEST_STOP_MS, { controlBar.invalidate() }) { endButtonTest() } }
    private val stopTest = Runnable { endButtonTest() }

    private fun howToStop() = if (controls.remote) "Hold Back to stop" else "Hold {B} to stop"

    /** Beside the page the picture is always in view; above it (narrow screens) it has usually scrolled away, so there the test takes the screen. */
    private val fullTest get() = settings.testFullScreen || !wideScreen

    private fun startButtonTest() {
        testing = true
        guideShown = emptySet()
        // Full screen: nothing under the small picture changes, so it's exactly where it was when the big one comes back
        if (!fullTest) { pictureWords.visibility = View.INVISIBLE; jobLines.visibility = View.GONE }
        controlBar.hold = stopHold
        listOf(liveCaption, fullCaption).forEach { it.show("Press any button", howToStop(), settings.shownButtonStyle) }
        (if (fullTest) fullCaption else liveCaption).visibility = View.VISIBLE
        guidePicture.held = emptySet(); guidePicture.holding = emptySet(); guidePicture.stickSway = emptyMap(); guidePicture.stickPush = emptyMap(); guidePicture.answer(OnPicture())
        followLights.accent = settings.activeAccent; followLights.clear()
        konami.reset(); konami.prepare()
        konami.strength = settings.labBuzzStrength; konami.style = settings.labBuzzStyle
        // The preview keyboard would cover the picture: it steps aside for the test and comes back after
        keyboardWasUp = settings.showPreview && !controls.remote
        if (keyboardWasUp) togglePreview(heard = true)
        if (fullTest) showFullTest()
        mirrorPicture()
        refreshControlBar()
        scroll.removeCallbacks(stopTest)
        scroll.postDelayed(stopTest, BUTTON_TEST_IDLE_MS)
    }

    private fun endButtonTest() {
        if (!testing) return
        testing = false; stopHold.letGo()
        // (the full-screen words keep their room until the big picture has landed: closeFull)
        refreshPictureCaption(); refreshJobLines(currentFocus as? ButtonMapRow)
        guidePicture.stickPush = emptyMap(); answerOnPicture(currentFocus as? SettingRow)          // the picture answers to the row again
        konami.reset(); followLights.clear()
        mirrorPicture()
        refreshControlBar()
        val bringBack = keyboardWasUp; keyboardWasUp = false
        // The picture lands first, then the keyboard slides back up: one movement at a time
        if (bringBack && fullShown) hideFullTestUnderKeyboard()
        else hideFullTest { if (bringBack && !settings.showPreview) togglePreview() }
        scroll.removeCallbacks(stopTest)
    }

    /** Where the lights that follow the code go: the middle of the pictured screen, or just under the words for a picture without one. */
    private fun lightsPlace(): android.graphics.RectF? {
        val d = IntArray(2); dock.getLocationInWindow(d); val l = IntArray(2)
        val picture = if (fullShown) fullPicture else guidePicture
        picture.screenInView()?.let { s -> picture.getLocationInWindow(l); return s.apply { offset((l[0] - d[0]).toFloat(), (l[1] - d[1]).toFloat()) } }
        val words = if (fullShown) fullCaption else liveCaption
        words.getLocationInWindow(l)
        // the words' own bottom, not their slot's (that one keeps room for the longest words)
        val bottom = l[1] - d[1] + (0 until words.childCount).maxOf { words.getChildAt(it).bottom }
        val left = (l[0] - d[0]).toFloat(); val half = Design.LIGHTS_DP * resources.displayMetrics.density
        val y = minOf(bottom + px(Design.SPACE_M) + half, dock.height - half - px(Design.SPACE_XS))
        return android.graphics.RectF(left, y - half, left + words.width, y + half)
    }

    /** The full-screen picture shows exactly what the small one shows. */
    private fun mirrorPicture() {
        if (!fullShown) return
        fullPicture.held = guidePicture.held; fullPicture.holding = guidePicture.holding
        fullPicture.stickSway = guidePicture.stickSway; fullPicture.stickPush = guidePicture.stickPush
    }

    /**
     * Full screen: the page fades away under a second picture, drawn at the full size (so it's as sharp as the
     * screen allows), that grows out of where the small one is (400 ms, eased in and out). Back the same way.
     * The two drawings are matched exactly (not their boxes, which have different shapes), so nothing jumps at
     * either end: every frame, the small end of the way is where the small picture really is at that moment (placeFull).
     */
    private fun showFullTest() {
        fullShown = true
        fullPicture.accent = settings.activeAccent
        fullBackdrop.background = Backdrop(settings.activeAccent)   // the tour's and What's new's own background
        fullPicture.goClose(guidePicture.close)
        fullPicture.show(controls.kind, settings.shownButtonStyle, controls.sticks)
        fitFullColumn()
        sheet.translationZ = 0f
        fullOverlay.visibility = View.VISIBLE
        fullPicture.pivotX = 0f; fullPicture.pivotY = 0f
        fullOverlay.viewTreeObserver.apply { removeOnPreDrawListener(placeFull); addOnPreDrawListener(placeFull) }
        // Once both have their size, before the first frame is drawn
        fullOverlay.doOnPreDraw {
            if (!fullShown) return@doOnPreDraw                             // stopped again already
            // lines and rings grow with the picture, so the big one is the small one made bigger
            val sr = guidePicture.drawnRect(); val br = fullPicture.drawnRect()
            fullPicture.inkScale = if (sr != null && br != null && sr.width() > 0f) br.width() / sr.width() else 1f
            fullFlies = smallFromFull() != null; fullFades = false
            moveFull(1f, FULL_TEST_MS)
            placeFull.onPreDraw()
        }
    }

    private var fullAt = 0f                    // 0: exactly over the small picture, 1: full screen
    private var fullFlies = false              // false: the small one isn't in sight, so the big one fades in place
    private var fullFades = false              // on its way back behind the keyboard it fades as well
    private var fullMove: ValueAnimator? = null
    internal val fullFliesForCheck get() = fullFlies

    /** Before each frame, after its layout: the full-screen picture at [fullAt] of its way from where the small one is now. */
    private val placeFull = android.view.ViewTreeObserver.OnPreDrawListener {
        val f = fullAt
        (if (fullFlies) smallFromFull() else null)?.let { (k, x, y) ->
            fullPicture.scaleX = k + (1f - k) * f; fullPicture.scaleY = fullPicture.scaleX
            fullPicture.translationX = x * (1f - f); fullPicture.translationY = y * (1f - f)
        }
        fullPicture.alpha = if (fullFlies && !fullFades) 1f else f
        guidePicture.alpha = if (fullFlies) 0f else 1f
        fullBackdrop.alpha = f
        fullCaption.alpha = ((f - 0.75f) * 4f).coerceAtLeast(0f)          // its words leave before the page's come through
        true
    }

    /** From wherever it is now, so turning round halfway goes on from there. */
    private fun moveFull(to: Float, ms: Long, then: () -> Unit = {}) {
        fullMove?.apply { removeAllListeners(); cancel() }
        fullMove = ValueAnimator.ofFloat(fullAt, to).apply {
            duration = (ms * kotlin.math.abs(to - fullAt).coerceAtLeast(0.35f)).toLong()
            interpolator = Design.EASE_STANDARD
            addUpdateListener { fullAt = it.animatedValue as Float; fullOverlay.invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { placeFull.onPreDraw(); then() }
            })
            start()
        }
    }

    /** The small picture is exactly where the big one landed: swap in the same frame, then tidy up. */
    private fun closeFull() {
        fullOverlay.viewTreeObserver.removeOnPreDrawListener(placeFull)
        guidePicture.alpha = 1f
        fullOverlay.visibility = View.GONE; fullCaption.visibility = View.GONE
        fullPicture.scaleX = 1f; fullPicture.scaleY = 1f; fullPicture.translationX = 0f; fullPicture.translationY = 0f
        sheet.translationZ = 0f
    }

    // ---- Where you are on the page (1.3, Emre, 8 Nov) ---------------------------------------------------------------
    // A slim bar in the page's right margin: the lit part is how much of the page shows and where. It lights in your
    // colour while the page moves (finger, D-pad or a trigger's jump alike: it's drawn with the page, in the same frame),
    // then settles to a quiet grey. Only on pages longer than the screen. Never over a row: it lives in the margin.
    private var positionLit = 0f
    private var positionAnim: android.animation.ValueAnimator? = null
    private val positionPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val settlePosition = Runnable {
        positionAnim?.cancel()
        positionAnim = android.animation.ValueAnimator.ofFloat(positionLit, 0f).apply {
            duration = Design.MOTION_PAGE; interpolator = Design.EASE_IN
            addUpdateListener { positionLit = it.animatedValue as Float; scroll.invalidate() }
            start()
        }
    }

    private fun pagePositionMoved(v: View) {
        positionAnim?.cancel(); positionLit = 1f
        v.removeCallbacks(settlePosition); v.postDelayed(settlePosition, POSITION_SETTLE_MS)
    }

    private fun drawPagePosition(v: ScrollView, c: android.graphics.Canvas) {
        positionForCheck = null
        val page = v.getChildAt(0) ?: return
        val view = v.height - v.paddingTop
        if (page.height <= view + px(Design.SPACE_S)) return              // it all fits: nothing to show
        val w = px(POSITION_WIDTH_DP).toFloat()
        // in the margin beside the page column: halfway between the cards' edge and the screen's
        val cardsRight = content.right + (content.parent as View).left
        val x = (cardsRight + v.width) / 2f
        val top = v.scrollY + v.paddingTop + px(Design.SPACE_L).toFloat()
        val bottom = v.scrollY + v.height - px(Design.SPACE_L).toFloat()
        val track = bottom - top
        if (track <= w * 4) return
        positionPaint.color = Contrast.withAlpha(android.graphics.Color.WHITE, Design.ALPHA_FAINT_LINE)
        c.drawRoundRect(x - w / 2f, top, x + w / 2f, bottom, w / 2f, w / 2f, positionPaint)
        val thumb = (track * view / page.height).coerceAtLeast(px(POSITION_MIN_DP).toFloat())
        val travel = (page.height - view).coerceAtLeast(1)
        val at = top + (track - thumb) * (v.scrollY.toFloat() / travel).coerceIn(0f, 1f)
        val quiet = Contrast.withAlpha(android.graphics.Color.WHITE, Design.ALPHA_INACTIVE)
        positionPaint.color = SettingsStyle.blend(quiet, settings.activeAccent, positionLit)
        c.drawRoundRect(x - w / 2f, at, x + w / 2f, at + thumb, w / 2f, w / 2f, positionPaint)
        positionForCheck = android.graphics.RectF(x - w / 2f, at - v.scrollY, x + w / 2f, at + thumb - v.scrollY)
    }
    /** Checks: where the lit part of the position bar was last drawn (on screen), or null when there was none. */
    internal var positionForCheck: android.graphics.RectF? = null

    /**
     * The caption's slot: as tall as the longest thing it says (RT's line with its combos), measured at this width;
     * the picture gets the rest of the height. Then nothing moves while you press buttons.
     */
    private fun fitFullColumn() {
        val room = fullOverlay.parent as? View ?: return
        val w = room.width - fullColumn.paddingLeft - fullColumn.paddingRight
        val h = room.height - fullColumn.paddingTop - fullColumn.paddingBottom
        if (w <= 0 || h <= 0) return
        val style = settings.shownButtonStyle
        val samples = listOf("Press any button" to howToStop(),
            LiveCaption.describe(JobHints.key("RT"), false, guideCheck()), LiveCaption.describe(JobHints.key("A"), false, guideCheck()), LiveCaption.describe(JobHints.key("X"), false, guideCheck()))
        val slot = samples.maxOf { (what, line) ->
            fullCaption.show(what, line, style)
            fullCaption.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            fullCaption.measuredHeight
        }
        fullCaption.show("Press any button", samples[0].second, style)
        (fullCaption.layoutParams as LinearLayout.LayoutParams).height = slot
        val gap = (fullCaption.layoutParams as LinearLayout.LayoutParams).topMargin
        fullPicture.maxHeightDp = maxOf(40f, (h - slot - gap) / resources.displayMetrics.density)
        fullColumn.requestLayout()
    }

    /**
     * The scale and offset (pivot at the top left) that put the full-screen drawing exactly over the small one,
     * or null when the small one isn't wholly in sight (then it simply fades).
     */
    internal fun smallFromFull(): FloatArray? {
        if (!guidePicture.isShown || guidePicture.width <= 0 || fullPicture.width <= 0) return null
        val small = guidePicture.drawnRect() ?: return null
        val big = fullPicture.drawnRect() ?: return null
        val s = IntArray(2); guidePicture.getLocationInWindow(s)
        // in the page it scrolls: partly under the tabs or past the end, there's no whole picture to fly to
        if (pictureBlock.parent === content) {
            val v = IntArray(2); scroll.getLocationInWindow(v)
            if (s[1] + small.top < v[1] + scroll.paddingTop || s[1] + small.bottom > v[1] + scroll.height) return null
        }
        // where the full picture sits without any transform: its parent's place plus its own layout position
        val o = IntArray(2); fullColumn.getLocationInWindow(o)
        val fx = o[0] + fullPicture.left; val fy = o[1] + fullPicture.top
        val k = small.width() / big.width()
        return floatArrayOf(k, s[0] + small.left - fx - big.left * k, s[1] + small.top - fy - big.top * k)
    }

    /** Back to the page, or with nothing to come back from, straight to [then]. */
    private fun hideFullTest(then: () -> Unit = {}) {
        if (!fullShown) { then(); return }
        fullShown = false
        moveFull(0f, FULL_TEST_MS, ::closeFull)
    }

    /**
     * The way back when the keyboard was open before the test: the keyboard slides straight back up, in front, while
     * the big picture shrinks towards its place and fades behind it, and the page fades in. One movement, nothing
     * lands on the side first.
     */
    private fun hideFullTestUnderKeyboard() {
        fullShown = false
        sheet.translationZ = 1f                                   // the keyboard draws in front of the big picture
        if (!settings.showPreview) togglePreview()
        fullFades = true
        moveFull(0f, Design.MOTION_PANEL, ::closeFull)
    }

    /**
     * The code was entered: the reward plays (on the device's own screen in full screen, otherwise on a small retro
     * screen lifted out of the picture), then the test ends by itself and a spark flies from the picture to Look,
     * where it stays as a sign until Look is opened. Any press skips the reward.
     */
    internal var secretsFound = 0          // for the checks
    private fun secretFound() {
        if (!testing || secretScreen.showing || revealing) return
        secretsFound++
        scroll.removeCallbacks(stopTest)                          // the reward ends the test itself
        val d = IntArray(2); dock.getLocationInWindow(d)
        fun inDock(v: View, r: android.graphics.RectF) = android.graphics.RectF(r).also {
            val l = IntArray(2); v.getLocationInWindow(l); it.offset((l[0] - d[0]).toFloat(), (l[1] - d[1]).toFloat())
        }
        val picture = if (fullShown) fullPicture else guidePicture
        val screen = if (fullShown) fullPicture.screenInView() else null
        // Found before: a victory lap (Emre, 8 Nov), the same moment to record and share, but nothing is new again:
        // the last card drops "new" and its sparks, and no tab or setting changes
        val again = settings.retroUnlocked
        secretScreen.again = again
        // counted the moment it's found: leaving during the reward must not lose it (What's new thanks whoever found it)
        if (!again) { settings = settings.copy(retroUnlocked = true); settings.save(this) }
        secretScreen.onDone = {
            val keyboardComesBack = keyboardWasUp
            endButtonTest()
            // the spark only flies over a calm page: after the picture has landed, and not with the keyboard up
            // the sign appears once the page has settled (after the picture has landed, or the keyboard is back)
            if (!again) dock.postDelayed({ markLook() }, if (keyboardComesBack) Design.MOTION_PANEL + 120 else FULL_TEST_MS + 120)
        }
        revealing = true
        // the code's last press doesn't stay lit under the reward
        guidePicture.held = emptySet(); guidePicture.holding = emptySet(); mirrorPicture()
        // a beat after the last press: the words land together with the build-up's final note
        dock.postDelayed({ revealing = false; if (testing) reveal(screen, picture, ::inDock) }, (konami.finalNoteMs - SOUND_LATENCY_MS).coerceAtLeast(300L))
    }
    private var revealing = false
    private fun reveal(screen: android.graphics.RectF?, picture: DevicePictureView, inDock: (View, android.graphics.RectF) -> android.graphics.RectF) {
        followLights.leave()
        try {
            if (screen != null) secretScreen.showOn(inDock(fullPicture, screen))
            else secretScreen.liftOut(picture.drawnRect()?.let { inDock(picture, it) })
        } catch (e: Throwable) {
            android.util.Log.e("InlayKonami", "reward failed", e)
            if (KonamiCode.hasLab(this)) controlBar.show(settings.shownButtonStyle, listOf(e.toString().take(120)))
            secretScreen.onDone()
        }
    }

    /**
     * Test builds only: if the app crashed last time, the cause is shown in small red text at the top (and the
     * next crash is written down for next time). Nothing of this exists in the release build.
     */
    private fun labCrashReport(root: LinearLayout) {
        if (!KonamiCode.hasLab(this)) return
        val file = java.io.File(filesDir, "last-crash.txt")
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { file.writeText(android.util.Log.getStackTraceString(e).lines().take(14).joinToString("\n")) }
            before?.uncaughtException(t, e)
        }
        if (!file.exists()) return
        val text = runCatching { file.readText() }.getOrNull(); file.delete()
        root.addView(android.widget.TextView(this).apply {
            setText("Last crash (test build):\n$text"); setTextColor(Design.LAB_PROBLEM); textSize = Design.TYPE_CAPTION
            setPadding(px(16f), px(4f), px(16f), px(4f))
        }, 0, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    /**
     * Look gets its sign: the Look tab makes a little room, then a small spark grows in after its title with one
     * soft ring opening around it. With the keyboard up (tabs folded into a line) it's a dot by Look's bar.
     */
    private fun markLook() {
        if (lookIndex < 0 || isFinishing) return
        // the reward said "3 sound packs in Sound": Sound & haptics carries the same sign (once, as for a first retro theme)
        val sounds = !settings.secretSoundShown
        settings = settings.copy(secretNew = true, secretRowNew = true, retroUnlocked = true,
            secretSoundNew = settings.secretSoundNew || sounds, secretSoundRowNew = settings.secretSoundRowNew || sounds, secretSoundShown = true); settings.save(this)
        if (sounds) markTab(lookIndex, soundIndex) else markTab(lookIndex)
    }
    /** Tabs get their signs, grown in together (not on the page you're on: there's nothing to find there). */
    private fun markTab(vararg tab: Int) {
        val new = tab.filter { it >= 0 && it != currentPage }.toSet()
        if (new.isEmpty() || isFinishing) return
        tabs.marks = tabs.marks + new; tabs.growing = new; tabs.markAlpha = 0f; tabs.signAlpha = 0f
        android.animation.ValueAnimator.ofFloat(0f, 2f).apply {
            duration = Design.MOTION_PANEL + SIGN_IN_MS; interpolator = android.view.animation.LinearInterpolator()
            val split = Design.MOTION_PANEL.toFloat() / duration
            addUpdateListener {
                val f = it.animatedFraction
                tabs.markAlpha = Design.EASE_STANDARD.getInterpolation((f / split).coerceAtMost(1f))
                tabs.signAlpha = ((f - split) / (1f - split)).coerceIn(0f, 1f)
            }
            start()
        }
    }

    /**
     * Theme, in collections once the Retro collection has been found: "Collection" (Inlay or Retro) picks which
     * themes the Theme row steps through, so new collections never make the list long. A retro theme brings its
     * own highlight (a switch under Theme turns it back to yours). The spark marks Collection until it's visited.
     */
    private fun themeRows(): List<SettingRow> {
        val retro = settings.retroTheme
        val rows = mutableListOf<SettingRow>()
        if (settings.retroUnlocked || retro) rows += ChoiceRow(this, "Collection",
            if (settings.secretRowNew) "New: Retro, three themes after classic consoles" else "Inlay's own themes, or the Retro set",
            listOf("Inlay", "Retro"), if (retro) 1 else 0, silent = true) {
            val toRetro = it == 1
            if (toRetro == settings.retroTheme) return@ChoiceRow
            pickTheme(if (toRetro) Palette.RETRO_BASE else Palette.known(settings.lastInlayTone))
            reshowPage()
        }.apply {
            newMark = settings.secretRowNew
            onFound = { newMark = false; settings = settings.copy(secretRowNew = false); settings.save(this@SettingsActivity) }
        } with Sign.COLLECTION
        if (retro) rows += StepperRow(this, "Theme", null, Palette.retroShown.map { it.name }, settings.toneIndex - Palette.RETRO_BASE,
            descriptions = Palette.retroShown.map { it.note ?: "" }, silent = true) { pickTheme(Palette.RETRO_BASE + it) }
        else {
            // Until the Retro collection is found, the list ends in "? ? ?" (Emre's pick 2A, 25 Dec): A gives a clue at a time.
            // It's never a theme: nothing is picked or saved. A remote has no buttons to enter the code with.
            val names = Palette.tones.map { it.name }; val slot = names.size
            val mystery = !settings.retroUnlocked && !controls.remote
            if (!mystery) atMystery = false
            val about = "Dark suits OLED. Clear shows the app behind"
            rows += StepperRow(this, "Theme", about, if (mystery) names + "? ? ?" else names, if (atMystery) slot else Palette.known(settings.toneIndex),
                descriptions = List(slot) { about } + mysteryClue(),
                onPress = { i -> if (i != slot) null else if (clue < 2) { clue++; mysteryClue() } else { atMystery = false; clue = 0; jumpToRow("Try your buttons", Triple(lookIndex, null, "Theme")); "" } }, silent = true) {
                atMystery = it == slot
                if (!atMystery) pickTheme(it) else feedback.key()
            }
        }
        rows.last().sign = Sign.THEME
        return rows
    }
    private var atMystery = false          // the Theme row rests on "? ? ?" (kept when the page is rebuilt)
    private var clue = 0
    private fun mysteryClue() = when (clue) {
        0 -> "Three hidden themes. An old cheat code opens them"
        1 -> "Clue 2: enter it where your buttons light up"
        else -> "Clue 3: it starts with up, up… Press ${JobHints.printed(ControllerButton.A, settings.shownButtonStyle)} to go there"
    }

    /** A theme was picked: the Clear slider or the retro rows may come or go, and a first retro theme marks its sounds. */
    private fun pickTheme(index: Int) {
        val wasRetro = settings.retroTheme; val ownBefore = settings.tone.ownHighlight != null
        val nowRetro = index >= Palette.RETRO_BASE
        var next = settings.copy(toneIndex = index, lastInlayTone = if (nowRetro) settings.lastInlayTone else index)
        // Into the Retro collection: it starts as designed, on Match theme (a mix made between retro themes stays)
        if (nowRetro && !wasRetro) next = next.copy(themeHighlight = true, themeStyle = true, themeSound = true)
        // Blueprint, Terminal and Wallpaper bring their own highlight too: they start on Match theme the same way
        else if (!ownBefore && next.tone.ownHighlight != null) next = next.copy(themeHighlight = true, themeStyle = true)
        val firstRetro = nowRetro && !wasRetro && Palette.toneAt(index).ownSound != null && next.themeSound && !settings.secretSoundShown
        if (firstRetro) next = next.copy(secretSoundNew = true, secretSoundRowNew = true, secretSoundShown = true)
        feedback.update(next); feedback.key()            // a theme with sounds of its own is heard in them, before the rest is redrawn
        update(next)
        if (firstRetro) markTab(soundIndex)
        // A retro theme's own colour, style and sounds sit in rows on this page (Match theme): rebuild them whenever a
        // retro theme is involved, so the Match theme dot is always the new theme's colour (it kept the old one)
        if (nowRetro || wasRetro || ownBefore || settings.tone.ownHighlight != null) reshowPage()
    }
    /** A retro theme's own highlight is on: the highlight colour and style rows step aside (they'd change nothing). */
    private val soundIndex get() = pages.indexOfFirst { it.title == "Sound & haptics" }
    private fun reshowPage() {
        val focused = focusableRows.indexOfFirst { it.hasFocus() }.coerceAtLeast(0)
        showPage(currentPage, focusIndex = focused, animate = false)
    }

    /** While testing, every button only lights up. Holding B (Back) stops; so does a quiet spell. */
    private fun testKey(event: KeyEvent): Boolean {
        // The reward is showing: any press skips it (and is used up by that)
        if (revealing) return true
        if (secretScreen.showing) { if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) secretScreen.finish(); return true }
        val key = DevicePicture.keyFor(event.keyCode) ?: return false
        val back = event.keyCode == KeyEvent.KEYCODE_BUTTON_B || event.keyCode == KeyEvent.KEYCODE_BACK
        scroll.removeCallbacks(stopTest)
        scroll.postDelayed(stopTest, BUTTON_TEST_IDLE_MS)
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount == 0) {
                guidePicture.held = guidePicture.held + key
                guidePicture.holding = guidePicture.holding + key
                if (back) stopHold.press()
                konami.press(ButtonRoles.position(key))      // the code is a sequence of positions
                showWhatItDoes(key)
            }
            mirrorPicture()
        } else if (event.action == KeyEvent.ACTION_UP) {
            if (back) stopHold.letGo()
            guidePicture.held = guidePicture.held - key
            guidePicture.holding = guidePicture.holding - key
            konami.release(ButtonRoles.position(key))
            mirrorPicture()
        }
        return true
    }

    /** Triggers and D-pads that report as axes light up too. */
    override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean {
        if (mappingMotion(event)) return true
        if (finding) { findMotion(event); return true }
        if (!testing) { readJumpTriggers(event); return super.dispatchGenericMotionEvent(event) }
        if (revealing) return true
        if (secretScreen.showing) {
            if (kotlin.math.abs(event.getAxisValue(android.view.MotionEvent.AXIS_HAT_X)) > 0.5f || kotlin.math.abs(event.getAxisValue(android.view.MotionEvent.AXIS_HAT_Y)) > 0.5f) secretScreen.finish()
            return true
        }
        // D-pads that report as a hat, sticks and triggers count as using it too: the quiet-spell timer starts over
        scroll.removeCallbacks(stopTest)
        scroll.postDelayed(stopTest, BUTTON_TEST_IDLE_MS)
        val hx = event.getAxisValue(android.view.MotionEvent.AXIS_HAT_X)
        val hy = event.getAxisValue(android.view.MotionEvent.AXIS_HAT_Y)
        val lt = maxOf(event.getAxisValue(android.view.MotionEvent.AXIS_LTRIGGER), event.getAxisValue(android.view.MotionEvent.AXIS_BRAKE))
        val rt = maxOf(event.getAxisValue(android.view.MotionEvent.AXIS_RTRIGGER), event.getAxisValue(android.view.MotionEvent.AXIS_GAS))
        val axes = buildSet {
            if (hx < -0.5f) add("Dleft"); if (hx > 0.5f) add("Dright"); if (hy < -0.5f) add("Dup"); if (hy > 0.5f) add("Ddown")
            if (lt > 0.5f) add("LT"); if (rt > 0.5f) add("RT")
        }
        val axisKeys = setOf("Dleft", "Dright", "Dup", "Ddown", "LT", "RT")
        // Sticks pushed past a small dead zone slide on the picture, the way they're pushed
        fun stick(x: Float, y: Float) = if (kotlin.math.hypot(x, y) > 0.25f) android.graphics.PointF(x.coerceIn(-1f, 1f), y.coerceIn(-1f, 1f)) else null
        val pushes = buildMap {
            stick(event.getAxisValue(android.view.MotionEvent.AXIS_X), event.getAxisValue(android.view.MotionEvent.AXIS_Y))?.let { put("LS", it) }
            stick(event.getAxisValue(android.view.MotionEvent.AXIS_Z), event.getAxisValue(android.view.MotionEvent.AXIS_RZ))?.let { put("RS", it) }
        }
        // A D-pad that reports as a hat counts for the code too: a direction appearing is a press
        val dpad = setOf("Dleft", "Dright", "Dup", "Ddown")
        // Android bundles samples per frame: a quick tap can start and end inside one bundle, so the samples before
        // the last one are read in order too, or the code would miss fast presses
        fun hatAt(x: Float, y: Float) = buildSet { if (x < -0.5f) add("Dleft"); if (x > 0.5f) add("Dright"); if (y < -0.5f) add("Dup"); if (y > 0.5f) add("Ddown") }
        var before = guidePicture.held.filter { it in dpad }.toSet()
        for (i in 0 until event.historySize) {
            val at = hatAt(event.getHistoricalAxisValue(android.view.MotionEvent.AXIS_HAT_X, i), event.getHistoricalAxisValue(android.view.MotionEvent.AXIS_HAT_Y, i))
            (before - at).forEach { konami.release(it) }
            (at - before).forEach { konami.press(it) }
            before = at
        }
        guidePicture.stickPush = pushes
        val clicked = guidePicture.held.filter { it == "LS" || it == "RS" }.filter { it !in pushes }.filter { it in guidePicture.holding }
        guidePicture.held = guidePicture.held - axisKeys - setOf("LS", "RS") + axes + pushes.keys + clicked
        guidePicture.holding = guidePicture.holding - axisKeys + axes.filter { it == "LT" || it == "RT" }
        val nowDpad = axes.filter { it in dpad }.toSet()
        (before - nowDpad).forEach { konami.release(it) }
        (nowDpad - before).forEach { konami.press(it) }
        (nowDpad - before).firstOrNull()?.let { showWhatItDoes(it) }
        // triggers and stick pushes that report as axes show what they do too, once as they arrive
        (axes.filter { it == "LT" || it == "RT" } - guideShown).firstOrNull()?.let { showWhatItDoes(it) }
        guideShown = axes.filter { it == "LT" || it == "RT" }.toSet()
        mirrorPicture()
        return true
    }

    /** For the checks: open a tab as a press would. */
    internal fun tabsForCheck(index: Int, door: String? = null) = showPage(index, focusIndex = 0, animate = false, door = door)
    internal fun doorsForCheck(index: Int) = doorsIn(sectionsOf(index)!!).map { it.rowTitle }
    /** For the checks: the page (tab or door) that has the row called [title], with the highlight on it. */
    internal fun rowForCheck(title: String) = findIndex().first { it.title.substringBefore(" · ") == title }.let { showPage(it.page, it.row, animate = false, door = it.door) }
    internal val findQueryForCheck get() = findQuery
    internal fun openFindForCheck() = openFind()
    internal fun closeFindForCheck() = closeFind()

    /**
     * The rows (what, buttons) that say what each button does while typing, for the device picked: Try your buttons names
     * a press from them, and the consistency checks read them. They are the jobs' buttons and the combinations as the
     * Buttons tab shows them (a remote: its own guide).
     */
    internal fun guideCheck(): List<Pair<String, String>> =
        (if (controls.remote) remoteGuide().filterIsInstance<GuideRow>() else typingGuide().all).map { it.title to JobHints.fill(it.buttons) }

    /** For the checks: the Buttons tab's combination rows (what, buttons), as shown. */
    internal fun combosCheck(): List<Pair<String, String>> = typingGuide().combos.filterIsInstance<GuideRow>().map { it.title to JobHints.fill(it.buttons) }

    /** Test builds only: the Konami Code's buzz, to compare by feel on the device. Folded at the end of About. */
    private fun labSection(): Section? {
        if (controls.remote || !KonamiCode.hasLab(this)) return null
        return Section("Test build", listOfNotNull(
                ChoiceRow(this, "Test build: buzz strength",
                    "How strong the Konami Code's buzz is", KonamiCode.BUZZ_STRENGTHS, settings.labBuzzStrength.coerceIn(0, 3)) {
                    update(settings.copy(labBuzzStrength = it))
                },
                ChoiceRow(this, "Test build: buzz style",
                    "Calibrated uses Android's own haptics where the device has them", KonamiCode.BUZZ_STYLES, settings.labBuzzStyle.coerceIn(0, 3)) {
                    update(settings.copy(labBuzzStyle = it))
                }
        ))
    }

    /** Is Inlay turned on, and is it the keyboard in use? One row that says which, and fixes it with A. */
    private enum class KeyboardState { OFF, OTHER, READY }
    private fun keyboardState(): KeyboardState {
        val imm = getSystemService(InputMethodManager::class.java) ?: return KeyboardState.READY
        val mine = imm.enabledInputMethodList.firstOrNull { it.packageName == packageName } ?: return KeyboardState.OFF
        val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        return if (current == mine.id) KeyboardState.READY else KeyboardState.OTHER
    }
    private fun aynName() = if (android.os.Build.MODEL.orEmpty().contains("odin", ignoreCase = true)) "the Odin's" else "your handheld's"
    private fun isAyn(): Boolean = listOf(android.os.Build.MANUFACTURER, android.os.Build.BRAND, android.os.Build.MODEL)
        .any { it?.lowercase()?.let { v -> "ayn" in v.split(' ', '_', '-') || v.startsWith("odin") } == true }

    /** Help in three cards (U32): stuck first, then learning Inlay, then keeping it. */
    private fun helpPage() = listOf(
        Section("", listOfNotNull(
            // Says it when the keyboard isn't on yet: that is why most people open Help
            DoorRow(FIX_ROW, Sign.FIX, when (keyboardState()) {
                KeyboardState.OFF -> "Inlay is off. Turn it on here"
                KeyboardState.OTHER -> "Another keyboard is on. Pick Inlay here"
                KeyboardState.READY -> if (controls.remote) "The keyboard doesn't show, or report a problem" else "The keyboard, wrong buttons, buzzing, typos"
            }, null, this::fixPage),
            // Find sits on every tab (top right, or in the bottom bar with the keyboard up), but on a small screen it is only
            // a button with no word, and someone looking here for "search" would find nothing: so the Help tab says it too
            if (controls.remote) null else ActionRow(this, "Search settings", "Press {START} on any tab, then type what you want") {
                openFind(heard = true)
            } with Sign.SEARCH
        )),
        Section("", listOf(
            ActionRow(this, "Replay the tour", "A one-minute walkthrough, and the first tips again") {
                FirstTips.ALL.forEach { java.io.File(filesDir, it).delete() }          // the keyboard's own first tips too
                startActivity(Intent(this, WelcomeActivity::class.java))
            } with Sign.TOUR,
            ActionRow(this, "What's new in ${WhatsNew.VERSION}", "The highlights of this update, acted out") {
                startActivity(Intent(this, NewsActivity::class.java))
            } with Sign.WHATS_NEW
        )),
        Section("", listOfNotNull(
            DoorRow("Back up and restore", Sign.BACKUP, "Your settings and learnt words, in one file", null, this::backupPage),
            if (WhatsNew.WINDOWS) windowsDoor() else null,
            DoorRow("About Inlay", Sign.ABOUT, "Updates, changes, ideas and credits", appVersion(), this::aboutPage)
        ))
    )

    /** The other Inlay. Once per place, never a pop-up; it comes with the version that's out the day Windows is ([WINDOWS_URL]). */
    private fun windowsDoor() = DoorRow(WINDOWS_ROW, Sign.PC, "The same keyboard on your PC, with this look", null, this::windowsPage)

    /** What it is and your look's code on top, then the two things you'd do from here. */
    private fun windowsPage() = listOf(
        Section("", listOf(
            ActionRow(this, "Send the link to your PC", if (resources.configuration.screenWidthDp < 420) "Or find inlay-windows on GitHub" else WINDOWS_URL.substringAfter("//")) {
                runCatching { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, WINDOWS_URL), null)) }
            } with Sign.SHARE,
            InfoRow(this, "What comes along", "Theme, highlight colour, key shape, button icons and sounds. Moved buttons and learnt words stay here") with Sign.LOOK
        ), top = WindowsHeader(this, settings))
    )

    /** Emre's other app, with its own icon: one line, in About, and nowhere else. */
    private fun thimbleRow() = ActionRow(this, "Thimble", "A web browser for handhelds, all on the controller") { openPage(THIMBLE_URL) }
        .apply { appIcon = getDrawable(R.drawable.app_thimble) }

    /**
     * What people really got stuck on (Reddit and GitHub, Oct to Dec 2026), in their words. Each row says the answer, and A
     * goes to the setting that fixes it; B comes back to the same row.
     */
    private fun fixPage(): List<Section> {
        fun fix(title: String, sign: Sign, answer: String, to: String) = if (controls.remote) null else
            ActionRow(this, title, answer) { jumpToRow(to, Triple(helpIndex, FIX_ROW, title)) } with sign
        return listOf(Section("", listOfNotNull(
            // One row that always does the next thing: turn it on, pick it, or see which one is picked
            ActionRow(this, KEYBOARD_HELP, when (keyboardState()) {
                KeyboardState.OFF -> "Turn Inlay on in the list that opens"
                KeyboardState.OTHER -> "Pick Inlay in the list that opens. Once is enough"
                KeyboardState.READY -> "Inlay is on. Games with their own keyboard can't use it"
            }) {
                if (keyboardState() == KeyboardState.OFF) startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                else getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
            } with Sign.TROUBLE,
            fix("The wrong button types or closes", Sign.SWAP, "Show Inlay your four face buttons once", ButtonRoles.SETUP),
            fix("The keyboard is small and floats", Sign.FLOATS, "That's TV mode. Turn it off for a full keyboard", "TV mode"),
            fix("Too much buzzing", Sign.VIBRATION, "Turn vibration off, or make it softer", "Vibration"),
            fix("How do I fix a typo?", Sign.TYPING, (if (JobHints.twoStick) "The D-pad moves" else "${t(Job.CURSOR_LEFT)} and ${t(Job.CURSOR_RIGHT)} move") +
                " the text cursor. See every button", Job.CURSOR_LEFT.label),
            // AYN handhelds: holding LB + RB for a second turns on the Odin's own virtual mouse, which looks as if
            // Inlay broke the buttons (Emre, 7 Nov). Only shown on AYN devices.
            if (isAyn()) InfoRow(this, "A mouse cursor showed up?",
                "Holding LB and RB for a second opens ${aynName()} mouse. Hold them again to turn it off, or type with LT and RT") with Sign.POINTER else null
        )), Section("", listOf(
            ActionRow(this, "Still stuck? Report it", "On GitHub, with your device filled in. Needs a free account") { openPage(reportUrl()) } with Sign.REPORT
        )))
    }

    /** The form with its boxes filled in: what someone would have to look up (.github/ISSUE_TEMPLATE/bug_report.yml). Nothing is sent until they send it on GitHub. */
    private fun reportUrl() = android.net.Uri.parse("$SOURCE_URL/issues/new").buildUpon()
        .appendQueryParameter("template", "bug_report.yml")
        .appendQueryParameter("device", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
        .appendQueryParameter("android", android.os.Build.VERSION.RELEASE)
        .appendQueryParameter("version", appVersion()).build().toString()

    /** Opens a web page. No browser here (some TVs): says where to look instead of doing nothing. */
    private fun openPage(url: String) {
        if (runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }.isFailure)
            Toast.makeText(this, "No browser here. On your phone: ${SOURCE_URL.substringAfter("//")}", Toast.LENGTH_LONG).show()
    }

    private fun backupPage() = listOf(
        Section("", listOf(
            ActionRow(this, "Back up settings", "Settings and learnt words, saved to a file") {
                runCatching { startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(Backup.MIME).putExtra(Intent.EXTRA_TITLE, Backup.suggestedName()), REQUEST_BACKUP) }
            } with Sign.BACK_UP,
            ActionRow(this, "Restore from backup", "Swaps your settings and learnt words for the ones in a saved file") {
                runCatching { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*"), REQUEST_RESTORE) }
            } with Sign.RESTORE
        ))
    )

    private fun aboutPage() = listOfNotNull(
        Section("", listOf(
            ActionRow(this, "Get updates automatically", "With Obtainium, a free app that installs new versions") { addToObtainium() } with Sign.UPDATES,
            ActionRow(this, "Every change so far", "The full list for every version, on GitHub") { openPage("$SOURCE_URL/blob/main/CHANGELOG.md") } with Sign.CHANGES,
            ActionRow(this, "Suggest an idea", "Or say hello. Needs a free GitHub account") { openPage("$SOURCE_URL/issues/new/choose") } with Sign.HINTS,
            ActionRow(this, "Source code", "See how Inlay is built") { openPage(SOURCE_URL) } with Sign.SOURCE
        ), top = AboutHeader(this, appVersion())),
        Section("From the same maker", listOf(thimbleRow())),
        Section("Thanks to", listOf(
            InfoRow(this, "Fonts", "Atkinson Hyperlegible Next, Inter, M PLUS Rounded 1c and Press Start 2P (Open Font Licence)"),
            InfoRow(this, "Drawings", "PlayStation controller traced from \"Dualshock 4 Layout.svg\" by Tokyoship (CC BY 3.0). Controller names belong to their makers"),
            InfoRow(this, "Ideas", "Full screen height, after Odin KB")
        )),
        labSection()
    )

    /**
     * Opens Obtainium (or a fork that understands its links) with Inlay ready to add.
     * Without it, opens the releases page so the update can still be downloaded by hand.
     */
    private fun addToObtainium() {
        val add = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("obtainium://add/$SOURCE_URL"))
        val opened = runCatching { startActivity(add) }.isSuccess
        if (!opened) {
            Toast.makeText(this, "Obtainium isn't installed, so here's the download page instead", Toast.LENGTH_LONG).show()
            openPage("$SOURCE_URL/releases")
        }
    }

    /** The version number set in the app's build file, so it's only ever written in one place. */
    private fun appVersion(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName
    }.getOrNull() ?: "1.0.0"

    /** Plays sounds one after another with a calm gap, starting after the tap sound. */
    private fun offOr(value: Int): String = if (value == 0) "Off" else value.toString()

    companion object {
        /** Open Settings at the row with this title (the keyboard's microphone, with no voice app yet). */
        const val EXTRA_GO_TO = "go_to"
        private const val MAX_CONTENT_WIDTH = 720f
        const val PICTURE_PANEL_DP = 300f
        /** The device picture sits beside the page only when the page keeps at least ~380 dp (DESIGN_GUIDE: narrow under 600 dp). */
        const val SIDE_PICTURE_MIN_DP = 600
        const val SHEET_FADE_DP = 12f
        const val EDGE_FADE_DP = 16f        // the page's soft top and bottom edges
        const val COMPACT_ROOM_DP = 150f    // less room than this above the keyboard: rows hide their hints while it's open
        const val MAPPING_WAIT_MS = 8000L        // Button mapping stops waiting for a button after this long
        const val MAPPING_QUIET_MS = 300L        //   and a trigger's twin signal right after it is ignored
        /** Pressed while Button mapping waits: stop waiting (the D-pad can't be mapped, so it's always free to say no). */
        const val FEWER_KEYS_ROW = "Fewer keys"
        /** The Buttons tab's list of jobs, and where Try your buttons shows. */
        /** From this many dp across, all of [PictureChoice] fits in one row at a readable size. */
        private const val SIX_NAMES = 760
        const val YOUR_CONTROLLER = "Your controller"
        const val HOLDING_ROW = "What you're holding"
        const val STICKS_ROW = "My handheld has sticks"
        const val FIX_ROW = "Something not right?"
        const val KEYBOARD_HELP = "Keyboard doesn't show up?"
        const val WHAT_BUTTONS_DO = "What each button does"
        const val HALVES_ROW = "Type each half"
        const val PICK_SECTION = "Pick one to change it"
        const val TEST_WHERE_ROW = "Where the test shows"
        const val TWO_STICK_BUTTONS_ROW = "Buttons that type"
        val MAPPING_CANCEL = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BACK)
        const val BUTTON_TEST_IDLE_MS = 8000L    // the button test ends on its own after this long without a press
        const val BUTTON_TEST_STOP_MS = 700L     // holding B (Back) this long ends it
        const val FULL_TEST_MS = 400L            // Try your buttons growing to full screen, and back
        const val PAGE_FROM_ALPHA = 0.4f         // a new Settings page fades up from here
        const val POSITION_WIDTH_DP = 3f         // the page position bar
        const val POSITION_MIN_DP = 24f          //   its lit part is never shorter than this
        const val POSITION_SETTLE_MS = 700L      //   lit this long after the page last moved, then it settles
        const val SOUND_LATENCY_MS = 30L         // how long a sound takes to be heard after it's played, about
        const val SIGN_IN_MS = Design.MOTION_SIGN   // Look's sign growing in, with its ring
        const val TOP_SNAP_DP = 72f         // closer to the top than this, a scroll goes right to it
        const val PICTURE_DEVICE_DP = 165f    // the Buttons tab's picture, with its caption below
        const val WORDS_PLAIN_BELOW_DP = 360f  // the words under it: Android's normal text size on a screen this low...
        const val WORDS_GROW_DP = 300f         // ...and up to twice that on one this much taller
        const val PICTURE_AIR = 0.9f          // beside the page the most of its room a tall picture (vertical, remote) takes, so it keeps some air
        const val PICTURE_NARROW_DP = 150f
        /** A two-screen handheld is half screens: a little taller, so what its upper one shows can be read. */
        const val PICTURE_NARROW_DUAL_DP = 176f
        const val PICTURE_IN_DOOR_MIN_DP = 480
        const val CLOSE_DELAY_MS = 140L
        const val JUMP_DEDUPE_MS = 80L
        const val FIND_SETTLE_MS = 60L
        const val FIND_GLIDE_MS = 420L      // the page's glide to a found row: calm enough to follow with the eye     // after the page and the keyboard have moved, before Find's row is brought into view       // a trigger sent as a button and an axis counts once (the keyboard uses the same)
        /** The project's web page (e.g. on GitHub). Leave empty to hide the "Source code" row. */
        const val WINDOWS_URL = "https://github.com/dakingeman/inlay-windows"
        const val THIMBLE_URL = "https://github.com/dakingeman/thimble"
        const val WINDOWS_ROW = "Inlay for Windows"
        const val SOURCE_URL = "https://github.com/dakingeman/inlay"
        private val HOLD_LABELS = listOf("Shortest", "Short", "Medium", "Long", "Longest")
        val STICK_LABELS = listOf("Slowest", "Slow", "Medium", "Fast", "Fastest")
    }
}

private const val REQUEST_BACKUP = 41
private const val REQUEST_RESTORE = 42
