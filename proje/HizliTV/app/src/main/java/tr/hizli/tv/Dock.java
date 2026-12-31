package tr.hizli.tv;

import android.os.Handler;
import android.os.Looper;
import android.view.View;

/** Düğme şeridini 5 saniye dokunulmayınca kenara çeker, yerine küçük bir tutamaç bırakır. Tutamağa basınca şerit geri gelir. */
final class Dock {
  static final long DELAY = 5000;

  private final DockLayout bar;
  private final View handle;
  private final boolean right;
  private final Handler h = new Handler(Looper.getMainLooper());
  private final Runnable hide = new Runnable() { @Override public void run() { dock(); } };
  private int width;

  Dock(DockLayout bar, View handle, boolean right) {
    this.bar = bar;
    this.handle = handle;
    this.right = right;
    bar.onTouch = new Runnable() { @Override public void run() { poke(); } };
    handle.setVisibility(View.GONE);
    handle.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { undock(); } });
    poke();
  }

  void poke() {
    h.removeCallbacks(hide);
    if (bar.getVisibility() == View.VISIBLE) h.postDelayed(hide, DELAY);
  }

  void dock() {
    if (bar.getVisibility() != View.VISIBLE) return;
    width = Math.max(bar.getWidth(), 1);
    bar.animate().cancel();
    bar.animate().translationX(right ? width : -width).alpha(0f).setDuration(220)
        .withEndAction(new Runnable() {
          @Override public void run() {
            bar.setVisibility(View.GONE);
            handle.setVisibility(View.VISIBLE);
          }
        }).start();
  }

  void undock() {
    handle.setVisibility(View.GONE);
    bar.animate().cancel();
    bar.setTranslationX(right ? width : -width);
    bar.setAlpha(0f);
    bar.setVisibility(View.VISIBLE);
    bar.animate().translationX(0).alpha(0.9f).setDuration(220).start();
    poke();
  }

  void stop() { h.removeCallbacksAndMessages(null); }
}
