package tr.hizli.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * IPTV sekmesi: kullanıcının kendi listeleri. Kaydedilen listeler telefonda ve Android Auto'da ortaktır.
 * Desteklenen: M3U / M3U8 liste linki, Xtream Codes hesabı, tek yayın linki (m3u8, mpd, ts, mp4, rtmp, rtsp…).
 * Seçilen liste "iptv" ekranında (TvScreen) açılır.
 */
final class IptvMenu {
  static final String KEY_LISTS = "iptv_lists", KEY_CUR = "iptv_cur", KEY_CUR_NAME = "iptv_cur_name";

  static final class Item {
    final String name, url;
    Item(String n, String u) { name = n; url = u; }
  }

  static SharedPreferences prefs(Context c) { return c.getSharedPreferences("p", 0); }

  static List<Item> load(Context c) {
    List<Item> out = new ArrayList<>();
    try {
      JSONArray a = new JSONArray(prefs(c).getString(KEY_LISTS, "[]"));
      for (int i = 0; i < a.length(); i++) {
        JSONObject o = a.getJSONObject(i);
        out.add(new Item(o.getString("n"), o.getString("u")));
      }
    } catch (Exception ignored) {}
    return out;
  }

  static void save(Context c, List<Item> items) {
    JSONArray a = new JSONArray();
    try {
      for (Item it : items) a.put(new JSONObject().put("n", it.name).put("u", it.url));
    } catch (Exception ignored) {}
    prefs(c).edit().putString(KEY_LISTS, a.toString()).apply();
  }

  /** Ana ekrandaki IPTV kutusuna basınca açılan menü. */
  static void open(Context c, Host host) {
    final List<Item> items = load(c);
    List<String> names = new ArrayList<>();
    for (Item it : items) names.add("▶ " + it.name);
    final int add = names.size();
    names.add("➕ M3U / yayın linki ekle");
    names.add("➕ Xtream Codes hesabı ekle");
    if (!items.isEmpty()) names.add("🗑 Liste sil");
    host.pick("IPTV Player", names.toArray(new String[0]), -1, i -> {
      if (i < add) play(c, host, items.get(i));
      else if (i == add) addLink(c, host);
      else if (i == add + 1) addXtream(c, host);
      else remove(c, host);
    });
  }

  static void play(Context c, Host host, Item it) {
    prefs(c).edit().putString(KEY_CUR, it.url).putString(KEY_CUR_NAME, it.name).apply();
    host.open("iptv");
  }

  static void addLink(Context c, Host host) {
    host.prompt("Liste veya yayın linki (http://…)", "http://", u -> {
      final String url = u.trim();
      if (!valid(url)) { host.toast("Geçerli bir link girin (http://, https://, rtmp://, rtsp://…)"); return; }
      host.prompt("Liste adı", guessName(url), n -> {
        String name = n.trim().isEmpty() ? guessName(url) : n.trim();
        Item it = new Item(name, url);
        List<Item> all = load(c);
        all.add(it);
        save(c, all);
        play(c, host, it);
      });
    });
  }

  static void addXtream(Context c, Host host) {
    host.prompt("Sunucu adresi (http://alanadi:port)", "http://", s -> {
      final String raw = s.trim();
      // Sağlayıcının verdiği tam get.php linki yapıştırıldıysa kullanıcı adı ve şifre sorulmaz
      Xtream.Account full = Xtream.parse(raw.contains("http") ? raw.substring(raw.toLowerCase(java.util.Locale.ROOT).lastIndexOf("http")) : raw);
      if (full != null) { saveXtream(c, host, full.base, full.user, full.pass); return; }
      final String srv = Xtream.server(raw);
      if (srv.length() < 12) { host.toast("Sunucu adresi geçersiz"); return; }
      host.prompt("Kullanıcı adı", "", user -> host.prompt("Şifre", "", pass ->
          saveXtream(c, host, srv, user.trim(), pass.trim())));
    });
  }

  /** Hesabı önce kontrol eder: şifre yanlışsa kaydetmez ve nedenini söyler. */
  static void saveXtream(Context c, Host host, String srv, String user, String pass) {
    final Xtream.Account a = new Xtream.Account();
    a.base = srv; a.user = user; a.pass = pass;
    host.toast("Hesap kontrol ediliyor…");
    new Thread(() -> {
      String info = null, err = null;
      try { info = Xtream.login(a); }
      catch (Exception e) { err = e.getMessage() == null ? "Xtream: giriş yapılamadı" : e.getMessage(); }
      final String fi = info, fe = err;
      host.post(() -> {
        if (fe != null && !fe.contains("ulaşılamadı")) { host.toast(fe.replace("Xtream: ", "Hesap açılamadı: ")); return; }
        String url = srv + "/get.php?username=" + Uri.encode(user) + "&password=" + Uri.encode(pass) + "&type=m3u_plus&output=ts";
        Item it = new Item(guessName(srv) + " (" + user + ")", url);
        List<Item> all = load(c);
        all.add(it);
        save(c, all);
        if (fi != null) host.toast(fi);
        play(c, host, it);
      });
    }).start();
  }

  static void remove(Context c, Host host) {
    final List<Item> items = load(c);
    String[] names = new String[items.size()];
    for (int i = 0; i < names.length; i++) names[i] = items.get(i).name;
    host.pick("Silinecek liste", names, -1, i -> {
      Item gone = items.remove(i);
      save(c, items);
      if (gone.url.equals(prefs(c).getString(KEY_CUR, ""))) prefs(c).edit().remove(KEY_CUR).apply();
      host.toast(gone.name + " silindi");
    });
  }

  static boolean valid(String u) {
    String l = u.toLowerCase(java.util.Locale.ROOT);
    return (l.startsWith("http://") || l.startsWith("https://") || l.startsWith("rtmp://") || l.startsWith("rtmps://")
        || l.startsWith("rtsp://") || l.startsWith("udp://")) && l.length() > 10;
  }

  static String guessName(String url) {
    try {
      String h = Uri.parse(url).getHost();
      if (h != null && !h.isEmpty()) return h.startsWith("www.") ? h.substring(4) : h;
    } catch (Exception ignored) {}
    return "Liste";
  }
}
