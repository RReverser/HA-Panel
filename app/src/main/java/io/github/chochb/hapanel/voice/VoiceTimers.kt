package io.github.chochb.hapanel

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject

// ab 3.4b1: voice timers on the display ("set a timer for 10 minutes"). The integration (3.2.0b1+) registers the
// display as a timer device in HA and forwards every change as "voice_timer" {event: started|updated|cancelled|finished,
// timer: {id, name, total, left, active}}. ab 3.4.6rc2 a running timer is a local live activity (Notifications.putLocal):
// it follows the display's live settings (bar under the header or live badge, screensaver, swipe = collapse) instead of
// its own pill top right that covered the dashboard. The end comes from the integration (3.2.6b9+) as a normal
// notification with timer buttons (+5 min, choose duration, done), the same buttons any automation can send.
// ab 3.4.6rc3 the running timer carries buttons too (+5 min, set remaining time, stop); tapping it shows them.
object VoiceTimers {
    private class T(val id: String, var name: String, var total: Int, var left: Int, var active: Boolean, var at: Long)

    private val timers = LinkedHashMap<String, T>()
    private val handler = Handler(Looper.getMainLooper())
    private const val TAG = "voice_timer:"
    const val ACT_ADD = "HAPANEL_TIMER_ADD"
    const val ACT_SET = "HAPANEL_TIMER_SET"
    const val ACT_CANCEL = "HAPANEL_TIMER_CANCEL"


    fun onEvent(a: Activity, ev: JSONObject) {
        val t = ev.optJSONObject("timer") ?: return
        val id = t.optString("id").ifEmpty { return }
        val name = t.optString("name")
        when (ev.optString("event")) {
            "cancelled" -> { timers.remove(id); Notifications.clear(TAG + id) }
            "finished" -> { timers.remove(id); Notifications.clear(TAG + id) }
            else -> {
                val x = timers.getOrPut(id) { T(id, name, 0, 0, true, 0) }
                x.name = name; x.total = t.optInt("total"); x.left = t.optInt("left"); x.active = t.optBoolean("active", true)
                x.at = SystemClock.elapsedRealtime()
                publish(x)
            }
        }
        AppLog.add("Timer ${ev.optString("event")}: ${name.ifEmpty { id.take(6) }} (${t.optInt("left")} s)")
        schedule()
    }

    private fun left(t: T): Int =
        if (!t.active) t.left else (t.left - ((SystemClock.elapsedRealtime() - t.at) / 1000).toInt()).coerceAtLeast(0)

    private fun fmt(s: Int): String {
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    private fun label(name: String) = name.ifEmpty { I18n.s(R.string.timer_default) }

    /** Timer as live activity in the format of the notify service (live_update, chronometer + when_ms, progress). */
    internal fun liveItem(id: String, name: String, total: Int, left: Int, active: Boolean, now: Long = System.currentTimeMillis()): JSONObject {
        val d = JSONObject().put("live_update", true).put("importance", "low")
            .put("notification_icon", if (active) "mdi:timer-outline" else "mdi:timer-pause-outline")
        if (total > 0) d.put("progress", (left.coerceIn(0, total) * 100L / total).toInt()).put("progress_max", 100)
        // ab 3.4.6rc3: Tasten auch im laufenden Timer (Tippen auf die Aktivität blendet sie ein); die Integration
        // (ab 3.2.7b1) erkennt die Kennung voice_timer:<id> und ändert den laufenden HA-Timer
        d.put("voice_timer_id", id).put("actions", org.json.JSONArray()
            .put(JSONObject().put("action", ACT_ADD).put("title", I18n.s(R.string.timer_plus5)).put("duration", 300))
            .put(JSONObject().put("action", ACT_SET).put("title", I18n.s(R.string.timer_remaining) + " …").put("behavior", "duration").put("duration", left.coerceAtLeast(60)))
            .put(JSONObject().put("action", ACT_CANCEL).put("title", I18n.s(R.string.timer_stop))))
        val n = JSONObject().put("tag", TAG + id).put("title", label(name)).put("data", d)
        if (active) { d.put("chronometer", true).put("badge_text", "auto"); n.put("when_ms", now + left * 1000L) }
        else d.put("badge_text", fmt(left))
        return n.put("message", if (active) I18n.s(R.string.timer_voice) else I18n.s(R.string.timer_paused) + " · " + fmt(left))
    }

    private fun publish(t: T) = Notifications.putLocal(liveItem(t.id, t.name, t.total, left(t), t.active))

    // the bar under the header ticks by itself (chronometer); the progress and the minutes of a badge follow every 10 s
    private val step = Runnable { timers.values.filter { it.active }.forEach { publish(it) }; schedule() }
    private fun schedule() {
        handler.removeCallbacks(step)
        if (timers.values.any { it.active }) handler.postDelayed(step, 10_000)
    }

    /** Test without HA (adb --es voice_timer "90:Nudeln" starts, "done:Nudeln" finishes, "clear" removes all). */
    fun test(a: Activity, arg: String) {
        val p = arg.split(":", limit = 2)
        val name = p.getOrNull(1).orEmpty()
        when {
            p[0] == "clear" -> { timers.keys.forEach { Notifications.clear(TAG + it) }; timers.clear(); schedule() }
            p[0] == "done" -> onEvent(a, JSONObject().put("event", "finished").put("timer", JSONObject().put("id", "test-$name").put("name", name)))
            else -> p[0].toIntOrNull()?.let { s ->
                onEvent(a, JSONObject().put("event", "started").put("timer",
                    JSONObject().put("id", "test-$name").put("name", name).put("total", s).put("left", s).put("active", true)))
            }
        }
    }
}
