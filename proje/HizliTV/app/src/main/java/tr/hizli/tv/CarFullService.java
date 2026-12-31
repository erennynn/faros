package tr.hizli.tv;

import android.app.Presentation;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.hardware.display.VirtualDisplay;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.car.app.AppManager;
import androidx.car.app.CarAppService;
import androidx.car.app.CarContext;
import androidx.car.app.CarToast;
import androidx.car.app.Session;
import androidx.car.app.SessionInfo;
import androidx.car.app.SurfaceCallback;
import androidx.car.app.SurfaceContainer;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.CarIcon;
import androidx.car.app.model.Template;
import androidx.car.app.navigation.model.NavigationTemplate;
import androidx.car.app.validation.HostValidator;
import androidx.core.graphics.drawable.IconCompat;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

/**
 * "FarOs Tam Ekran": Android Auto'ya navigasyon uygulaması olarak tanıtılır. Araç bize bir çizim
 * yüzeyi verir; yüzeyde sanal ekran açıp uygulamanın kendi arayüzünü (CarUi) orada gösteririz.
 * Aracın bildirdiği dokunma ve kaydırmalar bu pencereye aktarılır.
 */
public class CarFullService extends CarAppService {

  @NonNull @Override public HostValidator createHostValidator() {
    return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR;
  }

  @NonNull @Override public Session onCreateSession(@NonNull SessionInfo info) {
    return new Session() {
      @NonNull @Override public androidx.car.app.Screen onCreateScreen(@NonNull android.content.Intent intent) {
        return new FullScreen(getCarContext());
      }
    };
  }

  private final class FullScreen extends androidx.car.app.Screen implements SurfaceCallback {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private VirtualDisplay display;
    private Presentation window;
    private CarUi ui;
    private int width, height, dpi;
    private boolean dragging;
    private float dragX, dragY;
    private long dragStart;
    private boolean tapping;
    private float tapX, tapY;
    private long tapDown;
    private SoundPool sounds;
    private int clickId;
    private FrameLayout frame;
    private android.graphics.Rect visible;
    private final Runnable tapUp = this::finishTap;
    private final Runnable dragEnd = new Runnable() {
      @Override public void run() {
        if (!dragging) return;
        dragging = false;
        touch(dragStart, MotionEvent.ACTION_UP, dragX, dragY);
      }
    };

    FullScreen(CarContext ctx) {
      super(ctx);
      ctx.getCarService(AppManager.class).setSurfaceCallback(this);
      // Dokunma sesi: medya kanalından çalar (araç hoparlörü), çalan müziği kesmez
      sounds = new SoundPool.Builder().setMaxStreams(2)
          .setAudioAttributes(new AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
              .build())
          .build();
      clickId = sounds.load(CarFullService.this, R.raw.tik, 1);
      getLifecycle().addObserver(new DefaultLifecycleObserver() {
        @Override public void onDestroy(@NonNull LifecycleOwner owner) {
          release();
          if (sounds != null) { sounds.release(); sounds = null; }
        }
      });
    }

    @NonNull @Override public Template onGetTemplate() {
      // Şablon en az bir düğme ister: küçük bir Ana ekran düğmesi konur (araç bunu yüzen düğme olarak çizer).
      ActionStrip actions = new ActionStrip.Builder()
          .addAction(button(R.drawable.nav_home_small, () -> { if (ui != null) ui.goHome(); }))
          .build();
      return new NavigationTemplate.Builder()
          .setActionStrip(actions)
          .setMapActionStrip(new ActionStrip.Builder().addAction(Action.PAN).build())
          .build();
    }

    private Action button(int icon, Runnable run) {
      return new Action.Builder()
          .setIcon(new CarIcon.Builder(IconCompat.createWithResource(getCarContext(), icon)).build())
          .setOnClickListener(run::run)
          .build();
    }

    @Override public void onSurfaceAvailable(@NonNull SurfaceContainer c) {
      if (c.getSurface() == null || c.getWidth() <= 0 || c.getHeight() <= 0) return;
      try {
        if (display != null && c.getWidth() == width && c.getHeight() == height && c.getDpi() == dpi
            && window != null && window.isShowing()) {
          display.setSurface(c.getSurface());
          ui.start();
          return;
        }
        release();
        width = c.getWidth();
        height = c.getHeight();
        dpi = c.getDpi();
        DisplayManager dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        display = dm.createVirtualDisplay("FarOsTamEkran", width, height, dpi, c.getSurface(),
            DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
        window = new Presentation(CarFullService.this, display.getDisplay(), R.style.CarFullTheme);
        ui = new CarUi(window.getContext());
        frame = new FrameLayout(window.getContext());
        frame.setBackgroundColor(0xFF000000);
        frame.addView(ui.build(), new FrameLayout.LayoutParams(-1, -1));
        window.setContentView(frame, new ViewGroup.LayoutParams(-1, -1));
        android.view.Window w = window.getWindow();
        if (w != null) {
          w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF000000));
          w.getDecorView().setPadding(0, 0, 0, 0);
          w.addFlags(android.view.WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
          w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
          w.addFlags(android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
              | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
              | android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }
        fitVisible();
        window.show();
      } catch (Throwable e) {
        android.util.Log.e("FarOs", "Tam ekran acilamadi", e);
        CarToast.makeText(getCarContext(), "Tam ekran hatası: " + e, CarToast.LENGTH_LONG).show();
      }
    }

    @Override public void onVisibleAreaChanged(@NonNull android.graphics.Rect area) {
      visible = new android.graphics.Rect(area);
      fitVisible();
    }

    /** Araç yan kartı uygulamanın üstüne açınca arayüz görünen genişliğe sığdırılır. */
    private void fitVisible() {
      if (frame == null || width <= 0) return;
      int left = 0, right = 0;
      // Küçük farklar (yüzen tuşlar) yok sayılır; yalnızca kart kadar büyük kapanmada daraltılır
      if (visible != null && visible.width() > 0 && width - visible.width() > width / 5) {
        left = Math.max(0, visible.left);
        right = Math.max(0, width - visible.right);
      }
      frame.setPadding(left, 0, right, 0);
    }

    @Override public void onSurfaceDestroyed(@NonNull SurfaceContainer c) {
      handler.removeCallbacks(dragEnd);
      handler.removeCallbacks(tapUp);
      dragging = false;
      tapping = false;
      if (ui != null) ui.stop();
      if (display != null) display.setSurface(null);
    }

    @Override public void onClick(float x, float y) {
      finishTap();      // önceki dokunuş bitmeden yenisi başlamasın
      endDrag();
      click();
      tapX = x;
      tapY = y;
      tapDown = SystemClock.uptimeMillis();
      tapping = true;
      touch(tapDown, MotionEvent.ACTION_DOWN, x, y);
      if (ui != null && ui.webTouch()) handler.postDelayed(tapUp, 70);   // WebView anlık bas-çek'i yok sayabiliyor
      else finishTap();   // klavye ve menüler anında tepki verir
    }

    private void finishTap() {
      handler.removeCallbacks(tapUp);
      if (!tapping) return;
      tapping = false;
      touch(tapDown, MotionEvent.ACTION_UP, tapX, tapY);
    }

    private void endDrag() {
      handler.removeCallbacks(dragEnd);
      dragEnd.run();
    }

    @Override public void onScroll(float dx, float dy) {
      finishTap();
      handler.removeCallbacks(dragEnd);
      if (!dragging) {
        dragging = true;
        dragX = width / 2f;
        dragY = height / 2f;
        int[] a = ui != null ? ui.dragAnchor() : null;
        if (a != null) { dragX = a[0]; dragY = a[1]; }
        dragStart = SystemClock.uptimeMillis();
        touch(dragStart, MotionEvent.ACTION_DOWN, dragX, dragY);
      }
      dragX -= dx;
      dragY -= dy;
      touch(dragStart, MotionEvent.ACTION_MOVE, dragX, dragY);
      handler.postDelayed(dragEnd, 250);
    }

    private long lastScaleTap;

    /** Hızlı üst üste iki dokunuşu araç "çift dokunma" (yakınlaştırma) sayıp tek olay yollar: klavyede ikinci tuş kaybolmasın diye
     *  klavye ve menülerde bunu bir dokunuş olarak işleriz. Çimdikleme (sürekli değişen ölçek) ve web sayfaları etkilenmez. */
    @Override public void onScale(float x, float y, float factor) {
      if (ui == null || ui.webTouch() || factor < 1.8f || factor > 2.2f) return;
      long now = SystemClock.uptimeMillis();
      if (now - lastScaleTap < 250) return;
      lastScaleTap = now;
      onClick(x, y);
    }

    @Override public void onFling(float vx, float vy) {
      endDrag();
      if (ui != null) ui.fling(vx, vy);
    }

    private void click() {
      if (sounds != null) sounds.play(clickId, 0.7f, 0.7f, 1, 0, 1f);
    }

    private void touch(long down, int action, float x, float y) {
      if (window == null || window.getWindow() == null) return;
      MotionEvent.PointerProperties p = new MotionEvent.PointerProperties();
      p.id = 0;
      p.toolType = MotionEvent.TOOL_TYPE_FINGER;
      MotionEvent.PointerCoords c = new MotionEvent.PointerCoords();
      c.x = x;
      c.y = y;
      c.pressure = action == MotionEvent.ACTION_UP ? 0f : 1f;
      c.size = 0.1f;
      MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1,
          new MotionEvent.PointerProperties[]{p}, new MotionEvent.PointerCoords[]{c},
          0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
      window.getWindow().getDecorView().dispatchTouchEvent(e);
      e.recycle();
    }

    private void release() {
      handler.removeCallbacks(dragEnd);
      handler.removeCallbacks(tapUp);
      dragging = false;
      tapping = false;
      if (ui != null) { ui.destroy(); ui = null; }
      if (window != null) { window.dismiss(); window = null; }
      if (display != null) { display.release(); display = null; }
    }
  }
}
