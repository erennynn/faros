package tr.hizli.tv;

import android.app.Activity;
import android.os.Bundle;

/** Ana ekran (telefon ve Android TV). Arayüz HomeScreen içinde, Android Auto ile ortak. */
public class HomeActivity extends Activity {
  // Liste adresleri GitHub'daki derle.yml dosyasının en üstünden gelir (TV_URL, FILM_URL)
  static final String TV_URL = BuildConfig.TV_URL;
  static final String FILM_URL = BuildConfig.FILM_URL;
  static final String RADIO_URL = BuildConfig.RADIO_URL;

  HomeScreen home;
  @Override public void onBackPressed() { if (home == null || !home.onBack()) super.onBackPressed(); }

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    // Güncelleme bildiriminden gelindiyse kontrol süresi beklenmeden sorulur
    if (getIntent().getBooleanExtra("update", false)) getSharedPreferences("p", 0).edit().remove("upd_check").apply();
    home = new HomeScreen(this, new ActivityHost(this));
    home.create();
    // İki izin TEK istekte sorulur (ayrı ayrı istenince ikincisi sessizce iptal oluyordu)
    java.util.ArrayList<String> need = new java.util.ArrayList<>();
    if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED
        && VideoNotify.enabled(this))
      need.add("android.permission.POST_NOTIFICATIONS");
    // Araçta sesli komut için telefon mikrofonu izni (reddedilmediyse bir kere sorulur)
    if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED)
      need.add(android.Manifest.permission.ACCESS_FINE_LOCATION);
    if (checkSelfPermission("android.permission.RECORD_AUDIO") != android.content.pm.PackageManager.PERMISSION_GRANTED
        && !getSharedPreferences("p", 0).getBoolean("mic_asked2", false))
      need.add("android.permission.RECORD_AUDIO");
    if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 1);
    VideoNotify.schedule(this);
  }

  @Override public void onRequestPermissionsResult(int req, String[] p, int[] r) {
    super.onRequestPermissionsResult(req, p, r);
    for (String x : p) {
      if (x.equals("android.permission.RECORD_AUDIO")) getSharedPreferences("p", 0).edit().putBoolean("mic_asked2", true).apply();
    }
  }

  /** Telefonun ses tanıma ekranını açar; söylenen komut Voice sınıfında işlenir. */
  void voiceCommand() {
    try {
      startActivityForResult(new android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
          .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
          .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
          .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Örn: TV aç, radyo, YouTube"), 89);
    } catch (Exception e) {
      android.widget.Toast.makeText(this, "Bu telefonda sesle komut bulunamadı", android.widget.Toast.LENGTH_LONG).show();
    }
  }

  /** Galeriden resim seçtirir; resim küçültülüp uygulamanın içine kaydedilir. */
  void pickImage() {
    try {
      startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_GET_CONTENT).setType("image/*"), 77);
    } catch (Exception e) {
      android.widget.Toast.makeText(this, "Galeri açılamadı", android.widget.Toast.LENGTH_LONG).show();
    }
  }

  @Override protected void onActivityResult(int req, int res, android.content.Intent data) {
    super.onActivityResult(req, res, data);
    if (req == 89) {
      if (res != RESULT_OK || data == null) return;
      java.util.ArrayList<String> r = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
      if (r != null && !r.isEmpty()) Voice.handle(r.get(0), home.host, home);
      return;
    }
    if (req == 78) {
      if (res == RESULT_OK) {
        home.applyBackground();
        android.widget.Toast.makeText(this, "Arka plan değişti", android.widget.Toast.LENGTH_SHORT).show();
      }
      return;
    }
    if (req != 77 || res != RESULT_OK || data == null || data.getData() == null) return;
    final android.net.Uri uri = data.getData();
    new Thread(() -> {
      boolean ok = false;
      try {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (java.io.InputStream in = getContentResolver().openInputStream(uri)) { android.graphics.BitmapFactory.decodeStream(in, null, o); }
        int sample = 1;
        while (o.outWidth / sample > 2200 || o.outHeight / sample > 2200) sample *= 2;
        o = new android.graphics.BitmapFactory.Options();
        o.inSampleSize = sample;
        android.graphics.Bitmap bm;
        try (java.io.InputStream in = getContentResolver().openInputStream(uri)) { bm = android.graphics.BitmapFactory.decodeStream(in, null, o); }
        if (bm != null) {
          if (android.os.Build.VERSION.SDK_INT >= 24) {
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
              int ori = new android.media.ExifInterface(in).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
              int deg = ori == 6 ? 90 : ori == 3 ? 180 : ori == 8 ? 270 : 0;
              if (deg != 0) {
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.postRotate(deg);
                bm = android.graphics.Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true);
              }
            } catch (Exception ignored) {}
          }
          try (java.io.FileOutputStream out = new java.io.FileOutputStream(CropActivity.src(this))) {
            ok = bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out);
          }
        }
      } catch (Throwable ignored) {}
      final boolean done = ok;
      runOnUiThread(() -> {
        if (done) startActivityForResult(new android.content.Intent(this, CropActivity.class), 78);   // kırp / kaydır
        else android.widget.Toast.makeText(this, "Resim açılamadı", android.widget.Toast.LENGTH_LONG).show();
      });
    }).start();
  }

  @Override protected void onStart() { super.onStart(); home.start(); }
  @Override protected void onStop() { super.onStop(); home.stop(); }
  @Override protected void onDestroy() { home.destroy(); super.onDestroy(); }
}
