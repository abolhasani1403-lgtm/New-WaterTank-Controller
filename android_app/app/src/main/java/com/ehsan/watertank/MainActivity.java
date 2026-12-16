package com.ehsan.watertank;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import com.google.android.material.card.MaterialCardView;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;

public class MainActivity extends AppCompatActivity {

    private TankCanvasView tankCanvas;
    private TextView tvTankLevelSummary, tvPumpStatus, tvFlowRate, tvFaultMsg;
    private MaterialCardView cardFault;
    private Button btnBleConnect, btnModeToggle, btnPumpOn, btnPumpOff, btnResetFault;

    private BluetoothAdapter btAdapter;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic rxChar;
    private boolean isConnected = false;
    private boolean isScanning = false;

    private int currentMode = 0; // 0=AUTO, 1=MANUAL
    private final StringBuilder rxBuffer = new StringBuilder();
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tankCanvas = findViewById(R.id.tankCanvas);
        tvTankLevelSummary = findViewById(R.id.tvTankLevelSummary);
        tvPumpStatus = findViewById(R.id.tvPumpStatus);
        tvFlowRate = findViewById(R.id.tvFlowRate);
        tvFaultMsg = findViewById(R.id.tvFaultMsg);
        cardFault = findViewById(R.id.cardFault);

        btnBleConnect = findViewById(R.id.btnBleConnect);
        btnModeToggle = findViewById(R.id.btnModeToggle);
        btnPumpOn = findViewById(R.id.btnPumpOn);
        btnPumpOff = findViewById(R.id.btnPumpOff);
        btnResetFault = findViewById(R.id.btnResetFault);
        ImageButton btnSettings = findViewById(R.id.btnSettings);

        BluetoothManager bm = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        if (bm != null) btAdapter = bm.getAdapter();

        btnBleConnect.setOnClickListener(v -> {
            if (isConnected) disconnectBle();
            else startBleScan();
        });

        btnSettings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));

        btnModeToggle.setOnClickListener(v -> {
            int nextMode = (currentMode == 0) ? 1 : 0;
            sendJsonCmd("{\"cmd\":\"MODE\",\"val\":" + nextMode + "}");
        });

        btnPumpOn.setOnClickListener(v -> sendJsonCmd("{\"cmd\":\"PUMP\",\"val\":1}"));
        btnPumpOff.setOnClickListener(v -> sendJsonCmd("{\"cmd\":\"PUMP\",\"val\":0}"));
        btnResetFault.setOnClickListener(v -> sendJsonCmd("{\"cmd\":\"RST\"}"));
    }

    @Override
    protected void onResume() {
        super.onResume();
        applySavedDimensions();
    }

    private void applySavedDimensions() {
        SharedPreferences sp = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        float h = sp.getFloat(Constants.KEY_TANK_HEIGHT_CM, Constants.DEF_TANK_HEIGHT_CM);
        float top = sp.getFloat(Constants.KEY_TOP_CLEARANCE_CM, Constants.DEF_TOP_CLEARANCE_CM);
        float spacing = sp.getFloat(Constants.KEY_SWITCH_SPACING_CM, Constants.DEF_SWITCH_SPACING_CM);
        tankCanvas.setDimensions(h, top, spacing);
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
        scanner.startScan(scanCallback);

        handler.postDelayed(() -> {
            if (isScanning) {
                isScanning = false;
                scanner.stopScan(scanCallback);
                if (!isConnected) btnBleConnect.setText("اتصال BLE");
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
                runOnUiThread(() -> btnBleConnect.setText("قطع اتصال"));
                g.discoverServices();
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                isConnected = false;
                rxChar = null;
                runOnUiThread(() -> btnBleConnect.setText("اتصال BLE"));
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
        btnBleConnect.setText("اتصال BLE");
    }

    @SuppressLint("MissingPermission")
    private void sendJsonCmd(String json) {
        if (!isConnected || gatt == null || rxChar == null) {
            Toast.makeText(this, "ابتدا به دستگاه متصل شوید", Toast.LENGTH_SHORT).show();
            return;
        }
        rxChar.setValue((json + "\n").getBytes(StandardCharsets.UTF_8));
        gatt.writeCharacteristic(rxChar);
    }

    private void updateUiFromJson(String json) {
        try {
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

            tankCanvas.setLiveState(st, swL, swH, pmp == 1);

            // Calculate liters from saved tank dimensions
            SharedPreferences sp = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
            float hCm = sp.getFloat(Constants.KEY_TANK_HEIGHT_CM, Constants.DEF_TANK_HEIGHT_CM);
            float dCm = sp.getFloat(Constants.KEY_TANK_DIAMETER_CM, Constants.DEF_TANK_DIAMETER_CM);
            float topCm = sp.getFloat(Constants.KEY_TOP_CLEARANCE_CM, Constants.DEF_TOP_CLEARANCE_CM);
            float spCm = sp.getFloat(Constants.KEY_SWITCH_SPACING_CM, Constants.DEF_SWITCH_SPACING_CM);

            double areaCm2 = Math.PI * Math.pow(dCm / 2.0, 2);
            double highCm = hCm - topCm;
            double lowCm = Math.max(0, highCm - spCm);
            int highLiters = (int) Math.round((areaCm2 * highCm) / 1000.0);
            int lowLiters  = (int) Math.round((areaCm2 * lowCm) / 1000.0);

            if (st == Constants.TANK_HIGH) {
                tvTankLevelSummary.setText(String.format("مخزن پر (%.0f cm | %d لیتر)", highCm, highLiters));
            } else if (st == Constants.TANK_LOW) {
                tvTankLevelSummary.setText(String.format("سطح پایین (< %.0f cm | < %d لیتر)", lowCm, lowLiters));
            } else if (st == Constants.TANK_MID) {
                String dir = (pmp == 1) ? "در حال پر شدن ⬆️" : "در حال مصرف ⬇️";
                tvTankLevelSummary.setText(String.format("سطح میانی (%.0f–%.0f cm | %d–%d L) %s",
                        lowCm, highCm, lowLiters, highLiters, dir));
            } else {
                tvTankLevelSummary.setText("خطای سنسور شناور!");
            }

            tvPumpStatus.setText(pmp == 1 ? ("روشن (" + rt + "s)") : "خاموش");
            tvFlowRate.setText(String.format("%.1f L/min", flw / 10.0f));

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
