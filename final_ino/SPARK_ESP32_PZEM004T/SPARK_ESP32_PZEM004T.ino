/*
  Kilowhat - ESP32 DevKit V1 real PZEM-004T meter + Wireless Web Serial
  ---------------------------------------------------------------------
  - No 5-second RFID wait on load start (starts immediately as unknown_id,
    upgrades to scanned tag UID if a tag is present or tapped while running).
  - Supports stationary tags using PICC_WakeupA() + 100 ms poll throttle.
  - Keeps 5-second cooldown after load drops below 4 W.
  - Live Serial Monitor in browser: http://<ESP32_IP>/
*/

#include <WiFi.h>
#include <WebServer.h>
#include <HTTPClient.h>
#include <WiFiClient.h>
#include <SPI.h>
#include <time.h>
#include <new>
#include <math.h>
#include <stdarg.h>

#include <MFRC522.h>
#include <PZEM004Tv30.h>

#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>

// ---------------------------------------------------------------------------
// WIRELESS WEB SERIAL LOGGER (Zero extra libraries, BLE-safe)
// ---------------------------------------------------------------------------
WebServer logServer(80);
static const size_t LOG_BUF_SIZE = 4096;
char logBuf[LOG_BUF_SIZE];
size_t logHead = 0;
bool logWrapped = false;
portMUX_TYPE logMux = portMUX_INITIALIZER_UNLOCKED;

void appendToLogBuf(const char *str) {
  portENTER_CRITICAL(&logMux);
  while (*str) {
    logBuf[logHead] = *str++;
    logHead = (logHead + 1) % LOG_BUF_SIZE;
    if (logHead == 0) logWrapped = true;
  }
  portEXIT_CRITICAL(&logMux);
}

void logPrintln(const char *msg = "") {
  Serial.println(msg);
  appendToLogBuf(msg);
  appendToLogBuf("\n");
}

void logPrintln(const String &msg) {
  logPrintln(msg.c_str());
}

void logPrintf(const char *fmt, ...) {
  char tmp[256];
  va_list args;
  va_start(args, fmt);
  vsnprintf(tmp, sizeof(tmp), fmt, args);
  va_end(args);
  Serial.print(tmp);
  appendToLogBuf(tmp);
}

String getLogSnapshot() {
  String out;
  out.reserve(LOG_BUF_SIZE);
  portENTER_CRITICAL(&logMux);
  if (logWrapped) {
    for (size_t i = logHead; i < LOG_BUF_SIZE; ++i) out += logBuf[i];
  }
  for (size_t i = 0; i < logHead; ++i) out += logBuf[i];
  portEXIT_CRITICAL(&logMux);
  return out;
}

const char WEB_TERMINAL_HTML[] PROGMEM = R"rawliteral(
<!DOCTYPE html>
<html>
<head>
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Kilowhat Serial Monitor</title>
  <style>
    body { background:#111; color:#0f0; font-family:monospace; margin:0; padding:12px; }
    h3 { margin:0 0 8px 0; color:#fff; }
    #log { white-space:pre-wrap; word-wrap:break-word; font-size:13px; line-height:1.4; }
  </style>
</head>
<body>
  <h3>Kilowhat ESP32 Live Serial</h3>
  <div id="log">Connecting...</div>
  <script>
    async function poll() {
      try {
        const res = await fetch('/logs');
        const txt = await res.text();
        const el = document.getElementById('log');
        const atBottom = (window.innerHeight + window.scrollY) >= (document.body.offsetHeight - 40);
        el.textContent = txt;
        if (atBottom) window.scrollTo(0, document.body.scrollHeight);
      } catch (e) {}
    }
    setInterval(poll, 1000);
    poll();
  </script>
</body>
</html>
)rawliteral";

void startLogServer() {
  logServer.on("/", HTTP_GET, []() {
    logServer.send_P(200, "text/html", WEB_TERMINAL_HTML);
  });
  logServer.on("/logs", HTTP_GET, []() {
    logServer.send(200, "text/plain", getLogSnapshot());
  });
  logServer.begin();
  logPrintf("[WEB ] Live Serial Monitor ready at http://%s/\n", WiFi.localIP().toString().c_str());
}

// ---------------------------------------------------------------------------
// USER CONFIGURATION
// ---------------------------------------------------------------------------
const char *WIFI_SSID     = "HUAWEI-Fhh8";
const char *WIFI_PASSWORD = "DkXgm4eP";

const char *BACKEND_URL = "http://192.168.18.68:8080/api/sessions";

const char *OUTLET_ID = "OUTLET_NODE_01";
const char *UNKNOWN_ID = "unknown_id";
const char *NO_APPLIANCE = "NONE";

#define MAX_BLE_STREAMS 3

static_assert(MAX_BLE_STREAMS >= 1, "MAX_BLE_STREAMS must be at least 1");
static_assert(MAX_BLE_STREAMS <= 9, "MAX_BLE_STREAMS cannot exceed 9 on ESP32");

// ---------------------------------------------------------------------------
// PIN ASSIGNMENTS - ESP32 DEVKIT V1
// ---------------------------------------------------------------------------
static const uint8_t RFID_SS_PIN   = 21;
static const uint8_t RFID_RST_PIN  = 22;
static const uint8_t RFID_SCK_PIN  = 18;
static const uint8_t RFID_MISO_PIN = 19;
static const uint8_t RFID_MOSI_PIN = 23;

static const int8_t PZEM_RX_PIN = 13;
static const int8_t PZEM_TX_PIN = 14;

// ---------------------------------------------------------------------------
// REAL METER / LOAD DETECTION PARAMETERS
// ---------------------------------------------------------------------------
static const float NOISE_GATE_W = 4.0f;
static const float MIN_SESSION_WH = 0.01f;
static const uint32_t COOLDOWN_MS = 5000;
static const uint32_t SAMPLE_INTERVAL_MS = 1000;

// ---------------------------------------------------------------------------
// BLE GATT IDs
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

volatile bool bleConnected = false;
volatile uint8_t bleClientCount = 0;
static const uint16_t BLE_SLOT_FREE = 0xFFFF;
volatile uint16_t bleClientIds[MAX_BLE_STREAMS];

// ---------------------------------------------------------------------------
// AUTOMATIC LOAD STATE AND RFID IDENTIFICATION
// ---------------------------------------------------------------------------
bool plugged = false;
bool rfidScanActive = false;       // true while waiting for a tag read
String activeRfid = NO_APPLIANCE;
uint32_t lastRfidPollMs = 0;

// ---------------------------------------------------------------------------
// REAL PZEM ENERGY / SESSION STATE
// ---------------------------------------------------------------------------
float totalEnergyWh = 0.0f;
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
bool webServerStarted = false;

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
  if (epoch < 1700000000) return "";

  struct tm timeInfo;
  localtime_r(&epoch, &timeInfo);
  char buffer[32];
  strftime(buffer, sizeof(buffer), "%Y-%m-%dT%H:%M:%S+08:00", &timeInfo);
  return String(buffer);
}

String currentTelemetryId() {
  if (plugged) return activeRfid;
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
      logPrintf("[HW ][%d BLE] stream limit reached (%u/%u); rejecting extra client\n",
                bleConnected ? 1 : 0, bleClientCount, (unsigned)MAX_BLE_STREAMS);
      server->disconnect(connId);
      return;
    }

    logPrintf("[HW ][1 BLE] phone connected to %s (%u/%u streams)\n",
              OUTLET_ID, bleClientCount, (unsigned)MAX_BLE_STREAMS);

    if (bleClientCount < MAX_BLE_STREAMS) {
      BLEDevice::startAdvertising();
    } else {
      logPrintln("[BLE ] stream limit reached; advertising paused");
    }
  }

  void onDisconnect(BLEServer *server, esp_ble_gatts_cb_param_t *param) override {
    uint16_t connId = param->disconnect.conn_id;

    if (removeBleClient(connId)) {
      logPrintf("[HW ][%d BLE] phone disconnected (%u/%u streams)\n",
                bleConnected ? 1 : 0, bleClientCount, (unsigned)MAX_BLE_STREAMS);
      BLEDevice::startAdvertising();
    }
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

  logPrintf("[BLE ] advertising as %s (max %u simultaneous streams)\n",
            BLE_DEVICE_NAME, (unsigned)MAX_BLE_STREAMS);
  logPrintf("[BLE ] service UUID: %s\n", BLE_SERVICE_UUID);
  logPrintf("[BLE ] telemetry UUID: %s\n", BLE_TELEMETRY_UUID);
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
  telemetryCharacteristic->setValue(json.c_str());
  if (bleConnected) telemetryCharacteristic->notify();
}

// ---------------------------------------------------------------------------
// WI-FI SESSION POST
// ---------------------------------------------------------------------------
struct PostJob {
  String payload;
};

void printPayload(const String &payload) {
  logPrintln("[WIFI] session payload:");
  logPrintln(payload);
}

void sessionPostTask(void *parameter) {
  PostJob *job = static_cast<PostJob *>(parameter);
  String payload = job->payload;
  delete job;

  if (WiFi.status() != WL_CONNECTED) {
    logPrintln("[WIFI] backend not contacted: Wi-Fi is disconnected");
    printPayload(payload);
    vTaskDelete(nullptr);
    return;
  }

  WiFiClient client;
  HTTPClient http;
  http.setTimeout(5000);

  logPrintf("[WIFI] pushing session summary -> %s\n", BACKEND_URL);
  if (!http.begin(client, BACKEND_URL)) {
    logPrintln("[WIFI] could not initialize HTTP connection");
    printPayload(payload);
    vTaskDelete(nullptr);
    return;
  }

  http.addHeader("Content-Type", "application/json");
  int responseCode = http.POST((uint8_t *)payload.c_str(), payload.length());

  if (responseCode >= 200 && responseCode < 300) {
    logPrintf("[WIFI] backend accepted session (HTTP %d)\n", responseCode);
  } else {
    logPrintf("[WIFI] backend replied / connection failed (code %d)\n", responseCode);
    if (responseCode > 0) {
      logPrintln("[WIFI] response body: " + http.getString());
    }
    printPayload(payload);
  }

  http.end();
  vTaskDelete(nullptr);
}

void pushSession(const String &rfidId, const String &startTimestamp,
                 const String &endTimestamp, float consumedWh) {
  if (startTimestamp.length() == 0 || endTimestamp.length() == 0) {
    logPrintln("[WIFI] session not posted because the ESP32 clock was not synchronized.");
    logPrintln("[WIFI] Check Wi-Fi/internet and NTP, then test again.");
    return;
  }

  String payload = "{\"outlet_id\":\"" + String(OUTLET_ID) +
                   "\",\"appliance_rfid\":\"" + jsonEscape(rfidId) +
                   "\",\"start_timestamp\":\"" + startTimestamp +
                   "\",\"end_timestamp\":\"" + endTimestamp +
                   "\",\"total_wh_consumed\":" + String(consumedWh, 4) + "}";

  PostJob *job = new (std::nothrow) PostJob{payload};
  if (job == nullptr) {
    logPrintln("[WIFI] could not allocate a POST job; payload follows");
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
    logPrintln("[WIFI] could not start POST task; payload follows");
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
  logPrintf("[HW ][%d BLE] power fell to/below the load threshold, starting %lu-second cooldown\n",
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

  logPrintf("[HW ][%d BLE] session closed (%s) | start %.4f Wh -> end %.4f Wh | delta %.4f Wh\n",
            bleConnected ? 1 : 0, sessionRfid.c_str(),
            sessionStartWh, endingWh, deltaWh);

  if (deltaWh < MIN_SESSION_WH) {
    logPrintf("[HW ][%d BLE] delta below %.2f Wh, session discarded (not sent)\n",
              bleConnected ? 1 : 0, MIN_SESSION_WH);
  } else {
    pushSession(sessionRfid, sessionStartTimestamp, sessionEndTimestamp, deltaWh);
  }

  clearSessionState();
}

void startSession(const String &tag) {
  sessionOpen = true;
  sessionRfid = tag;
  sessionStartWh = totalEnergyWh;
  sessionStartTimestamp = isoNow();
  sessionEndTimestamp = "";
  sessionEndWh = 0.0f;
  cooldownActive = false;
  cooldownStartedMs = 0;

  logPrintf("[HW ][%d BLE] measured load (> %.1f W) with id %s, session started | start %.4f Wh\n",
            bleConnected ? 1 : 0, NOISE_GATE_W,
            sessionRfid.c_str(), sessionStartWh);
  if (sessionStartTimestamp.length() == 0) {
    logPrintln("[HW ] warning: clock is not synchronized; this session cannot be POSTed yet.");
  }
}

// ---------------------------------------------------------------------------
// AUTOMATIC LOAD DETECTION (IMMEDIATE START, STATIONARY-TAG SUPPORT)
// ---------------------------------------------------------------------------
void startLoadDetection() {
  if (plugged) return;

  plugged = true;
  rfidScanActive = true;
  rfid.PCD_Init();       // Re-initialize to recover from any noise/brownout lockup
  rfid.PCD_SetAntennaGain(rfid.RxGain_max);
  delay(4);
  rfid.PCD_AntennaOn();
  delay(50);             // Let a stationary tag power up in the RF field
  lastRfidPollMs = 0;    // Allow immediate first poll

  if (sessionOpen && cooldownActive) {
    cooldownActive = false;
    sessionEndTimestamp = "";
    sessionEndWh = 0.0f;
    activeRfid = sessionRfid;
    logPrintf("[HW ][%d BLE] load resumed during cooldown; continuing session (%s)\n",
              bleConnected ? 1 : 0, sessionRfid.c_str());
  } else if (!sessionOpen) {
    activeRfid = UNKNOWN_ID;
    startSession(activeRfid);
  }
}

void removeDetectedLoad(const char *reason) {
  if (!plugged) return;

  plugged = false;
  rfidScanActive = false;
  rfid.PCD_AntennaOff();
  activeRfid = NO_APPLIANCE;

  logPrintf("[HW ][%d BLE] %s\n", bleConnected ? 1 : 0, reason);

  if (sessionOpen && !cooldownActive) {
    beginCooldown(millis());
  }
}

// Wakes up both IDLE and HALT tags so stationary tags sitting near the outlet are detected.
bool isAnyCardPresent() {
  byte bufferATQA[2];
  byte bufferSize = sizeof(bufferATQA);
  rfid.PCD_WriteRegister(rfid.TxModeReg, 0x00);
  rfid.PCD_WriteRegister(rfid.RxModeReg, 0x00);
  rfid.PCD_WriteRegister(rfid.ModWidthReg, 0x26);
  MFRC522::StatusCode result = rfid.PICC_WakeupA(bufferATQA, &bufferSize);
  return (result == MFRC522::STATUS_OK || result == MFRC522::STATUS_COLLISION);
}

void handleRfidReader() {
  if (!plugged || !rfidScanActive) return;

  uint32_t now = millis();
  if ((uint32_t)(now - lastRfidPollMs) < 100) return; // Poll every 100 ms
  lastRfidPollMs = now;

  if (isAnyCardPresent() && rfid.PICC_ReadCardSerial()) {
    String tag;
    tag.reserve(rfid.uid.size * 2);
    for (byte i = 0; i < rfid.uid.size; ++i) {
      if (rfid.uid.uidByte[i] < 0x10) tag += "0";
      tag += String(rfid.uid.uidByte[i], HEX);
    }
    tag.toUpperCase();

    rfid.PICC_HaltA();
    rfid.PCD_StopCrypto1();
    rfid.PCD_AntennaOff();
    rfidScanActive = false;

    if (sessionOpen && sessionRfid == UNKNOWN_ID) {
      // Upgrade the already-running session from unknown_id to the scanned tag.
      sessionRfid = tag;
      activeRfid = tag;
      logPrintf("[HW ][%d BLE] RFID scanned: %s (updated active session)\n",
                bleConnected ? 1 : 0, tag.c_str());
    } else if (sessionOpen && sessionRfid != tag) {
      // Different appliance tapped: close previous session and start a new one.
      logPrintf("[HW ][%d BLE] different appliance (%s) scanned; closing previous session (%s)\n",
                bleConnected ? 1 : 0, tag.c_str(), sessionRfid.c_str());
      sessionEndTimestamp = isoNow();
      sessionEndWh = totalEnergyWh;
      finalizeSession();
      activeRfid = tag;
      startSession(tag);
    } else {
      activeRfid = tag;
      logPrintf("[HW ][%d BLE] RFID confirmed: %s\n", bleConnected ? 1 : 0, tag.c_str());
    }
  }
}

// ---------------------------------------------------------------------------
// REAL PZEM-004T POLLING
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
    logPrintln("[PZEM] Read failed (NaN/invalid value). Keeping last good values; load/session state unchanged.");
    notifyBleTelemetry();
    return;
  }

  meterReadingValid = true;
  lastValidMeterMs = now;
  lastVoltage = voltage;
  lastCurrent = current;
  lastWatts = power;
  totalEnergyWh = energyKWh * 1000.0f;
  lastFrequency = frequency;
  lastPowerFactor = powerFactor;

  bool loadPresent = lastWatts > NOISE_GATE_W;

  if (loadPresent && !plugged) {
    startLoadDetection();
  } else if (!loadPresent && plugged) {
    removeDetectedLoad("measured power fell to/below load threshold; appliance considered removed");
  }

  if (sessionOpen && cooldownActive && !plugged &&
      (uint32_t)(now - cooldownStartedMs) >= COOLDOWN_MS) {
    finalizeSession();
  }

  logPrintf("[HW ][%d BLE] PZEM | rfid=%s | power %.1f W | voltage %.1f V | current %.3f A | energy %.3f Wh | frequency %.1f Hz | PF %.2f\n",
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
    logPrintln("[WIFI] Set WIFI_SSID and WIFI_PASSWORD in the sketch first.");
    return;
  }

  WiFi.mode(WIFI_STA);
  WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
  logPrintf("[WIFI] connecting to %s", WIFI_SSID);

  uint32_t started = millis();
  while (WiFi.status() != WL_CONNECTED && (uint32_t)(millis() - started) < 15000UL) {
    delay(300);
    Serial.print(".");
  }
  Serial.println();

  if (WiFi.status() == WL_CONNECTED) {
    logPrintf("[WIFI] connected; ESP32 IP: %s\n", WiFi.localIP().toString().c_str());
    startLogServer();
    webServerStarted = true;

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
      logPrintln("[TIME] clock synchronized");
    } else {
      logPrintln("[TIME] NTP not synchronized; session timestamps cannot be POSTed yet");
    }
  } else {
    logPrintln("[WIFI] not connected; will retry while the firmware runs");
  }
}

void setup() {
  Serial.begin(115200);
  delay(300);
  logPrintln();
  logPrintln("============================================");
  logPrintln(" Kilowhat ESP32 DevKit V1 - REAL PZEM METER");
  logPrintf(" Outlet: %s\n", OUTLET_ID);
  logPrintf(" Max BLE streams: %u\n", (unsigned)MAX_BLE_STREAMS);
  logPrintf(" PZEM UART: RX=GPIO%d, TX=GPIO%d\n", PZEM_RX_PIN, PZEM_TX_PIN);
  logPrintln("============================================");

  SPI.begin(RFID_SCK_PIN, RFID_MISO_PIN, RFID_MOSI_PIN, RFID_SS_PIN);
  rfid.PCD_Init();
  rfid.PCD_SetAntennaGain(rfid.RxGain_max);
  delay(4);
  rfid.PCD_AntennaOff();
  logPrintln("[RFID] MFRC522 initialized; antenna turns on when PZEM detects a load.");

  logPrintln("[PZEM] PZEM004Tv30 initialized on HardwareSerial2 (9600 baud).");
  logPrintln("[PZEM] Polling voltage/current/power/energy/frequency/PF every 1 second.");

  startBleServer();
  connectWiFi();

  lastSampleMs = millis() - SAMPLE_INTERVAL_MS;
  logPrintf("[READY] A measured load above %.1f W starts a session immediately (no RFID wait).\n", NOISE_GATE_W);
  logPrintln("[READY] Stationary or tapped RFID tags are read automatically.");
  logPrintln("[READY] A session closes after 5 seconds below the load threshold.");
}

void loop() {
  uint32_t now = millis();

  if (webServerStarted) {
    logServer.handleClient();
  }

  handleRfidReader();

  if (WiFi.status() == WL_CONNECTED && !ntpConfigured) {
    if (!webServerStarted) {
      startLogServer();
      webServerStarted = true;
    }
    configTime(8 * 3600, 0, "pool.ntp.org", "time.nist.gov");
    ntpConfigured = true;
    logPrintln("[TIME] NTP sync started after Wi-Fi reconnection");
  }

  if (String(WIFI_SSID) != "YOUR_WIFI_NAME" &&
      WiFi.status() != WL_CONNECTED &&
      (uint32_t)(now - lastWifiRetryMs) >= 10000UL) {
    lastWifiRetryMs = now;
    logPrintln("[WIFI] retrying connection...");
    WiFi.reconnect();
  }

  if ((uint32_t)(now - lastSampleMs) >= SAMPLE_INTERVAL_MS) {
    lastSampleMs = now;
    pollPzemAndProcess(now);
  }

  delay(5);
}
