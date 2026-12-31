package tr.hizli.tv;

import android.content.Context;

/** Simge stili: 0 = Klasik (düz renkli kutu, beyaz çizim), 1 = Parlak cam (degrade, renkli simgeler). */
final class Icons {
  private Icons() {}

  static final String KEY = "icon_style";
  static final String[] NAMES = {"Klasik", "Parlak cam (renkli)", "Koyu", "Çizgisel"};

  static int style(Context c) { int s = c.getSharedPreferences("p", 0).getInt(KEY, 0); return s < 0 || s > 3 ? 0 : s; }

  static void set(Context c, int s) { c.getSharedPreferences("p", 0).edit().putInt(KEY, s).apply(); }

  /** Klasik simgenin Canlı karşılığı; yoksa aynısı. */
  /** Koyu stilin karşılığı: ic2_x adı ic3_x'e çevrilir. */
  static int dark(Context c, int res) {
    int v = vivid(res);
    if (v == res) return res;
    String n = c.getResources().getResourceEntryName(v).replace("ic2_", "ic3_");
    int id = c.getResources().getIdentifier(n, "drawable", c.getPackageName());
    return id != 0 ? id : v;
  }

  static int vivid(int res) {
    if (res == R.drawable.ic_tv) return R.drawable.ic2_tv;
    if (res == R.drawable.ic_film) return R.drawable.ic2_film;
    if (res == R.drawable.ic_yt) return R.drawable.ic2_yt;
    if (res == R.drawable.ic_music) return R.drawable.ic2_music;
    if (res == R.drawable.ic_radio) return R.drawable.ic2_radio;
    if (res == R.drawable.ic_iptv) return R.drawable.ic2_iptv;
    if (res == R.drawable.ic_browser) return R.drawable.ic2_browser;
    if (res == R.drawable.ic_media) return R.drawable.ic2_media;
    if (res == R.drawable.ic_bein) return R.drawable.ic2_bein;
    if (res == R.drawable.ic_tod) return R.drawable.ic2_tod;
    if (res == R.drawable.ic_mic) return R.drawable.ic2_mic;
    if (res == R.drawable.ic_set) return R.drawable.ic2_set;
    return res;
  }
}
