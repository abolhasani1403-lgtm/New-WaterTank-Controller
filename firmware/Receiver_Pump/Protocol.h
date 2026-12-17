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

#define FAULT_NONE            0x0000
#define FAULT_SENSOR_CONFLICT 0x0001
#define FAULT_COMM_LOST       0x0002
#define FAULT_DRY_RUN         0x0004
#define FAULT_INTAKE_EMPTY    0x0008

#define PCMD_FLAG_RESET_FAULT 0x01

struct __attribute__((packed)) TankToPumpPacket {
  uint8_t  protoVer;
  uint8_t  seq;
  uint8_t  mode;
  uint8_t  pumpCmd;
  uint8_t  tankState;
  uint8_t  reedFlags;
  uint16_t tankFaults;
  uint16_t flowThresholdX10;
  uint16_t dryRunDelaySec;
  uint16_t dryRunRetryMin;
  uint8_t  cmdFlags;
  uint8_t  flowEnabled;
  uint16_t ultrasonicMm;
  uint8_t  reserved[14];
};

struct __attribute__((packed)) PumpToTankPacket {
  uint8_t  protoVer;
  uint8_t  ackSeq;
  uint8_t  pumpActualState;
  uint8_t  intakePresent;
  uint16_t pumpFaults;
  uint16_t flowLpmX10;
  uint16_t runTimeSec;
  uint16_t dryRetryRemSec;
  uint8_t  setCtrlFlags;
  uint8_t  reserved[19];
};

#endif
