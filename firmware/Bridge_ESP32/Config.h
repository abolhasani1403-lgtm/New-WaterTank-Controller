#ifndef BRIDGE_CONFIG_H
#define BRIDGE_CONFIG_H

#define FW_VERSION "V1.5"

// ESP32-C3 Pinout
#define PIN_UART_RX     4   // From Sender_Tank D3 (TX via divider)
#define PIN_UART_TX     5   // To Sender_Tank D2 (RX)
#define PIN_WS2812      8   // Onboard WS2812 RGB LED
#define PIN_STATUS_LED  12  // Optional secondary LED

#define UART_BAUD       9600

// BLE Nordic UART Service (NUS)
#define BLE_DEVICE_NAME "WaterTankCtrl"
#define SERVICE_UUID    "6E400001-B5A3-F393-E0A9-E50E24DCCA9E"
#define CHAR_UUID_RX    "6E400002-B5A3-F393-E0A9-E50E24DCCA9E"
#define CHAR_UUID_TX    "6E400003-B5A3-F393-E0A9-E50E24DCCA9E"

// On-Demand Web OTA Access Point (auto-off after 10 minutes)
#define OTA_AP_SSID     "WaterTankCtrl-OTA"
#define OTA_AP_PASS     "12345678"
#define OTA_TIMEOUT_MS  600000UL  // 10 minutes

#define WS_BRIGHTNESS   40  // 0..255 gentle brightness

#endif
