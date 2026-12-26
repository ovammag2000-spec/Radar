package ru.radar

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.ScanResult as WifiScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlin.math.pow

data class Device(
    val name: String,
    val mac: String,
    val type: String,
    val rssi: Int
)

class MainActivity : AppCompatActivity() {

    private lateinit var output: TextView
    private val devices = LinkedHashMap<String, Device>()
    private var status = "запуск..."
    private val handler = Handler(Looper.getMainLooper())

    private val wifiReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            scanWifi()
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            scanWifi()
            scanBle()
            handler.postDelayed(this, 5000)
        }
    }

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

        handler.postDelayed(ticker, 500)
    }

    private fun has(p: String) =
        ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun scanWifi() {
        if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) {
            status = "нужна геолокация"
            render(); return
        }
        val wifi = applicationContext
            .getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (!wifi.isWifiEnabled) wifi.isWifiEnabled = true
        val ok = wifi.startScan()
        status = "Wi-Fi скан: ${if (ok) "запущен" else "не запущен"}"

        val results: List<WifiScanResult>? = wifi.scanResults
        if (results != null) {
            devices.clear()
            results.forEach { r ->
                val name = if (r.SSID.isBlank()) "(скрытая)" else r.SSID
                devices["wifi:" + r.BSSID] = Device(name, r.BSSID, "Wi-Fi", r.level)
            }
        }
        render()
    }

    @SuppressLint("MissingPermission")
    private fun scanBle() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !has(Manifest.permission.BLUETOOTH_SCAN)) {
            return
        }
        val mgr = getSystemService(Context.BLUETOOTH_SERVICE)
                as? BluetoothManager ?: return
        val adapter: BluetoothAdapter = mgr.adapter ?: return
        if (!adapter.isEnabled) return

        val scanner = adapter.bluetoothLeScanner ?: return
        scanner.startScan(object : android.bluetooth.le.ScanCallback() {
            override fun onBatchScanResults(
                results: List<android.bluetooth.le.ScanResult>
            ) {
                results.forEach { r ->
                    val name = r.scanRecord?.deviceName ?: "(без имени)"
                    devices["ble:" + r.device.address] =
                        Device(name, r.device.address, "BLE", r.rssi)
                }
                render()
            }

            override fun onScanFailed(errorCode: Int) {
                status = "BLE ошибка $errorCode"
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
        val list = devices.values.sortedByDescending { it.rssi }
        val sb = StringBuilder()
        sb.append("$status\nУстройств: ${list.size}\n\n")
        list.forEach { d ->
            sb.append("${d.name}\n")
            sb.append("  ${d.type}  ${d.mac}\n")
            sb.append("  ${d.rssi} дБм  ~${distance(d.rssi)}\n\n")
        }
        output.text = sb.toString()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(ticker)
        try { unregisterReceiver(wifiReceiver) } catch (_: Exception) {}
    }
}
