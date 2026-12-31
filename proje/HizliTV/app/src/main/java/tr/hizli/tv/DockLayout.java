package tr.hizli.tv;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.LinearLayout;

/** Dokunuşları haber veren düzen: düğme şeridi kenara çekilmeden önce son dokunuşu bilmek için. */
final class DockLayout extends LinearLayout {
  Runnable onTouch;

  DockLayout(Context c) { super(c); }

  @Override public boolean dispatchTouchEvent(MotionEvent e) {
    if (onTouch != null) onTouch.run();
    return super.dispatchTouchEvent(e);
  }
}
