package ru.radar

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.ScanResult as WifiScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import kotlin.math.pow

data class Device(
    val name: String,
    val mac: String,
    val type: String,
    val rssi: Int
)

class MainActivity : AppCompatActivity() {

    private lateinit var output: TextView
    private val devices = mutableListOf<Device>()

    private val wifiReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            scanWifi()
        }
    }

    @SuppressLint("MissingPermission")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this)
        output = TextView(this)
        output.textSize = 14f
        output.setPadding(24, 24, 24, 24)
        scroll.addView(output)
        setContentView(scroll)

        val perms = mutableListOf<String>()
        perms += Manifest.permission.ACCESS_FINE_LOCATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms += Manifest.permission.BLUETOOTH_SCAN
            perms += Manifest.permission.BLUETOOTH_CONNECT
        }
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 1)

        registerReceiver(
            wifiReceiver,
            IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        )

        scanWifi()
        scanBle()
        render()
    }

    @SuppressLint("MissingPermission")
    private fun scanWifi() {
        val wifi = applicationContext
            .getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (!wifi.isWifiEnabled) wifi.isWifiEnabled = true
        wifi.startScan()

        wifi.scanResults?.forEach { r ->
            val name = if (r.SSID.isBlank()) "(скрытая)" else r.SSID
            devices += Device(name, r.BSSID, "Wi-Fi", r.level)
        }
        devices.sortByDescending { it.rssi }
        render()
    }

    @SuppressLint("MissingPermission")
    private fun scanBle() {
        val mgr = getSystemService(Context.BLUETOOTH_SERVICE)
                as? BluetoothManager ?: return
        val adapter: BluetoothAdapter = mgr.adapter ?: return
        if (!adapter.isEnabled) return

        adapter.bluetoothLeScanner?.startScan(object :
            android.bluetooth.le.ScanCallback() {
            override fun onBatchScanResults(
                results: List<android.bluetooth.le.ScanResult>
            ) {
                results.forEach { r ->
                    val name = r.scanRecord?.deviceName ?: "(без имени)"
                    devices += Device(name, r.device.address, "BLE", r.rssi)
                }
                devices.sortByDescending { it.rssi }
                render()
            }
        })
    }

    private fun distance(rssi: Int): String {
        val meters = 10.0.pow((-40 - rssi) / 27.0)
        return if (meters < 1.0) "<1 м"
        else String.format("%.0f м", meters)
    }

    private fun render() {
        val sb = StringBuilder()
        sb.append("Устройств: ${devices.size}\n\n")
        devices.forEach { d ->
            sb.append("${d.name}\n")
            sb.append("  ${d.type}  ${d.mac}\n")
            sb.append("  ${d.rssi} дБм  ~${distance(d.rssi)}\n\n")
        }
        output.text = sb.toString()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { unregisterReceiver(wifiReceiver) } catch (_: Exception) {}
    }
}
