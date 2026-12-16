#ifndef TANK_PROTOCOL_H
#define TANK_PROTOCOL_H

#include <Arduino.h>

// Tank Level States
enum TankState : uint8_t {
  TANK_LOW          = 0,
  TANK_MID          = 1,
  TANK_HIGH         = 2,
  TANK_SENSOR_FAULT = 3
};

// Operating Modes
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
  uint8_t  protoVer;          // Protocol version (1)
  uint8_t  seq;               // Rolling sequence number
  uint8_t  mode;              // 0=AUTO, 1=MANUAL
  uint8_t  pumpCmd;           // 0=OFF, 1=ON
  uint8_t  tankState;         // TankState enum
  uint8_t  reedFlags;         // bit0: Low active, bit1: High active
  uint16_t tankFaults;        // FAULT_* bitmask from tank side
  uint16_t flowThresholdX10;  // Dry-run threshold (L/min * 10)
  uint16_t dryRunDelaySec;    // Dry-run detection delay (seconds)
  uint16_t dryRunRetryMin;    // Auto-retry wait time (minutes)
  uint8_t  cmdFlags;          // bit0: reset faults
  uint16_t ultrasonicMm;      // Reserved for future ultrasonic sensor
  uint8_t  reserved[15];      // Reserved for future expansion (total = 32 bytes)
};

// 32-byte Extensible AckPayload: Pump -> Tank
struct __attribute__((packed)) PumpToTankPacket {
  uint8_t  protoVer;          // Protocol version (1)
  uint8_t  ackSeq;            // Echoed seq
  uint8_t  pumpActualState;   // 0=OFF, 1=ON
  uint8_t  intakePresent;     // Reserved for future capacitive sensor
  uint16_t pumpFaults;        // FAULT_* bitmask from pump side
  uint16_t flowLpmX10;        // Live flow rate (L/min * 10)
  uint16_t runTimeSec;        // Current continuous pump runtime (sec)
  uint16_t dryRetryRemSec;    // Remaining seconds until dry-run auto-retry
  uint8_t  setCtrlFlags;      // Reserved for future set-control reed switches
  uint8_t  reserved[19];      // Reserved for future expansion (total = 32 bytes)
};

#endif
