package tr.hizli.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

/** Telefon / Android TV tarafı: ekranlar bir Activity içinde çalışır. */
final class ActivityHost implements Host {
  final Activity a;

  ActivityHost(Activity a) { this.a = a; }

  @Override public void setContent(View v) { a.setContentView(v); }

  @Override public void post(Runnable r) { a.runOnUiThread(r); }

  @Override public void keepScreenOn() { a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }

  @Override public void fullscreen(boolean on) {
    a.getWindow().getDecorView().setSystemUiVisibility(on ? View.SYSTEM_UI_FLAG_FULLSCREEN
        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : 0);
  }

  @Override public void toast(String s) { Toast.makeText(a, s, Toast.LENGTH_LONG).show(); }

  @Override public void cast() {
    try { a.startActivity(new Intent(android.provider.Settings.ACTION_CAST_SETTINGS)); }
    catch (Exception e) { toast("Bu cihazda Cast ayarı açılamadı"); }
  }

  @Override public void pick(String title, String[] items, int selected, Pick cb) {
    AlertDialog.Builder b = new AlertDialog.Builder(a);
    if (title != null) b.setTitle(title);
    if (selected >= 0) b.setSingleChoiceItems(items, selected, (d, i) -> { cb.on(i); d.dismiss(); });
    else b.setItems(items, (d, i) -> cb.on(i));
    b.show();
  }

  @Override public boolean customKeyboard() { return false; }

  @Override public void prompt(String title, String initial, Text cb) {
    final android.widget.EditText et = new android.widget.EditText(a);
    et.setSingleLine();
    et.setText(initial == null ? "" : initial);
    et.setSelection(et.length());
    et.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
    final AlertDialog d = new AlertDialog.Builder(a).setTitle(title).setView(et)
        .setPositiveButton("Ara", (x, i) -> cb.on(et.getText().toString()))
        .setNegativeButton("İptal", null).create();
    et.setOnEditorActionListener((v, id, ev) -> { cb.on(et.getText().toString()); d.dismiss(); return true; });
    if (d.getWindow() != null) d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
    d.show();
  }

  @Override public void open(String screen) {
    // Başka uygulama ekranına geçerken eski yayın kapanır
    if (a instanceof MainActivity && ((MainActivity) a).tv != null) ((MainActivity) a).tv.park();
    else if (a instanceof MediaActivity && ((MediaActivity) a).m != null) ((MediaActivity) a).m.park();
    if ("youtube".equals(screen) || "music".equals(screen))
      a.startActivity(new Intent(a, YouTubeActivity.class).putExtra("screen", screen));
    else if (screen.startsWith("web:"))
      a.startActivity(new Intent(a, BrowserActivity.class).putExtra("url", screen.substring(4)));
    else if (screen.startsWith("ytvideo:"))
      a.startActivity(new Intent(a, YouTubeActivity.class).putExtra("url", "https://m.youtube.com/watch?v=" + screen.substring(8)));
    else if ("browser".equals(screen)) a.startActivity(new Intent(a, BrowserActivity.class));
    else if ("mirror".equals(screen)) a.startActivity(new Intent(a, MirrorActivity.class));
    else if ("media".equals(screen)) a.startActivity(new Intent(a, MediaActivity.class));
    else if ("bein".equals(screen)) a.startActivity(new Intent(a, BrowserActivity.class).putExtra("url", BrowserScreen.BEIN));
    else if ("tod".equals(screen)) a.startActivity(new Intent(a, BrowserActivity.class).putExtra("url", BrowserScreen.TOD));
    else a.startActivity(new Intent(a, MainActivity.class).putExtra("mode", screen));
  }

  @Override public void leave() { a.finish(); }

  @Override public void home() {
    a.startActivity(new Intent(a, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
  }

  @Override public void voice() {
    if (a instanceof HomeActivity) ((HomeActivity) a).voiceCommand();
    else if (a instanceof YouTubeActivity) ((YouTubeActivity) a).voiceSearch();
    else toast("Sesli komut için ana ekrana dönün");
  }
}
