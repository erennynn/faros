package tr.hizli.tv;

import android.app.Activity;
import android.os.Bundle;

/** YouTube / YouTube Music (telefon ve Android TV). Arayüz YouTubeScreen içinde, Android Auto ile ortak. */
public class YouTubeActivity extends Activity {
  YouTubeScreen yt;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    yt = new YouTubeScreen(this, new ActivityHost(this),
        "music".equals(getIntent().getStringExtra("screen")) || getIntent().getBooleanExtra("music", false));
    yt.startUrl = getIntent().getStringExtra("url");
    yt.create();
  }

  /** Telefonun ses tanıma ekranını açar, söylenen metni YouTube'da arar. */
  void voiceSearch() {
    try {
      android.content.Intent i = new android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
          .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
          .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
          .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, yt.music ? "Şarkı / sanatçı söyleyin" : "Ne aramak istiyorsunuz?");
      startActivityForResult(i, 88);
    } catch (Exception e) {
      android.widget.Toast.makeText(this, "Bu telefonda sesle arama bulunamadı", android.widget.Toast.LENGTH_LONG).show();
    }
  }

  @Override protected void onActivityResult(int req, int res, android.content.Intent data) {
    super.onActivityResult(req, res, data);
    if (req != 88 || res != RESULT_OK || data == null) return;
    java.util.ArrayList<String> r = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
    if (r != null && !r.isEmpty()) Voice.handle(r.get(0), new ActivityHost(this), yt);
  }

  @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) { return yt.onKey(e) || super.dispatchKeyEvent(e); }
  @Override public void onBackPressed() { if (!yt.onBack()) super.onBackPressed(); }
  @Override protected void onPause() { super.onPause(); yt.stop(); }
  @Override protected void onResume() { super.onResume(); yt.start(); }
  @Override protected void onDestroy() { yt.destroy(); super.onDestroy(); }
}
