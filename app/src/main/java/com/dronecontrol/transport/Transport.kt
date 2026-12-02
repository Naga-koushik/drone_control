package com.dronecontrol.transport

import com.dronecontrol.data.ConnectionState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Low-level bidirectional transport abstraction.
 * Decouples physical medium (Wi-Fi sockets, Bluetooth RFCOMM, USB OTG, or Mock)
 * from high-level drone protocols (MAVLink).
 */
interface Transport {
    val connectionState: StateFlow<ConnectionState>

    /**
     * Initiates connection to the remote device/simulator.
     */
    suspend fun connect(): Result<Unit>

    /**
     * Closes the active transport link.
     */
    suspend fun disconnect()

    /**
     * Transmits raw bytes (e.g. MAVLink frames) through the transport.
     */
    suspend fun send(data: ByteArray): Result<Unit>

    /**
     * Transmits a diagnostic text line. Only meaningful for the simulator transport.
     */
    suspend fun send(message: String): Result<Unit> = send(message.toByteArray(Charsets.US_ASCII))

    /**
     * Human-readable transport diagnostics for the connection console.
     */
    fun incomingMessages(): Flow<String>

    /**
     * Raw inbound byte chunks (e.g. UDP datagrams). Single consumer.
     */
    fun incomingData(): Flow<ByteArray> = emptyFlow()
}
