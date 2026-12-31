package tr.hizli.tv;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Xtream Codes hesapları. Birçok sağlayıcı get.php listesini kapatıp sadece player_api.php'ye izin verir;
 * bu yüzden giriş ve kanal listesi önce API üzerinden alınır.
 */
final class Xtream {
  private Xtream() {}

  static final class Account {
    String base, user, pass;
  }

  /** "http://alan:port", "http://alan:port/c/", "http://alan:port/get.php?username=…" gibi girişlerden sunucu adresini çıkarır. */
  static String server(String in) {
    String s = in == null ? "" : in.trim();
    // "http://" yazılı alana tam adres yapıştırılırsa son http'den başla
    int a = Math.max(s.toLowerCase(Locale.ROOT).lastIndexOf("http://"), s.toLowerCase(Locale.ROOT).lastIndexOf("https://"));
    if (a > 0) s = s.substring(a);
    if (!s.toLowerCase(Locale.ROOT).startsWith("http://") && !s.toLowerCase(Locale.ROOT).startsWith("https://")) s = "http://" + s;
    try {
      Uri u = Uri.parse(s);
      if (u.getHost() == null) return "";
      return u.getScheme() + "://" + u.getEncodedAuthority();
    } catch (Exception e) {
      return "";
    }
  }

  /** Kayıtlı get.php adresinden sunucu, kullanıcı ve şifreyi çıkarır; Xtream adresi değilse null. */
  static Account parse(String url) {
    try {
      if (url == null || !url.contains("/get.php")) return null;
      Uri u = Uri.parse(url);
      String user = u.getQueryParameter("username"), pass = u.getQueryParameter("password");
      if (user == null || pass == null || u.getHost() == null) return null;
      Account a = new Account();
      String p = u.getPath() == null ? "" : u.getPath();
      int i = p.indexOf("/get.php");
      a.base = u.getScheme() + "://" + u.getEncodedAuthority() + (i > 0 ? p.substring(0, i) : "");
      a.user = user;
      a.pass = pass;
      return a;
    } catch (Exception e) {
      return null;
    }
  }

  static String api(Account a, String action) {
    return a.base + "/player_api.php?username=" + Uri.encode(a.user) + "&password=" + Uri.encode(a.pass)
        + (action == null ? "" : "&action=" + action);
  }

  static String get(String url) throws Exception {
    try { return Playlist.download(url, Playlist.VLC_UA); }
    catch (Exception e) { return Playlist.download(url, Playlist.UA); }
  }

  /** player_api.php eylemi (liste) çağırır. */
  static JSONArray arr(Account a, String action) throws Exception {
    return new JSONArray(get(api(a, action)));
  }

  /** Giriş denemesi. Başarılıysa kısa bir hesap özeti, değilse "Xtream: …" mesajlı hata verir. */
  static String login(Account a) throws Exception {
    String body;
    try { body = get(api(a, null)); }
    catch (Exception e) {
      String m = e.getMessage() == null ? "" : e.getMessage();
      if (m.startsWith("HTTP")) throw new Exception("Xtream: sunucu cevap vermedi (" + m + ")");
      throw new Exception("Xtream: sunucuya ulaşılamadı. Adres ve port doğru mu?");
    }
    JSONObject j;
    try { j = new JSONObject(body.trim()); }
    catch (Exception e) { throw new Exception("Xtream: sunucu geçerli bir Xtream cevabı vermedi. Adres doğru mu?"); }
    JSONObject ui = j.optJSONObject("user_info");
    if (ui == null) throw new Exception("Xtream: kullanıcı adı ya da şifre yanlış");
    String auth = String.valueOf(ui.opt("auth"));
    if (!auth.equals("1") && !auth.equalsIgnoreCase("true")) throw new Exception("Xtream: kullanıcı adı ya da şifre yanlış");
    String status = ui.optString("status", "");
    if (!status.isEmpty() && !status.equalsIgnoreCase("Active")) throw new Exception("Xtream: hesap " + status.toLowerCase(Locale.ROOT) + " görünüyor");
    String exp = "";
    try {
      long t = Long.parseLong(ui.optString("exp_date", ""));
      if (t > 0) exp = " · bitiş: " + new SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(new Date(t * 1000));
    } catch (Exception ignored) {}
    return "Giriş başarılı" + exp;
  }

  /** stream() satır geri çağrısı: false dönerse okuma durur. */
  interface Row { boolean on(String[] v) throws Exception; }

  private static java.io.InputStream openAny(String url) throws Exception {
    try { return Playlist.open(url, Playlist.VLC_UA); }
    catch (Exception e) { return Playlist.open(url, Playlist.UA); }
  }

  /**
   * Büyük JSON dizisini (kanal / film listesi) belleğe topyekûn almadan, nesne nesne okur.
   * Sadece istenen alanlar (keys) alınır; en fazla max satır işlenir.
   */
  static void stream(String url, String[] keys, int max, Row cb) throws Exception {
    java.io.InputStream in = openAny(url);
    try (android.util.JsonReader r = new android.util.JsonReader(
        new java.io.InputStreamReader(new java.io.BufferedInputStream(in, 32768), "UTF-8"))) {
      if (r.peek() != android.util.JsonToken.BEGIN_ARRAY) throw new Exception("Xtream: geçersiz cevap");
      r.beginArray();
      int n = 0;
      while (n < max && r.hasNext()) {
        if (r.peek() != android.util.JsonToken.BEGIN_OBJECT) { r.skipValue(); continue; }
        String[] v = new String[keys.length];
        java.util.Arrays.fill(v, "");
        r.beginObject();
        while (r.hasNext()) {
          String k = r.nextName();
          int idx = -1;
          for (int i = 0; i < keys.length; i++) if (keys[i].equals(k)) { idx = i; break; }
          android.util.JsonToken t = r.peek();
          if (idx >= 0 && (t == android.util.JsonToken.STRING || t == android.util.JsonToken.NUMBER)) v[idx] = r.nextString();
          else r.skipValue();
        }
        r.endObject();
        n++;
        if (!cb.on(v)) break;
      }
    }
  }

  /** Canlı kanalları API'den akış halinde okuyup doğrudan M3U dosyasına yazar (RAM'de büyük liste tutulmaz). */
  static void m3uTo(Account a, java.io.File out) throws Exception {
    login(a);
    final Map<String, String> cats = new HashMap<>();
    try {
      stream(api(a, "get_live_categories"), new String[]{"category_id", "category_name"}, 5000, v -> { cats.put(v[0], v[1]); return true; });
    } catch (Exception ignored) {}
    final int[] count = {0};
    try (java.io.Writer w = new java.io.BufferedWriter(new java.io.OutputStreamWriter(new java.io.FileOutputStream(out), "UTF-8"), 65536)) {
      w.write("#EXTM3U\n");
      stream(api(a, "get_live_streams"), new String[]{"stream_id", "name", "category_id", "stream_icon"}, Playlist.MAX, v -> {
        String id = v[0];
        if (id.isEmpty()) return true;
        String name = (v[1].isEmpty() ? id : v[1]).replace(',', ' ').replace('\n', ' ').replace('\r', ' ');
        String group = cats.get(v[2]);
        w.write("#EXTINF:-1");
        if (v[3].startsWith("http")) w.write(" tvg-logo=\"" + v[3].replace('"', ' ').replace('\n', ' ') + "\"");
        if (group != null) w.write(" group-title=\"" + group.replace('"', ' ').replace('\n', ' ') + "\"");
        w.write("," + name + "\n");
        w.write(a.base + "/live/" + Uri.encode(a.user) + "/" + Uri.encode(a.pass) + "/" + id + ".ts\n");
        count[0]++;
        return true;
      });
    } catch (Exception e) {
      if (e.getMessage() != null && e.getMessage().startsWith("Xtream:") && !e.getMessage().contains("geçersiz cevap")) throw e;
      throw new Exception("Xtream: kanal listesi alınamadı");
    }
    if (count[0] == 0) throw new Exception("Xtream: hesapta canlı kanal yok");
  }
}
