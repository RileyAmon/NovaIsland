package com.novaisland.model

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class Alert(val title: String, val text: String, val open: PendingIntent?, val reply: android.app.Notification.Action? = null,
    val icon: Bitmap? = null, val color: Int = 0, val actions: List<android.app.Notification.Action> = emptyList())
data class IslandState(
    val battery: Int = 0, val charging: Boolean = false, val wifi: Boolean = false,
    val title: String? = null, val artist: String = "", val playing: Boolean = false, val art: Bitmap? = null,
    val alert: Alert? = null, val timer: Int = 0, val expanded: Boolean = false,
    val hold: Boolean = false, val signal: Int = 0, val net: String = "",
    val sim2: Int = -1, val pos: Long = 0, val dur: Long = 0, val at: Long = 0, val locked: Boolean = false,
    val lightLeft: Boolean = false, val lightRight: Boolean = false, val saver: Boolean = false, val front: Boolean = false, val solo: Boolean = false,
    val screenOn: Boolean = true, val minute: Long = 0, val artColor: Int = 0
)
data class Settings(val y: Float = 6f, val width: Float = 120f, val bar: Boolean = true, val previews: Boolean = true,
    val shape: Int = 0, val battery: Int = 3, val icon: Float = 15f, val x: Float = 0f, val pad: Float = 24f, val ix: Float = 0f, val iy: Float = 0f,
    val speed: Float = 1f, val bounce: Float = 0.28f, val blur: Float = 9f, val secs: Float = 4f,
    val music: Boolean = true, val alerts: Boolean = true, val timers: Boolean = true, val bubble: Boolean = true,
    val clear: Boolean = true, val accent: Int = 0,
    val height: Float = 32f, val openWidth: Float = 344f, val corner: Float = 34f,
    val hideIdle: Boolean = false, val bubbleSecs: Float = 4f, val inner: Float = 0f, val lowFx: Boolean = true)

object IslandController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val state = MutableStateFlow(IslandState())
    val settings = MutableStateFlow(Settings())
    private var alertJob: Job? = null
    private var timerJob: Job? = null

    fun load(c: Context) {
        val p = c.getSharedPreferences("nova", Context.MODE_PRIVATE)
        settings.value = Settings(p.getFloat("y", 6f), p.getFloat("w", 120f),
            p.getBoolean("bar", true), p.getBoolean("prev", true),
            p.getInt("shape", 0), p.getInt("bat", 3), p.getFloat("icon", 15f), p.getFloat("x", 0f), p.getFloat("pad", 24f), p.getFloat("ix", 0f), p.getFloat("iy", 0f),
            p.getFloat("speed", 1f), p.getFloat("bounce", 0.28f), p.getFloat("blur", 9f), p.getFloat("secs", 4f),
            p.getBoolean("music", true), p.getBoolean("alerts", true), p.getBoolean("timers", true),
            p.getBoolean("bubble", true), p.getBoolean("clear", true), p.getInt("accent", 0))
        settings.value = settings.value.copy(height = p.getFloat("h", 32f), openWidth = p.getFloat("ow", 344f),
            corner = p.getFloat("corner", 34f), hideIdle = p.getBoolean("hide", false), bubbleSecs = p.getFloat("bsecs", 4f), inner = p.getFloat("inner", 0f), lowFx = p.getBoolean("lowfx", true))
    }
    fun save(c: Context, s: Settings) {
        settings.value = s
        c.getSharedPreferences("nova", Context.MODE_PRIVATE).edit()
            .putFloat("y", s.y).putFloat("w", s.width)
            .putInt("shape", s.shape).putInt("bat", s.battery).putFloat("icon", s.icon)
            .putFloat("x", s.x).putFloat("pad", s.pad).putFloat("h", s.height).putFloat("ow", s.openWidth)
            .putFloat("corner", s.corner).putBoolean("hide", s.hideIdle).putFloat("bsecs", s.bubbleSecs).putFloat("inner", s.inner).putBoolean("lowfx", s.lowFx).putFloat("ix", s.ix).putFloat("iy", s.iy)
            .putFloat("speed", s.speed).putFloat("bounce", s.bounce).putFloat("blur", s.blur).putFloat("secs", s.secs)
            .putBoolean("music", s.music).putBoolean("alerts", s.alerts).putBoolean("timers", s.timers)
            .putBoolean("bubble", s.bubble).putBoolean("clear", s.clear).putInt("accent", s.accent).putBoolean("bar", s.bar).putBoolean("prev", s.previews).apply()
    }
    fun setBattery(percent: Int, charging: Boolean) = state.update { it.copy(battery = percent, charging = charging) }
    fun setNetwork(wifi: Boolean) = state.update { it.copy(wifi = wifi) }
    fun setBluetooth(on: Boolean) {}
    fun setMedia(title: String, artist: String, playing: Boolean, art: Bitmap?) =
        state.update { it.copy(title = title, artist = artist, playing = playing, art = art) }
    fun clearMedia() = state.update { it.copy(title = null, art = null, playing = false) }
    // With a live activity: bubble, then swap into the capsule, then back to the bubble.
    fun show(alert: Alert) {
        if (state.value.hold || !settings.value.alerts) return
        alertJob?.cancel()
        state.update { it.copy(alert = alert, front = false) }
        alertJob = scope.launch {
            val set = settings.value
            if (state.value.title != null || state.value.timer > 0) {
                if (set.bubble) delay(700)
                state.update { it.copy(front = true, expanded = false) }
                delay((set.secs * 1000).toLong())
                state.update { it.copy(front = false) }
                if (set.bubble) delay((set.bubbleSecs * 1000).toLong())
            } else delay((set.secs * 1000).toLong())
            state.update { it.copy(alert = null, front = false) }
        }
    }
    fun hold(solo: Boolean = false) {
        alertJob?.cancel()
        state.update { it.copy(hold = true, solo = solo, expanded = false) }
    }
    fun release() = state.update { it.copy(hold = false, solo = false, front = false, alert = null, expanded = false) }
    fun collapse() {
        val s = state.value
        if (s.hold) release()
        else if (s.front) {
            alertJob?.cancel()
            state.update { it.copy(front = false) }
            alertJob = scope.launch {
                delay((settings.value.bubbleSecs * 1000).toLong())
                state.update { it.copy(alert = null) }
            }
        } else state.update { it.copy(expanded = false) }
    }
    fun timer(seconds: Int) {
        timerJob?.cancel()
        state.update { it.copy(timer = seconds) }
        if (seconds > 0) timerJob = scope.launch {
            val end = android.os.SystemClock.elapsedRealtime() + seconds * 1000L
            while (state.value.timer > 0) {
                delay(500)
                val left = ((end - android.os.SystemClock.elapsedRealtime() + 999) / 1000).toInt()
                state.update { it.copy(timer = left.coerceAtLeast(0)) }
            }
            show(Alert("Timer finished", "Countdown complete", null))
        }
    }
    fun toggle() = state.update { it.copy(expanded = !it.expanded) }
}
