package tr.hizli.tv;

import android.content.Context;
import android.os.SystemClock;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.webkit.WebView;

/**
 * Araçta sistem klavyesi yok. Sayfadaki bir yazı kutusu (iframe içindekiler dahil) klavye isteyince burası
 * haber alır ve uygulamanın kendi klavyesi açılır. Sayfa betiği zaten açtıysa ikinci kez açılmaz.
 */
final class KbWebView extends WebView {
  interface Ime { void on(InputConnection ic, int inputType); }

  Ime ime;
  long jsAt;

  KbWebView(Context c) { super(c); }

  @Override public InputConnection onCreateInputConnection(final EditorInfo o) {
    final InputConnection ic = super.onCreateInputConnection(o);
    if (ic != null && ime != null) {
      final int type = o == null ? 0 : o.inputType;
      postDelayed(new Runnable() {
        @Override public void run() {
          if (ime != null && SystemClock.uptimeMillis() - jsAt > 1500) ime.on(ic, type);
        }
      }, 400);
    }
    return ic;
  }
}
