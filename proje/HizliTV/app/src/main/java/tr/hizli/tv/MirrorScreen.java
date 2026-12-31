package tr.hizli.tv;

import android.content.Context;
import android.content.ContextWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Araçtaki yansıtma ekranı: telefonun görüntüsü tam ekran, tuşsuz. */
class MirrorScreen extends ContextWrapper implements Screen {
  final Host host;
  FrameLayout root;
  TextView hint;
  final Runnable refresh = () -> hint.setVisibility(ScreenShare.running() ? View.GONE : View.VISIBLE);

  MirrorScreen(Context base, Host host) {
    super(base);
    this.host = host;
  }

  @Override public void create() {
    host.keepScreenOn();
    root = new FrameLayout(this);
    root.setBackgroundColor(0xFF000000);
    SurfaceView view = new SurfaceView(this);
    view.getHolder().addCallback(new SurfaceHolder.Callback() {
      @Override public void surfaceCreated(SurfaceHolder s) {}
      @Override public void surfaceChanged(SurfaceHolder s, int f, int w, int h) {
        ScreenShare.setSurface(s.getSurface(), w, h, getResources().getDisplayMetrics().densityDpi);
      }
      @Override public void surfaceDestroyed(SurfaceHolder s) { ScreenShare.setSurface(null, 0, 0, 0); }
    });
    root.addView(view, new FrameLayout.LayoutParams(-1, -1));
    hint = new TextView(this);
    hint.setText("Telefonda FarOs Player'ı aç:\nEkran Yansıt → Başlat");
    hint.setTextColor(0xFFFFFFFF);
    hint.setTextSize(22);
    hint.setGravity(Gravity.CENTER);
    root.addView(hint, new FrameLayout.LayoutParams(-1, -1));
    host.setContent(root);
    ScreenShare.watchers.add(refresh);
    refresh.run();
  }

  @Override public View root() { return root; }
  @Override public void start() { refresh.run(); }
  @Override public void stop() {}
  @Override public void destroy() { ScreenShare.watchers.remove(refresh); }
  @Override public boolean onBack() { return false; }
  @Override public boolean onKey(KeyEvent e) { return false; }
}
