package com.dronecontrol.data

/**
 * Represents the state of the communication link to the drone or ESP32 bridge.
 */
enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DISCONNECTING,
    ERROR;

    val isConnected: Boolean
        get() = this == CONNECTED

    val isBusy: Boolean
        get() = this == CONNECTING || this == DISCONNECTING

    /** Link is up or temporarily lost (ERROR): pilot commands like LAND / RTL may still get through. */
    val canSendCommands: Boolean
        get() = this == CONNECTED || this == ERROR

    /** Label for the connect / disconnect button. */
    val linkButtonLabel: String
        get() = when (this) {
            DISCONNECTED -> "CONNECT LINK"
            CONNECTING -> "CANCEL CONNECT"
            ERROR -> "DISCONNECT (LINK LOST)"
            else -> "DISCONNECT LINK"
        }
}
