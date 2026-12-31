package tr.hizli.tv;

import android.content.Context;
import android.content.ContextWrapper;
import android.view.KeyEvent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;

/** YouTube / YouTube Music ekranı. Telefonda ve Android Auto'da aynı. */
final class YouTubeScreen extends ContextWrapper implements Screen {
  final Host host;
  /** true: YouTube Music (music.youtube.com), false: YouTube */
  final boolean music;
  /** Bildirimden açılınca doğrudan bu video açılır */
  String startUrl;
  WebView web;
  FrameLayout root;
  View video;
  WebChromeClient.CustomViewCallback callback;

  YouTubeScreen(Context base, Host host) { this(base, host, false); }

  YouTubeScreen(Context base, Host host, boolean music) {
    super(base);
    this.host = host;
    this.music = music;
  }

  String home() { return music ? "https://music.youtube.com" : "https://m.youtube.com"; }

  String searchUrl(String q) throws java.io.UnsupportedEncodingException {
    String e = java.net.URLEncoder.encode(q, "UTF-8");
    return music ? "https://music.youtube.com/search?q=" + e : "https://m.youtube.com/results?search_query=" + e;
  }

  /** Yazıyla ya da sesle gelen aramayı YouTube'da açar. */
  void search(String text) {
    String q = text == null ? "" : text.trim();
    if (q.isEmpty() || web == null) return;
    try { web.loadUrl(searchUrl(q)); } catch (Exception ignored) {}
  }

  @Override public View root() { return root; }

  @Override public void create() {
    // Arkada kalan YouTube Music varsa aynı sayfadan devam edilir; başka bir şey açılıyorsa arkadaki müzik / radyo kapanır
    String kept = music ? AudioKeep.takeWeb() : null;
    if (!music) AudioKeep.release();
    if (kept != null && startUrl == null) startUrl = kept;
    host.keepScreenOn();
    root = new FrameLayout(this);
    web = new KbWebView(this);
    root.addView(web);

    float d = getResources().getDisplayMetrics().density;

    // Telefonda sesle arama: telefonun kendi ses tanıma ekranı açılır (araçta Android Auto'nun arama kutusu kullanılır)
    if (getBaseContext() instanceof YouTubeActivity) {
      android.widget.ImageView mic = new android.widget.ImageView(this);
      mic.setImageResource(R.drawable.nav_mic);
      mic.setPadding((int) (12 * d), (int) (12 * d), (int) (12 * d), (int) (12 * d));
      GradientDrawable mbg = new GradientDrawable();
      mbg.setColor(music ? 0xDDE53935 : 0xDDCC0000);
      mbg.setCornerRadius(24 * d);
      mic.setBackground(mbg);
      mic.setOnClickListener(v -> ((YouTubeActivity) getBaseContext()).voiceSearch());
      FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams((int) (48 * d), (int) (48 * d), Gravity.BOTTOM | Gravity.END);
      mp.setMargins(0, 0, (int) (12 * d), (int) (128 * d));
      root.addView(mic, mp);
    }

    host.setContent(root);
    web.getSettings().setJavaScriptEnabled(true);
    web.getSettings().setDomStorageEnabled(true);
    // Şarkı geçişlerinde dokunmadan çalmaya devam etsin
    web.getSettings().setMediaPlaybackRequiresUserGesture(false);
    if (music) {
      // YouTube Music, WebView kimliğini görünce "uygulamayı indir" sayfası gösterebiliyor;
      // normal Chrome tarayıcısı gibi görünür
      String ua = web.getSettings().getUserAgentString();
      web.getSettings().setUserAgentString(ua.replace("; wv", "").replace("Version/4.0 ", ""));
    }
    web.setFocusable(true);
    web.setFocusableInTouchMode(true);
    if (getBaseContext() instanceof CarUi) {
      // Araç ekranında kasmayı azalt: sayfa işlemi öncelikli tutulur
      if (android.os.Build.VERSION.SDK_INT >= 26)
        web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
    }
    if (getBaseContext() instanceof CarUi) web.setTag("car");
    WebKeys.install(web, host);
    web.setWebViewClient(webClient());
    web.setWebChromeClient(new WebChromeClient() {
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
    // Sesli komuttan gelen arama ("YouTube Müge Anlı aç"): doğrudan arama sayfası açılır
    String first = null;
    if (Voice.pendingYt != null) {
      boolean fresh = System.currentTimeMillis() - Voice.pendingYtAt < 60000 && Voice.pendingYtMusic == music;
      if (fresh) { try { first = searchUrl(Voice.pendingYt); } catch (Exception ignored) {} }
      if (fresh || System.currentTimeMillis() - Voice.pendingYtAt >= 60000) Voice.pendingYt = null;
    }
    if (first != null) web.loadUrl(first);
    else web.loadUrl(startUrl != null && startUrl.startsWith("https://") ? startUrl : home());
  }

  @Override public boolean onBack() {
    if (video != null) { web.getWebChromeClient().onHideCustomView(); return true; }
    if (web.canGoBack()) { web.goBack(); return true; }
    return false;
  }

  /**
   * YouTube sayfaları "uygulamada aç" diye intent:// gibi adreslere yönlendirir; WebView bunları
   * açamaz ve hata sayfası çıkar. Bu adresler yok sayılır, sayfa yerinde kalır.
   */
  static WebViewClient webClient() {
    return new WebViewClient() {
      @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap b) { WebKeys.inject(v); AdBlock.inject(v, url); }
      @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, android.webkit.WebResourceRequest r) {
        android.webkit.WebResourceResponse x = AdBlock.intercept(r);
        return x != null ? x : super.shouldInterceptRequest(v, r);
      }
      @Override public void onPageFinished(WebView v, String url) {
        WebKeys.inject(v);
        AdBlock.inject(v, url);
        if ("car".equals(v.getTag())) v.evaluateJavascript(CAR_CSS, null);
      }
      @Override public boolean shouldOverrideUrlLoading(WebView v, android.webkit.WebResourceRequest r) {
        return !isWeb(r.getUrl().toString());
      }
      @Override public boolean shouldOverrideUrlLoading(WebView v, String url) {
        return !isWeb(url);
      }
    };
  }

  /** Tam ekranda aracın sağ üst tuşu YouTube'un arama tuşunu kapatmasın: üst çubuk sağdan içeri çekilir. */
  static final String CAR_CSS = "(function(){if(document.getElementById('faros-car'))return;"
      + "var s=document.createElement('style');s.id='faros-car';"
      + "s.textContent='ytm-mobile-topbar-renderer,ytmusic-nav-bar{padding-right:72px!important;box-sizing:border-box!important}';"
      + "(document.head||document.documentElement).appendChild(s);})()";

  static boolean isWeb(String u) {
    String l = u.toLowerCase(java.util.Locale.ROOT);
    return l.startsWith("http://") || l.startsWith("https://") || l.startsWith("about:") || l.startsWith("data:")
        || l.startsWith("blob:") || l.startsWith("javascript:");
  }

  /** Direksiyon / medya tuşları: sonraki, önceki, oynat-duraklat. */
  @Override public boolean onKey(KeyEvent e) {
    int k = e.getKeyCode();
    String js;
    if (k == KeyEvent.KEYCODE_MEDIA_NEXT) {
      js = "var b=document.querySelector('.next-button,.ytp-next-button,button[aria-label*=\"Next\"],button[aria-label*=\"Sonraki\"]');if(b)b.click();";
    } else if (k == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
      js = music ? "var b=document.querySelector('.previous-button,button[aria-label*=\"Previous\"],button[aria-label*=\"Önceki\"]');if(b)b.click();"
          : "var v=document.querySelector('video');if(v)v.currentTime=0;";
    } else if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE) {
      js = "var v=document.querySelector('video');if(v){if(" + (k == KeyEvent.KEYCODE_MEDIA_PLAY ? "true" : k == KeyEvent.KEYCODE_MEDIA_PAUSE ? "false" : "v.paused")
          + ")v.play();else v.pause();}";
    } else return false;
    if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && web != null) web.evaluateJavascript(js, null);
    return true;
  }
  @Override public void start() { web.onResume(); MediaKeys.attach(this, this); }
  @Override public void stop() { web.onPause(); MediaKeys.detach(this); }
  @Override public void destroy() { MediaKeys.detach(this); root.removeView(web); web.destroy(); }

  /** Araç ekranı kapanırken (Exit) YouTube Music sayfası ekransız canlı tutulur. true: devredildi, destroy() çağrılmaz. */
  boolean survive() {
    if (!music || web == null || root == null || video != null) return false;
    MediaKeys.detach(this);
    root.removeView(web);
    web.onResume();   // ekrandan çıkarken durdurulmuş olabilir: sayfa ve ses akmaya devam etsin
    AudioKeep.holdWeb(getApplicationContext(), this);
    return true;
  }

  /** AudioKeep: arkada tutulan sayfa artık gerekmiyor. */
  void destroyHeld() {
    if (web == null) return;
    try { web.stopLoading(); web.destroy(); } catch (Throwable ignored) {}
    web = null;
  }
}
