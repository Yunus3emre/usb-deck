# USB Deck

**Eski Android tabletini, USB üzerinden çalışan bir Windows kontrol paneline dönüştür.**

USB Deck; bilgisayarın sesini ayarlamak, uygulama açmak, medya oynatmayı yönetmek ve sistem kullanımını izlemek için tasarlanmış sade bir tablet uygulamasıdır. Kablosuz ağ, root veya ücretli bir servis gerektirmez. Android uygulaması ile Windows yardımcısı USB kablosu üzerinden haberleşir.

Android **4.4 ve üzerini** hedefler. Proje, **Vestel e-tab 5 / Android 4.4.2** üzerinde geliştirilmiştir. Diğer cihazlarda USB sürücüsü ve üreticinin Android sürümüne göre farklılıklar olabilir.

![USB Deck — Kısayollar ekranı](docs/images/shortcuts.png)

## Neler yapabilir?

| Sayfa | İşlev |
| --- | --- |
| **Favoriler** | En sık kullanılan en fazla 8 işlemi, uygulamayı veya ses çıkışını tek sayfada toplar. |
| **Ses** | Ana sesi ayarlar; hoparlör ve varsayılan iletişim mikrofonunu kapatır/açar. Ses düğmelerine basılı tutulabilir. |
| **Medya** | Önceki parça, oynat/duraklat ve sonraki parça komutlarını gönderir. |
| **Kısayollar** | Kopyala, yapıştır, geri al ve ekran alıntısı komutlarını bilgisayardaki etkin pencereye uygular. |
| **Uygulamalar** | Tarayıcı, Dosya Gezgini ve eklediğin uygulama/oyun kısayollarını ikonlarıyla gösterir ve açar. |
| **Mikser** | Ses oturumu açmış uygulamaların sesini ayrı ayrı ayarlar veya susturur. |
| **Çıkış** | Windows'un varsayılan ses çıkışını değiştirir. |
| **Pano** | Metin pano geçmişini gösterir; seçilen metni bilgisayardaki etkin yazı alanına yapıştırır. |
| **Durum** | İşlemci, RAM, GPU yükü ve sistem diskinin etkinliğini gösterir. |

Durum ekranındaki disk yüzdesi **doluluk değil, anlık etkinliktir**. Sıcaklık, oyun FPS'i ve internet trafik kartları bu sürümde yer almaz.

## Gereksinimler

- Windows 10 veya Windows 11; Windows PowerShell **5.1** ve .NET Framework **4.8** önerilir. Yardımcı Windows API'lerini kullandığından macOS/Linux bilgisayarlar desteklenmez.
- Android 4.4+ tablet/telefon ve veri aktarabilen USB kablosu. Arayüz yatay tablet ekranına göre tasarlanmıştır.
- [Android SDK Platform-Tools / ADB](https://developer.android.com/tools/releases/platform-tools).
- Tablette geliştirici seçenekleri ve **USB hata ayıklama** açık olmalıdır. Windows'ta cihazın USB sürücüsü gerekebilir.

Hazır APK'yı kullanmak için Android Studio veya Java yüklemek gerekmez.

## Kurulum

### 1. Projeyi indir

GitHub'daki **Code → Download ZIP** seçeneğini kullanıp arşivi bir klasöre çıkar veya:

```powershell
git clone https://github.com/Yunus3emre/usb-deck.git
cd usb-deck
```

`windows` klasörünün içindeki dosyaları birlikte tut. Yardımcı bunları aynı klasörden yükler.

### 2. ADB'yi hazırla ve tableti bağla

Platform-Tools'u çıkar ve `adb.exe` dosyasının bulunduğu klasörü Windows `PATH` değişkenine ekle. Android SDK standart `%LOCALAPPDATA%\Android\Sdk` konumundaysa yardımcı ADB'yi otomatik bulur.

Tableti USB ile bağla, ekrandaki hata ayıklama iznini onayla ve kontrol et:

```powershell
adb devices
```

Cihazın yanında `device` yazmalıdır. `unauthorized` görünüyorsa tablet ekranındaki bilgisayara güvenme isteğini onayla.

### 3. Android uygulamasını kur

Hazır imzalı uygulama: **[downloads/USB-Ses.apk](downloads/USB-Ses.apk)**.

Projenin kök klasöründe:

```powershell
adb install -r .\downloads\USB-Ses.apk
```

APK'yı tablete aktarıp dosya yöneticisinden de kurabilirsin; bu yöntemde Android'in bilinmeyen kaynaklardan uygulama kurma izni gerekir.

### 4. Windows yardımcısını başlat

1. Tablette **USB Deck** uygulamasını aç.
2. Bilgisayarda **`windows\Baslat.vbs`** dosyasına çift tıkla.
3. Tablette **USB bağlı** göstergesini bekle.

Yardımcı arka planda PowerShell olarak çalışır. Bilgisayar yeniden başlatıldığında tekrar başlatılmalıdır; otomatik başlangıç veya Windows hizmeti kurulmaz.

Durdurmak için:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\windows\Durdur.ps1
```

Başlatma sorunlarını görmek veya VBS kullanmadan çalıştırmak için:

```powershell
powershell.exe -NoProfile -STA -ExecutionPolicy Bypass -File .\windows\Bridge.ps1
```

### Birden fazla Android cihazı varsa

Yardımcı tek yetkilendirilmiş cihazı otomatik seçer. Birden fazla cihaz veya emülatör bağlıysa yanlış cihaza bağlanmamak için seçim bekler:

```powershell
adb devices
powershell.exe -NoProfile -STA -ExecutionPolicy Bypass -File .\windows\Bridge.ps1 -Serial CIHAZ_SERI_NUMARASI
```

Alternatif olarak `USB_DECK_SERIAL` kullanıcı ortam değişkenini ayarlayarak `Baslat.vbs` ile de belirli cihazı seçebilirsin.

## Uygulama ve oyun ekleme

1. Tablette **Uygulamalar → Uygulamaları düzenle** düğmesine dokun veya bilgisayarda `windows\Uygulamalar.vbs` dosyasını aç.
2. Açılan Windows penceresinde **Ekle** ile `.exe`, `.lnk` veya `.url` dosyasını seç.
3. Adını ve sırasını düzenle; istersen PNG/ICO simgesi seç.
4. **Kaydet** düğmesine bas. Liste tablette yenilenir.

Steam ve diğer oyunlar için mevcut masaüstü/Başlat menüsü kısayolunu seçmek, oyunun başlatma parametrelerini korur. En fazla 48 özel uygulama eklenebilir. Kişisel liste `windows/Applications.json` içinde saklanır ve Git'e dahil edilmez. İlk açılışta tarayıcı, Dosyalar, Not Defteri ve Hesap Makinesi yer alır.

## Nasıl çalışıyor?

```mermaid
flowchart LR
    T[Android USB Deck] <-->|USB / ADB port yönlendirme| B[Windows Bridge.ps1]
    B --> A[Windows ses API'leri]
    B --> K[Medya ve klavye komutları]
    B --> P[Pano ve uygulama kısayolları]
    B --> S[Sistem kullanım sayaçları]
```

Android uygulaması yalnızca `127.0.0.1:18765` üzerinde bir TCP sunucusu açar. Windows yardımcısı `adb forward tcp:18765 tcp:18765` ile bu porta ulaşır; durum bilgilerini JSON olarak gönderir ve tabletin seçtiği komutu alır. Bağlantı kesilince kontroller pasifleşir; yardımcı yeniden bağlanmayı dener.

Ses işlemleri Windows Core Audio üzerinden, diğer işlemler tanımlı komutlar üzerinden gerçekleştirilir. Tablet arayüzünden serbest PowerShell komutu çalıştırma alanı yoktur. Uygulama açıkken tablet ekranı açık tutulur. Favoriler ve son sayfa seçimi tablette saklanır.

## Pano ve kullanım notları

- Önce bilgisayardaki hedef yazı alanına tıkla, sonra tablette pano kaydını seç. Seçilen metin panoya alınır ve **Ctrl+V** gönderilir; Enter gönderilmez.
- Yalnızca metin desteklenir. Son 50 farklı metin bellekte tutulur; pano içeriği dosyaya veya uygulama günlüğüne yazılmaz. Önizlemeler yalnızca Pano sayfası açıkken gönderilir.
- Windows pano geçmişi kapalıysa veya API erişilemiyorsa mevcut metin ve yardımcı açıkken kopyalanan yeni metinler gösterilebilir. **Kaldır**, Windows geçmişini değil USB Deck'in bellekteki listesini temizler.
- Mikrofon düğmesi Windows'un varsayılan iletişim mikrofonunu etkiler. Discord/oyun içinde farklı mikrofon seçilmişse o aygıtın durumu değişmeyebilir.
- Mikserde görünmesi için uygulamanın ses oturumu açması gerekir. Ses çıkışı değişimi, kendi çıkışı sabitlenmiş uygulamalara uygulanmayabilir.
- GPU kullanımının görünmesi Windows sayaç desteğine bağlıdır. Veri alınamıyorsa yüzde yerine çizgi gösterilir.
- Klavye kısayolları etkin pencereye gider. Yönetici yetkili pencereler normal yetkili yardımcının tuşlarını kabul etmeyebilir.
- USB hata ayıklamayı yalnızca güvendiğin bilgisayarlara yetkilendir. Pano ekranında özel metinler görünebilir. Bağlantı yerel ADB tüneline dayanır; uygulamanın ayrıca oturum açma veya kendi şifreleme katmanı yoktur.

## Kaynak koddan derleme

### Android

Kaynaklar `android/` içindedir. Gradle kullanılmaz; derleme betiği Android SDK araçlarını doğrudan çağırır.

- Android SDK Platform **35**
- Android SDK Build-Tools **36.0.0**
- Java JDK / Android Studio'nun JBR çalışma ortamı
- Kendi APK imzalama anahtarın

Anahtarı bir kez oluştur (parola etkileşimli sorulur):

```powershell
keytool -genkeypair -keystore usb-deck.keystore -alias usb-deck -keyalg RSA -keysize 2048 -validity 10000
```

PowerShell oturumunda anahtar parolasını alıp derle:

```powershell
$secret = Read-Host 'Keystore parolası' -AsSecureString
$env:USB_DECK_STORE_PASSWORD = [System.Net.NetworkCredential]::new('', $secret).Password
try {
    .\android\Build.ps1 -SigningKey .\usb-deck.keystore
} finally {
    Remove-Item Env:USB_DECK_STORE_PASSWORD -ErrorAction SilentlyContinue
}
```

Anahtar parolası depo parolasından farklıysa `USB_DECK_KEY_PASSWORD` değişkenini de ayarla. SDK ve Java yollarını `-SdkPath` ve `-JavaHome` ile değiştirebilirsin; betik `ANDROID_HOME`, `ANDROID_SDK_ROOT` ve `JAVA_HOME` değişkenlerini destekler. Çıktı `downloads/USB-Ses.apk`, ara dosyalar `.build/` altındadır.

**Orijinal imza anahtarı bu depoda bulunmaz.** Kendi anahtarınla derlediğin APK, farklı anahtarla imzalanmış kurulumun üstüne yüklenemez. Bu durumda önce eski uygulamayı kaldırman gerekir; tabletteki favoriler ve uygulama ayarları silinir. Sonraki kendi sürümlerinde aynı anahtarı kullan.

### Windows uygulama düzenleyicisi

Hazır `windows/Uygulamalar.exe` yalnızca uygulama kısayollarını düzenleyen penceredir. Arka plan bağlantısı `Bridge.ps1` ile yürütülür. Düzenleyiciyi yeniden derlemek için:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\windows\Build-Windows.ps1
```

Windows yardımcısının PowerShell/C# kaynaklarını değiştirdikten sonra `Durdur.ps1` ve `Baslat.vbs` ile yeniden başlatmak yeterlidir. Android arayüzünü değiştirirsen APK'yı yeniden derleyip yüklemelisin.

## Dosya yapısı

```text
android/                 Android uygulaması ve APK derleme betiği
windows/                 PowerShell bağlantı yardımcısı ve Windows C# kaynakları
downloads/USB-Ses.apk     Hazır imzalı Android uygulaması
docs/images/             Arayüz önizlemesi
README.md                Kurulum, kullanım ve geliştirme bilgileri
```

## Sorun giderme

| Sorun | Kontrol |
| --- | --- |
| `adb` bulunamadı | Platform-Tools klasörünü `PATH` değişkenine ekle; yeni bir terminal aç. |
| Cihaz listede yok | Veri kablosunu, USB hata ayıklamayı ve cihazın Windows sürücüsünü kontrol et. |
| `unauthorized` / `offline` | Tableti aç, izin isteğini onayla; gerekirse USB bağlantısını yeniden kur. |
| USB bağlı görünmüyor | Tablette uygulama açık olmalı; `Bridge.ps1` çalışmalı. Birden fazla cihaz varsa `-Serial` kullan. |
| ADB sunucusu başlamıyor | Terminalde `adb kill-server` ardından `adb start-server` çalıştır. |
| Yardımcı hemen kapanıyor | Konsoldan `Bridge.ps1` başlat; `windows/bridge.log` dosyasındaki son hatayı kontrol et. |
| Uygulama düzenleyicisi açılmıyor | `Build-Windows.ps1` ile yeniden derle; `Uygulamalar.exe` diğer Windows dosyalarıyla aynı klasörde olmalı. |
| APK güncellemesi reddediliyor | İmza anahtarı uyumunu kontrol et; farklı imzalı APK'lar birbirinin üzerine kurulamaz. |

Proje kişisel kullanım için geliştirilmiş bir araçtır; mevcut arayüz sürümü **7.0**'dır. Hata bildirirken Android/Windows sürümünü ve sorunu tekrarlama adımlarını ekleyebilirsin. Günlük veya ekran görüntüsü paylaşmadan önce pano metinlerini ve kişisel dosya yollarını temizle.
