package com.quill.app.watch

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class BleStatus { IDLE, SCANNING, CONNECTING, CONNECTED }

class BleDevice(val name: String, val address: String)

data class BleState(
    val status: BleStatus = BleStatus.IDLE,
    val found: List<BleDevice> = emptyList(),
    val bpm: Int = 0,
    val name: String = "",
    val message: String = "",
)

/**
 * Live heart rate from any Bluetooth watch or band that uses the standard "Heart Rate" profile (service 0x180D).
 * Many bands only send it when a "heart rate broadcast / share heart rate" option is switched on in the watch.
 * The connection lives as long as the app process does.
 */
@SuppressLint("MissingPermission")
object BleHeartRate {
    private val HR_SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    private val HR_MEASURE: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
    private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private val _state = MutableStateFlow(BleState())
    val state: StateFlow<BleState> = _state.asStateFlow()
    private val main = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var scanCb: ScanCallback? = null
    private var appCtx: Context? = null

    fun neededPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun hasPermission(ctx: Context): Boolean = neededPermissions().all {
        ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun adapter(ctx: Context): BluetoothAdapter? =
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    fun isSupported(ctx: Context): Boolean = ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    /** Scans for heart-rate devices. With a [hint] (e.g. from a QR code) the first device whose name contains it is connected automatically. */
    fun scan(ctx: Context, hint: String? = null) {
        val app = ctx.applicationContext
        appCtx = app
        val ad = adapter(app)
        if (ad == null || !ad.isEnabled) {
            _state.value = _state.value.copy(message = "Turn Bluetooth on first.")
            return
        }
        if (!hasPermission(app)) {
            _state.value = _state.value.copy(message = "Bluetooth permission is needed.")
            return
        }
        stopScan()
        val scanner = ad.bluetoothLeScanner ?: return
        val seen = LinkedHashMap<String, BleDevice>()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device
                val raw: String? = try { dev.name } catch (_: SecurityException) { null }
                val name = raw ?: "Heart-rate device"
                if (!seen.containsKey(dev.address)) {
                    seen[dev.address] = BleDevice(name, dev.address)
                    _state.value = _state.value.copy(found = seen.values.toList())
                    if (!hint.isNullOrBlank() && name.contains(hint, ignoreCase = true)) connect(app, dev.address, name)
                }
            }

            override fun onScanFailed(errorCode: Int) {
                _state.value = _state.value.copy(status = BleStatus.IDLE, message = "Scan failed ($errorCode).")
            }
        }
        scanCb = cb
        try {
            val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(HR_SERVICE)).build()
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            scanner.startScan(listOf(filter), settings, cb)
            _state.value = _state.value.copy(status = BleStatus.SCANNING, found = emptyList(), message = "")
            main.postDelayed({
                if (scanCb === cb) {
                    stopScan()
                    val cur = _state.value
                    if (cur.status == BleStatus.SCANNING) {
                        _state.value = cur.copy(
                            status = BleStatus.IDLE,
                            message = if (cur.found.isEmpty()) "No heart-rate device found. Switch on heart rate broadcast on your watch and try again." else "",
                        )
                    }
                }
            }, 15_000L)
        } catch (e: Exception) {
            _state.value = _state.value.copy(status = BleStatus.IDLE, message = "Could not scan (${e.javaClass.simpleName}).")
        }
    }

    fun stopScan() {
        val cb = scanCb ?: return
        scanCb = null
        try {
            appCtx?.let { adapter(it)?.bluetoothLeScanner?.stopScan(cb) }
        } catch (_: Exception) {
        }
    }

    fun connect(ctx: Context, address: String, name: String) {
        val app = ctx.applicationContext
        appCtx = app
        if (!hasPermission(app)) {
            _state.value = _state.value.copy(message = "Bluetooth permission is needed.")
            return
        }
        stopScan()
        disconnectInternal()
        val dev: BluetoothDevice = try {
            adapter(app)?.getRemoteDevice(address) ?: return
        } catch (_: Exception) {
            return
        }
        _state.value = _state.value.copy(status = BleStatus.CONNECTING, name = name, message = "")
        gatt = try {
            if (Build.VERSION.SDK_INT >= 23) dev.connectGatt(app, true, callback, BluetoothDevice.TRANSPORT_LE)
            else dev.connectGatt(app, true, callback)
        } catch (e: Exception) {
            _state.value = _state.value.copy(status = BleStatus.IDLE, message = "Could not connect (${e.javaClass.simpleName}).")
            null
        }
        WatchStore.setBle(app, name, address)
    }

    /** Called when the app opens: reconnect to the band that was used last time. */
    fun reconnectSaved(ctx: Context) {
        val app = ctx.applicationContext
        WatchStore.init(app)
        val d = WatchStore.data.value
        if (d.bleAddress.isBlank() || !hasPermission(app)) return
        if (_state.value.status == BleStatus.CONNECTED || _state.value.status == BleStatus.CONNECTING) return
        if (adapter(app)?.isEnabled != true) return
        connect(app, d.bleAddress, d.bleName.ifBlank { "Heart-rate device" })
    }

    fun disconnect(ctx: Context) {
        disconnectInternal()
        WatchStore.setBle(ctx.applicationContext, "", "")
        _state.value = BleState()
    }

    private fun disconnectInternal() {
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {
        }
        gatt = null
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                try { g.discoverServices() } catch (_: Exception) { }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                // autoConnect = true keeps trying to reach the band again by itself.
                _state.value = _state.value.copy(status = BleStatus.CONNECTING, bpm = 0)
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val ch = g.getService(HR_SERVICE)?.getCharacteristic(HR_MEASURE)
            if (ch == null) {
                _state.value = _state.value.copy(status = BleStatus.IDLE, message = "This device does not share heart rate over Bluetooth.")
                return
            }
            try {
                g.setCharacteristicNotification(ch, true)
                val cccd = ch.getDescriptor(CCCD)
                if (cccd != null) {
                    if (Build.VERSION.SDK_INT >= 33) {
                        g.writeDescriptor(cccd, android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        cccd.value = android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        g.writeDescriptor(cccd)
                    }
                }
                _state.value = _state.value.copy(status = BleStatus.CONNECTED, message = "")
            } catch (e: Exception) {
                _state.value = _state.value.copy(status = BleStatus.IDLE, message = "Could not start heart rate (${e.javaClass.simpleName}).")
            }
        }

        @Deprecated("Used on Android 12 and older; newer versions call this one too")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            handle(ch.value)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) {
            handle(value)
        }
    }

    private fun handle(v: ByteArray?) {
        if (v == null || v.size < 2) return
        val flags = v[0].toInt()
        val is16 = (flags and 0x01) != 0
        val bpm = if (!is16) (v[1].toInt() and 0xFF)
        else if (v.size >= 3) ((v[1].toInt() and 0xFF) or ((v[2].toInt() and 0xFF) shl 8)) else 0
        if (bpm <= 0) return
        _state.value = _state.value.copy(status = BleStatus.CONNECTED, bpm = bpm)
        appCtx?.let { WatchStore.addLiveHr(it, bpm) }
    }
}
