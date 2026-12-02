package com.dronecontrol.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dronecontrol.data.ConnectionState
import com.dronecontrol.data.ConnectionType
import com.dronecontrol.data.DroneRepository
import com.dronecontrol.data.FlightMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel managing GCS presentation logic and mediating between Compose UI and DroneRepository.
 */
class DroneViewModel(
    private val repository: DroneRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DroneUiState())
    val uiState: StateFlow<DroneUiState> = _uiState.asStateFlow()

    init {
        // Collect telemetry stream
        viewModelScope.launch {
            repository.telemetry.collect { telemetry ->
                _uiState.update { it.copy(telemetry = telemetry) }
            }
        }

        // Collect connection state stream
        viewModelScope.launch {
            repository.connectionState.collect { connState ->
                _uiState.update { it.copy(connectionState = connState) }
            }
        }

        // Collect simulation mode indicator
        viewModelScope.launch {
            repository.isSimulation.collect { isSim ->
                _uiState.update { it.copy(isSimulation = isSim) }
            }
        }

        // Flight controller alerts (pre-arm failures, link loss, ...) -> snackbar
        viewModelScope.launch {
            repository.alerts.collect { message -> showMessage(message) }
        }

        // Collect transport logs
        viewModelScope.launch {
            repository.consoleLogs.collect { logLine ->
                _uiState.update { current ->
                    val updated = (current.consoleLogs + logLine).takeLast(60)
                    current.copy(consoleLogs = updated)
                }
            }
        }
    }

    fun toggleConnect() {
        viewModelScope.launch {
            val state = _uiState.value
            if (state.connectionState == ConnectionState.DISCONNECTED) {
                if (state.activeConnectionType != ConnectionType.SIMULATOR) {
                    // Rebuild the link so the latest IP / port typed by the user is used
                    val port = state.portString.trim().toIntOrNull()
                    if (port == null || port !in 1..65535) {
                        showMessage("Invalid port \"${state.portString}\"")
                        return@launch
                    }
                    if (state.activeConnectionType == ConnectionType.WIFI && state.ipAddress.isBlank()) {
                        showMessage("Enter the ESP32 IP address (default 192.168.4.1)")
                        return@launch
                    }
                    repository.switchConnection(
                        type = state.activeConnectionType,
                        ipAddress = state.ipAddress.trim(),
                        port = port,
                        bluetoothAddress = state.bluetoothAddress
                    )
                }
                repository.connect().onFailure { showMessage(it.message ?: "Connection failed") }
            } else {
                if (state.connectionState.isConnected && repository.isRealDroneArmed) {
                    showMessage("Drone is armed. LAND and DISARM before disconnecting.")
                    return@launch
                }
                neutralizeSticks()
                repository.disconnect()
            }
        }
    }

    fun setConnectionType(type: ConnectionType) {
        viewModelScope.launch {
            if (type == _uiState.value.activeConnectionType) return@launch
            if (repository.isRealDroneArmed) {
                showMessage("Drone is armed. LAND and DISARM before changing the link.")
                return@launch
            }
            neutralizeSticks()
            val port = _uiState.value.portString.trim().toIntOrNull() ?: 14550
            repository.switchConnection(
                type = type,
                ipAddress = _uiState.value.ipAddress.trim(),
                port = port,
                bluetoothAddress = _uiState.value.bluetoothAddress
            )
            _uiState.update { it.copy(activeConnectionType = type) }
        }
    }

    fun updateIpAddress(ip: String) {
        _uiState.update { it.copy(ipAddress = ip) }
    }

    fun updatePort(port: String) {
        _uiState.update { it.copy(portString = port) }
    }

    fun updateBluetoothAddress(address: String) {
        _uiState.update { it.copy(bluetoothAddress = address) }
    }

    fun toggleArm() {
        val isArmed = _uiState.value.telemetry.isArmed
        if (!isArmed) {
            // Open confirmation dialog before arming spinning props
            _uiState.update { it.copy(isArmConfirmDialogOpen = true) }
        } else {
            // Immediate disarm
            viewModelScope.launch {
                repository.disarm().reportFailure()
            }
        }
    }

    fun confirmArm() {
        _uiState.update { it.copy(isArmConfirmDialogOpen = false) }
        viewModelScope.launch {
            repository.arm()
                .onSuccess {
                    // Arming only spins the motors at idle; the drone stays on the ground.
                    showMessage("Armed. Hold the climb button (left pad, up) to lift off, or tap Takeoff.")
                }
                .reportFailure()
        }
    }

    fun dismissArmDialog() {
        _uiState.update { it.copy(isArmConfirmDialogOpen = false) }
    }

    fun openTakeoffDialog() {
        _uiState.update { it.copy(isTakeoffDialogOpen = true) }
    }

    fun dismissTakeoffDialog() {
        _uiState.update { it.copy(isTakeoffDialogOpen = false) }
    }

    fun confirmTakeoff(altitude: Double) {
        _uiState.update { it.copy(isTakeoffDialogOpen = false, targetTakeoffAlt = altitude) }
        viewModelScope.launch {
            repository.takeoff(altitude).reportFailure()
        }
    }

    fun land() {
        viewModelScope.launch {
            repository.land().reportFailure()
        }
    }

    fun returnToLaunch() {
        viewModelScope.launch {
            repository.returnToLaunch().reportFailure()
        }
    }

    fun hold() {
        viewModelScope.launch {
            repository.hold().reportFailure()
        }
    }

    fun openModeSelector() {
        _uiState.update { it.copy(isModeSelectorOpen = true) }
    }

    fun dismissModeSelector() {
        _uiState.update { it.copy(isModeSelectorOpen = false) }
    }

    fun selectFlightMode(mode: FlightMode) {
        _uiState.update { it.copy(isModeSelectorOpen = false) }
        viewModelScope.launch {
            repository.setFlightMode(mode).reportFailure()
        }
    }

    fun onLeftJoystickMoved(x: Float, y: Float) {
        _uiState.update { it.copy(leftStickX = x, leftStickY = y) }
        dispatchJoystickInputs()
    }

    fun onRightJoystickMoved(x: Float, y: Float) {
        _uiState.update { it.copy(rightStickX = x, rightStickY = y) }
        dispatchJoystickInputs()
    }

    // Directional Button Handlers (Safe, non-aggressive, auto-stabilizing)
    fun setClimb(active: Boolean) {
        val y = if (active) 0.35f else 0.0f
        _uiState.update { it.copy(leftStickY = y) }
        dispatchJoystickInputs()
    }

    fun setDescend(active: Boolean) {
        val y = if (active) -0.30f else 0.0f
        _uiState.update { it.copy(leftStickY = y) }
        dispatchJoystickInputs()
    }

    fun setTurnLeft(active: Boolean) {
        val x = if (active) -0.50f else 0.0f
        _uiState.update { it.copy(leftStickX = x) }
        dispatchJoystickInputs()
    }

    fun setTurnRight(active: Boolean) {
        val x = if (active) 0.50f else 0.0f
        _uiState.update { it.copy(leftStickX = x) }
        dispatchJoystickInputs()
    }

    fun setMoveForward(active: Boolean) {
        val y = if (active) 0.40f else 0.0f
        _uiState.update { it.copy(rightStickY = y) }
        dispatchJoystickInputs()
    }

    fun setMoveBackward(active: Boolean) {
        val y = if (active) -0.40f else 0.0f
        _uiState.update { it.copy(rightStickY = y) }
        dispatchJoystickInputs()
    }

    fun setMoveLeft(active: Boolean) {
        val x = if (active) -0.40f else 0.0f
        _uiState.update { it.copy(rightStickX = x) }
        dispatchJoystickInputs()
    }

    fun setMoveRight(active: Boolean) {
        val x = if (active) 0.40f else 0.0f
        _uiState.update { it.copy(rightStickX = x) }
        dispatchJoystickInputs()
    }

    fun emergencyBrake() {
        neutralizeSticks()
        hold()
    }

    /**
     * Centre all sticks. Called whenever control could be lost mid-press
     * (cockpit closed, app sent to background, link changed).
     */
    fun neutralizeSticks() {
        _uiState.update {
            it.copy(
                leftStickX = 0f,
                leftStickY = 0f,
                rightStickX = 0f,
                rightStickY = 0f
            )
        }
        dispatchJoystickInputs()
    }

    private fun dispatchJoystickInputs() {
        viewModelScope.launch {
            val state = _uiState.value
            repository.sendManualControl(
                roll = state.rightStickX,
                pitch = state.rightStickY,
                yaw = state.leftStickX,
                throttle = state.leftStickY
            )
        }
    }

    fun setDarkMode(isDark: Boolean) {
        _uiState.update { it.copy(isDarkMode = isDark) }
    }

    fun openCockpit() {
        _uiState.update { it.copy(isCockpitOpen = true) }
    }

    fun closeCockpit() {
        neutralizeSticks()
        _uiState.update { it.copy(isCockpitOpen = false) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun onBluetoothPermissionDenied() {
        showMessage("Bluetooth needs the 'Nearby devices' permission. Allow it in Android settings, or use Wi-Fi.")
    }

        private fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    private fun Result<Unit>.reportFailure() {
        onFailure { showMessage(it.message ?: "Command failed") }
    }
}
