package tr.hizli.tv;

import java.util.Locale;

/** Sesli komutlar: "TV aç", "radyo", "YouTube", "geri", "ana ekran" gibi söylenenleri ekran açma işine çevirir. */
final class Voice {
  private Voice() {}

  static String norm(String s) {
    String t = s == null ? "" : s.toLowerCase(new Locale("tr", "TR"));
    t = t.replace('ç', 'c').replace('ğ', 'g').replace('ı', 'i').replace('ö', 'o').replace('ş', 's').replace('ü', 'u').replace('â', 'a');
    t = t.replaceAll("[^a-z0-9 ]", " ");
    return t.replaceAll("\\s+", " ").trim();
  }

  /** Ekran açıldıktan sonra oynatılacak kanal adı (TvScreen listeyi yükleyince okur). */
  static String pending, pendingMode;
  static long pendingAt;

  /** "trt bir" -> "trt 1" gibi sayı kelimelerini rakama çevirir. */
  static String nums(String n) {
    String[] w = {"sifir", "bir", "iki", "uc", "dort", "bes", "alti", "yedi", "sekiz", "dokuz", "on"};
    StringBuilder sb = new StringBuilder();
    for (String t : n.split(" ")) {
      String r = t;
      for (int i = 0; i < w.length; i++) if (t.equals(w[i])) r = String.valueOf(i);
      sb.append(r).append(' ');
    }
    return sb.toString().trim();
  }

  /** Söylenen ada en çok uyan kanalı bulur; yoksa null. */
  static TvScreen.Ch best(java.util.List<TvScreen.Ch> list, String query) {
    String q = nums(norm(query));
    String qc = q.replace(" ", "");
    if (qc.length() < 2) return null;
    String[] toks = q.split(" ");
    TvScreen.Ch pick = null;
    int bestScore = Integer.MAX_VALUE;
    for (TvScreen.Ch c : list) {
      String nn = nums(norm(c.name));
      String nc = nn.replace(" ", "");
      int s;
      if (nc.equals(qc)) s = 0;
      else if (nc.startsWith(qc)) s = 1000 + nc.length();
      else if (nc.contains(qc)) s = 2000 + nc.length();
      else {
        boolean all = true;
        for (String t : toks) if (!t.isEmpty() && !nn.contains(t)) { all = false; break; }
        if (!all) continue;
        s = 3000 + nc.length();
      }
      if (s < bestScore) { bestScore = s; pick = c; }
    }
    return pick;
  }

  /** "YouTube Müge Anlı aç" için: YouTube/Müzik ekranında aranacak söz (en çok 1 dakika geçerli). */
  /** Medya ekranı açıldığında hangi sekme ("music" / "video") açılacak. */
  static String pendingMedia;
  static long pendingMediaAt;

  static String pendingBrowser;
  static long pendingBrowserAt;
  static String pendingYt;
  static boolean pendingYtMusic;
  static long pendingYtAt;

  static final java.util.regex.Pattern YT = java.util.regex.Pattern.compile(
      "(?iu)^\\s*(youtube müzik|youtube muzik|you tube müzik|youtube|you tube|yutub|yutup|müzik|muzik)(?:'?d[ae])?\\s+(.+)$");

  /** Aramadan komut fiillerini ("aç", "oynat", "çal", "ara"…) atar. */
  static String stripVerbs(String q) {
    String s = q.trim();
    String prev;
    do {
      prev = s;
      s = s.replaceAll("(?iu)\\s+(aç|ac|açar mısın|açsana|oynat|çal|cal|izle|izlet|ara|aratır mısın|lütfen)$", "")
           .replaceAll("(?iu)^(ara|lütfen)\\s+", "").trim();
    } while (!s.equals(prev));
    return s;
  }

  /** Bilinen site adlarını adrese çevirir; bilinmiyorsa adres/arama metni olduğu gibi döner (BrowserScreen.go karar verir). */
  static String site(String q) {
    String n = norm(q);
    String[][] m = {{"youtube", "https://m.youtube.com"}, {"google", "https://www.google.com"}, {"gugil", "https://www.google.com"},
        {"vikipedi", "https://tr.wikipedia.org"}, {"wikipedia", "https://tr.wikipedia.org"}, {"facebook", "https://m.facebook.com"},
        {"instagram", "https://www.instagram.com"}, {"twitter", "https://x.com"}, {"x", "https://x.com"},
        {"haberler", "https://www.trthaber.com"}, {"trt haber", "https://www.trthaber.com"}, {"hava durumu", "https://www.mgm.gov.tr"},
        {"github", "https://github.com"}, {"hepsiburada", "https://www.hepsiburada.com"}, {"trendyol", "https://www.trendyol.com"},
        {"sahibinden", "https://www.sahibinden.com"}, {"hurriyet", "https://www.hurriyet.com.tr"}, {"sabah", "https://www.sabah.com.tr"},
        {"milliyet", "https://www.milliyet.com.tr"}, {"sozcu", "https://www.sozcu.com.tr"}, {"yandex", "https://yandex.com.tr"}};
    for (String[] e : m) if (n.equals(e[0])) return e[1];
    return q.trim();
  }

  /** "internette ara …", "google'da ara …", "… sayfasını aç". Tarayıcı komutu değilse null. */
  static String browserCmd(String raw) {
    String n = norm(raw);
    if (n.matches(".*\\b(internette|internetten|google da|googlede|gugilda|gugil de)\\b.*")) {
      String q = raw.replaceAll("(?iu)(^|\\s)(internette|internetten|google'?da|google da|googlede|bana|lütfen|şunu|sunu)(?=\\s|$)", " ");
      q = stripVerbs(q.replaceAll("\\s+", " ").trim());
      return q.isEmpty() ? null : q;
    }
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
        "(?iu)^\\s*(?:bana\\s+)?(.+?)\\s+(?:web sitesini|sayfasını|sayfasini|sayfası|sitesini|sitesi|adresini)(?:\\s+(?:aç|ac|git|göster))?\\s*$").matcher(raw);
    if (m.matches()) return site(m.group(1));
    m = java.util.regex.Pattern.compile("(?iu)^\\s*(\\S+\\.(?:com|net|org|gov|edu|tr|info|io)(?:\\.tr)?\\S*)\\s*(?:aç|ac|git)?\\s*$").matcher(raw);
    if (m.matches()) return m.group(1);
    return null;
  }

  /** @return komut anlaşıldıysa true */
  static boolean handle(String raw, Host host, Screen top) {
    String n = norm(raw);
    if (n.isEmpty()) return false;
    if (n.matches(".*\\b(ana ekran|ana sayfa|anasayfa)\\b.*")) { host.home(); return true; }
    String c = n.replaceAll("\\b(lutfen|ac|acar misin|acsana|ekrani|ekran|sayfasini|sayfasi|git|bana|goster|baslat|ya|uygulamasi)\\b", " ")
        .replaceAll("\\s+", " ").trim();
    // Medya içindeyken: sekmeler, arama, oynatma, parça adı
    if (top instanceof MediaScreen && ((MediaScreen) top).voice(c, raw)) return true;
    String screen = null;
    switch (c) {
      case "canli tv": case "tv": case "televizyon": case "canli": case "canli televizyon": screen = "tv"; break;
      case "film": case "filmler": screen = "film"; break;
      case "youtube": case "you tube": case "yutub": case "yutup": screen = "youtube"; break;
      case "muzik": case "youtube muzik": case "muzik cal": screen = "music"; break;
      case "radyo": case "radyolar": case "radyo dinle": screen = "radio"; break;
      case "bein": case "bein connect": case "bein sports": case "bein spor": case "spor": screen = "bein"; break;
      case "tod": case "tod tv": case "todtv": case "tot": case "tod tiv": screen = "tod"; break;
      case "medya": case "medya oynatici": case "yerel muzik": case "telefondaki muzik": case "telefondaki muzikler": case "muzik calar": screen = "media"; pendingMedia = null; break;
      case "tarayici": case "internet": case "internet tarayici": case "web": screen = "browser"; break;
      case "ekran yansit": case "yansit": case "ekran yansitma": case "ekran paylas": case "ekran paylasimi": case "mirror": screen = "mirror"; break;
      case "medya muzik": case "medyada muzik": case "yerel muzikler": screen = "media"; pendingMedia = "music"; pendingMediaAt = System.currentTimeMillis(); break;
      case "medya video": case "medyada video": case "videolar": case "video": case "telefondaki video": case "telefondaki videolar": case "yerel video":
        screen = "media"; pendingMedia = "video"; pendingMediaAt = System.currentTimeMillis(); break;
      default: break;
    }
    if (screen != null) { host.open(screen); return true; }
    // "YouTube Müge Anlı aç" / "müzik Tarkan": o ekranı açıp söylenen şeyi arar
    java.util.regex.Matcher ym = YT.matcher(raw.trim());
    if (ym.matches()) {
      boolean music = ym.group(1).toLowerCase(new Locale("tr", "TR")).contains("z");
      String q = stripVerbs(ym.group(2));
      if (!q.isEmpty()) {
        if (top instanceof YouTubeScreen && ((YouTubeScreen) top).music == music) ((YouTubeScreen) top).search(q);
        else {
          pendingYt = q; pendingYtMusic = music; pendingYtAt = System.currentTimeMillis();
          host.toast((music ? "Müzik aranıyor: " : "YouTube'da aranıyor: ") + q);
          host.open(music ? "music" : "youtube");
        }
        return true;
      }
    }
    // Tarayıcı: "internette ara hava durumu", "vikipedi sayfasını aç"
    String bq = browserCmd(raw);
    if (bq != null) {
      if (top instanceof BrowserScreen) ((BrowserScreen) top).go(bq);
      else {
        pendingBrowser = bq; pendingBrowserAt = System.currentTimeMillis();
        host.toast("Tarayıcıda: " + bq);
        host.open("browser");
      }
      return true;
    }
    if (c.equals("geri") || c.equals("geri don")) {
      if (!(top instanceof HomeScreen)) { host.leave(); return true; }
      return false;
    }
    if (top instanceof HomeScreen) {
      HomeScreen h = (HomeScreen) top;
      if (c.equals("ayarlar") || c.equals("ayar")) { h.settings(); return true; }
      if (c.equals("iptv")) { IptvMenu.open(h, host); return true; }
    }
    if (top instanceof YouTubeScreen) { ((YouTubeScreen) top).search(stripVerbs(raw)); return true; }
    // Tarayıcıdayken söylenen her şey: adres ya da arama
    if (top instanceof BrowserScreen) { ((BrowserScreen) top).go(site(stripVerbs(raw))); return true; }
    // Başka bir söz: kanal adı olarak aranır ("TRT 1 aç")
    if (top instanceof TvScreen) {
      if (((TvScreen) top).voiceCtl(c)) return true;
      if (((TvScreen) top).playByName(c)) return true;
      host.toast("Kanal bulunamadı: " + c);
      return false;
    }
    if (top instanceof HomeScreen && !c.isEmpty()) {
      boolean radio = c.contains("radyo") || c.endsWith(" fm");
      pending = c.replace("radyosu", "").replace("radyo", "").trim();
      if (pending.isEmpty()) pending = c;
      pendingMode = radio ? "radio" : "tv";
      pendingAt = System.currentTimeMillis();
      host.toast("Kanal aranıyor: " + pending);
      host.open(pendingMode);
      return true;
    }
    host.toast("Anlaşılmadı: " + raw);
    return false;
  }
}
