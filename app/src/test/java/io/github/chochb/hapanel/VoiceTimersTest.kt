package io.github.chochb.hapanel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTimersTest {
    @Test fun activeTimerIsLiveCountdown() {
        val n = VoiceTimers.liveItem("t1", "Pizza", total = 600, left = 293, active = true, now = 1_000_000L)
        val d = n.getJSONObject("data")
        assertEquals("voice_timer:t1", n.getString("tag"))
        assertEquals("Pizza", n.getString("title"))
        assertTrue(Notifications.isLive(n))
        assertEquals(1_293_000L, n.getLong("when_ms"))
        assertEquals(48, d.getInt("progress"))
        assertEquals("low", d.getString("importance"))
        assertEquals("5 min", Notifications.badgeText(n, 1_000_000L))
    }

    @Test fun pausedTimerShowsFrozenTime() {
        val n = VoiceTimers.liveItem("t2", "Nudeln", total = 480, left = 125, active = false)
        assertFalse(n.has("when_ms"))
        assertFalse(n.getJSONObject("data").optBoolean("chronometer"))
        assertEquals("mdi:timer-pause-outline", n.getJSONObject("data").getString("notification_icon"))
        assertEquals("2:05", Notifications.badgeText(n))
    }

    @Test fun zeroTotalHasNoProgress() =
        assertFalse(VoiceTimers.liveItem("t3", "x", total = 0, left = 10, active = true).getJSONObject("data").has("progress"))

    @Test fun durationLabels() {
        assertEquals("5 min", Notifications.durationLabel(300))
        assertEquals("1 h 30 min", Notifications.durationLabel(5400))
        assertEquals("2 h", Notifications.durationLabel(7200))
    }
}
