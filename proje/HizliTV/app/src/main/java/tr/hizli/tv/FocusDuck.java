package tr.hizli.tv;

import android.content.Context;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.Player;

/**
 * Ses odağı kaybında (geri vites kamerası, navigasyon sesi, bildirim) yayın SUSMAZ, sadece sesi kısılır.
 * Telefon görüşmesinde ise duraklatılır, görüşme bitince devam eder.
 * Uygulama arka plana geçince de (arka planda çalmaya devam ederken) ses biraz kısılır.
 * Oynatıcıda setAudioAttributes(..., false) kullanılmalı: odağı bu sınıf yönetir.
 */
final class FocusDuck implements AudioManager.OnAudioFocusChangeListener {
  static final float BG = 0.45f, DUCK = 0.3f;

  private final AudioManager am;
  private final Player p;
  private final Handler h = new Handler(Looper.getMainLooper());
  private AudioFocusRequest req;
  private boolean wanted, bg, ducked, pausedByCall;
  private int tries;

  FocusDuck(Context c, Player p) {
    this.am = (AudioManager) c.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
    this.p = p;
  }

  /** Oynatıcı çalmaya başlayınca true, duraklatılınca false (görüşme nedeniyle duraklatma hariç). */
  void want(boolean on) {
    if (am == null) return;
    if (on) {
      wanted = true;
      pausedByCall = false;
      tries = 0;
      if (request() != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { ducked = true; scheduleRegain(); }
      else ducked = false;
      apply();
    } else {
      if (pausedByCall) return;
      wanted = false;
      h.removeCallbacks(regain);
      abandon();
    }
  }

  void background(boolean on) { bg = on; apply(); }

  /** Ses kısık kalmışsa (örn. Android Auto kapanırken odağı alıp bıraktı, GAIN gelmedi) odağı geri alır, ses normale döner. */
  void reclaim() {
    if (!ducked || !wanted || am == null || inCall()) return;
    h.removeCallbacks(regain);
    tries = 0;
    if (request() == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) gained();
    else { ducked = false; apply(); }
  }

  void release() {
    wanted = false;
    h.removeCallbacksAndMessages(null);
    abandon();
  }

  private void apply() {
    try { p.setVolume(ducked ? DUCK : bg ? BG : 1f); } catch (Throwable ignored) {}
  }

  private boolean inCall() {
    int m = am.getMode();
    return m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION || m == AudioManager.MODE_RINGTONE;
  }

  private int request() {
    try {
      if (Build.VERSION.SDK_INT >= 26) {
        if (req == null) req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build())
            .setOnAudioFocusChangeListener(this, h)
            .setWillPauseWhenDucked(false).build();
        return am.requestAudioFocus(req);
      }
      return am.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
    } catch (Throwable e) { return AudioManager.AUDIOFOCUS_REQUEST_FAILED; }
  }

  private void abandon() {
    try {
      if (Build.VERSION.SDK_INT >= 26) { if (req != null) am.abandonAudioFocusRequest(req); }
      else am.abandonAudioFocus(this);
    } catch (Throwable ignored) {}
  }

  private final Runnable regain = () -> {
    if (!wanted) return;
    if (request() == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) gained();
    else scheduleRegain();
  };

  private void scheduleRegain() {
    h.removeCallbacks(regain);
    if (tries++ < 3) h.postDelayed(regain, 4000);
    else { ducked = false; apply(); }   // odak geri alınamadı: ses normale döner, yayın susmaz
  }

  private void gained() {
    tries = 0;
    ducked = false;
    if (pausedByCall) { pausedByCall = false; try { p.play(); } catch (Throwable ignored) {} }
    apply();
  }

  @Override public void onAudioFocusChange(int change) {
    if (change == AudioManager.AUDIOFOCUS_GAIN) { gained(); return; }
    if (change != AudioManager.AUDIOFOCUS_LOSS && change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
        && change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) return;
    if (inCall()) {
      if (p.getPlayWhenReady()) { pausedByCall = true; p.pause(); }
    } else {
      ducked = true;
      apply();
    }
    if (change == AudioManager.AUDIOFOCUS_LOSS) { tries = 0; scheduleRegain(); }
  }
}
