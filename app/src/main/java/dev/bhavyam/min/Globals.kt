package dev.bhavyam.min

import dev.bhavyam.min.clock.ClockSpec
import dev.bhavyam.min.theme.Anchor
import dev.bhavyam.min.theme.Tokens

/**
 * Globals — every UI variable of the launcher in one file (the Kotlin twin of a `globals.css`).
 *
 * Two kinds of values live here:
 *  - [DEFAULT_TOKENS]: the look and layout a fresh install starts with. The home editor changes
 *    them live; `Theme.derive` turns them into colours, radii, spacing and type.
 *  - fixed variables (type ramp, spacing, alphas, motion defaults) that the tokens scale.
 *
 * Views never hardcode a size, colour, alpha or timing: they read from here or from the Theme.
 */
object Globals {

    /** Pure black, white text, monochrome — the launcher as designed. */
    val DEFAULT_TOKENS = Tokens(
        hue = 268f, chroma = 0f,
        light = 0f, sat = 0f,
        radius = 0.7f, padX = 1.1f, padY = 0.66f,
        font = 0, weight = 400f,
        scale = 16f,
        appStyle = 0, appSize = Type.HOME_ROW,
        appAnchor = Anchor.BottomLeft,
        clock = ClockSpec.DEFAULT, clockSize = Type.CLOCK,
        clockAnchor = Anchor.TopLeft,
    )

    /** A liked song's heart, whatever the look: the one colour that isn't the palette's. */
    const val LIKED = 0xFFFF4F8B.toInt()

    /** Text sizes, as multiples of the `scale` token (sp). */
    object Type {
        /** The scale (sp) search and settings always read at, whatever home's scale token is. */
        const val READING_SCALE = 16f

        const val CLOCK = 0.875f
        const val HOME_ROW = 1.375f
        const val RESULT = 1.125f
        /** The top hit (and a calculator's answer) reads clearly larger than the rest. */
        const val TOP_HIT = 1.5f
        /** The muted fact beside a result's name. */
        const val DETAIL = 0.8125f
        const val INPUT = 1.25f
        const val TITLE = 1.375f
        /** Each step a group's name is sized by (a pinch on it) multiplies it by this. */
        const val NAME_STEP_RATIO = 1.2f
        const val SECTION = 0.6875f
        const val ROW = 1f
        const val ROW_SUMMARY = 0.75f
        /** What is typed into a setting, and the steps of setting one up. */
        const val FIELD = 0.875f
        const val POPUP = 0.9375f
        const val EDITOR = 1f
        const val CHIP = 0.75f
        const val WHISPER = 0.8125f

        /** Music Mode home: track title, artist, timestamps, inline lyrics, full-screen lyrics. */
        const val NOW_TITLE = 1.375f
        const val NOW_ARTIST = 0.875f
        const val NOW_TIME = 0.75f
        const val LYRIC_ACTIVE = 1.45f
        const val LYRIC_VIEWER = 1.55f

        /** Letter spacing (em) of the tiny uppercase labels. */
        const val CAPS_TRACKING = 0.16f
    }

    /** Fixed spacing and sizes, in dp. Rows also scale with the padX / padY tokens. */
    object Space {
        const val EDGE = 24f
        /** Between the clock and the apps when they share a corner. */
        const val CLOCK_GAP = 28f
        /** Between app rows that have a background, in em of the app text, at the default row padding (it follows the padding down to nothing). */
        const val APP_ROW_GAP = 0.35f
        /** A row of home's padding and radius tokens are in em of this fraction of its text. */
        const val ROW_EM = 0.45f
        /** How far beside home's rows something carried still drops among them. */
        const val DROP_REACH = 56f
        /** The wallpaper's most blur (dp), at the far end of the background's sideways glide. */
        const val WALL_BLUR = 40f
        const val HOME_BOTTOM = 40f
        /** Above and below each result row, in em of the result text (scaled by the density token). */
        const val RESULT_GAP = 0.32f
        /** How far a result's press highlight reaches past its text at the sides, so the text never touches the highlight's edge. */
        const val RESULT_BLEED = 12f
        /** Inside the top hit's card: beside its text, and above and below it. */
        const val CARD_PAD = 18f
        const val CARD_PAD_Y = 14f
        /** Between the top hit's name and the fact beneath it. */
        const val TOP_HIT_LINE_GAP = 2f
        /** Between the top hit's card and the results above it. */
        const val TOP_HIT_GAP = 10f
        /** Above each section's label. */
        const val SECTION_GAP = 18f
        /** A result's ways, as tiles: between them, above and below each one's glyph, glyph size, label gap. */
        const val WAY_GAP = 6f
        const val WAY_PAD_Y = 12f
        const val WAY_GLYPH = 22f
        const val WAY_LABEL_GAP = 6f

        /** The narrowest a way's tile gets (dp): more ways than fit wrap onto another row, so every name stays readable. */
        const val WAY_MIN_WIDTH = 76f
        /** What sits deep inside a card keeps at least this share of the card's corner, so the two always change together. */
        const val INNER_ROUND = 0.7f
        /** A button inside a bar: how far its highlight stays from the button's touch box, and so from the bar's edge. */
        const val BAR_BUTTON_INSET = 4f
        /** What stands before a result's name (its icon or picture): in a row, on the top hit's card, and the space after it. */
        const val EMBLEM = 30f
        const val EMBLEM_TOP = 52f
        const val EMBLEM_GAP = 14f
        /** Above and below what a result's row holds, and the line between two of them. */
        const val RESULT_PAD = 9f
        const val HAIRLINE = 0.7f
        /** A photo shown whole in search: at most this tall (dp), made at most this wide (px). */
        const val PHOTO_MAX_HEIGHT = 280f
        const val PHOTO_PX = 1080
        /** Between small things standing side by side or one above the other (chat bubbles, chat lines). */
        const val SWATCH_GAP = 10f
        /** A level (brightness, a volume): the bar's height, its grip's width and how far the grip sits in from the fill's end. */
        const val LEVEL_HEIGHT = 44f
        const val LEVEL_GRIP = 4f
        const val LEVEL_GRIP_INSET = 10f
        /** The search field: its height and the space between it and the keyboard. */
        const val FIELD_HEIGHT = 52f
        const val FIELD_BOTTOM = 10f

        const val HEADER = 56f
        const val ICON = 22f
        const val ICON_BUTTON = 48f
        const val CONTENT_MAX_WIDTH = 640f
        const val SECTION_TOP = 24f
        /** Between two cards with no label between them. */
        const val GROUP_GAP = 12f
        const val SECTION_BOTTOM = 8f
        const val CAPTION_BOTTOM = 6f
        const val SETTINGS_SEARCH_GAP = 8f
        const val ROW_MIN = 56f
        const val CONTROL_GAP = 16f

        const val SWITCH_WIDTH = 40f
        const val SWITCH_HEIGHT = 24f
        const val SWITCH_INSET = 3f
        const val SLIDER_TRACK = 4f
        const val SLIDER_THUMB = 18f
        const val SLIDER_HEIGHT = 36f
        const val GRIP = 40f

        /** The hold menu: its distance from what was held, its widths, its own padding, and each line's height, padding, glyph and the gap after it. */
        /** A menu's buttons: between them, and how far off what was held. */
        const val POPUP_GAP = 8f
        const val POPUP_APART = 12f
        const val POPUP_ROW = 46f
        const val POPUP_ROW_PAD = 16f
        const val POPUP_ICON = 20f
        const val POPUP_ICON_GAP = 10f

        /** The widgets page: how tall a cell is, the space between cells, the room left under the last one (to hold), and how far the ring stands off a card held open. */
        const val WIDGET_ROW = 84f
        const val WIDGET_GAP = 12f
        const val WIDGET_END = 56f
        const val WIDGET_RING = 4f

        /** Popups, sheets and the dragged-up providers. */
        const val ELEVATION = 12f

        const val TOOL = 40f
        const val TOOL_GAP = 6f
        /** Touch band at a block's edges (inside and out) that resizes rather than recolours. */
        const val TOUCH_EDGE = 22f
        const val OUTLINE_DASH = 6f
        const val OUTLINE_PAD = 8f
        const val ANCHOR_DOT = 6f
        /** How close (dp) a lifted block must come to an anchor to be drawn to it, at the calmest and the snappiest feel. */
        const val MAGNET_CALM = 16f
        const val MAGNET_SNAPPY = 40f
        /** dp: the closest the editor's grid dots may get; a small screen takes fewer of them. */
        const val GRID_MIN_STEP = 34f

        /** Music Mode home: player and lyrics block geometry, in dp. */
        const val NOW_MAX_WIDTH = 360f
        const val NOW_BAR = 3f
        const val NOW_BAR_HELD = 10f
        const val NOW_BAR_TOUCH = 24f
        const val NOW_CONTROL = 44f
        const val NOW_CONTROL_GAP = 14f
        const val NOW_GAP = 10f
        const val LYRIC_LINE_GAP = 12f
        const val LYRIC_VIEWER_GAP = 22f
        const val LYRIC_VIEWER_PAD_Y = 72f
        const val MUSIC_TOGGLE = 40f
    }

    /** Opacity of overlays and states. */
    object Alpha {
        /** Blocks other than the one being edited inside. */
        const val DIMMED = 0.25f
        const val PRESSED = 0.10f
        /** A tile that could be picked and isn't. */
        const val IDLE = 0.05f
        const val GLASS = 0.72f
        const val OUTLINE = 0.45f
        const val SCRIM = 0.4f
        /** Everything but what is held, while its menu is out. */
        const val POPUP_SHADE = 0.5f
        /** How much the background colour covers the photo behind the full-screen lyrics. */
        const val VIEWER_SCRIM = 0.7f
        /** How much the background colour covers home, melted behind search and settings. */
        const val BACKDROP_SCRIM = 0.4f
        /** Frosted glass over it: a card, and the bar typed into, as the text colour laid over (dark), or the surface colour (light). */
        const val FROST = 0.09f
        const val FROST_BAR = 0.15f
        const val FROST_LIGHT = 0.62f
        /** The tile under a result's glyph, and the hairline between rows. */
        const val TILE = 0.10f
        const val HAIRLINE = 0.10f
        /** Labels over groups of rows, and everything else said quietly on glass. */
        const val LABEL = 0.6f
        /** How much the background colour covers the wallpaper behind the widgets page. */
        const val PAGE_SCRIM = 0.35f
        const val DISABLED = 0.38f
        /** How a row on home says how it is now (On, 54%), beside its name. */
        const val LIVE_DETAIL = 0.6f
        /** Music Mode: adjacent lyric lines (±1, ±2), full-screen idle lines, pause veil, resting toggle icon. */
        const val LYRIC_NEAR = 0.34f
        const val LYRIC_FAR = 0.14f
        const val LYRIC_VIEWER_IDLE = 0.36f
        const val PAUSE_DIM = 0.28f
        const val MUSIC_TOGGLE_IDLE = 0.42f
    }

    /** Motion defaults. Springs are (stiffness, bounce) with bounce = 1 − damping ratio. */
    object Motion {
        /** The bounce search, the widgets page and a changing photo, still at the middle of the feel, gain at its most playful. */
        const val STILL_PLAY = 0.35f
        /**
         * Search opens and closes on this spring, critically damped at the middle of the feel: pulling
         * down blurs home behind the finger, and releasing brings up the keyboard and search bar
         * together. Pushing back up mirrors it.
         */
        const val SEARCH_STIFFNESS = 380f
        const val SEARCH_BOUNCE = 0f
        /** Results gliding to their new places as the query changes: synced to the Feel pad's pace and bounce. */
        const val RESULTS_STIFFNESS = 900f
        const val RESULTS_BOUNCE = 0.14f
        const val POPUP_STIFFNESS = 900f
        const val POPUP_BOUNCE = 0.35f
        const val OVERLAY_STIFFNESS = 500f
        const val OVERLAY_BOUNCE = 0.1f
        const val BLUR_STIFFNESS = 160f
        const val BLUR_BOUNCE = 0f
        const val CONTROL_STIFFNESS = 700f
        const val CONTROL_BOUNCE = 0.3f
        const val THEME_STIFFNESS = 220f
        const val THEME_BOUNCE = 0f
        /** One photo behind home pouring in over another, its colours with it. */
        const val FLOW_STIFFNESS = 20f
        const val FLOW_BOUNCE = 0f
        /** The widgets page sliding up under home, coasting on after a flick, and drifting along under a card carried to its edge. */
        const val PAGE_STIFFNESS = 260f
        const val PAGE_BOUNCE = 0f
        const val COAST_STIFFNESS = 8f
        const val COAST_BOUNCE = 0f
        const val DRIFT_STIFFNESS = 3f
        const val DRIFT_BOUNCE = 0f
        const val UNLOCK_STIFFNESS = 70f
        const val UNLOCK_BOUNCE = 0f

        /** The first time min is opened: its name and the wheel moving about, and the lens being pulled on the home that was chosen. */
        const val WELCOME_STIFFNESS = 55f
        const val WELCOME_BOUNCE = 0f
        const val FOCUS_STIFFNESS = 9f
        const val FOCUS_BOUNCE = 0f

        /** Home's clock and apps out of focus: their blur (dp), and how much larger they are (a fraction). */
        const val FOCUS_BLUR = 30f
        const val FOCUS_CLOSER = 0.06f

        /** "Opening apps" off · soft · deep: blur (dp at full) and zoom (fraction) as apps open and close. */
        val OPENING_BLUR = floatArrayOf(0f, 18f, 36f)
        val OPENING_ZOOM = floatArrayOf(0f, 0.03f, 0.06f)

        /** dp a finger pulls home down to open search all the way. */
        const val SEARCH_PULL = 220f
        /** Home's wallpaper goes out of focus to this blur radius (dp). */
        const val RECEDE_BLUR = 14f
        /** Behind search and settings home melts to this blur (dp), its colours this much stronger, and comes this much closer (a fraction). */
        const val BACKDROP_BLUR = 44f
        const val BACKDROP_SATURATION = 1.6f
        const val BACKDROP_CLOSER = 0.05f
        /** dp the search bar and results rise from below as they arrive with the keyboard. */
        const val SEARCH_RISE = 40f
        /** Scale the search layer rises from on open and settles toward on dismiss. */
        const val SEARCH_SCALE_FROM = 0.96f
        /** dp results and action chips settle upwards as they fade in. */
        const val RESULTS_RISE = 16f
        const val OVERLAY_SLIDE = 28f // dp
        /** dp home's blocks rise as they appear after the lock screen. */
        const val ARRIVAL_RISE = 28f
        const val POPUP_SCALE_FROM = 0.86f
        const val LIFT_SCALE = 1.03f
        const val COMMIT_FRACTION = 0.3f
        const val FLING_VELOCITY = 500f // dp/s that commits a swipe regardless of distance
        const val RUBBER_BAND = 0.55f
        /** How long (ms) a finger must rest on a block before it lifts to move. */
        const val LIFT_DELAY = 420L
        const val MOVE_STIFFNESS = 600f
        const val MOVE_BOUNCE = 0.25f

        /** Music Mode: horizontal swipe distance (dp) to skip track, active lyric scale boost, pause softness (dp), lyrics viewer blur (dp). */
        const val MUSIC_SWIPE_COMMIT = 72f
        const val LYRIC_ACTIVE_SCALE = 1.04f
        const val PAUSE_BLUR = 8f
        const val LYRIC_VIEWER_BLUR = 22f
    }

    /** Timings that aren't motion. */
    object Timing {
        /** How long the last search is kept in the field (selected, so typing replaces it). */
        const val REMEMBER_QUERY_MS = 5 * 60 * 1000L
    }
}
