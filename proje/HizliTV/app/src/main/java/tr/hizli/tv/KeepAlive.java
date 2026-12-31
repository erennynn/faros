package tr.hizli.tv;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Looper;

/**
 * Sessiz koruma (kullanıcıya hiçbir şey göstermez):
 *  - Arka plan thread'inde beklenmedik hata olursa sadece o thread biter, uygulama açık kalır.
 *  - Ana thread'de (veya oynatıcı thread'lerinde) hata olursa uygulama "kapandı" penceresi çıkmadan kendini hemen yeniden açar.
 *  - 15 saniye içinde ikinci hata gelirse yeniden açma döngüye girmesin diye denenmez.
 */
final class KeepAlive {
  private KeepAlive() {}

  static void install(Context c) {
    final Context app = c.getApplicationContext();
    final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
    Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
      try {
        boolean main = t == Looper.getMainLooper().getThread();
        String n = t.getName() == null ? "" : t.getName();
        boolean player = n.startsWith("ExoPlayer") || n.startsWith("media") || n.startsWith("Loader");
        if (!main && !player) return;   // yardımcı thread: sadece o iş biter
        restart(app);
        android.os.Process.killProcess(android.os.Process.myPid());
        System.exit(10);
      } catch (Throwable x) {
        if (old != null) old.uncaughtException(t, e);
      }
    });
  }

  private static void restart(Context app) {
    try {
      Intent i = app.getPackageManager().getLaunchIntentForPackage(app.getPackageName());
      if (i == null) return;
      i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
      SharedPreferences sp = app.getSharedPreferences("p", 0);
      long now = System.currentTimeMillis();
      long last = sp.getLong("ka_last", 0);
      sp.edit().putLong("ka_last", now).commit();
      if (now - last < 15000) return;
      PendingIntent pi = PendingIntent.getActivity(app, 99, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_CANCEL_CURRENT);
      AlarmManager am = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
      if (am != null) am.set(AlarmManager.RTC, now + 500, pi);
    } catch (Throwable ignored) {}
  }
}
