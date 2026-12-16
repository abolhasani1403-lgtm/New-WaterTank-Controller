#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>
#include "Config.h"

BLEServer* pServer = nullptr;
BLECharacteristic* pTxChar = nullptr;
bool deviceConnected = false;

String uartLine = "";
unsigned long lastTelemetryMs = 0;
unsigned long cmdFlashUntilMs = 0;
unsigned long lastLedUpdateMs = 0;
bool ledBlinkState = false;

// Parsed status for WS2812 display
int curState = 1;   // 0=LOW, 1=MID, 2=HIGH, 3=SENSOR_FAULT
int curPump  = 0;   // 0=OFF, 1=ON
int curFault = 0;   // bitmask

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

void updateStatusLed() {
  unsigned long now = millis();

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
        // Orange blink
        setWsColor(ledBlinkState ? WS_BRIGHTNESS : 0, ledBlinkState ? (WS_BRIGHTNESS / 3) : 0, 0);
      } else {
        // Fast Red blink
        setWsColor(ledBlinkState ? WS_BRIGHTNESS : 0, 0, 0);
      }
    }
    return;
  }

  // Pump ON -> Slow breathing/blinking Blue
  if (curPump == 1) {
    if (now - lastLedUpdateMs >= 600UL) {
      lastLedUpdateMs = now;
      ledBlinkState = !ledBlinkState;
      setWsColor(0, 0, ledBlinkState ? WS_BRIGHTNESS : (WS_BRIGHTNESS / 6));
    }
    return;
  }

  // Normal idle states
  if (curState == 2) {
    // HIGH -> Solid Green
    setWsColor(0, WS_BRIGHTNESS, 0);
  } else if (curState == 1) {
    // MID -> Solid Cyan
    setWsColor(0, WS_BRIGHTNESS / 2, WS_BRIGHTNESS / 2);
  } else {
    // LOW (pump off / manual) -> Solid Yellow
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
    if (rx.length() > 0) {
      // Temporarily act as transmitter to Sender_Tank
      Serial1.println(rx);
      cmdFlashUntilMs = millis() + 200UL;
    }
  }
};

void setup() {
  pinMode(PIN_STATUS_LED, OUTPUT);
  digitalWrite(PIN_STATUS_LED, LOW);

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
  while (Serial1.available()) {
    char c = (char)Serial1.read();
    if (c == '
') {
      uartLine.trim();
      if (uartLine.startsWith("{")) {
        lastTelemetryMs = millis();
        curState = parseJsonInt(uartLine, ""st"", curState);
        curPump  = parseJsonInt(uartLine, ""pmp"", curPump);
        curFault = parseJsonInt(uartLine, ""flt"", curFault);

        if (deviceConnected && pTxChar != nullptr) {
          String payload = uartLine + "
";
          pTxChar->setValue(payload.c_str());
          pTxChar->notify();
        }
        digitalWrite(PIN_STATUS_LED, deviceConnected ? HIGH : LOW);
      }
      uartLine = "";
    } else if (c != '' && uartLine.length() < 220) {
      uartLine += c;
    }
  }

  updateStatusLed();
}
