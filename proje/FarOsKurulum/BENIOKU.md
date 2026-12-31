# FarOs Kurulum

FarOs Player'ı tek dokunuşla, Android Auto'da görünecek şekilde kuran uygulama.
KingInstaller (fcaronte/KingInstaller, GPL-3.0) kodu temel alınarak hazırlanmıştır;
bu kurulum uygulaması da GPL-3.0 lisanslıdır (LICENSE dosyası). İçine gömülen
FarOs Player ayrı bir programdır.

## Derleme (GitHub, telefondan)
Repo kökünde iki dosya durur: `proje.zip` (bu klasörler; imza anahtarı zip'te YOKTUR) ve
`.github/workflows/derle.yml`. proje.zip her güncellendiğinde GitHub:
1. HizliTV'yi derler, 2. APK'yı kurulum paketine koyar, 3. kurulum uygulamasını derler,
4. ikisini de Releases'e yükler. Sürüm numarası her derlemede otomatik artar.

İmza: `faros.jks` anahtarı repoda durmaz; base64 hali `KEYSTORE_B64`, şifresi `KEYSTORE_PASSWORD` secret'ı olarak repo ayarlarında durur.
Bu anahtarı ve şifreyi KAYBETMEYİN: farklı anahtarla imzalanan sürüm eskisinin üstüne kurulamaz.

## Derleme (bilgisayarda)
HizliTV'yi derleyin, APK'yı `FarOsKurulum/app/src/main/assets/app.apk` olarak kopyalayın,
FarOsKurulum'u derleyin. (KS_FILE / KS_PASS ortam değişkenleri yoksa debug imzası kullanılır.)

## Kullanıcı tarafı
1. FarOs Kurulum'u bir kere King Installer ile (ya da normal) kurar.
2. Açar, **YÜKLE**'ye basar, açılan sistem ekranında "Yükle"ye dokunur.
3. Uygulama sonucu kontrol eder:
   - ✅ ise Android Auto ayar adımlarını gösterir ("Bilinmeyen kaynaklar").
   - ❌ ise sıradaki yöntemi (Shizuku / Root / Normal) tek düğmeyle önerir,
     Shizuku gerekiyorsa indirme ve izin adımlarını gösterir.

Yöntem seçimi: Samsung → Normal; Shizuku hazırsa → Shizuku; Xiaomi + root → Root; aksi halde Normal.

## Güncelleme
GitHub her derlemede iki uygulamanın da sürümünü artırır. Kullanıcı yeni kurulum
uygulamasını indirip **GÜNCELLE**'ye basar; uygulama Android Auto'da kalmaya devam eder.

## Kaynak
Bu sürüm, osmanek93/manos-kurulum projesinden uyarlanmıştır (ad ve logo değiştirildi).
