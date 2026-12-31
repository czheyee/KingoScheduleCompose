package com.kingoschedule.app.device

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.kingoschedule.app.debug.AppLogger

data class BleNearbyDevice(
    val name: String,
    val address: String,
    val rssi: Int
)

/**
 * 慧生活 798 蓝牙近场饮水机扫描管理器：
 * 扫描附近低功耗蓝牙（BLE）设备并按信号强度排序，帮助用户快速发现附近饮水机。
 */
class IlifeBleManager(private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())
    private var activeCallback: ScanCallback? = null
    private val discovered = linkedMapOf<String, BleNearbyDevice>()

    fun isBluetoothEnabled(): Boolean {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = manager?.adapter
        return adapter != null && adapter.isEnabled
    }

    @SuppressLint("MissingPermission")
    fun startScan(
        durationMs: Long = 8_000L,
        onUpdate: (List<BleNearbyDevice>) -> Unit,
        onFinished: (List<BleNearbyDevice>) -> Unit,
        onError: (String) -> Unit
    ) {
        stopScan()
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
        if (adapter == null) {
            onError("当前设备不支持蓝牙")
            return
        }
        if (!adapter.isEnabled) {
            onError("请先在系统设置中开启蓝牙")
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            onError("无法初始化 BLE 扫描器")
            return
        }

        discovered.clear()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device ?: return
                val rawName = runCatching { result.scanRecord?.deviceName ?: device.name }.getOrNull().orEmpty().trim()
                if (rawName.isBlank()) return
                val addr = device.address ?: return
                discovered[addr] = BleNearbyDevice(
                    name = rawName,
                    address = addr,
                    rssi = result.rssi
                )
                onUpdate(discovered.values.sortedByDescending { it.rssi }.take(12))
            }

            override fun onScanFailed(errorCode: Int) {
                onError("蓝牙扫描失败 (code=$errorCode)")
            }
        }
        activeCallback = callback

        runCatching {
            AppLogger.i("BLE", "Start BLE scan (${durationMs}ms)")
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(null, settings, callback)
            handler.postDelayed({
                stopScan()
                AppLogger.i("BLE", "BLE scan finished: ${discovered.size} devices")
                onFinished(discovered.values.sortedByDescending { it.rssi }.take(12))
            }, durationMs)
        }.onFailure { e ->
            AppLogger.e("BLE", "Start BLE scan failed", e)
            onError(e.message ?: "启动蓝牙扫描失败，请确认已授予附近设备权限")
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        handler.removeCallbacksAndMessages(null)
        val cb = activeCallback ?: return
        activeCallback = null
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        runCatching {
            manager?.adapter?.bluetoothLeScanner?.stopScan(cb)
        }
    }
}
