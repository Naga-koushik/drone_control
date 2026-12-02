package com.dronecontrol

import com.dronecontrol.data.ConnectionState
import com.dronecontrol.data.FlightMode
import com.dronecontrol.drone.MavlinkDroneConnection
import com.dronecontrol.mavlink.ArduCopterModes
import com.dronecontrol.mavlink.MavlinkEncoder
import com.dronecontrol.mavlink.MavlinkFrameParser
import com.dronecontrol.mavlink.MavlinkIds
import com.dronecontrol.mavlink.MavlinkPacket
import com.dronecontrol.transport.Transport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Simulated ArduCopter flight controller behind a fake transport.
 */
private class FakeArduCopter : Transport {
    private val state = MutableStateFlow(ConnectionState.DISCONNECTED)
    override val connectionState: StateFlow<ConnectionState> = state
    private val toApp = Channel<ByteArray>(Channel.UNLIMITED)
    private val fcEncoder = MavlinkEncoder(systemId = 1, componentId = 1)
    private val parser = MavlinkFrameParser()

    val received = mutableListOf<MavlinkPacket>()
    @Volatile var customMode = ArduCopterModes.STABILIZE
    @Volatile var armed = false
    @Volatile var ackResult = 0
    @Volatile var vehicleType = 2 // QUADROTOR
    private var heartbeatJob: Job? = null

    fun startHeartbeats(scope: CoroutineScope) {
        heartbeatJob = scope.launch {
            while (isActive) {
                sendHeartbeat()
                delay(1_000)
            }
        }
    }

    fun stopHeartbeats() {
        heartbeatJob?.cancel()
    }

    private fun sendHeartbeat() {
        val p = ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN)
        p.putInt(0, customMode.toInt())
        p.put(4, vehicleType.toByte())
        p.put(5, 3.toByte()) // ARDUPILOTMEGA
        p.put(6, ((if (armed) 0x80 else 0) or 0x01).toByte())
        p.put(7, 4.toByte())
        p.put(8, 3.toByte())
        toApp.trySend(fcEncoder.encode(MavlinkIds.MSG_HEARTBEAT, p.array()))
    }

    private fun sendAck(command: Int, result: Int) {
        val p = ByteBuffer.allocate(3).order(ByteOrder.LITTLE_ENDIAN)
        p.putShort(0, command.toShort())
        p.put(2, result.toByte())
        toApp.trySend(fcEncoder.encode(MavlinkIds.MSG_COMMAND_ACK, p.array()))
    }

    fun sent(messageId: Int): List<MavlinkPacket> = synchronized(received) { received.filter { it.messageId == messageId } }

    override suspend fun connect(): Result<Unit> {
        state.value = ConnectionState.CONNECTED
        return Result.success(Unit)
    }

    override suspend fun disconnect() {
        state.value = ConnectionState.DISCONNECTED
    }

    override suspend fun send(data: ByteArray): Result<Unit> {
        parser.feed(data) { packet ->
            synchronized(received) { received.add(packet) }
            if (packet.messageId == MavlinkIds.MSG_COMMAND_LONG) {
                val b = packet.payloadBuffer()
                val command = b.getShort(28).toInt() and 0xFFFF
                if (ackResult == 0) {
                    when (command) {
                        MavlinkIds.CMD_COMPONENT_ARM_DISARM -> armed = b.getFloat(0) == 1f
                        MavlinkIds.CMD_DO_SET_MODE -> customMode = b.getFloat(4).toLong()
                    }
                }
                if (command != MavlinkIds.CMD_REQUEST_MESSAGE) {
                    sendAck(command, ackResult)
                    sendHeartbeat() // report the new state immediately
                }
            }
        }
        return Result.success(Unit)
    }

    override fun incomingMessages(): Flow<String> = MutableSharedFlow()
    override fun incomingData(): Flow<ByteArray> = toApp.receiveAsFlow()
}

@OptIn(ExperimentalCoroutinesApi::class)
class MavlinkDroneConnectionTest {

    private fun MavlinkPacket.manualZ() = payloadBuffer().getShort(4).toInt()
    private fun MavlinkPacket.manualX() = payloadBuffer().getShort(0).toInt()

    @Test
    fun noHeartbeatMeansConnectFails() = runTest {
        val fc = FakeArduCopter()
        val conn = MavlinkDroneConnection(fc, backgroundScope, clock = { testScheduler.currentTime })
        val result = conn.connect()
        assertTrue(result.isFailure)
        assertEquals(ConnectionState.DISCONNECTED, conn.connectionState.value)
    }

    @Test
    fun rejectsNonCopterVehicle() = runTest {
        val fc = FakeArduCopter().apply { vehicleType = 1 } // FIXED_WING
        fc.startHeartbeats(backgroundScope)
        val conn = MavlinkDroneConnection(fc, backgroundScope, clock = { testScheduler.currentTime })
        assertTrue(conn.connect().isFailure)
        assertEquals(ConnectionState.DISCONNECTED, conn.connectionState.value)
    }

    @Test
    fun safetyBehaviourOnRealLink() = runTest {
        val fc = FakeArduCopter()
        fc.startHeartbeats(backgroundScope)
        val conn = MavlinkDroneConnection(fc, backgroundScope, clock = { testScheduler.currentTime })

        assertTrue(conn.connect().isSuccess)
        assertEquals(ConnectionState.CONNECTED, conn.connectionState.value)
        // GCS heartbeat and stream requests were sent
        assertTrue(fc.sent(MavlinkIds.MSG_HEARTBEAT).isNotEmpty())
        advanceTimeBy(100)
        assertEquals(4, fc.sent(MavlinkIds.MSG_REQUEST_DATA_STREAM).size)

        // STABILIZE (manual throttle): no stick data at all, and arming is refused by the app
        advanceTimeBy(2_000)
        assertEquals(0, fc.sent(MavlinkIds.MSG_MANUAL_CONTROL).size)
        assertTrue(conn.arm().isFailure)
        assertFalse(fc.armed)

        // Switch to ALT HOLD through the app: neutral sticks (throttle 500 = hold altitude)
        assertTrue(conn.setFlightMode(FlightMode.ALT_HOLD).isSuccess)
        advanceTimeBy(1_500)
        val neutral = fc.sent(MavlinkIds.MSG_MANUAL_CONTROL).last()
        assertEquals(500, neutral.manualZ())
        assertEquals(0, neutral.manualX())

        // Arming is now accepted
        assertTrue(conn.arm().isSuccess)
        assertTrue(fc.armed)

        // Direction pad input reaches the FC
        conn.sendManualControl(roll = 0f, pitch = 0.4f, yaw = 0f, throttle = 0.35f)
        advanceTimeBy(300)
        val moving = fc.sent(MavlinkIds.MSG_MANUAL_CONTROL).last()
        assertEquals(400, moving.manualX())
        assertEquals(675, moving.manualZ())

        // Switching to STABILIZE while armed is refused (app cannot fly manual throttle)
        assertTrue(conn.setFlightMode(FlightMode.STABILIZE).isFailure)
        assertEquals(ArduCopterModes.ALT_HOLD, fc.customMode)

        // HOLD without GPS falls back to ALT HOLD and centres the sticks
        assertTrue(conn.hold().isSuccess)
        advanceTimeBy(300)
        assertEquals(500, fc.sent(MavlinkIds.MSG_MANUAL_CONTROL).last().manualZ())

        // Rejected command is reported as a failure
        fc.ackResult = 4 // MAV_RESULT_FAILED
        val disarm = conn.disarm()
        assertTrue(disarm.isFailure)
        assertTrue(disarm.exceptionOrNull()!!.message!!.contains("FAILED"))
        assertTrue(fc.armed)
        fc.ackResult = 0

        // Link loss is detected and recovers
        fc.stopHeartbeats()
        advanceTimeBy(4_000)
        assertEquals(ConnectionState.ERROR, conn.connectionState.value)
        fc.startHeartbeats(backgroundScope)
        advanceTimeBy(1_000)
        assertEquals(ConnectionState.CONNECTED, conn.connectionState.value)

        conn.disconnect()
        assertEquals(ConnectionState.DISCONNECTED, conn.connectionState.value)
    }
}
