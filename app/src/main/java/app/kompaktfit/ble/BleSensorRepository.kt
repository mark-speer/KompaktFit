package app.kompaktfit.ble

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.annotation.SuppressLint
import android.content.Context
import android.os.ParcelUuid
import app.kompaktfit.data.AppPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class SensorReading(
    val heartRateBpm: Int? = null,
    val cadenceRpm: Int? = null,
    val receivedAtMillis: Long = System.currentTimeMillis(),
)

data class ScannedSensor(
    val name: String,
    val address: String,
)

@SuppressLint("MissingPermission")
class BleSensorRepository(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = AppPreferences(context)
    private val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
    private val adapter: BluetoothAdapter? = manager?.adapter
    private var gatt: BluetoothGatt? = null
    private var scanCallback: ScanCallback? = null

    private val _reading = MutableStateFlow(SensorReading())
    val reading: StateFlow<SensorReading> = _reading.asStateFlow()

    private val _devices = MutableStateFlow<List<ScannedSensor>>(emptyList())
    val devices: StateFlow<List<ScannedSensor>> = _devices.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _scanError = MutableStateFlow<String?>(null)
    val scanError: StateFlow<String?> = _scanError.asStateFlow()

    fun startScan() {
        if (!hasPermissions() || adapter?.isEnabled != true) {
            throw IllegalStateException("Bluetooth permission or adapter is unavailable")
        }
        stopScan()
        _devices.value = emptyList()
        _scanError.value = null
        scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = ScannedSensor(result.device.name ?: "BLE sensor", result.device.address)
                _devices.value = (_devices.value + device).distinctBy { it.address }
            }

            override fun onScanFailed(errorCode: Int) {
                _connected.value = false
                _devices.value = emptyList()
                _scanError.value = "BLE scan failed with error $errorCode"
            }
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        val filters = listOf(
            ScanFilter.Builder().setServiceUuid(ParcelUuid(HEART_RATE_SERVICE)).build(),
            ScanFilter.Builder().setServiceUuid(ParcelUuid(RUNNING_SPEED_CADENCE_SERVICE)).build(),
        )
        adapter.bluetoothLeScanner?.startScan(filters, settings, scanCallback)
    }

    fun stopScan() {
        if (hasPermissions()) {
            adapter?.bluetoothLeScanner?.stopScan(scanCallback ?: return)
        }
        scanCallback = null
    }

    fun selectDevice(address: String) {
        stopScan()
        preferences.heartRateDeviceAddress = address
        connectSavedDevice()
    }

    fun connectSavedDevice() {
        val address = preferences.heartRateDeviceAddress ?: return
        disconnect()
        if (!hasPermissions() || adapter?.isEnabled != true) return
        val device = adapter.getRemoteDevice(address)
        gatt = device.connectGatt(appContext, true, callback)
    }

    fun disconnect() {
        if (hasPermissions()) {
            gatt?.disconnect()
            gatt?.close()
        }
        gatt = null
        _connected.value = false
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                _connected.value = true
                if (hasPermissions()) gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                _connected.value = false
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS || !hasPermissions()) return
            listOf(
                HEART_RATE_SERVICE to HEART_RATE_MEASUREMENT,
                RUNNING_SPEED_CADENCE_SERVICE to RSC_MEASUREMENT,
            ).forEach { (serviceId, characteristicId) ->
                gatt.getService(serviceId)
                    ?.getCharacteristic(characteristicId)
                    ?.let { enableNotifications(gatt, it) }
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            updateReading(characteristic.uuid, value)
        }

        @Deprecated("Deprecated in Android 13")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            updateReading(characteristic.uuid, characteristic.value)
        }
    }

    private fun enableNotifications(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
    ) {
        gatt.setCharacteristicNotification(characteristic, true)
        characteristic.getDescriptor(CLIENT_CHARACTERISTIC_CONFIGURATION)?.let { descriptor ->
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(
                    descriptor,
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,
                )
            } else {
                descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                gatt.writeDescriptor(descriptor)
            }
        }
    }

    private fun updateReading(uuid: UUID, value: ByteArray) {
        val current = _reading.value
        when (uuid) {
            HEART_RATE_MEASUREMENT -> parseHeartRate(value)?.let {
                _reading.value = current.copy(heartRateBpm = it, receivedAtMillis = System.currentTimeMillis())
            }
            RSC_MEASUREMENT -> parseCadence(value)?.let {
                _reading.value = current.copy(cadenceRpm = it, receivedAtMillis = System.currentTimeMillis())
            }
        }
    }

    private fun hasPermissions(): Boolean =
        androidx.core.content.ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.BLUETOOTH_CONNECT,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                appContext,
                android.Manifest.permission.BLUETOOTH_SCAN,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    companion object {
        private val HEART_RATE_SERVICE: UUID = UUID.fromString("0000180D-0000-1000-8000-00805f9b34fb")
        private val HEART_RATE_MEASUREMENT: UUID = UUID.fromString("00002A37-0000-1000-8000-00805f9b34fb")
        private val RUNNING_SPEED_CADENCE_SERVICE: UUID =
            UUID.fromString("00001814-0000-1000-8000-00805f9b34fb")
        private val RSC_MEASUREMENT: UUID = UUID.fromString("00002A53-0000-1000-8000-00805f9b34fb")
        private val CLIENT_CHARACTERISTIC_CONFIGURATION: UUID =
            UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        fun parseHeartRate(value: ByteArray): Int? {
            if (value.isEmpty()) return null
            val usesSixteenBit = value[0].toInt() and 0x01 != 0
            return if (usesSixteenBit) {
                if (value.size < 3) return null
                (value[1].toInt() and 0xff) or ((value[2].toInt() and 0xff) shl 8)
            } else {
                if (value.size < 2) null else value[1].toInt() and 0xff
            }.takeIf { it in 20..250 }
        }

        fun parseCadence(value: ByteArray): Int? {
            if (value.size < 4) return null
            return (value[3].toInt() and 0xff).takeIf { it in 0..250 }
        }
    }
}
