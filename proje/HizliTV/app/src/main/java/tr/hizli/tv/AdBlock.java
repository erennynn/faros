package tr.hizli.tv;

import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;

import java.io.ByteArrayInputStream;
import java.util.Locale;

/**
 * YouTube ve YouTube Music reklam engelleyici.
 *  1) Ağ: bilinen reklam adresleri (doubleclick, googlesyndication, /pagead/ ...) boş cevapla kesilir.
 *  2) Sayfa betiği: oynatıcı cevabındaki reklam alanları silinir; yine de çıkan reklam sessize alınıp
 *     16 kat hızla sona sarılır, "Reklamı atla" düğmesine otomatik basılır, reklam şeritleri gizlenir.
 * YouTube yöntemlerini zaman zaman değiştirir; bazı reklamlar sunucu tarafında videoya gömülü gelirse engellenemez.
 */
final class AdBlock {
  private AdBlock() {}

  static final String JS = "(function(){\n"
      + "if(window.__farosAd)return;window.__farosAd=1;\n"
      + "var K=['adPlacements','playerAds','adSlots','adBreakHeartbeatParams'];\n"
      + "function strip(o){try{if(!o||typeof o!=='object')return;for(var i=0;i<K.length;i++){if(K[i] in o)delete o[K[i]];}if(o.playerResponse)strip(o.playerResponse);if(o.response&&o.response.playerResponse)strip(o.response.playerResponse);}catch(e){}}\n"
      + "var jp=JSON.parse;JSON.parse=function(){var r=jp.apply(this,arguments);strip(r);return r;};\n"
      + "if(window.Response&&Response.prototype.json){var rj=Response.prototype.json;Response.prototype.json=function(){return rj.apply(this,arguments).then(function(r){strip(r);return r;});};}\n"
      + "try{var ipr=window.ytInitialPlayerResponse;Object.defineProperty(window,'ytInitialPlayerResponse',{configurable:true,get:function(){return ipr;},set:function(v){strip(v);ipr=v;}});}catch(e){}\n"
      + "function css(){if(document.getElementById('faros-ad'))return;var p=document.head||document.documentElement;if(!p)return;var s=document.createElement('style');s.id='faros-ad';\n"
      + "s.textContent='ytd-ad-slot-renderer,ad-slot-renderer,ytm-ad-slot-renderer,ytm-promoted-sparkles-web-renderer,ytm-promoted-video-renderer,ytm-companion-slot,ytm-statement-banner-renderer,.ytp-ad-overlay-container,.ytp-ad-module,.video-ads,#player-ads,ytmusic-mealbar-promo-renderer,ytmusic-statement-banner-renderer{display:none!important}';\n"
      + "p.appendChild(s);}\n"
      + "css();document.addEventListener('DOMContentLoaded',css);\n"
      + "var muted=false;\n"
      + "setInterval(function(){try{\n"
      + "var v=document.querySelector('video');\n"
      + "var ad=document.querySelector('.ad-showing,.ad-interrupting');\n"
      + "if(ad&&v){muted=true;v.muted=true;v.playbackRate=16;if(isFinite(v.duration)&&v.duration>0)v.currentTime=v.duration;}\n"
      + "else if(muted&&v){muted=false;v.muted=false;v.playbackRate=1;}\n"
      + "var s=document.querySelectorAll('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button,.videoAdUiSkipButton,.ytp-ad-overlay-close-button');\n"
      + "for(var i=0;i<s.length;i++)s[i].click();\n"
      + "}catch(e){}},400);\n"
      + "})();\n";

  static void inject(WebView v, String url) {
    if (url == null || !url.contains("youtube.com")) return;
    try { v.evaluateJavascript(JS, null); } catch (Throwable ignored) {}
  }

  static WebResourceResponse intercept(WebResourceRequest r) {
    try {
      Uri u = r.getUrl();
      String h = u.getHost();
      if (h == null) return null;
      h = h.toLowerCase(Locale.ROOT);
      String p = u.getPath() == null ? "" : u.getPath();
      boolean ad = h.endsWith("doubleclick.net") || h.endsWith("googlesyndication.com") || h.endsWith("googleadservices.com")
          || h.equals("imasdk.googleapis.com") || h.equals("adservice.google.com")
          || (h.endsWith("youtube.com") && (p.startsWith("/pagead/") || p.startsWith("/api/stats/ads") || p.startsWith("/pcs/activeview")));
      if (!ad) return null;
      return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
    } catch (Throwable e) { return null; }
  }
}
