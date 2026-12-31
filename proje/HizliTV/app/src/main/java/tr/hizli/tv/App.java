package tr.hizli.tv;

public class App extends android.app.Application {
  @Override public void onCreate() {
    super.onCreate();
    KeepAlive.install(this);
  }
}
