package com.example.gridime

import android.graphics.Color
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator

/**
 * Inlay design tokens: the single source of truth for how the app looks,
 * moves, sounds and feels. Every screen reads from here instead of inventing numbers.
 * See DESIGN_GUIDE.md for the reasoning behind each value.
 */
object Design {

    // ---- Spacing: everything sits on a 4 dp grid ---------------------------
    const val SPACE_XS = 4f
    const val SPACE_S = 8f
    const val SPACE_M = 12f
    const val SPACE_L = 16f
    const val SPACE_XL = 24f
    const val SPACE_XXL = 32f

    // ---- Keys -------------------------------------------------------------
    /** A letter key's height at the normal size, in dp. No key on the keyboard is ever shorter (Lean keys folds rows; it never squeezes them). */
    const val KEY_DP = 31f

    // ---- Corners: nested shapes share a centre -----------------------------
    // Inner radius = outer radius - the gap between them, so curves stay parallel.
    const val RADIUS_CARD = 22f
    const val CARD_INSET = 4f
    const val RADIUS_ROW = RADIUS_CARD - CARD_INSET      // 18: rows sit inside cards
    const val RADIUS_PILL = 999f

    // ---- Strokes -------------------------------------------------------------
    const val STROKE_ICON = 1.8f       // every line icon in the app (keyboard, Settings, tour)
    const val STROKE_BADGE = 1.3f      // button badges' glyphs, times the badge's size
    const val STROKE_FOCUS = 2f        // the one focus ring: Settings rows and tabs, in the highlight colour
    const val STROKE_HAIRLINE = 1f     // card edges, dividers, every hairline

    // ---- Icons (Icons.kt): one family, one line --------------------------------
    const val ICON_CHEVRON = 4.5f      // half height of every chevron (rows that open, option pickers)
    const val ICON_CHECK_WEIGHT = 1.2f // a tick on a filled circle reads a touch heavier than a plain line icon

    // ---- Button badges: three sizes, one spacing (dp, times the badge size) ----
    const val BADGE_INLINE = 1.25f     // inside a sentence: subtitles, the control bar, "Undo"
    const val BADGE_ROW = 1.45f        // hint lists: the Button guide, tabs, the tour's rows
    const val BADGE_COMPACT = 1.1f     // the tour on short screens
    const val BADGE_GAP = 3f           // between two badges in one group
    const val BADGE_TEXT_GAP = 6f      // between a badge and its words (or a "+")

    // ---- Surfaces (Settings). On OLED, depth comes from light, not shadow. ----
    val SURFACE_BG: Int = Color.BLACK
    val SURFACE_CARD: Int = Color.parseColor("#111114")
    val SURFACE_RAISED: Int = Color.parseColor("#1C1C21")          // focused row
    // How you type (WayCards): a small keyboard of solid keys, the chosen card's brighter, one that can't be used darker
    val WAY_CARD: Int = Color.parseColor("#18181C")
    val WAY_KEYS: Int = Color.parseColor("#5A5E6B"); val WAY_KEYS_ON: Int = Color.parseColor("#8A8D98"); val WAY_KEYS_OFF: Int = Color.parseColor("#454852")
    // What's new close-ups (WhatsNewShowcase): the keyboard's graphite, drawn small
    val SHOWCASE_PANEL: Int = Color.parseColor("#0B0C0F")         // the window around a close-up
    val SHOWCASE_KEY: Int = Color.parseColor("#1C1D22")           // a key
    val SHOWCASE_KEY_INK: Int = Color.parseColor("#E8E8EA")       // its letter
    val SHOWCASE_FIELD: Int = Color.parseColor("#121318")         // a text box
    // The demo apps' flat cover art (docs/visuals-src/VISUAL_SYSTEM.md 6): base and shape tones
    val COVER_BLUE: Int = Color.parseColor("#3F63B8"); val COVER_BLUE_SHAPE: Int = Color.parseColor("#5F89DB")
    val COVER_TERRACOTTA: Int = Color.parseColor("#B65C34"); val COVER_TERRACOTTA_SHAPE: Int = Color.parseColor("#DA8459")
    val COVER_GREEN: Int = Color.parseColor("#2F8A66"); val COVER_GREEN_SHAPE: Int = Color.parseColor("#50B08B")
    val COVER_PURPLE: Int = Color.parseColor("#7650B8"); val COVER_PURPLE_SHAPE: Int = Color.parseColor("#9B79DA")
    val EDGE_CARD: Int = Color.parseColor("#14FFFFFF")             // 8 % white hairline
    val EDGE_DIVIDER: Int = Color.parseColor("#0FFFFFFF")          // 6 % white hairline
    val TEXT_PRIMARY: Int = Color.WHITE
    val TEXT_SECONDARY: Int = Color.parseColor("#9A9DA5")          // 6.95:1 on the card, 6.25:1 on a focused row
    val TRACK: Int = Color.parseColor("#2E2E35")                   // control tracks, dots, the tour window's edge
    val SWITCH_OFF_TRACK: Int = Color.parseColor("#4A4B55")      // visible against the card; the light knob says "off"
    val DOT_IDLE: Int = Color.parseColor("#76797F")                // progress dots not yet reached: 3:1 on the brightest point of the tour's backdrop (TourContrastTest)
    /** The same two on Inlay's light, which is brighter than a card: only for what stands straight on it (welcome, What's new, the button test). */
    val LIGHT_TEXT_SECONDARY: Int = Color.parseColor("#A4A7AF")
    val LIGHT_DOT_IDLE: Int = Color.parseColor("#84878E")
    val SWITCH_OFF_KNOB: Int = Color.parseColor("#C8C8CE")
    /** The one dark ink: text and marks on the highlight colour and on light surfaces. */
    val INK_DARK: Int = Color.parseColor("#0B0F17")
    /** The one light ink for drawn letters (device labels, Switch's face letters): the brand's "paper". */
    val INK_LIGHT: Int = Color.parseColor("#F2F3F5")
    /** Inlay teal: the brand colour, the app icon's colour and the default highlight. */
    val BRAND_ACCENT: Int = Color.parseColor("#72D6E8")

    // ---- The Konami Code's reward (SecretReward.kt): an old game screen ---------------
    val SECRET_INK: Int = Color.parseColor("#08090C")          // the screen's black
    val SECRET_GREY: Int = Color.parseColor("#7A7D8B")         // quieter words, mid stars: 4.87:1 on the screen's black (was 4.11, under the 4.5 text rule; 8 Nov)
    val SECRET_DIM: Int = Color.parseColor("#343640")          // far stars
    val SECRET_BODY: Int = Color.parseColor("#14151A")         // the lifted-out screen's bezel
    val SECRET_OUTLINE: Int = Color.parseColor("#A7AEBC")      // the bezel's outline: the device pictures' line colour
    // The device pictures' own colours (the device kit's), for what is drawn on and beside them: the small keyboard, the small TV
    val PICTURE_BODY: Int = Color.parseColor("#1C1F26")
    val PICTURE_SCREEN: Int = Color.parseColor("#0C0D11")
    val PICTURE_KEY: Int = Color.parseColor("#333844")
    val PICTURE_KEY_QUIET: Int = Color.parseColor("#23272F")
    val SECRET_CARD_BG: Int = Color.parseColor("#101630")      // Memory card's save screen
    val SECRET_CARD_LINE: Int = Color.parseColor("#46548C")
    const val SECRET_DIM_ALPHA = 158                           // the page behind a lifted-out screen
    const val SECRET_SCANLINE_ALPHA = 48
    /** The retro themes' lips: the darker edge under each chunky key (the reward's pixel versions use them too). */
    val BLUEPRINT_HIGHLIGHT: Int = Color.parseColor("#F2F6FF")     // white pencil
    val BLUEPRINT_GRID: Int = Color.parseColor("#11284C")          // the drawing paper's lines
    val TERMINAL_AMBER: Int = Color.parseColor("#FFB43A")          // letters and highlight
    val RETRO_BRICK_LIP: Int = Color.parseColor("#A2A2A0")
    val RETRO_INDIGO_LIP: Int = Color.parseColor("#3A3468")
    val RETRO_JEWEL_LIP: Int = Color.parseColor("#070807")
    /** 1.3 (5 Nov): colours sampled from photos of each console and its controller, kept flat. */
    val RETRO_BRICK_HIGHLIGHT: Int = Color.parseColor("#2A4FB0")   // a blue cursor (the cross button's blue)
    val RETRO_BRICK_SPECIAL: Int = Color.parseColor("#505052")     // the controller's dark grey buttons (space)
    val RETRO_BRICK_RIDGE: Int = Color.parseColor("#8F8F8D")       // the lid's ridges along the top
    val RETRO_BRICK_CIRCLE: Int = Color.parseColor("#F08A8A")      // the four symbols, two on each side:
    val RETRO_BRICK_TRIANGLE: Int = Color.parseColor("#5CC9AE")    // shift and ?123 on the left,
    val RETRO_BRICK_SQUARE: Int = Color.parseColor("#E99BD3")      // delete and Enter on the right
    val RETRO_BRICK_CROSS: Int = Color.parseColor("#8FA9E8")
    val RETRO_INDIGO_HIGHLIGHT: Int = Color.parseColor("#2FCB8C")  // the big A button's green, a touch lighter so it stands out 3:1 on the keys
    val RETRO_INDIGO_DELETE: Int = Color.parseColor("#E8414B")     // the small red B
    val RETRO_INDIGO_LAYER: Int = Color.parseColor("#F7C702")      // the yellow C-stick
    val RETRO_INDIGO_VENT: Int = Color.parseColor("#332D5E")       // the side vent's grid along the top
    val RETRO_JEWEL_GREEN: Int = Color.parseColor("#7DC243")       // the lit jewel (the space bar)
    val RETRO_JEWEL_HIGHLIGHT: Int = Color.parseColor("#9BE04A")   // the jewel's glow, for the highlight and the controls
    val RETRO_JEWEL_FIN: Int = Color.parseColor("#242624")         // the side fins along the top bar
    val RETRO_JEWEL_FIN_BAR: Int = Color.parseColor("#121312")     // ...on their own darker band
    const val RETRO_JEWEL_FIN_DP = 1.5f
    const val RETRO_JEWEL_FIN_GAP_DP = 6f
    /** Gloss white: waiting for the next secret (PS2, Xbox 360, Wii); kept in Palette.later. */
    val RETRO_WHITE_HIGHLIGHT: Int = Color.parseColor("#0E86BE")   // a soft blue glow, deep enough to show on white
    val RETRO_WHITE_STRIPE: Int = Color.parseColor("#E6E6E6")      // the menu's fine stripes
    val RETRO_WHITE_GLOSS: Int = Color.parseColor("#78EEF4FA")
    val RETRO_SHADOW: Int = Color.parseColor("#24000000")          // the white tiles' soft shadow
    /** Button setup (ButtonSetupView): the four buttons as a big diamond, one thing to do at a time. */
    const val SETUP_BUTTON_DP = 36f    // each button's circle
    const val SETUP_SPREAD_DP = 86f    // from the middle to each button
    const val SETUP_ROOM_DP = 540f     // the screen height those are made for (shorter screens scale them down)
    const val SETUP_PULSE_MS = 1200L   // the button to press breathes once in this long
    const val SETUP_SWELL_MS = 260L    // a pressed button swells for this long, so you see which one it heard
    const val SETUP_FINISH_MS = 700L   // "Done" shows this long before the setup closes
    const val SETUP_LEAVE_HOLD_MS = 800L // holding Start this long leaves the setup (nothing changes)
    val SETUP_SELECT: Int = Color.parseColor("#6CC24A")   // Select: green, as a yes
    val SETUP_CLOSE: Int = Color.parseColor("#F0503C")    // Close: red, as a no
    /** A held D-pad: one move, this pause, then a move every [DPAD_REPEAT_MS] (the keyboard and Find share it). */
    const val DPAD_REPEAT_DELAY_MS = 230L
    const val DPAD_REPEAT_MS = 80L
    /** D-pad speed (Settings → Controller → Sticks and D-pad), Slowest to Fastest; Medium is the pace above (1.3, a held D-pad). */
    val DPAD_REPEAT_DELAYS_MS = longArrayOf(380L, 300L, DPAD_REPEAT_DELAY_MS, 180L, 140L)
    val DPAD_REPEATS_MS = longArrayOf(140L, 105L, DPAD_REPEAT_MS, 62L, 48L)
    /** Hold for accents: how long nothing shows, by the player's own step (0 to 4). The tray then rises over MOTION_REVEAL; without animations that time is waited too, so the hold is the same length. */
    fun accentWait(step: Int, animated: Boolean) = MOTION_REVEAL_WAIT + 100L * step.coerceIn(0, 4) + if (animated) 0L else MOTION_REVEAL
    /** The same for a stick pushed all the way, by Stick speed (0 to 4); Medium keeps the D-pad's pace. */
    val STICK_DELAYS_MS = longArrayOf(330L, 280L, 230L, 200L, 170L)
    val STICK_REPEATS_MS = longArrayOf(130L, 105L, 80L, 65L, 52L)
    fun stickDelay(speed: Int) = STICK_DELAYS_MS[speed.coerceIn(0, STICK_DELAYS_MS.lastIndex)]
    fun stickRepeat(speed: Int) = STICK_REPEATS_MS[speed.coerceIn(0, STICK_REPEATS_MS.lastIndex)]
    fun dpadDelay(speed: Int) = DPAD_REPEAT_DELAYS_MS[speed.coerceIn(0, DPAD_REPEAT_DELAYS_MS.lastIndex)]
    fun dpadRepeat(speed: Int) = DPAD_REPEATS_MS[speed.coerceIn(0, DPAD_REPEATS_MS.lastIndex)]
    const val RETRO_LIP_SHADE = 0x40   // the lip: the key's own colour, a quarter darker
    const val RETRO_LIP_DP = 3f        // the darker lip under each chunky key
    const val RETRO_RIDGE_GAP_DP = 6f  // ridges: one line every 6 dp along the top
    const val RETRO_STRIPE_GAP_DP = 4f // stripes: one line every 4 dp
    // Materials (1.3)
    const val RETRO_GRAIN_TILE = 64    // the speckle's tile, in grains
    const val RETRO_GRAIN_DP = 0.75f   // one grain, in dp: fine enough to read as texture, not noise
    const val RETRO_JEWEL_GLOW = 0x78  // a lit button's bright centre (white over the key colour)
    const val RETRO_JEWEL_RIM = 0x55   // ...and its darker rim
    const val RETRO_X_BAND = 0.34f     // the lid's X: each arm's width, against the keyboard's height
    const val RETRO_GRID_GAP_DP = 5f   // the vent grid: a square every 5 dp
    const val RETRO_CLEARING_PAD_DP = 6f // the clear space round each top bar word on a patterned bar
    const val RETRO_RIB_GAP_DP = 5f    // upright ribs: one every 5 dp
    const val RETRO_JEWEL_SOFT = 150   // a flat jewel's soft glow: the lit centre at this strength, fading out
    const val STROKE_JEWEL_RIM = 1.5f  // a lit key's darker rim
    val RETRO_WHITE_CLEAR: Int = Color.parseColor("#00FFFFFF") // white with no strength: where a shine fades out
    const val RETRO_INK_MIN = 4.6      // a coloured label must still read 4.5 : 1 (a little over, for soft edges)
    val LAB_PROBLEM: Int = Color.parseColor("#FF7878")         // test builds only: what went wrong, in red
    const val MOTION_SIGN = 520L       // the spark sign growing in (with its ring), after the tab has made room
    const val MOTION_SIGN_DELAY = 200L //   on a row: once the page has settled
    const val STROKE_SIGN = 1.5f       // the sign's ring

    // ---- The tour and What's new backdrop (Backdrop.kt) --------------------------
    val BACKDROP_TOP: Int = Color.parseColor("#16171C")      // graphite, never flat black
    val BACKDROP_MID: Int = Color.parseColor("#101115")
    val BACKDROP_BOTTOM: Int = Color.parseColor("#0B0B0E")   // "Ink", the brand's darkest
    const val BACKDROP_GRAIN = 6                              // fine grain against banding: up to 6/255 per pixel and colour

    // ---- Button badges (BadgePainter.kt) ---------------------------------------
    val BADGE_PLATE: Int = Color.parseColor("#F20A0A0D")     // the dark plate every badge sits on
    val BADGE_EDGE: Int = Color.parseColor("#4DFFFFFF")      // its 30 % white edge
    val BADGE_INK: Int = Color.WHITE                         // glyphs and words on the plate
    const val BADGE_DPAD_REST = 0x52                          // the D-pad badge's quiet cross (32 %); the pressed arm is solid
    /** Face button colours, as the controllers print them (badges and device pictures alike). */
    val FACE_XBOX = mapOf("A" to Color.parseColor("#6CC24A"), "B" to Color.parseColor("#F0503C"),
        "X" to Color.parseColor("#3E9BFF"), "Y" to Color.parseColor("#F5C518"))
    val FACE_PLAYSTATION = mapOf("A" to Color.parseColor("#8FB4FF"), "B" to Color.parseColor("#FF6B6B"),
        "X" to Color.parseColor("#F59BD5"), "Y" to Color.parseColor("#4DD6B5"))   // cross, circle, square, triangle

    // ---- Keyboard veils (alpha, 0-255) -------------------------------------------
    const val SCRIM_ACCENTS = 0xA6        // the keyboard dims behind the accent tray (65 %)
    const val SPOTLIGHT_DIM = 0x66        // What's new's spotlight: everything round the focus dims (40 %, studio Motion recipe)
    const val SCRIM_ACCENTS_CLEAR = 0x8C  //   on the see-through theme, with black (55 %)
    const val TRAY_CLEAR = 0xE6           // the accent tray itself on the see-through theme (90 %)
    const val PANEL_TV = 0xF2             // the floating TV panel over the app or game (95 %)
    const val SHADOW_CLEAR = 0x99         // letters' soft shadow on the see-through theme (60 %)
    const val ALPHA_INACTIVE = 90         // a control that isn't being used: the colour slider's resting ring
    // The see-through theme: 0 = a dark veil behind the keys, 10 = fully clear. Keys keep a dark tint at every level.
    const val CLEAR_VEIL = 0.6f           // the veil's strength at 0
    const val CLEAR_KEY = 0.88f           // letter keys' darkness at 0 ...
    const val CLEAR_SPECIAL = 0.96f       // ... and the special keys'
    const val CLEAR_KEY_FADE = 0.30f      // how much lighter both get at 10: letters stay 5:1 even on a white app behind
    const val CLEAR_FOCUS_EDGE = 0xCC     // the highlight's dark edge on the see-through theme (80 %)

    // ---- The keyboard highlight's rings (design units) --------------------------
    const val RING_GLOW = 2.5f            // Glow: the soft ring on the key's edge
    const val RING_GLOW_TV = 3f           //   in TV mode, read from across the room
    const val RING_GAP = 1.5f             //   the hairline of key between the ring and the fill
    const val RING_OUTLINE = 3f           // Outline: the crisp ring
    const val ALPHA_GLOW_TV = 0x8C        // the TV glow ring's strength (55 %)

    // ---- Faint and tinted (alpha, 0-255). Three faint steps, three accent strengths. ----
    const val ALPHA_FAINT_LINE = 0x0F  //  6 %: dividers
    const val ALPHA_FAINT = 0x14       //  8 %: edges, quiet fills
    const val ALPHA_FAINT_STRONG = 0x1F // 12 %: lifted fills, strong dividers
    const val ALPHA_TINT_TAG = 0x26    // 15 %: "this is yours" (tags: tint, never a ring)
    const val ALPHA_TINT_SOFT = 0x40   // 25 %: shift once, the active tool
    const val ALPHA_TINT_GLOW = 0x59   // 35 %: glow, lift, text selection
    const val ALPHA_WAY_LIT = 0x9E     // 62 %: the lit key on a How you type card that isn't chosen
    const val ALPHA_LIFT_MAX = 0xB3    // 70 %: the most the Lift highlight's tint may take to reach 3:1
    const val ALPHA_POINTED = 0xB3     // a device button pointed at, not pressed: its ring alone at 70 %
    const val ALPHA_STICK_RIM = 115    // the clicked-in stick's inner rim, dark ink on your colour (45 %)
    const val ALPHA_INK_SOFT = 170     // quiet labels and icons (all measured above 4.5:1)
    const val WALLPAPER_DEEPEN = 140   // the Wallpaper theme's ground: its darkest colour, 55 % of the way to black
    const val ALPHA_INK_STRONG = 210   // chip text, digits

    // ---- Type (sp in Settings and the tour, design units on the keyboard) -------
    // One scale: 12 · 14 · 16 · 20 · 24 · 28. Nothing anywhere is ever smaller than TYPE_MIN
    // (Android TV's minimum), so text never shrinks below it to fit; layouts make room instead.
    // The signs of Settings (Sign.kt): half their size, and the room they take before the name
    const val SIGN_ROW = 9.5f
    const val APP_ICON = 40f          // another app's icon at the start of its row
    const val SIGN_ROW_ROOM = 36f
    const val SIGN_TAB = 7.2f
    const val SIGN_TAB_ROOM = 22f
    const val SIGN_TAB_PAD = 13f    // a tab's side padding while it carries its sign; a little less where that makes all six fit
    const val SIGN_TAB_PAD_MIN = 10f
    const val ALPHA_SIGN = 205      // at rest a little quieter than the words (4.7 : 1 on a card), so the name is read first

    const val TYPE_MIN = 12f
    const val TYPE_SECTION = 14f    // section labels, eyebrows: sentence case, medium, quiet colour (was 12, in capitals, until 30 Oct 2026)
    const val TYPE_CAPTION = 14f    // subtitles, captions, tabs, option pickers
    const val TYPE_ROW = 16f        // row titles, values, body text
    const val TYPE_TITLE = 20f      // titles on short screens
    const val TYPE_HEADER = 24f     // titles on wide screens, the row chevron
    const val TYPE_DISPLAY = 28f    // one big line per screen (the tour)
    // Keyboard (design units, times the keyboard's size): its own small scale
    const val TYPE_KEY = 19f        // letters
    const val TYPE_KEY_DIGIT = 22f  // the number pad
    const val TYPE_KEY_ACCENT = 16f // number row digits
    const val TYPE_KEY_TRAY = 18f   // accent tray letters: the tray's keys are the strip's full height (30 Oct 2026)
    const val TYPE_KEY_WORD = 14f   // word suggestions
    const val TYPE_KEY_LABEL = 13f  // ?123, space bar, tools, clipboard
    const val TYPE_CHIP = 12f       // hint chips

    // ---- Motion (ms). Fast enough to never make you wait. ------------------
    const val MOTION_FOCUS = 50L       // Fluid's highlight glide between keys (only the last 10 %, see below)
    const val MOTION_GHOST = 90L       // Subtle: the highlight is on the new key at once; the spot it left fades this long
    const val MOTION_FOCUS_MIN = 30L   // while a direction is held and repeating
    const val MOTION_FOCUS_JUMP = 0.9f // share of the way the highlight jumps on the very first frame (8 Nov: snappier)
    const val MOTION_PRESS = 110L      // key squeeze and release
    const val PRESS_SQUEEZE = 0.92f    //   a pressed key shrinks to this, then springs back over MOTION_PRESS (no overshoot)
    const val PRESS_SQUEEZE_WRAP = 0.94f //   the gentler squeeze when the highlight wraps round to the other edge
    // The keyboard's light (1.4): letters and colours light up, keys stay where they are. Nothing overshoots, a press ends it at once.
    const val LIGHT_OPEN = 230L        // opening: letters and icons from faint to full
    const val LIGHT_OPEN_HEAD = 30f    //   already this far into the curve (LIGHT_OPEN + this long) in the first frame
    const val LIGHT_REOPEN = 400L      //   closed and opened again within this: no light
    const val LIGHT_KEY = 100L         // the symbols page: one key's label lights up in this long
    const val LIGHT_REACH = 100L       //   and the key furthest from ?123 starts this much later
    const val LIGHT_KEY_FROM = 0.5f    //   from this strength
    const val LIGHT_WAVE = 560L        // a new theme spreads from the highlighted key
    const val LIGHT_WAVE_EDGE = 190f   //   with an edge this soft (design units)
    const val LIGHT_WAVE_GLOW = 0x2B   //   and your highlight's light on that edge (17 %, Emre 25 Dec: subtle, never a flash) when two themes are too alike to see one replace the other
    const val LIGHT_WAVE_ALIKE = 14f   //   that alike: their grounds this close (of 255)
    const val LIGHT_WAVE_APART = 28f   //   from this far apart there's no light, the change shows by itself
    const val LIGHT_WAVE_TAIL = 330f   //   the light is wider than the edge and trails behind it (design units)
    const val LIGHT_WAVE_FADE = 3f     //   it is full after a third of the way, and gone again at the end
    const val PART_MS = 180L           // Split: the keyboard parts into its two halves, or closes up again (EASE_STANDARD: moving around, never past its place)
    const val LIGHT_SLOW_FRAME = 40L   // a device that takes this long between frames, this many times in one spread, is too slow for it:
    const val LIGHT_SLOW_FRAMES = 3    //   the new theme shows at once, and so do the next ones
    const val LIGHT_SLOW_PICTURE = 100L //  the same when only taking the old theme's picture takes this long
    val EASE_WAVE: Interpolator get() = PathInterpolator(0.35f, 0.05f, 0.2f, 1f)   // sets off gently, settles slowly
    // A chunky key (the themes with a lip) goes down onto its lip and stays there while it's held
    const val KEY_DOWN_MIN = 45L       // down at least this long
    const val KEY_UP = 220L            // coming back up, critically damped at KEY_UP_STIFFNESS: 99.8 % there by then
    const val KEY_UP_STIFFNESS = 1500f
    const val KEY_DOWN_SHADE = 0x1A    // 10 % darker down there
    // Try your buttons: ten small lights that follow the hidden code (FollowLights)
    const val LIGHTS_IN = 420L; const val LIGHTS_OUT = 300L; const val LIGHTS_ONE = 200L   // all of them coming and going, one of them changing
    const val LIGHTS_DRAIN = 28L       // a slip: they go out right to left, this far apart
    const val LIGHTS_LINGER = 1600L    //   and stay faint this long before they fade
    const val LIGHTS_DP = 4.2f         // half a light, or less so that all ten (41 of these) keep to LIGHTS_WIDTH of the screen
    const val LIGHTS_WIDTH = 0.74f
    const val LIGHTS_REST = 0.24f      // an unlit one, against a lit one
    const val MOTION_FADE = 140L       // hint chips appearing
    /** Landscape screens at least this wide put things side by side (small 4:3 handhelds are about 480). */
    const val WIDE_MIN_DP = 440
    const val TIPS_WAIT_MS = 250L      // Shift held this long before its tips come: a quick capital never flashes them
    const val PILL_STAY_MS = 1500L     // the quick switch's pill, from the last switch until it goes
    const val MOTION_CONTROL = 200L    // switches, option pickers, tabs
    const val MOTION_GUIDE = 240L      // the key and the button a lesson asks for light up
    const val STAGE_DRIFT_STEP = 66L                // Inlay's light takes a step this often: about a seventh of a shade each
    const val MOTION_PAGE = 160L       // settings page change (the new page comes up from 40 %, never from blank)
    const val MOTION_PANEL = 260L      // keyboard preview sliding in and out
    const val MOTION_REVEAL_WAIT = 150L // the accent tray waits this long (a tap never opens it), then
    const val MOTION_REVEAL = 200L     //   rises in this long
    const val MOTION_POP = 180L        // a tag popping in
    const val MOTION_FLASH = 260L      // a device button lighting for a moment
    const val MOTION_SHOWCASE_OUT = 160L // the welcome showcase: old device leaves (EASE_IN)
    const val MOTION_SHOWCASE_IN = 340L  //   new one arrives (EASE_OUT)
    const val MOTION_GLIDE = 560L      // the two-screen handheld: from the whole device to its buttons, or back (EASE_GLIDE)
    const val MOTION_MORPH = 420L      // the vertical handheld changing into its stick version (under 500: no drag)
    const val MOTION_HOLD_WAIT = 120L  // a held button: a tap is over before the hold mark starts
    const val MOTION_HOLD_BACK = 260L  // held to do something and let go early: a full mark runs back in this long
    const val MOTION_HOLD = 380L       //   then it sweeps round in this long (EASE_STANDARD)
    // Hold Enter to send (U33). Sending can't be taken back, so it asks for more than any other hold: a relaxed press is over
    // before anything shows, and the fill leaves half a second to change your mind
    const val MOTION_SEND_WAIT = 200L  // nothing shows yet
    const val MOTION_SEND = 500L       //   then the fill runs across, evenly
    const val MOTION_SENT = 260L       // sent: stays this long, full, then MOTION_FADE
    const val MOTION_PILL_IN = 170L    // Fewer keys: the pill starts to come in here, and is there when the fill sets off
    const val MOTION_LOOP_RESET = 260L // the tour's loop bar: the full bar fades as the next run begins
    const val MOTION_BLINK = 530L      // the demo text box's cursor: on, off (Android's own blink rate)
    const val MOTION_BLINK_HOLD = 400L //   and it stays lit this long after every change, like a real one
    const val MOTION_STICK_SWAY = 1800L // a device picture's stick showing its direction: one full left-right

    /** Emphasized decelerate: a quick start that settles softly (Material 3). */
    val EASE_OUT: Interpolator get() = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
    /** Emphasized accelerate: for things leaving the screen (Material 3). */
    val EASE_IN: Interpolator get() = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)
    /** Standard: for things that move on screen and stay (panels, pages, a switch's thumb, a tab's fill). */
    val EASE_STANDARD: Interpolator get() = PathInterpolator(0.2f, 0f, 0f, 1f)
    /** A large picture moving a long way: it sets off and arrives gently, and never covers much ground in one frame. */
    val EASE_GLIDE: Interpolator get() = PathInterpolator(0.4f, 0f, 0.2f, 1f)
    /**
     * The one rule for fades and slides: arriving eases out (fast, then settles), leaving eases in (gathers, then
     * goes), moving around eases in and out (EASE_STANDARD), looping is linear. The keyboard's highlight is the one
     * exception: it jumps most of the way at once and only the end glides, so typing never waits for it.
     */
    fun ease(arriving: Boolean): Interpolator = if (arriving) EASE_OUT else EASE_IN

    // ---- Type details ------------------------------------------------------------
    /** The interface's font (Settings, the tour, What's new). The keyboard has its own choice in Settings. */
    val UI_FONT = R.font.atkinson_next
    const val WEIGHT_TEXT = 400
    const val WEIGHT_STRONG = 600
    /** Big titles sit a little tighter (about -1.5 %): large bold letters look loose at their default spacing. */
    const val TRACKING_TITLE = -0.015f
    /** Small grey text that may run to two lines: room between the lines to read it. */
    const val LINE_CAPTION = 1.3f
    /** Numbers that change in place (a slider's value, "2 OF 7") get even-width digits, so they don't wobble. */
    const val NUMBERS_TABULAR = "tnum"

    // ---- Sound -----------------------------------------------------------------
    // Loudness lives in the sound files: every pack is mastered to one hierarchy,
    // measured as felt loudness (small-speaker weighting). The app plays them 1:1,
    // so a sound is exactly as loud in Settings as on the keyboard.
    // Frequent = lighter; triggers and lock carry a little more weight.
    const val SOUND_MOVE = 1f
    const val SOUND_KEY = 1f
    const val SOUND_MODIFIER = 1f
    const val SOUND_CONFIRM = 1f
    const val SOUND_GAIN_JITTER = 0.05f   // ±5 % loudness per play; pitch never moves
    const val SOUND_LATE_MS = 150L        // a sound still loading when it's asked for plays within this, or not at all
    const val SOUND_STEP_DB = 2.0         // each volume step; the default 7 is 6 dB under the top

    // ---- Haptics -------------------------------------------------------------
    // Small vibration motors need a short full-power "kick" to spin up, or a
    // light pulse is never felt. Every pulse starts with this kick.
    const val HAPTIC_KICK_MS = 8L

    // ---- The welcome and What's new (Stage.kt) ----------------------------------
    val NEWS_NEW = Color.parseColor("#B79CFF")       // the three kinds of news, always with their word
    val NEWS_BETTER = Color.parseColor("#7DB4FF")
    val NEWS_FIXED = Color.parseColor("#6FD69A")
    val STAGE_KEY_COLD = Color.parseColor("#24262D") // the cover's keys before they're lit
    val STAGE_DARK = Color.parseColor("#050507")     // the page of the theme you have to find
    val STAGE_FACE_OFF = Color.argb(165, 15, 16, 19) // over a button that isn't asked about
    const val STAGE_CUE_LIT = 90                     // a button in the shortcut, held down (of 255)
    const val STAGE_QUIET = 175                      // the quiet words, in a theme's own ink
    const val STAGE_WORD_OFF = 62                    // the letters still to type
    const val STROKE_STAGE = 3f                      // the ring round a button that just got a new job
    const val STROKE_STAGE_TICK = 2.2f               // the ticks and plus signs
    const val MOTION_FOLD = 24f                      // Fewer keys, one keyboard turning into the other: how eagerly (per second); all but there after a fifth of a second
    const val MOTION_STAGE = 150L                    // a new page: there at once at half light, full in this long
    const val STAGE_FIRST = 0.5f
    val STAGE_TILE = Color.parseColor("#131419")     // a tile, waiting its turn
    val STAGE_TILE_ON = Color.parseColor("#1B1D24")  // the one moving now
    const val STAGE_DEVICE_LINE = 1.2f               // the device pictures on these pages: 3 pixels instead of 2.5, so the line is even all round
    val STAGE_TILE_KEY = Color.parseColor("#2A2C34") // a key on a tile
    val STAGE_SCREEN_EDGE = Color.argb(38, 255, 255, 255) // the thin line round a pictured screen
    val STAGE_TILE_EDGE = Color.parseColor("#2B2E36") // a tile's edge, solid
    const val STAGE_SIGN_LINE = 0.17f                // a sign's line, as a share of half its size (24 wide: 2)
    val STAGE_GLASS = Color.parseColor("#0F1115")    // a drawn device, as in the device pictures
    val STAGE_FRAME = Color.parseColor("#A7AEBC")    // the line of a drawn device
    val STAGE_RULE = Color.argb(22, 255, 255, 255)   // the thin line between two rows of the list
    val STAGE_SHELF = Color.argb(14, 255, 255, 255)  // the PC's own bar, along the bottom of its screen
    val STAGE_SHELF_ICON = Color.argb(60, 255, 255, 255)
    const val STROKE_STAGE_DEVICE = 2.2f
    const val STROKE_STAGE_SWATCH = 1.5f             // a theme's own little key, times its size
    const val STAGE_FIELD_KEY = 120                  // the cover's quiet keys at their clearest (of 255)
    const val STAGE_FIELD_EDGE = 16                  //   their edge
    const val STAGE_FIELD_GLOW = 60                  //   and what the light adds to it, close by
    const val STAGE_WAS = 90                         // the button a job had before (of 255)
    val STAGE_SIGN_QUIET = Color.parseColor("#8F939D") //   and those that rest
    val STAGE_SIGN_INK = Color.parseColor("#D5D8DF") // the signs beside the small news
    val STAGE_LOGO_WORDS = Color.parseColor("#C9CCD3") // "for Windows", after the logo
    const val STAGE_TRACK = 30                       // the track behind a page's switch, in its quiet ink (of 255)
    /** Three wallpapers (sky from top to bottom, sun, the hills from far to near) and what Android makes of each: the theme's ground, its keys and its highlight. */
    val STAGE_WALLPAPERS = listOf("#3A2A5E #F19A72 #FFE3BD #B8606B #7A3F5E #3E2648 #140A06 #442A22 #FFB59B", "#17505C #C6E3A8 #FFF8D8 #6FAE8C #37776B #174848 #060E08 #223526 #9CD49F", "#161C50 #8B8FE8 #F4F1FF #5D62BC #3A3F8E #1E2360 #0A0C14 #2C2F42 #BAC3FF").map { it.split(' ').map(Color::parseColor) }
    // The desktop on the Inlay for Windows page: the Windows app's own approved pictures (P18)
    val PC_WALL = Color.parseColor("#0C111C")
    val PC_WALL_TEAL = Color.argb(150, 38, 92, 110)
    val PC_WALL_BLUE = Color.argb(150, 52, 74, 134)
    val PC_EDGE = Color.parseColor("#33363E")
    val PC_LINE = Color.argb(34, 255, 255, 255)
    val PC_WINDOW = Color.parseColor("#181A1F")
    const val PC_KEY_SIDE = 13f / 40                 // Inlay's key beside the pointer: its share of the pointer's box,
    const val PC_KEY_AT = 29f / 40                   //   and where its middle is, from the tip (the Windows app's own numbers)
    const val PC_KEY_ROUND = .26f
    val PC_WINDOW_TOP = Color.parseColor("#111317")
    val PC_WELL = Color.parseColor("#0C0D10")
    val PC_BAR = Color.parseColor("#1A1D26")
    val PC_PILL = Color.argb(26, 255, 255, 255)
    val PC_FOCUS = Color.parseColor("#4C8DF0")
    val PC_START = Color.parseColor("#78B4F5")
    val PC_ORANGE = Color.parseColor("#E1713A")
    val PC_CARDS = listOf(Color.parseColor("#22879B") to Color.parseColor("#45AFC4"), Color.parseColor("#AD4463") to Color.parseColor("#D46C8A"), Color.parseColor("#B88A20") to Color.parseColor("#DCB24B"), Color.parseColor("#3F62B8") to Color.parseColor("#628ADC"))
    val PC_APPS = intArrayOf(Color.parseColor("#E8B24A"), Color.parseColor("#3B86E8"), Color.parseColor("#E1713A"), Color.parseColor("#5E6CE4"), Color.parseColor("#7B50BC"))
    const val STROKE_PC = 1.7f                       // its thin signs, times the picture's scale
    const val STAGE_LETTER = 42L                     // one letter of a large word typing itself
}
