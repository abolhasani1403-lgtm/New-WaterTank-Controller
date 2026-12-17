#ifndef SENDER_CONFIG_H
#define SENDER_CONFIG_H

#define FW_VERSION    "V2.0"
#define PROTO_VERSION 2

// Pinout (Arduino Uno)
#define PIN_REED_LOW    A2
#define PIN_REED_HIGH   A3
#define PIN_NRF_CE      7
#define PIN_NRF_CSN     6
#define PIN_UART_RX     2   // From ESP32 TX (GPIO5)
#define PIN_UART_TX     3   // To ESP32 RX (GPIO4) via 1k/2k divider

#define UART_BAUD       9600

// NRF24L01+ Pipe Address (5 bytes)
const uint8_t NRF_PIPE_ADDR[6] = "WTNK1";

// Timing
#define REED_DEBOUNCE_MS    250UL
#define NRF_POLL_MS         500UL
#define UART_REPORT_MS      1000UL
#define NRF_MAX_MISSES      10    // ~5 seconds without ACK -> Comm Fault

// Default Settings (Saved in EEPROM)
#define EEPROM_MAGIC        0x5755  // Updated for V2.0 (includes flowEnabled)
#define DEFAULT_MODE        0       // 0 = AUTO, 1 = MANUAL
#define DEFAULT_FLOW_EN     1       // 1 = Flowmeter dry-run protection ENABLED, 0 = DISABLED
#define DEFAULT_FLOW_TH_X10 15      // 1.5 L/min
#define DEFAULT_DRY_DELAY   5       // 5 seconds
#define DEFAULT_DRY_RETRY   30      // 30 minutes
#define DEFAULT_REED_ACT_L  1       // 1 = Active LOW (INPUT_PULLUP to GND)

#endif
