package tr.hizli.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ana ekranda, kanalın son videosu için küçük bir kart: önizleme, başlık, ▶ (kartta oynat), ⛶ (büyük aç),
 * 👍 (videoyu açar, beğeni YouTube'da yapılır), ✕ (bu videoyu bir daha gösterme).
 * Video, kanalın RSS akışından (YT_CHANNEL) okunur; sadece son 14 gündeki video gösterilir.
 */
final class VideoCard {
  final Context c;
  final Host host;
  final FrameLayout parent;
  final LinearLayout stack;
  final float d;
  FrameLayout card, media;
  ImageView thumb;
  WebView web;
  String id, title;
  boolean playing, dead;

  VideoCard(Context c, Host host, FrameLayout parent, LinearLayout stack) {
    this.c = c; this.host = host; this.parent = parent; this.stack = stack;
    d = c.getResources().getDisplayMetrics().density;
  }

  int dp(int v) { return (int) (v * d); }

  /** Ana ekran açılınca bir kez çağrılır; arka planda videoyu bulur. */
  void load() {
    if (BuildConfig.YT_CHANNEL.isEmpty()) return;
    new Thread(() -> {
      try {
        String xml = VideoNotify.fetch("https://www.youtube.com/feeds/videos.xml?channel_id=" + BuildConfig.YT_CHANNEL);
        if (xml == null) return;
        int e = xml.indexOf("<entry>");
        if (e < 0) return;
        String entry = xml.substring(e);
        Matcher mi = Pattern.compile("<yt:videoId>([^<]+)</yt:videoId>").matcher(entry);
        Matcher mt = Pattern.compile("<title>([^<]*)</title>").matcher(entry);
        Matcher mp = Pattern.compile("<published>([^<]+)</published>").matcher(entry);
        if (!mi.find()) return;
        final String vid = mi.group(1).trim();
        final String t = mt.find() ? VideoNotify.unescape(mt.group(1)) : "Yeni video";
        if (c.getSharedPreferences("p", 0).getString("card_closed", "").equals(vid)) return;
        if (mp.find()) {
          try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            long age = System.currentTimeMillis() - f.parse(mp.group(1).substring(0, 19)).getTime();
            if (age > 14L * 24 * 3600 * 1000) return;
          } catch (Exception ignored) {}
        }
        Bitmap bmp = null;
        try {
          HttpURLConnection h = (HttpURLConnection) new URL("https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg").openConnection();
          h.setConnectTimeout(10000); h.setReadTimeout(15000);
          try (InputStream in = h.getInputStream()) { bmp = BitmapFactory.decodeStream(in); }
        } catch (Exception ignored) {}
        final Bitmap b = bmp;
        host.post(() -> { if (!dead) show(vid, t, b); });
      } catch (Exception ignored) {}
    }).start();
  }

  GradientDrawable round(int color, int r) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(r));
    return g;
  }

  TextView btn(String s, View.OnClickListener l) {
    TextView t = new TextView(c);
    t.setText(s);
    t.setTextSize(16);
    t.setTextColor(0xFFFFFFFF);
    t.setGravity(Gravity.CENTER);
    t.setBackground(round(Theme.c(0xFF3B1F8F), 10));
    t.setOnClickListener(l);
    t.setFocusable(true);
    return t;
  }

  void show(String vid, String t, Bitmap bmp) {
    id = vid; title = t;
    card = new FrameLayout(c);
    card.setBackground(round(0xF2140A30, 14));
    LinearLayout row = new LinearLayout(c);
    row.setPadding(dp(8), dp(8), dp(8), dp(8));
    card.addView(row, new FrameLayout.LayoutParams(-1, -2));

    media = new FrameLayout(c);
    media.setBackground(round(0xFF000000, 8));
    thumb = new ImageView(c);
    thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
    if (bmp != null) thumb.setImageBitmap(bmp);
    thumb.setOnClickListener(v -> play());
    media.addView(thumb, new FrameLayout.LayoutParams(-1, -1));
    TextView pb = new TextView(c);
    pb.setText("▶");
    pb.setTextSize(22);
    pb.setTextColor(0xFFFFFFFF);
    pb.setGravity(Gravity.CENTER);
    pb.setBackground(round(0x99000000, 20));
    media.addView(pb, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
    pb.setOnClickListener(v -> play());
    media.setClipToOutline(true);
    row.addView(media, new LinearLayout.LayoutParams(dp(150), dp(84)));

    LinearLayout info = new LinearLayout(c);
    info.setOrientation(LinearLayout.VERTICAL);
    info.setPadding(dp(10), 0, 0, 0);
    TextView lab = new TextView(c);
    lab.setText("Yeni videom");
    lab.setTextSize(11);
    lab.setTextColor(Theme.c(0xFFC9B6F5));
    info.addView(lab);
    TextView tt = new TextView(c);
    tt.setText(t);
    tt.setTextSize(14);
    tt.setTextColor(0xFFFFFFFF);
    tt.setTypeface(null, android.graphics.Typeface.BOLD);
    tt.setMaxLines(2);
    tt.setEllipsize(android.text.TextUtils.TruncateAt.END);
    info.addView(tt, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout btns = new LinearLayout(c);
    LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, dp(34), 1);
    bl.rightMargin = dp(6);
    btns.addView(btn("▶", v -> { if (playing) stopPlay(); else play(); }), bl);
    btns.addView(btn("⛶", v -> host.open("ytvideo:" + id)), bl);
    btns.addView(btn("👍", v -> { host.toast("Beğenmek için videoyu açıp YouTube'da 👍 düğmesine basın"); host.open("ytvideo:" + id); }), bl);
    btns.addView(btn("✕", v -> close()), new LinearLayout.LayoutParams(0, dp(34), 1));
    info.addView(btns, new LinearLayout.LayoutParams(-1, -2));
    row.addView(info, new LinearLayout.LayoutParams(0, dp(84), 1));

    int w = Math.min(dp(430), (int) (parent.getWidth() * 0.9f));
    if (w <= 0) w = dp(400);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, -2);
    lp.gravity = Gravity.CENTER_HORIZONTAL;
    lp.topMargin = dp(10);
    stack.addView(card, lp);
  }

  /** Kartta küçük oynatıcı: önizleme yerine YouTube'un gömülü oynatıcısı açılır, kart biraz büyür. */
  void play() {
    if (playing || card == null) return;
    playing = true;
    web = new WebView(c);
    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setMediaPlaybackRequiresUserGesture(false);
    web.setBackgroundColor(0xFF000000);
    web.setWebViewClient(YouTubeScreen.webClient());
    String html = "<html><body style='margin:0;background:#000'><iframe width='100%' height='100%' style='border:0;position:absolute;inset:0' "
        + "src='https://www.youtube.com/embed/" + id + "?autoplay=1&playsinline=1&rel=0&modestbranding=1' "
        + "allow='autoplay; encrypted-media; picture-in-picture' allowfullscreen></iframe></body></html>";
    web.loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "UTF-8", null);
    media.addView(web, new FrameLayout.LayoutParams(-1, -1));
    resize(dp(270), dp(152));
  }

  void stopPlay() {
    if (!playing) return;
    playing = false;
    if (web != null) { media.removeView(web); web.destroy(); web = null; }
    resize(dp(150), dp(84));
  }

  void resize(int w, int h) {
    LinearLayout row = (LinearLayout) card.getChildAt(0);
    row.getChildAt(0).setLayoutParams(new LinearLayout.LayoutParams(w, h));
    row.getChildAt(1).setLayoutParams(new LinearLayout.LayoutParams(0, h, 1));
    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
    lp.width = Math.min(dp(430) + (w - dp(150)), (int) (parent.getWidth() * 0.95f));
    card.setLayoutParams(lp);
  }

  /** ✕: bu video için kart bir daha çıkmaz; yeni video gelince yine çıkar. */
  void close() {
    c.getSharedPreferences("p", 0).edit().putString("card_closed", id).apply();
    stopPlay();
    if (card != null) { stack.removeView(card); card = null; }
  }

  void pause() { if (web != null) web.onPause(); }
  void resume() { if (web != null) web.onResume(); }

  void destroy() {
    dead = true;
    if (web != null) { try { web.destroy(); } catch (Exception ignored) {} web = null; }
  }
}
