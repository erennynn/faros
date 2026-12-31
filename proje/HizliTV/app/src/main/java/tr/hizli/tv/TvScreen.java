package tr.hizli.tv;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import java.io.*;
import java.net.*;
import java.util.*;

/** Canlı TV / Filmler ekranı. Telefonda (MainActivity) ve Android Auto'da (HizliCarActivity) birebir aynı arayüz. */
final class TvScreen extends ContextWrapper implements Screen {
  final Host host;

  TvScreen(Context base, Host host, String mode) {
    super(base);
    this.host = host;
    this.mode = mode;
  }

  @Override public View root() { return shownView; }
  void runOnUiThread(Runnable r) { host.post(r); }
  void toast(String s) { host.toast(s); }

  static int BG = 0xFF1A0B3D, PANEL = 0xCC1A0B3D, CARD = 0xFF2A1368, LINE = 0xFF6D4CCF, ACCENT = 0xFF8B5CF6, LAV = 0xFFC9B6F5;
  static final int TEXT = 0xFFFFFFFF;
  static final String ALL = "Tüm kanallar", FAV = "★ Favoriler";
  static class Ch { String name, group, url, fk, ub; int no; String logo = "", ua = "", ref = ""; Ch(String n, String g, String u) { name = n; group = g; url = u; } }

  final List<Ch> all = new ArrayList<>(), shown = new ArrayList<>();
  Set<String> favs;
  SharedPreferences prefs;
  ExoPlayer player;
  Player.Listener plistener;
  FocusDuck duck;
  ArrayAdapter<Ch> adapter;
  LinearLayout side;
  EditText search;
  Button groupBtn, typeBtn;
  int xtType;                      // IPTV Xtream hesabı: 0 canlı, 1 filmler, 2 diziler
  Xtream.Account xacc;
  List<Ch> liveAll = new ArrayList<>();
  TextView info;
  String group = ALL, current = "";
  boolean full, film;
  FrameLayout screen;
  static final String UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36";
  DefaultHttpDataSource.Factory http;
  Ch playing;
  boolean triedProg, triedHls, triedAgent, triedM3u8, usingHls, typeSaved, listShown, wasReady;
  int retries;
  Ch active;
  final Runnable resetRetries = () -> retries = 0;
  final Runnable reconnect = () -> { if (this.player != null && this.active != null && !this.parked) start(this.active, this.usingHls); };

  /** Daha önce açılmış bir canlı yayın koptuysa en fazla 5 kez yeniden bağlanır. */
  boolean retryLive() {
    if (!wasReady || film || xtType != 0 || active == null || retries >= 5
        || active.url.toLowerCase(Locale.ROOT).matches(".*\\.(mp4|mkv|avi|mov|webm|mp3)(\\?.*)?$")) return false;
    retries++;
    ui.removeCallbacks(resetRetries);
    ui.removeCallbacks(reconnect);
    ui.postDelayed(reconnect, 2000);
    return true;
  }
  View shownView;
  String mode;
  PlayerView pv;
  LinearLayout ov;
  ImageView ovLogo;
  TextView ovNo, ovName, ovGroup, ovStatus, ovClock, ovFav, fitTv, resTv, topMsg;
  android.widget.ProgressBar spin;
  AbsListView listRef;
  Ch prevC;
  String sizeText = "";
  final Runnable hideOv = () -> { if (ov != null) ov.setVisibility(View.GONE); };
  LinearLayout header, bar;
  TextView titleView, clock, noteView;
  final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
  final Runnable tick = new Runnable() { public void run() {
    String t = new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
    if (clock != null) clock.setText(t);
    if (ovClock != null) ovClock.setText(t);
    ui.postDelayed(this, 15000);
  } };

  @Override public void create() {
    if (!"radio".equals(mode)) AudioKeep.release();   // arkada kalan müzik / radyo başka yayın açılınca kapanır
    Theme.load(this);
    BG = Theme.c(0xFF1A0B3D); PANEL = Theme.c(0xCC1A0B3D); CARD = Theme.c(0xFF2A1368);
    LINE = Theme.c(0xFF6D4CCF); ACCENT = Theme.c(0xFF8B5CF6); LAV = Theme.c(0xFFC9B6F5);
    // Radyo: Spotify tarzı koyu tasarım
    if ("radio".equals(mode)) { BG = 0xFF121212; PANEL = 0xFF121212; CARD = 0xFF2A2A2A; LINE = 0xFF2A2A2A; ACCENT = 0xFF1ED760; LAV = 0xFFB3B3B3; }
    host.keepScreenOn();
    prefs = getSharedPreferences("p", 0);
    favs = new HashSet<>(prefs.getStringSet("fav", new HashSet<>()));
    rebuildFavBase();
    film = "film".equals(mode);
    current = prefs.getString("last_" + mode, "");

    LinearLayout root = new LinearLayout(this);
    root.setBackground("radio".equals(mode) ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF202020, 0xFF000000})
        : new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{Theme.c(0xFF1A0B3D), Theme.c(0xFF3D1780), Theme.c(0xFF240E55)}));
    side = new LinearLayout(this);
    side.setOrientation(LinearLayout.VERTICAL);
    GradientDrawable panelBg = new GradientDrawable();
    panelBg.setColor(PANEL);
    panelBg.setCornerRadius(dp(14));
    // çerçeve kaldırıldı
    side.setBackground(panelBg);
    side.setPadding(dp(8), dp(8), dp(8), dp(8));

    search = new EditText(this);
    search.setHint("Kanal ara");
    search.setSingleLine();
    search.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    search.addTextChangedListener(new TextWatcher() {
      public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
      public void onTextChanged(CharSequence s, int a, int c, int d) { filter(); }
      public void afterTextChanged(Editable e) {}
    });
    search.setTextColor(TEXT);
    search.setHintTextColor(0xFF8E8E93);
    search.setBackground(pill(CARD));
    search.setPadding(dp(14), dp(6), dp(14), dp(6));
    search.setTextSize(14);
    if (host.customKeyboard()) {   // araçta sistem klavyesi yok: dokununca kendi klavyemiz açılır
      search.setFocusable(false);
      search.setOnClickListener(v -> openSearch());
    }
    groupBtn = new Button(this);
    groupBtn.setText(ALL);
    groupBtn.setAllCaps(false);
    groupBtn.setTextSize(13);
    groupBtn.setTextColor(TEXT);
    groupBtn.setSingleLine();
    groupBtn.setEllipsize(TextUtils.TruncateAt.END);
    groupBtn.setStateListAnimator(null);
    groupBtn.setBackground(pill(CARD));
    groupBtn.setOnClickListener(v -> pickGroup());
    LinearLayout tools = new LinearLayout(this);
    tools.setGravity(Gravity.CENTER_VERTICAL);
    tools.addView(search, new LinearLayout.LayoutParams(0, dp(40), 3));
    LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(0, dp(40), 2);
    glp.leftMargin = dp(6);
    tools.addView(groupBtn, glp);
    typeBtn = new Button(this);
    typeBtn.setText("Canlı TV ▾");
    typeBtn.setAllCaps(false);
    typeBtn.setTextSize(13);
    typeBtn.setTextColor(TEXT);
    typeBtn.setSingleLine();
    typeBtn.setStateListAnimator(null);
    typeBtn.setBackground(pill(CARD));
    typeBtn.setVisibility(View.GONE);
    typeBtn.setOnClickListener(v -> pickType());
    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dp(40), 2);
    tlp.leftMargin = dp(6);
    tools.addView(typeBtn, tlp);
    side.addView(tools, new LinearLayout.LayoutParams(-1, -2));

    adapter = new ArrayAdapter<Ch>(this, 0, shown) {
      @Override public View getView(int i, View v, ViewGroup p) {
        if (film) return poster(getItem(i), v);
        if ("radio".equals(mode)) return radioCard(getItem(i), v);
        Ch c = getItem(i);
        LinearLayout row = (LinearLayout) v;
        if (row == null) {
          row = new LinearLayout(TvScreen.this);
          row.setGravity(Gravity.CENTER_VERTICAL);
          row.setPadding(dp(8), dp(3), dp(8), dp(3));
          row.setLayoutParams(new AbsListView.LayoutParams(-1, dp(46)));
          TextView num = new TextView(TvScreen.this);
          num.setTextColor(TEXT); num.setTextSize(16); num.setGravity(Gravity.END);
          row.addView(num, new LinearLayout.LayoutParams(dp(36), -2));
          ImageView lg = new ImageView(TvScreen.this);
          lg.setScaleType(ImageView.ScaleType.FIT_CENTER);
          lg.setBackground(round(Theme.c(0xFF241052)));
          lg.setPadding(dp(2), dp(2), dp(2), dp(2));
          LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(38), dp(38));
          llp.leftMargin = dp(10); llp.rightMargin = dp(10);
          row.addView(lg, llp);
          TextView nm = new TextView(TvScreen.this);
          nm.setTextColor(TEXT); nm.setTextSize(17); nm.setTypeface(null, android.graphics.Typeface.BOLD);
          nm.setSingleLine(); nm.setEllipsize(TextUtils.TruncateAt.END);
          row.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));
        }
        boolean on = c.url.equals(current);
        row.setBackground(on ? new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Theme.c(0xFFFF3DF0), Theme.c(0xFFA64BFF)}) : null);
        ((TextView) row.getChildAt(0)).setText(String.valueOf(c.no > 0 ? c.no : all.indexOf(c) + 1));
        ImageView lg = (ImageView) row.getChildAt(1);
        img(c.logo, lg);
        ((TextView) row.getChildAt(2)).setText((isFav(c) ? "★ " : "") + c.name);
        return row;
      }
    };
    // Filmler: afiş kutuları, Canlı TV: liste
    AbsListView list;
    if (film || "radio".equals(mode)) {
      GridView grid = new GridView(this);
      grid.setNumColumns(GridView.AUTO_FIT);
      grid.setColumnWidth(dp(film ? 130 : 112));
      grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
      grid.setHorizontalSpacing(dp(10));
      grid.setVerticalSpacing(dp(14));
      list = grid;
    } else {
      ListView lv = new ListView(this);
      lv.setDivider(null);
      lv.setDividerHeight(6);
      list = lv;
    }
    listRef = list;
    list.setAdapter(adapter);
    list.setSelector(round(0x30FFFFFF));
    list.setDrawSelectorOnTop(true);
    list.setOnItemClickListener((p, v, i, id) -> {
      Ch c = shown.get(i);
      if (c.url.startsWith("xtseries://")) openSeries(c); else play(c);
    });
    list.setOnItemLongClickListener((p, v, i, id) -> { toggleFav(shown.get(i)); return true; });
    side.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));

    // Hızlı açılış: küçük başlangıç tamponu
    DefaultLoadControl load = new DefaultLoadControl.Builder()
        .setBufferDurationsMs(8000, 30000, 250, 2000)
        .setPrioritizeTimeOverSizeThresholds(true).build();
    http = Playlist.newHttp();
    player = new ExoPlayer.Builder(this).setLoadControl(load)
        .setRenderersFactory(new DefaultRenderersFactory(this).setEnableDecoderFallback(true))
        .setMediaSourceFactory(new DefaultMediaSourceFactory(this).setDataSourceFactory(new androidx.media3.datasource.DefaultDataSource.Factory(this, http))).build();
    // Medya sesi olarak çal ve ses odağını al: araçta ses radyo yerine bu uygulamaya geçer,
    // telefon araması gelince otomatik kısılır / durur.
    player.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), false);
    duck = new FocusDuck(getApplicationContext(), player);   // odağı biz yönetiriz: kamera/navigasyonda susmaz, sadece kısılır
    player.setVolume(1f);
    plistener = new Player.Listener() {
      @Override public void onPlayWhenReadyChanged(boolean on, int reason) {
        MediaKeys.setPlaying(TvScreen.this, on);
        if (duck != null) duck.want(on);
        if (on) PlayKeep.begin(getApplicationContext(), TvScreen.this); else PlayKeep.end(getApplicationContext(), TvScreen.this);
        radioIcon(on);
        if (radioPlay != null) radioPlay.setText(on ? "⏸ Durdur" : "▶ Oynat");
      }
      @Override public void onPlaybackStateChanged(int state) {
        boolean wait = state == Player.STATE_BUFFERING;
        if (state == Player.STATE_READY) { wasReady = true; ui.removeCallbacks(resetRetries); ui.postDelayed(resetRetries, 30000); }
        if (state == Player.STATE_ENDED) retryLive();
        if (spin != null) spin.setVisibility(wait && playing != null ? View.VISIBLE : View.GONE);
        if (topMsg != null) topMsg.setVisibility(wait && playing != null ? View.VISIBLE : View.GONE);
        if (state == Player.STATE_READY && ovStatus != null) ovStatus.setText(sizeText + "Yayında");
        if (state == Player.STATE_READY && qStage < 3) { ui.removeCallbacks(restoreQuality); ui.postDelayed(restoreQuality, 1500); }
        // Çalışan yayın türünü hatırla: bir dahaki açılışta deneme-yanılma yok
        if (state == Player.STATE_READY && !typeSaved && playing != null) {
          typeSaved = true;
          prefs.edit().putString("t" + playing.url.hashCode(), usingHls ? "h" : "a").apply();
        }
      }
      // Teşhis: yayında ses var ama telefon çözemiyorsa (örn. Dolby AC-3) ekranda söyle
      @Override public void onTracksChanged(Tracks tracks) {
        boolean hasAudio = false, playable = false;
        String codec = "";
        for (Tracks.Group g : tracks.getGroups()) {
          if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
          hasAudio = true;
          for (int i = 0; i < g.length; i++) {
            if (g.isTrackSupported(i)) playable = true;
            else if (codec.isEmpty()) codec = String.valueOf(g.getTrackFormat(i).sampleMimeType).replace("audio/", "").toUpperCase(Locale.ROOT);
          }
        }
        if (hasAudio && !playable) {
          info.removeCallbacks(hide);
          info.setText("Bu kanalın sesi (" + codec + ") bu telefonda çalınamıyor");
          info.setVisibility(View.VISIBLE);
          info.postDelayed(hide, 6000);
        }
      }
      @Override public void onVideoSizeChanged(androidx.media3.common.VideoSize v) {
        if (v.width > 0) sizeText = v.width + "×" + v.height + " · ";
        if (ovStatus != null && player.getPlaybackState() == Player.STATE_READY) ovStatus.setText(sizeText + "Yayında");
      }
      @Override public void onPlayerError(PlaybackException e) {
        if (retryLive()) return;
        // Uzantısız yayın adresleri için bir kez de HLS olarak dene
        // Xtream: .ts yayın açılmazsa aynı kanalı .m3u8 (HLS) olarak dene
        if (!triedM3u8 && playing != null && playing.url.toLowerCase(Locale.ROOT).matches("^[a-z]+://.*\\.ts(\\?.*)?$")) {
          triedM3u8 = true;
          Ch alt = new Ch(playing.name, playing.group, playing.url.replaceFirst("(?i)\\.ts(\\?|$)", ".m3u8$1"));
          alt.ua = playing.ua; alt.ref = playing.ref;
          start(alt, true);
          return;
        }
        if (!triedHls && playing != null) { triedHls = true; start(playing, true); return; }
        // Bazı sunucular tarayıcı kimliğini kabul etmiyor: farklı kimlikle bir kez daha dene
        if (!film && usingHls && !triedProg && playing != null) { triedProg = true; start(playing, false); return; }
        if (!triedAgent && playing != null) { triedAgent = true; start(playing, false); return; }
        String why = e.getErrorCodeName();
        Throwable root = e;
        while (root.getCause() != null) root = root.getCause();
        String detail = root.getClass().getSimpleName() + ": " + String.valueOf(root.getMessage()).replaceAll("\\S+://\\S+", "[adres]");
        if (e.getCause() instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)
          why = "HTTP " + ((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) e.getCause()).responseCode;
        if (spin != null) spin.setVisibility(View.GONE);
        if (topMsg != null) topMsg.setVisibility(View.GONE);
        info.removeCallbacks(hide);
        info.setText("Kanal açılamadı (" + why + ")\n" + android.net.Uri.parse(current).getScheme() + " | " + detail);
        info.setVisibility(View.VISIBLE);
      }
    };
    player.addListener(plistener);
    if ("radio".equals(mode)) ui.post(this::restoreKept);

    screen = new FrameLayout(this);
    screen.setBackgroundColor(Color.BLACK);
    pv = new PlayerView(this);
    pv.setUseController(film);
    pv.setPlayer(player);
    // Ayarlar: en yüksek çözünürlük ve görüntü boyutu
    int quality = prefs.getInt("quality", 0);
    if (quality > 0) player.setTrackSelectionParameters(player.getTrackSelectionParameters()
        .buildUpon().setMaxVideoSize(Integer.MAX_VALUE, quality).build());
    pv.setResizeMode(prefs.getInt("resize", 0));
    screen.setBackground(border(Color.BLACK, ACCENT, 0, dp(14)));
    screen.setPadding(dp(2), dp(2), dp(2), dp(2));
    screen.setClipToOutline(true);
    pv.setFocusable(film);
    screen.addView(pv);
    if ("radio".equals(mode)) buildRadioPanel();
    info = new TextView(this);
    info.setTextColor(TEXT);
    info.setTextSize(20);
    info.setPadding(32, 24, 32, 24);
    info.setBackground(round(0xCC2C2C2E));
    screen.addView(info, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START));
    info.setVisibility(View.GONE);
    if (!film) buildOverlay();

    GestureDetector g = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
      @Override public boolean onDown(MotionEvent e) { return true; }
      @Override public boolean onSingleTapUp(MotionEvent e) {
        if ("radio".equals(mode)) togglePlay();
        else if (!full) setFull(true);
        else if (ov != null && ov.getVisibility() == View.VISIBLE) hideOv.run();
        else showOv();
        return true;
      }
      @Override public boolean onFling(MotionEvent a, MotionEvent c, float x, float y) {
        if (Math.abs(y) > Math.abs(x)) zap(y < 0 ? 1 : -1);
        return true;
      }
    });
    if (!film) screen.setOnTouchListener((v, e) -> g.onTouchEvent(e));

    if (film) {
      root.addView(side, new LinearLayout.LayoutParams(0, -1, 1));
      root.addView(screen, new LinearLayout.LayoutParams(0, -1, 2));
      screen.setVisibility(View.GONE);
      showContent(root);
    } else {
      // Canlı TV: solda liste, sağda başlık + büyük önizleme, altta düğme çubuğu
      LinearLayout page = new LinearLayout(this);
      page.setOrientation(LinearLayout.VERTICAL);
      page.setBackground(root.getBackground());
      page.setPadding(dp(10), dp(8), dp(10), dp(8));
      pageBox = page;

      LinearLayout body = new LinearLayout(this);
      LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, -1, "radio".equals(mode) ? 46 : 36);
      slp.rightMargin = dp(12);
      body.addView(side, slp);

      LinearLayout right = new LinearLayout(this);
      right.setOrientation(LinearLayout.VERTICAL);
      header = new LinearLayout(this);
      header.setGravity(Gravity.CENTER_VERTICAL);
      titleView = new TextView(this);
      titleView.setTextColor(TEXT); titleView.setTextSize(18);
      titleView.setTypeface(null, android.graphics.Typeface.BOLD);
      titleView.setSingleLine(); titleView.setEllipsize(TextUtils.TruncateAt.END);
      titleView.setText(current.isEmpty() ? "Bir kanal seç" : "");
      header.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1));
      TextView logo = new TextView(this);
      android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder("FAROS TV");
      sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, 3, 0);
      sb.setSpan(new android.text.style.ForegroundColorSpan(Theme.c(0xFFD9B8FF)), 3, 5, 0);
      sb.setSpan(new android.text.style.RelativeSizeSpan(0.5f), 6, 8, 0);
      sb.setSpan(new android.text.style.ForegroundColorSpan(LAV), 6, 8, 0);
      logo.setText(sb); logo.setTextColor(TEXT); logo.setTextSize(24); logo.setLetterSpacing(0.12f);
      header.addView(logo, new LinearLayout.LayoutParams(-2, -2));
      clock = new TextView(this);
      clock.setTextColor(TEXT); clock.setTextSize(20); clock.setTypeface(null, android.graphics.Typeface.BOLD);
      clock.setGravity(Gravity.END);
      header.addView(clock, new LinearLayout.LayoutParams(0, -2, 1));
      if (getBaseContext() instanceof CarUi) header.setPadding(0, 0, dp(72), 0);   // aracın sağ üst tuşuna yer
      right.addView(header, new LinearLayout.LayoutParams(-1, -2));
      LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, 0, 1);
      plp.topMargin = dp(6);
      screenLp = plp;
      right.addView(screen, plp);
      body.addView(right, new LinearLayout.LayoutParams(0, -1, "radio".equals(mode) ? 54 : 64));
      page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

      if (!"radio".equals(mode)) {   // radyoda alt düğme yok, kontroller sağdaki panelde
      bar = new LinearLayout(this);
      bar.setGravity(Gravity.CENTER_VERTICAL);
      bar.addView(tab("◀ CH-", 0xFFFF4D5E, v -> zap(-1)));
      bar.addView(tab("CH+ ▶", 0xFF35D07F, v -> zap(1)));
      bar.addView(tab("Ara", 0xFFFFD23F, v -> openSearch()));
      bar.addView(tab("Tam ekran", 0xFF3FA9FF, v -> setFull(true)));
      final View fit = tab(fitLabel(), Theme.c(0xFFB36BFF), null);
      final View res = tab(resLabel(), 0xFF35D0C8, null);
      fitTv = (TextView) ((FrameLayout) fit).getChildAt(0);
      resTv = (TextView) ((FrameLayout) res).getChildAt(0);
      fitTv.setOnClickListener(v -> { cycleFit(); fitTv.setText(fitLabel()); });
      resTv.setOnClickListener(v -> { cycleRes(); resTv.setText(resLabel()); });
      bar.addView(fit);
      bar.addView(res);
      LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
      blp.topMargin = dp(8);
      page.addView(bar, blp);
      }
      showContent(page);
      tick.run();
    }

    load();
  }

  android.graphics.drawable.GradientDrawable round(int color) {
    android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(24);
    return d;
  }

  android.graphics.drawable.GradientDrawable pill(int color) {
    android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(20));
    d.setStroke(dp(1), LINE);
    return d;
  }

  android.graphics.drawable.GradientDrawable border(int fill, int stroke, int w, int r) {
    android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
    d.setColor(fill);
    d.setCornerRadius(r);
    d.setStroke(w, stroke);
    return d;
  }

  /** Solunda renkli şerit olan düğme. */
  View tab(String text, int color, View.OnClickListener l) {
    FrameLayout f = new FrameLayout(this);
    Button b = new Button(this);
    b.setText(text); b.setAllCaps(false); b.setTextSize(14); b.setTextColor(TEXT);
    b.setStateListAnimator(null); b.setSingleLine();
    b.setPadding(dp(18), 0, dp(14), 0);
    android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
    bg.addState(new int[]{android.R.attr.state_focused}, border(Theme.c(0xFF3A1D86), Theme.c(0xFFFF3DF0), dp(1), dp(10)));
    bg.addState(new int[]{}, border(CARD, LINE, dp(1), dp(10)));
    b.setBackground(bg);
    if (l != null) b.setOnClickListener(l);
    f.addView(b, new FrameLayout.LayoutParams(-2, dp(42)));
    View strip = new View(this);
    strip.setBackground(round(color));
    FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(dp(5), dp(30), Gravity.START | Gravity.TOP);
    sp.topMargin = dp(6); sp.leftMargin = dp(1);
    strip.setLayoutParams(sp);
    f.addView(strip);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
    lp.rightMargin = dp(8);
    f.setLayoutParams(lp);
    return f;
  }

  // ---- Favoriler: kanal linki liste güncellenince değişebilir (token, sunucu, port).
  // Bu yüzden favori sadece linke değil kanal adına da bağlanır; link değişse bile favori kalır. ----
  Set<String> favBase = new HashSet<>();

  static String stripQ(String u) {
    int q = u.indexOf('?');
    return q >= 0 ? u.substring(0, q) : u;
  }

  void rebuildFavBase() {
    favBase = new HashSet<>();
    for (String f : favs) if (f.contains("://")) favBase.add(stripQ(f));
  }

  /** "TRT 1 HD", "trt1 fhd", "TRT-1" → hepsi aynı anahtar: trt1 */
  static String normName(String n) {
    String t = n.toLowerCase(Locale.ROOT).replace('ı', 'i').replace('ş', 's').replace('ğ', 'g')
        .replace('ü', 'u').replace('ö', 'o').replace('ç', 'c').replace("i̇", "i");
    t = t.replaceAll("[^a-z0-9]", "");
    String[] suf = {"fhd", "uhd", "hevc", "4k", "hd", "sd", "hq"};
    boolean cut = true;
    while (cut) {
      cut = false;
      for (String x : suf) if (t.length() > x.length() + 1 && t.endsWith(x)) { t = t.substring(0, t.length() - x.length()); cut = true; }
    }
    return t;
  }

  String favKey(Ch c) {
    if (c.fk == null) c.fk = "k|" + mode + "|" + normName(c.name);
    return c.fk;
  }

  boolean isFav(Ch c) {
    if (favs.isEmpty()) return false;
    if (favs.contains(c.url) || favs.contains(favKey(c))) return true;
    if (c.ub == null) c.ub = stripQ(c.url);
    return favBase.contains(c.ub);
  }

  void saveFavs() {
    prefs.edit().putStringSet("fav", new HashSet<>(favs)).apply();
    rebuildFavBase();
  }

  /** Eski (sadece linke bağlı) favorileri ada da bağlar; böylece sonraki güncellemede kaybolmaz. */
  void migrateFavs(List<Ch> list) {
    if (favs.isEmpty()) return;
    boolean dirty = false;
    for (Ch c : list) {
      if (c.url.startsWith("xt")) continue;
      String k = favKey(c);
      if (!favs.contains(k) && (favs.contains(c.url) || favBase.contains(stripQ(c.url)))) { favs.add(k); dirty = true; }
    }
    if (dirty) saveFavs();
  }

  void toggleFav(Ch c) {
    if (c == null) return;
    if (isFav(c)) {
      favs.remove(c.url); favs.remove(favKey(c));
      for (Iterator<String> it = favs.iterator(); it.hasNext(); ) if (stripQ(it.next()).equals(stripQ(c.url))) it.remove();
    } else favs.add(favKey(c));
    saveFavs();
    filter();
    updateOv();
  }

  View ovTab(String text, int color, View.OnClickListener l) {
    FrameLayout f = new FrameLayout(this);
    Button b = new Button(this);
    b.setText(text); b.setAllCaps(false); b.setTextSize(12); b.setTextColor(TEXT);
    b.setStateListAnimator(null); b.setSingleLine(); b.setMinHeight(0); b.setMinimumHeight(0);
    b.setPadding(dp(14), 0, dp(8), 0);
    android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
    bg.addState(new int[]{android.R.attr.state_focused}, border(Theme.c(0xFF3A1D86), Theme.c(0xFFFF3DF0), dp(1), dp(8)));
    bg.addState(new int[]{}, border(Theme.c(0xFF2A1458), Theme.c(0xFF7656C9), dp(1), dp(8)));
    b.setBackground(bg);
    b.setOnClickListener(v -> { l.onClick(v); showOv(); });
    f.addView(b, new FrameLayout.LayoutParams(-1, dp(32)));
    if (color != 0) {
      View strip = new View(this);
      strip.setBackground(round(color));
      FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(dp(4), dp(26), Gravity.START | Gravity.TOP);
      sp.topMargin = dp(3); sp.leftMargin = dp(1);
      strip.setLayoutParams(sp);
      f.addView(strip);
    }
    return f;
  }

  LinearLayout.LayoutParams w1(int m) {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
    lp.setMargins(dp(m), dp(m), dp(m), dp(m));
    return lp;
  }

  /** Tam ekran paneli: logo, ad, kategori, saat, Seçenekler/Cast/Liste/Önceki, Geri/Fav/CH-/CH+ */
  void buildOverlay() {
    spin = new android.widget.ProgressBar(this);
    spin.setIndeterminate(true);
    spin.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Theme.c(0xFFA855F7)));
    spin.setVisibility(View.GONE);
    screen.addView(spin, new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER));

    topMsg = new TextView(this);
    topMsg.setText("Açılıyor…");
    topMsg.setTextColor(TEXT); topMsg.setTextSize(14); topMsg.setGravity(Gravity.CENTER);
    topMsg.setBackgroundColor(0xE62C2C2C);
    topMsg.setPadding(0, dp(6), 0, dp(6));
    topMsg.setVisibility(View.GONE);
    screen.addView(topMsg, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

    ov = new LinearLayout(this);
    ov.setOrientation(LinearLayout.VERTICAL);
    ov.setBackground(border(Theme.c(0xF22E1A5C), LINE, dp(1), dp(12)));
    ov.setPadding(dp(10), dp(8), dp(10), dp(6));
    ov.setVisibility(View.GONE);

    LinearLayout top = new LinearLayout(this);
    LinearLayout left = new LinearLayout(this);
    left.setOrientation(LinearLayout.VERTICAL);
    left.setGravity(Gravity.CENTER_HORIZONTAL);
    ovLogo = new ImageView(this);
    ovLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
    ovLogo.setBackground(round(Theme.c(0xFF241052)));
    left.addView(ovLogo, new LinearLayout.LayoutParams(dp(54), dp(36)));
    ovNo = new TextView(this);
    ovNo.setTextColor(0xFFEADCFF); ovNo.setTextSize(11);
    left.addView(ovNo);
    top.addView(left, new LinearLayout.LayoutParams(-2, -2));

    LinearLayout mid = new LinearLayout(this);
    mid.setOrientation(LinearLayout.VERTICAL);
    mid.setPadding(dp(12), 0, dp(8), 0);
    ovName = new TextView(this);
    ovName.setTextColor(TEXT); ovName.setTextSize(18); ovName.setTypeface(null, android.graphics.Typeface.BOLD);
    ovName.setSingleLine(); ovName.setEllipsize(TextUtils.TruncateAt.END);
    ovGroup = new TextView(this);
    ovGroup.setTextColor(0xFFF1E9FF); ovGroup.setTextSize(12); ovGroup.setSingleLine();
    ovStatus = new TextView(this);
    ovStatus.setTextColor(Theme.c(0xFFD9C2FF)); ovStatus.setTextSize(11); ovStatus.setText("Çözümleniyor…");
    mid.addView(ovName); mid.addView(ovGroup); mid.addView(ovStatus);
    top.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));

    LinearLayout right = new LinearLayout(this);
    right.setOrientation(LinearLayout.VERTICAL);
    right.setGravity(Gravity.END);
    ovClock = new TextView(this);
    ovClock.setTextColor(TEXT); ovClock.setTextSize(20); ovClock.setTypeface(null, android.graphics.Typeface.BOLD);
    right.addView(ovClock);
    LinearLayout r1 = new LinearLayout(this), r2 = new LinearLayout(this);
    r1.addView(ovTab("Seçenekler", 0, v -> options()), w1(2));
    r1.addView(ovTab("Cast", 0, v -> cast()), w1(2));
    r2.addView(ovTab("☰ Liste", 0, v -> { setFull(false); scrollToCurrent(); }), w1(2));
    r2.addView(ovTab("↺ Önceki", 0, v -> { if (prevC != null) play(prevC); }), w1(2));
    right.addView(r1, new LinearLayout.LayoutParams(dp(210), -2));
    right.addView(r2, new LinearLayout.LayoutParams(dp(210), -2));
    top.addView(right, new LinearLayout.LayoutParams(-2, -2));
    ov.addView(top, new LinearLayout.LayoutParams(-1, -2));

    LinearLayout row = new LinearLayout(this);
    View fav = ovTab("☆ Fav", 0xFF35D07F, v -> toggleFav(playing));
    ovFav = (TextView) ((FrameLayout) fav).getChildAt(0);
    row.addView(ovTab("Geri", 0xFFFF4D5E, v -> setFull(false)), w1(3));
    row.addView(fav, w1(3));
    row.addView(ovTab("◀ CH-", 0xFFFFD23F, v -> zap(-1)), w1(3));
    row.addView(ovTab("CH+ ▶", 0xFF3FA9FF, v -> zap(1)), w1(3));
    ov.addView(row, new LinearLayout.LayoutParams(-1, -2));

    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
    lp.setMargins(dp(36), 0, dp(36), dp(10));
    screen.addView(ov, lp);
  }

  void updateOv() {
    if (ov == null) return;
    Ch c = playing;
    if (c == null) return;
    ovName.setText(c.name);
    ovGroup.setText(c.group);
    ovNo.setText((c.no > 0 ? c.no : all.indexOf(c) + 1) + "/" + all.size());
    ovFav.setText((isFav(c) ? "★" : "☆") + " Fav");
    img(c.logo, ovLogo);
  }

  void showOv() {
    if (ov == null || !full) return;
    updateOv();
    ov.setVisibility(View.VISIBLE);
    ui.removeCallbacks(hideOv);
    ui.postDelayed(hideOv, 4500);
  }

  void options() {
    String[] items = {fitLabel(), resLabel()};
    host.pick(null, items, -1, i -> {
      if (i == 0) cycleFit(); else cycleRes();
      if (fitTv != null) fitTv.setText(fitLabel());
      if (resTv != null) resTv.setText(resLabel());
    });
  }

  void cast() {
    host.cast();
  }

  /** Araç tam ekranında kaydırma, parmağın yerini bildirmez; kaydırma bu noktadan (listenin ortası) başlatılır. Liste görünmüyorsa null. */
  int[] listAnchor() {
    if (listRef == null || full || !listRef.isShown() || listRef.getWidth() <= 0) return null;
    int[] p = new int[2];
    listRef.getLocationInWindow(p);
    return new int[]{p[0] + listRef.getWidth() / 2, p[1] + listRef.getHeight() / 2};
  }

  void scrollToCurrent() {
    for (int i = 0; i < shown.size(); i++) if (shown.get(i).url.equals(current)) { listRef.setSelection(i); return; }
  }

  static final int[] RESIZE = {0, 3, 4};
  static final String[] RESIZE_N = {"Sığdır", "Ekrana yay", "Yakınlaştır"};
  static final int[] QUALITY = {0, 1080, 720, 480};
  static final String[] QUALITY_N = {"Otomatik", "1080p", "720p", "480p"};

  int idx(int[] a, int v) { for (int i = 0; i < a.length; i++) if (a[i] == v) return i; return 0; }
  String fitLabel() { return "Görüntü: " + RESIZE_N[idx(RESIZE, prefs.getInt("resize", 0))]; }
  String resLabel() { return "Çözünürlük: " + QUALITY_N[idx(QUALITY, prefs.getInt("quality", 0))]; }
  void cycleFit() {
    int v = RESIZE[(idx(RESIZE, prefs.getInt("resize", 0)) + 1) % RESIZE.length];
    prefs.edit().putInt("resize", v).apply();
    pv.setResizeMode(v);
  }
  void cycleRes() {
    int v = QUALITY[(idx(QUALITY, prefs.getInt("quality", 0)) + 1) % QUALITY.length];
    prefs.edit().putInt("quality", v).apply();
    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
        .setMaxVideoSize(Integer.MAX_VALUE, v > 0 ? v : Integer.MAX_VALUE).build());
  }

  Button button(String s, View.OnClickListener l) {
    Button b = new Button(this);
    b.setText(s); b.setAllCaps(false); b.setTextColor(TEXT); b.setStateListAnimator(null);
    android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
    bg.addState(new int[]{android.R.attr.state_focused}, round(0xFF636366));
    bg.addState(new int[]{}, round(CARD));
    b.setBackground(bg);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.setMargins(0, 12, 0, 12);
    b.setLayoutParams(lp); b.setOnClickListener(l);
    return b;
  }

  void openSearch() {
    if (host.customKeyboard()) host.prompt("Kanal ara", search.getText().toString(), txt -> search.setText(txt));
    else search.requestFocus();
  }

  // ---- Radyo: görüntü yok, o yüzden siyah kutu yerine canlı bir "çalıyor" paneli gösterilir ----
  TextView radioName, radioGroup, radioPlay;
  ImageView radioPlayIcon;

  void radioIcon(boolean on) { if (radioPlayIcon != null) radioPlayIcon.setImageResource(on ? R.drawable.ic_w_pause : R.drawable.ic_w_play); }

  void togglePlay() {
    if (player == null) return;
    if (player.getPlayWhenReady() && playing != null) { player.pause(); radioIcon(false); if (radioPlay != null) radioPlay.setText("▶ Oynat"); }
    else {
      if (playing == null && !shown.isEmpty()) { play(shown.get(0)); return; }
      player.play(); radioIcon(true); if (radioPlay != null) radioPlay.setText("⏸ Durdur");
    }
  }

  /** Ses dalgası çubukları: çalarken hareket eder, durunca alçalır. */
  final class Eq extends View {
    final float[] h = new float[11];
    final android.graphics.Paint pt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    final Random rnd = new Random();
    final Runnable step = new Runnable() {
      @Override public void run() {
        boolean on = player != null && player.isPlaying();
        for (int i = 0; i < h.length; i++) {
          float t = on ? 0.15f + rnd.nextFloat() * 0.85f : 0.08f;
          h[i] += (t - h[i]) * 0.6f;
        }
        invalidate();
        ui.postDelayed(this, 150);
      }
    };
    Eq(Context c) { super(c); }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ui.post(step); }
    @Override protected void onDetachedFromWindow() { ui.removeCallbacks(step); super.onDetachedFromWindow(); }
    @Override protected void onDraw(android.graphics.Canvas cv) {
      int n = h.length;
      float w = getWidth(), ht = getHeight();
      float bw = w / (n * 2 - 1);
      for (int i = 0; i < n; i++) {
        pt.setColor(i % 2 == 0 ? Theme.c(0xFFFF3DF0) : Theme.c(0xFFA64BFF));
        float bh = Math.max(dp(4), h[i] * ht);
        float x = i * bw * 2;
        cv.drawRoundRect(x, ht - bh, x + bw, ht, bw / 2, bw / 2, pt);
      }
    }
  }

  /** Radyo kapağı: istasyon adına göre renkli yuvarlak kapak ve çalarken dışa yayılan halkalar. */
  final class RadioViz extends View {
    final android.graphics.Paint pt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    String name = "", logoUrl = "";
    android.graphics.Bitmap logo;
    float phase;
    long last;
    final Runnable step = new Runnable() {
      @Override public void run() {
        long now = android.os.SystemClock.uptimeMillis();
        float dt = last == 0 ? 0 : Math.min(100, now - last) / 1000f;
        last = now;
        if (player != null && player.isPlaying()) { phase = (phase + dt * 0.45f) % 1f; invalidate(); }
        ui.postDelayed(this, 33);
      }
    };
    RadioViz(Context c) { super(c); }
    void setName(String n) {
      name = n == null ? "" : n;
      if (radioPanel != null) radioPanel.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
          new int[]{android.graphics.Color.HSVToColor(new float[]{Math.abs(name.hashCode()) % 360, 0.6f, 0.5f}), 0xFF121212}));
      invalidate();
    }
    void setLogo(String url) {
      final String u = url == null ? "" : url;
      if (u.equals(logoUrl)) return;
      logoUrl = u;
      logo = null;
      invalidate();
      if (u.isEmpty()) return;
      try {
        com.bumptech.glide.Glide.with(TvScreen.this).asBitmap().load(u).into(new com.bumptech.glide.request.target.CustomTarget<android.graphics.Bitmap>(512, 512) {
          @Override public void onResourceReady(android.graphics.Bitmap b, com.bumptech.glide.request.transition.Transition<? super android.graphics.Bitmap> t) {
            if (u.equals(logoUrl)) { logo = b; invalidate(); }
          }
          @Override public void onLoadCleared(android.graphics.drawable.Drawable d) { logo = null; }
        });
      } catch (Throwable ignored) {}
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ui.post(step); }
    @Override protected void onDetachedFromWindow() { ui.removeCallbacks(step); super.onDetachedFromWindow(); }
    @Override protected void onDraw(android.graphics.Canvas cv) {
      float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2;
      float r = Math.min(w, h) * 0.30f, max = Math.min(w, h) / 2f;
      int hue = Math.abs(name.hashCode()) % 360;
      int c1 = android.graphics.Color.HSVToColor(new float[]{hue, 0.55f, 0.98f});
      int c2 = android.graphics.Color.HSVToColor(new float[]{(hue + 40) % 360, 0.80f, 0.55f});
      float half = r * 1.05f, rad = dp(14);
      // yayılan yumuşak halkalar (yuvarlak köşeli)
      pt.setStyle(android.graphics.Paint.Style.STROKE);
      pt.setStrokeWidth(dp(2));
      for (int i = 0; i < 3; i++) {
        float f = (phase + i / 3f) % 1f;
        float e = half + (max - half) * f * 0.9f;
        pt.setColor((c1 & 0x00FFFFFF) | ((int) ((1f - f) * 110) << 24));
        cv.drawRoundRect(cx - e, cy - e, cx + e, cy + e, rad + e - half, rad + e - half, pt);
      }
      // gölge + kapak
      pt.setStyle(android.graphics.Paint.Style.FILL);
      pt.setColor(0x55000000);
      cv.drawRoundRect(cx - half + dp(3), cy - half + dp(8), cx + half + dp(3), cy + half + dp(8), rad, rad, pt);
      pt.setShader(new android.graphics.LinearGradient(cx - half, cy - half, cx + half, cy + half, c1, c2, android.graphics.Shader.TileMode.CLAMP));
      cv.drawRoundRect(cx - half, cy - half, cx + half, cy + half, rad, rad, pt);
      pt.setShader(null);
      pt.setColor(0xFFFFFFFF);
      pt.setTextAlign(android.graphics.Paint.Align.CENTER);
      pt.setTextSize(r * 1.1f);
      pt.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
      String ch = name.isEmpty() ? "📻" : name.substring(0, 1).toUpperCase(new Locale("tr", "TR"));
      if (logo == null || logo.isRecycled()) { cv.drawText(ch, cx, cy + r * 0.38f, pt); return; }
      cv.drawRoundRect(cx - half, cy - half, cx + half, cy + half, rad, rad, pt);   // beyaz zemin
      float side = half - dp(4), scale = Math.min(side * 2 / logo.getWidth(), side * 2 / logo.getHeight());
      float bw = logo.getWidth() * scale / 2, bh = logo.getHeight() * scale / 2;
      cv.drawBitmap(logo, null, new android.graphics.RectF(cx - bw, cy - bh, cx + bw, cy + bh), pt);
    }
  }

  /** İnce, akıcı dalga: çalarken üç katman sinüs dalgası kayar. */
  final class Wave extends View {
    final android.graphics.Paint pt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    final android.graphics.Path path = new android.graphics.Path();
    float t, amp;
    long last;
    final Runnable step = new Runnable() {
      @Override public void run() {
        long now = android.os.SystemClock.uptimeMillis();
        float dt = last == 0 ? 0 : Math.min(100, now - last) / 1000f;
        last = now;
        boolean on = player != null && player.isPlaying();
        amp += ((on ? 1f : 0.08f) - amp) * Math.min(1f, dt * 4f);
        if (on || amp > 0.09f) { t += dt; invalidate(); }
        ui.postDelayed(this, 33);
      }
    };
    Wave(Context c) { super(c); }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ui.post(step); }
    @Override protected void onDetachedFromWindow() { ui.removeCallbacks(step); super.onDetachedFromWindow(); }
    @Override protected void onDraw(android.graphics.Canvas cv) {
      float w = getWidth(), h = getHeight(), mid = h / 2;
      int[] col = {0xCC1ED760, 0x881ED760, 0x66FFFFFF};
      float[] sp = {2.2f, 3.1f, 4.0f}, fr = {1.6f, 2.4f, 3.3f}, am = {0.42f, 0.30f, 0.20f};
      pt.setStyle(android.graphics.Paint.Style.STROKE);
      pt.setStrokeWidth(dp(2));
      for (int k = 0; k < 3; k++) {
        path.reset();
        for (float x = 0; x <= w; x += dp(4)) {
          float edge = (float) Math.sin(Math.PI * x / w);          // uçlarda sönsün
          float y = mid + (float) Math.sin(x / w * fr[k] * 6.28f + t * sp[k]) * h * am[k] * amp * edge;
          if (x == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        pt.setColor(col[k]);
        cv.drawPath(path, pt);
      }
    }
  }

  RadioViz radioViz;
  FrameLayout radioPanel;

  void buildRadioPanel() {
    FrameLayout p = new FrameLayout(this);
    radioPanel = p;
    p.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF3A3A3A, 0xFF121212}));
    LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setGravity(Gravity.CENTER);
    col.setPadding(dp(12), dp(8), dp(12), dp(8));

    radioViz = new RadioViz(this);
    col.addView(radioViz, new LinearLayout.LayoutParams(-1, 0, 1));

    radioName = new TextView(this);
    radioName.setText("Radyo");
    radioName.setTextColor(TEXT);
    radioName.setTextSize(26);
    radioName.setTypeface(null, android.graphics.Typeface.BOLD);
    radioName.setGravity(Gravity.CENTER);
    radioName.setSingleLine();
    radioName.setEllipsize(TextUtils.TruncateAt.END);
    col.addView(radioName, new LinearLayout.LayoutParams(-1, -2));

    radioGroup = new TextView(this);
    radioGroup.setText("● CANLI YAYIN");
    radioGroup.setTextColor(0xFFFFFFFF);
    radioGroup.setTextSize(12);
    radioGroup.setLetterSpacing(0.12f);
    radioGroup.setGravity(Gravity.CENTER);
    GradientDrawable pill = new GradientDrawable();
    pill.setColor(0x33FFFFFF);
    pill.setCornerRadius(dp(14));
    pill.setColor(0xFF1ED760);
    radioGroup.setBackground(pill);
    radioGroup.setTextColor(0xFF000000);
    radioGroup.setTypeface(null, android.graphics.Typeface.BOLD);
    radioGroup.setPadding(dp(14), dp(4), dp(14), dp(4));
    LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
    glp.topMargin = dp(6);
    col.addView(radioGroup, glp);

    LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, dp(44));
    wlp.topMargin = dp(8);
    wlp.leftMargin = dp(24);
    wlp.rightMargin = dp(24);
    col.addView(new Wave(this), wlp);

    // Spotify tarzı kontroller: geri, oynat/durdur (halkalı), ileri
    LinearLayout ctl = new LinearLayout(this);
    ctl.setGravity(Gravity.CENTER);
    ImageView pv0 = new ImageView(this);
    pv0.setImageResource(R.drawable.ic_w_prev);
    pv0.setPadding(dp(10), dp(10), dp(10), dp(10));
    pv0.setFocusable(true);
    pv0.setOnClickListener(v -> zap(-1));
    radioPlayIcon = new ImageView(this);
    radioPlayIcon.setImageResource(player != null && player.isPlaying() ? R.drawable.ic_w_pause : R.drawable.ic_w_play);
    radioPlayIcon.setPadding(dp(14), dp(14), dp(14), dp(14));
    GradientDrawable ring = new GradientDrawable();
    ring.setShape(GradientDrawable.OVAL);
    ring.setColor(0x00000000);
    ring.setStroke(dp(2), 0xFFFFFFFF);
    radioPlayIcon.setBackground(ring);
    radioPlayIcon.setFocusable(true);
    radioPlayIcon.setOnClickListener(v -> togglePlay());
    ImageView nx = new ImageView(this);
    nx.setImageResource(R.drawable.ic_w_next);
    nx.setPadding(dp(10), dp(10), dp(10), dp(10));
    nx.setFocusable(true);
    nx.setOnClickListener(v -> zap(1));
    ctl.addView(pv0, new LinearLayout.LayoutParams(dp(52), dp(52)));
    LinearLayout.LayoutParams cplay = new LinearLayout.LayoutParams(dp(60), dp(60));
    cplay.leftMargin = cplay.rightMargin = dp(14);
    ctl.addView(radioPlayIcon, cplay);
    ctl.addView(nx, new LinearLayout.LayoutParams(dp(52), dp(52)));
    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
    clp.topMargin = dp(6);
    col.addView(ctl, clp);

    p.addView(col, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
    screen.addView(p, new FrameLayout.LayoutParams(-1, -1));
  }

  void showContent(View v) {
    shownView = v;
    host.setContent(v);
  }

  void load() {
    final boolean iptv = "iptv".equals(mode);
    final boolean radio = "radio".equals(mode);
    final String url = iptv ? prefs.getString(IptvMenu.KEY_CUR, "") : radio ? HomeActivity.RADIO_URL
        : film ? HomeActivity.FILM_URL : HomeActivity.TV_URL;
    // Radyo: derle.yml'de RADIO_URL yoksa uygulamanın içindeki liste kullanılır
    if (radio && url.isEmpty()) {
      new Thread(() -> {
        try (java.io.InputStream in = getAssets().open("radyolar.m3u")) {
          String text = new String(Playlist.readAll(in), "UTF-8");
          List<Ch> r = convert(Playlist.parse(text));
          runOnUiThread(() -> showList(r));
        } catch (Exception e) {
          runOnUiThread(() -> toast("Radyo listesi açılamadı"));
        }
      }).start();
      return;
    }
    final String listName = prefs.getString(IptvMenu.KEY_CUR_NAME, "");
    // Xtream hesabıysa Canlı TV / Filmler / Diziler seçici görünür
    xacc = iptv ? Xtream.parse(url) : null;
    xtType = 0;
    typeBtn.setText("Canlı TV ▾");
    typeBtn.setVisibility(xacc != null ? View.VISIBLE : View.GONE);
    if (url.isEmpty()) {
      toast(iptv ? "Önce IPTV menüsünden bir liste seçin" : film ? "Film listesi henüz eklenmemiş" : "Kanal listesi tanımlı değil");
      return;
    }
    // Tek yayın linki (mp4, mpd, rtmp…): indirmeden doğrudan oynatılır
    if (iptv && Playlist.isDirect(url)) {
      List<Ch> one = convert(Playlist.single(listName, url));
      runOnUiThread(() -> { showList(one); if (playing == null || !playing.url.equals(url)) play(one.get(0)); });
      return;
    }
    final java.io.File cf = Playlist.cacheFile(this, url);
    final boolean[] hadCache = {false};
    new Thread(() -> {
      java.io.File tmp = null;
      try {
        // 1) Önbellekteki liste anında gösterilir
        if (cf.exists()) {
          try {
            List<Ch> c1 = convert(Playlist.parseFile(cf));
            if (!c1.isEmpty()) { hadCache[0] = true; runOnUiThread(() -> showList(c1)); }
          } catch (Exception ignored) {}
        }
        if (!hadCache[0]) runOnUiThread(() -> toast("Kanallar yükleniyor…"));
        // 2) Güncel liste arka planda dosyaya indirilir
        tmp = java.io.File.createTempFile("list", ".tmp", getCacheDir());
        if (iptv) {
          // Önce VLC gibi, olmazsa tarayıcı gibi dene
          Exception dl = null;
          try { Playlist.toFile(url, Playlist.VLC_UA, tmp); }
          catch (Exception first) {
            try { Playlist.toFile(url, UA, tmp); } catch (Exception second) { dl = second; }
          }
          // Xtream hesabında get.php kapalıysa ya da liste boş geliyorsa giriş ve liste player_api.php ile alınır
          Xtream.Account xa = Xtream.parse(url);
          if (xa != null && (dl != null || !Playlist.head(tmp).contains("#EXTINF"))) Xtream.m3uTo(xa, tmp);
          else if (dl != null) throw dl;
        } else {
          // Önce tarayıcı gibi, olmazsa (hata ya da liste yerine web sayfası geldiyse) VLC gibi dene
          try { Playlist.toFile(url, UA, tmp); }
          catch (Exception first) { Playlist.toFile(url, Playlist.VLC_UA, tmp); }
          if (!Playlist.head(tmp).contains("#EXT")) Playlist.toFile(url, Playlist.VLC_UA, tmp);
        }
        if (hadCache[0] && Playlist.same(tmp, cf)) return;
        // Link bir kanal listesi değil HLS yayınının kendisiyse tek kanal olarak açılır
        if (iptv && Playlist.isStream(Playlist.head(tmp))) {
          List<Ch> one = convert(Playlist.single(listName, url));
          runOnUiThread(() -> { showList(one); if (playing == null || !playing.url.equals(url)) play(one.get(0)); });
          return;
        }
        List<Ch> c2 = convert(Playlist.parseFile(tmp));
        if (c2.isEmpty()) throw new Exception("bos");
        tmp.renameTo(cf);
        runOnUiThread(() -> showList(c2));
      } catch (Exception ex) {
        final String why = ex.getMessage() != null && ex.getMessage().startsWith("HTTP") ? " (" + ex.getMessage() + ")" : "";
        final String xmsg = ex.getMessage() != null && ex.getMessage().startsWith("Xtream: ") ? ex.getMessage().substring(8) : null;
        if (xmsg != null) { if (!hadCache[0]) runOnUiThread(() -> toast("Hesap açılamadı: " + xmsg)); return; }
        final String tech = ex.getClass().getSimpleName() + (ex.getMessage() == null ? "" : ": " + ex.getMessage().replaceAll("\\S+://\\S+", "[adres]"));
        if (!hadCache[0]) runOnUiThread(() -> toast("Liste açılamadı" + why + ". " + (why.contains("401") || why.contains("403")
            ? "Kullanıcı adı / şifre yanlış ya da üyelik bitmiş olabilir." : "Link çalışmıyor olabilir ya da internet yok.") + " [" + tech + "]"));
      } catch (OutOfMemoryError big) {
        runOnUiThread(() -> toast("Liste bu telefon için çok büyük"));
      } finally {
        if (tmp != null) tmp.delete();
      }
    }).start();
  }

  List<Ch> convert(List<Playlist.Ch> src) {
    List<Ch> out = new ArrayList<>(src.size());
    for (Playlist.Ch s : src) {
      Ch ch = new Ch(s.name, s.group, s.url);
      ch.logo = s.logo; ch.ua = s.ua; ch.ref = s.ref;
      out.add(ch);
    }
    return out;
  }

  /** Sesli komutla söylenen kanal adını listede bulup oynatır. */
  /** Sesli komut: sonraki / önceki / durdur / devam. true = anlaşıldı. */
  boolean voiceCtl(String c) {
    if (c.equals("sonraki") || c.equals("ileri") || c.equals("sonraki kanal") || c.equals("sonraki radyo") || c.equals("siradaki")) { zap(1); return true; }
    if (c.equals("onceki") || c.equals("onceki kanal") || c.equals("onceki radyo")) { zap(-1); return true; }
    if (c.equals("durdur") || c.equals("duraklat") || c.equals("dur") || c.equals("sustur")) {
      if (player != null && player.getPlayWhenReady()) togglePlay();
      return true;
    }
    if (c.equals("devam") || c.equals("devam et") || c.equals("oynat") || c.equals("cal") || c.equals("baslat")) {
      if (player == null || !player.getPlayWhenReady() || playing == null) togglePlay();
      return true;
    }
    return false;
  }

  boolean playByName(String q) {
    Ch c = Voice.best(all, q);
    if (c == null) return false;
    play(c);
    toast(c.name);
    return true;
  }

  void showList(List<Ch> out) {
    if (player == null) return;   // ekran kapandıktan sonra gelen sonuç
    liveAll = new ArrayList<>(out);
    if (xtType != 0) return;   // film/dizi listesine bakılırken canlı liste sadece saklanır
    boolean first = !listShown;
    listShown = true;
    all.clear(); all.addAll(out); renumber();
    migrateFavs(all);
    if ("radio".equals(mode)) findLogos(out);
    if (first) { group = ALL; groupBtn.setText(ALL); }
    filter();
    if (first && !film) {
      Ch hit = null;
      for (Ch c : all) if (c.url.equals(current)) { hit = c; break; }
      if (hit == null) {   // link değişmişse son izlenen kanal adıyla bulunur
        String ln = prefs.getString("lastn_" + mode, "");
        if (!ln.isEmpty()) for (Ch c : all) if (favKey(c).equals(ln)) { hit = c; break; }
      }
      if (hit != null) play(hit);
    }
    // Sesli komuttan gelen kanal isteği (en çok 1 dakika geçerli)
    if (Voice.pending != null) {
      String q = Voice.pending;
      boolean fresh = System.currentTimeMillis() - Voice.pendingAt < 60000 && mode.equals(Voice.pendingMode);
      if (fresh) {
        Voice.pending = null;
        if (!playByName(q)) toast("Kanal bulunamadı: " + q);
      } else if (System.currentTimeMillis() - Voice.pendingAt >= 60000) Voice.pending = null;
    }
  }

  void findLogos(List<Ch> list) {
    new Thread(() -> {
      Map<String, String> m = LogoFinder.load(getApplicationContext());
      runOnUiThread(() -> {
        if (player == null) return;
        LogoFinder.apply(list, m);
        adapter.notifyDataSetChanged();
        if (playing != null && radioViz != null) radioViz.setLogo(playing.logo);
      });
    }).start();
  }

  void pickType() {
    if (xacc == null) return;
    String[] it = {"Canlı TV", "Filmler", "Diziler"};
    host.pick(null, it, xtType, this::setType);
  }

  void setType(int t) {
    if (t == xtType || xacc == null) return;
    xtType = t;
    typeBtn.setText(new String[]{"Canlı TV", "Filmler", "Diziler"}[t] + " ▾");
    pv.setUseController(t != 0);
    search.setText("");
    if (t == 0) { showX(liveAll); return; }
    toast(t == 1 ? "Filmler yükleniyor…" : "Diziler yükleniyor…");
    final Xtream.Account a = xacc;
    new Thread(() -> {
      try {
        List<Ch> r = loadX(a, t == 2);
        runOnUiThread(() -> {
          if (xtType != t) return;
          if (r.isEmpty()) toast(t == 1 ? "Hesapta film yok" : "Hesapta dizi yok");
          showX(r);
        });
      } catch (Exception e) {
        runOnUiThread(() -> toast((t == 1 ? "Filmler" : "Diziler") + " alınamadı. Bu hesapta olmayabilir."));
      } catch (OutOfMemoryError big) {
        runOnUiThread(() -> toast((t == 1 ? "Film" : "Dizi") + " listesi bu cihaz için çok büyük"));
      }
    }).start();
  }

  /** Kanal numaralarını bir kez yazar; liste kaydırılırken her satırda indexOf (O(n)) aranmasın. */
  void renumber() { for (int i = 0; i < all.size(); i++) all.get(i).no = i + 1; }

  void showX(List<Ch> l) {
    all.clear(); all.addAll(l); renumber();
    group = ALL; groupBtn.setText(ALL);
    filter();
    if (listRef != null) listRef.setSelection(0);
  }

  /** Xtream film (VOD) ya da dizi listesini player_api.php'den alır. */
  List<Ch> loadX(Xtream.Account a, boolean series) throws Exception {
    final Map<String, String> cats = new HashMap<>();
    try {
      Xtream.stream(Xtream.api(a, series ? "get_series_categories" : "get_vod_categories"),
          new String[]{"category_id", "category_name"}, 5000, v -> { cats.put(v[0], v[1]); return true; });
    } catch (Exception ignored) {}
    final List<Ch> out = new ArrayList<>();
    final String[] keys = series
        ? new String[]{"series_id", "name", "category_id", "cover"}
        : new String[]{"stream_id", "name", "category_id", "stream_icon", "container_extension"};
    Xtream.stream(Xtream.api(a, series ? "get_series" : "get_vod_streams"), keys, Playlist.MAX, v -> {
      String id = v[0];
      if (id.isEmpty()) return true;
      String g = cats.get(v[2]);
      String url = series ? "xtseries://" + id
          : a.base + "/movie/" + android.net.Uri.encode(a.user) + "/" + android.net.Uri.encode(a.pass) + "/" + id + "."
            + (v[4].isEmpty() ? "mp4" : v[4]);
      Ch c = new Ch(v[1].isEmpty() ? id : v[1], g == null ? "Diğer" : g, url);
      if (v[3].startsWith("http")) c.logo = v[3];
      out.add(c);
      return true;
    });
    return out;
  }

  /** Diziye basınca bölümleri alıp seçtirir. */
  void openSeries(Ch s) {
    if (xacc == null) return;
    toast("Bölümler yükleniyor…");
    final Xtream.Account a = xacc;
    final String sid = s.url.substring("xtseries://".length());
    new Thread(() -> {
      try {
        org.json.JSONObject j = new org.json.JSONObject(Xtream.get(Xtream.api(a, "get_series_info") + "&series_id=" + sid));
        org.json.JSONObject eps = j.optJSONObject("episodes");
        final List<Ch> list = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        if (eps != null) {
          List<String> keys = new ArrayList<>();
          Iterator<String> it = eps.keys();
          while (it.hasNext()) keys.add(it.next());
          Collections.sort(keys, (x, y) -> {
            try { return Integer.parseInt(x) - Integer.parseInt(y); } catch (Exception e) { return x.compareTo(y); }
          });
          for (String k : keys) {
            org.json.JSONArray arr = eps.optJSONArray(k);
            if (arr == null) continue;
            for (int n = 0; n < arr.length(); n++) {
              org.json.JSONObject e = arr.getJSONObject(n);
              String eid = e.optString("id", "");
              if (eid.isEmpty()) continue;
              String ext = e.optString("container_extension", "mp4");
              String title = e.optString("title", "");
              String lab = "S" + k + " B" + e.optString("episode_num", String.valueOf(n + 1));
              Ch c = new Ch(s.name + " · " + lab, s.group, a.base + "/series/" + android.net.Uri.encode(a.user) + "/"
                  + android.net.Uri.encode(a.pass) + "/" + eid + "." + ext);
              c.logo = s.logo;
              list.add(c);
              names.add(lab + (title.isEmpty() ? "" : " · " + title));
            }
          }
        }
        runOnUiThread(() -> {
          if (list.isEmpty()) { toast("Bölüm bulunamadı"); return; }
          host.pick(s.name, names.toArray(new String[0]), -1, i -> play(list.get(i)));
        });
      } catch (Exception e) {
        runOnUiThread(() -> toast("Bölümler alınamadı"));
      }
    }).start();
  }

  void filter() {
    Locale tr = new Locale("tr");
    String q = search.getText().toString().toLowerCase(tr);
    shown.clear();
    for (Ch c : all) {
      boolean ok = group.equals(ALL) || (group.equals(FAV) ? isFav(c) : c.group.equals(group));
      if (ok && c.name.toLowerCase(tr).contains(q)) shown.add(c);
    }
    adapter.notifyDataSetChanged();
  }

  void pickGroup() {
    Set<String> s = new LinkedHashSet<>(Arrays.asList(ALL, FAV));
    for (Ch c : all) s.add(c.group);
    String[] items = s.toArray(new String[0]);
    host.pick(null, items, -1, i -> { group = items[i]; groupBtn.setText(group); filter(); });
  }

  final Runnable hide = () -> info.setVisibility(View.GONE);

  void play(Ch c) {
    if (player == null) return;
    if (film) { side.setVisibility(View.GONE); screen.setVisibility(View.VISIBLE); setFull(true); screen.requestFocus(); screen.getChildAt(0).requestFocus(); }
    if (playing != null && playing != c) prevC = playing;
    current = c.url;
    prefs.edit().putString("last_" + mode, current).putString("lastn_" + mode, favKey(c)).apply();
    playing = c;
    sizeText = "";
    if (ovStatus != null) ovStatus.setText("Çözümleniyor…");
    triedAgent = false;
    triedProg = false;
    triedM3u8 = false;
    typeSaved = false;
    wasReady = false;
    retries = 0;
    ui.removeCallbacks(reconnect);
    String known = prefs.getString("t" + c.url.hashCode(), "");
    boolean hls = known.equals("h") || (known.isEmpty() && guessHls(c.url));
    triedHls = hls;
    start(c, hls);
    info.setText(c.name);
    info.removeCallbacks(hide);
    if (full && ov != null) { info.setVisibility(View.GONE); showOv(); }
    else { info.setVisibility(View.VISIBLE); info.postDelayed(hide, 2500); }
    if (titleView != null) titleView.setText(c.name);
    if ("radio".equals(mode)) {
      info.removeCallbacks(hide); info.setVisibility(View.GONE);
      if (radioName != null) radioName.setText(c.name);
      if (radioViz != null) { radioViz.setName(c.name); radioViz.setLogo(c.logo); }
      radioIcon(true);
      if (radioPlay != null) radioPlay.setText("⏸ Durdur");
      if (radioGroup != null) radioGroup.setText("● CANLI YAYIN" + (c.group == null || c.group.isEmpty() ? "" : "  ·  " + c.group.toUpperCase(new Locale("tr"))));
    }
    adapter.notifyDataSetChanged();
  }

  /** Canlı TV linklerinin çoğu HLS; uzantısı belli değilse önce HLS denenir (önce düz dosya deneyip hata almak saniyeler kaybettiriyordu). */
  boolean guessHls(String url) {
    if (Playlist.looksHls(url)) return true;
    if (film || "radio".equals(mode)) return false;
    String u = url.toLowerCase(Locale.ROOT);
    int q = u.indexOf('?');
    String path = q >= 0 ? u.substring(0, q) : u;
    if (u.startsWith("rtmp") || u.startsWith("rtsp://") || u.startsWith("udp://")) return false;
    return !path.matches(".*\\.(ts|mp4|mkv|avi|mov|webm|flv|mp3|aac|mpd|ism)$") && !path.contains(".ism/");
  }

  void start(Ch c, boolean hls) {
    usingHls = hls;
    active = c;
    String def = "iptv".equals(mode) ? Playlist.VLC_UA : UA;
    http.setUserAgent(triedAgent ? "Lavf/58.76.100" : c.ua.isEmpty() ? def : c.ua);
    Map<String, String> headers = new HashMap<>();
    if (!c.ref.isEmpty()) headers.put("Referer", c.ref);
    http.setDefaultRequestProperties(headers);
    qStage = 0;
    setStage(0);   // en düşük çözünürlükle hemen açılır, sonra kademeli yükselir
    ui.removeCallbacks(restoreQuality);
    ui.postDelayed(restoreQuality, 8000);
    player.setMediaSource(Playlist.source(this, http, c.url, hls, !film));
    player.prepare();
    if (parked) resume = true; else player.play();   // başka ekrandayken başlatma
  }

  // Düşük çözünürlükle hızlı başla, yayın oturdukça kademeli yüksel: en düşük -> 480p -> 720p -> ayarlanan kalite
  int qStage = 3;

  void setStage(int s) {
    int q = prefs.getInt("quality", 0);
    int full = q > 0 ? q : Integer.MAX_VALUE;
    int cap = s <= 0 || s >= 3 ? full : Math.min(full, s == 1 ? 480 : 720);
    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
        .setForceLowestBitrate(s == 0).setMaxVideoSize(Integer.MAX_VALUE, cap).build());
  }

  final Runnable restoreQuality = new Runnable() {
    @Override public void run() {
      if (player == null || qStage >= 3) return;
      setStage(++qStage);
      if (qStage < 3) ui.postDelayed(this, qStage == 1 ? 2500 : 3500);
    }
  };

  void zap(int step) {
    if (shown.isEmpty()) return;
    int i = 0;
    while (i < shown.size() && !shown.get(i).url.equals(current)) i++;
    if (i == shown.size()) i = step > 0 ? -1 : 0;
    play(shown.get((i + step + shown.size()) % shown.size()));
  }

  LinearLayout pageBox;
  LinearLayout.LayoutParams screenLp;

  void setFull(boolean f) {
    full = f;
    side.setVisibility(f ? View.GONE : View.VISIBLE);
    if (header != null) header.setVisibility(f ? View.GONE : View.VISIBLE);
    if (ov != null) { if (f) showOv(); else { ui.removeCallbacks(hideOv); ov.setVisibility(View.GONE); } }
    if (bar != null) bar.setVisibility(f ? View.GONE : View.VISIBLE);
    // tam ekranda kenar boşluğu, mor çerçeve ve yuvarlak köşe kalmasın: görüntü ekranı tamamen kaplasın
    if (pageBox != null && screenLp != null) {
      pageBox.setPadding(f ? 0 : dp(10), f ? 0 : dp(8), f ? 0 : dp(10), f ? 0 : dp(8));
      screenLp.topMargin = f ? 0 : dp(6);
      screen.setLayoutParams(screenLp);
    }
    screen.setPadding(f ? 0 : dp(2), f ? 0 : dp(2), f ? 0 : dp(2), f ? 0 : dp(2));
    if (f) screen.setBackgroundColor(Color.BLACK); else screen.setBackground(border(Color.BLACK, ACCENT, 0, dp(14)));
    screen.setClipToOutline(!f);
    host.fullscreen(f);
  }

  @Override public boolean onKey(KeyEvent e) {
    int k = e.getKeyCode(), step = 0;
    if (k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_MEDIA_NEXT || full && !film && k == KeyEvent.KEYCODE_DPAD_UP) step = 1;
    if (k == KeyEvent.KEYCODE_CHANNEL_DOWN || k == KeyEvent.KEYCODE_MEDIA_PREVIOUS || full && !film && k == KeyEvent.KEYCODE_DPAD_DOWN) step = -1;
    if (step != 0) { if (e.getAction() == KeyEvent.ACTION_DOWN) zap(step); return true; }
    if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE) {
      if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && player != null) {
        boolean on = player.getPlayWhenReady();
        if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || on != (k == KeyEvent.KEYCODE_MEDIA_PLAY)) togglePlay();
      }
      return true;
    }
    if (full && !film && k == KeyEvent.KEYCODE_DPAD_CENTER) {
      if (e.getAction() == KeyEvent.ACTION_UP) { if (ov != null && ov.getVisibility() == View.VISIBLE) hideOv.run(); else showOv(); }
      return true;
    }
    return false;
  }

  void img(String url, ImageView v) {
    try { com.bumptech.glide.Glide.with(this).load(url == null || url.isEmpty() ? null : url).into(v); }
    catch (Throwable ignored) {}
  }

  int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

  /** Radyo: Spotify tarzı renkli istasyon kartı (afiş) ve altında istasyon adı. */
  View radioCard(Ch c, View v) {
    LinearLayout box = (LinearLayout) v;
    if (box == null) {
      box = new LinearLayout(this);
      box.setOrientation(LinearLayout.VERTICAL);
      box.setPadding(dp(4), dp(4), dp(4), dp(4));
      FrameLayout art = new FrameLayout(this);
      art.setClipToOutline(true);
      TextView letter = new TextView(this);
      letter.setTextColor(0xFFFFFFFF);
      letter.setTextSize(17);
      letter.setMaxLines(3);
      letter.setPadding(dp(10), dp(18), dp(10), dp(8));
      letter.setTypeface(null, android.graphics.Typeface.BOLD);
      letter.setGravity(Gravity.CENTER);
      art.addView(letter, new FrameLayout.LayoutParams(-1, -1));
      ImageView logo = new ImageView(this);
      logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
      logo.setPadding(dp(14), dp(14), dp(14), dp(14));
      art.addView(logo, new FrameLayout.LayoutParams(-1, -1));
      TextView tag = new TextView(this);
      tag.setText("RADYO");
      tag.setTextSize(9);
      tag.setLetterSpacing(0.12f);
      tag.setTextColor(0xFF000000);
      tag.setTypeface(null, android.graphics.Typeface.BOLD);
      tag.setBackground(round(0xE6FFFFFF));
      tag.setPadding(dp(6), dp(1), dp(6), dp(1));
      FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
      tp.leftMargin = dp(8); tp.topMargin = dp(8);
      art.addView(tag, tp);
      TextView live = new TextView(this);
      live.setText("●");
      live.setTextSize(16);
      live.setTextColor(0xFF1ED760);
      FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
      lp.rightMargin = dp(8); lp.topMargin = dp(4);
      art.addView(live, lp);
      box.addView(art, new LinearLayout.LayoutParams(-1, dp(104)));
      TextView t = new TextView(this);
      t.setTextColor(TEXT);
      t.setTextSize(13);
      t.setTypeface(null, android.graphics.Typeface.BOLD);
      t.setSingleLine();
      t.setEllipsize(TextUtils.TruncateAt.END);
      t.setPadding(dp(2), dp(6), dp(2), 0);
      box.addView(t);
    }
    FrameLayout art = (FrameLayout) box.getChildAt(0);
    int hue = Math.abs(c.name.hashCode()) % 360;
    GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{
        android.graphics.Color.HSVToColor(new float[]{hue, 0.55f, 0.98f}),
        android.graphics.Color.HSVToColor(new float[]{(hue + 40) % 360, 0.80f, 0.58f})});
    g.setCornerRadius(dp(12));
    art.setBackground(g);
    boolean has = c.logo != null && c.logo.startsWith("http");
    TextView letter = (TextView) art.getChildAt(0);
    letter.setText(c.name.isEmpty() ? "📻" : c.name);
    letter.setVisibility(View.VISIBLE);   // logo yüklenene (ya da yüklenemezse) ad görünür
    ImageView logo = (ImageView) art.getChildAt(1);
    try {
      com.bumptech.glide.Glide.with(this).load(has ? c.logo : null)
          .listener(new com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable>() {
            @Override public boolean onLoadFailed(com.bumptech.glide.load.engine.GlideException e, Object model,
                com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target, boolean first) { return false; }
            @Override public boolean onResourceReady(android.graphics.drawable.Drawable d, Object model,
                com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target, com.bumptech.glide.load.DataSource source, boolean first) {
              letter.setVisibility(View.INVISIBLE);
              return false;
            }
          }).into(logo);
    } catch (Throwable ignored) {}
    boolean on = c.url.equals(current);
    art.getChildAt(3).setVisibility(on ? View.VISIBLE : View.GONE);
    TextView t = (TextView) box.getChildAt(1);
    t.setText((isFav(c) ? "★ " : "") + c.name);
    t.setTextColor(on ? 0xFF1ED760 : TEXT);
    return box;
  }

  View poster(Ch c, View v) {
    LinearLayout box = (LinearLayout) v;
    if (box == null) {
      box = new LinearLayout(this);
      box.setOrientation(LinearLayout.VERTICAL);
      ImageView img = new ImageView(this);
      img.setScaleType(ImageView.ScaleType.CENTER_CROP);
      img.setBackground(round(CARD));
      img.setClipToOutline(true);
      box.addView(img, new LinearLayout.LayoutParams(-1, dp(190)));
      TextView t = new TextView(this);
      t.setTextColor(TEXT);
      t.setLines(2);
      t.setEllipsize(TextUtils.TruncateAt.END);
      t.setPadding(8, 8, 8, 0);
      box.addView(t);
    }
    img(c.logo, (ImageView) box.getChildAt(0));
    ((TextView) box.getChildAt(1)).setText((isFav(c) ? "★ " : "") + c.name);
    return box;
  }

  @Override public boolean onBack() {
    if (film && screen.getVisibility() == View.VISIBLE) {
      player.stop();
      setFull(false);
      screen.setVisibility(View.GONE);
      return true;
    }
    if (full) { setFull(false); return true; }
    return false;
  }

  boolean stopped, resume, parked;
  long parkPos;

  /** Uygulama arkaya geçti (geri vites kamerası, navigasyon, başka uygulama): yayın susmaz, görüntü kapanır, ses biraz kısılır. */
  @Override public void stop() {
    if (player != null && !stopped) {
      resume = player.getPlayWhenReady();
      stopped = true;
      videoOff(true);
      if (duck != null) duck.background(true);
    }
  }

  /** Uygulama içinde başka ekrana geçildi: yayın kapatılır (video çözücü ve tampon serbest kalır), dönünce yeniden bağlanır. */
  void park() {
    if (player == null) return;
    if (!stopped) resume = player.getPlayWhenReady();
    stopped = true;
    if (active != null && !parked) {
      parkPos = film ? Math.max(0, player.getCurrentPosition()) : 0;
      parked = true;
      ui.removeCallbacks(reconnect);
      ui.removeCallbacks(restoreQuality);
      player.pause();
      player.stop();
      player.clearMediaItems();
    } else player.pause();
    if (duck != null) duck.background(false);
    MediaKeys.detach(this);
  }

  @Override public void start() {
    MediaKeys.attach(this, this);
    if (player != null) {
      boolean was = stopped;
      stopped = false;
      videoOff(false);
      if (duck != null) duck.background(false);
      if (was && parked && active != null) {
        parked = false;
        boolean wantPlay = resume;
        start(active, usingHls);
        if (film && parkPos > 0) player.seekTo(parkPos);
        if (!wantPlay) player.pause();
      } else if (was && resume && !player.getPlayWhenReady()) player.play();
      MediaKeys.setPlaying(this, player.getPlayWhenReady());
    }
  }

  void videoOff(boolean off) {
    if (player == null) return;
    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, off).build());
  }

  /** Araç ekranı kapanırken (Exit) radyo çalıyorsa yayın arkada çalmaya devam eder. true: devredildi, destroy() çağrılmaz. */
  boolean survive() {
    if (!"radio".equals(mode) || player == null || plistener == null || playing == null || parked || !player.getPlayWhenReady()) return false;
    ui.removeCallbacksAndMessages(null);
    MediaKeys.detach(this);
    pv.setPlayer(null);
    player.removeListener(plistener);
    ExoPlayer p = player;
    FocusDuck d = duck;
    player = null;
    duck = null;
    AudioKeep.holdRadio(getApplicationContext(), p, d, playing);
    PlayKeep.end(getApplicationContext(), this);   // servisi artık AudioKeep açık tutuyor
    return true;
  }

  /** Uygulama yeniden açıldığında arkada çalan radyo varsa aynı kanalı açar. */
  void restoreKept() {
    if (player == null || !"radio".equals(mode)) return;
    Ch c = AudioKeep.takeRadio();
    if (c != null) play(c);
  }

  @Override public void destroy() {
    ui.removeCallbacksAndMessages(null);
    MediaKeys.detach(this);
    PlayKeep.end(getApplicationContext(), this);
    if (duck != null) { duck.release(); duck = null; }
    if (player != null) { player.release(); player = null; }
  }
}
