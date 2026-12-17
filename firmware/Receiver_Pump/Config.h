#ifndef RECEIVER_CONFIG_H
#define RECEIVER_CONFIG_H

#define FW_VERSION    "V2.0"
#define PROTO_VERSION 2

// Pinout (Arduino Uno)
#define PIN_FLOWMETER   2   // INT0
#define PIN_RELAY       5   // Pump relay output
#define PIN_LED         8   // Status LED
#define PIN_NRF_CE      7
#define PIN_NRF_CSN     6

#define RELAY_ACTIVE_HIGH 1
#define FLOW_PULSES_PER_LITER 450.0f

const uint8_t NRF_PIPE_ADDR[6] = "WTNK1";
#define COMM_TIMEOUT_MS 5000UL

#endif
