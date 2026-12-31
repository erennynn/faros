package tr.hizli.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Radyo istasyonlarının kendi logolarını açık veri tabanı radio-browser.info'dan bulur.
 * Liste 7 gün önbellekte tutulur. Logosu bulunamayan istasyonun kartında adı yazar.
 */
final class LogoFinder {
  private LogoFinder() {}

  static final String[] SERVERS = {"de1", "de2", "all"};

  /** Arka planda çağrılır. Anahtar: yayın adresi ya da sadeleştirilmiş istasyon adı. */
  static Map<String, String> load(Context c) {
    File f = new File(c.getCacheDir(), "radio_logos.json");
    String json = Playlist.readCache(f);
    if (json == null || System.currentTimeMillis() - f.lastModified() > 7L * 24 * 60 * 60 * 1000) {
      for (String s : SERVERS) {
        try {
          String fresh = Playlist.download("https://" + s + ".api.radio-browser.info/json/stations/bycountrycodeexact/TR?hidebroken=true&order=votes&reverse=true");
          new JSONArray(fresh);   // geçerli mi
          Playlist.writeCache(f, fresh);
          json = fresh;
          break;
        } catch (Exception ignored) {}
      }
    }
    Map<String, String> m = new HashMap<>();
    if (json == null) return m;
    try {
      JSONArray a = new JSONArray(json);
      for (int i = 0; i < a.length(); i++) {
        JSONObject o = a.getJSONObject(i);
        String logo = o.optString("favicon", "");
        if (!logo.startsWith("http") || logo.endsWith(".svg") || logo.endsWith(".ico")) continue;
        // oy sırasına göre geldiği için ilk kayıt kalır
        for (String k : new String[]{o.optString("url"), o.optString("url_resolved"), key(o.optString("name"))})
          if (!k.isEmpty() && !m.containsKey(k)) m.put(k, logo);
      }
    } catch (Exception ignored) {}
    return m;
  }

  static String key(String name) {
    return Voice.norm(name).replace(" ", "");
  }

  static void apply(List<TvScreen.Ch> list, Map<String, String> m) {
    for (TvScreen.Ch ch : list) {
      if (!ch.logo.isEmpty()) continue;
      String logo = m.get(ch.url);
      if (logo == null) logo = m.get(key(ch.name));
      if (logo != null) ch.logo = logo;
    }
  }
}
