package com.novaisland.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.*
import androidx.savedstate.*
import com.novaisland.events.SystemEventMonitor
import com.novaisland.model.IslandController
import com.novaisland.ui.Island
import com.novaisland.ui.StatusBar
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest

class IslandOverlayService : AccessibilityService(), LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    private val views = mutableListOf<View>()
    private var monitor: SystemEventMonitor? = null

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    private val events = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) {
            if (isInitialStickyBroadcast) return
            if (i.action == "android.media.VOLUME_CHANGED_ACTION") {
                fun extra(n: String) = i.getIntExtra("android.media.EXTRA_$n", -1)
                if (extra("VOLUME_STREAM_TYPE") == 3 && extra("VOLUME_STREAM_VALUE") == 0 &&
                    extra("PREV_VOLUME_STREAM_VALUE") > 0)
                    IslandController.show(com.novaisland.model.Alert("Muted", "Media volume", null))
                return
            }
            val title = if (i.action == android.content.Intent.ACTION_POWER_CONNECTED) "Charging"
            else when (getSystemService(android.media.AudioManager::class.java).ringerMode) {
                0 -> "Silent"
                1 -> "Vibrate"
                else -> "Ring"
            }
            val text = if (title == "Charging") "${IslandController.state.value.battery}%" else "Sound mode"
            IslandController.show(com.novaisland.model.Alert(title, text, null))
        }
    }

    private val system = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) {
            sync()
            if (i.action == Intent.ACTION_USER_PRESENT) watchCellular()
        }
    }

    private fun sync() {
        val power = getSystemService(android.os.PowerManager::class.java)
        val on = power.isInteractive
        IslandController.state.value = IslandController.state.value.copy(
            locked = getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked,
            saver = power.isPowerSaveMode, screenOn = on, minute = System.currentTimeMillis() / 60000)
        // Below RESUMED/STARTED, Compose stops producing animation frames.
        registry.currentState = if (on) Lifecycle.State.RESUMED else Lifecycle.State.CREATED
        requestSample()
    }

    private var sampleJob: kotlinx.coroutines.Job? = null
    private var lastShot = 0L

    /** At most one screenshot a second, and only after something on screen changed. */
    private fun requestSample() {
        if (sampleJob?.isActive == true) return
        sampleJob = lifecycleScope.launch {
            val wait = lastShot + 1000 - android.os.SystemClock.elapsedRealtime()
            kotlinx.coroutines.delay(wait.coerceAtLeast(350))
            val set = IslandController.settings.value
            val s = IslandController.state.value
            if (set.bar && set.clear && s.screenOn && !s.locked && !s.expanded && s.alert == null) {
                lastShot = android.os.SystemClock.elapsedRealtime()
                sampleBackground()
            }
        }
    }

    private val phones = mutableListOf<Pair<android.telephony.TelephonyManager, android.telephony.TelephonyCallback>>()

    private fun watchCellular() {
        readCellular()
        if (Build.VERSION.SDK_INT < 31) return
        unwatchCellular()
        val base = getSystemService(android.telephony.TelephonyManager::class.java)
        val ids = runCatching { getSystemService(android.telephony.SubscriptionManager::class.java)
            .activeSubscriptionInfoList?.map { it.subscriptionId } }.getOrNull().orEmpty()
        ids.forEach { id ->
            val tm = base.createForSubscriptionId(id)
            val callback = object : android.telephony.TelephonyCallback(),
                android.telephony.TelephonyCallback.SignalStrengthsListener,
                android.telephony.TelephonyCallback.DisplayInfoListener {
                override fun onSignalStrengthsChanged(signalStrength: android.telephony.SignalStrength) = readCellular()
                override fun onDisplayInfoChanged(info: android.telephony.TelephonyDisplayInfo) = readCellular()
            }
            runCatching { tm.registerTelephonyCallback(mainExecutor, callback); phones.add(tm to callback) }
        }
    }

    private fun unwatchCellular() {
        if (Build.VERSION.SDK_INT >= 31) phones.forEach { (tm, cb) -> tm.unregisterTelephonyCallback(cb) }
        phones.clear()
    }

    override fun onServiceConnected() {
        if (views.isNotEmpty()) return
        IslandController.load(this)
        monitor = SystemEventMonitor(this).also { it.start() }
        registry.currentState = Lifecycle.State.RESUMED
        registerReceiver(events, android.content.IntentFilter().apply {
            addAction(android.media.AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(android.content.Intent.ACTION_POWER_CONNECTED)
            addAction("android.media.VOLUME_CHANGED_ACTION")
        })
        val wm = getSystemService(WindowManager::class.java)
        // Status bar first, so the island draws above it. It never takes touches.
        val bar = add(wm, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) { StatusBar() }
        val island = add(wm, WindowManager.LayoutParams.WRAP_CONTENT, 0) { Island() }
        island.setOnTouchListener { _, e ->
            if (e.action == android.view.MotionEvent.ACTION_OUTSIDE) IslandController.collapse()
            false
        }
        registerReceiver(system, android.content.IntentFilter().apply {
            listOf(Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT,
                Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED).forEach { addAction(it) }
        })
        sync()
        watchCellular()
        lifecycleScope.launch {
            IslandController.state.collectLatest { s ->
                val p = island.layoutParams as WindowManager.LayoutParams
                val flags = if (s.hold) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                val all = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                val open = s.hold || s.front || s.expanded || (s.alert != null && s.title == null && s.timer == 0)
                if (!open && p.height > 0) { kotlinx.coroutines.delay(450); requestSample() }
                val wrap = WindowManager.LayoutParams.WRAP_CONTENT
                val w = if (open) WindowManager.LayoutParams.MATCH_PARENT else wrap
                val h = if (open) (320 * resources.displayMetrics.density).toInt() else wrap
                if (p.flags != all || p.width != w || p.height != h) {
                    p.flags = all; p.width = w; p.height = h
                    wm.updateViewLayout(island, p)
                }
            }
        }
        lifecycleScope.launch {
            IslandController.settings.collect { bar.visibility = if (it.bar) View.VISIBLE else View.GONE
                val p = island.layoutParams as WindowManager.LayoutParams
                p.x = (it.x * resources.displayMetrics.density).toInt()
                wm.updateViewLayout(island, p)
            }
        }
    }

    /** Looks at the pixels just under the bar to pick black or white icons. Nothing is stored. */
    private fun sampleBackground() {
        if (Build.VERSION.SDK_INT < 30) return
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val buffer = result.hardwareBuffer
                val hard = android.graphics.Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                val shot = hard?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                hard?.recycle()
                buffer.close()
                if (shot == null) return
                val y = (42 * resources.displayMetrics.density).toInt().coerceAtMost(shot.height - 1)
                fun light(from: Int) = (0 until 12).map {
                    android.graphics.Color.luminance(shot.getPixel((from + it * 3) * shot.width / 100, y))
                }.average() > (if (IslandController.state.value.lightLeft) 0.4 else 0.55)
                IslandController.state.value = IslandController.state.value.copy(
                    lightLeft = light(3), lightRight = light(62))
                shot.recycle()
            }
            override fun onFailure(errorCode: Int) {}
        })
    }

    private fun readCellular() {
        val base = getSystemService(android.telephony.TelephonyManager::class.java)
        val dataId = android.telephony.SubscriptionManager.getDefaultDataSubscriptionId()
        val tm = base.createForSubscriptionId(dataId)
        val other = runCatching {
            getSystemService(android.telephony.SubscriptionManager::class.java)
                .activeSubscriptionInfoList?.firstOrNull { it.subscriptionId != dataId }
        }.getOrNull()
        val sim2 = if (other == null || Build.VERSION.SDK_INT < 28) -1 else runCatching {
            base.createForSubscriptionId(other.subscriptionId).signalStrength?.level }.getOrNull() ?: 0
        val type = runCatching { tm.dataNetworkType }.getOrDefault(0)
        val net = when (type) {
            20 -> "5G"
            13, 19 -> "LTE"
            3, 5, 6, 8, 9, 10, 12, 14, 15, 17 -> "3G"
            1, 2, 4, 7, 11, 16 -> "2G"
            else -> ""
        }
        val level = if (Build.VERSION.SDK_INT >= 28) runCatching { tm.signalStrength?.level }.getOrNull() ?: 0 else 0
        IslandController.state.value = IslandController.state.value.copy(net = net, signal = level, sim2 = sim2)
    }

    private fun add(wm: WindowManager, width: Int, extra: Int, content: @Composable () -> Unit): View {
        val view = ComposeView(this)
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        view.setContent(content)
        val params = WindowManager.LayoutParams(
            width, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or extra,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        if (Build.VERSION.SDK_INT >= 30) {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            params.fitInsetsTypes = 0
        }
        wm.addView(view, params)
        views.add(view)
        return view
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = requestSample()
    override fun onInterrupt() {}

    override fun onDestroy() {
        monitor?.stop()
        unwatchCellular()
        runCatching { unregisterReceiver(system) }
        runCatching { unregisterReceiver(events) }
        val wm = getSystemService(WindowManager::class.java)
        views.forEach { runCatching { wm.removeView(it) } }
        views.clear()
        registry.currentState = Lifecycle.State.DESTROYED
        super.onDestroy()
    }
}
