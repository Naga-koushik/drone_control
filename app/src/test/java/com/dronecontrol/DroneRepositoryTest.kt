package com.dronecontrol

import com.dronecontrol.data.ConnectionState
import com.dronecontrol.data.ConnectionType
import com.dronecontrol.data.DroneRepository
import com.dronecontrol.data.FlightMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DroneRepositoryTest {

    // Repository flows and the simulator never complete: run them in backgroundScope.
    private fun TestScope.newRepository() = DroneRepository(scope = backgroundScope)

    @Test
    fun testRepositoryInitializesInSimulationMode() = runTest {
        val repository = newRepository()
        assertTrue(repository.isSimulation.value)
        assertEquals(ConnectionType.SIMULATOR, repository.activeConnectionType.value)
    }

    @Test
    fun testConnectAndTelemetryStream() = runTest {
        val repository = newRepository()
        val connectResult = repository.connect()
        assertTrue(connectResult.isSuccess)
        // connectionState is derived through stateIn; wait for it to catch up
        assertEquals(ConnectionState.CONNECTED, repository.connectionState.first { it == ConnectionState.CONNECTED })

        val telemetry = repository.telemetry.first()
        assertTrue(telemetry.batteryPercentage > 0)
    }

    @Test
    fun testSwitchConnectionToWifi() = runTest {
        val repository = newRepository()
        repository.switchConnection(
            type = ConnectionType.WIFI,
            ipAddress = "192.168.4.1",
            port = 14550
        )
        assertEquals(ConnectionType.WIFI, repository.activeConnectionType.value)
        org.junit.Assert.assertFalse(repository.isSimulation.value)
    }

    @Test
    fun testFlightModeDispatch() = runTest {
        val repository = newRepository()
        repository.connect()
        val modeResult = repository.setFlightMode(FlightMode.ALT_HOLD)
        assertTrue(modeResult.isSuccess)
    }

    @Test
    fun testBluetoothWithoutAndroidContextFailsCleanly() = runTest {
        val repository = newRepository()
        repository.switchConnection(type = ConnectionType.BLUETOOTH, bluetoothAddress = "DroneControl-ESP32")
        org.junit.Assert.assertFalse(repository.isSimulation.value)
        val result = repository.connect()
        assertTrue(result.isFailure)
        assertEquals(ConnectionState.DISCONNECTED, repository.connectionState.value)
    }
}
