/*
  Kilowhat - ESP32 DevKit V1 real PZEM-004T meter
  ------------------------------------------------
  Reads real PZEM-004T v3.0 readings over UART every 1 second, with:
    - MFRC522 / RC522 RFID reader
    - BLE GATT notifications for live telemetry (multi-client)
    - Wi-Fi HTTP POST for completed sessions

  Real-meter behavior:
    - PZEM voltage/current/power/energy/frequency/PF are polled every 1 second.
    - A load is considered present when measured active power is above 4 W.
    - A new load starts a 5-second RFID identification window.
    - If no tag is read within 5 seconds, appliance ID becomes "unknown_id".
    - A session closes after 5 seconds continuously below the 4 W load threshold.

  IMPORTANT:
  - ESP32 target: ESP32 Dev Module (ESP32 DevKit board).
  - Install MFRC522 and PZEM004Tv30 (mandulaj) libraries.
  - WiFi, HTTPClient, SPI, and ESP32 BLE are provided by the ESP32 core.
  - PZEM energy() is returned in kWh and is converted to Wh below.
  - Never connect PZEM mains terminals to the ESP32/breadboard.
*/

#include <WiFi.h>
#include <HTTPClient.h>
#include <WiFiClient.h>
#include <SPI.h>
#include <time.h>
#include <new>
#include <math.h>

#include <MFRC522.h>
#include <PZEM004Tv30.h>

#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>

// ---------------------------------------------------------------------------
// USER CONFIGURATION - CHANGE THESE VALUES
// ---------------------------------------------------------------------------
const char *WIFI_SSID     = "HUAWEI-Fhh8";
const char *WIFI_PASSWORD = "DkXgm4eP";

// Use your COMPUTER'S LAN IPv4 address here, not localhost / 127.0.0.1.
// Example: http://192.168.1.100:8080/api/sessions
const char *BACKEND_URL = "http://192.168.18.68:8080/api/sessions";

const char *OUTLET_ID = "OUTLET_NODE_01";
const char *UNKNOWN_ID = "unknown_id";
const char *NO_APPLIANCE = "NONE";

// ---------------------------------------------------------------------------
// BLE STREAM LIMIT - CHANGE THIS VALUE
// Maximum number of phones that may be connected and receiving the live
// telemetry stream at the same time. Extra phones that try to connect while
// the limit is reached are disconnected immediately.
//   - Minimum: 1
//   - Hardware ceiling: 9 (ESP32 Bluedroid ACL limit)
//   - Practical: 2-3. Every extra client costs RAM and shares the radio with
//     Wi-Fi, so higher values may delay HTTP POSTs or drop notifications.
// ---------------------------------------------------------------------------
#define MAX_BLE_STREAMS 3

static_assert(MAX_BLE_STREAMS >= 1, "MAX_BLE_STREAMS must be at least 1");
static_assert(MAX_BLE_STREAMS <= 9, "MAX_BLE_STREAMS cannot exceed 9 on ESP32");

// ---------------------------------------------------------------------------
// PIN ASSIGNMENTS - ESP32 DEVKIT V1 (ONE HEADER SIDE ONLY)
// ---------------------------------------------------------------------------
// This layout is intended for the common 30-pin DOIT-style ESP32 DevKit V1.
// Verify the printed GPIO labels on your exact board before wiring.
// The RC522 module pin labelled SDA is used as SPI chip-select (SS).
// SPI is explicitly remapped so every signal is on the same header side.
static const uint8_t RFID_SS_PIN   = 21;
static const uint8_t RFID_RST_PIN  = 22;
static const uint8_t RFID_SCK_PIN  = 18;
static const uint8_t RFID_MISO_PIN = 19;
static const uint8_t RFID_MOSI_PIN = 23;

// PZEM-004T v3.0 UART on ESP32 Serial2.
// This assignment uses GPIO13 as ESP32 RX and GPIO12 as ESP32 TX.
// Cross the UART wires: PZEM TX -> GPIO13; PZEM RX <- GPIO12.
// GPIO12 is a boot-strapping pin, so do NOT connect the PZEM's TX output to it.
static const int8_t PZEM_RX_PIN = 13;
static const int8_t PZEM_TX_PIN = 14;

// ---------------------------------------------------------------------------
// REAL METER / LOAD DETECTION PARAMETERS
// ---------------------------------------------------------------------------
static const float NOISE_GATE_W = 4.0f;       // load present only above this power
static const float MIN_SESSION_WH = 0.01f;
static const uint32_t RFID_WAIT_MS = 5000;
static const uint32_t COOLDOWN_MS = 5000;
static const uint32_t SAMPLE_INTERVAL_MS = 1000;

// ---------------------------------------------------------------------------
// BLE GATT IDs
// The Android app should scan for this service and subscribe to the notify
// characteristic. Each notification carries the real PZEM snapshot plus
// outlet/RFID identity. The legacy "watts" key remains for app compatibility.
// ---------------------------------------------------------------------------
static const char *BLE_DEVICE_NAME = "Kilowhat_OUTLET_NODE_01";
static const char *BLE_SERVICE_UUID = "6e400001-b5a3-f393-e0a9-e50e24dcca9e";
static const char *BLE_TELEMETRY_UUID = "6e400003-b5a3-f393-e0a9-e50e24dcca9e";

// ---------------------------------------------------------------------------
// HARDWARE OBJECTS
// ---------------------------------------------------------------------------
MFRC522 rfid(RFID_SS_PIN, RFID_RST_PIN);
PZEM004Tv30 pzem(Serial2, PZEM_RX_PIN, PZEM_TX_PIN);

BLEServer *bleServer = nullptr;
BLECharacteristic *telemetryCharacteristic = nullptr;

// bleConnected is true while at least one phone is connected.
// bleClientCount is the number of accepted (streaming) phones.
// bleClientIds holds the connection IDs of the accepted phones.
volatile bool bleConnected = false;
volatile uint8_t bleClientCount = 0;
static const uint16_t BLE_SLOT_FREE = 0xFFFF;
volatile uint16_t bleClientIds[MAX_BLE_STREAMS];

// ---------------------------------------------------------------------------
// AUTOMATIC LOAD STATE AND RFID IDENTIFICATION
// ---------------------------------------------------------------------------
bool plugged = false;              // inferred from real PZEM active power
bool rfidPending = false;
bool rfidResolved = false;
String activeRfid = NO_APPLIANCE;
uint32_t rfidDeadlineMs = 0;
int lastRfidCountdownShown = -1;
float pendingSessionStartWh = 0.0f;
String pendingSessionStartTimestamp;

// ---------------------------------------------------------------------------
// REAL PZEM ENERGY / SESSION STATE
// ---------------------------------------------------------------------------
float totalEnergyWh = 0.0f;          // PZEM cumulative kWh converted to Wh
float lastWatts = 0.0f;
float lastVoltage = 0.0f;
float lastCurrent = 0.0f;
float lastFrequency = 0.0f;
float lastPowerFactor = 0.0f;
bool meterReadingValid = false;
uint32_t lastValidMeterMs = 0;

bool sessionOpen = false;
String sessionRfid;
float sessionStartWh = 0.0f;
String sessionStartTimestamp;
String sessionEndTimestamp;
float sessionEndWh = 0.0f;
bool cooldownActive = false;
uint32_t cooldownStartedMs = 0;

uint32_t lastSampleMs = 0;
uint32_t lastWifiRetryMs = 0;
bool ntpConfigured = false;

// ---------------------------------------------------------------------------
// SMALL HELPERS
// ---------------------------------------------------------------------------
String jsonEscape(const String &input) {
  String out;
  out.reserve(input.length() + 8);
  for (size_t i = 0; i < input.length(); ++i) {
    char c = input[i];
    if (c == '"' || c == '\\') out += '\\';
    if (c == '\n') out += "\\n";
    else if (c == '\r') out += "\\r";
    else out += c;
  }
  return out;
}

String isoNow() {
  time_t epoch = time(nullptr);
  // Do not fabricate a date if NTP has not synchronized yet.
  if (epoch < 1700000000) return "";

  struct tm timeInfo;
  localtime_r(&epoch, &timeInfo);
  char buffer[32];
  // Philippines time: UTC+08:00, no daylight-saving time.
  strftime(buffer, sizeof(buffer), "%Y-%m-%dT%H:%M:%S+08:00", &timeInfo);
  return String(buffer);
}

String currentTelemetryId() {
  if (plugged && rfidResolved) return activeRfid;
  return String(NO_APPLIANCE);
}

// ---------------------------------------------------------------------------
// BLE CLIENT SLOT HELPERS
// ---------------------------------------------------------------------------
void resetBleClientSlots() {
  for (uint8_t i = 0; i < MAX_BLE_STREAMS; ++i) bleClientIds[i] = BLE_SLOT_FREE;
  bleClientCount = 0;
  bleConnected = false;
}

// Returns true if the connection was stored in a free slot.
bool addBleClient(uint16_t connId) {
  for (uint8_t i = 0; i < MAX_BLE_STREAMS; ++i) {
    if (bleClientIds[i] == BLE_SLOT_FREE) {
      bleClientIds[i] = connId;
      bleClientCount++;
      bleConnected = true;
      return true;
    }
  }
  return false;
}

// Returns true if the connection was one of the accepted clients.
bool removeBleClient(uint16_t connId) {
  for (uint8_t i = 0; i < MAX_BLE_STREAMS; ++i) {
    if (bleClientIds[i] == connId) {
      bleClientIds[i] = BLE_SLOT_FREE;
      if (bleClientCount > 0) bleClientCount--;
      bleConnected = (bleClientCount > 0);
      return true;
    }
  }
  return false;
}

// ---------------------------------------------------------------------------
// BLE SERVER CALLBACKS
// ---------------------------------------------------------------------------
class KilowhatServerCallbacks : public BLEServerCallbacks {
  void onConnect(BLEServer *server, esp_ble_gatts_cb_param_t *param) override {
    uint16_t connId = param->connect.conn_id;

    if (!addBleClient(connId)) {
      // Limit reached: refuse the extra phone. It stays out of the slot list,
      // so its later onDisconnect does not change the client count.
      Serial.printf("[HW ][%d BLE] stream limit reached (%u/%u); rejecting extra client\n",
                    bleConnected ? 1 : 0, bleClientCount, (unsigned)MAX_BLE_STREAMS);
      server->disconnect(connId);
      return;
    }

    Serial.printf("[HW ][1 BLE] phone connected to %s (%u/%u streams)\n",
                  OUTLET_ID, bleClientCount, (unsigned)MAX_BLE_STREAMS);

    // Keep advertising until the configured limit is reached.
    if (bleClientCount < MAX_BLE_STREAMS) {
      BLEDevice::startAdvertising();
    } else {
      Serial.println("[BLE ] stream limit reached; advertising paused");
    }
  }

  void onDisconnect(BLEServer *server, esp_ble_gatts_cb_param_t *param) override {
    uint16_t connId = param->disconnect.conn_id;

    if (removeBleClient(connId)) {
      Serial.printf("[HW ][%d BLE] phone disconnected (%u/%u streams)\n",
                    bleConnected ? 1 : 0, bleClientCount, (unsigned)MAX_BLE_STREAMS);
      BLEDevice::startAdvertising(); // a slot is free again
    }
    // A rejected client disconnecting needs no further action.
  }
};

void startBleServer() {
  resetBleClientSlots();

  BLEDevice::init(BLE_DEVICE_NAME);
  BLEDevice::setMTU(247);

  bleServer = BLEDevice::createServer();
  bleServer->setCallbacks(new KilowhatServerCallbacks());

  BLEService *service = bleServer->createService(BLE_SERVICE_UUID);
  telemetryCharacteristic = service->createCharacteristic(
    BLE_TELEMETRY_UUID,
    BLECharacteristic::PROPERTY_READ | BLECharacteristic::PROPERTY_NOTIFY
  );
  telemetryCharacteristic->addDescriptor(new BLE2902());
  telemetryCharacteristic->setValue("{}");
  service->start();

  BLEAdvertising *advertising = BLEDevice::getAdvertising();
  advertising->addServiceUUID(BLE_SERVICE_UUID);
  advertising->setScanResponse(true);
  BLEDevice::startAdvertising();

  Serial.printf("[BLE ] advertising as %s (max %u simultaneous streams)\n",
                BLE_DEVICE_NAME, (unsigned)MAX_BLE_STREAMS);
  Serial.printf("[BLE ] service UUID: %s\n", BLE_SERVICE_UUID);
  Serial.printf("[BLE ] telemetry UUID: %s\n", BLE_TELEMETRY_UUID);
}

String makeTelemetryJson() {
  String id = jsonEscape(currentTelemetryId());
  String json = "{\"outlet_id\":\"" + String(OUTLET_ID) +
                "\",\"active_appliance_rfid\":\"" + id +
                "\",\"voltage\":" + String(lastVoltage, 1) +
                ",\"current\":" + String(lastCurrent, 3) +
                ",\"power\":" + String(lastWatts, 1) +
                ",\"watts\":" + String(lastWatts, 1) +
                ",\"energy\":" + String(totalEnergyWh, 3) +
                ",\"frequency\":" + String(lastFrequency, 1) +
                ",\"power_factor\":" + String(lastPowerFactor, 2) +
                ",\"meter_ok\":" + String(meterReadingValid ? "true" : "false") +
                ",\"meter_age_ms\":" + String(lastValidMeterMs > 0 ? (uint32_t)(millis() - lastValidMeterMs) : 0) + "}";
  return json;
}

void notifyBleTelemetry() {
  if (telemetryCharacteristic == nullptr) return;
  String json = makeTelemetryJson();
  telemetryCharacteristic->setValue(json.c_str()); // keep latest value readable even while disconnected
  // notify() sends to every connected client that subscribed.
  if (bleConnected) telemetryCharacteristic->notify();
}

// ---------------------------------------------------------------------------
// WI-FI SESSION POST
// The POST is sent on a separate FreeRTOS task so a slow backend does not
// freeze button handling, RFID polling, or BLE notifications.
// ---------------------------------------------------------------------------
struct PostJob {
  String payload;
};

void printPayload(const String &payload) {
  Serial.println("[WIFI] session payload:");
  Serial.println(payload);
}

void sessionPostTask(void *parameter) {
  PostJob *job = static_cast<PostJob *>(parameter);
  String payload = job->payload;
  delete job;

  if (WiFi.status() != WL_CONNECTED) {
    Serial.println("[WIFI] backend not contacted: Wi-Fi is disconnected");
    printPayload(payload);
    vTaskDelete(nullptr);
    return;
  }

  WiFiClient client;
  HTTPClient http;
  http.setTimeout(5000);

  Serial.printf("[WIFI] pushing session summary -> %s\n", BACKEND_URL);
  if (!http.begin(client, BACKEND_URL)) {
    Serial.println("[WIFI] could not initialize HTTP connection");
    printPayload(payload);
    vTaskDelete(nullptr);
    return;
  }

  http.addHeader("Content-Type", "application/json");
  int responseCode = http.POST((uint8_t *)payload.c_str(), payload.length());

  if (responseCode >= 200 && responseCode < 300) {
    Serial.printf("[WIFI] backend accepted session (HTTP %d)\n", responseCode);
  } else {
    Serial.printf("[WIFI] backend replied / connection failed (code %d)\n", responseCode);
    if (responseCode > 0) {
      Serial.println("[WIFI] response body: " + http.getString());
    }
    printPayload(payload);
  }

  http.end();
  vTaskDelete(nullptr);
}

void pushSession(const String &rfidId, const String &startTimestamp,
                 const String &endTimestamp, float consumedWh) {
  if (startTimestamp.length() == 0 || endTimestamp.length() == 0) {
    Serial.println("[WIFI] session not posted because the ESP32 clock was not synchronized.");
    Serial.println("[WIFI] Check Wi-Fi/internet and NTP, then test again.");
    return;
  }

  String payload = "{\"outlet_id\":\"" + String(OUTLET_ID) +
                   "\",\"appliance_rfid\":\"" + jsonEscape(rfidId) +
                   "\",\"start_timestamp\":\"" + startTimestamp +
                   "\",\"end_timestamp\":\"" + endTimestamp +
                   "\",\"total_wh_consumed\":" + String(consumedWh, 4) + "}";

  PostJob *job = new (std::nothrow) PostJob{payload};
  if (job == nullptr) {
    Serial.println("[WIFI] could not allocate a POST job; payload follows");
    printPayload(payload);
    return;
  }

  BaseType_t result = xTaskCreatePinnedToCore(
    sessionPostTask,
    "sessionPOST",
    8192,
    job,
    1,
    nullptr,
    0
  );

  if (result != pdPASS) {
    Serial.println("[WIFI] could not start POST task; payload follows");
    printPayload(payload);
    delete job;
  }
}

// ---------------------------------------------------------------------------
// SESSION STATE MACHINE
// ---------------------------------------------------------------------------
void beginCooldown(uint32_t now) {
  if (!sessionOpen || cooldownActive) return;
  cooldownActive = true;
  cooldownStartedMs = now;
  sessionEndTimestamp = isoNow();
  sessionEndWh = totalEnergyWh;
  Serial.printf("[HW ][%d BLE] power fell to/below the load threshold, starting %lu-second cooldown\n",
                bleConnected ? 1 : 0, (unsigned long)(COOLDOWN_MS / 1000));
}

void clearSessionState() {
  sessionOpen = false;
  sessionRfid = "";
  sessionStartWh = 0.0f;
  sessionStartTimestamp = "";
  sessionEndTimestamp = "";
  sessionEndWh = 0.0f;
  cooldownActive = false;
  cooldownStartedMs = 0;
}

void finalizeSession() {
  if (!sessionOpen) return;

  float endingWh = cooldownActive ? sessionEndWh : totalEnergyWh;
  float deltaWh = endingWh - sessionStartWh;
  if (deltaWh < 0.0f) deltaWh = 0.0f;

  Serial.printf("[HW ][%d BLE] session closed (%s) | start %.4f Wh -> end %.4f Wh | delta %.4f Wh\n",
                bleConnected ? 1 : 0, sessionRfid.c_str(),
                sessionStartWh, endingWh, deltaWh);

  if (deltaWh < MIN_SESSION_WH) {
    Serial.printf("[HW ][%d BLE] delta below %.2f Wh, session discarded (not sent)\n",
                  bleConnected ? 1 : 0, MIN_SESSION_WH);
  } else {
    pushSession(sessionRfid, sessionStartTimestamp, sessionEndTimestamp, deltaWh);
  }

  clearSessionState();
}

void startSession(const String &tag) {
  sessionOpen = true;
  sessionRfid = tag;
  // Lock the energy/time at the first >4 W detection, not after the RFID wait.
  sessionStartWh = pendingSessionStartWh;
  sessionStartTimestamp = pendingSessionStartTimestamp.length()
                           ? pendingSessionStartTimestamp
                           : isoNow();
  sessionEndTimestamp = "";
  sessionEndWh = 0.0f;
  cooldownActive = false;
  cooldownStartedMs = 0;

  Serial.printf("[HW ][%d BLE] measured load (> %.1f W) with id %s, session started | start %.4f Wh\n",
                bleConnected ? 1 : 0, NOISE_GATE_W,
                sessionRfid.c_str(), sessionStartWh);
  if (sessionStartTimestamp.length() == 0) {
    Serial.println("[HW ] warning: clock is not synchronized; this session cannot be POSTed yet.");
  }
}

// Called only once a real card is read or the 5-second wait expires.
void resolveRfid(const String &tag, bool wasTimeout) {
  if (!plugged || !rfidPending) return;

  if (sessionOpen && cooldownActive) {
    if (tag == sessionRfid) {
      cooldownActive = false;
      sessionEndTimestamp = "";
      sessionEndWh = 0.0f;
      Serial.printf("[HW ][%d BLE] same appliance (%s) plugged back in, session continues\n",
                    bleConnected ? 1 : 0, tag.c_str());
    } else {
      Serial.printf("[HW ][%d BLE] different appliance (%s) detected during cooldown; closing previous session (%s) now\n",
                    bleConnected ? 1 : 0, tag.c_str(), sessionRfid.c_str());
      finalizeSession();
    }
  }

  activeRfid = tag;
  rfidPending = false;
  rfidResolved = true;
  rfid.PCD_AntennaOff(); // stop RF polling after identification / timeout

  if (wasTimeout) {
    Serial.printf("[HW ][%d BLE] no RFID tag found in 5 seconds; assigning %s\n",
                  bleConnected ? 1 : 0, UNKNOWN_ID);
  } else {
    Serial.printf("[HW ][%d BLE] RFID scanned: %s\n", bleConnected ? 1 : 0, tag.c_str());
  }
}

// ---------------------------------------------------------------------------
// AUTOMATIC LOAD DETECTION FROM REAL PZEM ACTIVE POWER
// ---------------------------------------------------------------------------
void startLoadDetection(uint32_t now) {
  if (plugged) return;

  plugged = true;
  rfidPending = true;
  rfidResolved = false;
  activeRfid = NO_APPLIANCE;

  // Save the first valid meter energy/time point for this load.
  pendingSessionStartWh = totalEnergyWh;
  pendingSessionStartTimestamp = isoNow();
  rfidDeadlineMs = now + RFID_WAIT_MS;
  rfid.PCD_AntennaOn();
  lastRfidCountdownShown = -1;

  Serial.printf("[HW ] PZEM detected active load (%.1f W); RFID window opened for 5 seconds\n",
                lastWatts);
  Serial.println("[HW ] Present the appliance tag now; no tag means unknown_id.");
}

void removeDetectedLoad(const char *reason) {
  if (!plugged) return;

  bool wasWaitingForTag = rfidPending;
  plugged = false;
  rfidPending = false;
  rfidResolved = false;
  activeRfid = NO_APPLIANCE;

  Serial.printf("[HW ][%d BLE] %s\n", bleConnected ? 1 : 0, reason);
  if (wasWaitingForTag) {
    rfid.PCD_AntennaOff();
    Serial.println("[HW ] RFID wait stopped because measured power fell below the load threshold.");
  }

  if (sessionOpen && !cooldownActive) {
    beginCooldown(millis());
  }
}

void handleRfidReader(uint32_t now) {
  if (!plugged || !rfidPending) return;

  if (rfid.PICC_IsNewCardPresent() && rfid.PICC_ReadCardSerial()) {
    String tag;
    tag.reserve(rfid.uid.size * 2);
    for (byte i = 0; i < rfid.uid.size; ++i) {
      if (rfid.uid.uidByte[i] < 0x10) tag += "0";
      tag += String(rfid.uid.uidByte[i], HEX);
    }
    tag.toUpperCase();

    rfid.PICC_HaltA();
    rfid.PCD_StopCrypto1();
    resolveRfid(tag, false);
    return;
  }

  if ((int32_t)(now - rfidDeadlineMs) >= 0) {
    resolveRfid(String(UNKNOWN_ID), true);
    return;
  }

  int remaining = (int)((rfidDeadlineMs - now + 999UL) / 1000UL);
  if (remaining != lastRfidCountdownShown) {
    lastRfidCountdownShown = remaining;
    Serial.printf("[HW ][%d BLE] RFID wait: %d second(s) remaining\n",
                  bleConnected ? 1 : 0, remaining);
  }
}

// ---------------------------------------------------------------------------
// REAL PZEM-004T POLLING
// One full six-field meter snapshot is requested every SAMPLE_INTERVAL_MS.
// PZEM004Tv30::energy() returns kWh; this project exposes energy in Wh.
// A failed/NaN read is NOT treated as 0 W, because that could falsely unplug
// a load and close a session. The last good values are retained and BLE marks
// the current meter status as invalid.
// ---------------------------------------------------------------------------
void pollPzemAndProcess(uint32_t now) {
  float voltage = pzem.voltage();
  float current = pzem.current();
  float power = pzem.power();
  float energyKWh = pzem.energy();
  float frequency = pzem.frequency();
  float powerFactor = pzem.pf();

  bool valid = isfinite(voltage) && isfinite(current) && isfinite(power) &&
               isfinite(energyKWh) && isfinite(frequency) && isfinite(powerFactor) &&
               energyKWh >= 0.0f && power >= 0.0f;

  if (!valid) {
    meterReadingValid = false;
    Serial.println("[PZEM] Read failed (NaN/invalid value). Keeping last good values; load/session state unchanged.");
    notifyBleTelemetry();
    return;
  }

  meterReadingValid = true;
  lastValidMeterMs = now;
  lastVoltage = voltage;
  lastCurrent = current;
  lastWatts = power;               // publish the actual measured watts
  totalEnergyWh = energyKWh * 1000.0f;
  lastFrequency = frequency;
  lastPowerFactor = powerFactor;

  bool loadPresent = lastWatts > NOISE_GATE_W;

  // Rising edge: power draw indicates a new active load; begin RFID scan.
  if (loadPresent && !plugged) {
    startLoadDetection(now);
  }
  // Falling edge: power draw has dropped to/below the threshold.
  else if (!loadPresent && plugged) {
    removeDetectedLoad("measured power fell to/below load threshold; appliance considered removed");
  }

  bool identifiedLoad = plugged && rfidResolved;

  if (!sessionOpen) {
    if (identifiedLoad && loadPresent) {
      startSession(activeRfid);
    }
  } else if (identifiedLoad && loadPresent) {
    // Normally resolveRfid() has already compared the RFID with the session
    // currently in cooldown. This is a defensive cancellation in case power
    // returns while the same identified load is still active.
    if (cooldownActive) {
      cooldownActive = false;
      sessionEndTimestamp = "";
      sessionEndWh = 0.0f;
      Serial.printf("[HW ][%d BLE] measured power resumed; cooldown cancelled\n", bleConnected ? 1 : 0);
    }
  } else if (!plugged && !cooldownActive) {
    beginCooldown(now);
  }

  // Finalize only after 5 seconds below threshold and no RFID identification
  // window is pending. This leaves time for a quick unplug/replug/tag read.
  if (sessionOpen && cooldownActive && !plugged && !rfidPending &&
      (uint32_t)(now - cooldownStartedMs) >= COOLDOWN_MS) {
    finalizeSession();
  }

  Serial.printf("[HW ][%d BLE] PZEM | rfid=%s | power %.1f W | voltage %.1f V | current %.3f A | energy %.3f Wh | frequency %.1f Hz | PF %.2f\n",
                bleConnected ? 1 : 0, currentTelemetryId().c_str(),
                lastWatts, lastVoltage, lastCurrent, totalEnergyWh,
                lastFrequency, lastPowerFactor);

  notifyBleTelemetry();
}

// ---------------------------------------------------------------------------
// SETUP AND MAIN LOOP
// ---------------------------------------------------------------------------
void connectWiFi() {
  if (String(WIFI_SSID) == "YOUR_WIFI_NAME") {
    Serial.println("[WIFI] Set WIFI_SSID and WIFI_PASSWORD in the sketch first.");
    return;
  }

  WiFi.mode(WIFI_STA);
  WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
  Serial.printf("[WIFI] connecting to %s", WIFI_SSID);

  uint32_t started = millis();
  while (WiFi.status() != WL_CONNECTED && (uint32_t)(millis() - started) < 15000UL) {
    delay(300);
    Serial.print(".");
  }
  Serial.println();

  if (WiFi.status() == WL_CONNECTED) {
    Serial.printf("[WIFI] connected; ESP32 IP: %s\n", WiFi.localIP().toString().c_str());
    // Philippines: UTC+8. NTP is used to create API-compatible timestamps.
    configTime(8 * 3600, 0, "pool.ntp.org", "time.nist.gov");
    ntpConfigured = true;
    Serial.print("[TIME] waiting for NTP time");
    uint32_t timeStarted = millis();
    while (time(nullptr) < 1700000000 && (uint32_t)(millis() - timeStarted) < 10000UL) {
      delay(250);
      Serial.print(".");
    }
    Serial.println();
    if (time(nullptr) >= 1700000000) {
      Serial.println("[TIME] clock synchronized");
    } else {
      Serial.println("[TIME] NTP not synchronized; session timestamps cannot be POSTed yet");
    }
  } else {
    Serial.println("[WIFI] not connected; will retry while the firmware runs");
  }
}

void setup() {
  Serial.begin(115200);
  delay(300);
  Serial.println();
  Serial.println("============================================");
  Serial.println(" Kilowhat ESP32 DevKit V1 - REAL PZEM METER");
  Serial.printf(" Outlet: %s\n", OUTLET_ID);
  Serial.printf(" Max BLE streams: %u\n", (unsigned)MAX_BLE_STREAMS);
  Serial.printf(" PZEM UART: RX=GPIO%d, TX=GPIO%d\n", PZEM_RX_PIN, PZEM_TX_PIN);
  Serial.println("============================================");

  // Explicit custom SPI mapping keeps the RC522 signal wires on the same
  // header side as the previously used RFID configuration.
  SPI.begin(RFID_SCK_PIN, RFID_MISO_PIN, RFID_MOSI_PIN, RFID_SS_PIN);
  rfid.PCD_Init();
  delay(4);
  rfid.PCD_AntennaOff();
  Serial.println("[RFID] MFRC522 initialized; antenna turns on when PZEM detects a load.");

  // The PZEM004Tv30 object uses ESP32 Serial2 on the explicit RX/TX pins.
  // The library initializes the UART at the PZEM's 9600 baud setting.
  Serial.println("[PZEM] PZEM004Tv30 initialized on HardwareSerial2 (9600 baud).");
  Serial.println("[PZEM] Polling voltage/current/power/energy/frequency/PF every 1 second.");

  // Start BLE before potentially blocking Wi-Fi/NTP setup.
  startBleServer();
  connectWiFi();

  lastSampleMs = millis() - SAMPLE_INTERVAL_MS; // first reading immediately
  Serial.printf("[READY] A measured load above %.1f W starts RFID identification.\n", NOISE_GATE_W);
  Serial.println("[READY] RFID wait: 5 seconds; no tag -> unknown_id.");
  Serial.println("[READY] A session closes after 5 seconds below the load threshold.");
}

void loop() {
  uint32_t now = millis();

  // RFID is serviced continuously between the one-second PZEM snapshots.
  handleRfidReader(now);

  // Retry Wi-Fi if it was unavailable at boot or later disconnected.
  if (WiFi.status() == WL_CONNECTED && !ntpConfigured) {
    configTime(8 * 3600, 0, "pool.ntp.org", "time.nist.gov");
    ntpConfigured = true;
    Serial.println("[TIME] NTP sync started after Wi-Fi reconnection");
  }

  if (String(WIFI_SSID) != "YOUR_WIFI_NAME" &&
      WiFi.status() != WL_CONNECTED &&
      (uint32_t)(now - lastWifiRetryMs) >= 10000UL) {
    lastWifiRetryMs = now;
    Serial.println("[WIFI] retrying connection...");
    WiFi.reconnect();
  }

  if ((uint32_t)(now - lastSampleMs) >= SAMPLE_INTERVAL_MS) {
    lastSampleMs = now;
    pollPzemAndProcess(now);
  }

  delay(5);
}
