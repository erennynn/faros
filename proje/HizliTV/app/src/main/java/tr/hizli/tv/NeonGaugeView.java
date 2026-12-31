package tr.hizli.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import java.util.Locale;

public class NeonGaugeView extends View {

    public enum Mode {
        GPS_SPEED,
        WIND_SPEED
    }

    private Mode mode = Mode.GPS_SPEED;
    private float value = 0f;
    private float maxValue = 240f;
    private float windDirectionDeg = 0f;
    private long totalOdometerKm = 209384L;
    private int tripKm = 57;

    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint needlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private Bitmap customDialBitmap;

    public NeonGaugeView(Context context) {
        this(context, null);
    }

    public NeonGaugeView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        int resId = context.getResources().getIdentifier("gauge_neon_base", "drawable", context.getPackageName());
        if (resId != 0) {
            customDialBitmap = BitmapFactory.decodeResource(context.getResources(), resId);
        }
    }

    public void setMode(Mode mode) {
        this.mode = (mode != null) ? mode : Mode.GPS_SPEED;
        this.maxValue = (this.mode == Mode.GPS_SPEED) ? 240f : 120f;
        if (this.value > this.maxValue) {
            this.value = this.maxValue;
        }
        invalidate();
    }

    public void setValue(float newValue) {
        if (Float.isNaN(newValue) || Float.isInfinite(newValue)) {
            return;
        }
        this.value = Math.max(0f, Math.min(maxValue, newValue));
        invalidate();
    }

    public void setWindDirectionDeg(float deg) {
        if (Float.isNaN(deg) || Float.isInfinite(deg)) {
            return;
        }
        this.windDirectionDeg = (deg % 360f + 360f) % 360f;
        invalidate();
    }

    public void setOdometer(long totalKm, int tripKm) {
        this.totalOdometerKm = Math.max(0L, totalKm);
        this.tripKm = Math.max(0, tripKm);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) {
            return;
        }
        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float r = Math.min(w, h) * 0.45f;

        if (customDialBitmap != null && !customDialBitmap.isRecycled() && mode == Mode.GPS_SPEED) {
            oval.set(cx - r * 1.08f, cy - r * 1.08f, cx + r * 1.08f, cy + r * 1.08f);
            canvas.drawBitmap(customDialBitmap, null, oval, null);
        } else {
            drawNeonBase(canvas, cx, cy, r);
        }

        float startAngle = 135f;
        float sweepAngle = 270f;
        drawTicksAndLabels(canvas, cx, cy, r, startAngle, sweepAngle);

        if (mode == Mode.WIND_SPEED) {
            drawWindDirectionArrow(canvas, cx, cy, r);
        }

        float ratio = (maxValue > 0f) ? (value / maxValue) : 0f;
        float needleDeg = startAngle + sweepAngle * ratio;
        drawNeedle(canvas, cx, cy, r, needleDeg);
        drawCenterReadout(canvas, cx, cy, r);
    }

    private void drawNeonBase(Canvas canvas, float cx, float cy, float r) {
        bgPaint.setStyle(Paint.Style.FILL);
        bgPaint.setShader(new RadialGradient(
                cx, cy, r,
                new int[]{Color.parseColor("#0B2A5B"), Color.parseColor("#061329"), Color.parseColor("#02060E")},
                new float[]{0f, 0.72f, 1f},
                Shader.TileMode.CLAMP
        ));
        canvas.drawCircle(cx, cy, r, bgPaint);
        bgPaint.setShader(null);

        dotPaint.setColor(Color.parseColor("#24000000"));
        float step = Math.max(8f, r * 0.055f);
        float maxDistSq = (r * 0.86f) * (r * 0.86f);
        for (float dy = -r * 0.88f; dy <= r * 0.88f; dy += step) {
            for (float dx = -r * 0.88f; dx <= r * 0.88f; dx += step) {
                if (dx * dx + dy * dy <= maxDistSq) {
                    canvas.drawCircle(cx + dx, cy + dy, step * 0.28f, dotPaint);
                }
            }
        }

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(r * 0.045f);
        ringPaint.setColor(Color.parseColor("#35A7FF"));
        ringPaint.setShadowLayer(r * 0.08f, 0f, 0f, Color.parseColor("#1D8BFF"));
        canvas.drawCircle(cx, cy, r * 0.96f, ringPaint);

        ringPaint.setStrokeWidth(r * 0.022f);
        ringPaint.setColor(Color.parseColor("#FF3B1F"));
        ringPaint.setShadowLayer(r * 0.05f, 0f, 0f, Color.parseColor("#FF2A00"));
        canvas.drawCircle(cx, cy, r * 0.89f, ringPaint);
        ringPaint.clearShadowLayer();
    }

    private void drawTicksAndLabels(Canvas canvas, float cx, float cy, float r, float startDeg, float sweepDeg) {
        int majorSteps = (mode == Mode.GPS_SPEED) ? 12 : 6;
        int minorPerMajor = 5;
        int totalTicks = majorSteps * minorPerMajor;

        textPaint.setColor(Color.parseColor("#E6F2FF"));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC));
        textPaint.setTextSize(r * 0.095f);

        for (int i = 0; i <= totalTicks; i++) {
            boolean isMajor = (i % minorPerMajor == 0);
            double rad = Math.toRadians(startDeg + (sweepDeg * i / totalTicks));
            float outer = r * 0.78f;
            float inner = isMajor ? r * 0.65f : r * 0.71f;

            tickPaint.setStrokeWidth(isMajor ? r * 0.018f : r * 0.008f);
            tickPaint.setColor(isMajor ? Color.WHITE : Color.parseColor("#B5D8FF"));
            canvas.drawLine(
                    cx + (float) Math.cos(rad) * inner,
                    cy + (float) Math.sin(rad) * inner,
                    cx + (float) Math.cos(rad) * outer,
                    cy + (float) Math.sin(rad) * outer,
                    tickPaint
            );

            if (isMajor) {
                int labelVal = Math.round((maxValue * i) / totalTicks);
                float lr = r * 0.54f;
                canvas.drawText(
                        String.valueOf(labelVal),
                        cx + (float) Math.cos(rad) * lr,
                        cy + (float) Math.sin(rad) * lr + (textPaint.getTextSize() * 0.34f),
                        textPaint
                );
            }
        }
    }

    private void drawWindDirectionArrow(Canvas canvas, float cx, float cy, float r) {
        canvas.save();
        canvas.rotate(windDirectionDeg, cx, cy);
        needlePaint.setStyle(Paint.Style.STROKE);
        needlePaint.setStrokeWidth(r * 0.024f);
        needlePaint.setColor(Color.parseColor("#00E5FF"));
        needlePaint.setShadowLayer(r * 0.05f, 0f, 0f, Color.parseColor("#00B8FF"));
        canvas.drawLine(cx, cy - r * 0.85f, cx, cy - r * 0.73f, needlePaint);
        needlePaint.clearShadowLayer();
        canvas.restore();
    }

    private void drawNeedle(Canvas canvas, float cx, float cy, float r, float deg) {
        double rad = Math.toRadians(deg);
        float inner = r * 0.34f;
        float outer = r * 0.77f;
        needlePaint.setStyle(Paint.Style.STROKE);
        needlePaint.setStrokeCap(Paint.Cap.ROUND);
        needlePaint.setStrokeWidth(r * 0.042f);
        needlePaint.setColor(Color.parseColor("#FF3B1F"));
        needlePaint.setShadowLayer(r * 0.07f, 0f, 0f, Color.parseColor("#FF2A00"));
        canvas.drawLine(
                cx + (float) Math.cos(rad) * inner,
                cy + (float) Math.sin(rad) * inner,
                cx + (float) Math.cos(rad) * outer,
                cy + (float) Math.sin(rad) * outer,
                needlePaint
        );
        needlePaint.clearShadowLayer();
    }

    private void drawCenterReadout(Canvas canvas, float cx, float cy, float r) {
        float centerR = r * 0.33f;
        bgPaint.setStyle(Paint.Style.FILL);
        bgPaint.setColor(Color.parseColor("#050D1A"));
        canvas.drawCircle(cx, cy, centerR, bgPaint);

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(r * 0.02f);
        ringPaint.setColor(Color.parseColor("#2B9BFF"));
        ringPaint.setShadowLayer(r * 0.05f, 0f, 0f, Color.parseColor("#1D8BFF"));
        canvas.drawCircle(cx, cy, centerR, ringPaint);
        ringPaint.clearShadowLayer();

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC));
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(r * 0.25f);
        canvas.drawText(String.valueOf(Math.round(value)), cx, cy + r * 0.04f, textPaint);

        textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        textPaint.setColor(Color.parseColor("#9FD0FF"));
        textPaint.setTextSize(r * 0.08f);
        String unit = (mode == Mode.GPS_SPEED) ? "km/h GPS" : "km/h R\u00DCZGAR";
        canvas.drawText(unit, cx, cy + r * 0.16f, textPaint);

        if (mode == Mode.GPS_SPEED) {
            textPaint.setColor(Color.parseColor("#D8ECFF"));
            textPaint.setTextSize(r * 0.068f);
            canvas.drawText(String.format(Locale.US, "%06d", totalOdometerKm), cx, cy + r * 0.56f, textPaint);
            canvas.drawText(String.format(Locale.US, "%04d", tripKm), cx, cy + r * 0.65f, textPaint);
        }
    }
}
