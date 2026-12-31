package tr.hizli.tv;

import android.app.Activity;
import android.os.Bundle;

/** Tarayıcı (telefon ve Android TV). Arayüz BrowserScreen içinde, Android Auto ile ortak. */
public class BrowserActivity extends Activity {
  BrowserScreen b;

  @Override protected void onCreate(Bundle s) {
    super.onCreate(s);
    b = new BrowserScreen(this, new ActivityHost(this), getIntent().getStringExtra("url"));
    b.create();
  }

  @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) { return b.onKey(e) || super.dispatchKeyEvent(e); }
  @Override public void onBackPressed() { if (!b.onBack()) super.onBackPressed(); }
  @Override protected void onPause() { super.onPause(); b.stop(); }
  @Override protected void onResume() { super.onResume(); b.start(); }
  @Override protected void onDestroy() { b.destroy(); super.onDestroy(); }
}
