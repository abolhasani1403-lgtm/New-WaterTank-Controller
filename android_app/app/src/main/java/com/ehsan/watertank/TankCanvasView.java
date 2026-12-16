package com.ehsan.watertank;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

public class TankCanvasView extends View {

    private float tankHeightCm = Constants.DEF_TANK_HEIGHT_CM;
    private float topClearanceCm = Constants.DEF_TOP_CLEARANCE_CM;
    private float switchSpacingCm = Constants.DEF_SWITCH_SPACING_CM;

    private int tankState = Constants.TANK_MID;
    private boolean swLowActive = true;
    private boolean swHighActive = false;
    private boolean pumpOn = false;

    private final Paint tankBodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tankStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ribPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waterMidPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint markerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public TankCanvasView(Context context) {
        super(context);
        init();
    }

    public TankCanvasView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        tankBodyPaint.setStyle(Paint.Style.FILL);
        tankBodyPaint.setColor(Color.parseColor("#F5F7FA"));

        tankStrokePaint.setStyle(Paint.Style.STROKE);
        tankStrokePaint.setStrokeWidth(5f);
        tankStrokePaint.setColor(Color.parseColor("#546E7A"));

        ribPaint.setStyle(Paint.Style.STROKE);
        ribPaint.setStrokeWidth(3f);
        ribPaint.setColor(Color.parseColor("#CFD8DC"));

        waterPaint.setStyle(Paint.Style.FILL);
        waterMidPaint.setStyle(Paint.Style.FILL);
        waterMidPaint.setColor(Color.parseColor("#440288D1"));

        markerPaint.setStyle(Paint.Style.STROKE);
        markerPaint.setStrokeWidth(3f);

        textPaint.setColor(Color.parseColor("#37474F"));
        textPaint.setTextSize(28f);
    }

    public void setDimensions(float heightCm, float topClearance, float spacing) {
        this.tankHeightCm = Math.max(50f, heightCm);
        this.topClearanceCm = Math.max(0f, Math.min(topClearance, this.tankHeightCm - 10f));
        this.switchSpacingCm = Math.max(10f, Math.min(spacing, this.tankHeightCm - this.topClearanceCm));
        invalidate();
    }

    public void setLiveState(int state, boolean swL, boolean swH, boolean pump) {
        this.tankState = state;
        this.swLowActive = swL;
        this.swHighActive = swH;
        this.pumpOn = pump;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float padLeft = 24f;
        float padRight = 130f; // Room for height labels
        float padTop = 30f;
        float padBot = 24f;

        float tankW = w - padLeft - padRight;
        float tankLeft = padLeft;
        float tankRight = padLeft + tankW;

        float lidH = 26f;
        float lidW = tankW * 0.30f;
        float lidLeft = tankLeft + (tankW - lidW) / 2f;

        float shoulderH = 44f;
        float bodyTop = padTop + lidH + shoulderH;
        float bodyBot = h - padBot;
        float bodyH = bodyBot - bodyTop;

        // Build tank silhouette path (ribbed vertical polyethylene tank with lugs & conical shoulder)
        Path tankPath = new Path();
        tankPath.moveTo(lidLeft, padTop + lidH);
        tankPath.lineTo(lidLeft, padTop + 6);
        tankPath.lineTo(lidLeft + lidW, padTop + 6);
        tankPath.lineTo(lidLeft + lidW, padTop + lidH);
        // Right shoulder + lug
        tankPath.lineTo(tankRight - tankW * 0.14f, bodyTop - shoulderH * 0.55f);
        tankPath.lineTo(tankRight - tankW * 0.14f, padTop + lidH + 4);
        tankPath.lineTo(tankRight - 6, padTop + lidH + 4);
        tankPath.lineTo(tankRight, bodyTop);
        // Right body wall down
        tankPath.lineTo(tankRight, bodyBot - 16);
        tankPath.quadTo(tankRight, bodyBot, tankRight - 18, bodyBot);
        tankPath.lineTo(tankLeft + 18, bodyBot);
        tankPath.quadTo(tankLeft, bodyBot, tankLeft, bodyBot - 16);
        // Left body wall up + lug
        tankPath.lineTo(tankLeft, bodyTop);
        tankPath.lineTo(tankLeft + 6, padTop + lidH + 4);
        tankPath.lineTo(tankLeft + tankW * 0.14f, padTop + lidH + 4);
        tankPath.lineTo(tankLeft + tankW * 0.14f, bodyTop - shoulderH * 0.55f);
        tankPath.close();

        // Draw tank background
        canvas.drawPath(tankPath, tankBodyPaint);

        // Compute float heights inside total tank height (mapped to bodyTop..bodyBot + shoulder)
        float fullTop = padTop + lidH;
        float totalVisualH = bodyBot - fullTop;
        float highCm = tankHeightCm - topClearanceCm;
        float lowCm = Math.max(0f, highCm - switchSpacingCm);

        float yHigh = bodyBot - (highCm / tankHeightCm) * totalVisualH;
        float yLow  = bodyBot - (lowCm / tankHeightCm) * totalVisualH;

        // Clip water inside tank silhouette
        canvas.save();
        canvas.clipPath(tankPath);

        if (tankState == Constants.TANK_HIGH) {
            waterPaint.setShader(new LinearGradient(0, yHigh, 0, bodyBot,
                    Color.parseColor("#29B6F6"), Color.parseColor("#0277BD"), Shader.TileMode.CLAMP));
            canvas.drawRect(tankLeft, yHigh, tankRight, bodyBot, waterPaint);
        } else if (tankState == Constants.TANK_MID) {
            // Solid guaranteed water up to LOW switch
            waterPaint.setShader(new LinearGradient(0, yLow, 0, bodyBot,
                    Color.parseColor("#29B6F6"), Color.parseColor("#0277BD"), Shader.TileMode.CLAMP));
            canvas.drawRect(tankLeft, yLow, tankRight, bodyBot, waterPaint);
            // Mid zone band between LOW and HIGH
            canvas.drawRect(tankLeft, yHigh, tankRight, yLow, waterMidPaint);
        } else if (tankState == Constants.TANK_LOW) {
            float yLowFill = bodyBot - Math.max(12f, (bodyBot - yLow) * 0.4f);
            waterPaint.setShader(new LinearGradient(0, yLowFill, 0, bodyBot,
                    Color.parseColor("#FFA726"), Color.parseColor("#EF6C00"), Shader.TileMode.CLAMP));
            canvas.drawRect(tankLeft, yLowFill, tankRight, bodyBot, waterPaint);
        }

        // Draw horizontal ribs (7 ribs like the polyethylene tank)
        int ribs = 7;
        for (int i = 1; i <= ribs; i++) {
            float ry = bodyTop + (bodyH / (ribs + 1)) * i;
            canvas.drawLine(tankLeft + 4, ry, tankRight - 4, ry, ribPaint);
        }

        canvas.restore();

        // Tank outline
        canvas.drawPath(tankPath, tankStrokePaint);

        // Draw HIGH switch marker
        markerPaint.setColor(swHighActive ? Color.parseColor("#2E7D32") : Color.parseColor("#78909C"));
        canvas.drawLine(tankLeft + 10, yHigh, tankRight + 14, yHigh, markerPaint);
        dotPaint.setColor(swHighActive ? Color.parseColor("#2E7D32") : Color.parseColor("#B0BEC5"));
        canvas.drawCircle(tankRight - 22, yHigh, 10f, dotPaint);
        canvas.drawText(String.format("%.0f cm", highCm), tankRight + 18, yHigh + 10, textPaint);

        // Draw LOW switch marker
        markerPaint.setColor(swLowActive ? Color.parseColor("#0288D1") : Color.parseColor("#E65100"));
        canvas.drawLine(tankLeft + 10, yLow, tankRight + 14, yLow, markerPaint);
        dotPaint.setColor(swLowActive ? Color.parseColor("#0288D1") : Color.parseColor("#E65100"));
        canvas.drawCircle(tankRight - 22, yLow, 10f, dotPaint);
        canvas.drawText(String.format("%.0f cm", lowCm), tankRight + 18, yLow + 10, textPaint);

        // Total height label at top
        canvas.drawText(String.format("%.0f cm", tankHeightCm), tankRight + 18, fullTop + 14, textPaint);
    }
}
