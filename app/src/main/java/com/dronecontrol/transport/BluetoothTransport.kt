package com.dronecontrol.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.dronecontrol.data.ConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.util.UUID

/**
 * Bluetooth Classic (SPP / RFCOMM) transport to an ESP32 running the bridge firmware with
 * ENABLE_BLUETOOTH = 1. The ESP32 must be paired in Android's Bluetooth settings first;
 * [targetDevice] is its name (e.g. "DroneControl-ESP32") or MAC address.
 */
class BluetoothTransport(
    private val context: Context?,
    val targetDevice: String,
    private val scope: CoroutineScope
) : Transport {

    companion object {
        /** Standard Serial Port Profile UUID. */
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<String>(extraBufferCapacity = 64)
    private val incoming = Channel<ByteArray>(capacity = 512, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var output: OutputStream? = null
    private var readJob: Job? = null
    private val writeLock = Any()

    override suspend fun connect(): Result<Unit> = withContext(Dispatchers.IO) {
        if (_connectionState.value == ConnectionState.CONNECTED) return@withContext Result.success(Unit)
        _connectionState.value = ConnectionState.CONNECTING
        var newSocket: BluetoothSocket? = null
        try {
            val device = findPairedDevice()
            _incomingMessages.tryEmit("[BT] Connecting to ${describe(device)}...")
            newSocket = openSocket(device)
            socket = newSocket
            // Blocks until connected or failed (~12 s max); disconnect() closes the socket to abort.
            connectSocket(newSocket)
            output = newSocket.outputStream
            startReadLoop(newSocket)
            _connectionState.value = ConnectionState.CONNECTED
            _incomingMessages.tryEmit("[BT] Connected to ${describe(device)}")
            Result.success(Unit)
        } catch (e: Exception) {
            closeQuietly(newSocket)
            socket = null
            output = null
            _connectionState.value = ConnectionState.DISCONNECTED
            val message = when (e) {
                is SecurityException -> "Bluetooth permission denied. Allow 'Nearby devices' for DroneControl in Android settings."
                is IOException -> "Could not connect to $targetDevice over Bluetooth. Is the ESP32 powered, " +
                    "flashed with ENABLE_BLUETOOTH = 1, and not connected to another phone?"
                else -> e.message ?: "Bluetooth connection failed"
            }
            _incomingMessages.tryEmit("[BT] $message")
            Result.failure(IllegalStateException(message, e))
        }
    }

    private fun adapter(): BluetoothAdapter {
        val ctx = context ?: throw IllegalStateException("Bluetooth is unavailable")
        return ctx.getSystemService(BluetoothManager::class.java)?.adapter
            ?: throw IllegalStateException("This phone has no Bluetooth")
    }

    private fun hasConnectPermission(): Boolean {
        val ctx = context ?: return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission") // checked by hasConnectPermission()
    private fun findPairedDevice(): BluetoothDevice {
        val adapter = adapter()
        if (!hasConnectPermission()) {
            throw SecurityException("BLUETOOTH_CONNECT not granted")
        }
        if (!adapter.isEnabled) throw IllegalStateException("Bluetooth is turned off. Turn it on and try again.")
        val wanted = targetDevice.trim()
        if (wanted.isEmpty()) throw IllegalStateException("Enter the ESP32 Bluetooth name or MAC address")
        val bonded = adapter.bondedDevices.orEmpty()
        return bonded.firstOrNull { it.address.equals(wanted, ignoreCase = true) }
            ?: bonded.firstOrNull { it.name == wanted }
            ?: throw IllegalStateException(
                "\"$wanted\" is not paired. Pair it in Android Settings > Bluetooth first " +
                    "(paired: ${bonded.mapNotNull { it.name }.joinToString().ifEmpty { "none" }})."
            )
    }

    @SuppressLint("MissingPermission")
    private fun openSocket(device: BluetoothDevice): BluetoothSocket =
        device.createRfcommSocketToServiceRecord(SPP_UUID)

    @SuppressLint("MissingPermission") // permission verified in findPairedDevice(); SecurityException handled by caller
    private fun connectSocket(s: BluetoothSocket) = s.connect()

    @SuppressLint("MissingPermission")
    private fun describe(device: BluetoothDevice): String =
        "${device.name ?: "ESP32"} (${device.address})"

    private fun startReadLoop(s: BluetoothSocket) {
        readJob?.cancel()
        readJob = scope.launch(Dispatchers.IO) {
            val buf = ByteArray(1024)
            val input = s.inputStream
            while (isActive) {
                val n = try {
                    input.read(buf)
                } catch (e: IOException) {
                    -1
                }
                if (n < 0) {
                    if (socket === s) {
                        _incomingMessages.tryEmit("[BT] Connection closed by the ESP32")
                        _connectionState.value = ConnectionState.ERROR
                    }
                    break
                }
                if (n > 0) incoming.trySend(buf.copyOf(n))
            }
        }
    }

    override suspend fun disconnect() {
        _connectionState.value = ConnectionState.DISCONNECTING
        val s = socket
        socket = null
        output = null
        readJob?.cancel()
        readJob = null
        closeQuietly(s)
        _connectionState.value = ConnectionState.DISCONNECTED
        _incomingMessages.tryEmit("[BT] Disconnected")
    }

    override suspend fun send(data: ByteArray): Result<Unit> {
        val out = output ?: return Result.failure(IllegalStateException("Bluetooth transport not connected"))
        return withContext(Dispatchers.IO) {
            try {
                synchronized(writeLock) {
                    out.write(data)
                    out.flush()
                }
                Result.success(Unit)
            } catch (e: IOException) {
                Result.failure(e)
            }
        }
    }

    override fun incomingMessages(): Flow<String> = _incomingMessages.asSharedFlow()

    override fun incomingData(): Flow<ByteArray> = incoming.receiveAsFlow()

    private fun closeQuietly(s: BluetoothSocket?) {
        try {
            s?.close()
        } catch (e: IOException) {
            // already closed
        }
    }
}
