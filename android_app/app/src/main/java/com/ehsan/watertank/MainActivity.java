package com.ehsan.watertank;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.switchmaterial.SwitchMaterial;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;

public class MainActivity extends AppCompatActivity {

    // Tabs
    private View tabDashboard, tabComm, tabSettings;

    // Header
    private View dotBleHeader;
    private TextView tvBleHeader;

    // Dashboard views
    private TankCanvasView tankCanvas;
    private TextView tvLevelStateBadge, tvApproxVolume, tvApproxHeight, tvApproxPercent;
    private TextView tvPumpStatus, tvPumpRuntime, tvFlowRate, tvFlowStatus, tvSwLow, tvSwHigh;
    private TextView tvFaultMsg;
    private MaterialCardView cardFault;
    private Button btnModeToggle, btnPumpOn, btnPumpOff, btnResetFault;

    // Comm views
    private Button btnBleConnect;
    private TextView tvBleDeviceInfo, tvLinkAppEsp, tvLinkEspTank, tvLinkTankPump, tvRawJson;

    // Settings views
    private EditText etHeight, etDiameter, etTopClearance, etSpacing, tvTmp;
    private TextView tvTankCalcPreview;
    private EditText etFlowThreshold, etDryDelay, etDryRetry;
    private SwitchMaterial swReedActiveLow, swFlowEnabled;

    // BLE state
    private BluetoothAdapter btAdapter;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic rxChar;
    private boolean isConnected = false;
    private boolean isScanning = false;
    private long lastTelemetryMs = 0;

    private int currentMode = 0;
    private boolean cfgFlowEnabled = Constants.DEF_FLOW_ENABLED;
    private float cfgFlowThLpm = Constants.DEF_FLOW_TH_LPM;
    private final StringBuilder rxBuffer = new StringBuilder();
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bindViews();
        setupNavigation();
        loadSettingsToUi();
        updateDimPreview();

        BluetoothManager bm = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        if (bm != null) btAdapter = bm.getAdapter();

        btnBleConnect.setOnClickListener(v -> {
            if (isConnected) disconnectBle();
            else startBleScan();
        });

        findViewById(R.id.pillBleStatus).setOnClickListener(v -> {
            BottomNavigationView nav = findViewById(R.id.bottomNav);
            nav.setSelectedItemId(R.id.nav_comm);
        });

        btnModeToggle.setOnClickListener(v -> {
            int nextMode = (currentMode == 0) ? 1 : 0;
            sendJsonCmd("{\"cmd\":\"MODE\",\"val\":" + nextMode + "}");
        });

        btnPumpOn.setOnClickListener(v -> sendJsonCmd("{\"cmd\":\"PUMP\",\"val\":1}"));
        btnPumpOff.setOnClickListener(v -> sendJsonCmd("{\"cmd\":\"PUMP\",\"val\":0}"));
        btnResetFault.setOnClickListener(v -> sendJsonCmd("{\"cmd\":\"RST\"}"));

        findViewById(R.id.btnSaveDims).setOnClickListener(v -> saveTankDimensions());
        findViewById(R.id.btnSendMcuCfg).setOnClickListener(v -> saveAndSendMcuConfig());
        findViewById(R.id.btnOtaStart).setOnClickListener(v -> sendJsonCmd("{\"cmd\":\"OTA\",\"val\":1}"));
        findViewById(R.id.btnOtaStop).setOnClickListener(v -> sendJsonCmd("{\"cmd\":\"OTA\",\"val\":0}"));

        setHeaderBleDot(Color.parseColor("#94A3B8"), "قطع");
    }

    private void bindViews() {
        tabDashboard = findViewById(R.id.tabDashboard);
        tabComm = findViewById(R.id.tabComm);
        tabSettings = findViewById(R.id.tabSettings);

        dotBleHeader = findViewById(R.id.dotBleHeader);
        tvBleHeader = findViewById(R.id.tvBleHeader);

        tankCanvas = findViewById(R.id.tankCanvas);
        tvLevelStateBadge = findViewById(R.id.tvLevelStateBadge);
        tvApproxVolume = findViewById(R.id.tvApproxVolume);
        tvApproxHeight = findViewById(R.id.tvApproxHeight);
        tvApproxPercent = findViewById(R.id.tvApproxPercent);
        tvPumpStatus = findViewById(R.id.tvPumpStatus);
        tvPumpRuntime = findViewById(R.id.tvPumpRuntime);
        tvFlowRate = findViewById(R.id.tvFlowRate);
        tvFlowStatus = findViewById(R.id.tvFlowStatus);
        tvSwLow = findViewById(R.id.tvSwLow);
        tvSwHigh = findViewById(R.id.tvSwHigh);
        tvFaultMsg = findViewById(R.id.tvFaultMsg);
        cardFault = findViewById(R.id.cardFault);

        btnModeToggle = findViewById(R.id.btnModeToggle);
        btnPumpOn = findViewById(R.id.btnPumpOn);
        btnPumpOff = findViewById(R.id.btnPumpOff);
        btnResetFault = findViewById(R.id.btnResetFault);

        btnBleConnect = findViewById(R.id.btnBleConnect);
        tvBleDeviceInfo = findViewById(R.id.tvBleDeviceInfo);
        tvLinkAppEsp = findViewById(R.id.tvLinkAppEsp);
        tvLinkEspTank = findViewById(R.id.tvLinkEspTank);
        tvLinkTankPump = findViewById(R.id.tvLinkTankPump);
        tvRawJson = findViewById(R.id.tvRawJson);

        etHeight = findViewById(R.id.etHeight);
        etDiameter = findViewById(R.id.etDiameter);
        etTopClearance = findViewById(R.id.etTopClearance);
        etSpacing = findViewById(R.id.etSpacing);
        tvTankCalcPreview = findViewById(R.id.tvTankCalcPreview);

        etFlowThreshold = findViewById(R.id.etFlowThreshold);
        etDryDelay = findViewById(R.id.etDryDelay);
        etDryRetry = findViewById(R.id.etDryRetry);
        swReedActiveLow = findViewById(R.id.swReedActiveLow);
        swFlowEnabled = findViewById(R.id.swFlowEnabled);
    }

    private void setupNavigation() {
        BottomNavigationView nav = findViewById(R.id.bottomNav);
        nav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            tabDashboard.setVisibility(id == R.id.nav_dashboard ? View.VISIBLE : View.GONE);
            tabComm.setVisibility(id == R.id.nav_comm ? View.VISIBLE : View.GONE);
            tabSettings.setVisibility(id == R.id.nav_settings ? View.VISIBLE : View.GONE);
            return true;
        });
    }

    private void setHeaderBleDot(int color, String label) {
        if (dotBleHeader.getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) dotBleHeader.getBackground()).setColor(color);
        }
        tvBleHeader.setText(label);
    }

    private void loadSettingsToUi() {
        SharedPreferences sp = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        float h = sp.getFloat(Constants.KEY_TANK_HEIGHT_CM, Constants.DEF_TANK_HEIGHT_CM);
        float d = sp.getFloat(Constants.KEY_TANK_DIAMETER_CM, Constants.DEF_TANK_DIAMETER_CM);
        float top = sp.getFloat(Constants.KEY_TOP_CLEARANCE_CM, Constants.DEF_TOP_CLEARANCE_CM);
        float spc = sp.getFloat(Constants.KEY_SWITCH_SPACING_CM, Constants.DEF_SWITCH_SPACING_CM);

        etHeight.setText(String.valueOf(h));
        etDiameter.setText(String.valueOf(d));
        etTopClearance.setText(String.valueOf(top));
        etSpacing.setText(String.valueOf(spc));
        tankCanvas.setDimensions(h, top, spc);

        cfgFlowEnabled = sp.getBoolean(Constants.KEY_FLOW_ENABLED, Constants.DEF_FLOW_ENABLED);
        swFlowEnabled.setChecked(cfgFlowEnabled);
        cfgFlowThLpm = sp.getFloat(Constants.KEY_FLOW_TH_LPM, Constants.DEF_FLOW_TH_LPM);
        int delay = sp.getInt(Constants.KEY_DRY_DELAY_SEC, Constants.DEF_DRY_DELAY_SEC);
        int retry = sp.getInt(Constants.KEY_DRY_RETRY_MIN, Constants.DEF_DRY_RETRY_MIN);
        boolean actLow = sp.getBoolean(Constants.KEY_REED_ACTIVE_LOW, Constants.DEF_REED_ACTIVE_LOW);

        etFlowThreshold.setText(String.valueOf(cfgFlowThLpm));
        etDryDelay.setText(String.valueOf(delay));
        etDryRetry.setText(String.valueOf(retry));
        swReedActiveLow.setChecked(actLow);
        tvFlowStatus.setText(cfgFlowEnabled ? String.format("آستانه: %.1f L/min", cfgFlowThLpm) : "محافظت غیرفعال");
    }

    private void updateDimPreview() {
        SharedPreferences sp = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        float h = sp.getFloat(Constants.KEY_TANK_HEIGHT_CM, Constants.DEF_TANK_HEIGHT_CM);
        float d = sp.getFloat(Constants.KEY_TANK_DIAMETER_CM, Constants.DEF_TANK_DIAMETER_CM);
        float top = sp.getFloat(Constants.KEY_TOP_CLEARANCE_CM, Constants.DEF_TOP_CLEARANCE_CM);
        float spc = sp.getFloat(Constants.KEY_SWITCH_SPACING_CM, Constants.DEF_SWITCH_SPACING_CM);
        double areaCm2 = Math.PI * Math.pow(d / 2.0, 2);
        int capL = (int) Math.round((areaCm2 * h) / 1000.0);
        float highCm = h - top;
        float lowCm = Math.max(0, highCm - spc);
        tvTankCalcPreview.setText(String.format("ظرفیت کل: %d L  |  بالا: %.0f cm  |  پایین: %.0f cm", capL, highCm, lowCm));
    }

    private void saveTankDimensions() {
        try {
            float h = Float.parseFloat(etHeight.getText().toString().trim());
            float d = Float.parseFloat(etDiameter.getText().toString().trim());
            float top = Float.parseFloat(etTopClearance.getText().toString().trim());
            float spc = Float.parseFloat(etSpacing.getText().toString().trim());

            getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE).edit()
                .putFloat(Constants.KEY_TANK_HEIGHT_CM, h)
                .putFloat(Constants.KEY_TANK_DIAMETER_CM, d)
                .putFloat(Constants.KEY_TOP_CLEARANCE_CM, top)
                .putFloat(Constants.KEY_SWITCH_SPACING_CM, spc)
                .apply();

            tankCanvas.setDimensions(h, top, spc);
            updateDimPreview();
            Toast.makeText(this, "ابعاد مخزن ذخیره شد", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "لطفاً اعداد معتبر وارد کنید", Toast.LENGTH_SHORT).show();
        }
    }

    private void saveAndSendMcuConfig() {
        try {
            float fthLpm = Float.parseFloat(etFlowThreshold.getText().toString().trim());
            int fdy = Integer.parseInt(etDryDelay.getText().toString().trim());
            int frt = Integer.parseInt(etDryRetry.getText().toString().trim());
            int ral = swReedActiveLow.isChecked() ? 1 : 0;
            int fen = swFlowEnabled.isChecked() ? 1 : 0;
            cfgFlowEnabled = (fen == 1);

            cfgFlowThLpm = fthLpm;
            getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE).edit()
                .putFloat(Constants.KEY_FLOW_TH_LPM, fthLpm)
                .putInt(Constants.KEY_DRY_DELAY_SEC, fdy)
                .putInt(Constants.KEY_DRY_RETRY_MIN, frt)
                .putBoolean(Constants.KEY_FLOW_ENABLED, fen == 1)
                .putBoolean(Constants.KEY_REED_ACTIVE_LOW, ral == 1)
                .apply();

            tvFlowStatus.setText(cfgFlowEnabled ? String.format("آستانه: %.1f L/min", cfgFlowThLpm) : "محافظت غیرفعال");

            int fthX10 = Math.round(fthLpm * 10f);
            String json = "{\"cmd\":\"CFG\",\"fth\":" + fthX10 + ",\"fdy\":" + fdy + ",\"frt\":" + frt + ",\"ral\":" + ral + "}";
            if (isConnected) {
                sendJsonCmd(json);
                Toast.makeText(this, "تنظیمات به میکرو ارسال و ذخیره شد", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "در اپ ذخیره شد (برای ارسال به میکرو متصل شوید)", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "لطفاً مقادیر عددی معتبر وارد کنید", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean hasBlePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                && ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        }
        return ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestBlePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT}, 101);
        } else {
            ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 101);
        }
    }

    @SuppressLint("MissingPermission")
    private void startBleScan() {
        if (!hasBlePermissions()) {
            requestBlePermissions();
            return;
        }
        if (btAdapter == null || !btAdapter.isEnabled()) {
            Toast.makeText(this, "بلوتوث را روشن کنید", Toast.LENGTH_SHORT).show();
            return;
        }
        BluetoothLeScanner scanner = btAdapter.getBluetoothLeScanner();
        if (scanner == null || isScanning) return;

        isScanning = true;
        btnBleConnect.setText("در حال جستجو...");
        setHeaderBleDot(Color.parseColor("#F59E0B"), "جستجو");
        scanner.startScan(scanCallback);

        handler.postDelayed(() -> {
            if (isScanning) {
                isScanning = false;
                scanner.stopScan(scanCallback);
                if (!isConnected) {
                    btnBleConnect.setText("جستجو و اتصال BLE");
                    setHeaderBleDot(Color.parseColor("#94A3B8"), "قطع");
                }
            }
        }, 10000);
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @SuppressLint("MissingPermission")
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            BluetoothDevice dev = result.getDevice();
            if (dev != null && Constants.BLE_DEVICE_NAME.equals(dev.getName())) {
                isScanning = false;
                btAdapter.getBluetoothLeScanner().stopScan(this);
                gatt = dev.connectGatt(MainActivity.this, false, gattCallback);
            }
        }
    };

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                isConnected = true;
                runOnUiThread(() -> {
                    btnBleConnect.setText("قطع اتصال BLE");
                    setHeaderBleDot(Color.parseColor("#22C55E"), "متصل");
                    tvLinkAppEsp.setText("اپلیکیشن ⇄ ESP32-C3 (BLE): متصل ✅");
                    tvLinkAppEsp.setTextColor(Color.parseColor("#22C55E"));
                });
                g.discoverServices();
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                isConnected = false;
                rxChar = null;
                runOnUiThread(() -> {
                    btnBleConnect.setText("جستجو و اتصال BLE");
                    setHeaderBleDot(Color.parseColor("#94A3B8"), "قطع");
                    tvLinkAppEsp.setText("اپلیکیشن ⇄ ESP32-C3 (BLE): قطع ❌");
                    tvLinkAppEsp.setTextColor(Color.parseColor("#94A3B8"));
                });
            }
        }

        @SuppressLint("MissingPermission")
        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            BluetoothGattService svc = g.getService(Constants.SERVICE_UUID);
            if (svc == null) return;
            rxChar = svc.getCharacteristic(Constants.CHAR_RX_UUID);
            BluetoothGattCharacteristic txChar = svc.getCharacteristic(Constants.CHAR_TX_UUID);
            if (txChar != null) {
                g.setCharacteristicNotification(txChar, true);
                BluetoothGattDescriptor desc = txChar.getDescriptor(Constants.CCCD_UUID);
                if (desc != null) {
                    desc.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    g.writeDescriptor(desc);
                }
            }
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            if (Constants.CHAR_TX_UUID.equals(c.getUuid())) {
                String chunk = new String(c.getValue(), StandardCharsets.UTF_8);
                rxBuffer.append(chunk);
                int nl;
                while ((nl = rxBuffer.indexOf("\n")) >= 0) {
                    String line = rxBuffer.substring(0, nl).trim();
                    rxBuffer.delete(0, nl + 1);
                    if (line.startsWith("{")) {
                        runOnUiThread(() -> updateUiFromJson(line));
                    }
                }
            }
        }
    };

    @SuppressLint("MissingPermission")
    private void disconnectBle() {
        if (gatt != null) {
            gatt.disconnect();
            gatt.close();
            gatt = null;
        }
        isConnected = false;
        btnBleConnect.setText("جستجو و اتصال BLE");
        setHeaderBleDot(Color.parseColor("#94A3B8"), "قطع");
    }

    @SuppressLint("MissingPermission")
    private void sendJsonCmd(String json) {
        if (!isConnected || gatt == null || rxChar == null) {
            Toast.makeText(this, "ابتدا از تب ارتباطات به دستگاه متصل شوید", Toast.LENGTH_SHORT).show();
            return;
        }
        rxChar.setValue((json + "\n").getBytes(StandardCharsets.UTF_8));
        gatt.writeCharacteristic(rxChar);
    }

    private void updateUiFromJson(String json) {
        try {
            lastTelemetryMs = System.currentTimeMillis();
            tvRawJson.setText(json);
            tvLinkEspTank.setText("ESP32-C3 ⇄ آردوینو مخزن (UART): فعال ✅");
            tvLinkEspTank.setTextColor(Color.parseColor("#22C55E"));

            JSONObject o = new JSONObject(json);
            int st = o.optInt("st", 1);
            boolean swL = o.optInt("swL", 0) == 1;
            boolean swH = o.optInt("swH", 0) == 1;
            currentMode = o.optInt("md", 0);
            int pmp = o.optInt("pmp", 0);
            int flw = o.optInt("flw", 0);
            int flt = o.optInt("flt", 0);
            int rt  = o.optInt("rt", 0);
            int rtr = o.optInt("rtr", 0);

            if ((flt & Constants.FAULT_COMM_LOST) != 0) {
                tvLinkTankPump.setText("مخزن ⇄ پمپ (NRF24L01+): قطع ❌");
                tvLinkTankPump.setTextColor(Color.parseColor("#EF4444"));
            } else {
                tvLinkTankPump.setText("مخزن ⇄ پمپ (NRF24L01+): فعال ✅");
                tvLinkTankPump.setTextColor(Color.parseColor("#22C55E"));
            }

            tankCanvas.setLiveState(st, swL, swH);

            SharedPreferences sp = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
            float hCm = sp.getFloat(Constants.KEY_TANK_HEIGHT_CM, Constants.DEF_TANK_HEIGHT_CM);
            float dCm = sp.getFloat(Constants.KEY_TANK_DIAMETER_CM, Constants.DEF_TANK_DIAMETER_CM);
            float topCm = sp.getFloat(Constants.KEY_TOP_CLEARANCE_CM, Constants.DEF_TOP_CLEARANCE_CM);
            float spCm = sp.getFloat(Constants.KEY_SWITCH_SPACING_CM, Constants.DEF_SWITCH_SPACING_CM);

            double areaCm2 = Math.PI * Math.pow(dCm / 2.0, 2);
            double highCm = hCm - topCm;
            double lowCm = Math.max(0, highCm - spCm);
            int capL = (int) Math.round((areaCm2 * hCm) / 1000.0);
            int highL = (int) Math.round((areaCm2 * highCm) / 1000.0);
            int lowL  = (int) Math.round((areaCm2 * lowCm) / 1000.0);

            if (st == Constants.TANK_HIGH) {
                tvLevelStateBadge.setText("مخزن پر");
                tvLevelStateBadge.setTextColor(Color.parseColor("#22C55E"));
                tvApproxVolume.setText(highL + " L");
                tvApproxHeight.setText(String.format("%.0f cm", highCm));
                tvApproxPercent.setText(String.format("حدود %d%% از کل ظرفیت", (int) Math.round((highL * 100.0) / Math.max(1, capL))));
            } else if (st == Constants.TANK_LOW) {
                tvLevelStateBadge.setText("سطح پایین");
                tvLevelStateBadge.setTextColor(Color.parseColor("#F59E0B"));
                tvApproxVolume.setText("< " + lowL + " L");
                tvApproxHeight.setText(String.format("< %.0f cm", lowCm));
                tvApproxPercent.setText("نیاز به پمپاژ آب");
            } else if (st == Constants.TANK_MID) {
                String dir = (pmp == 1) ? "در حال پر شدن" : "در حال مصرف";
                tvLevelStateBadge.setText(dir);
                tvLevelStateBadge.setTextColor(Color.parseColor("#00D1FF"));
                int midL = (lowL + highL) / 2;
                double midH = (lowCm + highCm) / 2.0;
                tvApproxVolume.setText("~" + midL + " L");
                tvApproxHeight.setText(String.format("%.0f–%.0f cm", lowCm, highCm));
                tvApproxPercent.setText(String.format("بازه حجم: %d–%d L (~%.0f cm)", lowL, highL, midH));
            } else {
                tvLevelStateBadge.setText("خطای شناور!");
                tvLevelStateBadge.setTextColor(Color.parseColor("#EF4444"));
                tvApproxVolume.setText("---");
                tvApproxHeight.setText("---");
            }

            // Sensor grid updates
            tvPumpStatus.setText(pmp == 1 ? "روشن" : "خاموش");
            tvPumpStatus.setTextColor(pmp == 1 ? Color.parseColor("#22C55E") : Color.parseColor("#F1F5F9"));
            tvPumpRuntime.setText("زمان کارکرد: " + rt + "s");

            cfgFlowEnabled = o.optInt("fen", cfgFlowEnabled ? 1 : 0) == 1;
            tvFlowStatus.setText(cfgFlowEnabled ? String.format("آستانه: %.1f L/min", cfgFlowThLpm) : "محافظت غیرفعال");
            float flowLpm = flw / 10.0f;
            tvFlowRate.setText(String.format("%.1f L/min", flowLpm));
            if (!cfgFlowEnabled) {
                tvFlowRate.setTextColor(Color.parseColor("#94A3B8"));
            } else if (pmp == 1 && flowLpm < cfgFlowThLpm) {
                tvFlowRate.setTextColor(Color.parseColor("#F59E0B"));
            } else {
                tvFlowRate.setTextColor(Color.parseColor("#00D1FF"));
            }

            tvSwLow.setText(swL ? "فعال (آب هست)" : "غیرفعال (خالی)");
            tvSwLow.setTextColor(swL ? Color.parseColor("#00D1FF") : Color.parseColor("#F59E0B"));

            tvSwHigh.setText(swH ? "فعال (پر شده)" : "غیرفعال");
            tvSwHigh.setTextColor(swH ? Color.parseColor("#22C55E") : Color.parseColor("#94A3B8"));

            btnModeToggle.setText(currentMode == 0 ? "اتوماتیک (AUTO)" : "دستی (MANUAL)");
            btnPumpOn.setEnabled(currentMode == 1);
            btnPumpOff.setEnabled(currentMode == 1);

            if (flt != 0) {
                cardFault.setVisibility(View.VISIBLE);
                StringBuilder sb = new StringBuilder();
                if ((flt & Constants.FAULT_SENSOR_CONFLICT) != 0) sb.append("خطای تناقض شناورها! ");
                if ((flt & Constants.FAULT_COMM_LOST) != 0) sb.append("قطع ارتباط رادیویی! ");
                if ((flt & Constants.FAULT_DRY_RUN) != 0) {
                    sb.append(String.format("خشک کار کردن پمپ! تلاش مجدد: %02d:%02d", rtr / 60, rtr % 60));
                }
                tvFaultMsg.setText(sb.toString().trim());
            } else {
                cardFault.setVisibility(View.GONE);
            }
        } catch (Exception ignored) {}
    }
}
