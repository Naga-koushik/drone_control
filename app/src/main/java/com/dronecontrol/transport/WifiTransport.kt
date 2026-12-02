package com.dronecontrol.transport

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketAddress
import java.net.SocketTimeoutException

/**
 * UDP transport to an ESP32 Wi-Fi MAVLink bridge (default 192.168.4.1:14550).
 *
 * The socket is bound to the phone's Wi-Fi network explicitly: the ESP32 access point has no
 * internet, and Android would otherwise route traffic over mobile data.
 */
class WifiTransport(
    private val context: Context?,
    val ipAddress: String = "192.168.4.1",
    val port: Int = 14550,
    private val scope: CoroutineScope
) : Transport {

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<String>(extraBufferCapacity = 64)
    private val incoming = Channel<ByteArray>(capacity = 512, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    @Volatile private var socket: DatagramSocket? = null
    @Volatile private var remote: InetSocketAddress? = null
    private var receiveJob: Job? = null

    override suspend fun connect(): Result<Unit> = withContext(Dispatchers.IO) {
        if (_connectionState.value == ConnectionState.CONNECTED) return@withContext Result.success(Unit)
        _connectionState.value = ConnectionState.CONNECTING

        var newSocket: DatagramSocket? = null
        try {
            if (port !in 1..65535) throw IllegalArgumentException("Invalid port $port")
            val address = InetAddress.getByName(ipAddress.trim())
            remote = InetSocketAddress(address, port)

            // Unbound socket so SO_REUSEADDR can be set before bind()
            newSocket = DatagramSocket(null as SocketAddress?).apply { reuseAddress = true }
            // Prefer the standard GCS port so bridges that send to :14550 also reach us.
            try {
                newSocket.bind(InetSocketAddress(port))
            } catch (e: Exception) {
                newSocket.bind(InetSocketAddress(0))
                _incomingMessages.tryEmit("[WIFI] Local port $port busy, using ${newSocket.localPort}")
            }
            bindToWifiNetwork(newSocket)
            newSocket.soTimeout = 500
            newSocket.receiveBufferSize = 64 * 1024

            socket = newSocket
            startReceiveLoop(newSocket, address)
            _connectionState.value = ConnectionState.CONNECTED
            _incomingMessages.tryEmit("[WIFI] UDP socket open -> $ipAddress:$port (local :${newSocket.localPort})")
            Result.success(Unit)
        } catch (e: Exception) {
            newSocket?.close()
            socket = null
            _connectionState.value = ConnectionState.DISCONNECTED
            _incomingMessages.tryEmit("[WIFI] Connect failed: ${e.message}")
            Result.failure(e)
        }
    }

    @Suppress("DEPRECATION")
    private fun bindToWifiNetwork(s: DatagramSocket) {
        val ctx = context ?: return // unit tests: no Android context
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return
        val wifi = cm.allNetworks.firstOrNull { network ->
            cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        } ?: throw IllegalStateException(
            "Phone is not connected to Wi-Fi. Join the ESP32 Wi-Fi network first."
        )
        wifi.bindSocket(s)
    }

    private fun startReceiveLoop(s: DatagramSocket, expectedSender: InetAddress) {
        receiveJob?.cancel()
        receiveJob = scope.launch(Dispatchers.IO) {
            val buf = ByteArray(2048)
            val packet = DatagramPacket(buf, buf.size)
            var announced = false
            while (isActive && !s.isClosed) {
                try {
                    packet.setLength(buf.size)
                    s.receive(packet)
                    if (packet.address != expectedSender) continue
                    if (!announced) {
                        announced = true
                        _incomingMessages.tryEmit("[WIFI] Receiving data from ${packet.address.hostAddress}:${packet.port}")
                    }
                    incoming.trySend(packet.data.copyOf(packet.length))
                } catch (e: SocketTimeoutException) {
                    // loop to re-check cancellation
                } catch (e: Exception) {
                    if (!s.isClosed) {
                        _incomingMessages.tryEmit("[WIFI] Receive error: ${e.message}")
                    }
                    break
                }
            }
        }
    }

    override suspend fun disconnect() {
        _connectionState.value = ConnectionState.DISCONNECTING
        receiveJob?.cancel()
        receiveJob = null
        socket?.close()
        socket = null
        _connectionState.value = ConnectionState.DISCONNECTED
        _incomingMessages.tryEmit("[WIFI] Socket closed")
    }

    override suspend fun send(data: ByteArray): Result<Unit> {
        val s = socket
        val target = remote
        if (s == null || target == null || _connectionState.value != ConnectionState.CONNECTED) {
            return Result.failure(IllegalStateException("Wi-Fi transport not connected"))
        }
        return withContext(Dispatchers.IO) {
            try {
                s.send(DatagramPacket(data, data.size, target))
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    override fun incomingMessages(): Flow<String> = _incomingMessages.asSharedFlow()

    override fun incomingData(): Flow<ByteArray> = incoming.receiveAsFlow()
}
