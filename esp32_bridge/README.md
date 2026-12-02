# ESP32 bridge: setup and first-flight guide

```
Phone (DroneControl app) ──Wi-Fi UDP 14550 (or Bluetooth SPP)──▶ ESP32 ──UART──▶ ArduPilot flight controller (ArduCopter)
```

The ESP32 is only a radio bridge. **The flight controller does the flying** (stabilisation, altitude hold, GPS hold, failsafes).
The app supports **ArduCopter** (multicopters) only. It refuses to connect to planes, rovers or PX4.

---

## 1. Flash the ESP32

1. Install the Arduino IDE and add the ESP32 board package
   (*File → Preferences → Additional boards URL*: `https://espressif.github.io/arduino-esp32/package_esp32_index.json`, then *Boards Manager → esp32*).
2. Open `esp32_mavlink_bridge/esp32_mavlink_bridge.ino`.
3. **Change `AP_PASSWORD`** (8+ characters). Anyone who joins this Wi-Fi network can control the drone.
4. Board: **ESP32 Dev Module**. Upload.
5. Open the Serial Monitor at 115200. You should see `[BRIDGE] Wi-Fi AP started`. The on-board LED blinks until the app connects, then stays on.

## 2. Wire it to the flight controller

| ESP32            | Flight controller TELEM port |
|------------------|------------------------------|
| GPIO16 (RX2)     | TX                           |
| GPIO17 (TX2)     | RX                           |
| GND              | GND (**mandatory**)          |
| VIN (5 V)        | 5 V (telemetry port or BEC)  |

Never power the ESP32 straight from the flight battery.

## 3. Flight controller parameters (Mission Planner / QGroundControl)

For the port the ESP32 is on (TELEM2 = `SERIAL2` shown):

| Parameter          | Value | Why |
|--------------------|-------|-----|
| `SERIAL2_PROTOCOL` | 2     | MAVLink 2 |
| `SERIAL2_BAUD`     | 115   | 115200, must match `FC_BAUD` in the sketch |
| `SYSID_MYGCS`      | 255   | Default. The app uses system ID 255; stick commands from any other ID are ignored |
| `FS_GCS_ENABLE`    | 1     | **GCS failsafe**: if the phone link drops for `FS_GCS_TIMEOUT` (5 s), the drone returns home (or lands without GPS) |

Keep a normal RC transmitter bound as a safety backup, at least for the first flights.
If you plan to fly with no RC receiver at all, ArduPilot's RC pre-arm checks and radio failsafe (`FS_THR_ENABLE`) have to be set up for that. Read the ArduPilot docs on flying without RC before changing them.

## 4. Connect the app

1. Power the drone **with props off**.
2. On the phone, join Wi-Fi **DroneControl-ESP32**. Android will warn "no internet". Choose to **stay connected**.
3. App → **Connection** → **Wi-Fi**. IP `192.168.4.1`, port `14550` → **CONNECT LINK**.
4. Status turns **CONNECTED** only after a real heartbeat from the flight controller (within 8 s); otherwise you get an error explaining what to check. The console shows flight controller messages (`[FC] ...`).

### Optional: Bluetooth instead of Wi-Fi

Wi-Fi is recommended: it has more range (~50–100 m vs ~10–30 m), is password protected, and reconnects by itself if the ESP32 resets.
Bluetooth Classic works only on the **original ESP32** (not ESP32-S3 / C3 / C6).

1. In the sketch set `#define ENABLE_BLUETOOTH 1` (you can keep `ENABLE_WIFI 1` too).
2. Arduino IDE: *Tools → Partition Scheme → Huge APP (3MB No OTA)* (Wi-Fi + Bluetooth do not fit the default partition). Upload.
3. Phone: *Settings → Bluetooth* → pair **DroneControl-ESP32**.
4. App → Connection → **Bluetooth**. Allow the "Nearby devices" permission when asked. Device name `DroneControl-ESP32` (or its MAC) → **CONNECT LINK**.
5. If the ESP32 restarts, press DISCONNECT then CONNECT again (Bluetooth does not reconnect by itself).

Anyone nearby can pair with the ESP32 while your phone is not connected. Connect before arming and stay connected.

## 5. Bench test (props OFF)

- Tilt the drone: the horizon and compass should move. Battery voltage should be correct.
- In the cockpit, pick **ALT HOLD** mode, ARM, and confirm the motors spin; then DISARM.
- Pre-arm problems (e.g. "PreArm: Compass not calibrated") pop up at the top of the screen. Fix them in Mission Planner.

## 6. How the controls map to ArduCopter

| App            | Sent to the flight controller |
|----------------|-------------------------------|
| ARM / DISARM   | Arm/disarm command. Arming is refused by the app in STABILIZE / ACRO; disarming while flying is refused by ArduCopter (use LAND) |
| TAKEOFF        | Switches to GUIDED, arms, takes off to the chosen height (**needs GPS lock**) |
| HOLD / ■ centre| LOITER with 3D GPS fix, otherwise ALT HOLD (holds height, may drift); sticks centred |
| LAND / RTL     | LAND / RTL mode |
| Direction pad  | Stick inputs at 10 Hz. They only move the drone in **ALT HOLD, HOLD, POS HOLD**. Releasing a button = centred stick = hover |

Safety behaviour built into the app:
- Stick data is **never** sent in STABILIZE/ACRO, where a centred throttle would be 50 % motor power.
- Switching to STABILIZE while armed is refused.
- Disconnecting or changing the link while armed is refused. Land and disarm first.
- No telemetry for 3 s → **LINK LOST** warning. LAND/RTL/HOLD buttons still try to send.
- Sticks are centred whenever the cockpit closes, the app goes to the background, or a button press is cancelled. The screen stays on while the app is open.

## 7. First flight

1. Open field, away from people, GPS 3D fix with 8+ satellites (shown on the Dashboard).
2. Either: **TAKEOFF** to 3–5 m → then press **HOLD**, or select **ALT HOLD** → ARM → hold **CLIMB**.
3. Fly gently with the pad. To stop: release all buttons (hover) or tap the centre button.
4. **LAND**, wait for the drone to disarm on the ground.

Wi-Fi range from a phone is roughly 50–100 m line of sight. Stay well inside it.

## Troubleshooting

| Symptom | Check |
|---------|-------|
| "Phone is not connected to Wi-Fi" | Join the ESP32 network first |
| "No heartbeat from the flight controller" | TX/RX swapped? Common GND? `SERIALx_PROTOCOL`/`BAUD` correct? The ESP32 serial monitor shows bytes to/from the phone |
| Battery shows `--%` | The FC has no current sensor/capacity set (`BATT_MONITOR`, `BATT_CAPACITY`). Voltage is still shown |
| Direction pad does nothing | You are in GUIDED/AUTO/RTL/LAND. Press HOLD or pick ALT HOLD |
| Bluetooth: "is not paired" | Pair the ESP32 in Android Bluetooth settings first; the name in the app must match exactly |
| Bluetooth: "Could not connect" | ESP32 flashed with `ENABLE_BLUETOOTH 1`? Original ESP32 chip? Another phone already connected? |
| Bluetooth: "permission denied" | Android Settings → Apps → DroneControl → Permissions → Nearby devices → Allow |
