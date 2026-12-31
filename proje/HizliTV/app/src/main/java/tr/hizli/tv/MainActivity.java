package tr.hizli.tv;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;

/** Canlı TV / Filmler (telefon ve Android TV). Arayüz TvScreen içinde, Android Auto ile ortak. */
public class MainActivity extends Activity {
  TvScreen tv;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    tv = new TvScreen(this, new ActivityHost(this), getIntent().getStringExtra("mode"));
    tv.create();
  }

  @Override public boolean dispatchKeyEvent(KeyEvent e) { return tv.onKey(e) || super.dispatchKeyEvent(e); }
  @Override public void onBackPressed() { if (!tv.onBack()) super.onBackPressed(); }
  @Override protected void onStart() { super.onStart(); tv.start(); }
  @Override protected void onStop() { super.onStop(); tv.stop(); }
  @Override protected void onDestroy() { tv.destroy(); super.onDestroy(); }
}
