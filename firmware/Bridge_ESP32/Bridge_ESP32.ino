#include <WiFi.h>
#include <WebServer.h>
#include <Update.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>
#include "Config.h"

BLEServer* pServer = nullptr;
BLECharacteristic* pTxChar = nullptr;
bool deviceConnected = false;

WebServer otaServer(80);
bool otaActive = false;
unsigned long otaStartMs = 0;

String uartLine = "";
unsigned long lastTelemetryMs = 0;
unsigned long cmdFlashUntilMs = 0;
unsigned long lastLedUpdateMs = 0;
bool ledBlinkState = false;

int curState = 1;   // 0=LOW, 1=MID, 2=HIGH, 3=SENSOR_FAULT
int curPump  = 0;   // 0=OFF, 1=ON
int curFault = 0;   // bitmask

const char OTA_HTML[] PROGMEM = R"rawliteral(
<!DOCTYPE html>
<html lang="fa" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>WaterTankCtrl OTA</title>
<style>
body{background:#0b1320;color:#f1f5f9;font-family:sans-serif;text-align:center;padding:30px;}
.card{background:#131f31;border:1px solid #1f314a;border-radius:16px;max-width:380px;margin:auto;padding:24px;}
h2{color:#00d1ff;margin-top:0;}
input[type=file]{width:100%;margin:16px 0;color:#cbd5e1;}
button{background:#00d1ff;color:#04141f;border:none;border-radius:10px;padding:12px 24px;font-size:16px;font-weight:bold;width:100%;cursor:pointer;}
.ver{color:#94a3b8;font-size:13px;margin-top:12px;}
</style>
</head>
<body>
<div class="card">
  <h2>به‌روزرسانی بی‌سیم (OTA)</h2>
  <p>فایل فریم‌ور <b>.bin</b> مربوط به ESP32-C3 را انتخاب کنید:</p>
  <form method="POST" action="/update" enctype="multipart/form-data">
    <input type="file" name="firmware" accept=".bin" required>
    <button type="submit">آپلود و نصب فریم‌ور</button>
  </form>
  <div class="ver">نسخه فعلی: )rawliteral" FW_VERSION R"rawliteral(</div>
</div>
</body>
</html>
)rawliteral";

int parseJsonInt(const String& json, const char* key, int defVal) {
  int idx = json.indexOf(key);
  if (idx < 0) return defVal;
  int colon = json.indexOf(':', idx);
  if (colon < 0) return defVal;
  int endIdx = colon + 1;
  while (endIdx < (int)json.length() && (json[endIdx] == ' ' || json[endIdx] == '"')) endIdx++;
  return json.substring(endIdx).toInt();
}

void setWsColor(uint8_t r, uint8_t g, uint8_t b) {
  neopixelWrite(PIN_WS2812, r, g, b);
}

void setupOtaRoutes() {
  otaServer.on("/", HTTP_GET, []() {
    otaServer.send_P(200, "text/html", OTA_HTML);
  });

  otaServer.on("/update", HTTP_POST,
    []() {
      otaServer.sendHeader("Connection", "close");
      if (Update.hasError()) {
        otaServer.send(500, "text/plain; charset=utf-8", "ERROR: Update Failed!");
      } else {
        otaServer.send(200, "text/plain; charset=utf-8", "OK: Firmware updated! Rebooting...");
        delay(800);
        ESP.restart();
      }
    },
    []() {
      HTTPUpload& upload = otaServer.upload();
      if (upload.status == UPLOAD_FILE_START) {
        setWsColor(WS_BRIGHTNESS, 0, WS_BRIGHTNESS);
        if (!Update.begin(UPDATE_SIZE_UNKNOWN)) {
          Update.printError(Serial);
        }
      } else if (upload.status == UPLOAD_FILE_WRITE) {
        if (Update.write(upload.buf, upload.currentSize) != upload.currentSize) {
          Update.printError(Serial);
        }
      } else if (upload.status == UPLOAD_FILE_END) {
        if (Update.end(true)) {
          setWsColor(0, WS_BRIGHTNESS, 0);
        } else {
          setWsColor(WS_BRIGHTNESS, 0, 0);
        }
      }
    }
  );
}

void startOtaMode() {
  if (otaActive) return;
  WiFi.mode(WIFI_AP);
  WiFi.softAP(OTA_AP_SSID, OTA_AP_PASS);
  otaServer.begin();
  otaActive = true;
  otaStartMs = millis();
  if (deviceConnected && pTxChar != nullptr) {
    String msg = "{\"ota\":1,\"ip\":\"192.168.4.1\"}\n";
    pTxChar->setValue(msg.c_str());
    pTxChar->notify();
  }
}

void stopOtaMode() {
  if (!otaActive) return;
  otaServer.stop();
  WiFi.softAPdisconnect(true);
  WiFi.mode(WIFI_OFF);
  otaActive = false;
  if (deviceConnected && pTxChar != nullptr) {
    String msg = "{\"ota\":0}\n";
    pTxChar->setValue(msg.c_str());
    pTxChar->notify();
  }
}

void updateStatusLed() {
  unsigned long now = millis();

  // OTA mode active -> slow Magenta blink
  if (otaActive) {
    if (now - lastLedUpdateMs >= 350UL) {
      lastLedUpdateMs = now;
      ledBlinkState = !ledBlinkState;
      setWsColor(ledBlinkState ? WS_BRIGHTNESS : 0, 0, ledBlinkState ? WS_BRIGHTNESS : 0);
    }
    return;
  }

  // Purple pulse when forwarding a BLE command
  if (now < cmdFlashUntilMs) {
    setWsColor(WS_BRIGHTNESS, 0, WS_BRIGHTNESS);
    return;
  }

  // No telemetry from Sender_Tank for > 5 seconds
  if (lastTelemetryMs == 0 || (now - lastTelemetryMs > 5000UL)) {
    if (now - lastLedUpdateMs >= 500UL) {
      lastLedUpdateMs = now;
      ledBlinkState = !ledBlinkState;
      setWsColor(ledBlinkState ? WS_BRIGHTNESS : 0, 0, ledBlinkState ? (WS_BRIGHTNESS / 2) : 0);
    }
    return;
  }

  // Faults take priority
  if (curFault != 0) {
    bool isDryRunOnly = (curFault == 4); // FAULT_DRY_RUN = 0x04
    unsigned long interval = isDryRunOnly ? 450UL : 200UL;
    if (now - lastLedUpdateMs >= interval) {
      lastLedUpdateMs = now;
      ledBlinkState = !ledBlinkState;
      if (isDryRunOnly) {
        setWsColor(ledBlinkState ? WS_BRIGHTNESS : 0, ledBlinkState ? (WS_BRIGHTNESS / 3) : 0, 0);
      } else {
        setWsColor(ledBlinkState ? WS_BRIGHTNESS : 0, 0, 0);
      }
    }
    return;
  }

  // Pump ON -> Slow blinking Blue
  if (curPump == 1) {
    if (now - lastLedUpdateMs >= 600UL) {
      lastLedUpdateMs = now;
      ledBlinkState = !ledBlinkState;
      setWsColor(0, 0, ledBlinkState ? WS_BRIGHTNESS : (WS_BRIGHTNESS / 6));
    }
    return;
  }

  if (curState == 2) {
    setWsColor(0, WS_BRIGHTNESS, 0);
  } else if (curState == 1) {
    setWsColor(0, WS_BRIGHTNESS / 2, WS_BRIGHTNESS / 2);
  } else {
    setWsColor(WS_BRIGHTNESS, WS_BRIGHTNESS / 2, 0);
  }
}

class ServerCallbacks : public BLEServerCallbacks {
  void onConnect(BLEServer* s) override {
    deviceConnected = true;
  }
  void onDisconnect(BLEServer* s) override {
    deviceConnected = false;
    s->getAdvertising()->start();
  }
};

class RxCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* pChar) override {
    String rx = pChar->getValue().c_str();
    rx.trim();
    if (rx.length() == 0) return;

    // Intercept OTA toggle command locally on ESP32 (do not forward to Uno)
    if (rx.indexOf("\"cmd\":\"OTA\"") >= 0 || rx.indexOf("\"cmd\": \"OTA\"") >= 0) {
      int val = parseJsonInt(rx, "\"val\"", 0);
      if (val == 1) startOtaMode();
      else stopOtaMode();
      cmdFlashUntilMs = millis() + 200UL;
      return;
    }

    // Forward normal commands to Sender_Tank
    Serial1.println(rx);
    cmdFlashUntilMs = millis() + 200UL;
  }
};

void setup() {
  pinMode(PIN_STATUS_LED, OUTPUT);
  digitalWrite(PIN_STATUS_LED, LOW);

  // Keep Wi-Fi OFF by default to save power and avoid 2.4GHz interference
  WiFi.mode(WIFI_OFF);
  setupOtaRoutes();

  Serial1.begin(UART_BAUD, SERIAL_8N1, PIN_UART_RX, PIN_UART_TX);
  setWsColor(WS_BRIGHTNESS / 2, 0, WS_BRIGHTNESS / 2);

  BLEDevice::init(BLE_DEVICE_NAME);
  pServer = BLEDevice::createServer();
  pServer->setCallbacks(new ServerCallbacks());

  BLEService* pService = pServer->createService(SERVICE_UUID);
  pTxChar = pService->createCharacteristic(
    CHAR_UUID_TX,
    BLECharacteristic::PROPERTY_NOTIFY | BLECharacteristic::PROPERTY_READ
  );
  pTxChar->addDescriptor(new BLE2902());

  BLECharacteristic* pRxChar = pService->createCharacteristic(
    CHAR_UUID_RX,
    BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_WRITE_NR
  );
  pRxChar->setCallbacks(new RxCallbacks());

  pService->start();
  BLEAdvertising* pAdv = BLEDevice::getAdvertising();
  pAdv->addServiceUUID(SERVICE_UUID);
  pAdv->setScanResponse(true);
  BLEDevice::startAdvertising();
}

void loop() {
  if (otaActive) {
    otaServer.handleClient();
    if (millis() - otaStartMs >= OTA_TIMEOUT_MS) {
      stopOtaMode();
    }
  }

  while (Serial1.available()) {
    char c = (char)Serial1.read();
    if (c == '\n') {
      uartLine.trim();
      if (uartLine.startsWith("{")) {
        lastTelemetryMs = millis();
        curState = parseJsonInt(uartLine, "\"st\"", curState);
        curPump  = parseJsonInt(uartLine, "\"pmp\"", curPump);
        curFault = parseJsonInt(uartLine, "\"flt\"", curFault);

        if (deviceConnected && pTxChar != nullptr) {
          String payload = uartLine + "\n";
          pTxChar->setValue(payload.c_str());
          pTxChar->notify();
        }
        digitalWrite(PIN_STATUS_LED, deviceConnected ? HIGH : LOW);
      }
      uartLine = "";
    } else if (c != '\r' && uartLine.length() < 220) {
      uartLine += c;
    }
  }

  updateStatusLed();
}
