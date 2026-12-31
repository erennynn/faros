package tr.hizli.tv;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Ana ekranda yönetici duyurusu kartı. Duyuru, yönetici sayfasının yazdığı duyuru.txt'den okunur
 * (ilk satır başlık, sonrası mesaj, isteğe bağlı son satır "link: https://..."). ✕ ile kapatılır; yeni duyuru gelince yine çıkar.
 */
final class AnnounceCard {
  final Context c;
  final Host host;
  final FrameLayout parent;
  final LinearLayout stack;
  final float d;
  View card;
  boolean dead;

  AnnounceCard(Context c, Host host, FrameLayout parent, LinearLayout stack) {
    this.c = c; this.host = host; this.parent = parent; this.stack = stack;
    d = c.getResources().getDisplayMetrics().density;
  }

  int dp(int v) { return (int) (v * d); }

  void load() {
    if (BuildConfig.UPDATE_REPO.isEmpty()) return;
    new Thread(() -> {
      try {
        String t = null;
        try { t = VideoNotify.fetch("https://raw.githubusercontent.com/" + BuildConfig.UPDATE_REPO + "/duyuru/duyuru.txt"); } catch (Exception ignored) {}
        if (t == null) t = VideoNotify.fetch("https://raw.githubusercontent.com/" + BuildConfig.UPDATE_REPO + "/main/duyuru.txt");
        if (t == null) return;
        t = t.trim();
        if (t.isEmpty()) return;
        final String key = Integer.toString(t.hashCode());
        if (c.getSharedPreferences("p", 0).getString("ann_closed", "").equals(key)) return;
        String title, body, link = "";
        int nl = t.indexOf('\n');
        title = nl < 0 ? "Duyuru" : t.substring(0, nl).trim();
        body = nl < 0 ? t : t.substring(nl + 1).trim();
        int li = body.lastIndexOf("\nlink:");
        if (li >= 0) { link = body.substring(li + 6).trim(); body = body.substring(0, li).trim(); }
        else if (body.startsWith("link:")) { link = body.substring(5).trim(); body = ""; }
        if (body.isEmpty() && nl < 0) title = "Duyuru";
        final String ft = title, fb = body.isEmpty() && nl >= 0 ? "" : body, fl = link.startsWith("https://") ? link : "";
        host.post(() -> { if (!dead) show(key, ft, fb, fl); });
      } catch (Exception ignored) {}
    }).start();
  }

  GradientDrawable round(int color, int r) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(r));
    return g;
  }

  TextView btn(String s, int w, View.OnClickListener l) {
    TextView t = new TextView(c);
    t.setText(s);
    t.setTextSize(15);
    t.setTextColor(0xFFFFFFFF);
    t.setGravity(Gravity.CENTER);
    t.setBackground(round(Theme.c(0xFF3B1F8F), 10));
    t.setPadding(dp(14), 0, dp(14), 0);
    t.setOnClickListener(l);
    t.setFocusable(true);
    return t;
  }

  void show(final String key, String title, String body, final String link) {
    LinearLayout box = new LinearLayout(c);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setBackground(round(0xF2140A30, 14));
    box.setPadding(dp(14), dp(10), dp(10), dp(10));

    LinearLayout head = new LinearLayout(c);
    head.setGravity(Gravity.CENTER_VERTICAL);
    TextView lab = new TextView(c);
    lab.setText("📢 " + title);
    lab.setTextSize(15);
    lab.setTextColor(0xFFFFFFFF);
    lab.setTypeface(null, android.graphics.Typeface.BOLD);
    lab.setMaxLines(2);
    lab.setEllipsize(android.text.TextUtils.TruncateAt.END);
    head.addView(lab, new LinearLayout.LayoutParams(0, -2, 1));
    TextView x = btn("✕", 0, v -> {
      c.getSharedPreferences("p", 0).edit().putString("ann_closed", key).apply();
      stack.removeView(card);
      card = null;
    });
    x.setPadding(0, 0, 0, 0);
    head.addView(x, new LinearLayout.LayoutParams(dp(36), dp(34)));
    box.addView(head, new LinearLayout.LayoutParams(-1, -2));

    if (!body.isEmpty()) {
      TextView m = new TextView(c);
      m.setText(body);
      m.setTextSize(13);
      m.setTextColor(0xFFE6DDFB);
      m.setMaxLines(4);
      m.setEllipsize(android.text.TextUtils.TruncateAt.END);
      m.setPadding(0, dp(4), dp(8), 0);
      box.addView(m, new LinearLayout.LayoutParams(-1, -2));
    }
    if (!link.isEmpty()) {
      LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, dp(34));
      bl.topMargin = dp(8);
      box.addView(btn("Aç", 0, v -> host.open("web:" + link)), bl);
    }

    int w = Math.min(dp(430), (int) (parent.getWidth() * 0.9f));
    if (w <= 0) w = dp(400);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, -2);
    lp.gravity = Gravity.CENTER_HORIZONTAL;
    lp.topMargin = dp(10);
    stack.addView(box, 0, lp);   // duyuru, video kartının üstünde durur
    card = box;
  }

  void destroy() { dead = true; }
}
