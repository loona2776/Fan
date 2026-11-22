package com.example.deskfan

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import java.util.UUID
import kotlin.math.roundToInt

object DeskFanProtocol {
    val SERVICE_UUID: UUID = UUID.fromString("7a1f0001-3c2e-4b6a-9d1e-5f0a8c4d2e10")
    val SPEED_UUID: UUID = UUID.fromString("7a1f0002-3c2e-4b6a-9d1e-5f0a8c4d2e10")
    val LIGHT_UUID: UUID = UUID.fromString("7a1f0003-3c2e-4b6a-9d1e-5f0a8c4d2e10")
    val COLOR_UUID: UUID = UUID.fromString("7a1f0004-3c2e-4b6a-9d1e-5f0a8c4d2e10")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    const val NAME_PREFIX = "DeskFan"
    const val DEFAULT_COLOR = 0xF2B04A
}

data class FoundDevice(val name: String, val address: String, val rssi: Int)

enum class Link { Idle, Connecting, Connected }

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
class BleManager(private val context: Context) {

    companion object {
        private const val SCAN_TIMEOUT_MS = 20_000L
        private const val CONNECT_TIMEOUT_MS = 12_000L
        private const val DISCONNECT_GUARD_MS = 2_000L
        private const val MIN_WRITE_INTERVAL_MS = 60L
        private const val WRITE_STALL_MS = 1_000L
        private const val WRITE_RETRY_MS = 100L
        private const val RELAX_DELAY_MS = 2_000L
        private const val FORCE_DISCONNECT_MS = 1_500L
        private const val NOTIFY_QUIET_MS = 500L
        private const val RSSI_ALPHA = 0.10f
        private const val PREFS = "deskfan"
        private const val KEY_ADDRESS = "last_address"
        private const val KEY_NAME = "last_name"

        fun requiredPermissions(): Array<String> =
            if (Build.VERSION.SDK_INT >= 31) {
                arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
    }

    private val main = Handler(Looper.getMainLooper())
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val serviceParcelUuid = ParcelUuid(DeskFanProtocol.SERVICE_UUID)

    private var autoConnectPending = prefs.getString(KEY_ADDRESS, null) != null
    private var scanner: BluetoothLeScanner? = null
    private val smoothedRssi = HashMap<String, Float>()

    private var gatt: BluetoothGatt? = null
    private var speedChar: BluetoothGattCharacteristic? = null
    private var lightChar: BluetoothGattCharacteristic? = null
    private var colorChar: BluetoothGattCharacteristic? = null
    private var userDisconnect = false
    private var disconnectWhenIdle = false
    private var highPriority = false

    private var pendingSpeed: Int? = null
    private var pendingLight: Boolean? = null
    private var pendingColor: Int? = null
    private var writing = false
    private var lastUserSpeedAt = 0L
    private var lastWriteAt = 0L

    private val stopScanRunnable = Runnable { stopScan() }
    private val flushRunnable = Runnable { flush() }
    private val relaxPriorityRunnable = Runnable { setPriority(false) }
    private val forceDisconnectRunnable = Runnable { finishDisconnectNow() }
    private val connectTimeoutRunnable = Runnable {
        if (link == Link.Connecting) {
            cleanup()
            message = "Не удалось подключиться"
            startScan()
        }
    }
    private val disconnectGuardRunnable = Runnable {
        if (gatt != null) {
            userDisconnect = false
            cleanup()
        }
    }

    var hasAccess by mutableStateOf(false)
        private set
    var scanning by mutableStateOf(false)
        private set
    var devices by mutableStateOf<List<FoundDevice>>(emptyList())
        private set
    var link by mutableStateOf(Link.Idle)
        private set
    var connectedName by mutableStateOf("")
        private set
    var connectingAddress by mutableStateOf<String?>(null)
        private set
    var autoConnect by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var speed by mutableIntStateOf(0)
        private set
    var light by mutableStateOf(false)
        private set
    var lightColor by mutableIntStateOf(DeskFanProtocol.DEFAULT_COLOR)
        private set

    fun hasPermissions(): Boolean = requiredPermissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    fun isBluetoothOn(): Boolean = adapter?.isEnabled == true

    fun refreshAccess() {
        hasAccess = hasPermissions() && isBluetoothOn()
        if (!hasAccess) {
            message = null
            if (link != Link.Idle) cleanup()
            return
        }
        if (autoConnectPending && link == Link.Idle) {
            autoConnectPending = false
            prefs.getString(KEY_ADDRESS, null)?.let { connect(it, auto = true) }
        }
    }

    private fun rememberLast(address: String, name: String) {
        prefs.edit().putString(KEY_ADDRESS, address).putString(KEY_NAME, name).apply()
    }

    private fun forgetLast() {
        autoConnectPending = false
        prefs.edit().remove(KEY_ADDRESS).remove(KEY_NAME).apply()
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val record = result.scanRecord
            val name = record?.deviceName ?: result.device.name
            val hasService = record?.serviceUuids?.contains(serviceParcelUuid) == true
            val ours = hasService || (name != null && name.startsWith(DeskFanProtocol.NAME_PREFIX))
            if (!ours) return

            val address = result.device.address
            val previous = smoothedRssi[address]
            val smooth = if (previous == null) result.rssi.toFloat()
            else previous + RSSI_ALPHA * (result.rssi - previous)
            smoothedRssi[address] = smooth

            val list = devices.toMutableList()
            val index = list.indexOfFirst { it.address == address }
            val shownName = name ?: list.getOrNull(index)?.name ?: DeskFanProtocol.NAME_PREFIX
            val item = FoundDevice(shownName, address, smooth.roundToInt())
            if (index >= 0) list[index] = item else list.add(item)
            devices = list.sortedByDescending { it.rssi }
        }

        override fun onScanFailed(errorCode: Int) {
            scanning = false
            message = "Не удалось начать поиск (код $errorCode)"
        }
    }

    fun startScan() {
        refreshAccess()
        if (!hasAccess || scanning || link != Link.Idle) return
        val s = adapter?.bluetoothLeScanner ?: return
        scanner = s
        devices = emptyList()
        smoothedRssi.clear()
        try {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            s.startScan(null, settings, scanCallback)
            scanning = true
            main.postDelayed(stopScanRunnable, SCAN_TIMEOUT_MS)
        } catch (_: Exception) {
            message = "Не удалось начать поиск"
        }
    }

    fun stopScan() {
        main.removeCallbacks(stopScanRunnable)
        if (scanning) {
            try {
                scanner?.stopScan(scanCallback)
            } catch (_: Exception) {
            }
            scanning = false
        }
    }

    fun rescan() {
        stopScan()
        message = null
        startScan()
    }

    fun connect(address: String, auto: Boolean = false) {
        if (link != Link.Idle) return
        val device = adapter?.getRemoteDevice(address) ?: return
        stopScan()
        message = null
        userDisconnect = false
        autoConnect = auto
        connectingAddress = address
        val savedName = if (prefs.getString(KEY_ADDRESS, null) == address) prefs.getString(KEY_NAME, null) else null
        connectedName = devices.firstOrNull { it.address == address }?.name
            ?: savedName ?: DeskFanProtocol.NAME_PREFIX
        link = Link.Connecting
        main.postDelayed(connectTimeoutRunnable, CONNECT_TIMEOUT_MS)
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        forgetLast()
        val g = gatt
        if (g == null) {
            cleanup()
            return
        }
        userDisconnect = true
        val needSpeedOff = speed != 0
        val needLightOff = light && lightChar != null
        if (link != Link.Connected || (!needSpeedOff && !needLightOff)) {
            requestDisconnect(g)
            return
        }
        if (needSpeedOff) sendSpeed(0)
        if (needLightOff) sendLight(false)
        disconnectWhenIdle = true
        main.removeCallbacks(forceDisconnectRunnable)
        main.postDelayed(forceDisconnectRunnable, FORCE_DISCONNECT_MS)
    }

    private fun finishDisconnectNow() {
        disconnectWhenIdle = false
        main.removeCallbacks(forceDisconnectRunnable)
        gatt?.let { requestDisconnect(it) }
    }

    fun cancelConnect() {
        forgetLast()
        message = null
        cleanup()
        startScan()
    }

    fun close() {
        stopScan()
        main.removeCallbacksAndMessages(null)
        gatt?.let {
            it.disconnect()
            it.close()
        }
        gatt = null
    }

    private fun cleanup() {
        main.removeCallbacks(connectTimeoutRunnable)
        main.removeCallbacks(disconnectGuardRunnable)
        main.removeCallbacks(relaxPriorityRunnable)
        main.removeCallbacks(flushRunnable)
        main.removeCallbacks(forceDisconnectRunnable)
        disconnectWhenIdle = false
        highPriority = false
        gatt?.close()
        gatt = null
        speedChar = null
        lightChar = null
        colorChar = null
        pendingSpeed = null
        pendingLight = null
        pendingColor = null
        writing = false
        light = false
        link = Link.Idle
        connectingAddress = null
        autoConnect = false
        speed = 0
    }

    private fun fail(g: BluetoothGatt, text: String) {
        forgetLast()
        message = text
        requestDisconnect(g)
    }

    private fun requestDisconnect(g: BluetoothGatt) {
        userDisconnect = true
        g.disconnect()
        main.removeCallbacks(disconnectGuardRunnable)
        main.postDelayed(disconnectGuardRunnable, DISCONNECT_GUARD_MS)
    }

    fun sendSpeed(value: Int) {
        if (disconnectWhenIdle) return
        val v = value.coerceIn(0, 100)
        lastUserSpeedAt = SystemClock.uptimeMillis()
        speed = v
        pendingSpeed = v
        setPriority(true)
        scheduleRelax()
        flush()
    }

    fun sendLight(on: Boolean) {
        if (disconnectWhenIdle) return
        light = on
        if (lightChar != null) {
            pendingLight = on
            flush()
        }
    }

    fun sendColor(rgb: Int) {
        if (disconnectWhenIdle) return
        val value = rgb and 0xFFFFFF
        lightColor = value
        if (colorChar != null) {
            pendingColor = value
            setPriority(true)
            scheduleRelax()
            flush()
        }
    }

    private fun setPriority(high: Boolean) {
        val g = gatt ?: return
        if (highPriority == high) return
        highPriority = high
        g.requestConnectionPriority(
            if (high) BluetoothGatt.CONNECTION_PRIORITY_HIGH
            else BluetoothGatt.CONNECTION_PRIORITY_BALANCED
        )
    }

    private fun scheduleRelax() {
        main.removeCallbacks(relaxPriorityRunnable)
        main.postDelayed(relaxPriorityRunnable, RELAX_DELAY_MS)
    }

    private fun flush() {
        val g = gatt ?: return
        if (link != Link.Connected) return
        if (pendingLight == null && pendingColor == null && pendingSpeed == null) return
        if (writing && SystemClock.uptimeMillis() - lastWriteAt > WRITE_STALL_MS) writing = false
        if (writing) return

        val wait = lastWriteAt + MIN_WRITE_INTERVAL_MS - SystemClock.uptimeMillis()
        if (wait > 0) {
            main.removeCallbacks(flushRunnable)
            main.postDelayed(flushRunnable, wait)
            return
        }

        val lightValue = pendingLight
        val lightCh = lightChar
        if (lightValue != null && lightCh != null) {
            pendingLight = null
            if (!writeByte(g, lightCh, if (lightValue) 1 else 0)) {
                if (pendingLight == null) pendingLight = lightValue
                main.postDelayed(flushRunnable, WRITE_RETRY_MS)
            }
            return
        }

        val colorValue = pendingColor
        val colorCh = colorChar
        if (colorValue != null && colorCh != null) {
            pendingColor = null
            val bytes = byteArrayOf(
                (colorValue shr 16).toByte(), (colorValue shr 8).toByte(), colorValue.toByte()
            )
            if (!writeBytes(g, colorCh, bytes)) {
                if (pendingColor == null) pendingColor = colorValue
                main.postDelayed(flushRunnable, WRITE_RETRY_MS)
            }
            return
        }

        val speedValue = pendingSpeed ?: return
        val speedCh = speedChar ?: return
        pendingSpeed = null
        if (!writeByte(g, speedCh, speedValue)) {
            if (pendingSpeed == null) pendingSpeed = speedValue
            main.postDelayed(flushRunnable, WRITE_RETRY_MS)
        }
    }

    private fun writeByte(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: Int): Boolean =
        writeBytes(g, ch, byteArrayOf(value.toByte()))

    private fun writeBytes(g: BluetoothGatt, ch: BluetoothGattCharacteristic, bytes: ByteArray): Boolean {
        writing = true
        lastWriteAt = SystemClock.uptimeMillis()
        val ok = if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(ch, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                BluetoothStatusCodes.SUCCESS
        } else {
            ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            ch.value = bytes
            g.writeCharacteristic(ch)
        }
        if (!ok) writing = false
        return ok
    }

    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            main.post {
                if (g != gatt) {
                    g.close()
                    return@post
                }
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    setPriority(true)
                    g.discoverServices()
                } else {
                    val wasConnected = link == Link.Connected
                    val unexpected = !userDisconnect
                    userDisconnect = false
                    cleanup()
                    if (unexpected) {
                        message = if (wasConnected) "Связь потеряна" else "Не удалось подключиться"
                    }
                    if (!wasConnected && message != null) startScan()
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.post {
                if (g != gatt) return@post
                val service = g.getService(DeskFanProtocol.SERVICE_UUID)
                val ch = service?.getCharacteristic(DeskFanProtocol.SPEED_UUID)
                if (status != BluetoothGatt.GATT_SUCCESS || ch == null) {
                    fail(g, "Это устройство не похоже на DeskFan")
                    return@post
                }
                speedChar = ch
                lightChar = service?.getCharacteristic(DeskFanProtocol.LIGHT_UUID)
                colorChar = service?.getCharacteristic(DeskFanProtocol.COLOR_UUID)
                enableNotifications(g, ch)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            main.post {
                if (g != gatt) return@post
                speedChar?.let { readOrFinish(g, it) }
            }
        }

        override fun onCharacteristicRead(
            g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray, status: Int
        ) {
            handleRead(g, ch, value, status)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            handleRead(g, ch, ch.value ?: ByteArray(0), status)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray
        ) {
            handleNotify(g, value)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            handleNotify(g, ch.value ?: ByteArray(0))
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            main.post {
                if (g != gatt) return@post
                writing = false
                flush()
                if (disconnectWhenIdle && !writing && pendingSpeed == null && pendingLight == null && pendingColor == null) {
                    finishDisconnectNow()
                }
            }
        }
    }

    private fun enableNotifications(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
        g.setCharacteristicNotification(ch, true)
        val cccd = ch.getDescriptor(DeskFanProtocol.CCCD_UUID)
        if (cccd == null) {
            readOrFinish(g, ch)
            return
        }
        val started = if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) ==
                BluetoothStatusCodes.SUCCESS
        } else {
            cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            g.writeDescriptor(cccd)
        }
        if (!started) readOrFinish(g, ch)
    }

    private fun readOrFinish(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
        if (!g.readCharacteristic(ch)) finishConnect(g)
    }

    private fun handleRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
        main.post {
            if (g != gatt) return@post
            val ok = status == BluetoothGatt.GATT_SUCCESS && value.isNotEmpty()
            if (ch.uuid == DeskFanProtocol.COLOR_UUID) {
                if (status == BluetoothGatt.GATT_SUCCESS && value.size >= 3) {
                    val rgb = ((value[0].toInt() and 0xFF) shl 16) or
                        ((value[1].toInt() and 0xFF) shl 8) or (value[2].toInt() and 0xFF)
                    if (rgb != 0) lightColor = rgb
                }
                finishConnect(g)
            } else if (ch.uuid == DeskFanProtocol.LIGHT_UUID) {
                if (ok) light = (value[0].toInt() and 0xFF) != 0
                val colorCh = colorChar
                if (colorCh == null || !g.readCharacteristic(colorCh)) finishConnect(g)
            } else {
                if (ok) speed = (value[0].toInt() and 0xFF).coerceIn(0, 100)
                val lightCh = lightChar
                if (lightCh == null || !g.readCharacteristic(lightCh)) finishConnect(g)
            }
        }
    }

    private fun finishConnect(g: BluetoothGatt) {
        main.removeCallbacks(connectTimeoutRunnable)
        link = Link.Connected
        connectingAddress = null
        autoConnect = false
        rememberLast(g.device.address, connectedName)
        scheduleRelax()
    }

    private fun handleNotify(g: BluetoothGatt, value: ByteArray) {
        main.post {
            if (g != gatt || value.isEmpty()) return@post
            if (pendingSpeed != null || writing ||
                SystemClock.uptimeMillis() - lastUserSpeedAt < NOTIFY_QUIET_MS) return@post
            speed = (value[0].toInt() and 0xFF).coerceIn(0, 100)
        }
    }
}
