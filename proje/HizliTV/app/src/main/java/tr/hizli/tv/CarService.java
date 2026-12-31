package tr.hizli.tv;

import com.google.android.apps.auto.sdk.CarActivity;
import com.google.android.apps.auto.sdk.CarActivityService;

/** Android Auto'nun bağlandığı servis. Araç ekranında HizliCarActivity açılır. */
public class CarService extends CarActivityService {
  @Override public Class<? extends CarActivity> getCarActivity() {
    return HizliCarActivity.class;
  }
}
