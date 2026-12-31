package tr.hizli.kurulum

import android.content.Context
import android.annotation.SuppressLint
import android.os.Build
import android.os.IBinder
import android.util.Log
import kotlin.system.exitProcess

class MyUserService : IMyUserService.Stub {

    constructor() : super()

    constructor(context: Context) : super() {
        Log.d("MyUserService", "MyUserService inizializzato con context: ${context.packageName}")
    }

    override fun execCommand(command: String) {
        try {
            val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
            val exitCode = process.waitFor()
            val out = process.inputStream.bufferedReader().readText().trim()
            val err = process.errorStream.bufferedReader().readText().trim()
            Log.d("MyUserService", "Exec command '$command' terminato con exitCode:$exitCode, out: '$out', err: '$err'")
        } catch (e: Exception) {
            Log.e("MyUserService", "Esecuzione comando fallita: $command", e)
        } catch (t: Throwable) {
            Log.e("MyUserService", "Throwable in execCommand", t)
        }
    }

    override fun setInstaller(packageName: String, installerPackageName: String) {
        val target = if (installerPackageName.isNotBlank()) installerPackageName else "com.android.vending"

        val commands = listOf(
            "cmd package set-installer-package --user 0 $packageName $target",
            "cmd package set-installer --user 0 $packageName $target",
            "pm set-installer $packageName $target"
        )

        var executed = false
        for (cmd in commands) {
            try {
                Log.d("MyUserService", "Tentativo esecuzione comando installer: $cmd")
                val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
                val exitCode = process.waitFor()
                val out = process.inputStream.bufferedReader().readText().trim()
                val err = process.errorStream.bufferedReader().readText().trim()
                Log.d("MyUserService", "Comando [$cmd] -> Exit:$exitCode, Out: '$out', Err: '$err'")
                if (exitCode == 0) {
                    executed = true
                    break
                }
            } catch (e: Exception) {
                Log.w("MyUserService", "Tentativo fallito per [$cmd]: ${e.message}")
            }
        }

        if (!executed) {
            Log.e("MyUserService", "Tutti i tentativi di impostare l'installer per $packageName sono falliti")
        }
    }

    /**
     * Ekran panelini kapatır/açar (scrcpy'nin --turn-screen-off yöntemi): telefon uyanık kalır, yalnızca panel söner;
     * ekran yakalama ve Yandex çalışmaya devam eder. Shell kimliği gerekir (Shizuku UserService).
     */
    override fun setDisplayPower(on: Boolean): Boolean {
        val mode = if (on) 2 else 0   // POWER_MODE_NORMAL = 2, POWER_MODE_OFF = 0
        try {
            try { org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("L") } catch (_: Throwable) {}
            val sc = Class.forName("android.view.SurfaceControl")
            val set = sc.getMethod("setDisplayPowerMode", IBinder::class.java, Int::class.javaPrimitiveType)
            val tokens = displayTokens(sc)
            if (tokens.isEmpty()) throw IllegalStateException("ekran bulunamadı")
            for (t in tokens) set.invoke(null, t, mode)
            Log.d("MyUserService", "Ekran paneli ${if (on) "açıldı" else "kapatıldı"} (SurfaceControl)")
            return true
        } catch (t: Throwable) {
            Log.w("MyUserService", "SurfaceControl yöntemi başarısız, komut deneniyor", t)
        }
        // Yedek: bazı Android sürümlerinde "cmd display power-off/power-on"
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("sh", "-c", "cmd display power-${if (on) "on" else "off"} 0"))
            val code = p.waitFor()
            val out = (p.inputStream.bufferedReader().readText() + p.errorStream.bufferedReader().readText()).lowercase()
            code == 0 && !out.contains("unknown") && !out.contains("not found") && !out.contains("error")
        } catch (t: Throwable) {
            Log.e("MyUserService", "Ekran komutu başarısız", t); false
        }
    }

    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun displayTokens(sc: Class<*>): List<IBinder> {
        val out = ArrayList<IBinder>()
        val holder: Class<*> = if (Build.VERSION.SDK_INT >= 34) loadDisplayControl() else sc
        try {
            val ids = holder.getMethod("getPhysicalDisplayIds").invoke(null) as LongArray
            val get = holder.getMethod("getPhysicalDisplayToken", Long::class.javaPrimitiveType)
            for (id in ids) (get.invoke(null, id) as? IBinder)?.let { out.add(it) }
        } catch (t: Throwable) {
            Log.w("MyUserService", "Fiziksel ekranlar alınamadı, dahili ekran deneniyor", t)
        }
        if (out.isEmpty()) {
            try { (sc.getMethod("getInternalDisplayToken").invoke(null) as? IBinder)?.let { out.add(it) } } catch (_: Throwable) {}
        }
        return out
    }

    /** Android 14+: ekran kontrolü services.jar içindeki DisplayControl sınıfına taşındı (scrcpy ile aynı yöntem). */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun loadDisplayControl(): Class<*> {
        val factory = Class.forName("com.android.internal.os.ClassLoaderFactory")
        val create = factory.getDeclaredMethod("createClassLoader", String::class.java, String::class.java, String::class.java,
            ClassLoader::class.java, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, String::class.java)
        val loader = create.invoke(null, "/system/framework/services.jar", null, null, ClassLoader.getSystemClassLoader(), 0, true, null) as ClassLoader
        val cls = loader.loadClass("com.android.server.display.DisplayControl")
        val load = Runtime::class.java.getDeclaredMethod("loadLibrary0", Class::class.java, String::class.java)
        load.isAccessible = true
        load.invoke(Runtime.getRuntime(), cls, "android_servers")
        return cls
    }

    override fun destroy() {
        Log.d("MyUserService", "destroy richiesto")
        try {
            exitProcess(0)
        } catch (_: Throwable) {}
    }
}
