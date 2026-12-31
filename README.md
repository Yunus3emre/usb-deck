# USB Deck

**Eski Android tabletini USB'den, telefonunu Wi-Fi'dan çalışan bir Windows kontrol paneline dönüştür.**

USB Deck; bilgisayarın sesini ayarlamak, uygulama açmak, medya oynatmayı yönetmek ve sistem kullanımını izlemek için tasarlanmış sade bir tablet ve telefon uygulamasıdır. Root veya ücretli bir servis gerektirmez. Android uygulaması ile Windows yardımcısı USB kablosu veya aynı yerel ağ üzerinden haberleşir. İkisi birlikte kullanılabilir: tablet kabloda dururken telefon Wi-Fi'dan komut gönderebilir.

Android **4.4 ve üzerini** hedefler. Proje, **Vestel e-tab 5 / Android 4.4.2** üzerinde geliştirilmiştir. Diğer cihazlarda USB sürücüsü ve üreticinin Android sürümüne göre farklılıklar olabilir.

![USB Deck — Kısayollar ekranı](docs/images/shortcuts.png)

## Neler yapabilir?

| Sayfa | İşlev |
| --- | --- |
| **Ana sayfa** | Uygulama bu sayfayla açılır. Çalan parçayı (kapak, ad, sanatçı, ilerleme, önceki/oynat/sonraki), ses seviyesini ve hoparlör/mikrofon açma-kapama düğmelerini, işlemci, ekran kartı (kullanılan video belleğiyle), RAM ve disk etkinliği yüzdesini (diskin doluluk oranıyla birlikte) ve ağ hızını tek ekranda gösterir. Yük %75 üstünde sarı, %90 üstünde kırmızı görünür. Ekran alıntısı, Görev Yöneticisi, bilgisayarı kilitleme ve ses çıkışı için hızlı düğmeler vardır. Çalan parça bilgisi Spotify, tarayıcılar ve Windows'a medya bilgisini bildiren diğer oynatıcılarla çalışır (Windows 10 1809 ve üzeri). |
| **Ses** | Bütün ses ayarları tek sayfada: ana ses (düğmelere basılı tutulabilir), hoparlör ve varsayılan iletişim mikrofonunu kapatıp açma, Windows'un varsayılan ses çıkışını seçme ve ses çıkaran her uygulamanın sesini ayrı ayarlama veya susturma. Uygulamalar ikonları ve okunur adlarıyla ("chrome" yerine "Google Chrome") listelenir. |
| **Kısayollar** | Üstte kopyala, yapıştır, geri al, ekran alıntısı ve **kendi tanımladığın tuş kısayolları ve makrolar** bilgisayardaki etkin pencereye uygulanır. Altında tarayıcı, Dosya Gezgini ve eklediğin uygulama/oyun kısayolları ikonlarıyla durur; **Ekle** kutusu bilgisayardaki düzenleyiciyi açar. |
| **Pano** | Metin pano geçmişini gösterir; seçilen metni bilgisayardaki etkin yazı alanına yapıştırır. Sık kullandığın metinleri sabitleyebilirsin. Parola, parola içeren komut, erişim anahtarı veya kart numarasına benzeyen metinler otomatik gizlenir; göz düğmesiyle her metni gizleyip gösterebilirsin. |

Her sayfada üst satırda mikrofonun durumu görünür (yeşil açık, kırmızı kapalı; dokununca değişir). Sol alttaki **Güç** düğmesi bilgisayarı kilitler, uyku moduna alır, yeniden başlatır veya kapatır. Kilit dışındakiler bir kez daha onay ister; yeniden başlatma ve kapatma 20 saniye sonra gerçekleşir ve bu sürede başlıktaki kırmızı düğmeyle iptal edilebilir. Başlıktaki saate dokunmak veya tablete 10 dakika dokunmamak **saat modunu** açar: karartılmış ekranda büyük saat, tarih ve çalan parça. Ekrana dokununca kapanır; bu dokunuş altındaki düğmelere geçmez.

Ana sayfadaki disk yüzdesi **doluluk değil, anlık etkinliktir**; doluluk oranı kutunun altında yazar. Sıcaklık ve oyun FPS'i bu sürümde gösterilmez.

## Gereksinimler

- Windows 10 veya Windows 11; Windows PowerShell **5.1** ve .NET Framework **4.8** önerilir. Yardımcı Windows API'lerini kullandığından macOS/Linux bilgisayarlar desteklenmez.
- Android 4.4+ tablet/telefon ve veri aktarabilen USB kablosu. Tablette arayüz yataydır; telefonda dikey, sekmeler alttadır. Yalnızca Wi-Fi kullanacaksan kablo ve USB hata ayıklama gerekmez.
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

1. Bilgisayarda **`windows\Baslat.vbs`** dosyasına çift tıkla.
2. Tablet USB ile bağlandığında yardımcı **USB Deck** uygulamasını kendisi açar ve tabletin ekranını uyandırır. Uygulama her bağlanmada bir kez açılır; sonra kapatırsan tablet çıkarılıp yeniden takılana kadar tekrar açılmaz.
3. Tablette **USB bağlı** göstergesini bekle.

### 5. Telefonu Wi-Fi ile bağla (isteğe bağlı)

1. `downloads/USB-Ses.apk` dosyasını telefona gönderip kur.
2. Telefonu bilgisayarla **aynı ağa** bağla. Bilgisayar modeme kabloyla (Ethernet) bağlı olabilir.
3. Telefonda USB Deck'i aç ve **Eşleştirme kodunu göster**'e dokun.
4. Bilgisayarda saatin yanındaki USB Deck simgesine sağ tıkla, **Telefon veya tablet ekle (Wi-Fi)…** seçeneğini aç ve kodu yaz.

Eşleştirme bir kez yapılır; sonra uygulamayı telefonda açman yeterlidir, birkaç saniyede bağlanır.

- Telefon ve tablet **aynı anda** bağlı kalabilir. En fazla 8 cihaz hatırlanır; aynı simgedeki **Wi-Fi cihazları** listesinden kaldırabilirsin.
- USB ile bağlanan tablet de listeye kendiliğinden eklenir: aynı ağdaysa kablo çıkınca Wi-Fi'a geçer, kablo takılınca USB'ye döner.
- Uygulama ağı yalnızca **ekranda açıkken** dinler. Başka uygulamaya geçince veya ekran kilitlenince bağlantı kapanır.
- Windows Güvenlik Duvarı'nda izin açmak gerekmez, çünkü bağlantıyı hep bilgisayar kurar.
- Misafir ağları ve "istemci yalıtımı" (AP isolation) açık ağlar cihazların birbirini görmesini engeller; orada çalışmaz.

### Yardımcı ve sistem tepsisi

Yardımcı arka planda PowerShell olarak çalışır ve Windows'un sistem tepsisinde (saatin yanındaki simgeler) bir tablet simgesi gösterir: yeşil nokta bağlı, gri nokta bekliyor demektir. Simgeye sağ tıklayınca:

- bağlantı durumunu görebilir,
- Wi-Fi ile **telefon veya tablet ekleyebilir**, eklediklerini kaldırabilir,
- **Uygulamaları düzenle**, **Kısayol tuşlarını düzenle** ve **Günlüğü aç** seçeneklerini kullanabilir,
- **Windows açılınca başlat** ile yardımcının oturum açtığında kendiliğinden başlamasını açıp kapatabilir (Başlangıç klasörüne `USB Deck` kısayolu ekler veya siler),
- **Çıkış** ile yardımcıyı kapatabilirsin.

Proje klasörünü taşırsan **Windows açılınca başlat** seçeneğini kapatıp yeniden aç; kısayol eski konumu gösterir. Ekran kilidi PIN veya desenle korunuyorsa uygulama kilit ekranının üstünde açılır, kilit kaldırılmaz.

Durdurmak için (önce yardımcıdan kendisinin kapanmasını ister, kapanmazsa zorla durdurur):

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\windows\Durdur.ps1
```

Başlatma sorunlarını görmek veya VBS kullanmadan çalıştırmak için:

```powershell
powershell.exe -NoProfile -STA -ExecutionPolicy Bypass -File .\windows\Bridge.ps1
```

### Birden fazla Android cihazı varsa

Bu bölüm yalnızca USB içindir. Yardımcı tek yetkilendirilmiş cihazı otomatik seçer. Birden fazla cihaz veya emülatör bağlıysa yanlış cihaza bağlanmamak için seçim bekler:

```powershell
adb devices
powershell.exe -NoProfile -STA -ExecutionPolicy Bypass -File .\windows\Bridge.ps1 -Serial CIHAZ_SERI_NUMARASI
```

Alternatif olarak `USB_DECK_SERIAL` kullanıcı ortam değişkenini ayarlayarak `Baslat.vbs` ile de belirli cihazı seçebilirsin.

## Uygulama ve oyun ekleme

1. Tablette **Kısayollar → Uygulamaları düzenle** düğmesine (veya **Ekle** kutusuna) dokun veya bilgisayarda `windows\Uygulamalar.vbs` dosyasını aç.
2. Açılan Windows penceresinde **Ekle** ile `.exe`, `.lnk` veya `.url` dosyasını seç.
3. Adını ve sırasını düzenle; istersen PNG/ICO simgesi seç.
4. **Kaydet** düğmesine bas. Liste tablette yenilenir.

Steam ve diğer oyunlar için mevcut masaüstü/Başlat menüsü kısayolunu seçmek, oyunun başlatma parametrelerini korur. En fazla 48 özel uygulama eklenebilir. Kişisel liste `windows/Applications.json` içinde saklanır ve Git'e dahil edilmez. İlk açılışta tarayıcı, Dosyalar, Not Defteri ve Hesap Makinesi yer alır.

## Kendi kısayolların ve makrolar

1. Tablette **Kısayollar → Kısayol ekle** kutusuna dokun veya sistem tepsisindeki simgeden **Kısayol tuşlarını düzenle**'yi seç.
2. **Yeni** ile bir kısayol oluştur ve adını yaz.
3. Adım ekle: **Tuş** kutusuna tıklayıp kombinasyona bas (Ctrl, Shift ve Alt kendiliğinden işaretlenir; Win'i elle işaretle), **Metin** ile yazılacak bir metin veya **Bekle** ile milisaniye cinsinden bir bekleme ekle.
4. **Kaydet** düğmesine bas; tablet birkaç saniye içinde güncellenir.

Tek adımlı kısayol tablette tuş kombinasyonuyla (ör. `Ctrl + Shift + Esc`), çok adımlı olan "Makro · 3 adım" olarak görünür. En fazla 30 kısayol ve kısayol başına 20 adım eklenebilir; tek bekleme en fazla 5 saniye, beklemelerin toplamı en fazla 15 saniye olabilir. Bir makro çalışırken ikincisi başlatılmaz. Liste `windows/Kisayollar.json` içinde **düz metin** olarak saklanır ve Git'e dahil edilmez; metin adımlarına parola yazma.

## Nasıl çalışıyor?

```mermaid
flowchart LR
    T[Android USB Deck] <-->|USB / ADB port yönlendirme| B[Windows Bridge.ps1]
    T <-->|Wi-Fi / şifreli TCP| B
    B --> A[Windows ses API'leri]
    B --> K[Medya ve klavye komutları]
    B --> P[Pano ve uygulama kısayolları]
    B --> S[Sistem kullanım sayaçları]
```

**USB:** Android uygulaması `127.0.0.1:18765` üzerinde yalnızca tabletin içinden erişilen bir TCP sunucusu açar. Windows yardımcısı `adb forward tcp:18765 tcp:18765` ile bu porta ulaşır; durum bilgilerini JSON olarak gönderir ve tabletin seçtiği komutu alır. Bağlantı kesilince kontroller pasifleşir; yardımcı yeniden bağlanmayı dener.

Tabletteki bu port tabletteki diğer uygulamalara da açık olduğundan, iki taraf her bağlantıda önce birbirini doğrular:

1. Tablet uygulaması ilk açılışta rastgele bir **USB anahtarı** üretir ve yalnızca kendisi saklar.
2. Yardımcı bu anahtarı `adb shell content query --uri content://local.usbses.usb/key` ile okur. Anahtarı sunan bölüm Android'in `DUMP` izniyle korunur; bu izin ADB kabuğunda vardır, tablete kurulan uygulamalara verilemez.
3. Anahtarın kendisi bağlantıdan hiç geçmez. Her iki taraf da yeni üretilen rastgele değerlerin HMAC-SHA256 imzasıyla anahtarı bildiğini kanıtlar.
4. Yardımcı, karşı taraf doğrulanmadan durum bilgisi veya pano önizlemesi göndermez.

**Wi-Fi:** Uygulama ekrandayken TCP `18766` portunda yerel ağdan gelen bağlantıyı da kabul eder.

1. Eşleştirme kodu 80 bitlik rastgele bir değerdir ve anahtar ondan üretilir. Kod bilgisayara elle yazılır (veya anahtar USB'den okunur); ağdan hiç geçmez. Bilgisayarda Windows hesabına bağlı şifrelemeyle (DPAPI) `%LOCALAPPDATA%\UsbDeck\wifi-devices.dat` içinde saklanır.
2. Yardımcı, cihazı önce son bilinen adresinde, sonra UDP `18766` yayınıyla ağda arar. Cihaz yalnızca anahtarı bilen aramaya cevap verir.
3. İki taraf USB'deki gibi birbirini doğrular. Sonrasında **bütün trafik şifrelenir** (AES-256-CBC + HMAC-SHA256, her bağlantıda yeni oturum anahtarları). Değiştirilen veya tekrar gönderilen veri bağlantıyı kapatır.

Her cihaz ayrı bir iş parçacığında beklenir; telefonun ağı kesilince tablet etkilenmez. Kodu gören biri aynı ağdan telefonun yerine geçebilir, bu yüzden kodu paylaşma.

Sürüm 7.1'den itibaren tablet uygulaması ve Windows yardımcısı **birlikte güncellenmelidir**; 7.0 ile 7.1 birbirine bağlanmaz. Wi-Fi için iki tarafta da 8.0 gerekir.

Ses işlemleri Windows Core Audio üzerinden, diğer işlemler tanımlı komutlar üzerinden gerçekleştirilir. Tablet arayüzünden serbest PowerShell komutu çalıştırma alanı yoktur. Uygulama açıkken tablet ekranı açık tutulur. Uygulama her açılışta Ana sayfa ile başlar.

## Pano ve kullanım notları

- Önce bilgisayardaki hedef yazı alanına tıkla, sonra tablette pano kaydını seç. Seçilen metin panoya alınır ve **Ctrl+V** gönderilir; Enter gönderilmez.
- Yalnızca metin desteklenir. Son 50 farklı metin bellekte tutulur; pano içeriği uygulama günlüğüne yazılmaz. Yalnızca **sabitlediğin** metinler (en fazla 20) yeniden başlatmadan sonra da kalsın diye `%LOCALAPPDATA%\UsbDeck\clipboard-pins.dat` dosyasında, Windows hesabına bağlı şifreleme (DPAPI) ile saklanır. Önizlemeler yalnızca Pano sayfası açıkken gönderilir; gizli metinlerin önizlemesi tablete hiç gönderilmez, metin yalnızca bilgisayarda yapıştırılır. Otomatik gizleme bir tahmindir: her parolayı yakalayamaz, bu yüzden hassas bir metni göz düğmesiyle kendin de gizleyebilirsin.
- Windows pano geçmişi kapalıysa veya API erişilemiyorsa mevcut metin ve yardımcı açıkken kopyalanan yeni metinler gösterilebilir. Çöp kutusu düğmesi, Windows geçmişini değil USB Deck'in bellekteki listesini temizler.
- Mikrofon düğmesi Windows'un varsayılan iletişim mikrofonunu etkiler. Discord/oyun içinde farklı mikrofon seçilmişse o aygıtın durumu değişmeyebilir.
- **Ses** sayfasındaki uygulama listesinde görünmesi için uygulamanın ses oturumu açması gerekir. Ses çıkışı değişimi, kendi çıkışı sabitlenmiş uygulamalara uygulanmayabilir.
- Ekran kartı kullanımının görünmesi Windows sayaç desteğine bağlıdır. Veri alınamıyorsa yüzde yerine çizgi gösterilir. Birden fazla ekran kartı varsa en yoğun çalışanın yüzdesi gösterilir.
- Uyku, bilgisayarda hazırda bekletme açıksa Windows ayarına göre hazırda bekletmeye de geçebilir. Yeniden başlatma ve kapatma `shutdown.exe` ile istenir; Windows'un kendi uyarısı da görünür.
- Klavye kısayolları etkin pencereye gider. Yönetici yetkili pencereler normal yetkili yardımcının tuşlarını kabul etmeyebilir.
- USB hata ayıklamayı yalnızca güvendiğin bilgisayarlara yetkilendir. Pano ekranında özel metinler görünebilir. Bağlantı yerel ADB tüneline ve iki tarafın USB anahtarıyla karşılıklı doğrulamasına dayanır. USB trafiği ayrıca şifrelenmez (kablodan çıkmaz), Wi-Fi trafiği şifrelenir. ADB'ye erişebilen bir bilgisayar programı anahtarı da okuyabilir.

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

Derle:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\android\Build-Signed.ps1 -SigningKey .\usb-deck.keystore
```

İlk çalıştırmada parola sorulur ve anahtar dosyasıyla doğrulanır. İstersen parola, anahtarın yanına `usb-deck.keystore.password` adıyla Windows DPAPI ile şifrelenmiş olarak kaydedilir. Bu dosyayı yalnızca senin Windows hesabın, yalnızca bu bilgisayarda çözebilir; sonraki derlemelerde parola sorulmaz. Parolayı ayrıca bir parola yöneticisinde sakla: Windows yeniden kurulursa şifreli dosya açılamaz. Parolayı hiçbir betiğe veya komut satırına açık yazma.

Parolayı kaydetmeden derlemek için `USB_DECK_STORE_PASSWORD` ortam değişkenini kendin ayarlayıp doğrudan `.\android\Build.ps1 -SigningKey …` çalıştırabilirsin. Anahtar parolası depo parolasından farklıysa `USB_DECK_KEY_PASSWORD` değişkenini de ayarla. SDK ve Java yollarını `-SdkPath` ve `-JavaHome` ile değiştirebilirsin; betik `ANDROID_HOME`, `ANDROID_SDK_ROOT` ve `JAVA_HOME` değişkenlerini destekler. Çıktı `downloads/USB-Ses.apk`, ara dosyalar `.build/` altındadır.

**Orijinal imza anahtarı bu depoda bulunmaz.** Kendi anahtarınla derlediğin APK, farklı anahtarla imzalanmış kurulumun üstüne yüklenemez. Bu durumda önce eski uygulamayı kaldırman gerekir; tabletteki uygulama ayarları ve USB anahtarı silinir; Wi-Fi için yeniden eşleştir. Sonraki kendi sürümlerinde aynı anahtarı kullan.

### Windows uygulama düzenleyicisi

Hazır `windows/Uygulamalar.exe` uygulama kısayollarını, `/kisayollar` parametresiyle açıldığında da tuş kısayollarını ve makroları düzenleyen penceredir. Arka plan bağlantısı `Bridge.ps1` ile yürütülür. Düzenleyiciyi yeniden derlemek için:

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
| Telefon Wi-Fi ile bağlanmıyor | İki tarafta da 8.0 olmalı, uygulama telefonda ekranda açık olmalı ve telefon aynı ağda olmalı (misafir ağı değil). Sürerse cihazı **Wi-Fi cihazları** listesinden kaldırıp yeniden ekle. |
| ADB sunucusu başlamıyor | Terminalde `adb kill-server` ardından `adb start-server` çalıştır. |
| Yardımcı hemen kapanıyor | Konsoldan `Bridge.ps1` başlat; `windows/bridge.log` dosyasındaki son hatayı kontrol et. |
| Uygulama düzenleyicisi açılmıyor | `Build-Windows.ps1` ile yeniden derle; `Uygulamalar.exe` diğer Windows dosyalarıyla aynı klasörde olmalı. |
| Tablette "Bilgisayar yardımcısı eski" | `windows` klasörünü güncelle, `Durdur.ps1` ile durdurup `Baslat.vbs` ile yeniden başlat. |
| Logda "USB Deck key unavailable" | Tablette 7.1 veya daha yeni APK'yı kur ve uygulamayı bir kez aç. |
| Tablette "Bağlantı doğrulanamadı" | Yardımcıyı yeniden başlat. Sürerse tablette başka bir uygulama 18765 portunu kullanıyor olabilir. |
| APK güncellemesi reddediliyor | İmza anahtarı uyumunu kontrol et; farklı imzalı APK'lar birbirinin üzerine kurulamaz. |

Proje kişisel kullanım için geliştirilmiş bir araçtır; mevcut arayüz sürümü **8.0**'dır. Kurulu sürüm, tablet ekranında **USB DECK** yazısının yanında görünür. Hata bildirirken Android/Windows sürümünü ve sorunu tekrarlama adımlarını ekleyebilirsin. Günlük veya ekran görüntüsü paylaşmadan önce pano metinlerini ve kişisel dosya yollarını temizle.
