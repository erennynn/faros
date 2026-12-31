package tr.hizli.tv;

import android.os.SystemClock;
import android.text.InputType;
import android.view.inputmethod.InputConnection;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONObject;

/**
 * Araçta sistem klavyesi yok. Web sayfasındaki bir yazı kutusuna (kullanıcı adı, şifre, arama) dokununca
 * uygulamanın kendi ekran klavyesi açılır; yazılan metin sayfadaki kutuya konur. Telefonda devreye girmez.
 */
final class WebKeys {
  private WebKeys() {}

  static final String JS = "(function(){if(window.__farosKb||!window.FarosKB)return;window.__farosKb=1;"
      + "var T={'':1,text:1,search:1,email:1,password:1,url:1,tel:1,number:1};var last=0;"
      + "function tap(){last=Date.now();}"
      + "document.addEventListener('touchstart',tap,true);document.addEventListener('mousedown',tap,true);document.addEventListener('pointerdown',tap,true);"
      + "function ok(e){if(!e||!e.tagName)return false;var t=e.tagName;if(t=='TEXTAREA')return true;"
      + "if(t=='INPUT')return T[(e.type||'').toLowerCase()]===1;return e.isContentEditable===true;}"
      + "function isSearch(e){var s=((e.name||'')+' '+(e.id||'')+' '+(e.className||'')).toString();"
      + "return (e.type||'')=='search'||/search|query/i.test(s)||e.getAttribute('role')=='searchbox'||e.getAttribute('role')=='combobox';}"
      + "var lastOpen=0;function open(e){if(Date.now()-lastOpen<700)return;lastOpen=Date.now();"
      + "window.__farosEl=e;var pw=(e.type||'')=='password';"
      + "var lab=pw?'Şifre':(e.placeholder||e.getAttribute('aria-label')||e.name||'Yaz');"
      + "var val=e.isContentEditable?(e.textContent||''):(e.value||'');"
      + "try{e.blur();}catch(x){}FarosKB.edit(String(lab),String(val),pw,isSearch(e));}"
      + "document.addEventListener('focusin',function(ev){var e=ev.target;if(!ok(e)||Date.now()-last>900)return;open(e);},true);"
      + "document.addEventListener('click',function(ev){var e=ev.target,c=null;"
      + "if(e&&e.closest)c=e.closest('input,textarea,[contenteditable=\"\"],[contenteditable=\"true\"]');"
      + "if(!c&&e&&e.tagName=='LABEL'&&e.control)c=e.control;if(c&&ok(c))open(c);},true);"
      + "window.__farosSet=function(t,sub){var e=window.__farosEl;if(!e)return;"
      + "if(e.isContentEditable){e.textContent=t;}else{var P=e.tagName=='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;"
      + "var d=Object.getOwnPropertyDescriptor(P,'value');if(d&&d.set)d.set.call(e,t);else e.value=t;}"
      + "e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));"
      + "if(sub){try{if(e.form&&e.form.requestSubmit){e.form.requestSubmit();}else{"
      + "['keydown','keypress','keyup'].forEach(function(n){e.dispatchEvent(new KeyboardEvent(n,{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true}));});}}catch(x){}}};"
      + "})();";

  static void install(final WebView web, final Host host) {
    if (!host.customKeyboard()) return;
    final KbWebView kb = web instanceof KbWebView ? (KbWebView) web : null;
    web.addJavascriptInterface(new Object() {
      @JavascriptInterface public void edit(final String label, final String value, boolean pw, final boolean submit) {
        host.post(() -> {
          if (kb != null) kb.jsAt = SystemClock.uptimeMillis();
          host.prompt(label, value, text ->
              web.evaluateJavascript("window.__farosSet(" + JSONObject.quote(text) + "," + submit + ")", null));
        });
      }
    }, "FarosKB");
    if (kb != null) {
      // Sayfa betiğinin göremediği kutular (iframe, özel bileşenler): klavye isteği doğrudan yakalanır
      kb.ime = (ic, type) -> {
        kb.jsAt = SystemClock.uptimeMillis();
        int cls = type & InputType.TYPE_MASK_CLASS;
        int v = type & InputType.TYPE_MASK_VARIATION;
        boolean pw = (cls == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD
            || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
            || (cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        CharSequence b = ic.getTextBeforeCursor(5000, 0);
        CharSequence a = ic.getTextAfterCursor(5000, 0);
        final int nb = b == null ? 0 : b.length();
        final int na = a == null ? 0 : a.length();
        String cur = (b == null ? "" : b.toString()) + (a == null ? "" : a.toString());
        host.prompt(pw ? "Şifre" : "Yaz", cur, text -> {
          ic.beginBatchEdit();
          ic.deleteSurroundingText(nb, na);
          ic.commitText(text, 1);
          ic.endBatchEdit();
        });
      };
    }
  }

  static void inject(WebView v) {
    try { v.evaluateJavascript(JS, null); } catch (Throwable ignored) {}
  }
}
