package tr.hizli.tv;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.GeolocationPermissions;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import java.util.Locale;

public class NavBackdropLayer {

    private final WebView mapWebView;
    private boolean active = false;

    @SuppressLint("SetJavaScriptEnabled")
    public NavBackdropLayer(Context context, FrameLayout rootContainer) {
        mapWebView = new WebView(context);
        WebSettings settings = mapWebView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setGeolocationEnabled(true);

        mapWebView.setWebViewClient(new WebViewClient());
        mapWebView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                callback.invoke(origin, true, false);
            }
        });

        mapWebView.setVisibility(View.GONE);
        FrameLayout.LayoutParams fullScreen = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        );
        rootContainer.addView(mapWebView, 0, fullScreen);
    }

    public void toggle(double lat, double lon) {
        active = !active;
        if (active) {
            String url = String.format(Locale.US, "https://www.openstreetmap.org/#map=16/%.5f/%.5f", lat, lon);
            if (mapWebView.getUrl() == null) {
                mapWebView.loadUrl(url);
            }
            mapWebView.setVisibility(View.VISIBLE);
        } else {
            mapWebView.setVisibility(View.GONE);
        }
    }

    public boolean isActive() {
        return active;
    }

    public void destroy() {
        try {
            mapWebView.stopLoading();
            mapWebView.destroy();
        } catch (Exception ignored) {
        }
    }
}
