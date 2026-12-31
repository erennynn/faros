package tr.hizli.tv;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DashboardWidgets {

    private final Context context;
    private final NeonGaugeView gpsGauge;
    private final NeonGaugeView windGauge;
    private final NavBackdropLayer navBackdrop;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private LocationManager locationManager;
    private LocationListener locationListener;
    private volatile boolean released = false;
    private double lastLat = 41.0165;
    private double lastLon = 29.1248;

    public DashboardWidgets(Context context, FrameLayout rootContainer) {
        this.context = context;
        this.navBackdrop = new NavBackdropLayer(context, rootContainer);

        this.gpsGauge = new NeonGaugeView(context);
        this.gpsGauge.setMode(NeonGaugeView.Mode.GPS_SPEED);
        this.gpsGauge.setAlpha(0.92f);

        this.windGauge = new NeonGaugeView(context);
        this.windGauge.setMode(NeonGaugeView.Mode.WIND_SPEED);
        this.windGauge.setAlpha(0.92f);

        attachOverlayControls(rootContainer);
        startGpsAndWindUpdates();
    }

    private void attachOverlayControls(FrameLayout rootContainer) {
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int shortSide = Math.min(dm.widthPixels, dm.heightPixels);
        int gaugeSize = Math.max((int) (150 * dm.density), Math.min((int) (280 * dm.density), (int) (shortSide * 0.42f)));
        int gap = Math.max(8, (int) (gaugeSize * 0.07f));

        LinearLayout gaugesRow = new LinearLayout(context);
        gaugesRow.setOrientation(LinearLayout.HORIZONTAL);
        gaugesRow.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(gaugeSize, gaugeSize);
        lp.setMargins(gap, gap, gap, gap);
        gaugesRow.addView(gpsGauge, lp);
        gaugesRow.addView(windGauge, lp);

        FrameLayout.LayoutParams rowParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
        );
        rootContainer.addView(gaugesRow, rowParams);

        ImageButton navBtn = new ImageButton(context);
        int iconRes = context.getResources().getIdentifier("ic_nav_map", "drawable", context.getPackageName());
        if (iconRes != 0) {
            navBtn.setImageResource(iconRes);
        }
        navBtn.setBackgroundColor(0x00000000);
        navBtn.setContentDescription("Harita ve Navigasyon");
        navBtn.setOnClickListener(v -> {
            navBackdrop.toggle(lastLat, lastLon);
            float dialAlpha = navBackdrop.isActive() ? 0.78f : 0.92f;
            gpsGauge.setAlpha(dialAlpha);
            windGauge.setAlpha(dialAlpha);
        });

        int btnSize = (int) Math.max(44 * dm.density, shortSide * 0.09f);
        FrameLayout.LayoutParams btnParams = new FrameLayout.LayoutParams(
                btnSize, btnSize, Gravity.TOP | Gravity.END
        );
        int margin = (int) (16 * dm.density);
        btnParams.setMargins(margin, margin, margin, margin);
        rootContainer.addView(navBtn, btnParams);
    }

    private boolean hasLocationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true;
        }
        int fine = context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION);
        int coarse = context.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION);
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission")
    private void startGpsAndWindUpdates() {
        locationManager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (locationManager != null && hasLocationPermission()) {
            locationListener = location -> {
                if (released || location == null) {
                    return;
                }
                lastLat = location.getLatitude();
                lastLon = location.getLongitude();
                float kmh = location.hasSpeed() ? location.getSpeed() * 3.6f : 0f;
                gpsGauge.setValue(kmh);
                fetchWind(lastLat, lastLon);
            };

            try {
                locationManager.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER, 500L, 1f, locationListener, Looper.getMainLooper()
                );
            } catch (Exception ignored) {
            }
        }
        fetchWind(lastLat, lastLon);
    }

    private void fetchWind(final double lat, final double lon) {
        if (released || io.isShutdown()) {
            return;
        }
        io.execute(() -> {
            HttpURLConnection conn = null;
            BufferedReader reader = null;
            try {
                String api = String.format(
                        Locale.US,
                        "https://api.open-meteo.com/v1/forecast?latitude=%.5f&longitude=%.5f&current=wind_speed_10m,wind_direction_10m",
                        lat,
                        lon
                );
                conn = (HttpURLConnection) new URL(api).openConnection();
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(4000);
                reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }

                JSONObject current = new JSONObject(sb.toString()).getJSONObject("current");
                final float windKmh = (float) current.getDouble("wind_speed_10m");
                final float windDir = (float) current.getDouble("wind_direction_10m");

                mainHandler.post(() -> {
                    if (!released) {
                        windGauge.setValue(windKmh);
                        windGauge.setWindDirectionDeg(windDir);
                    }
                });
            } catch (Exception ignored) {
            } finally {
                if (reader != null) {
                    try {
                        reader.close();
                    } catch (Exception ignored) {
                    }
                }
                if (conn != null) {
                    conn.disconnect();
                }
            }
        });
    }

    public void release() {
        released = true;
        if (locationManager != null && locationListener != null) {
            try {
                locationManager.removeUpdates(locationListener);
            } catch (Exception ignored) {
            }
        }
        io.shutdownNow();
        navBackdrop.destroy();
    }
}
