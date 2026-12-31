package tr.hizli.tv;

import android.view.KeyEvent;
import android.view.View;

interface Screen {
  void create();
  View root();
  void start();
  void stop();
  void destroy();
  /** Geri tuşunu kullandıysa true. */
  boolean onBack();
  /** Tuşu kullandıysa true. */
  boolean onKey(KeyEvent e);
}
