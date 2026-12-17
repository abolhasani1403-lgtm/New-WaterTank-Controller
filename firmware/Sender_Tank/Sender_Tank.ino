#include <SPI.h>
#include <RF24.h>
#include <SoftwareSerial.h>
#include <EEPROM.h>
#include "Config.h"
#include "Protocol.h"

RF24 radio(PIN_NRF_CE, PIN_NRF_CSN);
SoftwareSerial espSerial(PIN_UART_RX, PIN_UART_TX);

struct StoredSettings {
  uint16_t magic;
  uint8_t  mode;
  uint8_t  flowEnabled;
  uint16_t flowThresholdX10;
  uint16_t dryRunDelaySec;
  uint16_t dryRunRetryMin;
  uint8_t  reedActiveLow;
};

StoredSettings settings;
TankToPumpPacket txPkt;
PumpToTankPacket rxAck;

bool rawLow = false, rawHigh = false;
bool stableLow = false, stableHigh = false;
unsigned long lastLowChange = 0, lastHighChange = 0;

uint8_t currentTankState = TANK_MID;
uint8_t autoPumpCmd = 0;
uint8_t manualPumpCmd = 0;
uint8_t pendingCmdFlags = 0;
uint16_t tankFaults = FAULT_NONE;

uint8_t txSeq = 0;
uint8_t nrfMissCount = 0;
bool pumpAckValid = false;
unsigned long lastNrfPoll = 0;
unsigned long lastUartReport = 0;
bool stateChanged = true;

char uartBuf[140];
uint8_t uartIdx = 0;

void loadSettings() {
  EEPROM.get(0, settings);
  if (settings.magic != EEPROM_MAGIC) {
    settings.magic = EEPROM_MAGIC;
    settings.mode = DEFAULT_MODE;
    settings.flowEnabled = DEFAULT_FLOW_EN;
    settings.flowThresholdX10 = DEFAULT_FLOW_TH_X10;
    settings.dryRunDelaySec = DEFAULT_DRY_DELAY;
    settings.dryRunRetryMin = DEFAULT_DRY_RETRY;
    settings.reedActiveLow = DEFAULT_REED_ACT_L;
    EEPROM.put(0, settings);
  }
}

void saveSettings() {
  settings.magic = EEPROM_MAGIC;
  EEPROM.put(0, settings);
}

void readReedSwitches() {
  unsigned long now = millis();
  bool actLow = (settings.reedActiveLow != 0);

  bool rL = (digitalRead(PIN_REED_LOW) == (actLow ? LOW : HIGH));
  bool rH = (digitalRead(PIN_REED_HIGH) == (actLow ? LOW : HIGH));

  if (rL != rawLow) {
    rawLow = rL;
    lastLowChange = now;
  }
  if ((now - lastLowChange) >= REED_DEBOUNCE_MS && rL != stableLow) {
    stableLow = rL;
    stateChanged = true;
  }

  if (rH != rawHigh) {
    rawHigh = rH;
    lastHighChange = now;
  }
  if ((now - lastHighChange) >= REED_DEBOUNCE_MS && rH != stableHigh) {
    stableHigh = rH;
    stateChanged = true;
  }
}

void updateControlLogic() {
  uint8_t prevState = currentTankState;
  uint8_t prevCmd = (settings.mode == MODE_AUTO) ? autoPumpCmd : manualPumpCmd;

  if (!stableLow && !stableHigh) {
    currentTankState = TANK_LOW;
    tankFaults &= ~FAULT_SENSOR_CONFLICT;
    autoPumpCmd = 1;
  } else if (stableLow && !stableHigh) {
    currentTankState = TANK_MID;
    tankFaults &= ~FAULT_SENSOR_CONFLICT;
  } else if (stableLow && stableHigh) {
    currentTankState = TANK_HIGH;
    tankFaults &= ~FAULT_SENSOR_CONFLICT;
    autoPumpCmd = 0;
  } else {
    currentTankState = TANK_SENSOR_FAULT;
    tankFaults |= FAULT_SENSOR_CONFLICT;
    autoPumpCmd = 0;
    manualPumpCmd = 0;
  }

  uint8_t newCmd = (settings.mode == MODE_AUTO) ? autoPumpCmd : manualPumpCmd;
  if (tankFaults & FAULT_SENSOR_CONFLICT) newCmd = 0;

  if (currentTankState != prevState || newCmd != prevCmd) {
    stateChanged = true;
  }
}

void sendNrfPoll() {
  memset(&txPkt, 0, sizeof(txPkt));
  txPkt.protoVer = PROTO_VERSION;
  txPkt.seq = ++txSeq;
  txPkt.mode = settings.mode;

  uint8_t activeCmd = (settings.mode == MODE_AUTO) ? autoPumpCmd : manualPumpCmd;
  if (tankFaults & FAULT_SENSOR_CONFLICT) activeCmd = 0;
  txPkt.pumpCmd = activeCmd;

  txPkt.tankState = currentTankState;
  txPkt.reedFlags = (stableLow ? 0x01 : 0x00) | (stableHigh ? 0x02 : 0x00);
  txPkt.tankFaults = tankFaults;
  txPkt.flowEnabled = settings.flowEnabled;
  txPkt.flowThresholdX10 = settings.flowThresholdX10;
  txPkt.dryRunDelaySec = settings.dryRunDelaySec;
  txPkt.dryRunRetryMin = settings.dryRunRetryMin;
  txPkt.cmdFlags = pendingCmdFlags;
  pendingCmdFlags = 0;

  bool ok = radio.write(&txPkt, sizeof(txPkt));
  if (ok) {
    nrfMissCount = 0;
    tankFaults &= ~FAULT_COMM_LOST;
    if (radio.isAckPayloadAvailable()) {
      PumpToTankPacket ack;
      radio.read(&ack, sizeof(ack));
      if (ack.protoVer == PROTO_VERSION) {
        rxAck = ack;
        pumpAckValid = true;
      }
    }
  } else {
    if (nrfMissCount < 255) nrfMissCount++;
    if (nrfMissCount >= NRF_MAX_MISSES) {
      if (!(tankFaults & FAULT_COMM_LOST)) {
        tankFaults |= FAULT_COMM_LOST;
        stateChanged = true;
      }
    }
  }
}

void sendUartTelemetry() {
  uint8_t activeCmd = (settings.mode == MODE_AUTO) ? autoPumpCmd : manualPumpCmd;
  if (tankFaults & FAULT_SENSOR_CONFLICT) activeCmd = 0;

  uint16_t combinedFaults = tankFaults | (pumpAckValid ? rxAck.pumpFaults : 0);
  uint8_t pmp = pumpAckValid ? rxAck.pumpActualState : 0;
  uint16_t flw = pumpAckValid ? rxAck.flowLpmX10 : 0;
  uint16_t rt  = pumpAckValid ? rxAck.runTimeSec : 0;
  uint16_t rtr = pumpAckValid ? rxAck.dryRetryRemSec : 0;

  espSerial.print(F("{\"v\":\""));
  espSerial.print(FW_VERSION);
  espSerial.print(F("\",\"st\":"));    espSerial.print(currentTankState);
  espSerial.print(F(",\"swL\":"));    espSerial.print(stableLow ? 1 : 0);
  espSerial.print(F(",\"swH\":"));    espSerial.print(stableHigh ? 1 : 0);
  espSerial.print(F(",\"md\":"));     espSerial.print(settings.mode);
  espSerial.print(F(",\"cmd\":"));    espSerial.print(activeCmd);
  espSerial.print(F(",\"pmp\":"));    espSerial.print(pmp);
  espSerial.print(F(",\"flw\":"));    espSerial.print(flw);
  espSerial.print(F(",\"flt\":"));    espSerial.print(combinedFaults);
  espSerial.print(F(",\"rt\":"));     espSerial.print(rt);
  espSerial.print(F(",\"rtr\":"));    espSerial.print(rtr);
  espSerial.print(F(",\"fen\":"));    espSerial.print(settings.flowEnabled);
  espSerial.print(F(",\"fth\":"));    espSerial.print(settings.flowThresholdX10);
  espSerial.print(F(",\"fdy\":"));    espSerial.print(settings.dryRunDelaySec);
  espSerial.print(F(",\"frt\":"));    espSerial.print(settings.dryRunRetryMin);
  espSerial.print(F(",\"ral\":"));    espSerial.print(settings.reedActiveLow);
  espSerial.println(F("}"));
}

bool extractJsonInt(const char* json, const char* key, long &outVal) {
  const char* p = strstr(json, key);
  if (!p) return false;
  p += strlen(key);
  while (*p == ' ' || *p == ':' || *p == '"') p++;
  if (*p == '\0') return false;
  outVal = atol(p);
  return true;
}

void processUartCommand(const char* cmd) {
  long val = 0;
  bool changed = false;

  if (strstr(cmd, "\"cmd\":\"MODE\"") || strstr(cmd, "\"cmd\": \"MODE\"")) {
    if (extractJsonInt(cmd, "\"val\"", val)) {
      settings.mode = (val == 1) ? MODE_MANUAL : MODE_AUTO;
      if (settings.mode == MODE_MANUAL) {
        manualPumpCmd = pumpAckValid ? rxAck.pumpActualState : 0;
      }
      saveSettings();
      changed = true;
    }
  } else if (strstr(cmd, "\"cmd\":\"PUMP\"") || strstr(cmd, "\"cmd\": \"PUMP\"")) {
    if (extractJsonInt(cmd, "\"val\"", val)) {
      if (settings.mode == MODE_MANUAL && !(tankFaults & FAULT_SENSOR_CONFLICT)) {
        manualPumpCmd = (val == 1) ? 1 : 0;
        changed = true;
      }
    }
  } else if (strstr(cmd, "\"cmd\":\"RST\"") || strstr(cmd, "\"cmd\": \"RST\"")) {
    pendingCmdFlags |= PCMD_FLAG_RESET_FAULT;
    changed = true;
  } else if (strstr(cmd, "\"cmd\":\"CFG\"") || strstr(cmd, "\"cmd\": \"CFG\"")) {
    if (extractJsonInt(cmd, "\"fen\"", val)) {
      settings.flowEnabled = (val == 0) ? 0 : 1;
    }
    if (extractJsonInt(cmd, "\"fth\"", val) && val >= 0 && val <= 1000) {
      settings.flowThresholdX10 = (uint16_t)val;
    }
    if (extractJsonInt(cmd, "\"fdy\"", val) && val >= 1 && val <= 300) {
      settings.dryRunDelaySec = (uint16_t)val;
    }
    if (extractJsonInt(cmd, "\"frt\"", val) && val >= 1 && val <= 1440) {
      settings.dryRunRetryMin = (uint16_t)val;
    }
    if (extractJsonInt(cmd, "\"ral\"", val)) {
      settings.reedActiveLow = (val == 0) ? 0 : 1;
    }
    saveSettings();
    changed = true;
  }

  if (changed) {
    stateChanged = true;
    sendNrfPoll();
    sendUartTelemetry();
    lastNrfPoll = millis();
    lastUartReport = millis();
  }
}

void pollUart() {
  while (espSerial.available()) {
    char c = (char)espSerial.read();
    if (c == '\n' || c == '\r') {
      if (uartIdx > 0) {
        uartBuf[uartIdx] = '\0';
        processUartCommand(uartBuf);
        uartIdx = 0;
      }
    } else if (uartIdx < sizeof(uartBuf) - 1) {
      uartBuf[uartIdx++] = c;
    }
  }
}

void setup() {
  pinMode(PIN_REED_LOW, INPUT_PULLUP);
  pinMode(PIN_REED_HIGH, INPUT_PULLUP);

  loadSettings();
  memset(&rxAck, 0, sizeof(rxAck));

  espSerial.begin(UART_BAUD);

  if (radio.begin()) {
    radio.setPALevel(RF24_PA_LOW);
    radio.setDataRate(RF24_250KBPS);
    radio.enableAckPayload();
    radio.setRetries(5, 15);
    radio.openWritingPipe(NRF_PIPE_ADDR);
    radio.stopListening();
  }

  bool actLow = (settings.reedActiveLow != 0);
  stableLow = (digitalRead(PIN_REED_LOW) == (actLow ? LOW : HIGH));
  stableHigh = (digitalRead(PIN_REED_HIGH) == (actLow ? LOW : HIGH));
  rawLow = stableLow;
  rawHigh = stableHigh;
  updateControlLogic();
}

void loop() {
  unsigned long now = millis();

  pollUart();
  readReedSwitches();
  updateControlLogic();

  if (stateChanged || (now - lastNrfPoll >= NRF_POLL_MS)) {
    lastNrfPoll = now;
    sendNrfPoll();
  }

  if (stateChanged || (now - lastUartReport >= UART_REPORT_MS)) {
    stateChanged = false;
    lastUartReport = now;
    sendUartTelemetry();
  }
}
