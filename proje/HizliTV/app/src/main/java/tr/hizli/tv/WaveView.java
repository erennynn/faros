package tr.hizli.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;

/** İnce, akıcı dalga: çalarken üç katman sinüs dalgası kayar, durunca düzleşir. */
final class WaveView extends View {
  CoverViz.Playing src;
  float t, amp;
  long last;
  final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
  final Path path = new Path();
  final float dpx = getResources().getDisplayMetrics().density;

  WaveView(Context c) { super(c); }

  final Runnable loop = new Runnable() {
    @Override public void run() {
      long now = SystemClock.uptimeMillis();
      float dt = last == 0 ? 0 : Math.min(100, now - last) / 1000f;
      last = now;
      boolean on = src != null && src.now();
      amp += ((on ? 1f : 0.08f) - amp) * Math.min(1f, dt * 4f);
      if (on || amp > 0.09f) { t += dt; if (isShown()) invalidate(); }
      postOnAnimationDelayed(this, 25);
    }
  };

  @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); last = 0; postOnAnimation(loop); }
  @Override protected void onDetachedFromWindow() { removeCallbacks(loop); super.onDetachedFromWindow(); }

  @Override protected void onDraw(Canvas cv) {
    float w = getWidth(), h = getHeight(), mid = h / 2;
    int[] col = {0xCC1ED760, 0x881ED760, 0x66FFFFFF};
    float[] sp = {2.2f, 3.1f, 4.0f}, fr = {1.6f, 2.4f, 3.3f}, am = {0.42f, 0.30f, 0.20f};
    pt.setStyle(Paint.Style.STROKE);
    pt.setStrokeWidth(dpx * 2);
    for (int k = 0; k < 3; k++) {
      path.reset();
      for (float x = 0; x <= w; x += dpx * 4) {
        float edge = (float) Math.sin(Math.PI * x / w);
        float y = mid + (float) Math.sin(x / w * fr[k] * 6.28f + t * sp[k]) * h * am[k] * amp * edge;
        if (x == 0) path.moveTo(x, y); else path.lineTo(x, y);
      }
      pt.setColor(col[k]);
      cv.drawPath(path, pt);
    }
  }
}
