package tr.hizli.tv;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Kanalda yeni video çıkınca bildirim gönderir. Sunucu gerekmez: telefon arada bir (en sık 15 dk)
 * YouTube'un kanal akışına (RSS) bakar. Kanal kimliği derle.yml'deki YT_CHANNEL değeridir.
 */
public class VideoNotify extends JobService {
  static final int JOB_ID = 4711;
  static final String CH = "videolar";

  static boolean enabled(Context c) {
    return c.getSharedPreferences("p", 0).getBoolean("notif", true);
  }

  static void setEnabled(Context c, boolean on) {
    c.getSharedPreferences("p", 0).edit().putBoolean("notif", on).apply();
    if (on) schedule(c); else cancel(c);
  }

  static void schedule(Context c) {
    try {
      if (!enabled(c)) return;
      JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
      if (js == null) return;
      if (Build.VERSION.SDK_INT >= 24 && js.getPendingJob(JOB_ID) != null) return;
      JobInfo.Builder b = new JobInfo.Builder(JOB_ID, new ComponentName(c, VideoNotify.class))
          .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
          .setPeriodic(15 * 60 * 1000L)
          .setPersisted(true);
      js.schedule(b.build());
    } catch (Exception ignored) {}
  }

  static void cancel(Context c) {
    try {
      JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
      if (js != null) js.cancel(JOB_ID);
    } catch (Exception ignored) {}
  }

  @Override public boolean onStartJob(final JobParameters p) {
    new Thread(() -> {
      check(this);
      jobFinished(p, false);
    }).start();
    return true;
  }

  @Override public boolean onStopJob(JobParameters p) { return true; }

  static void check(Context c) {
    if (!enabled(c)) return;
    try { checkVideo(c); } catch (Exception ignored) {}
    try { checkUpdate(c); } catch (Exception ignored) {}
    try { checkAnnouncement(c); } catch (Exception ignored) {}
  }

  static String fetch(String url) throws Exception {
    HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
    h.setConnectTimeout(15000);
    h.setReadTimeout(20000);
    h.setRequestProperty("User-Agent", "Mozilla/5.0");
    if (h.getResponseCode() >= 400) return null;
    try (InputStream in = h.getInputStream()) { return new String(Playlist.readAll(in), "UTF-8"); }
  }

  static void checkVideo(Context c) throws Exception {
    if (BuildConfig.YT_CHANNEL.isEmpty()) return;
    String xml = fetch("https://www.youtube.com/feeds/videos.xml?channel_id=" + BuildConfig.YT_CHANNEL);
    if (xml == null) return;
    int e = xml.indexOf("<entry>");
    if (e < 0) return;
    String entry = xml.substring(e);
    Matcher mi = Pattern.compile("<yt:videoId>([^<]+)</yt:videoId>").matcher(entry);
    Matcher mt = Pattern.compile("<title>([^<]*)</title>").matcher(entry);
    if (!mi.find()) return;
    String id = mi.group(1).trim();
    String title = mt.find() ? unescape(mt.group(1)) : "Yeni video";
    SharedPreferences sp = c.getSharedPreferences("p", 0);
    String last = sp.getString("yt_last", "");
    sp.edit().putString("yt_last", id).apply();
    // İlk kontrolde sadece son video kaydedilir, eski videolar için bildirim gitmez
    if (last.isEmpty() || last.equals(id)) return;
    Intent i = new Intent(c, YouTubeActivity.class).putExtra("url", "https://m.youtube.com/watch?v=" + id);
    notify(c, id.hashCode(), "Yeni video", title, i);
  }

  /** GitHub'da yeni sürüm yayınlanmışsa (her sürüm için bir kez) bildirim gönderir. */
  static void checkUpdate(Context c) throws Exception {
    if (BuildConfig.UPDATE_REPO.isEmpty()) return;
    Updater.Release r = Updater.latest(BuildConfig.UPDATE_REPO);
    SharedPreferences sp = c.getSharedPreferences("p", 0);
    if (r == null || r.code <= BuildConfig.VERSION_CODE || sp.getInt("upd_notified", 0) >= r.code) return;
    sp.edit().putInt("upd_notified", r.code).apply();
    Intent i = new Intent(c, HomeActivity.class).putExtra("update", true);
    notify(c, 7001, "Yeni sürüm var", "FarOs Player 1.0." + r.code + " çıktı. Güncellemek için dokunun.", i);
  }

  /** Repodaki duyuru.txt değişince bildirim gönderir. İlk satır başlık, kalanı metindir. */
  static void checkAnnouncement(Context c) throws Exception {
    if (BuildConfig.UPDATE_REPO.isEmpty()) return;
    // Yönetici paneli "duyuru" dalına yazar; yoksa eski yöntem (ana daldaki duyuru.txt) denenir
    String t = null;
    try { t = fetch("https://raw.githubusercontent.com/" + BuildConfig.UPDATE_REPO + "/duyuru/duyuru.txt"); } catch (Exception ignored) {}
    if (t == null) t = fetch("https://raw.githubusercontent.com/" + BuildConfig.UPDATE_REPO + "/main/duyuru.txt");
    t = t == null ? "" : t.trim();
    SharedPreferences sp = c.getSharedPreferences("p", 0);
    boolean first = !sp.contains("duy_last");
    String h = Integer.toString(t.hashCode());
    if (h.equals(sp.getString("duy_last", ""))) return;
    sp.edit().putString("duy_last", h).apply();
    // İlk kontrolde eski duyuru yeni kullanıcıya gönderilmez
    if (first || t.isEmpty()) return;
    int nl = t.indexOf('\n');
    String title = nl < 0 ? "Duyuru" : t.substring(0, nl).trim();
    String body = nl < 0 ? t : t.substring(nl + 1).trim();
    if (body.isEmpty()) { body = title; title = "Duyuru"; }
    Intent open = new Intent(c, HomeActivity.class);
    int li = body.lastIndexOf("\nlink:");
    if (li < 0 && body.startsWith("link:")) li = -2;
    if (li != -1) {
      String url = (li == -2 ? body : body.substring(li + 1)).substring(5).trim();
      body = li == -2 ? "" : body.substring(0, li).trim();
      if (url.startsWith("https://")) open = new Intent(c, BrowserActivity.class).putExtra("url", url);
      if (body.isEmpty()) body = title;
    }
    notify(c, 7002, title, body, open);
  }

  static String unescape(String s) {
    return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&");
  }

  static void notify(Context c, int nid, String title, String text, Intent i) {
    NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    if (nm == null) return;
    Notification.Builder b;
    if (Build.VERSION.SDK_INT >= 26) {
      nm.createNotificationChannel(new NotificationChannel(CH, "Bildirimler", NotificationManager.IMPORTANCE_DEFAULT));
      b = new Notification.Builder(c, CH);
    } else b = new Notification.Builder(c);
    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    PendingIntent pi = PendingIntent.getActivity(c, nid, i,
        PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
    b.setSmallIcon(R.drawable.ic_yt).setContentTitle(title).setContentText(text)
        .setStyle(new Notification.BigTextStyle().bigText(text))
        .setContentIntent(pi).setAutoCancel(true);
    nm.notify(nid, b.build());
  }

  /** Telefon yeniden başlayınca ya da uygulama güncellenince kontrolü tekrar kurar. */
  public static class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { schedule(c); }
  }
}
