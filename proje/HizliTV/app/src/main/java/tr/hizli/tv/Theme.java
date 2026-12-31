package tr.hizli.tv;

import android.content.Context;
import android.graphics.Color;

/**
 * Renk teması. Uygulamanın mor tonları seçilen renge çevrilir (renk tonu kaydırılır); beyaz, gri, kırmızı gibi
 * diğer renkler olduğu gibi kalır. Seçim Ayarlar → Tema rengi'nden yapılır.
 */
final class Theme {
  private Theme() {}

  static final String KEY = "theme";
  static final String[] NAMES = {"Mor (varsayılan)", "Mavi", "Yeşil", "Kırmızı", "Turuncu", "Turkuaz", "Pembe", "Siyah", "Gri"};
  static final int[] HUE = {265, 215, 140, 355, 28, 180, 320, 265, 265};
  static int shift = 0;
  /** 0 = renkli tema; 1 = siyah; 2 = gri (mor tonlar renksizleştirilir). */
  static int mono = 0;

  static int index(Context c) {
    int i = c.getSharedPreferences("p", 0).getInt(KEY, 0);
    return i < 0 || i >= HUE.length ? 0 : i;
  }

  static void load(Context c) { int i = index(c); shift = HUE[i] - 265; mono = i == 7 ? 1 : i == 8 ? 2 : 0; }

  static void set(Context c, int i) {
    c.getSharedPreferences("p", 0).edit().putInt(KEY, i).apply();
    load(c);
  }

  /** Mor tonlu rengi seçili temaya çevirir; mor olmayan renk değişmez. */
  static int c(int col) {
    if (shift == 0 && mono == 0) return col;
    float[] hsv = new float[3];
    Color.colorToHSV(col, hsv);
    if (hsv[1] < 0.15f || hsv[2] < 0.05f || hsv[0] < 225f || hsv[0] > 335f) return col;
    if (mono != 0) {
      float v = hsv[2];
      hsv[1] = mono == 1 ? 0f : 0.04f;
      // siyah: koyular siyaha, parlak vurgular beyaza yakın; gri: orta gri tonları
      hsv[2] = mono == 1 ? (v < 0.5f ? v * 0.35f : 0.65f + (v - 0.5f) * 0.5f) : 0.18f + v * 0.62f;
      return Color.HSVToColor(Color.alpha(col), hsv);
    }
    hsv[0] = ((hsv[0] + shift) % 360f + 360f) % 360f;
    return Color.HSVToColor(Color.alpha(col), hsv);
  }

  /** Web sayfaları için "#RRGGBB". */
  static String hex(int col) { return String.format("#%06X", c(col) & 0xFFFFFF); }
}
