package tr.hizli.tv;

import android.view.View;

/** Ekranların (Home/Tv/YouTube) çalıştığı yer: telefonda Activity, araçta CarActivity. */
interface Host {
  interface Pick { void on(int index); }
  interface Text { void on(String text); }

  void setContent(View v);
  void post(Runnable r);
  void keepScreenOn();
  void fullscreen(boolean on);
  void toast(String s);
  void cast();
  /** Seçim listesi göster. selected < 0 ise işaretsiz liste. */
  void pick(String title, String[] items, int selected, Pick cb);
  /** Yazı girişi: telefonda normal klavye, araçta uygulamanın kendi ekran klavyesi. */
  void prompt(String title, String initial, Text cb);
  /** Araçta true: sistem klavyesi yok, kutulara dokununca prompt() kullanılmalı. */
  boolean customKeyboard();
  /** "tv", "film", "radio", "iptv", "youtube" veya "music" ekranını aç. */
  void open(String screen);
  /** Ana ekrana dön. */
  void home();
  /** Sesli komutu başlat (telefonda ses tanıma ekranı, araçta Android Auto arama kutusu). */
  void voice();
  /** Bir önceki ekrana dön. */
  void leave();
}
