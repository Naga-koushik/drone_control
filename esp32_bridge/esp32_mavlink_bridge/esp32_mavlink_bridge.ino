/*
 * ESP32 Wi-Fi / Bluetooth <-> UART MAVLink bridge for the DroneControl Android app.
 *
 *   Phone (DroneControl app)  ==Wi-Fi UDP 14550 or Bluetooth SPP==>  ESP32  ==UART==>  ArduPilot flight controller
 *
 * Wi-Fi: the ESP32 creates its own network. The phone joins it and the app sends MAVLink to
 * 192.168.4.1:14550. Replies from the flight controller go to the address/port of the last
 * phone packet.
 * Bluetooth (optional, set ENABLE_BLUETOOTH below): pair the phone with BT_NAME, then pick
 * "Bluetooth" in the app.
 * Bytes are forwarded unchanged in both directions; the ESP32 does not parse MAVLink.
 *
 * Wiring (ESP32 DevKit V1):
 *   ESP32 GPIO16 (RX2)  <-  FC TELEM TX
 *   ESP32 GPIO17 (TX2)  ->  FC TELEM RX
 *   ESP32 GND           --  FC GND        (common ground is mandatory)
 *   ESP32 VIN (5 V)     <-  5 V from the FC telemetry port or a BEC (NOT the battery directly)
 *
 * Flight controller parameters (example for TELEM2 = SERIAL2):
 *   SERIAL2_PROTOCOL = 2    (MAVLink 2)
 *   SERIAL2_BAUD     = 115  (115200, must match FC_BAUD below)
 *
 * Board: "ESP32 Dev Module" (Arduino core for ESP32 2.x or 3.x).
 * With ENABLE_BLUETOOTH = 1 also set Tools > Partition Scheme > "Huge APP (3MB No OTA)".
 */

// ------------------------------------------------------------------ link selection
// Wi-Fi (recommended): longer range, survives ESP32 resets, password protected.
#define ENABLE_WIFI       1
// Bluetooth Classic SPP: original ESP32 only (NOT ESP32-S3 / C3 / C6). Range ~10-30 m.
// WARNING: anyone in range can pair while your phone is not connected. Prefer Wi-Fi.
#define ENABLE_BLUETOOTH  0

#if !ENABLE_WIFI && !ENABLE_BLUETOOTH
#error "Enable at least one link: ENABLE_WIFI or ENABLE_BLUETOOTH"
#endif

#include <WiFi.h>
#include <WiFiUdp.h>

#if ENABLE_BLUETOOTH
#include "BluetoothSerial.h"
#if !defined(CONFIG_BT_ENABLED) || !defined(CONFIG_BLUEDROID_ENABLED) || !defined(CONFIG_BT_SPP_ENABLED)
#error "Bluetooth Classic SPP is not available on this chip. Use an original ESP32, or set ENABLE_BLUETOOTH 0."
#endif
#endif

// ------------------------------------------------------------------ configuration
static const char*    AP_SSID     = "DroneControl-ESP32";
static const char*    AP_PASSWORD = "dronecontrol123";   // 8+ characters. CHANGE THIS before flying.
static const int      AP_CHANNEL  = 6;
static const uint16_t UDP_PORT    = 14550;
static const char*    BT_NAME     = "DroneControl-ESP32"; // Bluetooth name shown when pairing

static const uint32_t FC_BAUD     = 115200;              // must match SERIALx_BAUD on the FC
static const int      FC_RX_PIN   = 16;                  // ESP32 RX <- FC TX
static const int      FC_TX_PIN   = 17;                  // ESP32 TX -> FC RX
static const int      LED_PIN     = 2;                   // on-board LED on most DevKit boards

// Phone packets older than this mean "no app connected" (LED goes back to blinking).
static const uint32_t CLIENT_TIMEOUT_MS = 3000;
// Flush serial data to the phone after this much line silence (keeps MAVLink frames together).
static const uint32_t SERIAL_IDLE_FLUSH_US = 2000;

// ------------------------------------------------------------------ state
HardwareSerial& FC = Serial2;

#if ENABLE_WIFI
WiFiUDP udp;
IPAddress clientIp;
uint16_t  clientPort = 0;
bool      haveClient = false;
uint32_t  lastClientPacketMs = 0;
#endif

#if ENABLE_BLUETOOTH
BluetoothSerial SerialBT;
bool btWasConnected = false;
#endif

uint8_t  serialBuf[1024];
size_t   serialLen = 0;
uint32_t lastSerialByteUs = 0;

uint8_t  rxBuf[1500];

uint32_t bytesToFc = 0;
uint32_t bytesToPhone = 0;
uint32_t lastStatsMs = 0;

void setup() {
  Serial.begin(115200);   // USB debug console
  pinMode(LED_PIN, OUTPUT);
  digitalWrite(LED_PIN, LOW);

  FC.setRxBufferSize(4096);   // must be called before begin()
  FC.begin(FC_BAUD, SERIAL_8N1, FC_RX_PIN, FC_TX_PIN);

  Serial.println();
#if ENABLE_WIFI
  WiFi.mode(WIFI_AP);
  WiFi.softAPConfig(IPAddress(192, 168, 4, 1), IPAddress(192, 168, 4, 1), IPAddress(255, 255, 255, 0));
  // Only one station allowed: a second phone must not be able to send stick commands.
  bool apOk = WiFi.softAP(AP_SSID, AP_PASSWORD, AP_CHANNEL, 0 /* not hidden */, 1 /* max clients */);
  WiFi.setSleep(false);       // no modem sleep: lower and steadier latency
  udp.begin(UDP_PORT);
  Serial.println(apOk ? "[BRIDGE] Wi-Fi AP started" : "[BRIDGE] ERROR: Wi-Fi AP failed to start");
  Serial.printf("[BRIDGE] SSID: %s  IP: %s  UDP port: %u\n", AP_SSID, WiFi.softAPIP().toString().c_str(), UDP_PORT);
#else
  WiFi.mode(WIFI_OFF);
#endif

#if ENABLE_BLUETOOTH
  bool btOk = SerialBT.begin(BT_NAME);
  Serial.printf("[BRIDGE] Bluetooth SPP %s as \"%s\"\n", btOk ? "started" : "FAILED to start", BT_NAME);
#endif

  Serial.printf("[BRIDGE] FC UART: %lu baud, RX=GPIO%d TX=GPIO%d\n", (unsigned long)FC_BAUD, FC_RX_PIN, FC_TX_PIN);
}

static void forwardPhoneToFc() {
#if ENABLE_WIFI
  int packetSize = udp.parsePacket();
  while (packetSize > 0) {
    int n = udp.read(rxBuf, sizeof(rxBuf));
    if (n > 0) {
      IPAddress ip = udp.remoteIP();
      uint16_t port = udp.remotePort();
      if (!haveClient || ip != clientIp || port != clientPort) {
        Serial.printf("[BRIDGE] App connected over Wi-Fi from %s:%u\n", ip.toString().c_str(), port);
      }
      clientIp = ip;
      clientPort = port;
      haveClient = true;
      lastClientPacketMs = millis();
      FC.write(rxBuf, (size_t)n);
      bytesToFc += (uint32_t)n;
    }
    packetSize = udp.parsePacket();
  }
#endif

#if ENABLE_BLUETOOTH
  bool btConnected = SerialBT.hasClient();
  if (btConnected != btWasConnected) {
    btWasConnected = btConnected;
    Serial.println(btConnected ? "[BRIDGE] App connected over Bluetooth" : "[BRIDGE] Bluetooth app disconnected");
  }
  int btAvail = SerialBT.available();
  while (btAvail > 0) {
    size_t chunk = ((size_t)btAvail < sizeof(rxBuf)) ? (size_t)btAvail : sizeof(rxBuf);
    size_t n = SerialBT.readBytes(rxBuf, chunk);
    if (n == 0) break;
    FC.write(rxBuf, n);
    bytesToFc += (uint32_t)n;
    btAvail = SerialBT.available();
  }
#endif
}

static void flushSerialToPhone() {
  if (serialLen == 0) return;
#if ENABLE_WIFI
  if (haveClient) {
    udp.beginPacket(clientIp, clientPort);
    udp.write(serialBuf, serialLen);
    udp.endPacket();
    bytesToPhone += (uint32_t)serialLen;
  }
#endif
#if ENABLE_BLUETOOTH
  if (SerialBT.hasClient()) {
    SerialBT.write(serialBuf, serialLen);
    bytesToPhone += (uint32_t)serialLen;
  }
#endif
  // No app yet: the data is dropped (the FC streams continuously, nothing important is lost).
  serialLen = 0;
}

static void forwardFcToPhone() {
  while (FC.available() > 0 && serialLen < sizeof(serialBuf)) {
    serialBuf[serialLen++] = (uint8_t)FC.read();
    lastSerialByteUs = micros();
  }
  bool full = serialLen >= sizeof(serialBuf) - 64;
  bool idle = serialLen > 0 && (uint32_t)(micros() - lastSerialByteUs) > SERIAL_IDLE_FLUSH_US;
  if (full || idle) {
    flushSerialToPhone();
  }
}

static void updateStatus() {
  uint32_t now = millis();
  bool appActive = false;
  int wifiStations = 0;
#if ENABLE_WIFI
  appActive = haveClient && (now - lastClientPacketMs) < CLIENT_TIMEOUT_MS;
  wifiStations = WiFi.softAPgetStationNum();
#endif
#if ENABLE_BLUETOOTH
  appActive = appActive || SerialBT.hasClient();
#endif
  // Solid LED = app connected. Slow blink = waiting for the app.
  digitalWrite(LED_PIN, appActive ? HIGH : (((now / 500) % 2) ? HIGH : LOW));

  if (now - lastStatsMs >= 5000) {
    lastStatsMs = now;
    Serial.printf("[BRIDGE] wifi stations=%d app=%s  to FC: %lu B  to phone: %lu B\n",
                  wifiStations, appActive ? "yes" : "no",
                  (unsigned long)bytesToFc, (unsigned long)bytesToPhone);
  }
}

void loop() {
  forwardPhoneToFc();
  forwardFcToPhone();
  updateStatus();
  delay(0);   // yield to the Wi-Fi / Bluetooth stacks without adding latency
}
