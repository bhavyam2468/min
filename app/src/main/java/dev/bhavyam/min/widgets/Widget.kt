package dev.bhavyam.min.widgets

import org.json.JSONObject

/** What a widget on the widgets page shows. */
sealed class What {
    /** An app's own widget, by the id the phone gave it. */
    data class Phone(val id: Int) : What()

    /** One min draws itself: its [kind], and [state] as its own saved text. */
    data class Own(val kind: String, val state: String) : What()
}

/** One widget on the widgets page, [w] by [h] cells. [key] names it for as long as it is there. */
data class Widget(val key: String, val what: What, val w: Int, val h: Int) {

    fun toJson(): JSONObject {
        val o = JSONObject().put(KEY, key).put(WIDTH, w).put(HEIGHT, h)
        return when (what) {
            is What.Phone -> o.put(ID, what.id)
            is What.Own -> o.put(KIND, what.kind).put(STATE, what.state)
        }
    }

    companion object {
        private const val KEY = "key"
        private const val WIDTH = "w"
        private const val HEIGHT = "h"
        private const val ID = "id"
        private const val KIND = "kind"
        private const val STATE = "state"

        /** The widget saved in [o], or null if it can't be read. */
        fun fromJson(o: JSONObject?): Widget? {
            if (o == null) return null
            val key = o.optString(KEY)
            val kind = o.optString(KIND)
            val what = when {
                kind.isNotEmpty() -> What.Own(kind, o.optString(STATE))
                o.has(ID) -> What.Phone(o.optInt(ID))
                else -> return null
            }
            if (key.isEmpty()) return null
            return Widget(key, what, o.optInt(WIDTH, 1).coerceAtLeast(1), o.optInt(HEIGHT, 1).coerceAtLeast(1))
        }
    }
}
