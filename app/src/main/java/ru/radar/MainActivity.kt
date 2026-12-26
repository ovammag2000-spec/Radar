package ru.radar

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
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
    val kind: String,
    val rssi: Int
)

class MainActivity : AppCompatActivity() {

    private lateinit var output: TextView
    private val devices = LinkedHashMap<String, Device>()
    private var status = "запуск..."
    private val handler = Handler(Looper.getMainLooper())

    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val d: BluetoothDevice? =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                    intent?.getParcelableExtra(
                        BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java
                    )
                else
                    @Suppress("DEPRECATION")
                    intent?.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            if (d == null) return
            val name = runCatching { d.name }.getOrNull() ?: "(без имени)"
            val kind = if (d.bluetoothClass?.majorDeviceClass ==
                BluetoothClass.Device.Major.PHONE) "СМАРТФОН" else "BT-устройство"
            devices["bt:" + d.address] = Device(name, d.address, kind, -60)
            render()
        }
    }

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

        val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms += Manifest.permission.BLUETOOTH_SCAN
            perms += Manifest.permission.BLUETOOTH_CONNECT
        }
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 1)

        val f = IntentFilter()
        f.addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        f.addAction(BluetoothDevice.ACTION_FOUND)
        registerReceiver(btReceiver, f)
        registerReceiver(wifiReceiver, f)

        handler.postDelayed(ticker, 500)
    }

    private fun has(p: String) =
        ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun scanWifi() {
        if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) {
            status = "нужна геолокация"; render(); return
        }
        val wifi = applicationContext
            .getSystemService(Context.WIFI_SERVICE) as WifiManager

        // не включаем Wi-Fi принудительно: сканируем и так,
        // в том числе фоновые пробы других телефонов
        wifi.startScan()

        val results: List<WifiScanResult>? = wifi.scanResults
        if (results != null) {
            results.forEach { r ->
                val name = if (r.SSID.isBlank()) "(скрытая)" else r.SSID
                val kind = if (isPhoneName(name)) "СМАРТФОН" else "Wi-Fi"
                devices["wifi:" + r.BSSID] = Device(name, r.BSSID, kind, r.level)
            }
        }
        status = if (wifi.isWifiEnabled) "Wi-Fi вкл, скан идёт"
                 else "Wi-Fi выкл, фоновый скан"
        render()
    }

    @SuppressLint("MissingPermission")
    private fun scanBle() {
        val mgr = getSystemService(Context.BLUETOOTH_SERVICE)
                as? BluetoothManager ?: return
        val adapter: BluetoothAdapter = mgr.adapter ?: return
        if (!adapter.isEnabled) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !has(Manifest.permission.BLUETOOTH_SCAN)) return

        adapter.bluetoothLeScanner?.startScan(object :
            android.bluetooth.le.ScanCallback() {
            override fun onBatchScanResults(
                results: List<android.bluetooth.le.ScanResult>
            ) {
                results.forEach { r ->
                    val name = r.scanRecord?.deviceName ?: "(без имени)"
                    val kind = if (isPhoneName(name)) "СМАРТФОН" else "BLE"
                    devices["ble:" + r.device.address] =
                        Device(name, r.device.address, kind, r.rssi)
                }
                render()
            }
        })

        if (!adapter.isDiscovering) adapter.startDiscovery()
        render()
    }

    private fun isPhoneName(name: String): Boolean {
        val n = name.lowercase()
        return listOf("iphone", "ipad", "galaxy", "sm-", "redmi", "poco",
            "pixel", "oneplus", "huawei", "honor", "xiaomi", "realme",
            "oppo", "vivo", "nokia", "motorola", "moto ").any { n.contains(it) }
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
            sb.append("  ${d.kind}  ${d.mac}\n")
            sb.append("  ${d.rssi} дБм  ~${distance(d.rssi)}\n\n")
        }
        output.text = sb.toString()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(ticker)
        try { unregisterReceiver(btReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(wifiReceiver) } catch (_: Exception) {}
    }
}
