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
                    IslandController.setBattery((level * 100) / scale,
                        status == BatteryManager.BATTERY_STATUS_CHARGING ||
                            status == BatteryManager.BATTERY_STATUS_FULL)
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    IslandController.setBluetooth(state == BluetoothAdapter.STATE_ON)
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
        }
        ContextCompat.registerReceiver(context, batteryAndBluetooth, filter, ContextCompat.RECEIVER_EXPORTED)
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.registerDefaultNetworkCallback(connectivity)
        registered = true

        val initial = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (initial != null) batteryAndBluetooth.onReceive(context, initial)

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
