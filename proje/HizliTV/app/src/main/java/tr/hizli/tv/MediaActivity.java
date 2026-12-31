package tr.hizli.tv;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;

/** Telefondaki müzik ve videoları çalar. Tüm medya için izin ister, izin vermeyen "＋" ile dosya seçebilir. */
public class MediaActivity extends Activity {
  static final int REQ_PERM = 5, REQ_PICK = 7;
  MediaScreen m;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    m = new MediaScreen(this, new ActivityHost(this));
    m.permReq = this::askPerm;
    m.picker = this::pick;
    m.create();
    // izin başta istenmez; "Tüm medya" yazısına dokunulunca (veya araçtan yönlendirilince) istenir
    if (getIntent().getBooleanExtra("askperm", false)) askPerm();
  }

  String[] perms() {
    return Build.VERSION.SDK_INT >= 33
        ? new String[]{Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO}
        : new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
  }

  boolean allowed() {
    for (String p : perms()) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
    return true;
  }

  void askPerm() {
    if (allowed()) { m.reload(); return; }
    requestPermissions(perms(), REQ_PERM);
  }

  void pick() {
    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
    i.addCategory(Intent.CATEGORY_OPENABLE);
    i.setType("*/*");
    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "video/*"});
    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
    startActivityForResult(i, REQ_PICK);
  }

  @Override protected void onActivityResult(int req, int res, Intent data) {
    super.onActivityResult(req, res, data);
    if (req == REQ_PICK && res == RESULT_OK) m.addUris(data);
  }

  @Override public void onRequestPermissionsResult(int req, String[] p, int[] r) {
    super.onRequestPermissionsResult(req, p, r);
    m.reload();
    // "Bir daha sorma" seçilmişse sistem pencere göstermez: uygulama ayarlarına yönlendir
    if (!allowed() && req == REQ_PERM && !shouldShowRequestPermissionRationale(perms()[0])) {
      try {
        startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getPackageName())));
        android.widget.Toast.makeText(this, "İzinler > Müzik ve ses / Video (veya Fotoğraf ve video) izni verin", android.widget.Toast.LENGTH_LONG).show();
      } catch (Exception ignored) {}
    }
  }

  @Override public boolean dispatchKeyEvent(KeyEvent e) { return m.onKey(e) || super.dispatchKeyEvent(e); }
  @Override public void onBackPressed() { if (!m.onBack()) super.onBackPressed(); }
  @Override protected void onStart() { super.onStart(); m.start(); }
  @Override protected void onStop() { super.onStop(); m.stop(); }
  @Override protected void onDestroy() { m.destroy(); super.onDestroy(); }
}
