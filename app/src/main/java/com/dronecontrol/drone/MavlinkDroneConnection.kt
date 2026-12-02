package com.dronecontrol.drone

import com.dronecontrol.data.ConnectionState
import com.dronecontrol.data.FlightMode
import com.dronecontrol.data.GpsFix
import com.dronecontrol.data.Telemetry
import com.dronecontrol.mavlink.ArduCopterModes
import com.dronecontrol.mavlink.MavlinkEncoder
import com.dronecontrol.mavlink.MavlinkFrameParser
import com.dronecontrol.mavlink.MavlinkIds
import com.dronecontrol.mavlink.MavlinkMessage
import com.dronecontrol.mavlink.MavlinkPacket
import com.dronecontrol.mavlink.MavlinkPayloads
import com.dronecontrol.transport.Transport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real drone link: speaks MAVLink to an ArduCopter flight controller through an ESP32 bridge.
 *
 * Safety design:
 *  - The link counts as CONNECTED only after a HEARTBEAT from an ArduCopter autopilot.
 *    No heartbeat for [LINK_TIMEOUT_MS] -> state ERROR ("link lost") until heartbeats resume.
 *  - A GCS heartbeat is sent at 1 Hz so ArduPilot's GCS failsafe (FS_GCS_ENABLE) can trigger
 *    if the phone link dies.
 *  - Stick data (MANUAL_CONTROL) is streamed at 10 Hz, but only in altitude-holding / autonomous
 *    modes where a centred throttle means "hover". In STABILIZE/ACRO nothing is streamed,
 *    because a centred throttle there would be 50 % motor power.
 *  - Every command waits for COMMAND_ACK; rejections are reported to the pilot.
 */
class MavlinkDroneConnection(
    private val transport: Transport,
    private val scope: CoroutineScope,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : DroneConnection {

    companion object {
        const val HEARTBEAT_WAIT_MS = 8_000L
        const val LINK_TIMEOUT_MS = 3_000L
        const val COMMAND_TIMEOUT_MS = 1_500L
        const val COMMAND_ATTEMPTS = 3
        const val STICK_PERIOD_MS = 100L
    }

    private class ConnectCancelled : Exception("Connection cancelled")

    override val isSimulation: Boolean = false

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _telemetry = MutableStateFlow(initialTelemetry())
    private val _logs = MutableSharedFlow<String>(extraBufferCapacity = 128)
    private val _alerts = MutableSharedFlow<String>(extraBufferCapacity = 32)
    private val acks = MutableSharedFlow<MavlinkMessage.CommandAck>(extraBufferCapacity = 16)

    private val encoder = MavlinkEncoder()
    private val parser = MavlinkFrameParser()
    private val commandMutex = Mutex()
    private val connectMutex = Mutex()

    private var session: CoroutineScope? = null
    private var firstHeartbeat: CompletableDeferred<MavlinkMessage.Heartbeat>? = null

    // Vehicle state (written by the receive loop, read by command/stick coroutines)
    @Volatile private var targetSystem = -1
    @Volatile private var targetComponent = -1
    @Volatile private var lastHeartbeatMs = 0L
    @Volatile private var customMode = -1L
    @Volatile private var isArmed = false
    @Volatile private var gpsFixType = 0
    @Volatile private var homeLat: Double? = null
    @Volatile private var homeLon: Double? = null

    // Stick inputs (-1..1), written from the UI
    @Volatile private var stickRoll = 0f
    @Volatile private var stickPitch = 0f
    @Volatile private var stickYaw = 0f
    @Volatile private var stickThrottle = 0f
    @Volatile private var warnedSticksIgnored = false

    override fun telemetry(): Flow<Telemetry> = _telemetry.asStateFlow()
    override fun logs(): Flow<String> = _logs.asSharedFlow()
    override fun alerts(): Flow<String> = _alerts.asSharedFlow()

    /** Healthy link: required for arming and takeoff. */
    private val linkUp: Boolean
        get() = _connectionState.value == ConnectionState.CONNECTED

    /** Link up or temporarily lost: LAND / RTL / HOLD / DISARM are still attempted. */
    private val canCommand: Boolean
        get() = _connectionState.value.canSendCommands && targetSystem >= 0

    // ---------------------------------------------------------------- connection lifecycle

    override suspend fun connect(): Result<Unit> = connectMutex.withLock {
        if (_connectionState.value != ConnectionState.DISCONNECTED) {
            return Result.success(Unit)
        }
        setState(ConnectionState.CONNECTING)
        log("[LINK] Opening transport...")

        val opened = transport.connect()
        if (opened.isFailure) {
            setState(ConnectionState.DISCONNECTED)
            return Result.failure(opened.exceptionOrNull() ?: IllegalStateException("Transport failed"))
        }

        val heartbeatWaiter = CompletableDeferred<MavlinkMessage.Heartbeat>()
        firstHeartbeat = heartbeatWaiter
        val newSession = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
        session = newSession
        startReceiving(newSession)
        startGcsHeartbeat(newSession)

        log("[LINK] Waiting for flight controller heartbeat...")
        val heartbeat = try {
            withTimeoutOrNull(HEARTBEAT_WAIT_MS) { heartbeatWaiter.await() }
        } catch (e: ConnectCancelled) {
            return Result.failure(e)
        }

        if (session !== newSession) {
            // disconnect() ran while we were waiting
            return Result.failure(ConnectCancelled())
        }

        if (heartbeat == null) {
            teardown()
            return Result.failure(
                IllegalStateException(
                    "No heartbeat from the flight controller. Check: phone joined the ESP32 Wi-Fi, " +
                        "ESP32 wired to the FC telemetry port, FC powered, matching baud rate."
                )
            )
        }

        if (heartbeat.autopilot != MavlinkIds.MAV_AUTOPILOT_ARDUPILOTMEGA || heartbeat.type !in MavlinkIds.COPTER_TYPES) {
            teardown()
            return Result.failure(
                IllegalStateException(
                    "Unsupported vehicle (autopilot=${heartbeat.autopilot}, type=${heartbeat.type}). " +
                        "This app supports ArduPilot multicopters (ArduCopter) only."
                )
            )
        }

        setState(ConnectionState.CONNECTED)
        log("[LINK] Flight controller found: sysid=$targetSystem compid=$targetComponent")
        requestStreams()
        requestHomePosition()
        startWatchdog(newSession)
        startStickLoop(newSession)
        Result.success(Unit)
    }

    override suspend fun disconnect() {
        firstHeartbeat?.completeExceptionally(ConnectCancelled())
        setState(ConnectionState.DISCONNECTING)
        teardown()
        log("[LINK] Disconnected")
    }

    private suspend fun teardown() {
        session?.cancel()
        session = null
        firstHeartbeat = null
        transport.disconnect()
        targetSystem = -1
        targetComponent = -1
        lastHeartbeatMs = 0L
        customMode = -1L
        isArmed = false
        gpsFixType = 0
        homeLat = null
        homeLon = null
        neutralizeSticks()
        _telemetry.value = initialTelemetry()
        setState(ConnectionState.DISCONNECTED)
    }

    private fun setState(state: ConnectionState) {
        _connectionState.value = state
        _telemetry.update { it.copy(connectionState = state) }
    }

    // ---------------------------------------------------------------- background loops

    private fun startReceiving(session: CoroutineScope) {
        session.launch {
            transport.incomingData().collect { chunk ->
                parser.feed(chunk) { packet -> handlePacket(packet) }
            }
        }
        session.launch {
            transport.incomingMessages().collect { log(it) }
        }
    }

    private fun startGcsHeartbeat(session: CoroutineScope) {
        session.launch {
            val payload = MavlinkPayloads.gcsHeartbeat()
            while (isActive) {
                transport.send(encoder.encode(MavlinkIds.MSG_HEARTBEAT, payload))
                delay(1_000)
            }
        }
    }

    private fun startWatchdog(session: CoroutineScope) {
        session.launch {
            while (isActive) {
                delay(500)
                val silentFor = clock() - lastHeartbeatMs
                val state = _connectionState.value
                if (state == ConnectionState.CONNECTED && silentFor > LINK_TIMEOUT_MS) {
                    setState(ConnectionState.ERROR)
                    alert("LINK LOST: no telemetry from the drone for ${silentFor / 1000}s. " +
                        "The flight controller's GCS failsafe will act if the link does not return.")
                } else if (state == ConnectionState.ERROR && silentFor <= LINK_TIMEOUT_MS) {
                    setState(ConnectionState.CONNECTED)
                    alert("Link restored")
                    requestStreams()
                }
            }
        }
    }

    private fun startStickLoop(session: CoroutineScope) {
        session.launch {
            while (isActive) {
                sendSticksOnce()
                delay(STICK_PERIOD_MS)
            }
        }
    }

    private suspend fun sendSticksOnce() {
        val mode = customMode
        val target = targetSystem
        if (target < 0 || !ArduCopterModes.isSafeForStickStream(mode)) return
        val state = _connectionState.value
        if (state != ConnectionState.CONNECTED && state != ConnectionState.ERROR) return

        val pilotModes = ArduCopterModes.acceptsPilotSticks(mode)
        val roll = if (pilotModes) stickRoll else 0f
        val pitch = if (pilotModes) stickPitch else 0f
        val yaw = if (pilotModes) stickYaw else 0f
        val throttle = if (pilotModes) stickThrottle else 0f

        val payload = MavlinkPayloads.manualControl(
            target = target,
            x = (pitch * 1000f).roundToInt(),
            y = (roll * 1000f).roundToInt(),
            z = (500f + throttle * 500f).roundToInt(),
            r = (yaw * 1000f).roundToInt()
        )
        transport.send(encoder.encode(MavlinkIds.MSG_MANUAL_CONTROL, payload))
    }

    // ---------------------------------------------------------------- inbound handling

    private fun handlePacket(packet: MavlinkPacket) {
        val message = MavlinkMessage.decode(packet) ?: return

        if (message is MavlinkMessage.Heartbeat) {
            if (message.type == MavlinkIds.MAV_TYPE_GCS || message.autopilot == MavlinkIds.MAV_AUTOPILOT_INVALID) return
            if (targetSystem < 0) {
                targetSystem = packet.systemId
                targetComponent = packet.componentId
            }
            if (packet.systemId != targetSystem || packet.componentId != targetComponent) return
            handleHeartbeat(message)
            firstHeartbeat?.complete(message)
            return
        }

        if (targetSystem < 0 || packet.systemId != targetSystem) return

        when (message) {
            is MavlinkMessage.SysStatus -> _telemetry.update {
                it.copy(
                    batteryVoltage = if (message.voltageMillivolts == 0xFFFF) it.batteryVoltage else message.voltageMillivolts / 1000f,
                    batteryPercentage = message.batteryRemaining.coerceIn(-1, 100),
                    batteryCurrent = if (message.currentCentiamps < 0) -1f else message.currentCentiamps / 100f
                )
            }
            is MavlinkMessage.GpsRawInt -> {
                gpsFixType = message.fixType
                _telemetry.update {
                    it.copy(gpsFix = gpsFixFrom(message.fixType), satelliteCount = if (message.satellitesVisible == 255) 0 else message.satellitesVisible)
                }
            }
            is MavlinkMessage.Attitude -> _telemetry.update {
                it.copy(roll = Math.toDegrees(message.rollRad.toDouble()).toFloat(), pitch = Math.toDegrees(message.pitchRad.toDouble()).toFloat())
            }
            is MavlinkMessage.GlobalPositionInt -> {
                val lat = message.latE7 / 1e7
                val lon = message.lonE7 / 1e7
                val heading = if (message.headingCdeg != 0xFFFF) message.headingCdeg / 100f else null
                _telemetry.update {
                    it.copy(
                        latitude = lat,
                        longitude = lon,
                        altitude = message.altMm / 1000f,
                        relativeAltitude = message.relativeAltMm / 1000f,
                        groundSpeed = (hypot(message.vxCms.toDouble(), message.vyCms.toDouble()) / 100.0).toFloat(),
                        verticalSpeed = -message.vzCms / 100f,
                        heading = heading ?: it.heading,
                        yaw = heading ?: it.yaw,
                        distanceToHome = distanceToHome(lat, lon),
                        timestamp = clock()
                    )
                }
            }
            is MavlinkMessage.VfrHud -> _telemetry.update {
                val heading = ((message.heading % 360) + 360) % 360
                it.copy(groundSpeed = message.groundSpeed, verticalSpeed = message.climb, heading = heading.toFloat(), yaw = heading.toFloat())
            }
            is MavlinkMessage.HomePosition -> {
                val lat = message.latE7 / 1e7
                val lon = message.lonE7 / 1e7
                homeLat = lat
                homeLon = lon
                _telemetry.update {
                    it.copy(hasHome = true, homeLatitude = lat, homeLongitude = lon, distanceToHome = distanceToHome(it.latitude, it.longitude))
                }
            }
            is MavlinkMessage.CommandAck -> {
                acks.tryEmit(message)
            }
            is MavlinkMessage.StatusText -> {
                log("[FC] ${message.text}")
                // MAV_SEVERITY 0..4 = EMERGENCY, ALERT, CRITICAL, ERROR, WARNING (includes "PreArm: ...")
                if (message.severity <= 4) alert(message.text)
            }
            is MavlinkMessage.Heartbeat -> Unit
        }
    }

    private fun handleHeartbeat(hb: MavlinkMessage.Heartbeat) {
        lastHeartbeatMs = clock()
        val wasArmed = isArmed
        val previousMode = customMode
        isArmed = hb.isArmed
        customMode = hb.customMode

        if (previousMode != hb.customMode) {
            warnedSticksIgnored = false
            log("[FC] Mode: ${ArduCopterModes.fromCustomMode(hb.customMode).displayName} (${hb.customMode})")
        }
        if (!wasArmed && isArmed) {
            log("[FC] ARMED")
            // ArduPilot sets home at arming; ask for it once it has been recorded.
            session?.launch {
                delay(1_500)
                requestHomePosition()
            }
        } else if (wasArmed && !isArmed) {
            log("[FC] DISARMED")
        }

        _telemetry.update {
            it.copy(
                isArmed = hb.isArmed,
                flightMode = ArduCopterModes.fromCustomMode(hb.customMode),
                connectionState = _connectionState.value,
                timestamp = clock()
            )
        }
    }

    // ---------------------------------------------------------------- commands

    override suspend fun arm(): Result<Unit> {
        if (!linkUp) return notConnected()
        if (!ArduCopterModes.isSafeForStickStream(customMode)) {
            return failure(
                "Arming refused by app: current mode ${ArduCopterModes.fromCustomMode(customMode).displayName} uses manual throttle, " +
                    "which this app cannot fly. Select ALT HOLD or HOLD first, or use TAKEOFF."
            )
        }
        return sendCommand(MavlinkIds.CMD_COMPONENT_ARM_DISARM, "ARM", p1 = 1f)
    }

    override suspend fun disarm(): Result<Unit> {
        if (!canCommand) return notConnected()
        // Normal (non-forced) disarm: ArduCopter refuses this while flying, which is what we want.
        val result = sendCommand(MavlinkIds.CMD_COMPONENT_ARM_DISARM, "DISARM", p1 = 0f)
        if (result.isFailure) {
            return Result.failure(IllegalStateException("${result.exceptionOrNull()?.message}. If the drone is flying, use LAND."))
        }
        return result
    }

    override suspend fun takeoff(altitude: Double): Result<Unit> {
        if (!linkUp) return notConnected()
        val alt = altitude.coerceIn(1.0, 120.0).toFloat()

        if (customMode != ArduCopterModes.GUIDED) {
            setMode(ArduCopterModes.GUIDED, "GUIDED").onFailure {
                return failure("Takeoff needs GUIDED mode (GPS lock required): ${it.message}")
            }
            if (!waitFor(3_000) { customMode == ArduCopterModes.GUIDED }) {
                return failure("Flight controller did not enter GUIDED mode")
            }
        }
        if (!isArmed) {
            sendCommand(MavlinkIds.CMD_COMPONENT_ARM_DISARM, "ARM", p1 = 1f).onFailure { return Result.failure(it) }
            if (!waitFor(3_000) { isArmed }) {
                return failure("Drone did not arm. Check the pre-arm messages.")
            }
        }
        return sendCommand(MavlinkIds.CMD_NAV_TAKEOFF, "TAKEOFF", p7 = alt).onSuccess {
            log("[CMD] Taking off to ${alt}m. Tap HOLD at altitude to fly with the direction pad.")
        }
    }

    override suspend fun land(): Result<Unit> {
        if (!canCommand) return notConnected()
        return setMode(ArduCopterModes.LAND, "LAND")
    }

    override suspend fun returnToLaunch(): Result<Unit> {
        if (!canCommand) return notConnected()
        return setMode(ArduCopterModes.RTL, "RTL")
    }

    override suspend fun hold(): Result<Unit> {
        if (!canCommand) return notConnected()
        neutralizeSticks()
        return if (gpsFixType >= 3) {
            setMode(ArduCopterModes.LOITER, "HOLD (LOITER)")
        } else {
            log("[CMD] No 3D GPS fix: holding altitude only (ALT HOLD). The drone may drift.")
            setMode(ArduCopterModes.ALT_HOLD, "ALT HOLD")
        }
    }

    override suspend fun setFlightMode(mode: FlightMode): Result<Unit> {
        if (!canCommand) return notConnected()
        if (mode == FlightMode.HOLD) return hold()
        val custom = ArduCopterModes.toCustomMode(mode)
            ?: return failure("${mode.displayName} is not available on ArduCopter")
        if (isArmed && !ArduCopterModes.isSafeForStickStream(custom)) {
            return failure("Refusing ${mode.displayName} while armed: it needs manual throttle from an RC transmitter.")
        }
        return setMode(custom, mode.displayName)
    }

    override suspend fun sendManualControl(roll: Float, pitch: Float, yaw: Float, throttle: Float): Result<Unit> {
        stickRoll = roll.coerceIn(-1f, 1f)
        stickPitch = pitch.coerceIn(-1f, 1f)
        stickYaw = yaw.coerceIn(-1f, 1f)
        stickThrottle = throttle.coerceIn(-1f, 1f)

        val anyInput = stickRoll != 0f || stickPitch != 0f || stickYaw != 0f || stickThrottle != 0f
        if (anyInput && linkUp && !ArduCopterModes.acceptsPilotSticks(customMode) && !warnedSticksIgnored) {
            warnedSticksIgnored = true
            alert("Direction pad is ignored in ${ArduCopterModes.fromCustomMode(customMode).displayName}. Use HOLD or ALT HOLD to fly manually.")
        }
        return Result.success(Unit)
    }

    private fun neutralizeSticks() {
        stickRoll = 0f
        stickPitch = 0f
        stickYaw = 0f
        stickThrottle = 0f
    }

    private suspend fun setMode(custom: Long, label: String): Result<Unit> =
        sendCommand(MavlinkIds.CMD_DO_SET_MODE, "MODE $label", p1 = MavlinkIds.MAV_MODE_FLAG_CUSTOM_MODE_ENABLED.toFloat(), p2 = custom.toFloat())

    /**
     * Sends COMMAND_LONG and waits for the matching COMMAND_ACK, retrying on silence.
     */
    private suspend fun sendCommand(
        command: Int,
        label: String,
        p1: Float = 0f, p2: Float = 0f, p3: Float = 0f, p4: Float = 0f,
        p5: Float = 0f, p6: Float = 0f, p7: Float = 0f
    ): Result<Unit> = commandMutex.withLock {
        if (!canCommand) return notConnected()
        log("[TX] $label")
        for (attempt in 0 until COMMAND_ATTEMPTS) {
            val payload = MavlinkPayloads.commandLong(
                targetSystem, targetComponent, command, p1, p2, p3, p4, p5, p6, p7, confirmation = attempt
            )
            val ack = coroutineScope {
                val waiter = async(start = CoroutineStart.UNDISPATCHED) {
                    withTimeoutOrNull(COMMAND_TIMEOUT_MS) { acks.first { it.command == command } }
                }
                val sent = transport.send(encoder.encode(MavlinkIds.MSG_COMMAND_LONG, payload))
                if (sent.isFailure) {
                    waiter.cancel()
                    null
                } else {
                    waiter.await()
                }
            }
            if (ack != null) {
                // 0 = ACCEPTED, 5 = IN_PROGRESS
                return if (ack.result == 0 || ack.result == 5) {
                    log("[ACK] $label accepted")
                    Result.success(Unit)
                } else {
                    failure("$label ${MavlinkIds.commandResultName(ack.result)} by flight controller")
                }
            }
        }
        failure("$label: no response from flight controller")
    }

    private fun requestStreams() {
        val target = targetSystem
        if (target < 0) return
        session?.launch {
            listOf(
                MavlinkIds.STREAM_EXTENDED_STATUS to 2,
                MavlinkIds.STREAM_POSITION to 5,
                MavlinkIds.STREAM_EXTRA1 to 10,
                MavlinkIds.STREAM_EXTRA2 to 5
            ).forEach { (stream, rate) ->
                transport.send(
                    encoder.encode(
                        MavlinkIds.MSG_REQUEST_DATA_STREAM,
                        MavlinkPayloads.requestDataStream(target, targetComponent, stream, rate, start = true)
                    )
                )
            }
        }
    }

    private fun requestHomePosition() {
        val target = targetSystem
        if (target < 0) return
        session?.launch {
            // Fire-and-forget: the ACK is ignored, HOME_POSITION arrives as a normal message.
            transport.send(
                encoder.encode(
                    MavlinkIds.MSG_COMMAND_LONG,
                    MavlinkPayloads.commandLong(target, targetComponent, MavlinkIds.CMD_REQUEST_MESSAGE, p1 = MavlinkIds.MSG_HOME_POSITION.toFloat())
                )
            )
        }
    }

    // ---------------------------------------------------------------- helpers

    private suspend fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean =
        withTimeoutOrNull(timeoutMs) {
            while (!condition()) delay(50)
            true
        } ?: false

    private fun notConnected(): Result<Unit> = failure("Not connected to the drone")

    private fun failure(message: String): Result<Unit> {
        log("[ERR] $message")
        return Result.failure(IllegalStateException(message))
    }

    private fun log(line: String) {
        _logs.tryEmit(line)
    }

    private fun alert(message: String) {
        log("[ALERT] $message")
        _alerts.tryEmit(message)
    }

    private fun gpsFixFrom(fixType: Int): GpsFix = when (fixType) {
        0 -> GpsFix.NO_GPS
        1 -> GpsFix.NO_FIX
        2 -> GpsFix.FIX_2D
        3 -> GpsFix.FIX_3D
        4 -> GpsFix.DGPS
        5 -> GpsFix.RTK_FLOAT
        6 -> GpsFix.RTK_FIXED
        else -> GpsFix.FIX_3D // 7 = STATIC, 8 = PPP: both are at least a 3D fix
    }

    private fun distanceToHome(lat: Double, lon: Double): Float {
        val hLat = homeLat ?: return 0f
        val hLon = homeLon ?: return 0f
        val r = 6_371_000.0
        val dLat = Math.toRadians(hLat - lat)
        val dLon = Math.toRadians(hLon - lon)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat)) * cos(Math.toRadians(hLat)) * sin(dLon / 2) * sin(dLon / 2)
        return (r * 2 * atan2(sqrt(a), sqrt(1 - a))).toFloat()
    }

    private fun initialTelemetry() = Telemetry(
        batteryPercentage = -1,
        batteryVoltage = 0f,
        latitude = 0.0,
        longitude = 0.0,
        gpsFix = GpsFix.NO_GPS,
        flightMode = FlightMode.OTHER,
        connectionState = ConnectionState.DISCONNECTED
    )
}
