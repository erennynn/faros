package tr.hizli.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Ana ekranda açık uygulamayı küçük pencerede (PiP) gösterir.
 *  - Uygulamanın kendi ekranı tam boyutta kurulu kalır, küçültülerek çizilir: yayın kesilmez.
 *  - Şerit yok: görüntü pencereyi tamamen kaplar;  −  +  ✕  düğmeleri görüntünün üstüne biner.
 *  - Müzik / radyo gibi yalnızca ses çalan ekranlarda görüntü gösterilmez: ⏮ ⏯ ⏭ ve ✕ olan mini kumanda açılır.
 *  - Pencereye dokununca uygulama tam ekrana döner; sürükleyince pencere taşınır.
 *  - Sol kenarda sabit "Hepsini kapat" düğmesi de burada durur (ana ekranda açık uygulama varken görünür).
 */
final class PipWindow {
  interface Callback {
    /** Küçük pencereye dokunuldu: uygulamayı tam ekrana getir. */
    void expand();
    /** ✕ ile yalnızca küçük pencere kapatıldı. */
    void close();
    /** Sol kenardaki tuş: açık tüm uygulamaları kapat. */
    void closeAll();
  }

  /** Çalıyor mu, parça adı, konum ve süre (ms). Süre 0 ise (canlı yayın) ilerleme çubuğu gizlenir. */
  interface Info { void on(boolean playing, String title, long pos, long dur); }

  /** Yalnızca ses çalan ekranın (müzik, radyo) mini kumandası. */
  interface Remote {
    void toggle();
    void next();
    void prev();
    void info(Info cb);
  }

  static final int MIN_DP = 200, DEF_DP = 300, BTN_DP = 38, PAD_DP = 3, AUDIO_W_DP = 270, AUDIO_H_DP = 116;
  static final float STEP = 1.25f;

  private final FrameLayout parent;
  private final Callback cb;
  private final Context ctx;
  private final float dp;
  private final SharedPreferences sp;
  private final FrameLayout box;
  private final FrameLayout clip, mini;
  private final View shield;
  private final LinearLayout sizeRow, audioRow, audioCol;
  private TextView titleTv;
  private View barFill;
  private FrameLayout barBox;
  private final TextView smaller, bigger;
  private android.widget.ImageView playIcon;
  private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
  private Remote remote;
  private final TextView audioClose;
  private GradientDrawable bgVideo, bgAudio;
  private final LinearLayout closeBox;
  private int fullW, fullH, widthDp;
  private float fx, fy;
  private boolean showing;

  PipWindow(FrameLayout parent, Callback cb) {
    this.parent = parent;
    this.cb = cb;
    ctx = parent.getContext();
    dp = ctx.getResources().getDisplayMetrics().density;
    sp = ctx.getSharedPreferences("p", 0);
    widthDp = sp.getInt("pip_w", DEF_DP);
    fx = sp.getFloat("pip_fx", 1f);   // varsayılan: sağ alt
    fy = sp.getFloat("pip_fy", 1f);

    box = new FrameLayout(ctx);
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(0xF2000000);
    bg.setStroke(px(1), 0xFFFFFFFF);
    bg.setCornerRadius(px(12));
    box.setBackground(bg);
    bgVideo = bg;
    bgAudio = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF2A2A2A, 0xFF121212});
    bgAudio.setStroke(px(1), 0x33FFFFFF);
    bgAudio.setCornerRadius(px(16));
    box.setPadding(px(PAD_DP), px(PAD_DP), px(PAD_DP), px(PAD_DP));
    box.setClickable(true);   // dokunuşlar alttaki ana ekrana geçmesin
    box.setVisibility(View.GONE);

    clip = new FrameLayout(ctx);
    clip.setBackgroundColor(0xFF000000);
    mini = new FrameLayout(ctx);
    mini.setPivotX(0f);
    mini.setPivotY(0f);
    clip.addView(mini, new FrameLayout.LayoutParams(1, 1, Gravity.TOP | Gravity.START));
    shield = new View(ctx);   // içerik küçükken dokunuşu içerik değil bu katman alır
    shield.setOnTouchListener(dragger(true));
    clip.addView(shield, new FrameLayout.LayoutParams(-1, -1));
    box.addView(clip, new FrameLayout.LayoutParams(1, 1));

    // Görüntünün üstüne binen  −  +  ✕  (şerit yok)
    sizeRow = new LinearLayout(ctx);
    sizeRow.setOrientation(LinearLayout.HORIZONTAL);
    smaller = barButton("−", "Pencereyi küçült", v -> resize(1f / STEP));
    bigger = barButton("+", "Pencereyi büyüt", v -> resize(STEP));
    TextView x = barButton("✕", "Küçük pencereyi kapat", v -> PipWindow.this.cb.close());
    sizeRow.addView(smaller);
    sizeRow.addView(bigger);
    sizeRow.addView(x);
    FrameLayout.LayoutParams srp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
    srp.setMargins(0, px(PAD_DP + 4), px(PAD_DP + 4), 0);
    box.addView(sizeRow, srp);

    // Yalnızca ses çalarken: ⏮  ⏯  ⏭ ortada, ✕ sağ üstte
    audioRow = new LinearLayout(ctx);
    audioRow.setOrientation(LinearLayout.HORIZONTAL);
    audioRow.setGravity(Gravity.CENTER);
    audioRow.addView(iconButton(R.drawable.ic_w_prev, "Önceki", 44, 0, 0xFFFFFFFF, v -> { if (remote != null) remote.prev(); }));
    playIcon = iconButton(R.drawable.ic_w_play, "Oynat / duraklat", 56, 0xFF1ED760, 0xFF000000, v -> {
      if (remote == null) return;
      remote.toggle();
      ui.postDelayed(poll, 250);
    });
    audioRow.addView(playIcon);
    audioRow.addView(iconButton(R.drawable.ic_w_next, "Sonraki", 44, 0, 0xFFFFFFFF, v -> { if (remote != null) remote.next(); }));
    audioCol = new LinearLayout(ctx);
    audioCol.setOrientation(LinearLayout.VERTICAL);
    audioCol.setPadding(px(12), px(10), px(12), px(10));
    audioCol.setVisibility(View.GONE);
    titleTv = new TextView(ctx);
    titleTv.setTextColor(0xFFFFFFFF);
    titleTv.setTextSize(13);
    titleTv.setSingleLine(true);
    titleTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
    titleTv.setText("");
    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, px(20));
    tlp.rightMargin = px(34);   // sağ üstteki ✕'e yer
    audioCol.addView(titleTv, tlp);
    audioCol.addView(audioRow, new LinearLayout.LayoutParams(-1, 0, 1f));
    barBox = new FrameLayout(ctx);
    GradientDrawable track = new GradientDrawable();
    track.setColor(0x44FFFFFF);
    track.setCornerRadius(px(2));
    barBox.setBackground(track);
    barFill = new View(ctx);
    GradientDrawable fill = new GradientDrawable();
    fill.setColor(0xFFFFFFFF);
    fill.setCornerRadius(px(2));
    barFill.setBackground(fill);
    barBox.addView(barFill, new FrameLayout.LayoutParams(0, -1));
    LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, px(4));
    blp.topMargin = px(6);
    audioCol.addView(barBox, blp);
    box.addView(audioCol, new FrameLayout.LayoutParams(-1, -1));
    TextView ax = barButton("✕", "Küçük pencereyi kapat", v -> PipWindow.this.cb.close());
    ax.setVisibility(View.GONE);
    audioClose = ax;
    ax.setBackground(roundBg(0x55FFFFFF));
    ax.setTextSize(15);
    FrameLayout.LayoutParams axp = new FrameLayout.LayoutParams(px(30), px(30), Gravity.TOP | Gravity.END);
    axp.setMargins(0, px(PAD_DP + 4), px(PAD_DP + 4), 0);
    box.addView(ax, axp);

    closeBox = new LinearLayout(ctx);
    closeBox.setOrientation(LinearLayout.VERTICAL);
    closeBox.setGravity(Gravity.CENTER);
    GradientDrawable cbg = new GradientDrawable();
    cbg.setColor(0xE6000000);
    cbg.setStroke(px(1), 0xFFFFFFFF);
    cbg.setCornerRadius(px(14));
    closeBox.setBackground(cbg);
    TextView cx = new TextView(ctx);
    cx.setText("✕");
    cx.setTextColor(0xFFFFFFFF);
    cx.setTextSize(22);
    cx.setGravity(Gravity.CENTER);
    TextView cl = new TextView(ctx);
    cl.setText("Hepsini\nkapat");
    cl.setTextColor(0xFFFFFFFF);
    cl.setTextSize(10);
    cl.setGravity(Gravity.CENTER);
    closeBox.addView(cx);
    closeBox.addView(cl);
    closeBox.setClickable(true);
    closeBox.setFocusable(true);
    closeBox.setContentDescription("Açık uygulamaları kapat");
    closeBox.setOnClickListener(v -> PipWindow.this.cb.closeAll());
    closeBox.setVisibility(View.GONE);

    // Bu sınıf, üst katman (overlay) eklenmeden hemen önce kurulur: pencere içeriğin üstünde, menü ve klavyenin altında kalır
    parent.addView(box, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));
    FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(px(56), px(64), Gravity.START | Gravity.CENTER_VERTICAL);
    clp.leftMargin = px(4);
    parent.addView(closeBox, clp);
  }

  boolean isShowing() { return showing; }

  /** Sol kenardaki "Hepsini kapat" tuşunu gösterir / gizler. */
  void setCloseAllVisible(boolean on) { closeBox.setVisibility(on ? View.VISIBLE : View.GONE); }

  /**
   * Ekranı (w x h boyutunda kurulu) küçük pencerede gösterir.
   * remote != null: ekran yalnızca ses çalıyor (müzik, radyo); görüntü yerine mini kumanda açılır.
   */
  void show(View v, int w, int h, Remote remote) {
    fullW = Math.max(1, w);
    fullH = Math.max(1, h);
    this.remote = remote;
    widthDp = Math.max(MIN_DP, Math.min(widthDp, maxDp()));
    setView(v);
    showing = true;
    box.setVisibility(View.VISIBLE);
    apply();
    place();
    ui.removeCallbacks(poll);
    if (audio()) ui.post(poll);
  }

  private boolean audio() { return remote != null; }

  /** Çalıyor mu bilgisini yarım saniyede bir sorar, ⏯ simgesini günceller. */
  private final Runnable poll = new Runnable() {
    @Override public void run() {
      ui.removeCallbacks(this);
      if (!showing || remote == null) return;
      remote.info((on, title, pos, dur) -> {
        playIcon.setImageResource(on ? R.drawable.ic_w_pause : R.drawable.ic_w_play);
        if (title != null && !title.contentEquals(titleTv.getText())) titleTv.setText(title);
        barBox.setVisibility(dur > 0 ? View.VISIBLE : View.INVISIBLE);
        int w = barBox.getWidth();
        FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) barFill.getLayoutParams();
        int nw = dur > 0 ? (int) (w * Math.max(0f, Math.min(1f, (float) pos / dur))) : 0;
        if (fp.width != nw) { fp.width = nw; barFill.setLayoutParams(fp); }
      });
      ui.postDelayed(this, 500);
    }
  };

  /** Küçük penceredeki ekran kendi içeriğini değiştirdiyse yenisini koyar. */
  void setView(View v) {
    mini.removeAllViews();
    ViewGroup p = (ViewGroup) v.getParent();
    if (p != null) p.removeView(v);
    mini.addView(v, new FrameLayout.LayoutParams(-1, -1));
  }

  /** Pencereyi kapatır; içindeki ekran pencereden ayrılır (ekranı kapatmaz). */
  void hide() {
    ui.removeCallbacks(poll);
    remote = null;
    mini.removeAllViews();
    box.setVisibility(View.GONE);
    showing = false;
  }

  /** Küçük pencerenin ortası (ekran koordinatı): araçta kaydırma bu noktadan başlatılır, pencere taşınabilir. */
  int[] anchor() {
    if (!showing) return null;
    int[] l = new int[2];
    shield.getLocationOnScreen(l);
    // Ses modunda ortada düğmeler var: kaydırma düğmeye değil pencerenin üst kenarına yakın boş yere başlar
    int y = audio() ? l[1] + px(6) : l[1] + shield.getHeight() / 2;
    return new int[]{l[0] + shield.getWidth() / 2, y};
  }

  // ---- boyut ve yer ----

  private int px(int v) { return Math.round(v * dp); }

  private int pipW() { return audio() ? px(AUDIO_W_DP) : px(widthDp); }

  private int pipH() { return audio() ? px(AUDIO_H_DP) : Math.round(pipW() * (float) fullH / Math.max(1, fullW)); }

  private int boxW() { return pipW() + 2 * px(PAD_DP); }

  private int boxH() { return pipH() + 2 * px(PAD_DP); }

  /** Pencere ekranın en çok %70 genişliğine ve %80 yüksekliğine kadar büyür. */
  private int maxDp() {
    float pw = parent.getWidth(), ph = parent.getHeight();
    if (pw <= 0 || ph <= 0 || fullW <= 0) return DEF_DP;
    float byW = pw * 0.7f;
    float byH = (ph * 0.8f - 2 * px(PAD_DP)) * fullW / fullH;
    return Math.max(MIN_DP, (int) (Math.min(byW, byH) / dp));
  }

  private void apply() {
    int w = pipW(), h = pipH();
    FrameLayout.LayoutParams cl = (FrameLayout.LayoutParams) clip.getLayoutParams();
    cl.width = w;
    cl.height = h;
    clip.setLayoutParams(cl);
    FrameLayout.LayoutParams ml = (FrameLayout.LayoutParams) mini.getLayoutParams();
    ml.width = fullW;
    ml.height = fullH;
    mini.setLayoutParams(ml);
    float s = (float) w / fullW;
    mini.setScaleX(s);
    mini.setScaleY(s);
    // Ses modunda görüntü çizilmez ama ekran pencerede bağlı kalır: çalma kesilmez
    mini.setAlpha(audio() ? 0f : 1f);
    box.setBackground(audio() ? bgAudio : bgVideo);
    clip.setBackgroundColor(audio() ? 0x00000000 : 0xFF000000);
    sizeRow.setVisibility(audio() ? View.GONE : View.VISIBLE);
    audioCol.setVisibility(audio() ? View.VISIBLE : View.GONE);
    audioClose.setVisibility(audio() ? View.VISIBLE : View.GONE);
    smaller.setAlpha(widthDp <= MIN_DP ? 0.35f : 1f);
    bigger.setAlpha(widthDp >= maxDp() ? 0.35f : 1f);
  }

  private void resize(float factor) {
    if (!showing || audio()) return;
    widthDp = Math.max(MIN_DP, Math.min(Math.round(widthDp * factor), maxDp()));
    sp.edit().putInt("pip_w", widthDp).apply();
    apply();
    place();
  }

  private void place() {
    moveTo(fx * Math.max(1, parent.getWidth() - boxW()), fy * Math.max(1, parent.getHeight() - boxH()));
  }

  private void moveTo(float x, float y) {
    float fw = Math.max(1, parent.getWidth() - boxW()), fh = Math.max(1, parent.getHeight() - boxH());
    x = Math.max(0, Math.min(x, fw));
    y = Math.max(0, Math.min(y, fh));
    box.setX(x);
    box.setY(y);
    fx = x / fw;
    fy = y / fh;
  }

  private void savePos() { sp.edit().putFloat("pip_fx", fx).putFloat("pip_fy", fy).apply(); }

  // ---- dokunma ----

  /** Görüntünün üstüne binen yuvarlak, yarı saydam düğme. */
  private TextView barButton(String text, String desc, View.OnClickListener l) {
    TextView b = new TextView(ctx);
    b.setText(text);
    b.setTextColor(0xFFFFFFFF);
    b.setTextSize(20);
    b.setGravity(Gravity.CENTER);
    b.setClickable(true);
    b.setFocusable(true);
    b.setContentDescription(desc);
    b.setOnClickListener(l);
    GradientDrawable g = new GradientDrawable();
    g.setShape(GradientDrawable.OVAL);
    g.setColor("Küçük pencereyi kapat".equals(desc) ? 0xCCE5484D : 0x99000000);
    g.setStroke(px(1), 0x66FFFFFF);
    b.setBackground(g);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(BTN_DP), px(BTN_DP));
    lp.setMargins(px(3), 0, px(3), 0);
    b.setLayoutParams(lp);
    return b;
  }

  private GradientDrawable roundBg(int color) {
    GradientDrawable g = new GradientDrawable();
    g.setShape(GradientDrawable.OVAL);
    g.setColor(color);
    return g;
  }

  /** Spotify tarzı kumanda düğmesi: bg == 0 ise yalnızca simge, değilse yuvarlak dolgulu; tint simge rengi. */
  private android.widget.ImageView iconButton(int res, String desc, int sizeDp, int bg, int tint, View.OnClickListener l) {
    android.widget.ImageView b = new android.widget.ImageView(ctx);
    b.setImageResource(res);
    b.setColorFilter(tint);
    int pad = px(sizeDp / 4 + 1);
    b.setPadding(pad, pad, pad, pad);
    b.setClickable(true);
    b.setFocusable(true);
    b.setContentDescription(desc);
    b.setOnClickListener(l);
    if (bg != 0) b.setBackground(roundBg(bg));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(sizeDp), px(sizeDp));
    lp.setMargins(px(8), 0, px(8), 0);
    b.setLayoutParams(lp);
    return b;
  }

  private long lastDragEnd;

  /**
   * Sürükleyince pencereyi taşır; yalnızca kısa ve kıpırdamayan bir dokunuş (tapExpands) uygulamayı tam ekrana getirir.
   * Araçta kaydırma, dokunuşa çevrilerek verilir ve bırakma biraz gecikir; bu yüzden uzun süren ya da
   * sürüklemeden hemen sonra gelen bırakma "dokunuş" sayılmaz.
   */
  private View.OnTouchListener dragger(final boolean tapExpands) {
    return new View.OnTouchListener() {
      float sx, sy, bx, by;
      long t0;
      boolean moved;

      @Override public boolean onTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
          case MotionEvent.ACTION_DOWN:
            sx = e.getRawX();
            sy = e.getRawY();
            bx = box.getX();
            by = box.getY();
            t0 = android.os.SystemClock.uptimeMillis();
            moved = false;
            return true;
          case MotionEvent.ACTION_MOVE: {
            float mx = e.getRawX() - sx, my = e.getRawY() - sy;
            if (!moved && Math.abs(mx) + Math.abs(my) < 4 * dp) return true;
            moved = true;
            moveTo(bx + mx, by + my);
            return true;
          }
          case MotionEvent.ACTION_UP: {
            long now = android.os.SystemClock.uptimeMillis();
            if (moved) { savePos(); lastDragEnd = now; }
            else if (tapExpands && now - t0 < 350 && now - lastDragEnd > 800) cb.expand();
            return true;
          }
          case MotionEvent.ACTION_CANCEL:
            if (moved) { savePos(); lastDragEnd = android.os.SystemClock.uptimeMillis(); }
            return true;
          default:
            return true;
        }
      }
    };
  }
}
