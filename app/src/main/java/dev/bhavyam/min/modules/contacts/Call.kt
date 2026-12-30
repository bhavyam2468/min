package dev.bhavyam.min.modules.contacts

import android.provider.CallLog.Calls
import dev.bhavyam.min.core.RelativeTime
import java.time.ZoneId

/** One entry of the call log: who, how it went, and when. */
internal class Call(val number: String, val cachedName: String?, private val type: Int, val time: Long) {
    val phoneKey = PhoneKey.of(number)

    /** Whether it is fresh enough to be what a person's row says about them. */
    fun isRecent(now: Long) = now - time < RECENT_MS

    /** "Missed · 2h ago", "Called · yesterday", "Called you · 3d ago". */
    fun describe(now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val how = when (type) {
            Calls.MISSED_TYPE, Calls.REJECTED_TYPE -> "Missed"
            Calls.INCOMING_TYPE -> "Called you"
            Calls.OUTGOING_TYPE -> "Called"
            else -> "Call"
        }
        return "$how · ${RelativeTime.ago(now, time, zone)}"
    }

    private companion object {
        const val RECENT_MS = 7 * 24 * 60 * 60 * 1000L
    }
}
