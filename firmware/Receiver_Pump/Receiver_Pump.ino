#include <SPI.h>
#include <RF24.h>
#include "Config.h"
#include "Protocol.h"

RF24 radio(PIN_NRF_CE, PIN_NRF_CSN);

volatile uint32_t flowPulseCount = 0;

TankToPumpPacket rxPkt;
PumpToTankPacket ackPkt;

bool hasComm = false;
unsigned long lastRxMs = 0;
unsigned long lastSecTick = 0;

uint8_t  pumpState = 0;
uint16_t pumpFaults = FAULT_COMM_LOST;
uint16_t flowLpmX10 = 0;
uint16_t runTimeSec = 0;
uint16_t lowFlowSec = 0;
uint16_t dryRetryRemSec = 0;

// Active dry-run settings (updated from Sender_Tank)
uint16_t flowThresholdX10 = 15;
uint16_t dryRunDelaySec   = 5;
uint16_t dryRunRetryMin   = 30;

void flowISR() {
  flowPulseCount++;
}

void setRelay(bool on) {
  pumpState = on ? 1 : 0;
  if (!on) {
    runTimeSec = 0;
    lowFlowSec = 0;
  }
  #if RELAY_ACTIVE_HIGH
    digitalWrite(PIN_RELAY, on ? HIGH : LOW);
  #else
    digitalWrite(PIN_RELAY, on ? LOW : HIGH);
  #endif
}

void prepareAckPayload(uint8_t seqEcho) {
  memset(&ackPkt, 0, sizeof(ackPkt));
  ackPkt.protoVer = PROTO_VERSION;
  ackPkt.ackSeq = seqEcho;
  ackPkt.pumpActualState = pumpState;
  ackPkt.pumpFaults = pumpFaults;
  ackPkt.flowLpmX10 = flowLpmX10;
  ackPkt.runTimeSec = runTimeSec;
  ackPkt.dryRetryRemSec = dryRetryRemSec;
  radio.writeAckPayload(1, &ackPkt, sizeof(ackPkt));
}

void setup() {
  pinMode(PIN_RELAY, OUTPUT);
  setRelay(false);

  pinMode(PIN_LED, OUTPUT);
  digitalWrite(PIN_LED, LOW);

  pinMode(PIN_FLOWMETER, INPUT_PULLUP);
  attachInterrupt(digitalPinToInterrupt(PIN_FLOWMETER), flowISR, RISING);

  memset(&rxPkt, 0, sizeof(rxPkt));

  if (radio.begin()) {
    radio.setPALevel(RF24_PA_LOW);
    radio.setDataRate(RF24_250KBPS);
    radio.enableAckPayload();
    radio.openReadingPipe(1, NRF_PIPE_ADDR);
    radio.startListening();
    prepareAckPayload(0);
  }
}

void loop() {
  unsigned long now = millis();

  // 1. Check incoming NRF24 packet
  if (radio.available()) {
    TankToPumpPacket incoming;
    radio.read(&incoming, sizeof(incoming));
    if (incoming.protoVer == PROTO_VERSION) {
      rxPkt = incoming;
      hasComm = true;
      lastRxMs = now;
      pumpFaults &= ~FAULT_COMM_LOST;

      if (rxPkt.flowThresholdX10 > 0) flowThresholdX10 = rxPkt.flowThresholdX10;
      if (rxPkt.dryRunDelaySec > 0)   dryRunDelaySec   = rxPkt.dryRunDelaySec;
      if (rxPkt.dryRunRetryMin > 0)   dryRunRetryMin   = rxPkt.dryRunRetryMin;

      // Manual fault reset
      if ((rxPkt.cmdFlags & PCMD_FLAG_RESET_FAULT) || (rxPkt.pumpCmd == 0 && rxPkt.mode == MODE_MANUAL)) {
        pumpFaults &= ~FAULT_DRY_RUN;
        dryRetryRemSec = 0;
        lowFlowSec = 0;
      }

      // Immediate relay decision if not locked by faults
      bool blocked = (pumpFaults != FAULT_NONE) || (rxPkt.tankFaults != FAULT_NONE);
      if (blocked || rxPkt.pumpCmd == 0) {
        if (pumpState != 0) setRelay(false);
      } else if (rxPkt.pumpCmd == 1) {
        if (pumpState == 0) setRelay(true);
      }

      prepareAckPayload(rxPkt.seq);
    }
  }

  // 2. Comm Watchdog
  if (hasComm && (now - lastRxMs >= COMM_TIMEOUT_MS)) {
    hasComm = false;
    pumpFaults |= FAULT_COMM_LOST;
    setRelay(false);
    prepareAckPayload(0);
  }

  // 3. 1-second tick for flow calculation & dry-run protection
  if (now - lastSecTick >= 1000UL) {
    lastSecTick += 1000UL;

    noInterrupts();
    uint32_t pulses = flowPulseCount;
    flowPulseCount = 0;
    interrupts();

    // L/min * 10 = (pulses / pulsesPerLiter) * 60 * 10
    float lpm = ((float)pulses / FLOW_PULSES_PER_LITER) * 60.0f;
    flowLpmX10 = (uint16_t)(lpm * 10.0f + 0.5f);

    if (pumpState == 1) {
      runTimeSec++;
      if (flowLpmX10 < flowThresholdX10) {
        lowFlowSec++;
        if (lowFlowSec >= dryRunDelaySec) {
          // Dry-run fault triggered!
          pumpFaults |= FAULT_DRY_RUN;
          dryRetryRemSec = dryRunRetryMin * 60;
          setRelay(false);
        }
      } else {
        lowFlowSec = 0;
      }
    } else if (pumpFaults & FAULT_DRY_RUN) {
      if (dryRetryRemSec > 0) {
        dryRetryRemSec--;
      }
      if (dryRetryRemSec == 0) {
        // Retry window elapsed -> clear dry-run fault and re-test if commanded ON
        pumpFaults &= ~FAULT_DRY_RUN;
        lowFlowSec = 0;
        if (hasComm && rxPkt.pumpCmd == 1 && rxPkt.tankFaults == FAULT_NONE) {
          setRelay(true);
        }
      }
    }

    // Update AckPayload with latest flow & runtime
    prepareAckPayload(rxPkt.seq);

    // Status LED heartbeat
    if (pumpFaults != FAULT_NONE) {
      digitalWrite(PIN_LED, !digitalRead(PIN_LED));
    } else {
      digitalWrite(PIN_LED, pumpState ? HIGH : LOW);
    }
  }
}
