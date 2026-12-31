package tr.hizli.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import java.util.Locale;

/** Spotify tarzı büyük yuvarlak köşeli kapak; çalarken etrafında yumuşak halkalar yayılır. */
final class CoverViz extends View {
  interface Playing { boolean now(); }

  Playing src;
  String name = "";
  float phase;
  long last;
  final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
  final float dpx = getResources().getDisplayMetrics().density;

  CoverViz(Context c) { super(c); }

  void setName(String n) { name = n == null ? "" : n; invalidate(); }

  final Runnable loop = new Runnable() {
    @Override public void run() {
      long now = SystemClock.uptimeMillis();
      float dt = last == 0 ? 0 : Math.min(100, now - last) / 1000f;
      last = now;
      if (src != null && src.now()) {
        phase = (phase + dt * 0.45f) % 1f;
        if (isShown()) invalidate();
      }
      postOnAnimationDelayed(this, 25);
    }
  };

  @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); last = 0; postOnAnimation(loop); }
  @Override protected void onDetachedFromWindow() { removeCallbacks(loop); super.onDetachedFromWindow(); }

  @Override protected void onDraw(Canvas cv) {
    float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2;
    float half = Math.min(w, h) * 0.31f, max = Math.min(w, h) / 2f, rad = dpx * 14;
    if (half <= 0) return;
    int hue = Math.abs(name.hashCode()) % 360;
    int c1 = Color.HSVToColor(new float[]{hue, 0.55f, 0.98f});
    int c2 = Color.HSVToColor(new float[]{(hue + 40) % 360, 0.80f, 0.55f});
    pt.setStyle(Paint.Style.STROKE);
    pt.setStrokeWidth(dpx * 2);
    for (int i = 0; i < 3; i++) {
      float f = (phase + i / 3f) % 1f;
      float e = half + (max - half) * f * 0.9f;
      pt.setColor((c1 & 0x00FFFFFF) | ((int) ((1f - f) * 110) << 24));
      cv.drawRoundRect(cx - e, cy - e, cx + e, cy + e, rad + e - half, rad + e - half, pt);
    }
    pt.setStyle(Paint.Style.FILL);
    pt.setColor(0x55000000);
    cv.drawRoundRect(cx - half + dpx * 3, cy - half + dpx * 8, cx + half + dpx * 3, cy + half + dpx * 8, rad, rad, pt);
    pt.setShader(new LinearGradient(cx - half, cy - half, cx + half, cy + half, c1, c2, Shader.TileMode.CLAMP));
    cv.drawRoundRect(cx - half, cy - half, cx + half, cy + half, rad, rad, pt);
    pt.setShader(null);
    pt.setColor(0xFFFFFFFF);
    pt.setTextAlign(Paint.Align.CENTER);
    pt.setTextSize(half * 1.1f);
    pt.setTypeface(Typeface.DEFAULT_BOLD);
    String ch = name.isEmpty() ? "♪" : name.substring(0, 1).toUpperCase(new Locale("tr", "TR"));
    cv.drawText(ch, cx, cy + half * 0.38f, pt);
  }
}
