package tr.hizli.tv;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Telefondaki yansıtma ekranı: izin buradan istenir. */
public class MirrorActivity extends Activity {
  Button button;
  final Runnable refresh = () -> button.setText(ScreenShare.running() ? "Durdur" : "Başlat");

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setGravity(Gravity.CENTER);
    box.setBackgroundColor(0xFF121212);
    TextView t = new TextView(this);
    t.setText("Ekran Yansıt\n\nBaşlat'a dokun, \"Tüm ekran\" seçeneğine izin ver,\nsonra araçta Ekran Yansıt'ı aç.");
    t.setTextColor(0xFFFFFFFF);
    t.setTextSize(17);
    t.setGravity(Gravity.CENTER);
    box.addView(t);
    button = new Button(this);
    button.setTextSize(20);
    button.setOnClickListener(v -> {
      if (ScreenShare.running()) ScreenShare.end(this);
      else startActivityForResult(((MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE)).createScreenCaptureIntent(), 1);
    });
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
    lp.topMargin = (int) (24 * getResources().getDisplayMetrics().density);
    box.addView(button, lp);
    setContentView(box);
    ScreenShare.watchers.add(refresh);
    refresh.run();
  }

  @Override protected void onActivityResult(int request, int result, Intent data) {
    if (request == 1 && result == RESULT_OK && data != null) ScreenShare.begin(this, result, data);
  }

  @Override protected void onDestroy() {
    ScreenShare.watchers.remove(refresh);
    super.onDestroy();
  }
}
