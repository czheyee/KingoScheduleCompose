package com.kingoschedule.app.device

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.coroutines.resume

/**
 * 慧生活 798 饮水机 BLE 连接栈：
 * 扫描（设备名精确匹配服务端 deviceId，ext.bmac 可直连）→ 开通知 → 60B 分片写 → 收 5A A5 帧。
 */
@SuppressLint("MissingPermission")
class IlifeBleClient(context: Context, private val scope: CoroutineScope) {

    companion object {
        val SERVICE_UUID: UUID = UUID.fromString("0783b03e-8535-b5a0-7140-a304d2495cb7")
        val NOTIFY_UUID: UUID = UUID.fromString("0783b03e-8535-b5a0-7140-a304d2495cb8")
        val WRITE_UUID: UUID = UUID.fromString("0783b03e-8535-b5a0-7140-a304d2495cba")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        const val CHUNK_SIZE = 60
        const val CHUNK_DELAY_MS = 20L
        const val CONNECT_TIMEOUT_MS = 20_000L
    }

    sealed interface Event {
        data object Connected : Event
        data object Ready : Event
        data class Frame(val frame: IlifeFrameDecoder.Frame, val ack: IlifeDispenserAck.Ack?) : Event
        data class Failed(val reason: String) : Event
        data object Disconnected : Event
    }

    private val ctx: Context = context.applicationContext
    private val adapter: BluetoothAdapter?
        get() = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 32)
    val events: SharedFlow<Event> = _events

    private var gatt: BluetoothGatt? = null
    private var scanJob: Job? = null
    private var pendingConnect: ((Boolean) -> Unit)? = null
    private var pendingEnableNotify: ((Boolean) -> Unit)? = null
    private var pendingWrite: ((Boolean) -> Unit)? = null
    private var frameBuf = ByteArray(0)

    suspend fun connect(deviceName: String, directMac: String? = null): Boolean {
        close()
        val ok = withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
            val device = findDevice(deviceName, directMac)
            if (device == null) {
                _events.tryEmit(Event.Failed("未发现目标设备：$deviceName"))
                return@withTimeoutOrNull false
            }
            connectGatt(device)
        } ?: false
        if (!ok) {
            cleanup()
            return false
        }
        if (!enableNotify()) {
            _events.tryEmit(Event.Failed("开启通知失败"))
            cleanup()
            return false
        }
        _events.tryEmit(Event.Connected)
        _events.tryEmit(Event.Ready)
        return true
    }

    private suspend fun findDevice(deviceName: String, directMac: String?): BluetoothDevice? {
        val a = adapter ?: return null
        if (!directMac.isNullOrBlank()) {
            runCatching {
                val dev = a.getRemoteDevice(directMac.trim())
                if (dev.name == deviceName) return dev
            }
        }
        val scanner = a.bluetoothLeScanner ?: return null
        return suspendCancellableCoroutine { cont ->
            val filters = listOf(ScanFilter.Builder().setDeviceName(deviceName).build())
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            val callback = object : android.bluetooth.le.ScanCallback() {
                override fun onScanResult(callbackType: Int, result: android.bluetooth.le.ScanResult) {
                    runCatching { scanner.stopScan(this) }
                    if (cont.isActive) cont.resume(result.device)
                }

                override fun onScanFailed(errorCode: Int) {
                    if (cont.isActive) cont.resume(null)
                }
            }
            scanJob = scope.launch(Dispatchers.IO) {
                runCatching { scanner.startScan(filters, settings, callback) }
                    .onFailure { if (cont.isActive) cont.resume(null) }
                cont.invokeOnCancellation { runCatching { scanner.stopScan(callback) } }
            }
        }
    }

    private suspend fun connectGatt(device: BluetoothDevice): Boolean =
        suspendCancellableCoroutine { cont ->
            pendingConnect = { connected ->
                pendingConnect = null
                if (cont.isActive) cont.resume(connected)
            }
            gatt = device.connectGatt(ctx, false, callback, BluetoothDevice.TRANSPORT_LE)
        }

    private suspend fun enableNotify(): Boolean {
        val g = gatt ?: return false
        val ch = g.getService(SERVICE_UUID)?.getCharacteristic(NOTIFY_UUID) ?: return false
        if (!g.setCharacteristicNotification(ch, true)) return false
        val cccd = ch.getDescriptor(CCCD_UUID) ?: return false
        return suspendCancellableCoroutine { cont ->
            pendingEnableNotify = { ok ->
                pendingEnableNotify = null
                if (cont.isActive) cont.resume(ok)
            }
            @Suppress("DEPRECATION")
            run {
                cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                if (!g.writeDescriptor(cccd)) {
                    pendingEnableNotify = null
                    if (cont.isActive) cont.resume(false)
                }
            }
        }
    }

    suspend fun writePayload(hex: String) {
        val g = gatt ?: throw IllegalStateException("未连接")
        val ch = g.getService(SERVICE_UUID)?.getCharacteristic(WRITE_UUID)
            ?: throw IllegalStateException("找不到写特征")
        val payload = IlifeHex.parse(hex)
        var offset = 0
        while (offset < payload.size) {
            val end = minOf(offset + CHUNK_SIZE, payload.size)
            val chunk = payload.copyOfRange(offset, end)
            if (!writeChunk(g, ch, chunk)) throw IllegalStateException("BLE 写入失败")
            offset = end
            if (offset < payload.size) delay(CHUNK_DELAY_MS)
        }
    }

    private suspend fun writeChunk(g: BluetoothGatt, ch: BluetoothGattCharacteristic, chunk: ByteArray): Boolean =
        suspendCancellableCoroutine { cont ->
            pendingWrite = { ok ->
                pendingWrite = null
                if (cont.isActive) cont.resume(ok)
            }
            @Suppress("DEPRECATION")
            run {
                ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                ch.value = chunk
                if (!g.writeCharacteristic(ch)) {
                    pendingWrite = null
                    if (cont.isActive) cont.resume(false)
                }
            }
        }

    fun close() {
        scanJob?.cancel()
        scanJob = null
        pendingConnect = null
        pendingEnableNotify = null
        pendingWrite = null
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        frameBuf = ByteArray(0)
    }

    private fun cleanup() {
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
    }

    private fun onFrame(frame: IlifeFrameDecoder.Frame) {
        scope.launch { _events.emit(Event.Frame(frame, IlifeDispenserAck.parse(frame))) }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    if (!g.discoverServices()) pendingConnect?.invoke(false)
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    pendingConnect?.invoke(false)
                    scope.launch { _events.emit(Event.Disconnected) }
                }
                else -> {
                    if (status != BluetoothGatt.GATT_SUCCESS) pendingConnect?.invoke(false)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            pendingConnect?.invoke(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            pendingEnableNotify?.invoke(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            pendingWrite?.invoke(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                @Suppress("DEPRECATION")
                val value = characteristic.value ?: return
                if (characteristic.uuid == NOTIFY_UUID) pushBytes(value)
            }
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == NOTIFY_UUID) pushBytes(value)
        }
    }

    private fun pushBytes(bytes: ByteArray) {
        frameBuf += bytes
        val (frames, rest) = IlifeFrameDecoder.feed(frameBuf)
        frameBuf = rest
        frames.forEach { onFrame(it) }
    }
}
