package com.novaisland.overlay

import android.accessibilityservice.AccessibilityService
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

    override fun onServiceConnected() {
        if (views.isNotEmpty()) return
        IslandController.load(this)
        monitor = SystemEventMonitor(this).also { it.start() }
        registry.currentState = Lifecycle.State.RESUMED
        val wm = getSystemService(WindowManager::class.java)
        // Status bar first, so the island draws above it. It never takes touches.
        val bar = add(wm, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) { StatusBar() }
        val island = add(wm, WindowManager.LayoutParams.WRAP_CONTENT, 0) { Island() }
        island.setOnTouchListener { _, e ->
            if (e.action == android.view.MotionEvent.ACTION_OUTSIDE) IslandController.collapse()
            false
        }
        lifecycleScope.launch {
            val keyguard = getSystemService(android.app.KeyguardManager::class.java)
            while (true) {
                val locked = keyguard.isKeyguardLocked
                IslandController.state.value = IslandController.state.value.copy(locked = locked)
                val set = IslandController.settings.value
                if (set.bar && set.clear && !locked) sampleBackground()
                kotlinx.coroutines.delay(500)
            }
        }
        lifecycleScope.launch {
            IslandController.state.collect { s ->
                val p = island.layoutParams as WindowManager.LayoutParams
                val flags = if (s.hold) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                val all = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                if (p.flags != all) { p.flags = all; wm.updateViewLayout(island, p) }
            }
        }
        lifecycleScope.launch {
            while (true) { readCellular(); kotlinx.coroutines.delay(2000) }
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
                }.average() > 0.45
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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        monitor?.stop()
        val wm = getSystemService(WindowManager::class.java)
        views.forEach { runCatching { wm.removeView(it) } }
        views.clear()
        registry.currentState = Lifecycle.State.DESTROYED
        super.onDestroy()
    }
}
