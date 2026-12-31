package tr.hizli.tv;

import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

/** Ana ekran (Canlı TV / Filmler / YouTube / Müzik / Radyo / IPTV / Ayarlar). Telefonda ve Android Auto'da aynı. */
final class HomeScreen extends ContextWrapper implements Screen {
  final Host host;
  View rootView;

  HomeScreen(Context base, Host host) {
    super(base);
    this.host = host;
  }

  @Override public View root() { return rootView; }
  final int[] images = {R.drawable.bg1, R.drawable.bg2, R.drawable.bg3};
  int index;
  ImageSwitcher bg;
  final Runnable next = new Runnable() {
    public void run() {
      if (customBg()) return;
      index = (index + 1) % images.length;
      bg.setImageResource(images[index]);
      bg.postDelayed(this, 7000);
    }
  };

  @Override public void create() {
    FrameLayout root = new FrameLayout(this);
    bg = new ImageSwitcher(this);
    bg.setFactory(() -> {
      ImageView v = new ImageView(this);
      v.setScaleType(ImageView.ScaleType.CENTER_CROP);
      v.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
      return v;
    });
    bg.setInAnimation(this, android.R.anim.fade_in);
    bg.setOutAnimation(this, android.R.anim.fade_out);
    bg.getInAnimation().setDuration(1200);
    bg.getOutAnimation().setDuration(1200);
    bg.setImageResource(images[0]);
    root.addView(bg);
    applyBackground();

    homeRoot = root;
    gridView = new FrameLayout(this);
    root.addView(gridView, new FrameLayout.LayoutParams(-1, -1));
    gridView.setOnClickListener(v -> showEditButton());   // boş yere dokununca "Ana ekranı düzenle" çıkar
    gridView.setFocusable(false);
    gridView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
      int w = r - l, h = b - t;
      if (w > 0 && h > 0 && (w != gw || h != gh)) { gw = w; gh = h; v.post(this::buildGrid); }
    });
    rootView = root;
    host.setContent(root);
    Updater.check(this, host, false);
    showWhatsNew();
    LinearLayout cards = new LinearLayout(this);
    cards.setOrientation(LinearLayout.VERTICAL);
    root.addView(cards, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
    acard = new AnnounceCard(this, host, root, cards);
    acard.load();
    vcard = new VideoCard(this, host, root, cards);
    vcard.load();
  }

  /** Sürüm değişince bir kez "Yenilikler" listesini gösterir (assets/yenilikler.txt). */
  void showWhatsNew() {
    try {
      android.content.SharedPreferences sp = getSharedPreferences("p", 0);
      int cur = BuildConfig.VERSION_CODE;
      if (sp.getInt("whatsnew_seen", 0) == cur) return;
      java.util.List<String> lines = new java.util.ArrayList<>();
      try (java.io.InputStream in = getAssets().open("yenilikler.txt")) {
        for (String l : new String(Playlist.readAll(in), "UTF-8").split("\\r?\\n")) if (!l.trim().isEmpty()) lines.add(l.trim());
      }
      if (lines.isEmpty()) return;
      sp.edit().putInt("whatsnew_seen", cur).apply();
      host.pick("Yenilikler · " + BuildConfig.VERSION_NAME, lines.toArray(new String[0]), -1, i -> {});
    } catch (Exception ignored) {}
  }

  FrameLayout homeRoot, gridView;
  int gw, gh, cols = 4, rows = 3;
  float cellW, cellH;
  /** Taşınmakta olan kutunun adı (taşıma modunda), yoksa null */
  String moving;
  final java.util.Map<String, int[]> pos = new java.util.LinkedHashMap<>();

  /** Ana ekran kutuları. */
  List<View> allTiles() {
    List<View> l = new ArrayList<>();
    l.add(tile("Canlı TV", R.drawable.ic_tv, 0xFFE5484D, v -> host.open("tv")));
    l.add(tile("Filmler", R.drawable.ic_film, 0xFF7C5CFF, v -> host.open("film")));
    l.add(tile("YouTube", R.drawable.ic_yt, 0xFFCC0000, v -> host.open("youtube")));
    l.add(tile("YouTube Müzik", R.drawable.ic_music, 0xFFE53935, v -> host.open("music")));
    l.add(tile("Radyo", R.drawable.ic_radio, 0xFFE08A00, v -> host.open("radio")));
    l.add(tile("IPTV", R.drawable.ic_iptv, 0xFF0EA5A4, v -> IptvMenu.open(this, host)));
    l.add(tile("Tarayıcı", R.drawable.ic_browser, 0xFF1976D2, v -> host.open("browser")));
    l.add(tile("Medya", R.drawable.ic_media, 0xFF00897B, v -> host.open("media")));
    l.add(tile("beIN CONNECT", R.drawable.ic_bein, 0xFF5B21B6, v -> host.open("bein")));
    l.add(tile("TOD", R.drawable.ic_tod, 0xFFEA580C, v -> host.open("tod")));
    l.add(tile("Ekran Yansıt", R.drawable.ic_mirror, 0xFF0369A1, v -> host.open("mirror")));
    l.add(tile("Sesli komut", R.drawable.ic_mic, 0xFF2E7D32, v -> host.voice()));
    l.add(tile("Ayarlar", R.drawable.ic_set, 0xFF636366, v -> settings()));
    // Gizlenen sekmeler çıkarılır (Ayarlar her zaman kalır, yoksa geri açılamaz)
    java.util.Iterator<View> it = l.iterator();
    while (it.hasNext()) {
      String n = (String) it.next().getTag();
      if (!"Ayarlar".equals(n) && hidden(n)) it.remove();
    }
    return l;
  }

  // ---- Ana ekranı düzenle: sekmeleri / widget'ları aç-kapat, widget'ları taşı ----

  static final String[] TILE_NAMES = {"Canlı TV", "Filmler", "YouTube", "YouTube Müzik", "Radyo", "IPTV", "Tarayıcı",
      "Medya", "beIN CONNECT", "TOD", "Ekran Yansıt", "Sesli komut", "Ayarlar"};
  static final String CLOCK = "@Saat", WEATHER = "@Hava";
  /** Widget'ların sol üst hücresi (görünür olanlar). */
  final java.util.Map<String, int[]> wpos = new java.util.LinkedHashMap<>();

  /** Widget boyutu hücre olarak: {genişlik, yükseklik}. */
  static int[] wsize(String name) { return CLOCK.equals(name) ? new int[]{2, 2} : WEATHER.equals(name) || DashboardWidgets.GAUGE.equals(name) ? new int[]{2, 1} : new int[]{2, 2}; }

  boolean hidden(String name) {
    return ("|" + getSharedPreferences("p", 0).getString("home_hidden", "") + "|").contains("|" + name + "|");
  }

  void setHidden(String name, boolean hide) {
    android.content.SharedPreferences sp = getSharedPreferences("p", 0);
    StringBuilder sb = new StringBuilder();
    for (String n : sp.getString("home_hidden", "").split("\\|")) {
      if (n.isEmpty() || n.equals(name)) continue;
      if (sb.length() > 0) sb.append('|');
      sb.append(n);
    }
    if (hide) { if (sb.length() > 0) sb.append('|'); sb.append(name); }
    sp.edit().putString("home_hidden", sb.toString()).apply();
  }

  private boolean fits(boolean[][] used, int c, int r, int[] s) {
    if (c < 0 || r < 0 || c + s[0] > cols || r + s[1] > rows) return false;
    for (int x = c; x < c + s[0]; x++) for (int y = r; y < r + s[1]; y++) if (used[x][y]) return false;
    return true;
  }

  private void mark(boolean[][] used, int[] p, int[] s) {
    for (int x = p[0]; x < p[0] + s[0]; x++) for (int y = p[1]; y < p[1] + s[1]; y++) used[x][y] = true;
  }

  /** Görünür widget'ların hücrelerini bulur (kayıtlı yer yoksa ya da sığmıyorsa varsayılan / ilk boş yer). */
  void loadWidgetPos() {
    wpos.clear();
    java.util.Map<String, int[]> saved = new java.util.HashMap<>();
    String sv = getSharedPreferences("p", 0).getString("widget_grid", "");
    if (!sv.isEmpty()) for (String e : sv.split("\\|")) {
      String[] p = e.split(":");
      if (p.length != 3) continue;
      try { saved.put(p[0], new int[]{Integer.parseInt(p[1]), Integer.parseInt(p[2])}); } catch (Exception ignored) {}
    }
    boolean[][] used = new boolean[cols][rows];
    for (String n : new String[]{CLOCK, WEATHER, DashboardWidgets.GAUGE, DashboardWidgets.MAP}) {
      if (hidden(n)) continue;
      int[] s = wsize(n);
      if (s[0] > cols || s[1] > rows) continue;
      int[] p = saved.get(n);
      if (p == null) p = CLOCK.equals(n) ? new int[]{cols - 2, 0} : new int[]{cols - 2, 2};
      p = new int[]{Math.max(0, Math.min(p[0], cols - s[0])), Math.max(0, Math.min(p[1], rows - s[1]))};
      if (!fits(used, p[0], p[1], s)) {
        p = null;
        for (int r = 0; r <= rows - s[1] && p == null; r++) for (int c = cols - s[0]; c >= 0 && p == null; c--)
          if (fits(used, c, r, s)) p = new int[]{c, r};
        if (p == null) continue;
      }
      mark(used, p, s);
      wpos.put(n, p);
    }
  }

  void saveWidgetPos() {
    StringBuilder sb = new StringBuilder();
    for (java.util.Map.Entry<String, int[]> e : wpos.entrySet()) {
      if (sb.length() > 0) sb.append('|');
      sb.append(e.getKey()).append(':').append(e.getValue()[0]).append(':').append(e.getValue()[1]);
    }
    getSharedPreferences("p", 0).edit().putString("widget_grid", sb.toString()).apply();
  }

  /** Dolu hücreler: kutular ve widget'lar ("except" adlı widget sayılmaz). */
  java.util.Set<String> usedCells(String except) {
    java.util.Set<String> used = new java.util.HashSet<>();
    for (int[] p : pos.values()) used.add(p[0] + "," + p[1]);
    for (java.util.Map.Entry<String, int[]> e : wpos.entrySet()) {
      if (e.getKey().equals(except)) continue;
      int[] s = wsize(e.getKey());
      for (int x = e.getValue()[0]; x < e.getValue()[0] + s[0]; x++)
        for (int y = e.getValue()[1]; y < e.getValue()[1] + s[1]; y++) used.add(x + "," + y);
    }
    return used;
  }

  void moveWidget(int c, int r) {
    int[] s = wsize(moving);
    int cc = Math.max(0, Math.min(c, cols - s[0])), rr = Math.max(0, Math.min(r, rows - s[1]));
    java.util.Set<String> used = usedCells(moving);
    for (int x = cc; x < cc + s[0]; x++) for (int y = rr; y < rr + s[1]; y++)
      if (used.contains(x + "," + y)) { host.toast("Buraya sığmıyor: widget " + s[0] + "x" + s[1] + " hücre, boş yer gerekli"); return; }
    wpos.put(moving, new int[]{cc, rr});
    saveWidgetPos();
    moving = null;
    buildGrid();
  }

  View editBtn;
  final Runnable hideEdit = () -> {
    if (editBtn != null && homeRoot != null) homeRoot.removeView(editBtn);
    editBtn = null;
  };

  /** Ana ekrana ya da bir widget'a dokununca çıkan "Ana ekranı düzenle" düğmesi (5 sn sonra kaybolur). */
  void showEditButton() {
    if (moving != null || homeRoot == null) return;
    if (editBtn != null) {
      homeRoot.removeCallbacks(hideEdit);
      homeRoot.postDelayed(hideEdit, 5000);
      return;
    }
    float dp = getResources().getDisplayMetrics().density;
    TextView b = new TextView(this);
    b.setText("✎ Ana ekranı düzenle");
    b.setTextColor(0xFFFFFFFF);
    b.setTextSize(16);
    b.setGravity(Gravity.CENTER);
    b.setPadding((int) (18 * dp), 0, (int) (18 * dp), 0);
    b.setBackground(round(0xE6000000));
    b.setOnClickListener(v -> { homeRoot.removeCallbacks(hideEdit); hideEdit.run(); editMenu(); });
    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, (int) (44 * dp), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
    lp.topMargin = (int) (12 * dp);
    homeRoot.addView(b, lp);
    editBtn = b;
    homeRoot.postDelayed(hideEdit, 5000);
  }

  /** Tüm sekmeleri ve widget'ları açıp kapatma, widget taşıma, şehir seçimi, sıfırlama. */
  void editMenu() {
    final List<String> names = new ArrayList<>();
    final List<String> items = new ArrayList<>();
    names.add(CLOCK); items.add((hidden(CLOCK) ? "☐ " : "☑ ") + "Saat");
    names.add(WEATHER); items.add((hidden(WEATHER) ? "☐ " : "☑ ") + "Hava durumu");
    names.add(DashboardWidgets.GAUGE); items.add((hidden(DashboardWidgets.GAUGE) ? "☐ " : "☑ ") + "Araç kadranı");
    names.add(DashboardWidgets.MAP); items.add((hidden(DashboardWidgets.MAP) ? "☐ " : "☑ ") + "Canlı harita");
    for (String n : TILE_NAMES) {
      if ("Ayarlar".equals(n)) continue;   // Ayarlar kapatılamaz
      names.add(n);
      items.add((hidden(n) ? "☐ " : "☑ ") + n);
    }
    final int toggles = names.size();
    items.add("✋ Saati taşı");
    items.add("✋ Hava durumunu taşı");
    items.add("✋ Araç kadranını taşı");
    items.add("✋ Haritayı taşı");
    items.add("🌍 Hava durumu şehri: " + HomeWidgets.city(this));
    items.add("↩ Yerleşimi sıfırla (hepsi açık)");
    host.pick("Ana ekranı düzenle  (☑ görünür · ☐ gizli)", items.toArray(new String[0]), -1, i -> {
      if (i < toggles) {
        String n = names.get(i);
        setHidden(n, !hidden(n));
        buildGrid();
        editMenu();
        return;
      }
      int k = i - toggles;
      if (k >= 0 && k <= 3) {
        String[] widgets = {CLOCK, WEATHER, DashboardWidgets.GAUGE, DashboardWidgets.MAP};
        String w = widgets[k];
        if (hidden(w) || !wpos.containsKey(w)) { host.toast("Önce widget'ı açın"); editMenu(); return; }
        moving = w;
        host.toast("Yeni yerine dokunun");
        buildGrid();
      } else if (k == 4) HomeWidgets.cityPrompt(this, host);
      else resetLayout();
    });
  }

  void resetLayout() {
    getSharedPreferences("p", 0).edit().remove("tile_grid").remove("widget_grid").remove("home_hidden").apply();
    moving = null;
    buildGrid();
    host.toast("Ana ekran sıfırlandı");
  }

  void loadPos(List<View> tiles) {
    pos.clear();
    String saved = getSharedPreferences("p", 0).getString("tile_grid", "");
    java.util.Set<String> used = usedCells(null);   // widget'ların hücreleri baştan dolu
    if (!saved.isEmpty()) for (String e : saved.split("\\|")) {
      String[] p = e.split(":");
      if (p.length != 3) continue;
      try {
        int c = Integer.parseInt(p[1]), r = Integer.parseInt(p[2]);
        boolean known = false;
        for (View t : tiles) if (p[0].equals(t.getTag())) known = true;
        if (known && c >= 0 && r >= 0 && c < cols && r < rows && used.add(c + "," + r)) pos.put(p[0], new int[]{c, r});
      } catch (Exception ignored) {}
    }
    // Yeri kayıtlı olmayanlar alt satırda ortalanarak, doluysa üst satırlara dizilir
    int n = 0;
    for (View t : tiles) if (!pos.containsKey((String) t.getTag())) n++;
    int startCol = Math.max(0, (cols - Math.min(n, cols)) / 2);
    for (View t : tiles) {
      String name = (String) t.getTag();
      if (pos.containsKey(name)) continue;
      boolean placed = false;
      for (int r = rows - 1; r >= 0 && !placed; r--) {
        int from = r == rows - 1 ? startCol : 0;
        for (int k = 0; k < cols && !placed; k++) {
          int c = (from + k) % cols;
          if (used.add(c + "," + r)) { pos.put(name, new int[]{c, r}); placed = true; }
        }
      }
    }
  }

  void savePos() {
    StringBuilder sb = new StringBuilder();
    for (java.util.Map.Entry<String, int[]> e : pos.entrySet()) {
      if (sb.length() > 0) sb.append('|');
      sb.append(e.getKey()).append(':').append(e.getValue()[0]).append(':').append(e.getValue()[1]);
    }
    getSharedPreferences("p", 0).edit().putString("tile_grid", sb.toString()).apply();
  }

  /** Ekranı ızgaraya böler; her kutu kendi hücresinde durur. Taşıma modunda boş hücreler görünür. */
  void buildGrid() {
    if (gridView == null || gw <= 0) return;
    float dp = getResources().getDisplayMetrics().density;
    float sc = shownScale() / 100f;
    cols = Math.max(4, (int) (gw / (80 * dp * sc)));
    rows = Math.max(3, Math.min(6, (int) (gh / (76 * dp * sc))));
    // Çok küçük ekranda bile her kutuya yer kalsın (simgeler hücreye göre küçülür)
    while (cols * rows < TILE_NAMES.length + 6) { if (rows < 5) rows++; else cols++; }
    cellW = (float) gw / cols;
    cellH = (float) gh / rows;
    effScale = Math.min(sc, Math.min(cellW / (80 * dp), cellH / (76 * dp)));
    int tw = (int) (TILE_W * effScale * dp), th = (int) ((TILE_H + (showNames() ? LABEL_H : 0)) * effScale * dp);
    gridView.removeAllViews();
    loadWidgetPos();
    List<View> tiles = allTiles();
    loadPos(tiles);
    if (moving != null) {
      // Taşınan widget'ın kendi hücreleri boş sayılır
      java.util.Set<String> used = usedCells(moving.startsWith("@") ? moving : null);
      for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++) {
        if (used.contains(c + "," + r)) continue;
        View cell = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x33FFFFFF);
        g.setStroke((int) (2 * dp), 0x88FFFFFF);
        g.setCornerRadius(32);
        cell.setBackground(g);
        final int cc = c, rr = r;
        cell.setOnClickListener(v -> {
          if (moving == null) return;
          if (moving.startsWith("@")) moveWidget(cc, rr);
          else { pos.put(moving, new int[]{cc, rr}); finishMove(); }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(tw, th, Gravity.TOP | Gravity.START);
        lp.leftMargin = (int) (c * cellW + (cellW - tw) / 2);
        lp.topMargin = (int) (r * cellH + (cellH - th) / 2);
        gridView.addView(cell, lp);
      }
    }
    for (View t : tiles) {
      int[] p = pos.get((String) t.getTag());
      if (p == null) continue;
      FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(tw, th, Gravity.TOP | Gravity.START);
      lp.leftMargin = (int) (p[0] * cellW + (cellW - tw) / 2);
      lp.topMargin = (int) (p[1] * cellH + (cellH - th) / 2);
      if (moving != null && moving.equals(t.getTag())) t.setAlpha(0.55f);
      gridView.addView(t, lp);
    }
    HomeWidgets.add(this, gridView);
    DashboardWidgets.add(this, gridView);
    if (moving != null) {
      TextView cancel = new TextView(this);
      cancel.setText("✕ Taşımayı bırak");
      cancel.setTextColor(0xFFFFFFFF);
      cancel.setTextSize(16);
      cancel.setGravity(Gravity.CENTER);
      cancel.setPadding((int) (16 * dp), 0, (int) (16 * dp), 0);
      cancel.setBackground(round(0xCC000000));
      cancel.setOnClickListener(v -> { moving = null; buildGrid(); });
      FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-2, (int) (44 * dp), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
      cp.topMargin = (int) (12 * dp);
      gridView.addView(cancel, cp);
    }
  }

  void finishMove() {
    moving = null;
    savePos();
    buildGrid();
  }

  /** Taşıma modunda başka bir kutuya dokunulursa ikisinin yeri değişir. */
  void swapWith(String other) {
    if (moving != null && moving.startsWith("@")) { host.toast("Boş bir hücreye dokunun"); return; }
    if (moving == null || other.equals(moving)) { moving = null; buildGrid(); return; }
    int[] a = pos.get(moving), b = pos.get(other);
    if (a != null && b != null) { pos.put(moving, b); pos.put(other, a); }
    finishMove();
  }

  /** Kutuya basılı tutunca açılan menü. */
  void moveMenu(final String name) {
    host.pick(name.startsWith("@") ? name.substring(1) : name, new String[]{"✋ Taşı (boş bir hücreye dokun)", "✎ Ana ekranı düzenle", "↩ Tüm yerleşimi sıfırla"}, -1, i -> {
      if (i == 1) { editMenu(); return; }
      if (i == 2) { getSharedPreferences("p", 0).edit().remove("tile_grid").remove("widget_grid").apply(); moving = null; buildGrid(); return; }
      moving = name;
      host.toast("Yeni yerine dokunun");
      buildGrid();
    });
  }

  static java.io.File bgFile(Context c) { return new java.io.File(c.getFilesDir(), "bg_user.jpg"); }

  boolean customBg() {
    return getSharedPreferences("p", 0).getBoolean("bg_custom", false) && bgFile(this).exists();
  }

  /** Kullanıcının seçtiği resim varsa onu gösterir, yoksa dönen varsayılan resimlere döner. */
  void applyBackground() {
    if (bg == null) return;
    bg.removeCallbacks(next);
    if (customBg()) {
      try {
        android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeFile(bgFile(this).getAbsolutePath());
        if (bm != null) { bg.setImageDrawable(new android.graphics.drawable.BitmapDrawable(getResources(), bm)); return; }
      } catch (Throwable ignored) {}
      getSharedPreferences("p", 0).edit().putBoolean("bg_custom", false).apply();
    }
    bg.setImageResource(images[index]);
    if (!(getBaseContext() instanceof CarUi)) bg.postDelayed(next, 7000);
  }

  void backgroundMenu() {
    host.pick("Arka plan", new String[]{"Dönen resimler (varsayılan)", "Kendi resmimi seç"}, customBg() ? 1 : 0, i -> {
      if (i == 0) {
        getSharedPreferences("p", 0).edit().putBoolean("bg_custom", false).apply();
        applyBackground();
      } else if (getBaseContext() instanceof HomeActivity) {
        ((HomeActivity) getBaseContext()).pickImage();
      } else host.toast("Resmi telefondan seçin: Ayarlar > Arka plan");
    });
  }

  GradientDrawable round(int color) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(32);
    return d;
  }

  static final int TILE_W = 62, TILE_H = 56;

  static final int LABEL_H = 15;

  /** Ayarlar → Simge boyutu: seçilen ölçek (1.0 = normal). */
  float iconScale() {
    int v = getSharedPreferences("p", 0).getInt("icon_scale", 100);
    return Math.max(0.5f, Math.min(2f, v / 100f));
  }

  /** Izgaraya gerçekten sığan ölçek (hücreden büyük simge üst üste binmesin diye). */
  float effScale = 1f;

  /** Bütün sekmeler ve widget'lar açıkken hepsinin ekrana sığdığı en büyük ölçek (%). */
  int maxScale() {
    float dp = getResources().getDisplayMetrics().density;
    int need = TILE_NAMES.length;
    for (String w : new String[]{CLOCK, WEATHER, DashboardWidgets.GAUGE, DashboardWidgets.MAP}) need += wsize(w)[0] * wsize(w)[1];
    for (int v = 200; v > 30; v--) {
      int c = (int) (gw / (80 * dp * v / 100f));
      int r = Math.min(6, (int) (gh / (76 * dp * v / 100f)));
      if (c >= 4 && r >= 3 && c * r >= need) return v;
    }
    return 30;
  }

  /** Kayıtlı ölçek, ekrana sığan üst sınırla. */
  int shownScale() { return Math.min(Math.round(iconScale() * 100), maxScale()); }

  View sizePanel;

  void closeSizePanel() {
    if (sizePanel != null && homeRoot != null) homeRoot.removeView(sizePanel);
    sizePanel = null;
  }

  /** Simge boyutu çubuğu: arkadaki ana ekran canlı önizlemedir. */
  void sizeSlider() {
    if (homeRoot == null || gw <= 0) return;
    closeSizePanel();
    hideEdit.run();
    final float dp = getResources().getDisplayMetrics().density;
    final int max = maxScale(), min = Math.min(50, max);

    LinearLayout panel = new LinearLayout(this);
    panel.setOrientation(LinearLayout.VERTICAL);
    panel.setPadding((int) (12 * dp), (int) (8 * dp), (int) (12 * dp), (int) (8 * dp));
    panel.setBackground(round(0xD9000000));
    panel.setClickable(true);

    final TextView title = new TextView(this);
    title.setTextColor(0xFFFFFFFF);
    title.setTextSize(16);
    title.setGravity(Gravity.CENTER);
    panel.addView(title, new LinearLayout.LayoutParams(-1, -2));

    final SeekBar bar = new SeekBar(this);
    bar.setMax(max - min);
    bar.setProgress(Math.max(0, shownScale() - min));
    title.setText("Simge boyutu: %" + (min + bar.getProgress()));
    bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      @Override public void onProgressChanged(SeekBar sb, int p, boolean user) {
        getSharedPreferences("p", 0).edit().putInt("icon_scale", min + p).apply();
        title.setText("Simge boyutu: %" + (min + p) + (min + p == max ? " (en büyük)" : ""));
        buildGrid();   // canlı önizleme
      }
      @Override public void onStartTrackingTouch(SeekBar sb) {}
      @Override public void onStopTrackingTouch(SeekBar sb) {}
    });

    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.addView(panelButton("−", v -> bar.setProgress(bar.getProgress() - 5)));
    row.addView(bar, new LinearLayout.LayoutParams(0, (int) (44 * dp), 1));
    row.addView(panelButton("+", v -> bar.setProgress(bar.getProgress() + 5)));
    panel.addView(row, new LinearLayout.LayoutParams(-1, -2));

    final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
        Math.min((int) (420 * dp), gw - (int) (24 * dp)), -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
    lp.topMargin = lp.bottomMargin = (int) (12 * dp);

    LinearLayout buttons = new LinearLayout(this);
    buttons.setGravity(Gravity.CENTER);
    buttons.addView(panelButton("⇅ Paneli taşı", v -> {
      lp.gravity = ((lp.gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.TOP ? Gravity.BOTTOM : Gravity.TOP) | Gravity.CENTER_HORIZONTAL;
      panel.setLayoutParams(lp);
    }));
    buttons.addView(panelButton("✓ Tamam", v -> closeSizePanel()));
    panel.addView(buttons, new LinearLayout.LayoutParams(-1, -2));

    homeRoot.addView(panel, lp);
    sizePanel = panel;
  }

  private TextView panelButton(String text, View.OnClickListener click) {
    float dp = getResources().getDisplayMetrics().density;
    TextView b = new TextView(this);
    b.setText(text);
    b.setTextColor(0xFFFFFFFF);
    b.setTextSize(18);
    b.setGravity(Gravity.CENTER);
    b.setMinWidth((int) (48 * dp));
    b.setMinHeight((int) (44 * dp));
    b.setPadding((int) (14 * dp), 0, (int) (14 * dp), 0);
    b.setFocusable(true);
    b.setOnClickListener(click);
    return b;
  }

  boolean showNames() { return getSharedPreferences("p", 0).getBoolean("tile_names", false); }

  View tile(String name, int icon, int color, View.OnClickListener click) {
    float dp = getResources().getDisplayMetrics().density;
    final boolean names = showNames();
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setGravity(Gravity.CENTER_HORIZONTAL);
    box.setTag(name);
    box.setContentDescription(name);

    ImageView t = new ImageView(this);
    final int st = Icons.style(this);
    final boolean line = st == 3;
    final boolean vivid = (st == 1 || st == 2) && Icons.vivid(icon) != icon;
    t.setImageResource(!vivid ? icon : st == 2 ? Icons.dark(this, icon) : Icons.vivid(icon));
    t.setScaleType(ImageView.ScaleType.FIT_CENTER);
    final float es = effScale;
    int pad = (int) ((vivid ? 1 : 11) * es * dp);
    t.setPadding(pad, pad, pad, pad);
    if (line) {
      // Çizgisel: koyu şeffaf kutu, ince renkli kenar, kutunun renginde (açılmış) çizim
      int light = android.graphics.Color.rgb(
          Math.min(255, android.graphics.Color.red(color) + (255 - android.graphics.Color.red(color)) * 35 / 100),
          Math.min(255, android.graphics.Color.green(color) + (255 - android.graphics.Color.green(color)) * 35 / 100),
          Math.min(255, android.graphics.Color.blue(color) + (255 - android.graphics.Color.blue(color)) * 35 / 100));
      GradientDrawable g = new GradientDrawable();
      g.setColor(0x33000000);
      g.setCornerRadius(32);
      g.setStroke((int) Math.max(1, 1.5f * es * dp), light);
      t.setBackground(g);
      if (icon != R.drawable.ic_yt && icon != R.drawable.ic_iptv) t.setColorFilter(light);   // çok renkli simgeler olduğu gibi kalır
    } else if (!vivid) t.setBackground(round(color));
    box.addView(t, new LinearLayout.LayoutParams((int) (TILE_W * es * dp), (int) (TILE_H * es * dp)));

    if (names) {
      TextView l = new TextView(this);
      l.setText(name);
      l.setTextColor(0xFFFFFFFF);
      l.setTextSize((name.length() > 11 ? 8.5f : 10.5f) * es);
      l.setSingleLine();
      l.setEllipsize(android.text.TextUtils.TruncateAt.END);
      l.setGravity(Gravity.CENTER);
      l.setShadowLayer(4f, 0f, 1f, 0xFF000000);
      box.addView(l, new LinearLayout.LayoutParams(-1, (int) (LABEL_H * es * dp)));
    }

    box.setFocusable(true);
    box.setOnClickListener(v -> { if (moving != null) swapWith(name); else click.onClick(v); });
    box.setOnLongClickListener(v -> { moveMenu(name); return true; });
    box.setOnFocusChangeListener((v, f) -> v.animate().scaleX(f ? 1.12f : 1).scaleY(f ? 1.12f : 1).setDuration(150));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (TILE_W * es * dp), (int) ((TILE_H + (names ? LABEL_H : 0)) * es * dp));
    lp.setMargins(6, 0, 6, 0);
    box.setLayoutParams(lp);
    return box;
  }

  boolean mediaGranted() {
    if (android.os.Build.VERSION.SDK_INT < 23) return true;
    String[] p = android.os.Build.VERSION.SDK_INT >= 33
        ? new String[]{"android.permission.READ_MEDIA_AUDIO", "android.permission.READ_MEDIA_VIDEO"}
        : new String[]{"android.permission.READ_EXTERNAL_STORAGE"};
    for (String x : p) if (checkSelfPermission(x) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
    return true;
  }

  void settings() {
    final boolean n = VideoNotify.enabled(this);
    boolean micGranted = android.os.Build.VERSION.SDK_INT < 23
        || checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    host.pick("Ayarlar", new String[]{"Çözünürlük", "Görüntü boyutu", "Güncellemeleri kontrol et (" + BuildConfig.VERSION_NAME + ")",
        "Güncelleme bildirimi: " + (n ? "Açık" : "Kapalı"), "Arka plan", "Tema rengi: " + Theme.NAMES[Theme.index(this)], "Simge stili: " + Icons.NAMES[Icons.style(this)],
        "Simge boyutu: %" + shownScale(),
        showNames() ? "☑ Uygulama isimleri: göster" : "☐ Uygulama isimleri: gizli",
        "Mikrofon izni: " + (micGranted ? "Açık" : "Kapalı"),
        "Medya izni: " + (mediaGranted() ? "Açık" : "Kapalı"),
        "Ana ekranı düzenle: sekmeler ve widget'lar", "Araç kadranı: GPS / OBD2 seçimi", "Kadran tasarımı"}, -1, i -> {
      if (i == 13) host.pick("Kadran tasarımı", new String[]{"Sport", "Minimal", "Klasik", "Fütüristik"}, getSharedPreferences("p",0).getInt("gauge_style",0), k -> { getSharedPreferences("p",0).edit().putInt("gauge_style",k).apply(); host.toast("Kadran tasarımı kaydedildi"); });
      else if (i == 12) host.pick("Araç verisi kaynağı", new String[]{"GPS", "OBD2 Bluetooth", "Otomatik (OBD2 varsa)"}, getSharedPreferences("p",0).getInt("vehicle_source",0), k -> { getSharedPreferences("p",0).edit().putInt("vehicle_source",k).apply(); host.toast("Kaynak tercihi kaydedildi. OBD2 için uyumlu ELM327 adaptörü gerekir."); });
      else if (i == 11) editMenu();
      else if (i == 10) {
        if (host.customKeyboard()) host.toast("Medya iznini vermek için telefonunuzdan FarOs Player > Ayarlar > Medya izni bölümüne gidin.");
        else if (mediaGranted()) host.toast("Medya izni zaten açık");
        else {
          try { startActivity(new android.content.Intent(this, MediaActivity.class).putExtra("askperm", true)); }
          catch (Exception e) { openMicrophoneSettings(); }
        }
      }
      else if (i == 9) {
        if (host.customKeyboard()) {
          host.toast("Mikrofon iznini etkinleştirmek için telefonunuzdan FarOs Player > Ayarlar > Mikrofon izni bölümüne gidin.");
        } else {
          openMicrophoneSettings();
        }
      }
      else if (i == 8) { getSharedPreferences("p", 0).edit().putBoolean("tile_names", !showNames()).apply(); buildGrid(); }
      else if (i == 7) sizeSlider();
      else if (i == 6) host.pick("Simge stili", Icons.NAMES, Icons.style(this), k -> { Icons.set(this, k); buildGrid(); });
      else if (i == 5) themeMenu();
      else if (i == 4) backgroundMenu();
      else if (i == 3) { VideoNotify.setEnabled(this, !n); host.toast("Güncelleme bildirimi " + (!n ? "açıldı" : "kapatıldı")); }
      else if (i == 2) Updater.check(this, host, true);
      else if (i == 0) choose("Çözünürlük (en fazla)", "quality",
          new String[]{"Otomatik", "1080p", "720p", "480p"}, new int[]{0, 1080, 720, 480});
      else choose("Görüntü boyutu", "resize",
          new String[]{"Sığdır", "Ekrana yay", "Yakınlaştır"}, new int[]{0, 3, 4});
    });
  }

  /** Android'in uygulama bilgi ekranını açarak kullanıcıyı mikrofon izin ayarına yönlendirir. */
  void openMicrophoneSettings() {
    try {
      android.content.Intent intent = new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
          android.net.Uri.parse("package:" + getPackageName()));
      startActivity(intent);
    } catch (Exception e) {
      host.toast("Mikrofon izni ayarları açılamadı. Android Ayarları > Uygulamalar > FarOs Player > İzinler yolunu izleyin.");
    }
  }

  void themeMenu() {
    host.pick("Tema rengi\n(Değişiklik için araçta Android Auto'yu kapatıp açın)", Theme.NAMES, Theme.index(this), i -> {
      Theme.set(this, i);
      host.toast("Tema: " + Theme.NAMES[i] + ". Uygulanması için ekranı yeniden açın; araçta Android Auto'yu kapatıp açın.");
    });
  }

  void choose(String title, String key, String[] names, int[] values) {
    android.content.SharedPreferences p = getSharedPreferences("p", 0);
    int selected = 0;
    for (int i = 0; i < values.length; i++) if (values[i] == p.getInt(key, 0)) selected = i;
    host.pick(title, names, selected, i -> p.edit().putInt(key, values[i]).apply());
  }

  @Override public void start() { DashboardWidgets.startGps(this); HomeWidgets.refresh(this, host); if (vcard != null) vcard.resume(); bg.removeCallbacks(next); if (!customBg() && !(getBaseContext() instanceof CarUi)) bg.postDelayed(next, 7000); }
  VideoCard vcard;
  AnnounceCard acard;
  @Override public void stop() { DashboardWidgets.stop(); closeSizePanel(); if (homeRoot != null) homeRoot.removeCallbacks(hideEdit); hideEdit.run(); bg.removeCallbacks(next); if (vcard != null) vcard.pause(); }
  @Override public void destroy() { bg.removeCallbacks(next); if (vcard != null) vcard.destroy(); if (acard != null) acard.destroy(); }
  @Override public boolean onBack() {
    if (sizePanel == null) return false;
    closeSizePanel();
    return true;
  }
  @Override public boolean onKey(KeyEvent e) { return false; }
}
