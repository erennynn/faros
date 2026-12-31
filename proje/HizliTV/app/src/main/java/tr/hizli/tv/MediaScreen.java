package tr.hizli.tv;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.AdapterView;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import android.content.SharedPreferences;
import android.provider.OpenableColumns;
import android.view.GestureDetector;
import android.view.MotionEvent;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Telefondaki müzik ve videoları çalar (MediaStore). Telefon ve Android Auto'da ortak. */
final class MediaScreen extends ContextWrapper implements Screen {
  static final class Item {
    Uri uri;
    String title, sub;
    long dur;
    boolean added;
  }

  final Host host;
  final Handler ui = new Handler(Looper.getMainLooper());
  FrameLayout root;
  LinearLayout left;
  ListView lv;
  GridView gv;
  CoverViz coverViz;
  PlayerView pv;
  View audioPanel;
  LinearLayout mainBox;
  FrameLayout stageBox;
  LinearLayout.LayoutParams rightLp;
  TextView apTitle, apSub, timeTv, status, tabA, tabV, shufBtn, repBtn;
  ImageView playBtn;
  SeekBar seek, vseek;
  TextView vtime;
  boolean vtouch;
  boolean video;                 // hangi sekme açık
  boolean playingVideo;          // çalan şey video mu
  boolean touching;
  final List<Item> audio = new ArrayList<>(), vids = new ArrayList<>();
  List<Item> shown = new ArrayList<>();
  List<Item> queue = new ArrayList<>();
  String query = "";
  int cur = -1;
  ExoPlayer player;
  Player.Listener listener;
  FocusDuck duck;
  BaseAdapter adapter;
  /** Telefondaki MediaActivity doldurur: dosya seçici / izin isteme. Araçta null. */
  Runnable picker, permReq;
  final List<Item> addedA = new ArrayList<>(), addedV = new ArrayList<>();
  boolean fs;
  View barBox, ctlBox, fullBtn;
  LinearLayout rightBox;
  TextView apState;
  FrameLayout vidCtl;
  ImageView vidPlay;
  final Runnable hideCtl = () -> vidCtl.setVisibility(View.GONE);
  boolean listLoaded[] = {false, false};

  MediaScreen(Context base, Host host) {
    super(base);
    this.host = host;
  }

  int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

  GradientDrawable round(int color, int r) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(r));
    return g;
  }

  TextView text(String s, int size, int color, boolean bold) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(size);
    t.setTextColor(color);
    if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD);
    return t;
  }

  /** Şarkı adına göre sabit bir renk (kapak ve panel için). */
  static int hue(String t) { return t == null ? 270 : Math.abs(t.hashCode()) % 360; }
  static int artColor(String t, float sat, float val) { return android.graphics.Color.HSVToColor(new float[]{hue(t), sat, val}); }

  GradientDrawable cover(String t) {
    GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
        new int[]{artColor(t, 0.55f, 0.95f), artColor(t == null ? null : t + "x", 0.75f, 0.55f)});
    g.setCornerRadius(dp(8));
    return g;
  }

  /** Müzik sekmesi: Spotify tarzı renkli şarkı kartı. */
  View card(Item it, int i, View v) {
    boolean vd = video;
    LinearLayout box = (LinearLayout) v;
    if (box == null) {
      box = new LinearLayout(this);
      box.setOrientation(LinearLayout.VERTICAL);
      box.setPadding(dp(4), dp(4), dp(4), dp(4));
      FrameLayout art = new FrameLayout(this);
      art.setClipToOutline(true);
      TextView letter = text("", 38, 0xFFFFFFFF, true);
      letter.setGravity(Gravity.CENTER);
      art.addView(letter, new FrameLayout.LayoutParams(-1, -1));
      ImageView thumb = new ImageView(this);
      thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
      art.addView(thumb, new FrameLayout.LayoutParams(-1, -1));
      TextView tag = text("MÜZİK", 9, 0xFF000000, true);
      tag.setLetterSpacing(0.12f);
      tag.setBackground(round(0xE6FFFFFF, 4));
      tag.setPadding(dp(6), dp(1), dp(6), dp(1));
      FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
      tp.leftMargin = dp(8); tp.topMargin = dp(8);
      art.addView(tag, tp);
      box.addView(art, new LinearLayout.LayoutParams(-1, dp(104)));
      TextView t = text("", 13, 0xFFFFFFFF, true);
      t.setSingleLine();
      t.setEllipsize(android.text.TextUtils.TruncateAt.END);
      t.setPadding(dp(2), dp(6), dp(2), 0);
      box.addView(t);
      TextView sub = text("", 11, 0xFFB3B3B3, false);
      sub.setSingleLine();
      sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
      sub.setPadding(dp(2), 0, dp(2), 0);
      box.addView(sub);
    }
    boolean on = queue == shown && playingVideo == video && i == cur;
    FrameLayout art = (FrameLayout) box.getChildAt(0);
    GradientDrawable g = cover(it.title);
    g.setCornerRadius(dp(12));
    art.setBackground(g);
    art.getLayoutParams().height = dp(vd ? 90 : 104);
    ((TextView) art.getChildAt(2)).setText(vd ? "VİDEO" : "MÜZİK");
    ImageView th = (ImageView) art.getChildAt(1);
    if (vd) { try { com.bumptech.glide.Glide.with(this).load(it.uri).centerCrop().into(th); } catch (Throwable ignored) {} }
    else { try { com.bumptech.glide.Glide.with(this).clear(th); } catch (Throwable ignored) {} th.setImageDrawable(null); }
    ((TextView) art.getChildAt(0)).setText(on ? "▶" : (it.title == null || it.title.isEmpty() ? "♪" : it.title.substring(0, 1).toUpperCase(new Locale("tr", "TR"))));
    TextView t = (TextView) box.getChildAt(1);
    t.setText(it.title);
    t.setTextColor(on ? 0xFF1ED760 : 0xFFFFFFFF);
    ((TextView) box.getChildAt(2)).setText(it.sub);
    return box;
  }

  /** Beyaz çizgisel simge düğmesi (vektör). */
  ImageView icon(int res, int sizeDp, View.OnClickListener c) {
    ImageView v = new ImageView(this);
    v.setImageResource(res);
    v.setScaleType(ImageView.ScaleType.FIT_CENTER);
    int pad = dp(Math.max(2, (46 - sizeDp) / 2));
    v.setPadding(pad, pad, pad, pad);
    v.setFocusable(true);
    v.setOnClickListener(c);
    return v;
  }

  /** Spotify tarzı: arka plansız simge düğmesi. */
  TextView flat(String s, int sizeSp, View.OnClickListener c) {
    TextView b = text(s, sizeSp, 0xFFFFFFFF, false);
    b.setGravity(Gravity.CENTER);
    b.setFocusable(true);
    b.setOnClickListener(c);
    return b;
  }

  TextView btn(String s, int sizeSp, View.OnClickListener c) {
    TextView b = text(s, sizeSp, 0xFFFFFFFF, true);
    b.setGravity(Gravity.CENTER);
    b.setBackground(round(0xFF2A2A2A, 21));
    b.setPadding(dp(12), 0, dp(12), 0);
    b.setFocusable(true);
    b.setOnClickListener(c);
    return b;
  }

  // ---- izin ----
  String perm(boolean v) {
    if (Build.VERSION.SDK_INT >= 33) return v ? Manifest.permission.READ_MEDIA_VIDEO : Manifest.permission.READ_MEDIA_AUDIO;
    return Manifest.permission.READ_EXTERNAL_STORAGE;
  }

  boolean granted(boolean v) { return checkSelfPermission(perm(v)) == PackageManager.PERMISSION_GRANTED; }

  @Override public View root() { return root; }

  @Override public void create() {
    Theme.load(this);
    host.keepScreenOn();
    root = new FrameLayout(this);
    root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF202020, 0xFF000000}));

    LinearLayout main = new LinearLayout(this);
    mainBox = main;
    main.setOrientation(LinearLayout.HORIZONTAL);
    main.setPadding(dp(14), dp(10), dp(14), dp(10));

    // sol: sekmeler + liste
    left = new LinearLayout(this);
    left.setOrientation(LinearLayout.VERTICAL);
    LinearLayout tabs = new LinearLayout(this);
    tabs.setGravity(Gravity.CENTER_VERTICAL);
    tabA = btn("🎵 Müzik", 15, v -> switchTab(false));
    tabV = btn("🎬 Video", 15, v -> switchTab(true));
    ImageView sb = icon(R.drawable.ic_w_search, 22, v -> host.prompt("Ara", query, t -> { query = t == null ? "" : t.trim(); applyFilter(); }));
    sb.setBackground(round(0xFF2A2A2A, 21));
    LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, dp(42), 1);
    tp.rightMargin = dp(6);
    tabs.addView(tabA, tp);
    tabs.addView(tabV, new LinearLayout.LayoutParams(0, dp(42), 1));
    LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(48), dp(42));
    sp.leftMargin = dp(6);
    tabs.addView(sb, sp);
    if (!host.customKeyboard()) {
      TextView ab = btn("＋", 18, v -> host.pick("Medya ekle", new String[]{"📁 Dosya seç (izin gerekmez)", "➕ Tümünü ekle (medya izni ister)"}, -1, i -> {
        if (i == 0) { if (picker != null) picker.run(); }
        else if (granted(video)) host.toast("Telefondaki tüm medya zaten ekli");
        else if (permReq != null) permReq.run();
      }));
      LinearLayout.LayoutParams ap2 = new LinearLayout.LayoutParams(dp(48), dp(42));
      ap2.leftMargin = dp(6);
      tabs.addView(ab, ap2);
    }
    left.addView(tabs, new LinearLayout.LayoutParams(-1, -2));

    status = text("", 13, 0xFFB3B3B3, false);
    status.setPadding(dp(4), dp(8), dp(4), dp(4));
    left.addView(status);

    lv = new ListView(this);
    lv.setDivider(null);
    lv.setSelector(round(0x22FFFFFF, 10));
    adapter = new BaseAdapter() {
      @Override public int getCount() { return shown.size(); }
      @Override public Object getItem(int i) { return shown.get(i); }
      @Override public long getItemId(int i) { return i; }
      @Override public int getViewTypeCount() { return 2; }
      @Override public int getItemViewType(int i) { return video ? 1 : 0; }
      @Override public View getView(int i, View v, ViewGroup p) {
        if (true) return card(shown.get(i), i, v);
        LinearLayout row;
        if (v instanceof LinearLayout) row = (LinearLayout) v;
        else {
          row = new LinearLayout(MediaScreen.this);
          row.setOrientation(LinearLayout.HORIZONTAL);
          row.setGravity(Gravity.CENTER_VERTICAL);
          row.setPadding(dp(8), dp(6), dp(8), dp(6));
          TextView art = text("", 18, 0xFFFFFFFF, true);
          art.setGravity(Gravity.CENTER);
          row.addView(art, new LinearLayout.LayoutParams(dp(46), dp(46)));
          LinearLayout col = new LinearLayout(MediaScreen.this);
          col.setOrientation(LinearLayout.VERTICAL);
          col.setPadding(dp(12), 0, 0, 0);
          TextView tt = text("", 15, 0xFFFFFFFF, true);
          tt.setSingleLine();
          tt.setEllipsize(android.text.TextUtils.TruncateAt.END);
          col.addView(tt);
          TextView ss = text("", 12, 0xFFB3B3B3, false);
          ss.setSingleLine();
          ss.setEllipsize(android.text.TextUtils.TruncateAt.END);
          col.addView(ss);
          row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        }
        Item it = shown.get(i);
        boolean on = queue == shown && playingVideo == video && i == cur;
        TextView art = (TextView) row.getChildAt(0);
        LinearLayout col = (LinearLayout) row.getChildAt(1);
        art.setBackground(cover(it.title));
        art.setText(on ? "▶" : (it.title == null || it.title.isEmpty() ? "♪" : it.title.substring(0, 1).toUpperCase(new Locale("tr", "TR"))));
        ((TextView) col.getChildAt(0)).setText(it.title);
        ((TextView) col.getChildAt(0)).setTextColor(on ? 0xFF1ED760 : 0xFFFFFFFF);
        ((TextView) col.getChildAt(1)).setText(it.sub);
        row.setBackground(on ? round(0x33FFFFFF, 10) : null);
        return row;
      }
    };
    gv = new GridView(this);
    gv.setNumColumns(GridView.AUTO_FIT);
    gv.setColumnWidth(dp(112));
    gv.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
    gv.setHorizontalSpacing(dp(8));
    gv.setVerticalSpacing(dp(8));
    gv.setSelector(round(0x22FFFFFF, 12));
    lv.setAdapter(adapter);
    gv.setAdapter(adapter);
    AdapterView.OnItemClickListener click = (p, v, i, id) -> playFrom(i);
    AdapterView.OnItemLongClickListener lng = (p, v, i, id) -> {
      if (i < shown.size() && shown.get(i).added) { removeAdded(shown.get(i)); host.toast("Listeden kaldırıldı"); return true; }
      return false;
    };
    lv.setOnItemClickListener(click);
    gv.setOnItemClickListener(click);
    lv.setOnItemLongClickListener(lng);
    gv.setOnItemLongClickListener(lng);
    FrameLayout listBox = new FrameLayout(this);
    listBox.addView(gv, new FrameLayout.LayoutParams(-1, -1));
    listBox.addView(lv, new FrameLayout.LayoutParams(-1, -1));
    left.addView(listBox, new LinearLayout.LayoutParams(-1, 0, 1));
    main.addView(left, new LinearLayout.LayoutParams(0, -1, 0.42f));

    // sağ: oynatıcı + kontroller
    LinearLayout right = new LinearLayout(this);
    right.setOrientation(LinearLayout.VERTICAL);
    FrameLayout stage = new FrameLayout(this);
    stageBox = stage;
    stage.setBackground(round(0xFF000000, 14));
    stage.setClipToOutline(true);
    pv = new PlayerView(this);
    pv.setUseController(false);
    pv.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
    stage.addView(pv, new FrameLayout.LayoutParams(-1, -1));
    final GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
      @Override public boolean onDown(MotionEvent e) { return true; }
      @Override public boolean onSingleTapConfirmed(MotionEvent e) {
        showVidCtl(vidCtl.getVisibility() != View.VISIBLE);
        return true;
      }
      @Override public boolean onDoubleTap(MotionEvent e) { setFs(!fs); return true; }
    });
    pv.setOnTouchListener((v, e) -> gd.onTouchEvent(e));

    LinearLayout ap = new LinearLayout(this);
    ap.setOrientation(LinearLayout.VERTICAL);
    ap.setGravity(Gravity.CENTER);
    ap.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
        new int[]{0xFF3A3A3A, 0xFF121212}));
    coverViz = new CoverViz(this);
    coverViz.src = () -> player != null && player.isPlaying() && !playingVideo;
    ap.addView(coverViz, new LinearLayout.LayoutParams(-1, 0, 1));
    apTitle = text("Bir şarkı seçin", 22, 0xFFFFFFFF, true);
    apTitle.setGravity(Gravity.CENTER);
    apTitle.setPadding(dp(16), dp(2), dp(16), 0);
    apTitle.setMaxLines(2);
    apTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
    ap.addView(apTitle);
    apSub = text("", 14, 0xFFB3B3B3, false);
    apSub.setGravity(Gravity.CENTER);
    ap.addView(apSub);
    apState = text("● ÇALIYOR", 12, 0xFF000000, true);
    apState.setLetterSpacing(0.12f);
    apState.setBackground(round(0xFF1ED760, 14));
    apState.setPadding(dp(14), dp(4), dp(14), dp(4));
    apState.setVisibility(View.GONE);
    LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(-2, -2);
    stp.topMargin = dp(6);
    ap.addView(apState, stp);
    WaveView wave = new WaveView(this);
    wave.src = () -> player != null && player.isPlaying() && !playingVideo;
    LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, dp(40));
    wlp.leftMargin = wlp.rightMargin = dp(24);
    wlp.topMargin = dp(6);
    wlp.bottomMargin = dp(8);
    ap.addView(wave, wlp);
    audioPanel = ap;
    stage.addView(ap, new FrameLayout.LayoutParams(-1, -1));

    // video: görüntünün üstünde yalnızca geri sar, oynat/durdur, ileri sar
    vidCtl = new FrameLayout(this);
    LinearLayout vidBtns = new LinearLayout(this);
    vidBtns.setGravity(Gravity.CENTER);
    ImageView rew = icon(R.drawable.ic_w_rew, 30, v -> skip(-10000));
    vidPlay = icon(R.drawable.ic_w_play, 30, v -> { toggle(); showVidCtl(true); });
    ImageView fwd = icon(R.drawable.ic_w_ffwd, 30, v -> skip(10000));
    ImageView fsb = icon(R.drawable.ic_w_full, 26, v -> { setFs(!fs); showVidCtl(true); });
    GradientDrawable vr = new GradientDrawable();
    vr.setShape(GradientDrawable.OVAL);
    vr.setColor(0x66000000);
    vr.setStroke(dp(2), 0xFFFFFFFF);
    vidPlay.setBackground(vr);
    for (ImageView b : new ImageView[]{rew, vidPlay, fwd, fsb}) {
      if (b != vidPlay) b.setBackground(round(0x66000000, 28));
      int size = dp(b == vidPlay ? 64 : 56);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
      lp.leftMargin = lp.rightMargin = dp(10);
      vidBtns.addView(b, lp);
    }
    // ilerleme çubuğu da görüntünün üstünde, tuşlarla birlikte çıkar ve kaybolur
    LinearLayout vrow = new LinearLayout(this);
    vrow.setGravity(Gravity.CENTER_VERTICAL);
    vrow.setBackground(round(0x66000000, 18));
    vrow.setPadding(dp(14), dp(4), dp(14), dp(4));
    vseek = new SeekBar(this);
    vseek.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
    vseek.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
    vseek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x66FFFFFF));
    vseek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      @Override public void onProgressChanged(SeekBar sb, int p, boolean user) { if (user && player != null) { vtime.setText(fmt(p) + " / " + fmt(sb.getMax())); } }
      @Override public void onStartTrackingTouch(SeekBar sb) { vtouch = true; ui.removeCallbacks(hideCtl); }
      @Override public void onStopTrackingTouch(SeekBar sb) { vtouch = false; if (player != null) player.seekTo(sb.getProgress()); showVidCtl(true); }
    });
    vrow.addView(vseek, new LinearLayout.LayoutParams(0, -2, 1));
    vtime = text("0:00 / 0:00", 12, 0xFFFFFFFF, false);
    vtime.setPadding(dp(10), 0, 0, 0);
    vrow.addView(vtime);
    // tuşlar görüntünün tam ortasında, ilerleme çubuğu altta
    FrameLayout.LayoutParams vrlp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
    vrlp.leftMargin = vrlp.rightMargin = dp(24);
    vrlp.bottomMargin = dp(14);
    vidCtl.addView(vrow, vrlp);
    FrameLayout.LayoutParams vblp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
    vblp.bottomMargin = dp(52);
    vidCtl.addView(vidBtns, vblp);
    vidCtl.setVisibility(View.GONE);
    FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(-1, -1);
    stage.addView(vidCtl, vlp);
    right.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));

    LinearLayout bar = new LinearLayout(this);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    seek = new SeekBar(this);
    seek.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
    seek.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
    seek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x44FFFFFF));
    seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) { if (fromUser && player != null) player.seekTo(p); }
      @Override public void onStartTrackingTouch(SeekBar s) { touching = true; }
      @Override public void onStopTrackingTouch(SeekBar s) { touching = false; }
    });
    bar.addView(seek, new LinearLayout.LayoutParams(0, -2, 1));
    timeTv = text("0:00 / 0:00", 12, 0xFFFFFFFF, false);
    timeTv.setPadding(dp(8), 0, 0, 0);
    bar.addView(timeTv);
    LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
    bp.topMargin = dp(8);
    right.addView(bar, bp);
    barBox = bar;

    LinearLayout ctl = new LinearLayout(this);
    ctl.setGravity(Gravity.CENTER);
    shufBtn = flat("⇄", 24, v -> { if (player != null) { player.setShuffleModeEnabled(!player.getShuffleModeEnabled()); modes(); } });
    View prev = icon(R.drawable.ic_w_prev, 26, v -> prev());
    playBtn = icon(R.drawable.ic_w_play, 30, v -> toggle());
    GradientDrawable ring = new GradientDrawable();
    ring.setShape(GradientDrawable.OVAL);
    ring.setColor(0x00000000);
    ring.setStroke(dp(2), 0xFFFFFFFF);
    playBtn.setBackground(ring);
    View next = icon(R.drawable.ic_w_next, 26, v -> next());
    repBtn = flat("↻", 26, v -> {
      if (player == null) return;
      int m = player.getRepeatMode();
      player.setRepeatMode(m == Player.REPEAT_MODE_OFF ? Player.REPEAT_MODE_ALL : m == Player.REPEAT_MODE_ALL ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
      modes();
    });
    TextView full = flat("⛶", 22, v -> setFs(!fs));
    for (View b : new View[]{shufBtn, prev, playBtn, next, repBtn, full}) {
      boolean big = b == playBtn;
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(big ? 60 : 52), dp(big ? 60 : 48));
      lp.leftMargin = lp.rightMargin = dp(big ? 14 : 4);
      ctl.addView(b, lp);
    }
    modes();
    LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
    cp.topMargin = dp(6);
    right.addView(ctl, cp);
    ctlBox = ctl;
    fullBtn = full;
    rightBox = right;
    placeControls(true);
    LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -1, 0.58f);
    rp.leftMargin = dp(12);
    rightLp = rp;
    main.addView(right, rp);

    root.addView(main, new FrameLayout.LayoutParams(-1, -1));
    host.setContent(root);

    initPlayer();
    tabs();
    load(false);
    ui.post(tick);
    ui.post(this::restoreKept);
  }

  void initPlayer() {
    player = new ExoPlayer.Builder(getApplicationContext()).build();
    player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false);
    duck = new FocusDuck(getApplicationContext(), player);   // geri vites / navigasyonda susmaz, sadece kısılır
    player.setHandleAudioBecomingNoisy(true);
    listener = new Player.Listener() {
      @Override public void onPlayWhenReadyChanged(boolean on, int reason) { MediaKeys.setPlaying(MediaScreen.this, on); if (duck != null) duck.want(on); }
      @Override public void onMediaItemTransition(MediaItem m, int reason) { sync(); }
      @Override public void onIsPlayingChanged(boolean p) {
        playBtn.setImageResource(p ? R.drawable.ic_w_pause : R.drawable.ic_w_play);
        apState.setText(p ? "● ÇALIYOR" : "● DURAKLATILDI");
        vidPlay.setImageResource(p ? R.drawable.ic_w_pause : R.drawable.ic_w_play);
        showVidCtl(true);
      }
      @Override public void onPlayerError(androidx.media3.common.PlaybackException e) { host.toast("Oynatılamadı: " + (e.getMessage() == null ? "" : e.getMessage())); }
    };
    player.addListener(listener);
    pv.setPlayer(player);
  }

  // ---- liste ----
  void tabs() {
    tabA.setBackground(round(!video ? 0xFFFFFFFF : 0xFF2A2A2A, 21));
    tabV.setBackground(round(video ? 0xFFFFFFFF : 0xFF2A2A2A, 21));
    tabA.setTextColor(!video ? 0xFF000000 : 0xFFFFFFFF);
    tabV.setTextColor(video ? 0xFF000000 : 0xFFFFFFFF);
    if (gv != null) { gv.setColumnWidth(dp(video ? 150 : 112)); gv.setVisibility(View.VISIBLE); lv.setVisibility(View.GONE); }
  }

  void switchTab(boolean v) {
    video = v;
    tabs();
    load(v);
  }

  void reload() {
    listLoaded[0] = listLoaded[1] = false;
    load(video);
  }

  void setFs(boolean on) {
    fs = on;
    ui.removeCallbacks(hideCtl);
    left.setVisibility(on ? View.GONE : View.VISIBLE);
    barBox.setVisibility(on ? View.GONE : View.VISIBLE);
    ctlBox.setVisibility(on ? View.GONE : View.VISIBLE);
    // tam ekranda kenar boşluğu ve yuvarlak köşe kalmasın: görüntü ekranı tamamen kaplasın
    int pl = on ? 0 : dp(14), pt = on ? 0 : dp(10);
    mainBox.setPadding(pl, pt, pl, pt);
    rightLp.leftMargin = on ? 0 : dp(12);
    rightLp.weight = on ? 1f : 0.58f;
    stageBox.setLayoutParams(stageBox.getLayoutParams());
    if (on) stageBox.setBackgroundColor(0xFF000000); else stageBox.setBackground(round(0xFF000000, 14));
    host.fullscreen(on);
  }

  // ---- izinsiz eklenen dosyalar (dosya seçici) ----
  SharedPreferences sp() { return getSharedPreferences("media", MODE_PRIVATE); }

  void loadAdded() {
    addedA.clear();
    addedV.clear();
    try {
      JSONArray a = new JSONArray(sp().getString("added", "[]"));
      for (int i = 0; i < a.length(); i++) {
        JSONObject o = a.getJSONObject(i);
        Item it = new Item();
        it.uri = Uri.parse(o.getString("u"));
        it.title = o.getString("t");
        it.sub = "Eklenen dosya";
        it.added = true;
        (o.optBoolean("v") ? addedV : addedA).add(it);
      }
    } catch (Exception ignored) {}
  }

  void saveAdded() {
    try {
      JSONArray a = new JSONArray();
      for (int k = 0; k < 2; k++)
        for (Item it : k == 0 ? addedA : addedV)
          a.put(new JSONObject().put("u", it.uri.toString()).put("t", it.title).put("v", k == 1));
      sp().edit().putString("added", a.toString()).apply();
    } catch (Exception ignored) {}
  }

  /** MediaActivity'den gelen seçici sonucu. */
  void addUris(Intent data) {
    if (data == null) return;
    List<Uri> us = new ArrayList<>();
    if (data.getClipData() != null) for (int i = 0; i < data.getClipData().getItemCount(); i++) us.add(data.getClipData().getItemAt(i).getUri());
    else if (data.getData() != null) us.add(data.getData());
    int n = 0;
    for (Uri u : us) {
      try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) {}
      String type = getContentResolver().getType(u);
      boolean v = type != null && type.startsWith("video/");
      List<Item> l = v ? addedV : addedA;
      boolean dup = false;
      for (Item x : l) if (x.uri.equals(u)) dup = true;
      if (dup) continue;
      String name = null;
      Cursor c = null;
      try {
        c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
        if (c != null && c.moveToFirst()) name = c.getString(0);
      } catch (Exception ignored) {} finally { if (c != null) c.close(); }
      if (name == null) name = "Dosya";
      int dot = name.lastIndexOf('.');
      Item it = new Item();
      it.uri = u;
      it.title = dot > 0 ? name.substring(0, dot) : name;
      it.sub = "Eklenen dosya";
      it.added = true;
      l.add(it);
      n++;
    }
    saveAdded();
    if (n > 0) host.toast(n + " dosya eklendi");
    applyFilter();
  }

  void removeAdded(Item it) {
    addedA.remove(it);
    addedV.remove(it);
    saveAdded();
    applyFilter();
  }

  void load(final boolean v) {
    loadAdded();
    status.setOnClickListener(null);
    if (!granted(v)) { applyFilter(); return; }
    final int k = v ? 1 : 0;
    if (listLoaded[k]) { applyFilter(); return; }
    status.setText("Yükleniyor…");
    new Thread(() -> {
      final List<Item> r = query(v);
      host.post(() -> {
        (v ? vids : audio).clear();
        (v ? vids : audio).addAll(r);
        listLoaded[k] = true;
        if (video == v) applyFilter();
      });
    }).start();
  }

  List<Item> query(boolean v) {
    List<Item> out = new ArrayList<>();
    Cursor c = null;
    try {
      if (v) {
        c = getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            new String[]{MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.DURATION},
            null, null, MediaStore.Video.Media.DATE_ADDED + " DESC");
      } else {
        c = getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            new String[]{MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION},
            MediaStore.Audio.Media.IS_MUSIC + " != 0", null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC");
      }
      while (c != null && c.moveToNext()) {
        Item it = new Item();
        long id = c.getLong(0);
        it.uri = ContentUris.withAppendedId(v ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
        it.title = c.getString(1) == null ? "(adsız)" : c.getString(1);
        if (v) { it.dur = c.getLong(2); it.sub = fmt(it.dur); }
        else {
          String ar = c.getString(2);
          it.dur = c.getLong(3);
          it.sub = (ar == null || ar.equals("<unknown>") ? "" : ar + " · ") + fmt(it.dur);
        }
        out.add(it);
      }
    } catch (Exception ignored) {
    } finally { if (c != null) c.close(); }
    return out;
  }

  void applyFilter() {
    List<Item> src = new ArrayList<>(video ? addedV : addedA);
    if (granted(video)) src.addAll(video ? vids : audio);
    String q = query.toLowerCase(new Locale("tr", "TR"));
    List<Item> f = new ArrayList<>();
    for (Item it : src) if (q.isEmpty() || it.title.toLowerCase(new Locale("tr", "TR")).contains(q) || (it.sub != null && it.sub.toLowerCase(new Locale("tr", "TR")).contains(q))) f.add(it);
    shown = f;
    adapter.notifyDataSetChanged();
    status.setText(f.isEmpty() ? (src.isEmpty() ? "Telefonda " + (video ? "video" : "müzik") + " bulunamadı" : "Sonuç yok")
        : f.size() + (video ? " video" : " şarkı") + (query.isEmpty() ? "" : " · \"" + query + "\""));
    if (!granted(video)) {
      status.setText((host.customKeyboard() ? "Tüm medya için telefondaki uygulamadan medya iznini verin — buraya dokunun. "
          : "＋ ile dosya seçin ya da Tümünü ekle deyin (buraya dokunmak da aynı işi yapar). ")
          + (f.isEmpty() ? "" : f.size() + " dosya"));
      status.setOnClickListener(x -> {
        if (permReq != null) { permReq.run(); return; }
        try {   // araç: telefonda izin penceresini açtır
          startActivity(new Intent(this, MediaActivity.class).putExtra("askperm", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
          host.toast("Telefonunuzdaki izin penceresine bakın");
        } catch (Exception e) { host.toast("Telefonda FarOs Player > Medya'yı açıp izin verin"); }
      });
    } else status.setOnClickListener(null);
    if (!query.isEmpty() || f.isEmpty()) return;
    if (!(video ? addedV : addedA).isEmpty()) status.append(" · eklenen dosyayı kaldırmak için uzun basın");
  }

  // ---- oynatma ----
  void playFrom(int index) {
    if (index < 0 || index >= shown.size()) return;
    List<MediaItem> items = new ArrayList<>();
    for (Item it : shown) items.add(new MediaItem.Builder().setUri(it.uri)
        .setMediaMetadata(new MediaMetadata.Builder().setTitle(it.title).build()).build());
    queue = shown;
    playingVideo = video;
    cur = index;
    player.setMediaItems(items, index, 0);
    player.prepare();
    player.play();
    sync();
  }

  /** Çalan öğeye göre başlık ve paneli günceller. */
  void sync() {
    if (player == null) return;
    cur = player.getCurrentMediaItemIndex();
    audioPanel.setVisibility(playingVideo ? View.GONE : View.VISIBLE);
    placeControls(true);   // videoda alt çubuk yok: kontroller görüntünün üstünde
    showVidCtl(true);
    apState.setVisibility(cur >= 0 && cur < queue.size() ? View.VISIBLE : View.GONE);
    if (cur >= 0 && cur < queue.size()) {
      Item it = queue.get(cur);
      apTitle.setText(it.title);
      if (coverViz != null) coverViz.setName(it.title);
      audioPanel.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{artColor(it.title, 0.6f, 0.5f), 0xFF121212}));
      apSub.setText(it.sub == null ? "" : it.sub);
    }
    adapter.notifyDataSetChanged();
  }

  /** Müzikte kontroller radyodaki gibi renkli panelin içinde, videoda görüntünün altında durur. */
  void placeControls(boolean inPanel) {
    LinearLayout want = inPanel ? (LinearLayout) audioPanel : rightBox;
    if (barBox.getParent() == want) return;
    ViewGroup.LayoutParams bp = barBox.getLayoutParams(), cp = ctlBox.getLayoutParams();
    ((ViewGroup) barBox.getParent()).removeView(barBox);
    ((ViewGroup) ctlBox.getParent()).removeView(ctlBox);
    want.addView(barBox, bp);
    want.addView(ctlBox, cp);
    barBox.setPadding(inPanel ? dp(16) : 0, 0, inPanel ? dp(16) : 0, 0);
    ctlBox.setPadding(0, 0, 0, inPanel ? dp(10) : 0);
    fullBtn.setVisibility(inPanel ? View.GONE : View.VISIBLE);
  }

  void showVidCtl(boolean show) {
    ui.removeCallbacks(hideCtl);
    vidCtl.setVisibility(show && playingVideo ? View.VISIBLE : View.GONE);
    if (show && playingVideo) ui.postDelayed(hideCtl, 3000);   // 3 saniye sonra kaybolur, dokununca tekrar çıkar
  }

  void skip(long ms) {
    if (player == null) return;
    long to = Math.max(0, player.getCurrentPosition() + ms), d = player.getDuration();
    player.seekTo(d > 0 ? Math.min(d, to) : to);
    showVidCtl(true);
  }

  void modes() {
    int off = 0x99FFFFFF, onC = 0xFF1ED760;
    shufBtn.setTextColor(player != null && player.getShuffleModeEnabled() ? onC : off);
    int m = player == null ? Player.REPEAT_MODE_OFF : player.getRepeatMode();
    repBtn.setText(m == Player.REPEAT_MODE_ONE ? "↻¹" : "↻");
    repBtn.setTextColor(m != Player.REPEAT_MODE_OFF ? onC : off);
  }

  void toggle() {
    if (player == null) return;
    if (player.getMediaItemCount() == 0) { if (!shown.isEmpty()) playFrom(0); return; }
    if (player.getPlayWhenReady()) player.pause(); else player.play();
  }

  void next() { if (player != null && player.hasNextMediaItem()) player.seekToNextMediaItem(); }

  void prev() {
    if (player == null) return;
    if (player.getCurrentPosition() > 4000 || !player.hasPreviousMediaItem()) player.seekTo(0);
    else player.seekToPreviousMediaItem();
  }

  static String fmt(long ms) {
    if (ms < 0) ms = 0;
    long s = ms / 1000;
    return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
        : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
  }

  final Runnable tick = new Runnable() {
    @Override public void run() {
      if (player != null && !touching) {
        long d = player.getDuration(), p = player.getCurrentPosition();
        if (d > 0) {
          seek.setMax((int) d);
          seek.setProgress((int) p);
          timeTv.setText(fmt(p) + " / " + fmt(d));
          if (!vtouch) {
            vseek.setMax((int) d);
            vseek.setProgress((int) p);
            vtime.setText(fmt(p) + " / " + fmt(d));
          }
        }
      }
      ui.postDelayed(this, 500);
    }
  };

  @Override public boolean onBack() {
    if (fs) { setFs(false); return true; }
    return false;
  }

  @Override public boolean onKey(KeyEvent e) {
    if (e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() != 0) return false;
    switch (e.getKeyCode()) {
      case KeyEvent.KEYCODE_MEDIA_NEXT: case KeyEvent.KEYCODE_CHANNEL_UP: next(); return true;
      case KeyEvent.KEYCODE_MEDIA_PREVIOUS: case KeyEvent.KEYCODE_CHANNEL_DOWN: prev(); return true;
      case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: toggle(); return true;
      case KeyEvent.KEYCODE_MEDIA_PLAY: if (player != null && !player.getPlayWhenReady()) toggle(); return true;
      case KeyEvent.KEYCODE_MEDIA_PAUSE: if (player != null) player.pause(); return true;
      default: return false;
    }
  }

  /** Sesli komut: Medya içindeki sekmeler, arama, oynatma tuşları ve parça adı. true = anlaşıldı. */
  boolean voice(String c, String raw) {
    if (c.isEmpty()) return false;
    if (c.equals("muzik") || c.equals("muzikler") || c.equals("sarkilar") || c.equals("sarki")) { switchTab(false); return true; }
    if (c.equals("video") || c.equals("videolar")) { switchTab(true); return true; }
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:ara |arama )(.+)$|^(.+) ara$").matcher(c);
    if (m.matches()) { query = m.group(1) != null ? m.group(1) : m.group(2); applyFilter(); return true; }
    if (c.equals("aramayi temizle") || c.equals("aramayi kapat")) { query = ""; applyFilter(); return true; }
    if (c.equals("durdur") || c.equals("duraklat") || c.equals("dur") || c.equals("pause")) { if (player != null) player.pause(); return true; }
    if (c.equals("oynat") || c.equals("devam") || c.equals("devam et") || c.equals("cal") || c.equals("baslat")) {
      if (player != null && player.getMediaItemCount() > 0) player.play(); else toggle();
      return true;
    }
    if (c.equals("sonraki") || c.equals("sonraki sarki") || c.equals("sonraki video") || c.equals("siradaki") || c.equals("ileri")) { next(); return true; }
    if (c.equals("onceki") || c.equals("onceki sarki") || c.equals("onceki video")) { prev(); return true; }
    if (c.equals("ileri sar") || c.equals("10 saniye ileri")) { skip(10000); return true; }
    if (c.equals("geri sar") || c.equals("10 saniye geri")) { skip(-10000); return true; }
    if (c.equals("tam ekran") || c.equals("buyut")) { setFs(true); return true; }
    if (c.equals("tam ekrandan cik") || c.equals("kucult") || c.equals("normal ekran")) { setFs(false); return true; }
    if (c.equals("karistir") || c.equals("karisik cal")) { if (player != null) { player.setShuffleModeEnabled(!player.getShuffleModeEnabled()); modes(); } return true; }
    if (c.equals("tekrar") || c.equals("tekrarla")) { if (repBtn != null) repBtn.performClick(); return true; }
    // Parça / video adı: "Tarkan cal", "tatlı dil"
    String q = Voice.nums(c.replaceAll("\\b(cal|oynat|ac|izle)\\b", " ").replaceAll("\\s+", " ").trim());
    if (q.length() >= 2) {
      int bestI = -1, bestS = Integer.MAX_VALUE;
      for (int i = 0; i < shown.size(); i++) {
        String t = Voice.nums(Voice.norm(shown.get(i).title));
        int sc = t.equals(q) ? 0 : t.startsWith(q) ? 1000 + t.length() : t.contains(q) ? 2000 + t.length() : -1;
        if (sc >= 0 && sc < bestS) { bestS = sc; bestI = i; }
      }
      if (bestI >= 0) { playFrom(bestI); host.toast(shown.get(bestI).title); return true; }
    }
    host.toast("Bulunamadı: " + raw);
    return false;
  }

  @Override public void start() {
    if (Voice.pendingMedia != null && System.currentTimeMillis() - Voice.pendingMediaAt < 60000) {
      boolean v = Voice.pendingMedia.equals("video");
      Voice.pendingMedia = null;
      if (v != video) switchTab(v);
    }
    MediaKeys.attach(this, this);
    if (player != null) {
      videoOff(false);
      if (duck != null) duck.background(false);
      MediaKeys.setPlaying(this, player.getPlayWhenReady());
    }
  }

  void videoOff(boolean off) {
    if (player == null) return;
    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, off).build());
  }

  /** Başka bir yayın (TV, radyo, YouTube) açıldı: arkada kalan müzik duraklar, ses üst üste binmez. */
  void pauseMusic() {
    if (player != null && !playingVideo && player.getPlayWhenReady()) player.pause();
  }

  /** Uygulama içinde başka ekrana geçildi: video durur, müzik arka planda kısık çalmaya devam eder. */
  void park() {
    MediaKeys.detach(this);
    if (player == null) return;
    if (playingVideo) { player.pause(); if (duck != null) duck.background(false); }
    else if (duck != null) duck.background(true);
  }

  @Override public void stop() {
    MediaKeys.detach(this);
    // Uygulama arkaya geçti (geri vites kamerası vb.): müzik de video sesi de çalmaya devam eder, görüntü kapanır, ses biraz kısılır
    if (player != null) { videoOff(true); if (duck != null) duck.background(true); }
  }

  /** Araç ekranı kapanırken (Exit) müzik çalıyorsa oynatıcı arkada çalmaya devam eder. true: devredildi, destroy() çağrılmaz. */
  boolean survive() {
    if (player == null || listener == null || playingVideo || player.getMediaItemCount() == 0 || !player.getPlayWhenReady()) return false;
    ui.removeCallbacksAndMessages(null);
    MediaKeys.detach(this);
    pv.setPlayer(null);
    player.removeListener(listener);
    ExoPlayer p = player;
    FocusDuck d = duck;
    player = null;
    duck = null;
    AudioKeep.holdMedia(getApplicationContext(), p, d, new ArrayList<>(queue));
    return true;
  }

  /** Uygulama yeniden açıldığında arkada çalan müzik varsa kaldığı yerden devam eder. */
  void restoreKept() {
    if (player == null) return;
    AudioKeep.Snap s = AudioKeep.takeMedia();
    if (s == null) return;
    if (s.queue != null) queue = s.queue;
    playingVideo = false;
    cur = s.index;
    player.setMediaItems(s.items, s.index, s.pos);
    player.setShuffleModeEnabled(s.shuffle);
    player.setRepeatMode(s.repeat);
    player.prepare();
    if (s.playing) player.play();
    sync();
    modes();
  }

  @Override public void destroy() {
    ui.removeCallbacksAndMessages(null);
    if (fs) host.fullscreen(false);
    MediaKeys.detach(this);
    if (duck != null) { duck.release(); duck = null; }
    if (player != null) { pv.setPlayer(null); player.release(); player = null; }
  }
}
