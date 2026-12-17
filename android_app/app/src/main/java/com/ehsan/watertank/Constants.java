package com.ehsan.watertank;

import java.util.UUID;

public class Constants {
    public static final String APP_VERSION = "V2.0";
    public static final String BLE_DEVICE_NAME = "WaterTankCtrl";

    public static final UUID SERVICE_UUID = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E");
    public static final UUID CHAR_RX_UUID = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E");
    public static final UUID CHAR_TX_UUID = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E");
    public static final UUID CCCD_UUID    = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB");

    public static final int TANK_LOW          = 0;
    public static final int TANK_MID          = 1;
    public static final int TANK_HIGH         = 2;
    public static final int TANK_SENSOR_FAULT = 3;

    public static final int FAULT_SENSOR_CONFLICT = 0x01;
    public static final int FAULT_COMM_LOST       = 0x02;
    public static final int FAULT_DRY_RUN         = 0x04;

    public static final String PREFS_NAME = "tank_prefs_v2";
    public static final String KEY_TANK_HEIGHT_CM    = "tank_height_cm";
    public static final String KEY_TANK_DIAMETER_CM  = "tank_diameter_cm";
    public static final String KEY_TOP_CLEARANCE_CM  = "top_clearance_cm";
    public static final String KEY_SWITCH_SPACING_CM = "switch_spacing_cm";

    public static final String KEY_FLOW_ENABLED    = "flow_enabled";
    public static final String KEY_FLOW_TH_LPM     = "flow_th_lpm";
    public static final String KEY_DRY_DELAY_SEC   = "dry_delay_sec";
    public static final String KEY_DRY_RETRY_MIN   = "dry_retry_min";
    public static final String KEY_REED_ACTIVE_LOW = "reed_active_low";

    public static final float   DEF_TANK_HEIGHT_CM    = 200f;
    public static final float   DEF_TANK_DIAMETER_CM  = 150f;
    public static final float   DEF_TOP_CLEARANCE_CM  = 20f;
    public static final float   DEF_SWITCH_SPACING_CM = 150f;

    public static final boolean DEF_FLOW_ENABLED    = true;
    public static final float   DEF_FLOW_TH_LPM     = 1.5f;
    public static final int     DEF_DRY_DELAY_SEC   = 5;
    public static final int     DEF_DRY_RETRY_MIN   = 30;
    public static final boolean DEF_REED_ACTIVE_LOW = true;
}
