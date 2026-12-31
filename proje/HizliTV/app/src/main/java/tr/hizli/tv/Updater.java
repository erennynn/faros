package tr.hizli.tv;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Uygulama içi güncelleme. GitHub'daki son sürümü kontrol eder; yeniyse FarOs-Player.apk'yı indirip
 * FarOs Kurulum uygulamasına verir. Kurulum, Android Auto'nun kabul edeceği şekilde günceller.
 * Repo adı derleme sırasında GitHub'dan gelir (BuildConfig.UPDATE_REPO); boşsa kontrol yapılmaz.
 */
final class Updater {
  static final String KURULUM_PKG = "tr.hizli.kurulum";
  static final long EVERY_MS = 3 * 60 * 60 * 1000L;   // otomatik kontrol en fazla 3 saatte bir

  static final class Release {
    int code;
    String name = "", playerUrl, kurulumUrl;
  }

  /** manual=false: ana ekran açılınca sessiz kontrol. manual=true: Ayarlar'dan kontrol. */
  static void check(Context c, Host host, boolean manual) {
    final String repo = BuildConfig.UPDATE_REPO;
    if (repo.isEmpty()) {
      if (manual) host.toast("Bu sürümde güncelleme kontrolü yok");
      return;
    }
    SharedPreferences p = c.getSharedPreferences("p", 0);
    long now = System.currentTimeMillis();
    if (!manual && now - p.getLong("upd_check", 0) < EVERY_MS) return;
    if (manual) host.toast("Güncelleme kontrol ediliyor…");
    new Thread(() -> {
      Release r = null;
      try { r = latest(repo); } catch (Exception ignored) {}
      final Release rel = r;
      host.post(() -> {
        if (rel == null) {
          if (manual) host.toast("Güncelleme kontrol edilemedi. İnternet bağlantısını kontrol edin.");
          return;
        }
        p.edit().putLong("upd_check", now).apply();
        if (rel.code <= BuildConfig.VERSION_CODE || rel.playerUrl == null) {
          if (manual) host.toast("En son sürümü kullanıyorsunuz (" + BuildConfig.VERSION_NAME + ")");
          return;
        }
        // Araç ekranında kurulum yapılamaz: sadece haber ver
        if (host.customKeyboard()) {
          host.toast("Yeni sürüm var: " + rel.name + ". Telefondan güncelleyin.");
          return;
        }
        host.pick("Yeni sürüm var: " + rel.name, new String[]{"Şimdi güncelle", "Sonra"}, -1, i -> {
          if (i == 0) download(c, host, rel);
        });
      });
    }).start();
  }

  static Release latest(String repo) throws Exception {
    HttpURLConnection con = (HttpURLConnection) new URL("https://api.github.com/repos/" + repo + "/releases/latest").openConnection();
    con.setRequestProperty("Accept", "application/vnd.github+json");
    con.setRequestProperty("User-Agent", "FarOsPlayer");
    con.setConnectTimeout(10000);
    con.setReadTimeout(15000);
    try {
      if (con.getResponseCode() != 200) return null;
      String body;
      try (InputStream in = con.getInputStream()) { body = read(in); }
      JSONObject o = new JSONObject(body);
      Release r = new Release();
      String tag = o.optString("tag_name", "");
      String digits = tag.replaceAll("[^0-9]", "");
      if (digits.isEmpty()) return null;
      r.code = Integer.parseInt(digits);
      r.name = "1.0." + r.code;
      JSONArray assets = o.optJSONArray("assets");
      if (assets != null) for (int i = 0; i < assets.length(); i++) {
        JSONObject a = assets.getJSONObject(i);
        String n = a.optString("name"), u = a.optString("browser_download_url");
        if ("FarOs-Player.apk".equals(n)) r.playerUrl = u;
        if ("FarOs-Kurulum.apk".equals(n)) r.kurulumUrl = u;
      }
      return r;
    } finally {
      con.disconnect();
    }
  }

  static void download(Context c, Host host, Release r) {
    host.toast("Güncelleme indiriliyor…");
    new Thread(() -> {
      File dir = new File(c.getCacheDir(), "upd");
      dir.mkdirs();
      File f = new File(dir, "FarOs-Player.apk");
      boolean ok = false;
      try {
        HttpURLConnection con = (HttpURLConnection) new URL(r.playerUrl).openConnection();
        con.setRequestProperty("User-Agent", "FarOsPlayer");
        con.setInstanceFollowRedirects(true);
        con.setConnectTimeout(15000);
        con.setReadTimeout(30000);
        try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(f)) {
          byte[] buf = new byte[64 * 1024];
          int n;
          while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
          con.disconnect();
        }
        ok = f.length() > 100_000;
      } catch (Exception ignored) {}
      final boolean done = ok;
      host.post(() -> {
        if (!done) { host.toast("Güncelleme indirilemedi. Tekrar deneyin."); return; }
        openInstaller(c, host, f, r);
      });
    }).start();
  }

  /** İndirilen APK'yı FarOs Kurulum'a verir; kurulum uygulaması yoksa onun indirme sayfasını açar. */
  static void openInstaller(Context c, Host host, File f, Release r) {
    Uri uri = androidx.core.content.FileProvider.getUriForFile(c, c.getPackageName() + ".files", f);
    Intent i = new Intent(Intent.ACTION_VIEW)
        .setClassName(KURULUM_PKG, KURULUM_PKG + ".MainActivity")
        .setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
    try {
      c.startActivity(i);
      host.toast("Açılan ekranda GÜNCELLE'ye dokunun");
    } catch (ActivityNotFoundException e) {
      host.toast("Önce FarOs Kurulum'u indirip kurun");
      if (r.kurulumUrl != null) try {
        c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(r.kurulumUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      } catch (Exception ignored) {}
    }
  }

  static String read(InputStream in) throws Exception {
    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
    byte[] b = new byte[8192];
    int n;
    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
    return bo.toString("UTF-8");
  }
}
