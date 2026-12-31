package tr.hizli.tv;

import android.content.Context;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** M3U listesini indirip ayrıştırır (Android Auto ekranı için). */
final class Playlist {
  static final String UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36";
  /** IPTV / Xtream sunucularının çoğu tarayıcıyı engeller, VLC'ye izin verir */
  static final String VLC_UA = "VLC/3.0.20 LibVLC/3.0.20";

  static class Ch {
    String name, group, url, logo = "", ua = "", ref = "";
    Ch(String n, String g, String u) { name = n; group = g; url = u; }
  }

  static List<Ch> fetch(String url) throws Exception { return parse(download(url)); }

  /** Listeyi metin olarak indirir. */
  static String download(String url) throws Exception { return download(url, UA); }

  static String download(String url, String ua) throws Exception {
    StringBuilder sb = new StringBuilder();
    try (BufferedReader r = new BufferedReader(new InputStreamReader(open(url, ua), "UTF-8"))) {
      char[] buf = new char[16384];
      int n;
      while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
    }
    return sb.toString();
  }

  static void toFile(String url, String ua, File f) throws Exception {
    try (java.io.InputStream in = open(url, ua); FileOutputStream o = new FileOutputStream(f)) {
      byte[] b = new byte[16384];
      int n;
      while ((n = in.read(b)) > 0) o.write(b, 0, n);
    }
  }

  static java.io.InputStream open(String url, String ua) throws Exception {
    String address = url;
    HttpURLConnection c = null;
    for (int n = 0; n < 5; n++) {
      c = (HttpURLConnection) new URL(address).openConnection();
      c.setConnectTimeout(8000);
      c.setReadTimeout(15000);
      c.setRequestProperty("User-Agent", ua);
      c.setRequestProperty("Accept-Encoding", "gzip");
      int code = c.getResponseCode();
      String to = c.getHeaderField("Location");
      if (code >= 400) throw new Exception("HTTP " + code);
      if (code < 300 || code >= 400 || to == null) break;
      address = new URL(new URL(address), to).toString();
    }
    java.io.InputStream in = c.getInputStream();
    if ("gzip".equalsIgnoreCase(c.getContentEncoding())) in = new java.util.zip.GZIPInputStream(in);
    return in;
  }

  /** Dosyanın başı: liste mi, yayın mı diye bakmak için. */
  static String head(File f) throws Exception {
    try (InputStreamReader r = new InputStreamReader(new FileInputStream(f), "UTF-8")) {
      char[] buf = new char[65536];
      int len = 0, n;
      while (len < buf.length && (n = r.read(buf, len, buf.length - len)) > 0) len += n;
      return new String(buf, 0, len);
    }
  }

  static boolean same(File a, File b) throws Exception {
    if (a.length() != b.length()) return false;
    try (java.io.InputStream x = new java.io.BufferedInputStream(new FileInputStream(a));
         java.io.InputStream y = new java.io.BufferedInputStream(new FileInputStream(b))) {
      int c;
      while ((c = x.read()) >= 0) if (c != y.read()) return false;
      return true;
    }
  }

  /** Çok büyük listelerde bellek dolmasın diye üst sınır. */
  static final int MAX = 60000;

  static List<Ch> parseFile(File f) throws Exception {
    return parse(new InputStreamReader(new FileInputStream(f), "UTF-8"));
  }

  /** M3U metnini kanal listesine çevirir. */
  static List<Ch> parse(String text) throws Exception { return parse(new StringReader(text)); }

  static List<Ch> parse(java.io.Reader in) throws Exception {
    List<Ch> out = new ArrayList<>();
    try (BufferedReader r = new BufferedReader(in)) {
      String line, name = null, grp = "Diğer", logo = "", ua = "", ref = "";
      while (out.size() < MAX && (line = r.readLine()) != null) {
        line = line.trim();
        if (line.startsWith("#EXTINF")) {
          name = line.substring(line.lastIndexOf(',') + 1).trim();
          grp = "Diğer"; ua = ""; ref = ""; logo = "";
          int g = line.indexOf("group-title=\"");
          if (g >= 0) { int j = line.indexOf('"', g + 13); if (j > g + 13) grp = line.substring(g + 13, j).intern(); }
          int a = line.indexOf("tvg-logo=\"");
          if (a >= 0) { int z = line.indexOf('"', a + 10); if (z > a + 10) logo = line.substring(a + 10, z); }
        } else if (line.startsWith("#EXTGRP:")) {
          grp = line.substring(8).trim();
        } else if (line.startsWith("#EXTVLCOPT:http-user-agent=")) {
          ua = line.substring(line.indexOf('=') + 1);
        } else if (line.startsWith("#EXTVLCOPT:http-referrer=")) {
          ref = line.substring(line.indexOf('=') + 1);
        } else if (name == null && !line.isEmpty() && !line.startsWith("#") && line.contains("://")) {
          // #EXTINF olmadan alt alta yazılmış linkler
          name = tail(line.split("\\|", 2)[0]);
          grp = "Diğer"; logo = "";
          Ch ch = new Ch(name, grp, line.split("\\|", 2)[0]);
          ch.ua = ua; ch.ref = ref;
          out.add(ch);
          name = null;
        } else if (name != null && !line.isEmpty() && !line.startsWith("#")) {
          String[] parts = line.split("\\|", 2);
          Ch ch = new Ch(name, grp, parts[0]);
          ch.logo = logo; ch.ua = ua; ch.ref = ref;
          if (parts.length > 1) for (String h : parts[1].split("&")) {
            String[] kv = h.split("=", 2);
            if (kv.length == 2 && kv[0].equalsIgnoreCase("User-Agent")) ch.ua = kv[1];
            if (kv.length == 2 && kv[0].equalsIgnoreCase("Referer")) ch.ref = kv[1];
          }
          out.add(ch);
          name = null;
        }
      }
    }
    return out;
  }

  // ---- IPTV: liste mi, tek yayın mı? ----

  /** İndirmeden oynatılacak linkler: video dosyaları ve akış protokolleri. */
  static boolean isDirect(String url) {
    String u = url.toLowerCase(java.util.Locale.ROOT);
    int q = u.indexOf('?');
    String path = q >= 0 ? u.substring(0, q) : u;
    if (u.startsWith("rtmp") || u.startsWith("rtsp://") || u.startsWith("udp://")) return true;
    String[] ext = {".mpd", ".ism", ".ts", ".mp4", ".mkv", ".webm", ".avi", ".mov", ".flv", ".mp3", ".aac"};
    for (String e : ext) if (path.endsWith(e)) return true;
    return path.contains(".ism/manifest");
  }

  /** İndirilen metin bir kanal listesi değil de HLS yayınının kendisi mi? */
  static boolean isStream(String text) {
    return text.contains("#EXT-X-TARGETDURATION") || text.contains("#EXT-X-STREAM-INF")
        || text.contains("#EXT-X-MEDIA-SEQUENCE");
  }

  static List<Ch> single(String name, String url) {
    List<Ch> out = new ArrayList<>();
    out.add(new Ch(name == null || name.isEmpty() ? tail(url) : name, "Diğer", url));
    return out;
  }

  static String tail(String url) {
    String s = url;
    int q = s.indexOf('?');
    if (q >= 0) s = s.substring(0, q);
    while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
    int i = s.lastIndexOf('/');
    String t = i >= 0 ? s.substring(i + 1) : s;
    return t.isEmpty() ? url : t;
  }

  // ---- Liste önbelleği: ikinci açılıştan itibaren liste anında gelir ----

  static File cacheFile(Context ctx, String url) {
    return new File(ctx.getCacheDir(), "pl_" + Integer.toHexString(url.hashCode()) + ".m3u");
  }

  static String readCache(File f) {
    if (!f.exists()) return null;
    try (FileInputStream in = new FileInputStream(f)) {
      java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
      byte[] b = new byte[16384];
      int n;
      while ((n = in.read(b)) > 0) bo.write(b, 0, n);
      return bo.toString("UTF-8");
    } catch (Exception e) { return null; }
  }

  static void writeCache(File f, String text) {
    try (FileOutputStream o = new FileOutputStream(f)) { o.write(text.getBytes("UTF-8")); } catch (Exception ignored) {}
  }

  // ---- Hızlı oynatma ----

  static boolean looksHls(String url) {
    String u = url.toLowerCase(java.util.Locale.ROOT);
    return u.contains(".m3u8") || u.contains("m3u8?") || u.contains("/hls/");
  }

  static DefaultHttpDataSource.Factory newHttp() {
    return new DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).setUserAgent(UA)
        .setConnectTimeoutMs(6000).setReadTimeoutMs(8000);
  }

  /** HLS için "chunkless" hazırlık: ilk ts parçasını beklemeden başlar (çok daha hızlı açılış). */
  static MediaSource source(Context ctx, DefaultHttpDataSource.Factory http, String url, boolean hls, boolean live) {
    DataSource.Factory df = new DefaultDataSource.Factory(ctx, http);
    MediaItem item = new MediaItem.Builder().setUri(url).setMimeType(hls ? MimeTypes.APPLICATION_M3U8 : null).build();
    // Filmler: hızlı açılış ayarı kullanılmaz (197 sürümündeki gibi)
    if (hls && !live) return new HlsMediaSource.Factory(df).setAllowChunklessPreparation(true).createMediaSource(item);
    if (hls) return new HlsMediaSource.Factory(df).setAllowChunklessPreparation(true)
        // Canlı yayında ilk görüntüyü bir sonraki kare / IDR beklemeden aç: kanal geçişi belirgin hızlanır
        .setExtractorFactory(new androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory(
            androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES
                | androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS, false))
        .createMediaSource(item);
    return new DefaultMediaSourceFactory(df).createMediaSource(item);
  }

  static byte[] readAll(java.io.InputStream in) throws java.io.IOException {
    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
    byte[] b = new byte[8192];
    int n;
    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
    return bo.toByteArray();
  }
}
