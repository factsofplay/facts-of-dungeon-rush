<p align="right"><a href="README.md">English</a></p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/brand/logo-on-dark.svg">
    <img src="docs/brand/logo.svg" alt="Facts of Dungeon Rush logosu" width="200">
  </picture>
</p>

# Facts of Dungeon Rush

Dungeon Rush mobil oyunu için resmi olmayan bir Android yardımcısı. Oyun ekranını telefonda okur ve hangi eşyayı seçmen gerektiğini söyler.

[![License: GPL-3.0-or-later](https://img.shields.io/badge/license-GPL--3.0--or--later-blue.svg)](LICENSE)
[![Latest release](https://img.shields.io/github/v/release/factsofplay/facts-of-dungeon-rush)](https://github.com/factsofplay/facts-of-dungeon-rush/releases/latest)
<!-- F-Droid badge: uygulama F-Droid'de yayınlanınca aç.
[![F-Droid](https://img.shields.io/f-droid/v/com.factsofplay.dungeonrush)](https://f-droid.org/packages/com.factsofplay.dungeonrush/)
-->

> Facts of Dungeon Rush'ın, Dungeon Rush'ın yayıncısı Lava Labs ile bir bağı yoktur. Lava Labs bu uygulamayı onaylamaz ve desteklemez. "Dungeon Rush" adı ve markası yayıncıya aittir.

<table>
  <tr>
    <td><img src="docs/images/pick-one-overlay.png" alt="Pick One ekranında öneri" width="200"></td>
    <td><img src="docs/images/pvp-win-chance.png" alt="Rakip profilinde kazanma ihtimali" width="200"></td>
    <td><img src="docs/images/rune-layout.png" alt="Enchantment ekranında rün dizilimi" width="200"></td>
    <td><img src="docs/images/main-screen.png" alt="Uygulamanın ana ekranı" width="200"></td>
  </tr>
</table>

## Ne yapar

- **Pick One.** İki kartı karşılaştırır, kararı kartların üstüne yazar. Önerdiği Choose butonuna bir yıldız koyar. Yeni eşyayı önermeden önce iki eşyayı da iki kez dener: şimdiki ekipmanına göre seçilen rakiplerle ve yeni eşya takılıyken seçilen rakiplerle. Kararı ortalama verir. Fark 1,5 puandan küçükse sonucu berabere gösterir.
- **İleriye bakar.** Sonraki Pick One ekranlarında hangi eşyaların çıkabileceğini de hesaba katar. Bunun için oyunun Auto Loot penceresinden ayarlarını okur.
- **Auto Loot filtresi.** Auto Loot penceresi açıkken tuttuğun nadirliklerin şimdiki ekipmanına uygun olup olmadığını söyler. Uygun değilse hangisini işaretleyeceğini ya da kaldıracağını ve bunun ne kazandıracağını yazar.
- **PvP kazanma ihtimali.** Bir rakibin profilini açınca rakibin build'ini tahmin eder ve 2.000 dövüş simüle eder. Profiline baktığın her rakibin kazanma ihtimali "Choose an Opponent" listesinde ve klan savaşı kartlarında görünür. Yıldız, biletin en çok işe yarayacağı rakibi gösterir. Bütün ihtimaller %5'in altındaysa uygulama önce kutu açmanı söyler ve kullanılmayan biletlerin ne zaman silineceğini yazar.
- **Rün, pelerin, mastery.** Enchantment ekranında rün dizilimi önerir. Cloaks ekranında baktığın pelerini giydiğinle karşılaştırır. Mastery ekranında sıradaki yükseltmeyi işaretler.
- **Senin hakkında okuduklarını gösterir.** Forge seviyen, en yüksek eşya seviyen, tuttuğun nadirlikler, stat toplamların, mastery seviyelerin ve takılı olmayan rünler tek sekmede durur. Yanlarında okunma zamanı yazar.
- **Ekipmanı güncel tutar.** Kayıtlı ekipmanı Equipped kartından, eşya ekranlarından ve Companion penceresinden günceller. Profilindeki ekipman farklıysa bunu söyler.
- **Oynadıkça öğrenir.** Uygulamada oyunun çizimleri ya da font verisi yok. Oyunun rakamlarını, rakiplerinin silah ve pet ikonlarını senin ekranlarından öğrenir. Ayrıntısı [Telefonda öğrenme](#telefonda-öğrenme) bölümünde.
- **İsteğe bağlı otomatik seçim.** Varsayılan olarak kapalıdır, ayrıntısı aşağıda.
- **10 dil.** Uygulamanın kendi yazıları 10 dilde. Oyunun dili İngilizce olmalı.

### Otomatik seçim

Otomatik seçim, sen uygulamada açana kadar kapalı kalır. Ayrıca Android'de uygulamanın accessibility service'ini açman gerekir. İkisi de açıksa uygulama şunları yapar:

- Önerdiği Choose butonuna dokunur. Bunu temiz bir okumadan 350 ms sonra yapar. Aynı Pick One ekranı hâlâ açık ve oyun önde olmalıdır. Berabere durumda giydiğin eşyayı tutar.
- Bu dokunuştan sonraki 5 saniye içinde oyun nadirlik uyarısını gösterirse Confirm'e bir kez dokunur. Senin dokunuşlarından sonra hiçbir zaman onay vermez.

Kayıtlı ekipmanında bir stat satırının eksik olduğunu bildiği sürece bekler. Bunu iki yoldan anlar: profilin bir stat'ı kayıtlı eşyaların toplamından yüksek gösterir ya da kayıtlı bir eşyanın satırı nadirliğinin gerektirdiğinden azdır. Beklerken tavsiye ekranda kalır, seçimi sen yaparsın. Uygulama neyin eksik olduğunu ve hangi eşyayı açman gerektiğini söyler. Eksik satır okununca ya da profilindeki statlar kayıtlı ekipmanla uyuşunca otomatik seçim devam eder.

Bunun dışında hiçbir şey yapmaz. Accessibility service başka uygulamaların penceresini okuyamaz (`canRetrieveWindowContent="false"`). Yalnızca tek dokunuş gönderir.

## Telefonda öğrenme

Bazı değerleri okumak için oyunun görüntüleri gerekiyor. Eşya kutularındaki seviye ve rün rakamları, rakibin silahı ve petleri bunlardan. Uygulama bu görüntüleri kendisi getirmez; sen oynarken kendi ekranlarından keser ve yalnız telefonunda saklar.

- **Rakamlar ve "Lvl":** Yazı okuyucunun emin olduğu satırlardan öğrenilir, örneğin stat listelerinden ve eşya seviyelerinden. Genelde birkaç profil ve eşya ekranı yeter.
- **Silah ikonları:** Bir rakibin silah penceresini açınca ya da bir Pick One kartında silah çıkınca öğrenilir.
- **Pet ikonları:** Bir rakibin petine dokununca öğrenilir.

Rakamlar öğrenilene kadar uygulama yalnız yazı okuyucunun okuduğunu kullanır. Bir ikon öğrenilmediyse o rakibin silah türünü ya da petlerini bilinmiyor diye gösterir, tahmin etmez. Kaç rakam ve ikon öğrenildiğini GÜNLÜK sekmesinde görebilirsin.

## Nasıl çalışır

Sen oynarken uygulama ekranı yaklaşık 0,65 saniyede bir yakalar. Telefonda çalışan PP-OCR modelleri, onnxruntime ile ekrandaki yazıyı okur. Ayrıştırıcılar hangi oyun ekranının açık olduğunu bulur. Motor eşyaları karşılaştırır ya da dövüşleri simüle eder. Sonuç, dokunuşlarını engellemeyen saydam bir katmanda görünür.

```mermaid
flowchart LR
  A[Ekran yakalama<br/>MediaProjection] --> B[Telefonda OCR<br/>PP-OCR + onnxruntime]
  B --> C[Ekran ayrıştırıcıları]
  C --> D[Motor<br/>karşılaştırma, simülasyon]
  D --> E[Overlay<br/>karar, yıldız, kazanma %]
  C -. kendi ekranların .-> G[Öğrenilen rakamlar<br/>ve ikonlar]
  G -.-> C
  D -. otomatik seçim açık .-> F[Choose'a tek dokunuş<br/>accessibility service]
```

## Kurulum

- **GitHub Releases:** APK'yı [son release](https://github.com/factsofplay/facts-of-dungeon-rush/releases/latest) sayfasından indir ve kur. Release APK'ları projenin release anahtarıyla imzalanır.
- **F-Droid:** daha sonra gelecek.

Gerekenler: Android 8.0 (API 26) ya da üstü, 64 bit ARM işlemcili bir telefon (arm64-v8a) ve İngilizce oyun dili.

İlk açılışta "diğer uygulamaların üzerinde gösterme" iznini ver. Sonra BAŞLAT'a bas ve Android'in ekran paylaşımı penceresinde oyunu seç. Ardından birkaç profil, eşya penceresi ve rakip peti aç; uygulama okuduğu rakamları ve ikonları bunlardan öğrenir.

## İzinler

| İzin | Uygulama neden istiyor |
|---|---|
| `SYSTEM_ALERT_WINDOW` (diğer uygulamaların üzerinde gösterme) | Kararı, yıldızı ve kazanma ihtimalini oyunun üstüne çizer. Zorunludur. |
| Ekran yakalama (MediaProjection onayı) | Oyun ekranını okur. Android her BAŞLAT'ta yeniden sorar. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROJECTION` | Sen oynarken ekran okumayı foreground service olarak çalıştırır. |
| `POST_NOTIFICATIONS` | Durdur butonu olan "çalışıyor" bildirimini gösterir. |
| `PACKAGE_USAGE_STATS` (kullanım erişimi, isteğe bağlı) | Oyunun önde olup olmadığını anlar. Oyundan çıkınca öneri gizlenir. |
| Accessibility service (isteğe bağlı) | Yalnızca otomatik seçim için gerekir. Önerilen Choose butonuna dokunur. |
| `com.lavalabs.dungeonrush` paket görünürlüğü | Rapora yazmak için yüklü oyunun sürümünü okur. |
| `DUMP` (isteğe bağlı, yalnız adb ile) | CPU, GPU, gövde (skin) ve pil sıcaklığını log'a yazar. Bkz. [Log'da sıcaklıklar](#logda-sıcaklıklar). Android bu izni kurulumda hiç vermez. |

APK başka izin istemez. OCR kütüphanesi onnxruntime, internet iznini ve bir telemetri başlatıcısını kendiliğinden ekliyor. Uygulama ikisini de manifest'inde kaldırır.

## Gizlilik

- Uygulamada hesap ve reklam yok. Uygulamanın internet izni de yok, bu yüzden Android onun hiçbir ağ bağlantısı açmasına izin vermez. OCR, öneri ve dövüş simülasyonu telefonda çalışır.
- Build'in, geçmişin ve ayarların uygulamanın özel alanında kalır. Uygulama için Android yedeklemesi kapalıdır.
- **Hata bildirimi** (GÜNLÜK sekmesi, HATA BİLDİR paneli; bkz. [Hata bildirme](#hata-bildirme)) telefondan yalnız sen kaydedip bir issue'ya eklersen çıkar. Dosyada şunlar var:
  - uygulama ve oyun sürümü, uygulamanın kurulduğu ve son güncellendiği zaman,
  - telefon modeli, Android sürümü, ekran boyutu ve yoğunluğu, yazı ölçeği ve ekran yenileme hızı,
  - build'in, uygulamada seçtiğin ayarlar (odak, otomatik seçim), Pick One geçmişin ve dövüşlerin,
  - uygulamanın okuduğu rakip profilleri (oyundaki adlarıyla birlikte),
  - son 7 günün log'u; dosya çok büyürse daha az gün. Log, uygulama çalışırken öne gelen uygulamaların adlarını yazar (bunları yalnız kullanım erişimi varsa bilir). Pil ve ısı durumunu da yazar,
  - ekranların OCR metni, uygulamanın okuduğu alanların siyah-beyaz kesitleri ve bazı karelerin (örneğin okuyamadıklarının) küçük ekran görüntüleri,
  - uygulamanın çalıştığı son dakikalardan [ekran renklerinin bir kaydı](#rapordaki-ekran-kaydı),
  - Android'in uygulamanın son çökmeleri için tuttuğu kayıtlar,
  - senin mesajın ve fotoğrafların.

  Dosya geliştirici için şifrelidir. Bu yüzden içindeki oyuncu adlarını başkası göremez.

## Hata bildirme

GÜNLÜK sekmesini aç ve log'un altındaki HATA BİLDİR panelini kullan. Ne olduğunu yaz. İşe yarayacaksa EKLE ile fotoğraf ekle. Sonra RAPORU HAZIRLA'ya bas. Uygulama şu adımları yapar:

1. Tek bir dosya hazırlar. Dosyada uygulamanın tam raporu, son 7 günün günlüğü, aşağıda anlatılan ekran kaydı, senin mesajın ve fotoğrafların vardır. Günlükte log, OCR metni, küçük ekran görüntüleri, dövüşler, rakip profilleri, Pick One geçmişi ve çökme kayıtları bulunur.
2. Dosyayı geliştiricinin açık anahtarıyla şifreler. Dosyayı yalnız geliştiricinin özel anahtarı açar. Bu anahtar onun bilgisayarında durur.
3. Dosyayı telefonuna .zip olarak nereye kaydedeceğini sorar. Sonra tarayıcıda GitHub'ın yeni issue sayfasını açar. Sayfada uygulama sürümü, oyun sürümü ve telefon modeli dolu gelir.

GitHub sayfasında dosya ekleme alanına dokun ve kaydettiğin .zip dosyasını seç. Issue açmak için GitHub hesabı gerekir. Herkes yalnız sürümleri ve telefon modelini görür. Geri kalan her şey şifreli kalır. Uygulamanın internet izni yine yok. Sayfayı tarayıcı açar, issue'yu gönderip göndermemeye sen karar verirsin.

Dosya biçimi [docs/bug-report-format.md](docs/bug-report-format.md) dosyasında anlatılıyor.

### Rapordaki ekran kaydı

Uygulama çalışırken ekranı ne zaman okuyacağına nasıl karar verdiğini kaydeder. Böylece bu kurallarda yapılan bir değişiklik gerçek bir oturum üzerinde denenebilir. Dosyaların adı `gate/<başlangıç epoch ms>.xz` biçimindedir. Her dosya en fazla bir dakikayı kapsar. Telefon en yeni 12 dosyayı, yenileri gelene kadar saklar. Rapor bunların en yenilerinden 10 MB'a sığanları alır; büyük fotoğraflar varsa daha azını alır. Bu yüzden rapora çoğu zaman 12'den az dosya girer.

Her dosyada şunlar var:

- zamanlar, ekran boyutu ve uygulama sürümü,
- ekranın hangi parçalarının değiştiği ve uygulamanın kendi overlay'inin nerede olduğu,
- uygulamanın neye karar verdiği ve neden,
- ekranın 16×16 piksellik bloklarının ortalama rengi.

Bu bloklar ekran görüntüsü değil, kaba bir mozaiktir. Küçük yazılar ondan okunamaz. Pencere başlığı ya da büyük bir sayı gibi büyük yazılar ise seçilebilir.

Uygulama başka bir uygulamanın önde olduğunu bildiği sürece onun görüntüsünü kaydetmez. Bunu yalnız kullanım erişimiyle bilir. Bu izin yoksa ya da uygulama geçişi henüz fark etmediyse, diğer uygulamanın renkleri de kaydedilir. Android'in ekran paylaşımı penceresinde yalnız oyunu paylaşırsan diğer uygulamalar hiç yakalanmaz.

### Log'da sıcaklıklar

Ek izin olmadan Android bir uygulamaya pil sıcaklığını ve thermal headroom'u (telefonun throttling'e ne kadar yakın olduğunu) verir, CPU ve GPU sıcaklığını vermez. Uygulama bunları da `dumpsys thermalservice` ile log'a yazabilir. Bunun için `DUMP` izni gerekir. Bu izni bilgisayardan adb ile bir kere verirsin. USB hata ayıklama açık olmalı, root gerekmez. Android bu izin için pencere açmaz. Görebileceğin tek soru, telefon o bilgisayara ilk bağlandığında çıkan "USB hata ayıklamaya izin verilsin mi?" sorusudur. Bilgisayar yoksa Kablosuz hata ayıklamayı aç ve aynı komutu telefondaki bir adb uygulamasında çalıştır. Bu uygulama bunu kendisi yapamaz, çünkü internet izni yok. Telefonda iş profili varsa `--user 0` izni kişisel profilde verir:

```sh
adb shell pm grant --user 0 com.factsofplay.dungeonrush android.permission.DUMP
```

Bir sonraki BAŞLAT'tan sonra log'daki "Text reader" satırı yaklaşık 72 saniyede bir yazılır. Satırın sonunda telefonun sıcaklık sensörleri türe göre yer alır. Örnek: `temperatures: CPU 52.1 °C (highest of 8), GPU 48.0 °C, skin 38.2 °C, battery 36.5 °C`. İzin yoksa log bir kere `Temperatures: DUMP not granted` yazar, geri kalan her şey eskisi gibi çalışır. İzni geri almak için `adb shell pm revoke --user 0 com.factsofplay.dungeonrush android.permission.DUMP` komutunu kullan. Uygulamayı kaldırmak da izni siler.

## Kaynaktan build

JDK 17 ve platform 37 kurulu Android SDK gerekir. Gradle wrapper Gradle 9.9.4'ü kendisi indirir.

```sh
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest
```

## Katkı, güvenlik, lisans

- Build, test ve değişiklik gönderme adımları [CONTRIBUTING.md](CONTRIBUTING.md) dosyasında.
- Güvenlik sorunlarını [SECURITY.md](SECURITY.md) dosyasındaki yolla gizli bildir.
- Katılan herkes [Davranış Kuralları](CODE_OF_CONDUCT.md)'na uyar.
- Lisans GPL-3.0-or-later'dır, metni [LICENSE](LICENSE) dosyasında. Üçüncü taraf bileşenler ve lisansları [NOTICE](NOTICE) dosyasında.

## Sorumluluk reddi

Bu uygulamayı bir oyuncu yaptı. Lava Labs bu uygulamayı yapmadı, desteklemiyor ve onaylamıyor. Öneriler ekrandaki yazıya ve oyunun bir modeline dayanır, bu yüzden yanlış olabilir. Bir oyun güncellemesi okumayı bozabilir. Üçüncü taraf araçlar oyunun kullanım koşullarıyla çelişebilir. Uygulamayı nasıl kullandığının sorumluluğu sende.
