package tr.hizli.tv;

import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.view.KeyEvent;

/**
 * Direksiyon / kulaklık medya tuşları için etkin bir MediaSession tutar. Araç tuşları (sonraki, önceki, oynat-durdur)
 * Activity'ye değil bu oturuma gelebilir; gelen tuş o an açık olan ekranın onKey'ine iletilir.
 */
final class MediaKeys {
  private MediaKeys() {}

  static MediaSession session;
  static Screen target;

  static void attach(Context c, Screen s) {
    target = s;
    try {
      if (session == null) {
        session = new MediaSession(c.getApplicationContext(), "FarOs");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new MediaSession.Callback() {
          @Override public void onPlay() { send(known ? KeyEvent.KEYCODE_MEDIA_PLAY : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); }
          @Override public void onPause() { send(known ? KeyEvent.KEYCODE_MEDIA_PAUSE : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); }
          @Override public void onSkipToNext() { send(KeyEvent.KEYCODE_MEDIA_NEXT); }
          @Override public void onSkipToPrevious() { send(KeyEvent.KEYCODE_MEDIA_PREVIOUS); }
        });
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "FarOs Player").build());
      }
      known = false;   // durumu bildirmeyen ekranlar (web) için aç/kapat gönderilir
      publish(true);
      session.setActive(true);
    } catch (Throwable ignored) {}
  }

  static boolean known;

  /** Ekran gerçek oynatma durumunu bildirir; araç doğru tuşu gönderir. */
  static void setPlaying(Screen s, boolean playing) {
    if (target != s || session == null) return;
    known = true;
    try { publish(playing); } catch (Throwable ignored) {}
  }

  private static void publish(boolean playing) {
    session.setPlaybackState(new PlaybackState.Builder()
        .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
            | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
        .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, PlaybackState.PLAYBACK_POSITION_UNKNOWN,
            playing ? 1f : 0f, SystemClock.elapsedRealtime()).build());
  }

  static void detach(Screen s) {
    if (target != s) return;
    target = null;
    try { if (session != null) session.setActive(false); } catch (Throwable ignored) {}
  }

  static void send(int key) {
    Screen s = target;
    if (s != null) s.onKey(new KeyEvent(KeyEvent.ACTION_DOWN, key));
  }
}
