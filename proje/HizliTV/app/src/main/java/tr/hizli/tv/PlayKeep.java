package tr.hizli.tv;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import java.util.HashSet;

/**
 * Yayın çalarken uygulamayı "ön plan servisi" yapar. Araçta navigasyon gibi başka uygulama öne geçince
 * Android, arkadaki uygulamayı bellek için sessizce kapatabiliyordu; bu servis onu engeller.
 */
public class PlayKeep extends Service {
  private static final HashSet<Object> owners = new HashSet<>();

  static void begin(Context c, Object owner) {
    owners.add(owner);
    try {
      Intent i = new Intent(c, PlayKeep.class);
      if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    } catch (Throwable ignored) {}
  }

  static void end(Context c, Object owner) {
    owners.remove(owner);
    if (!owners.isEmpty()) return;
    try { c.stopService(new Intent(c, PlayKeep.class)); } catch (Throwable ignored) {}
  }

  @Override public void onCreate() {
    super.onCreate();
    try {
      Notification.Builder b;
      if (Build.VERSION.SDK_INT >= 26) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("play", "Oynatma", NotificationManager.IMPORTANCE_LOW));
        b = new Notification.Builder(this, "play");
      } else b = new Notification.Builder(this);
      b.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("FarOs Player").setContentText("Yayın oynatılıyor").setOngoing(true);
      Notification n = b.build();
      if (Build.VERSION.SDK_INT >= 29) startForeground(8, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
      else startForeground(8, n);
    } catch (Throwable ignored) {}
  }

  @Override public int onStartCommand(Intent i, int flags, int startId) { return START_NOT_STICKY; }

  @Override public IBinder onBind(Intent i) { return null; }
}
