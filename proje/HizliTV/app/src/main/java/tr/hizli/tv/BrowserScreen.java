package tr.hizli.tv;

import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Tarayıcı: açılış sayfasında kısayollar, adres çubuğu (araçta ekran klavyesiyle), kısayol ekle/sil. Telefonda ve Android Auto'da aynı. */
final class BrowserScreen extends ContextWrapper implements Screen {
  static final String KEY = "browser_shortcuts";
  static final String BASE = "https://faros.local/";
  static final String BEIN = "https://www.beinconnect.com.tr/";
  static final String TOD = "https://www.todtv.com.tr/";

  final Host host;
  WebView web;
  FrameLayout root;
  View video;
  WebChromeClient.CustomViewCallback callback;
  boolean onStart = true;

  /** beIN CONNECT gibi tek siteye ayrılmış mod: açılış adresi sabit, kısayol sayfası yok. */
  final String fixedUrl;
  boolean desktop;

  BrowserScreen(Context base, Host host) { this(base, host, null); }

  BrowserScreen(Context base, Host host, String fixedUrl) {
    super(base);
    this.host = host;
    this.fixedUrl = fixedUrl;
  }

  void setDesktop(boolean on) {
    desktop = on;
    String ua = web.getSettings().getUserAgentString();
    if (on) {
      web.getSettings().setUserAgentString("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36");
      web.getSettings().setUseWideViewPort(true);
      web.getSettings().setLoadWithOverviewMode(true);
    } else {
      web.getSettings().setUserAgentString(null);
      web.getSettings().setUserAgentString(web.getSettings().getUserAgentString().replace("; wv", "").replace("Version/4.0 ", ""));
    }
    web.reload();
  }

  static final class Item {
    final String name, url;
    Item(String n, String u) { name = n; url = u; }
  }

  List<Item> load() {
    List<Item> out = new ArrayList<>();
    String s = getSharedPreferences("p", 0).getString(KEY, null);
    try {
      if (s == null) {
        out.add(new Item("Google", "https://www.google.com"));
        out.add(new Item("Vikipedi", "https://tr.wikipedia.org"));
        out.add(new Item("Hava durumu", "https://www.mgm.gov.tr"));
        out.add(new Item("Haberler", "https://www.trthaber.com"));
        return out;
      }
      JSONArray a = new JSONArray(s);
      for (int i = 0; i < a.length(); i++) {
        JSONObject o = a.getJSONObject(i);
        out.add(new Item(o.getString("n"), o.getString("u")));
      }
    } catch (Exception ignored) {}
    return out;
  }

  void save(List<Item> items) {
    JSONArray a = new JSONArray();
    try { for (Item it : items) a.put(new JSONObject().put("n", it.name).put("u", it.url)); } catch (Exception ignored) {}
    getSharedPreferences("p", 0).edit().putString(KEY, a.toString()).apply();
  }

  static String esc(String s) {
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
  }

  /** Açılış sayfası: kısayol kutuları. */
  void showHome() {
    int[] cols = {0xFFE5484D, 0xFF7C5CFF, 0xFF0EA5A4, 0xFFE08A00, 0xFF2E7D32, 0xFF1976D2, 0xFFB0186A};
    StringBuilder h = new StringBuilder("<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>"
        + "<style>body{margin:0;background:" + Theme.hex(0xFF150A33) + ";color:#f4f0ff;font-family:sans-serif;padding:20px 16px 120px}"
        + "h1{font-size:20px;margin:0 0 18px;font-weight:600}.g{display:grid;grid-template-columns:repeat(auto-fill,minmax(112px,1fr));gap:14px}"
        + "a{display:block;text-align:center;text-decoration:none;color:#f4f0ff;background:#ffffff14;border-radius:16px;padding:16px 6px;font-size:15px;word-break:break-word}"
        + ".i{width:52px;height:52px;border-radius:50%;margin:0 auto 8px;display:flex;align-items:center;justify-content:center;font-size:24px;font-weight:700;color:#fff}"
        + "p{color:" + Theme.hex(0xFFBDB2E0) + ";font-size:14px}</style></head><body><h1>Kısayollar</h1><div class='g'>");
    List<Item> items = load();
    for (int i = 0; i < items.size(); i++) {
      Item it = items.get(i);
      String letter = it.name.isEmpty() ? "?" : it.name.substring(0, 1).toUpperCase(new java.util.Locale("tr"));
      h.append("<a href=\"").append(esc(it.url)).append("\"><div class='i' style='background:#")
          .append(String.format("%06X", cols[i % cols.length] & 0xFFFFFF)).append("'>").append(esc(letter)).append("</div>")
          .append(esc(it.name)).append("</a>");
    }
    h.append("</div>");
    if (items.isEmpty()) h.append("<p>Henüz kısayol yok. Bir siteye girip ⭐ düğmesiyle ekleyin.</p>");
    h.append("</body></html>");
    web.loadDataWithBaseURL(BASE, h.toString(), "text/html", "utf-8", null);
    onStart = true;
  }

  /** Yazılan metin adres ise açar, değilse arama yapar. */
  void go(String text) {
    String t = text == null ? "" : text.trim();
    if (t.isEmpty()) return;
    String l = t.toLowerCase(java.util.Locale.ROOT);
    String url;
    if (l.startsWith("http://") || l.startsWith("https://")) url = t;
    else if (!t.contains(" ") && t.contains(".")) url = "https://" + t;
    else {
      try { url = "https://www.google.com/search?q=" + java.net.URLEncoder.encode(t, "UTF-8"); }
      catch (Exception e) { return; }
    }
    onStart = false;
    web.loadUrl(url);
  }

  void addShortcut() {
    final String url = web.getUrl();
    if (url == null || url.startsWith(BASE) || url.startsWith("data:") || url.startsWith("about:")) {
      host.toast("Önce bir siteye girin");
      return;
    }
    String title = web.getTitle();
    String h = null;
    try { h = java.net.URI.create(url).getHost(); } catch (Exception ignored) {}
    host.prompt("Kısayol adı", title == null || title.isEmpty() ? (h == null ? "Site" : h) : title, n -> {
      String name = n.trim();
      if (name.isEmpty()) return;
      List<Item> all = load();
      all.add(new Item(name, url));
      save(all);
      host.toast("Kısayol eklendi: " + name);
    });
  }

  void removeShortcut() {
    final List<Item> all = load();
    if (all.isEmpty()) { host.toast("Silinecek kısayol yok"); return; }
    String[] names = new String[all.size()];
    for (int i = 0; i < names.length; i++) names[i] = all.get(i).name;
    host.pick("Silinecek kısayol", names, -1, i -> {
      Item gone = all.remove(i);
      save(all);
      host.toast(gone.name + " silindi");
      if (onStart) showHome();
    });
  }

  void menu() {
    host.pick("Tarayıcı", new String[]{"⭐ Bu siteyi kısayol yap", "🗑 Kısayol sil", "🔄 Yenile", "🏠 Kısayollar sayfası"}, -1, i -> {
      if (i == 0) addShortcut();
      else if (i == 1) removeShortcut();
      else if (i == 2) web.reload();
      else showHome();
    });
  }

  TextView button(String label, View.OnClickListener l, float d) {
    TextView t = new TextView(this);
    t.setText(label);
    t.setTextColor(Color.WHITE);
    t.setTextSize(18);
    t.setGravity(Gravity.CENTER);
    t.setPadding((int) (16 * d), 0, (int) (16 * d), 0);
    GradientDrawable g = new GradientDrawable();
    g.setColor(0xDD1976D2);
    g.setCornerRadius(24 * d);
    t.setBackground(g);
    t.setOnClickListener(l);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, (int) (48 * d));
    lp.setMargins((int) (6 * d), 0, 0, 0);
    t.setLayoutParams(lp);
    return t;
  }

  android.widget.ImageView iconPill(int icon, String desc, View.OnClickListener l, float d) {
    android.widget.ImageView b = new android.widget.ImageView(this);
    b.setImageResource(icon);
    b.setContentDescription(desc);
    int p = (int) (12 * d);
    b.setPadding(p, p, p, p);
    GradientDrawable g = new GradientDrawable();
    g.setColor(0xDD1976D2);
    g.setCornerRadius(24 * d);
    b.setBackground(g);
    b.setFocusable(true);
    b.setOnClickListener(l);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (48 * d), (int) (48 * d));
    lp.setMargins((int) (6 * d), 0, 0, 0);
    b.setLayoutParams(lp);
    return b;
  }

  android.widget.ImageView navButton(int icon, String desc, View.OnClickListener l, float d) {
    android.widget.ImageView b = new android.widget.ImageView(this);
    b.setImageResource(icon);
    b.setColorFilter(Color.WHITE);
    b.setContentDescription(desc);
    int p = (int) (7 * d);
    b.setPadding(p, p, p, p);
    b.setFocusable(true);
    if (l != null) b.setOnClickListener(l);
    b.setLayoutParams(new LinearLayout.LayoutParams((int) (36 * d), (int) (36 * d)));
    return b;
  }

  Dock dock;

  @Override public View root() { return root; }

  @Override public void create() {
    Theme.load(this);
    host.keepScreenOn();
    root = new FrameLayout(this);
    web = new KbWebView(this);
    root.addView(web);
    float d = getResources().getDisplayMetrics().density;

    DockLayout bar = new DockLayout(this);
    bar.setOrientation(LinearLayout.HORIZONTAL);
    if (fixedUrl != null) {
      // Küçük, sağ kenara yaslı, yarı saydam dikey çubuk (sayfayı kapatmaz)
      bar.setOrientation(LinearLayout.VERTICAL);
      GradientDrawable bgd = new GradientDrawable();
      bgd.setColor(0x66000000);
      bgd.setCornerRadii(new float[]{18 * d, 18 * d, 0, 0, 0, 0, 18 * d, 18 * d});
      bar.setBackground(bgd);
      bar.setPadding((int) (3 * d), (int) (3 * d), 0, (int) (3 * d));
      bar.setAlpha(0.8f);
      bar.addView(navButton(R.drawable.nav_home, "Başa dön", v -> web.loadUrl(fixedUrl), d));
      final android.widget.ImageView desk = navButton(R.drawable.nav_desktop, "Masaüstü görünümü", null, d);
      desk.setOnClickListener(v -> {
        setDesktop(!desktop);
        desk.setColorFilter(desktop ? 0xFF4FC3F7 : Color.WHITE);
      });
      bar.addView(desk);
      bar.addView(navButton(R.drawable.nav_refresh, "Yenile", v -> web.reload(), d));
    } else {
      bar.addView(iconPill(R.drawable.nav_home, "Kısayollar", v -> showHome(), d));
      bar.addView(iconPill(R.drawable.nav_keyboard, "Adres / Ara", v -> host.prompt("Adres ya da aranacak söz", "", this::go), d));
      bar.addView(iconPill(R.drawable.nav_star, "Kısayol yap", v -> addShortcut(), d));
      bar.addView(iconPill(R.drawable.nav_more, "Menü", v -> menu(), d));
    }
    FrameLayout.LayoutParams bp = fixedUrl != null
        ? new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL)
        : new FrameLayout.LayoutParams(-2, (int) (48 * d), Gravity.BOTTOM | Gravity.END);
    if (fixedUrl == null) bp.setMargins(0, 0, (int) (12 * d), (int) (72 * d));
    root.addView(bar, bp);

    // 5 saniye dokunulmazsa düğmeler sağ kenara çekilir; küçük tutamağa basınca geri gelir
    android.widget.ImageView handle = new android.widget.ImageView(this);
    handle.setImageResource(R.drawable.nav_back);
    handle.setColorFilter(Color.WHITE);
    handle.setPadding((int) (3 * d), (int) (14 * d), (int) (3 * d), (int) (14 * d));
    GradientDrawable hbg = new GradientDrawable();
    hbg.setColor(0x88000000);
    hbg.setCornerRadii(new float[]{14 * d, 14 * d, 0, 0, 0, 0, 14 * d, 14 * d});
    handle.setBackground(hbg);
    handle.setContentDescription("Düğmeleri göster");
    FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams((int) (24 * d), (int) (56 * d),
        fixedUrl != null ? (Gravity.END | Gravity.CENTER_VERTICAL) : (Gravity.BOTTOM | Gravity.END));
    if (fixedUrl == null) hp.setMargins(0, 0, 0, (int) (76 * d));
    root.addView(handle, hp);
    dock = new Dock(bar, handle, true);

    host.setContent(root);
    web.getSettings().setJavaScriptEnabled(true);
    web.getSettings().setDomStorageEnabled(true);
    web.getSettings().setMediaPlaybackRequiresUserGesture(false);
    web.getSettings().setSupportZoom(true);
    web.getSettings().setBuiltInZoomControls(true);
    web.getSettings().setDisplayZoomControls(false);
    web.getSettings().setUserAgentString(web.getSettings().getUserAgentString().replace("; wv", "").replace("Version/4.0 ", ""));
    WebKeys.install(web, host);
    web.setWebViewClient(YouTubeScreen.webClient());
    web.setWebChromeClient(new WebChromeClient() {
      // Korumalı (DRM) yayınlar için gerekli izin
      @Override public void onPermissionRequest(final android.webkit.PermissionRequest r) {
        host.post(() -> { try { r.grant(r.getResources()); } catch (Exception ignored) {} });
      }
      @Override public void onShowCustomView(View v, CustomViewCallback c) {
        video = v; callback = c;
        root.addView(v);
        web.setVisibility(View.GONE);
        host.fullscreen(true);
      }
      @Override public void onHideCustomView() {
        if (video == null) return;
        root.removeView(video);
        video = null;
        web.setVisibility(View.VISIBLE);
        host.fullscreen(false);
        callback.onCustomViewHidden();
      }
    });
    if (fixedUrl != null) { onStart = false; web.loadUrl(fixedUrl); return; }
    showHome();
    // Sesli komuttan gelen adres / arama (en çok 1 dakika geçerli)
    if (Voice.pendingBrowser != null) {
      String q = Voice.pendingBrowser;
      boolean fresh = System.currentTimeMillis() - Voice.pendingBrowserAt < 60000;
      Voice.pendingBrowser = null;
      if (fresh) go(q);
    }
  }

  @Override public boolean onBack() {
    if (video != null) { web.getWebChromeClient().onHideCustomView(); return true; }
    if (web.canGoBack()) { web.goBack(); return true; }
    return false;
  }

  /** Direksiyon / medya tuşu: sayfadaki videoyu oynat-duraklat. */
  @Override public boolean onKey(KeyEvent e) {
    int k = e.getKeyCode();
    if (k != KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && k != KeyEvent.KEYCODE_MEDIA_PLAY && k != KeyEvent.KEYCODE_MEDIA_PAUSE) return false;
    if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && web != null)
      web.evaluateJavascript("var v=document.querySelector('video');if(v){if(v.paused)v.play();else v.pause();}", null);
    return true;
  }
  @Override public void start() { web.onResume(); MediaKeys.attach(this, this); }
  @Override public void stop() { web.onPause(); MediaKeys.detach(this); }
  @Override public void destroy() { if (dock != null) dock.stop(); MediaKeys.detach(this); root.removeView(web); web.destroy(); }
}
