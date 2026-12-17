package com.ehsan.watertank;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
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

    private final Paint tankBodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tankStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ribPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waterMidPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint markerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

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
        tankStrokePaint.setStyle(Paint.Style.STROKE);
        tankStrokePaint.setStrokeWidth(4f);
        tankStrokePaint.setColor(Color.parseColor("#64748B"));

        ribPaint.setStyle(Paint.Style.STROKE);
        ribPaint.setStrokeWidth(2.5f);
        ribPaint.setColor(Color.parseColor("#33FFFFFF"));

        waterPaint.setStyle(Paint.Style.FILL);
        waterMidPaint.setStyle(Paint.Style.FILL);

        shinePaint.setStyle(Paint.Style.FILL);

        markerPaint.setStyle(Paint.Style.STROKE);
        markerPaint.setStrokeWidth(2.5f);

        dotStrokePaint.setStyle(Paint.Style.STROKE);
        dotStrokePaint.setStrokeWidth(2.5f);
        dotStrokePaint.setColor(Color.parseColor("#0B1320"));

        textPaint.setColor(Color.parseColor("#CBD5E1"));
        textPaint.setTextSize(22f);
    }

    public void setDimensions(float heightCm, float topClearance, float spacing) {
        this.tankHeightCm = Math.max(50f, heightCm);
        this.topClearanceCm = Math.max(0f, Math.min(topClearance, this.tankHeightCm - 10f));
        this.switchSpacingCm = Math.max(10f, Math.min(spacing, this.tankHeightCm - this.topClearanceCm));
        invalidate();
    }

    public void setLiveState(int state, boolean swL, boolean swH) {
        this.tankState = state;
        this.swLowActive = swL;
        this.swHighActive = swH;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float padTop = 16f;
        float padBot = 16f;
        float maxTankH = h - padTop - padBot;

        // Maintain true vertical ribbed polyethylene tank aspect ratio (~0.75 width/height)
        float tankW = Math.min(w - 68f, maxTankH * 0.72f);
        float tankLeft = 10f;
        float tankRight = tankLeft + tankW;

        float lidH = maxTankH * 0.085f;
        float lidW = tankW * 0.34f;
        float lidLeft = tankLeft + (tankW - lidW) / 2f;

        float shoulderH = maxTankH * 0.14f;
        float bodyTop = padTop + lidH + shoulderH;
        float bodyBot = h - padBot;
        float bodyH = bodyBot - bodyTop;

        // Tank silhouette (vertical ribbed tank with lugs, conical shoulder & lid)
        Path tankPath = new Path();
        tankPath.moveTo(lidLeft, padTop + lidH);
        tankPath.lineTo(lidLeft, padTop + 4f);
        tankPath.lineTo(lidLeft + lidW, padTop + 4f);
        tankPath.lineTo(lidLeft + lidW, padTop + lidH);
        // Right shoulder + lug
        tankPath.lineTo(tankRight - tankW * 0.16f, bodyTop - shoulderH * 0.55f);
        tankPath.lineTo(tankRight - tankW * 0.16f, padTop + lidH + 3f);
        tankPath.lineTo(tankRight - 5f, padTop + lidH + 3f);
        tankPath.lineTo(tankRight, bodyTop);
        // Right body wall down
        tankPath.lineTo(tankRight, bodyBot - 14f);
        tankPath.quadTo(tankRight, bodyBot, tankRight - 14f, bodyBot);
        tankPath.lineTo(tankLeft + 14f, bodyBot);
        tankPath.quadTo(tankLeft, bodyBot, tankLeft, bodyBot - 14f);
        // Left body wall up + lug
        tankPath.lineTo(tankLeft, bodyTop);
        tankPath.lineTo(tankLeft + 5f, padTop + lidH + 3f);
        tankPath.lineTo(tankLeft + tankW * 0.16f, padTop + lidH + 3f);
        tankPath.lineTo(tankLeft + tankW * 0.16f, bodyTop - shoulderH * 0.55f);
        tankPath.close();

        // Subtle metallic/polyethylene dark-light body gradient
        tankBodyPaint.setShader(new LinearGradient(tankLeft, 0, tankRight, 0,
                new int[]{Color.parseColor("#1B283A"), Color.parseColor("#2A3D57"), Color.parseColor("#162232")},
                new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(tankPath, tankBodyPaint);

        // Compute float switch positions
        float fullTop = padTop + lidH;
        float totalVisualH = bodyBot - fullTop;
        float highCm = tankHeightCm - topClearanceCm;
        float lowCm = Math.max(0f, highCm - switchSpacingCm);

        float yHigh = bodyBot - (highCm / tankHeightCm) * totalVisualH;
        float yLow  = bodyBot - (lowCm / tankHeightCm) * totalVisualH;

        canvas.save();
        canvas.clipPath(tankPath);

        if (tankState == Constants.TANK_HIGH) {
            waterPaint.setShader(new LinearGradient(0, yHigh, 0, bodyBot,
                    Color.parseColor("#00D1FF"), Color.parseColor("#0369A1"), Shader.TileMode.CLAMP));
            canvas.drawRect(tankLeft, yHigh, tankRight, bodyBot, waterPaint);
        } else if (tankState == Constants.TANK_MID) {
            waterPaint.setShader(new LinearGradient(0, yLow, 0, bodyBot,
                    Color.parseColor("#00D1FF"), Color.parseColor("#0369A1"), Shader.TileMode.CLAMP));
            canvas.drawRect(tankLeft, yLow, tankRight, bodyBot, waterPaint);
            waterMidPaint.setShader(new LinearGradient(0, yHigh, 0, yLow,
                    Color.parseColor("#2200D1FF"), Color.parseColor("#6600D1FF"), Shader.TileMode.CLAMP));
            canvas.drawRect(tankLeft, yHigh, tankRight, yLow, waterMidPaint);
        } else if (tankState == Constants.TANK_LOW) {
            float yLowFill = bodyBot - Math.max(10f, (bodyBot - yLow) * 0.45f);
            waterPaint.setShader(new LinearGradient(0, yLowFill, 0, bodyBot,
                    Color.parseColor("#F59E0B"), Color.parseColor("#B45309"), Shader.TileMode.CLAMP));
            canvas.drawRect(tankLeft, yLowFill, tankRight, bodyBot, waterPaint);
        }

        // Horizontal ribs (7 molded polyethylene ribs)
        int ribs = 7;
        for (int i = 1; i <= ribs; i++) {
            float ry = bodyTop + (bodyH / (ribs + 1)) * i;
            canvas.drawLine(tankLeft + 2f, ry, tankRight - 2f, ry, ribPaint);
        }

        // Glossy vertical reflection highlight
        shinePaint.setShader(new LinearGradient(tankLeft + tankW * 0.14f, 0, tankLeft + tankW * 0.32f, 0,
                Color.parseColor("#28FFFFFF"), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRect(tankLeft + tankW * 0.14f, fullTop, tankLeft + tankW * 0.32f, bodyBot, shinePaint);

        canvas.restore();

        // Outer border
        canvas.drawPath(tankPath, tankStrokePaint);

        // HIGH Float indicator
        int hiCol = swHighActive ? Color.parseColor("#22C55E") : Color.parseColor("#64748B");
        markerPaint.setColor(hiCol);
        canvas.drawLine(tankLeft + 6f, yHigh, tankRight + 8f, yHigh, markerPaint);
        dotPaint.setColor(hiCol);
        canvas.drawCircle(tankRight - 14f, yHigh, 7f, dotPaint);
        canvas.drawCircle(tankRight - 14f, yHigh, 7f, dotStrokePaint);
        canvas.drawText(String.format("%.0f", highCm), tankRight + 12f, yHigh + 8f, textPaint);

        // LOW Float indicator
        int loCol = swLowActive ? Color.parseColor("#00D1FF") : Color.parseColor("#F59E0B");
        markerPaint.setColor(loCol);
        canvas.drawLine(tankLeft + 6f, yLow, tankRight + 8f, yLow, markerPaint);
        dotPaint.setColor(loCol);
        canvas.drawCircle(tankRight - 14f, yLow, 7f, dotPaint);
        canvas.drawCircle(tankRight - 14f, yLow, 7f, dotStrokePaint);
        canvas.drawText(String.format("%.0f", lowCm), tankRight + 12f, yLow + 8f, textPaint);
    }
}
