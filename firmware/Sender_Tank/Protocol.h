#ifndef TANK_PROTOCOL_H
#define TANK_PROTOCOL_H

#include <Arduino.h>

enum TankState : uint8_t {
  TANK_LOW          = 0,
  TANK_MID          = 1,
  TANK_HIGH         = 2,
  TANK_SENSOR_FAULT = 3
};

enum SystemMode : uint8_t {
  MODE_AUTO   = 0,
  MODE_MANUAL = 1
};

// Fault Bitmask (16-bit)
#define FAULT_NONE            0x0000
#define FAULT_SENSOR_CONFLICT 0x0001  // High active while Low inactive
#define FAULT_COMM_LOST       0x0002  // NRF24 link lost
#define FAULT_DRY_RUN         0x0004  // Flowmeter dry-run protection triggered
#define FAULT_INTAKE_EMPTY    0x0008  // Reserved for future capacitive sensor

// Command Flags in TankToPumpPacket
#define PCMD_FLAG_RESET_FAULT 0x01

// 32-byte Extensible Packet: Tank -> Pump
struct __attribute__((packed)) TankToPumpPacket {
  uint8_t  protoVer;          // 1 byte  (2)
  uint8_t  seq;               // 1 byte
  uint8_t  mode;              // 1 byte  (0=AUTO, 1=MANUAL)
  uint8_t  pumpCmd;           // 1 byte  (0=OFF, 1=ON)
  uint8_t  tankState;         // 1 byte  (TankState enum)
  uint8_t  reedFlags;         // 1 byte  (bit0: Low, bit1: High)
  uint16_t tankFaults;        // 2 bytes
  uint16_t flowThresholdX10;  // 2 bytes (L/min * 10)
  uint16_t dryRunDelaySec;    // 2 bytes
  uint16_t dryRunRetryMin;    // 2 bytes
  uint8_t  cmdFlags;          // 1 byte  (bit0: reset faults)
  uint8_t  flowEnabled;       // 1 byte  (1=enabled, 0=disabled)
  uint16_t ultrasonicMm;      // 2 bytes (reserved for ultrasonic)
  uint8_t  reserved[14];      // 14 bytes (total = 32 bytes)
};

// 32-byte Extensible AckPayload: Pump -> Tank
struct __attribute__((packed)) PumpToTankPacket {
  uint8_t  protoVer;          // 1 byte  (2)
  uint8_t  ackSeq;            // 1 byte
  uint8_t  pumpActualState;   // 1 byte  (0=OFF, 1=ON)
  uint8_t  intakePresent;     // 1 byte  (reserved for capacitive sensor)
  uint16_t pumpFaults;        // 2 bytes
  uint16_t flowLpmX10;        // 2 bytes (L/min * 10)
  uint16_t runTimeSec;        // 2 bytes
  uint16_t dryRetryRemSec;    // 2 bytes
  uint8_t  setCtrlFlags;      // 1 byte  (reserved for set-control reed switches)
  uint8_t  reserved[19];      // 19 bytes (total = 32 bytes)
};

#endif
