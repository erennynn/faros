package tr.hizli.tv;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Surface;
import android.widget.Toast;

/** Telefon ekranını araçtaki yüzeye yansıtan ön plan servisi. */
public class ScreenShare extends Service {
  static final String STOP = "tr.hizli.tv.MIRROR_STOP";

  private static MediaProjection projection;
  private static VirtualDisplay display;
  private static Surface surface;
  private static int w, h, dpi;
  /** Telefon ve araç ekranları durumu buradan izler. */
  static final java.util.Set<Runnable> watchers = new java.util.HashSet<>();

  static boolean running() { return projection != null; }

  static void begin(Context c, int code, Intent data) {
    Intent i = new Intent(c, ScreenShare.class).putExtra("code", code).putExtra("data", data);
    if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
  }

  static void end(Context c) { c.stopService(new Intent(c, ScreenShare.class)); }

  static void setSurface(Surface s, int width, int height, int density) {
    surface = s; w = width; h = height; dpi = density;
    attach();
  }

  private static void attach() {
    if (projection == null) return;
    boolean ready = surface != null && surface.isValid() && w > 0 && h > 0;
    if (display == null) {
      // Android 14: her izin için sanal ekran yalnızca bir kez oluşturulabilir
      if (ready) display = projection.createVirtualDisplay("faros", w, h, dpi,
          DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null);
    } else {
      if (ready) display.resize(w, h, dpi);
      display.setSurface(ready ? surface : null);
    }
  }

  private static void changed() { for (Runnable r : new java.util.ArrayList<>(watchers)) r.run(); }

  @Override public IBinder onBind(Intent i) { return null; }

  @Override public int onStartCommand(Intent i, int flags, int startId) {
    if (i == null || STOP.equals(i.getAction())) { stopSelf(); return START_NOT_STICKY; }
    try {
      NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
      Notification.Builder b;
      if (Build.VERSION.SDK_INT >= 26) {
        nm.createNotificationChannel(new NotificationChannel("mirror", "Ekran yansıtma", NotificationManager.IMPORTANCE_LOW));
        b = new Notification.Builder(this, "mirror");
      } else b = new Notification.Builder(this);
      PendingIntent stop = PendingIntent.getService(this, 0, new Intent(this, ScreenShare.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
      b.setSmallIcon(R.drawable.ic_mirror).setContentTitle("Ekran yansıtılıyor").setOngoing(true);
      b.setContentText("Durdurmak için dokun").setContentIntent(stop);
      Notification n = b.build();
      if (Build.VERSION.SDK_INT >= 29) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
      else startForeground(7, n);

      release();
      MediaProjectionManager mgr = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
      projection = mgr.getMediaProjection(i.getIntExtra("code", Activity.RESULT_CANCELED), (Intent) i.getParcelableExtra("data"));
      projection.registerCallback(new MediaProjection.Callback() {
        @Override public void onStop() { stopSelf(); }
      }, new Handler(Looper.getMainLooper()));
      attach();
      changed();
    } catch (Exception e) {
      Toast.makeText(this, "Yansıtma başlatılamadı: " + e.getMessage(), Toast.LENGTH_LONG).show();
      stopSelf();
    }
    return START_NOT_STICKY;
  }

  private static void release() {
    if (display != null) { display.release(); display = null; }
    MediaProjection p = projection;
    projection = null;
    if (p != null) p.stop();
  }

  @Override public void onDestroy() {
    release();
    changed();
    super.onDestroy();
  }
}
