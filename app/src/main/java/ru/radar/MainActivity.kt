package ru.radar

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.ScanResult as WifiScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlin.math.pow

class MainActivity : AppCompatActivity() {

    private lateinit var output: TextView
    private lateinit var scroll: ScrollView
    private var wifiManager: WifiManager? = null
    private var bleScanner: android.bluetooth.le.BluetoothLeScanner? = null

    private data class Device(
        val name: String,
        val mac: String,
        val type: String,
        val rssi: Int
    )

    private val devices = mutableListOf<Device>()

    private val wifiReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val results = wifiManager?.scanResults ?: return
            for (r in results) addDevice(r.SSID.ifBlank { "(скрытая)" }, r.BSSID, "Wi-Fi", r.level)
            render()
        }
    }

    private val bleCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName
                ?: result.scanRecord?.serviceUuids?.firstOrNull()?.uuid?.toString()
                ?: "(без имени)"
            addDevice(name, result.device.address, "BLE", result.rssi)
            render()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scroll = ScrollView(this)
        output = TextView(this).apply {
            setPadding(32, 48, 32, 48)
            textSize = 14f
            setTextIsSelectable(true)
        }
        scroll.addView(output)
        setContentView(scroll)

        wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter: BluetoothAdapter? = btManager.adapter
        bleScanner = adapter?.bluetoothLeScanner

        val perms = mutableListOf<String>()
        perms += Manifest.permission.ACCESS_FINE_LOCATION
        if (Build.VERSION.SDK_INT >= 31) {
            perms += Manifest.permission.BLUETOOTH_SCAN
            perms += Manifest.permission.BLUETOOTH_CONNECT
        }
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.NEARBY_WIFI_DEVICES
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 1)
        }

        registerReceiver(wifiReceiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
        startScans()
    }

    private fun startScans() {
        @SuppressLint("MissingPermission")
        wifiManager?.startScan()
        @SuppressLint("MissingPermission")
        bleScanner?.startScan(
            null,
            ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
            bleCallback
        )
    }

    private fun addDevice(name: String, mac: String, type: String, rssi: Int) {
        val key = type + mac
        devices.removeAll { it.type == type && it.mac == mac }
        devices.add(Device(name, mac, type, rssi))
    }

    private fun distanceMeters(rssi: Int): Double {
        return 10.0.pow((-40 - rssi) / 27.0)
    }

    private fun render() {
        val sorted = devices.sortedByDescending { it.rssi }
        val sb = StringBuilder()
        sb.appendLine("Устройств найдено: ${sorted.size}")
        sb.appendLine("Радиус ~100 м, сортировка по сигналу")
        sb.appendLine("──────────────────────────")
        for (d in sorted) {
            val dist = distanceMeters(d.rssi)
            val distText = if (dist < 1) "${(dist * 100).toInt()} см" else String.format("%.1f м", dist)
            sb.appendLine("${d.name}")
            sb.appendLine("  ${d.type}  ${d.mac}")
            sb.appendLine("  сигнал ${d.rssi} dBm, ~$distText")
            sb.appendLine()
        }
        output.text = sb.toString()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { unregisterReceiver(wifiReceiver) } catch (_: Exception) {}
        @SuppressLint("MissingPermission")
        bleScanner?.stopScan(bleCallback)
    }
}
