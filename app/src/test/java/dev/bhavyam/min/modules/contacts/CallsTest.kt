package dev.bhavyam.min.modules.contacts

import android.provider.CallLog.Calls
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallsTest {
    private val zone = ZoneId.of("UTC")
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L

    @Test fun numbersMeetWhateverTheirSpelling() {
        assertEquals("9876543210", PhoneKey.of("+91 98765 43210"))
        assertEquals("9876543210", PhoneKey.of("098765-43210"))
        assertEquals("12345", PhoneKey.of("12345"))
        assertEquals("", PhoneKey.of("-"))
    }

    @Test fun describesHowACallWent() {
        assertEquals("Missed · 2h ago", Call("1", null, Calls.MISSED_TYPE, now - 2 * hour).describe(now, zone))
        assertEquals("Called · 5m ago", Call("1", null, Calls.OUTGOING_TYPE, now - 5 * 60_000).describe(now, zone))
        assertEquals("Called you · just now", Call("1", null, Calls.INCOMING_TYPE, now).describe(now, zone))
        assertEquals("Missed · just now", Call("1", null, Calls.REJECTED_TYPE, now).describe(now, zone))
    }

    @Test fun onlyAWeekIsRecent() {
        assertTrue(Call("1", null, Calls.MISSED_TYPE, now - 6 * 24 * hour).isRecent(now))
        assertFalse(Call("1", null, Calls.MISSED_TYPE, now - 8 * 24 * hour).isRecent(now))
    }
}
