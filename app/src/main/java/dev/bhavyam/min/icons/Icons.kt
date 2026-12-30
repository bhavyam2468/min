package dev.bhavyam.min.icons

import android.graphics.Path

/**
 * The icon set: stroked outlines on a 24-unit grid. The studio tools come from Token Studio's own
 * set; the rest are Lucide icons (ISC licence) drawn on the same grid.
 */
object Icons {

    /** An icon's outlines, parsed the first time it is drawn (so naming one, as an action does, costs nothing). */
    class Icon(build: () -> List<Path>) {
        val paths: List<Path> by lazy(build)
    }

    private fun d(path: String) = SvgPath.parse(path)
    private fun circle(cx: Float, cy: Float, r: Float) = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }

    // Token Studio
    val search = Icon { listOf(circle(11f, 11f, 6.5f), d("m20 20-4.2-4.2")) }
    val undo = Icon { listOf(d("M9 7 4.5 11.5 9 16"), d("M5 11.5h9.5a5 5 0 0 1 0 10H12")) }
    val redo = Icon { listOf(d("m15 7 4.5 4.5L15 16"), d("M19 11.5H9.5a5 5 0 0 0 0 10H12")) }
    val shuffle = Icon {
        listOf(d("M3.5 7h3.2c4.6 0 5.6 10 10.6 10h3.2M3.5 17h3.2c1.7 0 2.8-1.3 3.7-3M14 10c.9-1.7 2-3 3.3-3h3.2M18 4.5 20.5 7 18 9.5M18 14.5l2.5 2.5-2.5 2.5"))
    }
    val reset = Icon { listOf(d("M4.5 12a7.5 7.5 0 1 0 2.2-5.3L4.5 9M4.5 4.5V9H9")) }

    // Lucide
    val back = Icon { listOf(d("m12 19-7-7 7-7"), d("M19 12H5")) }
    val check = Icon { listOf(d("M20 6 9 17l-5-5")) }
    val plus = Icon { listOf(d("M12 5v14"), d("M5 12h14")) }
    val bookmark = Icon { listOf(d("m19 21-7-4-7 4V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v16z")) }
    val grip = Icon {
        listOf(circle(9f, 12f, 1f), circle(9f, 5f, 1f), circle(9f, 19f, 1f), circle(15f, 12f, 1f), circle(15f, 5f, 1f), circle(15f, 19f, 1f))
    }
    val grid = Icon {
        listOf(
            circle(6f, 6f, 1.2f), circle(12f, 6f, 1.2f), circle(18f, 6f, 1.2f),
            circle(6f, 12f, 1.2f), circle(12f, 12f, 1.2f), circle(18f, 12f, 1.2f),
            circle(6f, 18f, 1.2f), circle(12f, 18f, 1.2f), circle(18f, 18f, 1.2f),
        )
    }
    val sliders = Icon { listOf(d("M4 7h9M17 7h3M4 17h3M11 17h9"), circle(15f, 7f, 2f), circle(9f, 17f, 2f)) }
    val info = Icon { listOf(circle(12f, 12f, 10f), d("M12 16v-4"), d("M12 8h.01")) }
    val chevron = Icon { listOf(d("m9 18 6-6-6-6")) }

    // Lucide: what results do (a result's action wears its glyph; the search bar takes the top hit's)
    val open = Icon { listOf(d("M7 7h10v10"), d("M7 17 17 7")) }
    val phone = Icon {
        listOf(d("M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z"))
    }
    val message = Icon { listOf(d("M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z")) }
    val chat = Icon { listOf(d("M7.9 20A9 9 0 1 0 4 16.1L2 22Z")) }
    val share = Icon { listOf(circle(18f, 5f, 3f), circle(6f, 12f, 3f), circle(18f, 19f, 3f), d("m8.6 13.5 6.8 4"), d("m15.4 6.5-6.8 4")) }
    val tag = Icon { listOf(d("M12.6 2.6A2 2 0 0 0 11.2 2H4a2 2 0 0 0-2 2v7.2a2 2 0 0 0 .6 1.4l8.7 8.7a2.4 2.4 0 0 0 3.4 0l6.6-6.6a2.4 2.4 0 0 0 0-3.4z"), circle(7.5f, 7.5f, 1.5f)) }
    val note = Icon { listOf(d("M15.5 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V8.5L15.5 3Z"), d("M15 3v6h6")) }
    val send = Icon { listOf(d("m22 2-7 20-4-9-9-4Z"), d("M22 2 11 13")) }
    val shield = Icon {
        listOf(d("M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z"))
    }
    val mail = Icon { listOf(d("M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z"), d("m22 7-8.97 5.7a1.94 1.94 0 0 1-2.06 0L2 7")) }
    val video = Icon { listOf(d("m22 8-6 4 6 4V8Z"), d("M4 6h10a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z")) }
    val person = Icon { listOf(circle(12f, 7f, 4f), d("M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2")) }
    val copy = Icon {
        listOf(d("M10 8h10a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H10a2 2 0 0 1-2-2V10a2 2 0 0 1 2-2z"), d("M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2"))
    }
    val paste = Icon {
        listOf(d("M9 2h6a1 1 0 0 1 1 1v2a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1V3a1 1 0 0 1 1-1z"), d("M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2"))
    }
    val globe = Icon { listOf(circle(12f, 12f, 10f), d("M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20"), d("M2 12h20")) }
    val play = Icon { listOf(d("M6 3l14 9-14 9V3z")) }
    val pause = Icon { listOf(d("M8 4v16"), d("M16 4v16")) }
    val previous = Icon { listOf(d("M19 20 9 12l10-8v16z"), d("M5 19V5")) }
    val next = Icon { listOf(d("M5 4l10 8-10 8V4z"), d("M19 5v14")) }
    /** Four panes: the widgets page. */
    val panes = Icon { listOf(d("M4 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z"), d("M15 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z"), d("M15 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1z"), d("M4 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1z")) }
    val pin = Icon { listOf(d("M20 10c0 6-8 12-8 12s-8-6-8-12a8 8 0 0 1 16 0Z"), circle(12f, 10f, 3f)) }
    /** A push pin: kept on the empty search. */
    val pushPin = Icon {
        listOf(d("M12 17v5"), d("M9 10.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24V16a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V7a1 1 0 0 1 1-1 2 2 0 0 0 0-4H8a2 2 0 0 0 0 4 1 1 0 0 1 1 1z"))
    }
    /** A ticked box: a task. */
    val task = Icon { listOf(d("M21 10.5V19a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h12.5"), d("m9 11 3 3L22 4")) }
    val directions = Icon { listOf(d("M3 11l19-9-9 19-2-8-8-2z")) }
    val music = Icon { listOf(d("M9 18V5l12-2v13"), circle(6f, 18f, 3f), circle(18f, 16f, 3f)) }
    val heart = Icon { listOf(d("M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z")) }
    val queue = Icon { listOf(d("M4 6h16"), d("M4 12h16"), d("M4 18h9")) }
    val calendar = Icon {
        listOf(d("M5 4h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z"), d("M16 2v4"), d("M8 2v4"), d("M3 10h18"))
    }
    val alarm = Icon { listOf(circle(12f, 13f, 8f), d("M12 9v4l2 2"), d("M5 3 2 6"), d("m22 6-3-3")) }
    val timer = Icon { listOf(d("M10 2h4"), d("M12 14l3-3"), circle(12f, 14f, 8f)) }
    val clock = Icon { listOf(circle(12f, 12f, 10f), d("M12 6v6l4 2")) }
    val history = Icon { listOf(d("M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8"), d("M3 3v5h5"), d("M12 7v5l4 2")) }
    val file = Icon { listOf(d("M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z"), d("M14 2v4a2 2 0 0 0 2 2h4")) }
    val image = Icon {
        listOf(d("M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z"), circle(9f, 9f, 2f), d("m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21"))
    }
    val book = Icon { listOf(d("M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z"), d("M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z")) }
    val flashlight = Icon { listOf(d("M18 6c0 2-2 2-2 4v10a2 2 0 0 1-2 2h-4a2 2 0 0 1-2-2V10c0-2-2-2-2-4V2h12z"), d("M6 6h12"), d("M12 12v2")) }
    val wifi = Icon { listOf(d("M12 20h.01"), d("M2 8.82a15 15 0 0 1 20 0"), d("M5 12.86a10 10 0 0 1 14 0"), d("M8.5 16.43a5 5 0 0 1 7 0")) }
    val bolt = Icon { listOf(d("M13 2 3 14h9l-1 8 10-12h-9l1-8z")) }
    val battery = Icon { listOf(d("M4 7h12a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z"), d("M22 11v2"), d("M6 11v2"), d("M10 11v2")) }
    val drive = Icon { listOf(d("M22 12H2"), d("M5.45 5.11 2 12v6a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-6l-3.45-6.89A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z"), d("M6 16h.01"), d("M10 16h.01")) }
    val hotspot = Icon { listOf(circle(12f, 12f, 2f), d("M4.9 19.1C1 15.2 1 8.8 4.9 4.9"), d("M7.8 16.2c-2.3-2.3-2.3-6.1 0-8.5"), d("M16.2 7.8c2.3 2.3 2.3 6.1 0 8.5"), d("M19.1 4.9C23 8.8 23 15.1 19.1 19")) }
    val offline = Icon { listOf(d("M12 20h.01"), d("M8.5 16.43a5 5 0 0 1 7 0"), d("M5 12.86a10 10 0 0 1 5.17-2.69"), d("M19 12.86a10 10 0 0 0-2-1.52"), d("M2 8.82a15 15 0 0 1 4.18-2.64"), d("M22 8.82a15 15 0 0 0-11.29-3.76"), d("m2 2 20 20")) }
    val headphones = Icon { listOf(d("M3 14h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a9 9 0 0 1 18 0v7a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3")) }
    val microphone = Icon { listOf(d("M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3z"), d("M19 10v2a7 7 0 0 1-14 0v-2"), d("M12 19v3")) }
    val bluetooth = Icon { listOf(d("m7 7 10 10-5 5V2l5 5L7 17")) }
    val sun = Icon {
        listOf(
            d("M8 12a4 4 0 1 0 8 0a4 4 0 1 0-8 0"), d("M12 2v2"), d("M12 20v2"), d("m4.93 4.93 1.41 1.41"), d("m17.66 17.66 1.41 1.41"),
            d("M2 12h2"), d("M20 12h2"), d("m6.34 17.66-1.41 1.41"), d("m19.07 4.93-1.41 1.41"),
        )
    }
    val rotate = Icon { listOf(d("M21 12a9 9 0 1 1-9-9c2.52 0 4.93 1 6.74 2.74L21 8"), d("M21 3v5h-5")) }
    val vibrate = Icon { listOf(d("m2 8 2 2-2 2 2 2-2 2"), d("m22 8-2 2 2 2-2 2 2 2"), d("M9 5h6a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z")) }
    val moon = Icon { listOf(d("M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z")) }
    val volume = Icon { listOf(d("M11 5 6 9H2v6h4l5 4V5z"), d("M15.54 8.46a5 5 0 0 1 0 7.07")) }
    val equals = Icon { listOf(d("M5 9h14"), d("M5 15h14")) }
    val money = Icon { listOf(d("M12 2v20"), d("M17 5H9.5a3.5 3.5 0 0 0 0 7h5a3.5 3.5 0 0 1 0 7H6")) }
    val download = Icon { listOf(d("M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"), d("m7 10 5 5 5-5"), d("M12 15V3")) }
    val bell = Icon { listOf(d("M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9"), d("M10.3 21a1.94 1.94 0 0 0 3.4 0")) }
    val trash = Icon { listOf(d("M3 6h18"), d("M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6"), d("M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2")) }
    val home = Icon { listOf(d("M3 9l9-7 9 7v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")) }
    val hide = Icon {
        listOf(d("M9.88 9.88a3 3 0 1 0 4.24 4.24"), d("M10.73 5.08A10.43 10.43 0 0 1 12 5c7 0 10 7 10 7a13.16 13.16 0 0 1-1.67 2.68"), d("M6.61 6.61A13.53 13.53 0 0 0 2 12s3 7 10 7a9.74 9.74 0 0 0 5.39-1.61"), d("m2 2 20 20"))
    }
}
