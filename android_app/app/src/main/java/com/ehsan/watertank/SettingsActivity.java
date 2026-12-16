package com.ehsan.watertank;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class SettingsActivity extends AppCompatActivity {

    private EditText etHeight, etDiameter, etTopClearance, etSpacing;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        etHeight = findViewById(R.id.etHeight);
        etDiameter = findViewById(R.id.etDiameter);
        etTopClearance = findViewById(R.id.etTopClearance);
        etSpacing = findViewById(R.id.etSpacing);
        Button btnSaveDims = findViewById(R.id.btnSaveDims);

        SharedPreferences sp = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        etHeight.setText(String.valueOf(sp.getFloat(Constants.KEY_TANK_HEIGHT_CM, Constants.DEF_TANK_HEIGHT_CM)));
        etDiameter.setText(String.valueOf(sp.getFloat(Constants.KEY_TANK_DIAMETER_CM, Constants.DEF_TANK_DIAMETER_CM)));
        etTopClearance.setText(String.valueOf(sp.getFloat(Constants.KEY_TOP_CLEARANCE_CM, Constants.DEF_TOP_CLEARANCE_CM)));
        etSpacing.setText(String.valueOf(sp.getFloat(Constants.KEY_SWITCH_SPACING_CM, Constants.DEF_SWITCH_SPACING_CM)));

        btnSaveDims.setOnClickListener(v -> {
            try {
                float h = Float.parseFloat(etHeight.getText().toString().trim());
                float d = Float.parseFloat(etDiameter.getText().toString().trim());
                float top = Float.parseFloat(etTopClearance.getText().toString().trim());
                float spc = Float.parseFloat(etSpacing.getText().toString().trim());

                sp.edit()
                    .putFloat(Constants.KEY_TANK_HEIGHT_CM, h)
                    .putFloat(Constants.KEY_TANK_DIAMETER_CM, d)
                    .putFloat(Constants.KEY_TOP_CLEARANCE_CM, top)
                    .putFloat(Constants.KEY_SWITCH_SPACING_CM, spc)
                    .apply();

                Toast.makeText(this, "ابعاد مخزن ذخیره شد", Toast.LENGTH_SHORT).show();
                finish();
            } catch (Exception e) {
                Toast.makeText(this, "لطفاً اعداد معتبر وارد کنید", Toast.LENGTH_SHORT).show();
            }
        });
    }
}
