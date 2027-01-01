package com.novaisland.model

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class Alert(
    val title: String,
    val text: String,
    val open: PendingIntent?,
    val reply: android.app.Notification.Action? = null,
    val actions: List<android.app.Notification.Action> = emptyList(),
    val packageName: String = "",
    val appIcon: Bitmap? = null,
    val accentColor: Int? = null
)
data class IslandState(
    val battery: Int = 0, val charging: Boolean = false, val batterySaver: Boolean = false,
    val ringerMode: Int = 2, val wifi: Boolean = false, val bluetooth: Boolean = false,
    val title: String? = null, val artist: String = "", val playing: Boolean = false, val art: Bitmap? = null,
    val alert: Alert? = null, val bubbleVisible: Boolean = false, val timer: Int = 0, val expanded: Boolean = false,
    val hold: Boolean = false, val signal: Int = 0, val net: String = "", val sim2: Int = -1,
    val pos: Long = 0, val dur: Long = 0, val at: Long = 0, val locked: Boolean = false,
    val lightLeft: Boolean = false, val lightRight: Boolean = false
)
data class Settings(
    val y: Float = 6f, val width: Float = 120f, val bar: Boolean = true, val previews: Boolean = true,
    val shape: Int = 0, val battery: Int = 3, val icon: Float = 15f, val x: Float = 0f,
    val pad: Float = 24f, val ix: Float = 0f, val iy: Float = 0f,
    val speed: Float = 1f, val bounce: Float = 0.28f, val blur: Float = 9f, val secs: Float = 4f,
    val music: Boolean = true, val alerts: Boolean = true, val timers: Boolean = true, val bubble: Boolean = true,
    val clear: Boolean = true, val accent: Int = 0,
    val innerPad: Float = 16f, val expandedWidth: Float = 344f, val cornerRadius: Float = 34f,
    val bubbleSecs: Float = 3f, val hideIdle: Boolean = false, val capsuleHeight: Float = 32f
)

object IslandController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val state = MutableStateFlow(IslandState())
    val settings = MutableStateFlow(Settings())
    private var alertJob: Job? = null
    private var bubbleJob: Job? = null
    private var timerJob: Job? = null

    fun load(c: Context) {
        val p = c.getSharedPreferences("nova", Context.MODE_PRIVATE)
        settings.value = Settings(
            y=p.getFloat("y",6f), width=p.getFloat("w",120f), bar=p.getBoolean("bar",true),
            previews=p.getBoolean("prev",true), shape=p.getInt("shape",0), battery=p.getInt("bat",3),
            icon=p.getFloat("icon",15f), x=p.getFloat("x",0f), pad=p.getFloat("pad",24f),
            ix=p.getFloat("ix",0f), iy=p.getFloat("iy",0f), speed=p.getFloat("speed",1f),
            bounce=p.getFloat("bounce",0.28f), blur=p.getFloat("blur",9f), secs=p.getFloat("secs",4f),
            music=p.getBoolean("music",true), alerts=p.getBoolean("alerts",true),
            timers=p.getBoolean("timers",true), bubble=p.getBoolean("bubble",true),
            clear=p.getBoolean("clear",true), accent=p.getInt("accent",0),
            innerPad=p.getFloat("innerPad",16f), expandedWidth=p.getFloat("expandedWidth",344f),
            cornerRadius=p.getFloat("cornerRadius",34f), bubbleSecs=p.getFloat("bubbleSecs",3f),
            hideIdle=p.getBoolean("hideIdle",false), capsuleHeight=p.getFloat("capsuleHeight",32f)
        )
    }
    fun save(c: Context, s: Settings) {
        settings.value = s
        c.getSharedPreferences("nova", Context.MODE_PRIVATE).edit()
            .putFloat("y",s.y).putFloat("w",s.width).putBoolean("bar",s.bar).putBoolean("prev",s.previews)
            .putInt("shape",s.shape).putInt("bat",s.battery).putFloat("icon",s.icon).putFloat("x",s.x)
            .putFloat("pad",s.pad).putFloat("ix",s.ix).putFloat("iy",s.iy).putFloat("speed",s.speed)
            .putFloat("bounce",s.bounce).putFloat("blur",s.blur).putFloat("secs",s.secs)
            .putBoolean("music",s.music).putBoolean("alerts",s.alerts).putBoolean("timers",s.timers)
            .putBoolean("bubble",s.bubble).putBoolean("clear",s.clear).putInt("accent",s.accent)
            .putFloat("innerPad",s.innerPad).putFloat("expandedWidth",s.expandedWidth)
            .putFloat("cornerRadius",s.cornerRadius).putFloat("bubbleSecs",s.bubbleSecs)
            .putBoolean("hideIdle",s.hideIdle).putFloat("capsuleHeight",s.capsuleHeight).apply()
    }
    fun setBattery(percent: Int, charging: Boolean) = state.update {
        it.copy(battery=percent.coerceIn(0,100), charging=charging)
    }
    fun setBatterySaver(on: Boolean) = state.update { it.copy(batterySaver=on) }
    fun setRingerMode(mode: Int) = state.update { it.copy(ringerMode=mode) }
    fun setNetwork(wifi: Boolean) = state.update { it.copy(wifi=wifi) }
    fun setBluetooth(on: Boolean) = state.update { it.copy(bluetooth=on) }
    fun setMedia(title: String, artist: String, playing: Boolean, art: Bitmap?) =
        state.update { it.copy(title=title, artist=artist, playing=playing, art=art) }
    fun clearMedia() = state.update { it.copy(title=null, art=null, playing=false) }
    fun show(alert: Alert) {
        if (state.value.hold || !settings.value.alerts) return
        alertJob?.cancel()
        bubbleJob?.cancel()
        state.update { it.copy(alert=alert, bubbleVisible=true, expanded=false) }
        alertJob = scope.launch {
            delay((settings.value.secs * 1000).toLong().coerceAtLeast(500))
            state.update { it.copy(alert=null, expanded=false) }
        }
        bubbleJob = scope.launch {
            delay((settings.value.bubbleSecs * 1000).toLong().coerceAtLeast(500))
            state.update { it.copy(bubbleVisible=false) }
        }
    }
    fun hold() { alertJob?.cancel(); state.update { it.copy(hold=true, expanded=true) } }
    fun release() {
        alertJob?.cancel()
        bubbleJob?.cancel()
        state.update { it.copy(hold=false, alert=null, bubbleVisible=false, expanded=false) }
    }
    fun collapse() { if (state.value.hold) release() else state.update { it.copy(expanded=false) } }
    fun timer(seconds: Int) {
        timerJob?.cancel()
        state.update { it.copy(timer=seconds.coerceAtLeast(0)) }
        if (seconds > 0) timerJob = scope.launch {
            val end = android.os.SystemClock.elapsedRealtime() + seconds * 1000L
            while (state.value.timer > 0) {
                delay(500)
                val left = ((end - android.os.SystemClock.elapsedRealtime() + 999) / 1000).toInt()
                state.update { it.copy(timer=left.coerceAtLeast(0)) }
            }
            show(Alert("Timer finished","Countdown complete",null))
        }
    }
    fun toggle() = state.update { it.copy(expanded=!it.expanded) }
}
