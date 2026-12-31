package tr.hizli.tv;

import android.view.KeyEvent;

/** Küçük pencerede (PiP) yalnızca ses çalan ekranlar için mini kumanda: YouTube Music, Radyo, Medya'daki müzik. */
final class PipRemote {
  private PipRemote() {}

  /** Ekran yalnızca ses çalıyorsa kumandasını verir; görüntülü ekranlar için null (normal küçük pencere). */
  static PipWindow.Remote of(Screen s) {
    if (s instanceof YouTubeScreen && ((YouTubeScreen) s).music) {
      final YouTubeScreen y = (YouTubeScreen) s;
      return new PipWindow.Remote() {
        @Override public void toggle() { key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); }
        @Override public void next() { key(KeyEvent.KEYCODE_MEDIA_NEXT); }
        @Override public void prev() { key(KeyEvent.KEYCODE_MEDIA_PREVIOUS); }
        void key(int code) { y.onKey(new KeyEvent(KeyEvent.ACTION_DOWN, code)); }
        @Override public void info(final PipWindow.Info cb) {
          if (y.web == null) { cb.on(false, "", 0, 0); return; }
          y.web.evaluateJavascript("(function(){var v=document.querySelector('video');var m=navigator.mediaSession&&navigator.mediaSession.metadata;"
              + "var t=m&&m.title?m.title:document.title;var a=m&&m.artist?m.artist:'';"
              + "return JSON.stringify({p:!!(v&&!v.paused),t:t,a:a,c:v?v.currentTime:0,d:v&&isFinite(v.duration)?v.duration:0});})()",
              value -> {
                try {
                  String js = new org.json.JSONArray("[" + value + "]").getString(0);
                  org.json.JSONObject o = new org.json.JSONObject(js);
                  String a = o.optString("a", "");
                  String t = o.optString("t", "").replace(" - YouTube Music", "");
                  cb.on(o.optBoolean("p"), a.isEmpty() ? t : t + " • " + a,
                      (long) (o.optDouble("c", 0) * 1000), (long) (o.optDouble("d", 0) * 1000));
                } catch (Exception e) { cb.on(false, "", 0, 0); }
              });
        }
      };
    }
    if (s instanceof TvScreen && "radio".equals(((TvScreen) s).mode)) {
      final TvScreen t = (TvScreen) s;
      return new PipWindow.Remote() {
        @Override public void toggle() { t.togglePlay(); }
        @Override public void next() { t.zap(1); }
        @Override public void prev() { t.zap(-1); }
        @Override public void info(PipWindow.Info cb) {   // canlı yayın: ilerleme çubuğu yok (süre 0)
          cb.on(t.player != null && t.playing != null && t.player.getPlayWhenReady(), t.playing != null ? t.playing.name : "", 0, 0);
        }
      };
    }
    if (s instanceof MediaScreen && !((MediaScreen) s).playingVideo) {
      final MediaScreen m = (MediaScreen) s;
      return new PipWindow.Remote() {
        @Override public void toggle() { m.toggle(); }
        @Override public void next() { m.next(); }
        @Override public void prev() { m.prev(); }
        @Override public void info(PipWindow.Info cb) {
          if (m.player == null) { cb.on(false, "", 0, 0); return; }
          String title = "";
          int i = m.player.getCurrentMediaItemIndex();
          if (i >= 0 && i < m.queue.size()) {
            MediaScreen.Item it = m.queue.get(i);
            title = it.title == null ? "" : it.title;
            if (it.sub != null && !it.sub.isEmpty()) title += " • " + it.sub;
          }
          long d = m.player.getDuration();
          cb.on(m.player.getPlayWhenReady(), title, Math.max(0, m.player.getCurrentPosition()), d > 0 ? d : 0);
        }
      };
    }
    return null;
  }
}
