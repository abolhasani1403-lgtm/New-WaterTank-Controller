#ifndef RECEIVER_CONFIG_H
#define RECEIVER_CONFIG_H

#define FW_VERSION "V1.2"
#define PROTO_VERSION 1

// Pinout (Arduino Uno)
#define PIN_FLOWMETER   2   // INT0
#define PIN_RELAY       5   // Pump relay output
#define PIN_LED         8   // Status LED
#define PIN_NRF_CE      7
#define PIN_NRF_CSN     6

// Relay polarity (1 = HIGH turns pump ON, 0 = LOW turns pump ON)
#define RELAY_ACTIVE_HIGH 1

// Flowmeter Calibration (YF-S201 ~ 450 pulses per liter)
#define FLOW_PULSES_PER_LITER 450.0f

// NRF24L01+ Pipe Address (must match Sender_Tank)
const uint8_t NRF_PIPE_ADDR[6] = "WTNK1";

// Comm Watchdog
#define COMM_TIMEOUT_MS 5000UL

#endif
