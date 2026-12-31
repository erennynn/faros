package tr.hizli.tv;

import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.google.android.apps.auto.sdk.CarActivity;
import com.google.android.apps.auto.sdk.CarUiController;

import java.util.ArrayList;

/**
 * Android Auto ekranı. Telefondakiyle aynı ekranları (Ana ekran, Canlı TV, Filmler, YouTube)
 * kullanır; yalnızca Activity'ye özgü işler (diyalog, tam ekran, geri) burada araca uyarlanır.
 */
public class HizliCarActivity extends CarActivity {
  final Handler ui = new Handler(Looper.getMainLooper());
  final ArrayList<Screen> stack = new ArrayList<>();
  final java.util.HashMap<Screen, String> keys = new java.util.HashMap<>();
  FrameLayout container, content, overlay;
  DockLayout rail;
  android.widget.ImageView railHandle;
  boolean railDocked;
  FrameLayout kbScrim;
  View kbChip;
  final Runnable railHide = new Runnable() { @Override public void run() { dockRail(); } };
  boolean alive;
  /** Ana ekran görünürken açık uygulamalar yığında durur; sonuncusu küçük pencerede (PiP) çalmaya devam eder. */
  boolean onHome;
  Screen pipScreen;
  boolean pipWasFull;
  PipWindow pipWin;

  final Host host = new Host() {
    @Override public void setContent(View v) {
      if (onHome && !stack.isEmpty() && v != stack.get(0).root()) {
        // Ana ekran açıkken arkadaki (küçük penceredeki) ekran içeriğini değiştirdi: ana ekranın yerine geçmez
        if (pipScreen != null && v == pipScreen.root()) pipWin.setView(v);
        return;
      }
      content.removeAllViews();
      content.addView(v, new FrameLayout.LayoutParams(-1, -1));
    }

    @Override public void post(Runnable r) { ui.post(r); }
    @Override public void keepScreenOn() {}
    @Override public void fullscreen(boolean on) {}

    @Override public void toast(String s) {
      if (!alive) return;
      final TextView t = new TextView(HizliCarActivity.this);
      t.setText(s);
      t.setTextColor(0xFFFFFFFF);
      t.setTextSize(20);
      t.setPadding(dp(16), dp(10), dp(16), dp(10));
      t.setBackground(round(0xCC2C2C2E));
      overlay.addView(t, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
      ui.postDelayed(() -> overlay.removeView(t), 3000);
    }

    @Override public boolean customKeyboard() { return true; }

    @Override public void prompt(String title, String initial, Text cb) { showKeyboard(title, initial, cb); }

    @Override public void cast() { toast("Araç ekranında Cast ayarı açılamaz"); }

    @Override public void pick(String title, String[] items, int selected, Pick cb) {
      final FrameLayout scrim = new FrameLayout(HizliCarActivity.this);
      scrim.setBackgroundColor(0xAA000000);
      scrim.setClickable(true);
      scrim.setOnClickListener(v -> overlay.removeView(scrim));
      LinearLayout box = new LinearLayout(HizliCarActivity.this);
      box.setOrientation(LinearLayout.VERTICAL);
      box.setBackground(round(Theme.c(0xFF2A1368)));
      box.setPadding(dp(12), dp(12), dp(12), dp(12));
      box.setClickable(true);
      if (title != null) {
        TextView tt = new TextView(HizliCarActivity.this);
        tt.setText(title);
        tt.setTextColor(0xFFFFFFFF);
        tt.setTextSize(22);
        tt.setPadding(dp(8), dp(4), dp(8), dp(10));
        box.addView(tt);
      }
      ListView lv = new ListView(HizliCarActivity.this);
      lv.setDivider(null);
      lv.setAdapter(new ArrayAdapter<String>(HizliCarActivity.this, 0, items) {
        @Override public View getView(int i, View v, ViewGroup p) {
          TextView t = (TextView) v;
          if (t == null) {
            t = new TextView(HizliCarActivity.this);
            t.setTextSize(22);
            t.setSingleLine();
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(dp(16), 0, dp(12), 0);
            t.setLayoutParams(new ListView.LayoutParams(-1, dp(60)));
          }
          boolean on = i == selected;
          t.setText(getItem(i));
          t.setTextColor(on ? 0xFF000000 : 0xFFFFFFFF);
          t.setBackground(round(on ? 0xFFFFFFFF : 0x00000000));
          return t;
        }
      });
      lv.setOnItemClickListener((p, v, i, id) -> { overlay.removeView(scrim); cb.on(i); });
      int max = (int) (Math.max(container.getHeight(), dp(400)) * 0.65f);
      box.addView(lv, new LinearLayout.LayoutParams(-1, Math.min(dp(60) * items.length, max)));
      scrim.addView(box, new FrameLayout.LayoutParams(dp(460), -2, Gravity.CENTER));
      overlay.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
    }

    @Override public void open(String screen) {
      // Küçük pencerede çalan uygulamanın kutusuna basılırsa tam ekrana büyür
      if (onHome && pipScreen != null && screen.equals(keys.get(pipScreen))) { expandPip(); return; }
      Screen cur = top();
      if (cur != null && screen.equals(keys.get(cur))) return;   // zaten açık
      if (cur instanceof TvScreen) ((TvScreen) cur).park();
      else if (cur instanceof MediaScreen) ((MediaScreen) cur).park();
      else if (cur != null) cur.stop();
      if (onHome) { parkPip(); onHome = false; }   // ana ekrandan başka uygulama açılıyor
      // Aynı ekran altta duruyorsa: oynatıcılı ekranı öne al, web ekranını yenile
      for (int i = stack.size() - 1; i > 0; i--) {
        Screen old = stack.get(i);
        if (!screen.equals(keys.get(old))) continue;
        stack.remove(i);
        if (old instanceof TvScreen || old instanceof MediaScreen) {
          stack.add(old);
          setContent(old.root());
          old.start();
          updateBack();
          updateSearch();
          return;
        }
        keys.remove(old);
        old.destroy();
        break;
      }
      YouTubeScreen vid = null;
      if (screen.startsWith("ytvideo:")) {
        vid = new YouTubeScreen(HizliCarActivity.this, this, false);
        vid.startUrl = "https://m.youtube.com/watch?v=" + screen.substring(8);
      }
      Screen n = vid != null ? vid : "mirror".equals(screen) ? new MirrorScreen(HizliCarActivity.this, this)
          : screen.startsWith("web:") ? new BrowserScreen(HizliCarActivity.this, this, screen.substring(4)) : "media".equals(screen) ? new MediaScreen(HizliCarActivity.this, this)
          : "bein".equals(screen) ? new BrowserScreen(HizliCarActivity.this, this, BrowserScreen.BEIN)
          : "tod".equals(screen) ? new BrowserScreen(HizliCarActivity.this, this, BrowserScreen.TOD)
          : "browser".equals(screen) ? new BrowserScreen(HizliCarActivity.this, this)
          : "youtube".equals(screen) || "music".equals(screen)
          ? new YouTubeScreen(HizliCarActivity.this, this, "music".equals(screen))
          : new TvScreen(HizliCarActivity.this, this, screen);
      stack.add(n);
      keys.put(n, screen);
      n.create();
      n.start();
      updateBack();
      updateSearch();
    }

    @Override public void home() { goHome(); }

    @Override public void voice() {
      // Telefonun mikrofonunu dinler (klavyeli arama kutusu yine de yazarak komut için duruyor).
      Listen.start(getApplicationContext(), this, () -> top());
    }

    @Override public void leave() {
      if (onHome || stack.size() <= 1) return;
      Screen cur = stack.remove(stack.size() - 1);
      keys.remove(cur);
      cur.destroy();
      Screen prev = top();
      setContent(prev.root());
      prev.start();
      updateBack();
      updateSearch();
    }
  };

  @Override public void onCreate(Bundle b) {
    super.onCreate(b);
    Theme.load(this);
    ACCENT_KB = Theme.c(0xFF8B5CF6);
    alive = true;
    setIgnoreConfigChanges(0xFFFFFFFF);
    CarUiController ctrl = getCarUiController();
    ctrl.getStatusBarController().hideAppHeader();
    ctrl.getMenuController().hideMenuButton();

    container = new FrameLayout(this);
    content = new FrameLayout(this);
    overlay = new FrameLayout(this);
    // Sol kenarda ince bir şerit: Ana ekran ve Geri. İçeriğin üstüne binmez, ana ekranda görünmez.
    LinearLayout main = new LinearLayout(this);
    rail = new DockLayout(this);
    rail.onTouch = new Runnable() { @Override public void run() { pokeRail(); } };
    rail.setOrientation(LinearLayout.VERTICAL);
    rail.setGravity(Gravity.CENTER);
    GradientDrawable railBg = new GradientDrawable();
    railBg.setColor(0xF2000000);
    railBg.setCornerRadius(dp(24));
    rail.setBackground(railBg);
    rail.setPadding(dp(4), dp(6), dp(4), dp(6));
    rail.setVisibility(View.GONE);
    rail.addView(railBtn(R.drawable.nav_home, v -> goHome()));
    rail.addView(railBtn(R.drawable.nav_mic, v -> host.voice()));
    rail.addView(railBtn(R.drawable.nav_back, v -> goBack()));
    main.addView(content, new LinearLayout.LayoutParams(0, -1, 1));
    container.addView(main, new FrameLayout.LayoutParams(-1, -1));
    pipWin = new PipWindow(container, new PipWindow.Callback() {
      @Override public void expand() { expandPip(); }
      @Override public void close() { closePip(); }
      @Override public void closeAll() { closeAllApps(); }
    });

    container.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

    // Sol kenarda ince bir tutamak: dokununca ya da sağa çekince Ana ekran / Sesli komut / Geri çıkar, birkaç saniye sonra kaybolur
    FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL);
    rlp.leftMargin = dp(8);
    container.addView(rail, rlp);
    railHandle = new android.widget.ImageView(this);
    GradientDrawable line = new GradientDrawable();
    line.setColor(Theme.c(0xFF8B5CF6));
    line.setStroke(dp(1), 0xFFFFFFFF);
    line.setCornerRadius(dp(5));
    railHandle.setImageDrawable(new android.graphics.drawable.InsetDrawable(line, dp(3), dp(28), dp(13), dp(28)));
    railHandle.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
    railHandle.setVisibility(View.GONE);
    railHandle.setOnTouchListener(new View.OnTouchListener() {
      float x0;
      @Override public boolean onTouch(View v, android.view.MotionEvent e) {
        switch (e.getActionMasked()) {
          case android.view.MotionEvent.ACTION_DOWN: x0 = e.getRawX(); return true;
          case android.view.MotionEvent.ACTION_MOVE:
            if (e.getRawX() - x0 > dp(14)) { x0 = 1e9f; undockRail(); }
            return true;
          case android.view.MotionEvent.ACTION_UP:
            if (Math.abs(e.getRawX() - x0) < dp(14)) undockRail();
            return true;
          default: return true;
        }
      }
    });
    container.addView(railHandle, new FrameLayout.LayoutParams(dp(26), dp(130), Gravity.START | Gravity.CENTER_VERTICAL));
    setContentView(container);

    Screen home = new HomeScreen(this, host);
    stack.add(home);
    home.create();
    home.start();
    updateSearch();
  }

  /** Araç için ekran klavyesi (Türkçe Q). Ara'ya basınca yazılan metin geri verilir. */
  void showKeyboard(String title, String initial, Host.Text cb) {
    closeKb();
    final FrameLayout scrim = new FrameLayout(this);
    kbScrim = scrim;
    scrim.setBackgroundColor(0xFF000000);   // opak: altındaki video/sayfa her tuşta yeniden çizilmesin
    scrim.setClickable(true);
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setBackground(round(Theme.c(0xFF1A0B3D)));
    box.setPadding(dp(10), dp(10), dp(10), dp(10));
    box.setClickable(true);

    final StringBuilder text = new StringBuilder(initial == null ? "" : initial);
    final boolean[] shift = {false};
    final java.util.Locale tr = new java.util.Locale("tr");
    final ArrayList<android.widget.Button> keys = new ArrayList<>();
    final android.widget.Button[] shiftBtn = new android.widget.Button[1];
    final int keyH = Math.max(dp(40), Math.min(dp(56), container.getHeight() / 10));

    TextView head = new TextView(this);
    head.setTextColor(Theme.c(0xFFC9B6F5));
    head.setTextSize(16);
    head.setText(title);
    LinearLayout hrow = new LinearLayout(this);
    hrow.setGravity(Gravity.CENTER_VERTICAL);
    hrow.addView(head, new LinearLayout.LayoutParams(0, -2, 1));
    box.addView(hrow);
    final TextView shown = new TextView(this);
    shown.setTextColor(0xFFFFFFFF);
    shown.setTextSize(24);
    shown.setSingleLine();
    shown.setEllipsize(android.text.TextUtils.TruncateAt.START);
    shown.setGravity(Gravity.CENTER_VERTICAL);
    shown.setPadding(dp(14), 0, dp(14), 0);
    shown.setBackground(round(Theme.c(0xFF2A1368)));
    box.addView(shown, new LinearLayout.LayoutParams(-1, keyH));
    final boolean mask = "Şifre".equals(title);
    final Runnable refresh = () -> {
      String sh = text.toString();
      if (mask) {
        StringBuilder m = new StringBuilder();
        for (int i = 0; i < sh.length(); i++) m.append('•');
        sh = m.toString();
      }
      shown.setText(sh + "▍");
    };
    refresh.run();

    final Runnable labels = () -> {
      for (android.widget.Button k : keys) {
        String base = (String) k.getTag();
        k.setText(shift[0] ? base.toUpperCase(tr) : base);
      }
      if (shiftBtn[0] != null) shiftBtn[0].setBackground(round(shift[0] ? ACCENT_KB : Theme.c(0xFF2A1368)));
    };

    // Son satır: link yazabilmek için semboller (IPTV adresleri)
    String[] rows = {"1234567890", "qwertyuıopğü", "asdfghjklşi", "zxcvbnmöç.-", ":/_?=&%@~"};
    for (int r = 0; r < rows.length; r++) {
      LinearLayout row = new LinearLayout(this);
      if (r == 3) {
        shiftBtn[0] = kb("⇧", 1.5f, keyH, v -> { shift[0] = !shift[0]; labels.run(); });
        row.addView(shiftBtn[0]);
      }
      for (char ch : rows[r].toCharArray()) {
        final String base = String.valueOf(ch);
        android.widget.Button k = kb(base, 1, keyH, v -> {
          text.append(shift[0] ? base.toUpperCase(tr) : base);
          if (shift[0]) { shift[0] = false; labels.run(); }
          refresh.run();
        });
        k.setTag(base);
        keys.add(k);
        row.addView(k);
      }
      if (r == 0) row.addView(kb("⌫", 1.5f, keyH, v -> {
        if (text.length() > 0) text.deleteCharAt(text.length() - 1);
        refresh.run();
      }));
      box.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    LinearLayout last = new LinearLayout(this);
    last.addView(kb("İptal", 2, keyH, v -> closeKb()));
    last.addView(kb("Boşluk", 6, keyH, v -> { text.append(' '); refresh.run(); }));
    last.addView(kb("Tamam", 2, keyH, v -> { closeKb(); cb.on(text.toString()); }));
    box.addView(last, new LinearLayout.LayoutParams(-1, -2));

    int w = Math.min(container.getWidth() * 9 / 10, dp(900));
    scrim.addView(box, new FrameLayout.LayoutParams(w > 0 ? w : dp(700), -2, Gravity.CENTER));
    overlay.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
    content.setVisibility(View.INVISIBLE);   // klavye açıkken arkadaki içerik çizilmez: yazarken takılma biter
  }

  /** Klavyeyi kapatır, arkadaki içeriği geri getirir. */
  void closeKb() {
    if (kbScrim != null) { overlay.removeView(kbScrim); kbScrim = null; }
    if (kbChip != null) { overlay.removeView(kbChip); kbChip = null; }
    content.setVisibility(View.VISIBLE);
  }

  static int ACCENT_KB = 0xFF8B5CF6;

  android.widget.Button kb(String s, float weight, int h, View.OnClickListener l) {
    android.widget.Button b = new android.widget.Button(this);
    b.setText(s);
    b.setAllCaps(false);
    b.setTextSize(20);
    b.setTextColor(0xFFFFFFFF);
    b.setStateListAnimator(null);
    b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(0); b.setMinimumHeight(0);
    b.setPadding(0, 0, 0, 0);
    b.setBackground(round(Theme.c(0xFF2A1368)));
    b.setOnClickListener(l);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, h, weight);
    lp.setMargins(dp(3), dp(3), dp(3), dp(3));
    b.setLayoutParams(lp);
    return b;
  }

  void updateBack() {
    ui.removeCallbacks(railHide);
    rail.animate().cancel();
    rail.setAlpha(1f);
    rail.setTranslationX(0f);
    rail.setVisibility(View.GONE);
    railDocked = true;
    boolean inApp = !onHome && stack.size() > 1;
    railHandle.setVisibility(inApp ? View.VISIBLE : View.GONE);
    if (inApp) showRailHint(); else closeRailHint();
    // Ana ekranda açık uygulama varken sol kenarda sabit "Hepsini kapat" tuşu görünür
    pipWin.setCloseAllVisible(onHome && stack.size() > 1);
  }

  View railHint;

  void closeRailHint() {
    if (railHint != null) { overlay.removeView(railHint); railHint = null; }
  }

  /** Sol tutamağı bir kez gösterir; "Anladım"a basılana ya da tutamak kullanılana kadar kalır. */
  void showRailHint() {
    if (railHint != null || getSharedPreferences("p", 0).getBoolean("rail_hint_seen2", false)) return;
    FrameLayout scrim = new FrameLayout(this);
    scrim.setBackgroundColor(0xB3000000);
    scrim.setClickable(true);

    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout preview = new LinearLayout(this);   // açılınca çıkacak tuşların ön izlemesi
    preview.setOrientation(LinearLayout.VERTICAL);
    preview.setBackground(round(0xFF202024));
    preview.setPadding(dp(4), dp(6), dp(4), dp(6));
    for (int res : new int[]{R.drawable.nav_home, R.drawable.nav_mic, R.drawable.nav_back}) preview.addView(railBtn(res, v -> {}));
    row.addView(preview);

    LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setPadding(dp(16), 0, 0, 0);
    TextView t = new TextView(this);
    t.setText("◀ Menü burada\n\nSol kenardaki ince beyaz çizgiye dokun\nya da sağa çek:\nAna ekran · Sesli komut · Geri");
    t.setTextColor(0xFFFFFFFF);
    t.setTextSize(19);
    col.addView(t);
    android.widget.Button ok = kb("Anladım", 1, dp(48), v -> {
      getSharedPreferences("p", 0).edit().putBoolean("rail_hint_seen2", true).apply();
      closeRailHint();
    });
    LinearLayout.LayoutParams okp = new LinearLayout.LayoutParams(dp(160), dp(48));
    okp.topMargin = dp(14);
    col.addView(ok, okp);
    row.addView(col);

    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL);
    lp.leftMargin = dp(40);
    scrim.addView(row, lp);
    // gerçek tutamağın yeri: kenarda yanıp sönen beyaz çizgi ve ok
    View mark = new View(this);
    GradientDrawable ml = new GradientDrawable();
    ml.setColor(0xFFFFFFFF);
    ml.setCornerRadius(dp(2));
    mark.setBackground(ml);
    FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(dp(4), dp(44), Gravity.START | Gravity.CENTER_VERTICAL);
    mlp.leftMargin = dp(3);
    scrim.addView(mark, mlp);
    android.animation.ObjectAnimator pulse = android.animation.ObjectAnimator.ofFloat(mark, "alpha", 1f, 0.2f);
    pulse.setDuration(600);
    pulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
    pulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
    pulse.start();
    railHint = scrim;
    overlay.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
  }

  void pokeRail() {
    ui.removeCallbacks(railHide);
    if (rail.getVisibility() == View.VISIBLE) ui.postDelayed(railHide, 4000);
  }

  void dockRail() {
    if (railDocked || rail.getVisibility() != View.VISIBLE) return;
    railDocked = true;
    rail.animate().alpha(0f).setDuration(200).withEndAction(() -> {
      if (!railDocked) return;
      rail.setVisibility(View.GONE);
      rail.setAlpha(1f);
      railHandle.setVisibility(View.VISIBLE);
    }).start();
  }

  void undockRail() {
    if (railHint != null) {
      getSharedPreferences("p", 0).edit().putBoolean("rail_hint_seen2", true).apply();
      closeRailHint();
    }
    railDocked = false;
    railHandle.setVisibility(View.GONE);
    rail.animate().cancel();
    rail.setAlpha(1f);
    rail.setTranslationX(-dp(60));
    rail.setVisibility(View.VISIBLE);
    rail.animate().translationX(0f).setDuration(180).start();
    pokeRail();
  }

  android.widget.ImageView railBtn(int icon, View.OnClickListener l) {
    android.widget.ImageView t = new android.widget.ImageView(this);
    t.setImageResource(icon);
    t.setColorFilter(0xFFFFFFFF);
    t.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
    t.setPadding(dp(9), dp(9), dp(9), dp(9));
    t.setFocusable(true);
    t.setOnClickListener(l);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
    lp.setMargins(dp(2), dp(2), dp(2), dp(2));
    t.setLayoutParams(lp);
    return t;
  }

  /** Ana ekrana döner. Açık uygulama kapanmaz: küçük pencereye (PiP) dönüşüp ana ekranda çalmaya devam eder. */
  void goHome() {
    overlay.removeAllViews();
    kbScrim = null;
    kbChip = null;
    content.setVisibility(View.VISIBLE);
    if (!onHome && stack.size() > 1) {
      Screen cur = stack.get(stack.size() - 1);
      onHome = true;
      shrink(cur);
    }
    Screen h = stack.get(0);
    host.setContent(h.root());
    h.start();
    updateBack();
    updateSearch();
  }

  /** Üstteki uygulamayı ana ekranda küçük pencereye alır; yayın ve ses kesilmez. */
  void shrink(Screen cur) {
    View v = cur.root();
    if (v == null || content.getWidth() <= 0 || content.getHeight() <= 0) {   // küçültülemiyorsa eskisi gibi kapatılır
      stack.remove(cur);
      keys.remove(cur);
      cur.destroy();
      onHome = stack.size() > 1;
      return;
    }
    if (cur instanceof MediaScreen && ((MediaScreen) cur).playingVideo) {
      // Medya'da video: liste ve kontroller değil yalnızca görüntü küçülsün
      MediaScreen m = (MediaScreen) cur;
      pipWasFull = m.fs;
      if (!m.fs) m.setFs(true);
    }
    if (cur instanceof TvScreen) {
      TvScreen t = (TvScreen) cur;
      pipWasFull = t.full;
      // Canlı TV'de kanal listesi değil yalnızca görüntü küçülsün
      if (!t.full && !"radio".equals(t.mode) && t.screen != null && t.screen.getVisibility() == View.VISIBLE) t.setFull(true);
    }
    pipScreen = cur;
    pipWin.show(v, content.getWidth(), content.getHeight(), PipRemote.of(cur));
  }

  void restoreFull(Screen s) {
    if (s instanceof TvScreen && !pipWasFull && ((TvScreen) s).full) ((TvScreen) s).setFull(false);
    if (s instanceof MediaScreen && !pipWasFull && ((MediaScreen) s).fs) ((MediaScreen) s).setFs(false);
  }

  /** Küçük pencereye dokunuldu ya da kutusuna basıldı: uygulama tam ekrana döner. */
  void expandPip() {
    if (pipScreen == null) return;
    Screen s = pipScreen;
    pipWin.hide();
    pipScreen = null;
    stack.get(0).stop();
    onHome = false;
    stack.remove(s);
    stack.add(s);
    host.setContent(s.root());
    restoreFull(s);
    s.start();
    updateBack();
    updateSearch();
  }

  /** Ana ekrandan başka uygulama açılırken küçük penceredeki uygulama durdurulur, yığında bekler. */
  void parkPip() {
    if (pipScreen == null) return;
    Screen p = pipScreen;
    pipWin.hide();
    pipScreen = null;
    restoreFull(p);
    if (p instanceof TvScreen) ((TvScreen) p).park();
    else if (p instanceof MediaScreen) ((MediaScreen) p).park();
    else p.stop();
  }

  /** ✕: küçük pencere ve içindeki uygulama kapanır. */
  void closePip() {
    if (pipScreen == null) return;
    Screen s = pipScreen;
    pipWin.hide();
    pipScreen = null;
    stack.remove(s);
    keys.remove(s);
    s.destroy();
    if (stack.size() <= 1) onHome = false;
    updateBack();
  }

  /** Sol kenardaki tuş: açık tüm uygulamalar kapanır, yalnızca ana ekran kalır. */
  void closeAllApps() {
    pipWin.hide();
    pipScreen = null;
    while (stack.size() > 1) {
      Screen s = stack.remove(stack.size() - 1);
      keys.remove(s);
      s.destroy();
    }
    onHome = false;
    updateBack();
  }

  /** Sağ üstteki Android Auto arama kutusu kaldırıldı; komutlar mikrofon düğmesiyle verilir. */
  void updateSearch() {
    try { getCarUiController().getSearchController().hideSearchBox(); } catch (Throwable ignored) {}
  }

  /** Ekrandaki geri düğmesi ve araç geri tuşu aynı işi yapar: pencere → tam ekran → önceki ekran. */
  boolean goBack() {
    if (overlay.getChildCount() > 0) {
      View top = overlay.getChildAt(overlay.getChildCount() - 1);
      if (top == kbScrim) closeKb(); else overlay.removeView(top);
      return true;
    }
    Screen t = top();
    if (t != null && t.onBack()) return true;
    if (!onHome && stack.size() > 1) { host.leave(); return true; }
    return false;
  }

  Screen top() { return stack.isEmpty() ? null : onHome ? stack.get(0) : stack.get(stack.size() - 1); }

  GradientDrawable round(int color) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(10));
    return d;
  }

  int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

  // ---- Tuşlar / yaşam döngüsü ----

  @Override public boolean onKeyDown(int k, KeyEvent e) {
    Screen t = top();
    if (t != null && t.onKey(e)) return true;
    return super.onKeyDown(k, e);
  }

  @Override public boolean onKeyUp(int k, KeyEvent e) {
    Screen t = top();
    if (t != null && t.onKey(e)) return true;
    return super.onKeyUp(k, e);
  }

  @Override public void onBackPressed() {
    if (!goBack()) super.onBackPressed();
  }

  @Override public void onStart() {
    super.onStart();
    Screen t = top();
    if (t != null) t.start();
    if (pipScreen != null) pipScreen.start();
  }

  @Override public void onStop() {
    super.onStop();
    Screen t = top();
    if (t != null) t.stop();
    if (pipScreen != null) pipScreen.stop();
  }

  @Override public void onDestroy() {
    alive = false;
    ui.removeCallbacksAndMessages(null);
    // Exit: çalan müzik ve radyo arkada çalmaya devam eder (AudioKeep), diğer ekranlar kapanır
    for (Screen s : stack) {
      boolean kept = (s instanceof MediaScreen && ((MediaScreen) s).survive())
          || (s instanceof TvScreen && ((TvScreen) s).survive())
          || (s instanceof YouTubeScreen && ((YouTubeScreen) s).survive());
      if (!kept) s.destroy();
    }
    stack.clear();
    super.onDestroy();
  }
}
// HizliTV/app/src/main/java/tr/hizli/tv/HizliCarActivity.java
// 1. Sınıf alanı:
private DashboardWidgets dashboardWidgets;

// 2. onCreate(Bundle savedInstanceState) içinde setContentView(...) sonrasında:
android.view.View content = findViewById(android.R.id.content);
if (content instanceof android.widget.FrameLayout) {
    android.widget.FrameLayout rootFrameLayout = (android.widget.FrameLayout) content;
    dashboardWidgets = new DashboardWidgets(this, rootFrameLayout);
}

// 3. onDestroy() içinde:
if (dashboardWidgets != null) {
    dashboardWidgets.release();
    dashboardWidgets = null;
}
