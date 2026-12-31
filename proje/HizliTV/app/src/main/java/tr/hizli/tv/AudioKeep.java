package tr.hizli.tv;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Android Auto'dan "Exit" ile çıkılınca müzik (Medya) ve radyo susmasın diye oynatıcıyı ekransız tutar.
 *  - Ekran kapanırken çalan oynatıcı buraya devredilir; "Oynatma" ön plan servisi (PlayKeep) açık kalır.
 *  - Direksiyon / araç medya tuşları (oynat-duraklat, sonraki, önceki) burada çalışmaya devam eder.
 *  - Radyo koparsa kendini yeniden bağlar. 10 dakikadan uzun duraklatılırsa her şey kapanır.
 *  - Uygulama yeniden açılıp Medya ya da Radyo ekranı kurulunca kaldığı yerden devam edilir (take*).
 * Kullanıcı bir uygulamayı kendisi kapatırsa (✕, Hepsini kapat) buraya hiçbir şey devredilmez; müzik durur.
 */
final class AudioKeep {
  private AudioKeep() {}

  private static final int NONE = 0, MEDIA = 1, RADIO = 2, WEB = 3;
  private static final long IDLE_MS = 10 * 60 * 1000L;

  static final Object OWNER = new Object();

  private static int kind = NONE;
  private static Context app;
  private static ExoPlayer player;
  private static FocusDuck duck;
  private static List<MediaScreen.Item> queue;
  private static TvScreen.Ch radio;
  private static YouTubeScreen web;
  private static long pausedSince;
  private static int retries;
  private static final Handler h = new Handler(Looper.getMainLooper());

  /** Medya tuşları: ekran yokken de oynat-duraklat / sonraki / önceki çalışır. */
  private static final Screen HEAD = new Screen() {
    @Override public void create() {}
    @Override public android.view.View root() { return null; }
    @Override public void start() {}
    @Override public void stop() {}
    @Override public void destroy() {}
    @Override public boolean onBack() { return false; }
    @Override public boolean onKey(KeyEvent e) {
      if (kind == WEB) return web != null && web.onKey(e);
      ExoPlayer p = player;
      if (p == null || e.getAction() != KeyEvent.ACTION_DOWN) return p != null;
      switch (e.getKeyCode()) {
        case KeyEvent.KEYCODE_MEDIA_PLAY: p.play(); return true;
        case KeyEvent.KEYCODE_MEDIA_PAUSE: p.pause(); return true;
        case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: if (p.getPlayWhenReady()) p.pause(); else p.play(); return true;
        case KeyEvent.KEYCODE_MEDIA_NEXT: if (kind == MEDIA && p.hasNextMediaItem()) p.seekToNextMediaItem(); return true;
        case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
          if (kind == MEDIA) {
            if (p.getCurrentPosition() > 4000 || !p.hasPreviousMediaItem()) p.seekTo(0); else p.seekToPreviousMediaItem();
          }
          return true;
        default: return false;
      }
    }
  };

  private static final Runnable idle = AudioKeep::release;

  /** Exit sonrası ses kısık kalmasın: odak kaybıyla kısılmışsa 6 saniyede bir geri alınır. */
  private static final Runnable fix = new Runnable() {
    @Override public void run() {
      if (kind == NONE || kind == WEB) return;
      if (duck != null && player != null && player.getPlayWhenReady()) duck.reclaim();
      h.postDelayed(this, 6000);
    }
  };

  private static final String PLAYING_JS = "(function(){var v=document.querySelector('video');window.__kp=!!(v&&!v.paused);return window.__kp;})()";

  /** YouTube Music: çalmıyorsa 10 dakika sonra kapanır. */
  private static final Runnable webPoll = new Runnable() {
    @Override public void run() {
      if (kind != WEB || web == null || web.web == null) return;
      web.web.evaluateJavascript(PLAYING_JS, v -> {
        if (kind != WEB) return;
        if ("true".equals(v)) pausedSince = 0;
        else if (pausedSince == 0) pausedSince = android.os.SystemClock.uptimeMillis();
        else if (android.os.SystemClock.uptimeMillis() - pausedSince > IDLE_MS) h.post(AudioKeep::release);
      });
      h.postDelayed(this, 15000);
    }
  };

  /** Sayfa ekrandan ayrılınca tarayıcı sesi duraklatmış olabilir: çalıyorduysa birkaç saniye içinde yeniden başlatılır. */
  private static final Runnable webResume = new Runnable() {
    @Override public void run() {
      if (kind != WEB || web == null || web.web == null) return;
      web.web.evaluateJavascript("(function(){var v=document.querySelector('video');if(window.__kp&&v&&v.paused)v.play();})()", null);
    }
  };
  private static final Runnable retry = new Runnable() {
    @Override public void run() { if (player != null && kind == RADIO) player.prepare(); }
  };

  private static final Player.Listener LISTENER = new Player.Listener() {
    @Override public void onPlayWhenReadyChanged(boolean on, int reason) {
      MediaKeys.setPlaying(HEAD, on);
      if (duck != null) duck.want(on);
      h.removeCallbacks(idle);
      if (!on) h.postDelayed(idle, IDLE_MS);
    }
    @Override public void onPlaybackStateChanged(int state) {
      if (state == Player.STATE_READY) retries = 0;
      if (state == Player.STATE_ENDED && kind == RADIO && player != null) player.seekToDefaultPosition();
    }
    @Override public void onPlayerError(PlaybackException e) {
      if (kind == RADIO && retries++ < 8) { h.removeCallbacks(retry); h.postDelayed(retry, 3000); }
    }
  };

  /** Medya ekranı kapanırken çalan müziği arkada tutar. Ekran, kendi dinleyicisini önceden çıkarmış olmalı. */
  static void holdMedia(Context c, ExoPlayer p, FocusDuck d, List<MediaScreen.Item> q) {
    begin(c, p, d, MEDIA);
    queue = q;
  }

  /** Radyo ekranı kapanırken çalan yayını arkada tutar. */
  static void holdRadio(Context c, ExoPlayer p, FocusDuck d, TvScreen.Ch ch) {
    begin(c, p, d, RADIO);
    radio = ch;
  }

  private static void begin(Context c, ExoPlayer p, FocusDuck d, int k) {
    release();   // eski bir devredilmiş oynatıcı varsa kapanır
    app = c.getApplicationContext();
    player = p;
    duck = d;
    kind = k;
    retries = 0;
    if (p != null) {
      p.addListener(LISTENER);
      h.postDelayed(fix, 1500);
    }
    if (d != null) d.background(false);
    PlayKeep.begin(app, OWNER);
    MediaKeys.attach(app, HEAD);
    MediaKeys.setPlaying(HEAD, p == null || p.getPlayWhenReady());
  }

  /** YouTube Music ekranı kapanırken sayfayı (WebView) ekransız tutar. Çalmıyorsa hemen kapatır. */
  static void holdWeb(Context c, final YouTubeScreen y) {
    begin(c, null, null, WEB);
    web = y;
    pausedSince = 0;
    y.web.evaluateJavascript(PLAYING_JS, v -> { if (kind == WEB && web == y && !"true".equals(v)) h.post(AudioKeep::release); });
    h.postDelayed(webResume, 1500);
    h.postDelayed(webResume, 4000);
    h.postDelayed(webPoll, 15000);
  }

  /** YouTube Music ekranı kuruldu: arkada tutulan sayfanın adresini alır ve eski sayfayı kapatır (yoksa null). */
  static String takeWeb() {
    if (kind != WEB || web == null || web.web == null) { release(); return null; }
    String u = web.web.getUrl();
    release();
    return u != null && u.startsWith("https://") ? u : null;
  }

  /** Müzik ekranı kuruldu: arkada kalan müziğin durumunu alır ve eski oynatıcıyı kapatır (yoksa null). */
  static Snap takeMedia() {
    if (kind != MEDIA || player == null) { release(); return null; }
    Snap s = new Snap();
    for (int i = 0; i < player.getMediaItemCount(); i++) s.items.add(player.getMediaItemAt(i));
    s.index = Math.max(0, player.getCurrentMediaItemIndex());
    s.pos = Math.max(0, player.getCurrentPosition());
    s.playing = player.getPlayWhenReady();
    s.shuffle = player.getShuffleModeEnabled();
    s.repeat = player.getRepeatMode();
    s.queue = queue;
    release();
    return s.items.isEmpty() ? null : s;
  }

  /** Radyo ekranı kuruldu: arkada çalan kanalı alır ve eski oynatıcıyı kapatır (yoksa null). */
  static TvScreen.Ch takeRadio() {
    if (kind != RADIO) { release(); return null; }
    TvScreen.Ch c = radio;
    release();
    return c;
  }

  /** Arkada tutulan oynatıcıyı tamamen kapatır. Başka bir şey (TV, YouTube) açılınca da çağrılır. */
  static void release() {
    h.removeCallbacksAndMessages(null);
    if (player != null) {
      try { player.removeListener(LISTENER); player.release(); } catch (Throwable ignored) {}
      player = null;
    }
    if (duck != null) { duck.release(); duck = null; }
    if (web != null) { web.destroyHeld(); web = null; }
    if (kind != NONE) {
      MediaKeys.detach(HEAD);
      if (app != null) PlayKeep.end(app, OWNER);
    }
    kind = NONE;
    queue = null;
    radio = null;
  }

  static final class Snap {
    final List<MediaItem> items = new ArrayList<>();
    int index, repeat;
    long pos;
    boolean playing, shuffle;
    List<MediaScreen.Item> queue;
  }
}
