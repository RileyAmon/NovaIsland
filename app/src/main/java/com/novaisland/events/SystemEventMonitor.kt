package com.novaisland.events

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import android.media.AudioManager
import androidx.core.content.ContextCompat
import com.novaisland.model.IslandController

class SystemEventMonitor(private val context: Context) {
    private var registered = false
    private val batteryAndBluetooth = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL
                    val wasCharging = IslandController.state.value.charging
                    IslandController.setBattery((level * 100) / scale, charging)
                    if (charging != wasCharging) {
                        IslandController.show(com.novaisland.model.Alert(
                            if (charging) "Charging" else "Charging paused",
                            if (charging) "Battery connected to power" else "Power disconnected",
                            null
                        ))
                    }
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    IslandController.setBluetooth(state == BluetoothAdapter.STATE_ON)
                }
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                    IslandController.setBatterySaver(context.getSystemService(PowerManager::class.java).isPowerSaveMode)
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    val audio = context.getSystemService(AudioManager::class.java)
                    val previous = IslandController.state.value.ringerMode
                    IslandController.setRingerMode(audio.ringerMode)
                    if (previous != audio.ringerMode) {
                        val label = when (audio.ringerMode) {
                            AudioManager.RINGER_MODE_SILENT -> "Silent mode"
                            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate mode"
                            else -> "Ring mode"
                        }
                        IslandController.show(com.novaisland.model.Alert(label, "Sound profile changed", null))
                    }
                }
            }
        }
    }

    private val connectivity = object : ConnectivityManager.NetworkCallback() {
        
        override fun onLost(network: Network) = IslandController.setNetwork(false)
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            IslandController.setNetwork(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))
        }
    }

    fun start() {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(context, batteryAndBluetooth, filter, ContextCompat.RECEIVER_EXPORTED)
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.registerDefaultNetworkCallback(connectivity)
        registered = true

        val initial = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (initial != null) batteryAndBluetooth.onReceive(context, initial)

        IslandController.setBatterySaver(context.getSystemService(PowerManager::class.java).isPowerSaveMode)
        IslandController.setRingerMode(context.getSystemService(AudioManager::class.java).ringerMode)

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT)
            == PackageManager.PERMISSION_GRANTED) {
            val adapter = BluetoothAdapter.getDefaultAdapter()
            IslandController.setBluetooth(adapter?.isEnabled == true)
        }
        
    }

    fun stop() {
        if (!registered) return
        runCatching { context.unregisterReceiver(batteryAndBluetooth) }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        runCatching { cm.unregisterNetworkCallback(connectivity) }
        registered = false
    }
}
