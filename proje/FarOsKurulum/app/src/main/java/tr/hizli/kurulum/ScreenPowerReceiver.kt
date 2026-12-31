package tr.hizli.kurulum

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * FarOs Player'ın "Navigasyon" modu için ekran panelini kapatır/açar. Yalnızca aynı anahtarla imzalı uygulamalar
 * (FarOs Player) çağırabilir (imza izni); serbest komut çalıştırmaz, sadece bu iki işi yapar.
 * Sonuç: resultCode 1 = başarılı, 0 = Shizuku yok / izin yok / başarısız.
 */
class ScreenPowerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val on = when (intent.action) {
            ACTION_ON -> true
            ACTION_OFF -> false
            else -> return
        }
        val pending = goAsync()
        val app = context.applicationContext
        Thread {
            var ok = false
            try {
                // Süreç yeni açıldıysa Shizuku bağlantısı birkaç yüz ms içinde gelir
                var tries = 0
                while (!ShizukuUtils.ready() && tries < 10) { Thread.sleep(200); tries++ }
                ok = ShizukuUtils.setDisplayPower(app, on)
            } catch (_: Throwable) {
            }
            pending.setResultCode(if (ok) 1 else 0)
            pending.finish()
        }.start()
    }

    companion object {
        const val ACTION_ON = "tr.hizli.kurulum.SCREEN_ON"
        const val ACTION_OFF = "tr.hizli.kurulum.SCREEN_OFF"
    }
}
