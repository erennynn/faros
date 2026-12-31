package tr.hizli.tv;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;

/** Arka plan resmini 16:9 çerçeveye göre kaydırma ve yakınlaştırma ile kırpar. */
public class CropActivity extends Activity {
  static File src(Context c) { return new File(c.getFilesDir(), "bg_src.jpg"); }

  CropView cv;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    Bitmap bm = null;
    try { bm = BitmapFactory.decodeFile(src(this).getAbsolutePath()); } catch (Throwable ignored) {}
    if (bm == null) { Toast.makeText(this, "Resim açılamadı", Toast.LENGTH_LONG).show(); finish(); return; }
    float d = getResources().getDisplayMetrics().density;
    FrameLayout root = new FrameLayout(this);
    root.setBackgroundColor(0xFF000000);
    cv = new CropView(this, bm);
    root.addView(cv, new FrameLayout.LayoutParams(-1, -1));

    TextView hint = new TextView(this);
    hint.setText("Sürükleyerek kaydırın · iki parmakla yaklaştırın");
    hint.setTextColor(0xFFFFFFFF);
    hint.setTextSize(13);
    hint.setShadowLayer(4, 0, 0, 0xFF000000);
    hint.setGravity(Gravity.CENTER);
    root.addView(hint, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
    ((FrameLayout.LayoutParams) hint.getLayoutParams()).topMargin = (int) (8 * d);

    LinearLayout bar = new LinearLayout(this);
    bar.setGravity(Gravity.CENTER);
    bar.setPadding((int) (8 * d), (int) (6 * d), (int) (8 * d), (int) (8 * d));
    bar.addView(btn("➖", 0xFF2A1368, v -> cv.zoomBy(0.85f)));
    bar.addView(btn("➕", 0xFF2A1368, v -> cv.zoomBy(1.18f)));
    bar.addView(btn("⟲ Sıfırla", 0xFF2A1368, v -> cv.reset()));
    bar.addView(btn("✕ İptal", 0xFF5A1A1A, v -> { setResult(RESULT_CANCELED); finish(); }));
    bar.addView(btn("✓ Uygula", 0xFF2E7D32, v -> apply()));
    root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    setContentView(root);
  }

  TextView btn(String s, int color, View.OnClickListener l) {
    float d = getResources().getDisplayMetrics().density;
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextColor(0xFFFFFFFF);
    t.setTextSize(15);
    t.setGravity(Gravity.CENTER);
    t.setPadding((int) (16 * d), 0, (int) (16 * d), 0);
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(12 * d);
    t.setBackground(g);
    t.setOnClickListener(l);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, (int) (44 * d));
    lp.leftMargin = lp.rightMargin = (int) (4 * d);
    t.setLayoutParams(lp);
    return t;
  }

  void apply() {
    boolean ok = false;
    try {
      Bitmap out = cv.render(1920, 1080);
      try (FileOutputStream o = new FileOutputStream(HomeScreen.bgFile(this))) { ok = out.compress(Bitmap.CompressFormat.JPEG, 90, o); }
      if (ok) getSharedPreferences("p", 0).edit().putBoolean("bg_custom", true).apply();
    } catch (Throwable ignored) {}
    if (ok) { setResult(RESULT_OK); finish(); }
    else Toast.makeText(this, "Kaydedilemedi", Toast.LENGTH_LONG).show();
  }

  /** Resim + sabit 16:9 çerçeve; resim çerçeveyi her zaman tamamen kaplar. */
  static final class CropView extends View {
    final Bitmap bm;
    final Matrix m = new Matrix();
    final RectF frame = new RectF();
    final Paint dim = new Paint(), line = new Paint(Paint.ANTI_ALIAS_FLAG), img = new Paint(Paint.FILTER_BITMAP_FLAG);
    final ScaleGestureDetector sd;
    float lx, ly;
    int pid = -1;
    boolean ready;

    CropView(Context c, Bitmap bm) {
      super(c);
      this.bm = bm;
      dim.setColor(0xAA000000);
      line.setColor(Color.WHITE);
      line.setStyle(Paint.Style.STROKE);
      line.setStrokeWidth(3);
      sd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
        @Override public boolean onScale(ScaleGestureDetector d) {
          m.postScale(d.getScaleFactor(), d.getScaleFactor(), d.getFocusX(), d.getFocusY());
          fix();
          invalidate();
          return true;
        }
      });
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
      float pad = 24 * getResources().getDisplayMetrics().density;
      float fw = w - 2 * pad, fh = fw * 9f / 16f;
      float maxH = h - 120 * getResources().getDisplayMetrics().density;
      if (fh > maxH) { fh = maxH; fw = fh * 16f / 9f; }
      frame.set((w - fw) / 2f, (h - fh) / 2f - 10, (w + fw) / 2f, (h + fh) / 2f - 10);
      if (!ready) { ready = true; reset(); }
    }

    float minScale() { return Math.max(frame.width() / bm.getWidth(), frame.height() / bm.getHeight()); }

    float scale() { float[] v = new float[9]; m.getValues(v); return v[Matrix.MSCALE_X]; }

    void reset() {
      float s = minScale();
      m.reset();
      m.postScale(s, s);
      m.postTranslate(frame.centerX() - bm.getWidth() * s / 2f, frame.centerY() - bm.getHeight() * s / 2f);
      invalidate();
    }

    void zoomBy(float f) { m.postScale(f, f, frame.centerX(), frame.centerY()); fix(); invalidate(); }

    /** Çok küçültmeyi ve resmin çerçeveden kaymasını engeller. */
    void fix() {
      float s = scale(), min = minScale();
      if (s < min) { float f = min / s; m.postScale(f, f, frame.centerX(), frame.centerY()); }
      if (scale() > min * 8) { float f = min * 8 / scale(); m.postScale(f, f, frame.centerX(), frame.centerY()); }
      RectF r = new RectF(0, 0, bm.getWidth(), bm.getHeight());
      m.mapRect(r);
      float dx = 0, dy = 0;
      if (r.left > frame.left) dx = frame.left - r.left; else if (r.right < frame.right) dx = frame.right - r.right;
      if (r.top > frame.top) dy = frame.top - r.top; else if (r.bottom < frame.bottom) dy = frame.bottom - r.bottom;
      m.postTranslate(dx, dy);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
      sd.onTouchEvent(e);
      if (sd.isInProgress()) return true;
      switch (e.getActionMasked()) {
        case MotionEvent.ACTION_DOWN: pid = e.getPointerId(0); lx = e.getX(); ly = e.getY(); break;
        case MotionEvent.ACTION_MOVE: {
          int i = e.findPointerIndex(pid);
          if (i < 0 || e.getPointerCount() > 1) { lx = e.getX(); ly = e.getY(); break; }
          m.postTranslate(e.getX(i) - lx, e.getY(i) - ly);
          lx = e.getX(i); ly = e.getY(i);
          fix();
          invalidate();
          break;
        }
        case MotionEvent.ACTION_POINTER_UP: case MotionEvent.ACTION_UP:
          pid = e.getPointerId(0); lx = e.getX(); ly = e.getY();
          break;
        default: break;
      }
      return true;
    }

    @Override protected void onDraw(Canvas c) {
      c.drawBitmap(bm, m, img);
      c.drawRect(0, 0, getWidth(), frame.top, dim);
      c.drawRect(0, frame.bottom, getWidth(), getHeight(), dim);
      c.drawRect(0, frame.top, frame.left, frame.bottom, dim);
      c.drawRect(frame.right, frame.top, getWidth(), frame.bottom, dim);
      c.drawRect(frame, line);
    }

    /** Çerçevenin içindeki bölümü w×h olarak üretir. */
    Bitmap render(int w, int h) {
      Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
      Matrix mm = new Matrix(m);
      mm.postTranslate(-frame.left, -frame.top);
      mm.postScale(w / frame.width(), h / frame.height());
      new Canvas(out).drawBitmap(bm, mm, img);
      return out;
    }
  }
}
