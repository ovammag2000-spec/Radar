package ru.radar

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.widget.*
import kotlin.math.pow

data class Device(val name: String, val mac: String, val type: String, val rssi: Int)

class MainActivity : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private val devices = mutableMapOf<String, Device>()

    private fun dist(rssi: Int): String {
        val d = 10.0.pow((-40 - rssi) / 27.0)
        return if (d > 100) ">100 м" else String.format("%.1f м", d)
    }

    private fun render() {
        list.removeAllViews()
        devices.values.sortedByDescending { it.rssi }.forEach { d ->
            val tv = TextView(this)
            tv.text = "${d.type}  ${d.name}\n${d.mac}   ${d.rssi} dBm   ≈${dist(d.rssi)}"
            tv.textSize = 15f; tv.setPadding(16, 12, 16, 12)
            list.addView(tv)
        }
        status.text = "Найдено: ${devices.size}"
    }

    private val wifiReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            wm.scanResults.forEach { s: ScanResult ->
                val name = if (s.SSID.isEmpty()) "👻 скрытая сеть" else s.SSID
                devices[s.BSSID] = Device(name, s.BSSID, "📶 Wi-Fi к.${s.frequency}", s.level)
            }
            render()
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this); root.orientation = LinearLayout.VERTICAL
        val btn = Button(this); btn.text = "СКАНИРОВАТЬ"
        status = TextView(this); status.textSize = 18f; status.setPadding(16, 16, 16, 16)
        val scroll = ScrollView(this)
        list = LinearLayout(this); list.orientation = LinearLayout.VERTICAL
        scroll.addView(list)
        root.addView(btn); root.addView(status); root.addView(scroll)
        setContentView(root)

        val perms = listOf(Manifest.permission.ACCESS_FINE_LOCATION) +
            (if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else emptyList())
        requestPermissions(perms.toTypedArray(), 1)

        btn.setOnClickListener { scan() }
        registerReceiver(wifiReceiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
    }

    private fun scan() {
        status.text = "Сканирую..."
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wm.startScan()
        val bt = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (bt != null && bt.isEnabled && checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED) {
            bt.bluetoothLeScanner?.startScan(null, object : android.bluetooth.BluetoothScanCallback() {
                override fun onScanResult(t: Int, r: android.bluetooth.ScanResult) {
                    runOnUiThread {
                        val name = r.device?.name ?: r.scanRecord?.deviceName ?: "без имени"
                        devices[r.device?.address ?: r.mac] = Device(name, r.mac, "🔵 BT/BLE", r.rssi)
                        render()
                    }
                }
            })
        }
        list.postDelayed({ status.text = "Готово. Нажми ещё раз для обновления." }, 8000)
    }
}
