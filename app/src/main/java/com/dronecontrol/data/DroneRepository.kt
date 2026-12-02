package com.dronecontrol.data

import android.content.Context
import com.dronecontrol.drone.DroneConnection
import com.dronecontrol.drone.MavlinkDroneConnection
import com.dronecontrol.drone.MockDroneConnection
import com.dronecontrol.transport.BluetoothTransport
import com.dronecontrol.transport.MockTransport
import com.dronecontrol.transport.WifiTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Single source of truth for drone communication, telemetry streaming,
 * and command dispatching.
 * Mediates between ViewModel and the active DroneConnection & Transport.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DroneRepository(
    private val appContext: Context? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
) {

    private val _activeConnectionType = MutableStateFlow(ConnectionType.SIMULATOR)
    val activeConnectionType: StateFlow<ConnectionType> = _activeConnectionType.asStateFlow()

    private val _isSimulation = MutableStateFlow(true)
    val isSimulation: StateFlow<Boolean> = _isSimulation.asStateFlow()

    // Active connection instance
    private var currentConnection: DroneConnection = MockDroneConnection(MockTransport(scope), scope)
    private val _connectionNotifier = MutableStateFlow(currentConnection)

    // Log messages from the transport layer for the connection screen console
    private val _consoleLogs = MutableSharedFlow<String>(extraBufferCapacity = 128)
    val consoleLogs: Flow<String> = _consoleLogs.asSharedFlow()

    /** Messages the pilot must see (pre-arm failures, link loss, rejected commands). */
    val alerts: Flow<String> = _connectionNotifier.flatMapLatest { it.alerts() }

    val connectionState: StateFlow<ConnectionState> = _connectionNotifier
        .flatMapLatest { it.connectionState }
        .stateIn(scope, SharingStarted.Eagerly, ConnectionState.DISCONNECTED)

    val telemetry: StateFlow<Telemetry> = _connectionNotifier
        .flatMapLatest { it.telemetry() }
        .stateIn(scope, SharingStarted.Eagerly, Telemetry())

    init {
        scope.launch {
            _connectionNotifier.flatMapLatest { it.logs() }.collect { _consoleLogs.emit(it) }
        }
    }

    /** True when a real (non-simulated) drone is armed: link changes must be refused. */
    val isRealDroneArmed: Boolean
        get() = !currentConnection.isSimulation && telemetry.value.isArmed

    /**
     * Connects using the currently selected connection type.
     */
    suspend fun connect(): Result<Unit> {
        _consoleLogs.emit("[REPO] Initiating connect to ${_activeConnectionType.value.title}...")
        return currentConnection.connect().onSuccess {
            _consoleLogs.emit("[REPO] Connected successfully to ${_activeConnectionType.value.title}")
        }.onFailure {
            _consoleLogs.emit("[REPO_ERR] Connection failed: ${it.message}")
        }
    }

    /**
     * Disconnects the active drone link.
     */
    suspend fun disconnect() {
        _consoleLogs.emit("[REPO] Disconnecting...")
        currentConnection.disconnect()
        _consoleLogs.emit("[REPO] Disconnected.")
    }

    /**
     * Switches the active connection type (Simulator, Wi-Fi ESP32, Bluetooth ESP32).
     * Always closes the previous link first (including one that is still connecting).
     */
    suspend fun switchConnection(
        type: ConnectionType,
        ipAddress: String = "192.168.4.1",
        port: Int = 14550,
        bluetoothAddress: String = ""
    ) {
        if (connectionState.value != ConnectionState.DISCONNECTED) {
            disconnect()
        }

        _activeConnectionType.value = type

        currentConnection = when (type) {
            ConnectionType.SIMULATOR -> MockDroneConnection(transport = MockTransport(scope), scope = scope)
            ConnectionType.WIFI -> MavlinkDroneConnection(
                transport = WifiTransport(context = appContext, ipAddress = ipAddress, port = port, scope = scope),
                scope = scope
            )
            ConnectionType.BLUETOOTH -> MavlinkDroneConnection(
                transport = BluetoothTransport(context = appContext, targetDevice = bluetoothAddress, scope = scope),
                scope = scope
            )
        }
        _isSimulation.value = currentConnection.isSimulation
        _connectionNotifier.value = currentConnection
        _consoleLogs.emit("[CONFIG] Switched connection mode to ${type.title}")
    }

    suspend fun arm(): Result<Unit> = currentConnection.arm()

    suspend fun disarm(): Result<Unit> = currentConnection.disarm()

    suspend fun takeoff(altitude: Double = 10.0): Result<Unit> = currentConnection.takeoff(altitude)

    suspend fun land(): Result<Unit> = currentConnection.land()

    suspend fun returnToLaunch(): Result<Unit> = currentConnection.returnToLaunch()

    suspend fun hold(): Result<Unit> = currentConnection.hold()

    suspend fun setFlightMode(mode: FlightMode): Result<Unit> = currentConnection.setFlightMode(mode)

    suspend fun sendManualControl(
        roll: Float,
        pitch: Float,
        yaw: Float,
        throttle: Float
    ): Result<Unit> = currentConnection.sendManualControl(roll, pitch, yaw, throttle)
}
