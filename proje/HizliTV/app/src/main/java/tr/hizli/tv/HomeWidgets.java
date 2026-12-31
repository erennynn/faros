package tr.hizli.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Locale;

/**
 * Ana ekrandaki saat (2x2 hücre) ve hava durumu (2x1 hücre) kutuları. Konumları HomeScreen'de ızgara hücresi
 * olarak tutulur; taşınabilir ve gizlenebilir. Hava: open-meteo (anahtarsız).
 */
final class HomeWidgets {
  private HomeWidgets() {}

  private static boolean loading;
  private static TextView icon, temp, place;

  static void add(HomeScreen hs, FrameLayout grid) {
    Context c = hs;
    Host host = hs.host;
    float d = c.getResources().getDisplayMetrics().density;
    int gap = (int) (8 * d);
    icon = null;
    temp = null;
    place = null;

    int[] cp = hs.wpos.get(HomeScreen.CLOCK);
    if (cp != null) {
      int[] s = HomeScreen.wsize(HomeScreen.CLOCK);
      int w = (int) (s[0] * hs.cellW) - gap, h = (int) (s[1] * hs.cellH) - gap;
      LinearLayout clock = box(c, d);
      TextClock time = new TextClock(c);
      time.setFormat12Hour("HH:mm");
      time.setFormat24Hour("HH:mm");
      time.setTextColor(0xFFFFFFFF);
      time.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
      time.setTextSize(0, Math.min(h * 0.40f, w * 0.34f));
      time.setIncludeFontPadding(false);
      TextClock date = new TextClock(c);
      date.setFormat12Hour("d MMMM, EEEE");
      date.setFormat24Hour("d MMMM, EEEE");
      date.setTextColor(0xCCFFFFFF);
      date.setTextSize(0, Math.min(h * 0.10f, w * 0.085f));
      clock.addView(time, new LinearLayout.LayoutParams(-2, -2));
      clock.addView(date, new LinearLayout.LayoutParams(-2, -2));
      wire(hs, clock, HomeScreen.CLOCK);
      place(grid, clock, w, h, (int) (cp[0] * hs.cellW + gap / 2f), (int) (cp[1] * hs.cellH + gap / 2f));
    }

    int[] wp = hs.wpos.get(HomeScreen.WEATHER);
    if (wp != null) {
      int[] s = HomeScreen.wsize(HomeScreen.WEATHER);
      int w = (int) (s[0] * hs.cellW) - gap, h = (int) (s[1] * hs.cellH) - gap;
      LinearLayout weather = box(c, d);
      weather.setOrientation(LinearLayout.HORIZONTAL);
      icon = text(c, h * 0.45f, 0xFFFFFFFF);
      temp = text(c, h * 0.42f, 0xFFFFFFFF);
      place = text(c, h * 0.18f, 0xCCFFFFFF);
      place.setMaxLines(2);
      weather.addView(icon);
      temp.setPadding(gap, 0, gap, 0);
      weather.addView(temp);
      weather.addView(place);
      wire(hs, weather, HomeScreen.WEATHER);
      place(grid, weather, w, h, (int) (wp[0] * hs.cellW + gap / 2f), (int) (wp[1] * hs.cellH + gap / 2f));
    }
    refresh(c, host);
  }

  /** Dokununca "Ana ekranı düzenle" düğmesi çıkar, basılı tutunca taşıma menüsü açılır. */
  private static void wire(HomeScreen hs, LinearLayout box, String name) {
    box.setClickable(true);
    box.setFocusable(true);
    box.setOnClickListener(v -> { if (hs.moving == null) hs.showEditButton(); });
    box.setOnLongClickListener(v -> { if (hs.moving == null) hs.moveMenu(name); return true; });
    if (name.equals(hs.moving)) box.setAlpha(0.55f);
  }

  private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("p", 0); }

  static String city(Context c) { return prefs(c).getString("wx_city", "İstanbul"); }

  /** Hava durumu şehrini sorar (telefonda klavye, araçta ekran klavyesi). */
  static void cityPrompt(Context c, Host host) {
    host.prompt("Hava durumu: şehir", city(c), s -> {
      if (s.trim().isEmpty()) return;
      prefs(c).edit().putString("wx_city", s.trim()).remove("wx_time").apply();
      refresh(c, host);
    });
  }

  private static LinearLayout box(Context c, float d) {
    LinearLayout l = new LinearLayout(c);
    l.setOrientation(LinearLayout.VERTICAL);
    l.setGravity(Gravity.CENTER);
    GradientDrawable g = new GradientDrawable();
    g.setColor(0x66000000);
    g.setStroke((int) d, 0x33FFFFFF);
    g.setCornerRadius(22 * d);
    l.setBackground(g);
    return l;
  }

  private static TextView text(Context c, float px, int color) {
    TextView t = new TextView(c);
    t.setTextSize(0, px);
    t.setTextColor(color);
    return t;
  }

  private static void place(FrameLayout grid, LinearLayout v, int w, int h, int left, int top) {
    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, Gravity.TOP | Gravity.START);
    lp.leftMargin = left;
    lp.topMargin = top;
    grid.addView(v, lp);
  }

  private static void show(Context c) {
    SharedPreferences p = prefs(c);
    if (icon == null) return;
    int code = p.getInt("wx_code", -1);
    boolean day = p.getBoolean("wx_day", true);
    String s = code < 0 ? "–" : code == 0 ? (day ? "☀️" : "🌙") : code <= 2 ? (day ? "⛅" : "☁️") : code == 3 ? "☁️"
        : code <= 48 ? "🌫️" : code <= 67 ? "🌧️" : code <= 77 ? "❄️" : code <= 82 ? "🌧️" : code <= 86 ? "❄️" : "⛈️";
    icon.setText(s);
    temp.setText(code < 0 ? "--°" : Math.round(p.getFloat("wx_temp", 0)) + "°");
    place.setText(city(c));
  }

  /** En fazla 30 dakikada bir yenilenir. Hava durumu kutusu gizliyse hiç ağa çıkmaz. */
  static void refresh(Context c, Host host) {
    if (icon == null) return;
    show(c);
    final SharedPreferences p = prefs(c);
    if (loading || System.currentTimeMillis() - p.getLong("wx_time", 0) < 30 * 60 * 1000) return;
    loading = true;
    final String city = city(c);
    new Thread(() -> {
      try {
        JSONObject g = get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=tr&name="
            + URLEncoder.encode(city, "UTF-8")).getJSONArray("results").getJSONObject(0);
        JSONObject now = get(String.format(Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%f&longitude=%f&current=temperature_2m,weather_code,is_day",
            g.getDouble("latitude"), g.getDouble("longitude"))).getJSONObject("current");
        p.edit().putFloat("wx_temp", (float) now.getDouble("temperature_2m")).putInt("wx_code", now.getInt("weather_code"))
            .putBoolean("wx_day", now.getInt("is_day") == 1).putLong("wx_time", System.currentTimeMillis()).apply();
      } catch (Exception e) {
        android.util.Log.w("FarOs", "Hava durumu alinamadi", e);
        p.edit().remove("wx_code").apply();
      } finally {
        loading = false;
        host.post(() -> show(c));
      }
    }).start();
  }

  private static JSONObject get(String url) throws Exception {
    HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
    h.setConnectTimeout(8000);
    h.setReadTimeout(8000);
    try (InputStream in = h.getInputStream()) {
      return new JSONObject(new String(Playlist.readAll(in), "UTF-8"));
    } finally {
      h.disconnect();
    }
  }
}
