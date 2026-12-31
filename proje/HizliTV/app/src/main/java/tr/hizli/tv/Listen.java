package tr.hizli.tv;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;

/**
 * Araçta mikrofon düğmesine basınca telefonun mikrofonunu dinler (ekransız ses tanıma).
 * Söylenen komut Voice.handle ile işlenir.
 */
public class Listen {
  public interface Top { Screen get(); }

  static SpeechRecognizer sr;
  static boolean busy;
  static android.media.AudioManager audio;
  static final android.media.AudioManager.OnAudioFocusChangeListener focus = change -> {};

  static void stop() {
    busy = false;
    try { if (sr != null) { sr.cancel(); sr.destroy(); } } catch (Throwable ignored) {}
    sr = null;
    if (audio != null) audio.abandonAudioFocus(focus);   // yayın kaldığı yerden devam eder
    audio = null;
  }

  static void start(final Context c, final Host host, final Top top) {
    if (busy) { stop(); host.toast("Dinleme durdu"); return; }
    if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
      host.toast("Telefonda FarOs Player'ı açıp mikrofon iznini ver");
      return;
    }
    if (!SpeechRecognizer.isRecognitionAvailable(c)) {
      host.toast("Telefonda ses tanıma (Google) yok");
      return;
    }
    try {
      sr = SpeechRecognizer.createSpeechRecognizer(c);
      sr.setRecognitionListener(new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle p) { host.toast("🎙 Dinleniyor…"); }
        @Override public void onBeginningOfSpeech() {}
        @Override public void onRmsChanged(float v) {}
        @Override public void onBufferReceived(byte[] b) {}
        @Override public void onEndOfSpeech() {}
        @Override public void onPartialResults(Bundle p) {}
        @Override public void onEvent(int t, Bundle p) {}

        @Override public void onError(int e) {
          stop();
          if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            host.toast("Duyamadım, tekrar dene");
          else if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
            host.toast("Mikrofon izni yok");
          else host.toast("Ses tanıma hatası (" + e + ")");
        }

        @Override public void onResults(Bundle r) {
          ArrayList<String> l = r == null ? null : r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
          stop();
          if (l == null || l.isEmpty()) { host.toast("Duyamadım, tekrar dene"); return; }
          host.toast("“" + l.get(0) + "”");
          Voice.handle(l.get(0), host, top.get());
        }
      });
      Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
          .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
          .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
          .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
      busy = true;
      audio = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
      if (audio != null) audio.requestAudioFocus(focus, android.media.AudioManager.STREAM_MUSIC,
          android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
      sr.startListening(i);
    } catch (Throwable t) {
      stop();
      host.toast("Ses tanıma başlatılamadı");
    }
  }
}
