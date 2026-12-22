# Dosya Gezgini

Android için, bilgisayardaki dosya gezgini gibi çalışan dosya yöneticisi. Arayüz dili Türkçe.

- Paket: `tr.dosyagezgini.app`, sürüm 1.4 (versionCode 6)
- minSdk 23 (Android 6), targetSdk 34
- Durum: derleniyor ve imzalanıyor. Android 11 emülatöründe denendi, **gerçek telefonda henüz denenmedi.**

## Amaç

Kullanıcı, telefonunda "PC'deki gibi" bir klasör sistemi istedi. Önce bir klasör düzeni hazırlandı (`PC/00_Gelen`, `01_Masaustu`, `02_Belgeler`...), sonra bunu kullanacağı, APK olarak indirip kurabileceği bir uygulama istedi. Uygulama bu düzeni tek dokunuşla kurabiliyor.

## Derleme ve test

```bash
# Ubuntu 24.04, JDK 21 ile derlendi
sudo apt install aapt apksigner zipalign dalvik-exchange libandroid-23-java android-framework-res
./build.sh            # çıktı: DosyaGezgini.apk (imzalı)

# Dosya işlemleri testleri (Android gerekmez)
mkdir -p build/t
javac -encoding UTF-8 -d build/t src/tr/dosyagezgini/app/{FileOps,Order}.java test/T.java
LC_ALL=C.UTF-8 java -cp build/t T      # son satır: "45 OK"

# Drive istemcisi testleri (sahte sunucuyla, internet gerekmez)
javac -encoding UTF-8 -d build/t src/tr/dosyagezgini/app/{FileOps,Order,Json,Drive}.java test/D.java
LC_ALL=C.UTF-8 java -cp build/t D      # son satır: "22 OK"

# Cihaza kurma
adb install -r DosyaGezgini.apk

# Simgeleri yeniden üretme (yalnız simge değişirse)
pip install cairosvg && mkdir -p build && python3 gen.py
```

Testler `/dev/shm` kullanır (birimler arası taşımayı denemek için). Windows'ta bu yolu geçici bir klasörle değiştirip çalıştır.

1.1 ve 1.2 sürümleri Windows'ta, `build.sh` adımları Google'ın araçlarıyla elle yürütülerek derlendi: build-tools 34 (`aapt`, `d8`, `zipalign`, `apksigner`), kod için `android-23`, kaynaklar için `android-34` `android.jar`. JDK 17 kullan; bu sürümdeki `d8`, JDK 21 çıktısında çöküyor.

## Teknolojiler

- Düz Java, Android'in kendi görünümleri. AndroidX, Kotlin, Compose, Gradle ve üçüncü taraf kitaplık yok.
- Arayüz XML düzeni olmadan, Java kodunda kuruluyor.
- `build.sh`: `aapt` → `javac` → `dalvik-exchange` (dx) → `zipalign` → `apksigner`.
- Kod API 23 `android.jar` ile, manifest ve kaynaklar daha yeni `framework-res.apk` ile derleniyor.
- Simgeler `gen.py` içindeki yol verilerinden üretilen vektörler. `res/drawable` ve launcher simgelerini elle değil, `gen.py` üzerinden değiştir.

### Araç zincirinin getirdiği kurallar

- **Lambda ve metot referansı kullanma.** dx bunları minSdk 23 için çeviremiyor; anonim sınıf yaz. (`test/` altında serbest, APK'ya girmiyor.)
- API 23'ten yeni sınıf ve metotlar derlemede yok. `Volumes.java` ve `MainActivity.access()` içindeki gibi `SDK_INT` denetimi ve yansıma ile çağır.
- `stubs/` yalnızca derleme içindir: API 23 jar'ında eksik olan iki iç sınıfı tamamlar, APK'ya girmez.

## Dosyalar

| Dosya | Görevi |
|---|---|
| `src/.../MainActivity.java` | Ana ekran: sekmeler, gezinme, liste, menüler, seçim, işlem pencereleri, klavye |
| `src/.../FileOps.java` | Kopyala, taşı, sil, çöp kutusu, ZIP, arama, sıralama. Android'e bağımlı değil |
| `src/.../EditorActivity.java` | Not defteri |
| `src/.../Shortcuts.java` | Ana ekrana klasör kısayolu ekleme (Android 8+ yansımayla, öncesi yayınla) |
| `src/.../FolderActivity.java` | Kısayolun açtığı görünmez ara etkinlik; yolu `MainActivity.pending` alanına bırakır |
| `src/.../FilesProvider.java` | Dosyaları başka uygulamalara açan içerik sağlayıcı |
| `src/.../Volumes.java` | Dahili depolama, SD kart ve USB birimlerini bulma |
| `src/.../SettingsActivity.java` | Ayarlar ve kişiselleştirme; komut ve kenar çubuğunu sıralama penceresi |
| `src/.../Cfg.java` | Ayar anahtarları ve varsayılanları, vurgu ve klasör renkleri, son kullanılanlar |
| `src/.../Cmds.java` | Bütün komutların adı, simgesi, tuşu. Yeni komut: kimlik `MainActivity`, satır `Cmds.ALL`, koşul `can()`, iş `run()` |
| `src/.../Places.java` | Kenar çubuğundaki yerler ve sabitlenenler |
| `src/.../Order.java` | Kullanıcının sıraladığı/gizlediği liste biçimi. Android'e bağımlı değil |
| `src/.../Types.java` | Uzantıya göre tür adı, renk, not defterinde açılabilirlik |
| `src/.../Thumbs.java` | Resim ve video önizlemeleri |
| `src/.../Ui.java` | Renkler, tema, ortak görünüm yardımcıları, dosya simgesi |
| `src/.../App.java` | Çökme kaydı (`crash.txt`) |
| `src/.../Drive.java` | Google Drive v3 istemcisi: OAuth, listeleme, indirme, yükleme, taşıma. Android'e bağımlı değil |
| `src/.../DriveAuth.java` | Google girişi (tarayıcı + `127.0.0.1` dönüşü, PKCE) ve iznin Android Keystore ile şifreli saklanması |
| `src/.../Json.java` | Küçük JSON okuyucu. Android'e bağımlı değil |
| `DRIVE.md` | Kullanıcının Google Cloud kayıt adımları |
| `test/T.java` | `FileOps` testleri |
| `test/D.java` | `Drive` testleri ve sahte Google sunucusu |

## Ekranlar

1. **İzin ekranı:** tüm dosyalara erişim izni yoksa çıkar.
2. **Ana ekran.** İki hazır düzen var, parçalar ayarlardan tek tek de açılır (`Cfg.MODE`):
   - **Sade (varsayılan):** ☰, adres çubuğu, ara, menü ve + düğmesi. Sekme çubuğu yalnız birden çok sekmede, komut çubuğu yalnız seçim ya da pano doluyken görünür. Seçimde adresin yerine seçim çubuğu geçer.
   - **Ayrıntılı:** gezinme düğmeleri, sekmeler, sütun başlıkları, komut çubuğu ve durum çubuğu hep açık.
   - 640 dp ve üzerinde (boyut ayarına bölünerek) kenar çubuğu, komut çubuğu ve sütunlar her düzende sabit.
3. **Bu Bilgisayar** (`::pc`), **Son kullanılanlar** (`::son`), **Geri Dönüşüm Kutusu** (`::kutu`).
4. **Arama sonuçları:** sekmenin `query` alanı doluyken gösterilir.
5. **Tüm komutlar:** o an kullanılabilen her komutu yazarak bulma penceresi.
6. **Ayarlar** ve **Not defteri:** ayrı etkinlikler.
7. **Pencereler:** ad sorma, çakışma, ilerleme, özellikler, klasör rengi, ZIP seçenekleri, geçen seferki çökme.

## Özellikler

- Sekmeler, sekme başına geçmiş, tıklanabilir adres çubuğu
- Linux tarzı yol yazma: `~`, `..`, göreli yol, yazarken ve Tab ile klasör adı tamamlama
- Kes, kopyala, yapıştır, yeniden adlandır, sil, paylaş, yeni klasör, yeni metin belgesi
- Son işlemi geri alma: silme (kutuya), taşıma (hedefte aynı ad yoksa), yeniden adlandırma. Yalnız son işlem, etkinlik kapanana kadar
- Çakışmada değiştir, atla, ikisini de koru; "tümüne uygula"; ilerleme ve iptal
- ZIP sıkıştırma ve ayıklama
- Ayrıntı ve simge görünümü; ada, tarihe, türe, boyuta göre sıralama
- Alt klasörlerde arama (en çok 3000 sonuç; harf büyüklüğü ve Türkçe karakter farkı yok sayılır; `*.pdf` gibi `*` ve `?` kalıpları)
- Özelliklerde `ls -l` biçiminde izinler, sahip, bağlantı hedefi
- Klasörü telefonun ana ekranına ekleme
- Google Drive, doğrudan bağlantı: klasör gibi gezme, arama, açma (salt okunur geçici kopya), indirme, yükleme, telefonla Drive arasında kopyalama ve taşıma, yeni klasör, adlandırma, Drive çöp kutusuna silme ve geri alma
- Bağlamadan: seçiciden (`ACTION_OPEN_DOCUMENT`) Drive ve diğer bulutlardan dosya alma, seçili dosyaları Drive uygulamasına gönderme
- PC klasör düzenini kurma (`MainActivity.LAYOUT`)
- Kişiselleştirme: tema, 7 vurgu rengi, genel ve klasöre özel renk, 4 boyut, yüksek karşıtlık, komut çubuğu ve kenar çubuğunu seçip sıralama, açılış yeri, silme onayı, son kullanılanlar
- Klavye: Ctrl+C/X/V/A/F/L/T/W/H/D/Z/P/1, Ctrl+virgül, Ctrl+artı/eksi, Ctrl+Shift+N, F2, F5, Delete, Shift+Delete, Alt+yön tuşları, Alt+Home, Alt+Enter, Backspace
- Fare: sağ tık menüsü, Ctrl ve Shift ile çoklu seçim

Etkileşim: dokunmak (simge dahil) açar, basılı tutmak seçer. Kullanıcı simgeye dokununca seçilmesini hata olarak bildirdi, geri getirme. Seçim varken dokunmak seçime ekler ya da çıkarır. Komut düğmesine basılı tutmak çubuğu düzenlemeyi, kenar çubuğu öğesine basılı tutmak öğe menüsünü açar.

## Kararlar

Kullanıcının istedikleri: PC'deki gibi kullanım, indirip kurulabilir APK, telefonun ana ekranına klasör koyabilme, herkesin kullanabileceği kadar sade ama ayrıntılandırılabilir ve kişiselleştirilebilir arayüz, Linux benzeri kolaylıklar. Aşağıdakiler geliştirme sırasında Claude'un seçimleri; kullanıcı ayrıca onaylamadı, gerekirse değiştirilebilir.

| Karar | Neden |
|---|---|
| Gradle ve AndroidX yok | Derleme ortamından Google ve Maven depolarına erişilemiyordu, Ubuntu paketleri kullanıldı |
| `MANAGE_EXTERNAL_STORAGE` izni | Android 11+ üzerinde bütün klasörlerle doğrudan çalışmak için gerekli. Play Store'da yayınlamak ayrıca onay ister |
| İnternet izni yalnız Drive için | Kullanıcı Drive'ı doğrudan bağlamak istedi. Bağlanmadıkça ağ isteği yapılmaz |
| OAuth istemcisini kullanıcı açıyor, türü "Masaüstü" | Depo herkese açık, kimlik koda gömülmez. Google, Android türünde kendi kitaplığı olmadan dönüş adresine izin vermiyor; `127.0.0.1` dönüşü masaüstü türünde destekleniyor. Google bunu Android için belgelemiyor |
| Drive konumu `::drive/<kimlik>/<kimlik>` | `isDir()` ve `canWrite()` false döner, yerel dosya komutları kendiliğinden kapanır. Drive öğesinin `Entry.file` alanı yalnız anahtardır |
| Drive'dan/Drive'a taşımada asıl, çöp kutusuna gider | Yalnız eksiksiz aktarılan öğenin aslı taşınır, geri alınabilir |
| Drive dosyası salt okunur açılır | Geçici kopyadaki değişiklik Drive'a dönmez, sessiz veri kaybı olmasın |
| `REQUEST_INSTALL_PACKAGES` izni | APK dosyalarını uygulamadan açabilmek için |
| Silme önce çöp kutusuna | Her birimin kökündeki `.GeriDonusum/<zaman>/{info,data/}`. Aynı birimde kaldığı için taşıma anlık |
| Kopya önce geçici `.dgpart` dosyasına | Yarım kalan kopya hedefin yerine geçmesin. Taşımada kaynak, boyut doğrulandıktan sonra silinir |
| ZIP'te hedef dışına çıkan yollar atlanır | Kötü niyetli arşivlere karşı |
| Kısayol `FolderActivity` üzerinden açılır | `MainActivity` `singleTask` olduğu için doğrudan başlatmak kaydedilmemiş not defterini kapatırdı |
| Kısayolun klasörü yeni sekmede açılır | Süren işler bozulmasın, geri tuşu ana ekrana dönsün. Klasör zaten açıksa o sekmeye geçilir |
| Sade düzen varsayılan, ayrıntı isteğe bağlı | Ekranda az düğme; hiçbir komut kaybolmaz, "Tüm komutlar" hepsini gösterir |
| Ayar değişince `Cfg.touch()` | `MainActivity` dönüşte sürümü karşılaştırıp arayüzü yeniden kurar |
| Not defteri sınırı 512 KB | Büyük metinde arayüz takılmasın. Kodlama (UTF-8, UTF-16, windows-1254) ve satır sonu korunur |
| Sekmeler ve pano statik alanlarda | Etkinlik yeniden oluşunca kaybolmasın. Süreç kapanınca sıfırlanırlar |

## Değiştirirken koru

- Dosya işlemi mantığı `FileOps` içinde ve Android'den bağımsız kalsın; değişince `test/T.java` testlerini genişlet ve çalıştır.
- Komutun kullanılabilirliği yalnız `MainActivity.can()` içinde belirlenir; çubuk, menü, tuş ve komut arama oradan beslenir.
- Ayarlarda saklanan anahtarlar (`Cmds` key, `Places` key, `Cfg`) değiştirilmez; kullanıcı düzeni bozulur.
- Ayara yazılan çok satırlı metin satır sonuyla bitmemeli (`Order.join`); Android arkasına boşluk ekliyor ve hayalet öğe oluşuyor.
- Düğme yazılarını büyük harfe çevirtme (`textAllCaps`); telefon dili Türkçe değilse "Sil" "SIL" olur.
- Uzun dosya işlemleri `MainActivity.op()` üzerinden, ana iş parçacığı dışında yürür.
- Arka plandan dönen sonuçlar `gen` ve `dead` ile denetlenir; eski klasörün sonucu yeni ekrana yazılmamalı.
- `FilesProvider` dışa kapalı (`exported=false`) kalmalı, tek tek izinle açılır.
- `client_secret*.json` git'e girmemeli.
- Yeni sürümde `AndroidManifest.xml` içindeki `versionCode` artırılmalı.

## İmza

`imza.jks`, takma ad `app`. Kurulu uygulamanın üstüne güncelleme yapabilmek için aynı anahtar gerekir. Parola `IMZA_PAROLA` ortam değişkeninden, yoksa `imza.parola` dosyasından okunur. Anahtar ve parola dosyası `.gitignore` içindedir; depo (`aslanxxx1453-cyber/MobileProjects`) herkese açık olduğu için ikisi de git'e girmemeli, ayrıca yedeklenmeli. `build.sh` anahtarı bulamazsa yenisini üretir ve o APK eskisinin üstüne kurulmaz.

## Biten işler

- Yukarıdaki özelliklerin kodu
- İmzalı APK (v1, v2, v3 imzaları doğrulandı)
- `FileOps` ve `Order` testleri (45 denetim): adres çözme ve tamamlama, düzen listesi, kopyalama, çakışma, taşıma, birimler arası taşıma, çöp kutusu, ZIP, iptal, arama, sıralama, adlandırma

## Kalan işler

1. **Gerçek telefonda deneme.** Emülatörde (Android 11, API 30) görülenler: güncelleme ve temiz kurulum, izin akışı, iki düzen, koyu tema, yan ekran, en büyük boyut, silme/taşıma/adlandırma ve geri alma, adres tamamlama, komut arama, `*.pdf` araması, ana ekran kısayolu, not defteri. Dosya seçiciden alma da görüldü (emülatörde Drive yok). Denenmeyenler: **gerçek Google hesabıyla giriş ve Drive** (sahte sunucuyla bütün akış denendi), Drive uygulamasına gönderme, klavye kısayollarının çoğu, fare, SD kart, başka uygulamayla açma ve paylaşma, Android 11 dışındaki sürümler.
2. Kullanıcının denemede bulacağı hataları düzeltmek. Çökme olursa uygulama sonraki açılışta hata metnini gösterir.

### Bilinen sınırlar

- Uzun işlemler için ön plan servisi yok; uygulama arka plana geçince Android işlemi durdurabilir.
- Android 11+ üzerinde `Android/data` ve `Android/obb` içi açılamaz (sistem kısıtlaması).
- Drive: klasörler Drive içinde kopyalanamaz (taşınır); Formlar gibi türler indirilemez; Belgeler/E-Tablolar/Slaytlar docx/xlsx/pptx olarak iner; Drive çöp kutusu uygulamadan açılmaz; yarıda kesilen yükleme baştan başlar.
- Yalnız ZIP desteklenir; RAR, 7z ve parolalı ZIP yok.
- Klasörler doğrudan paylaşılamaz, önce ZIP yapılmalı.
- Çöp kutusu kendiliğinden boşalmaz.
- Klasörün adı veya yeri değişirse ana ekran kısayolu güncellenmez; "Klasör bulunamadı" uyarısı çıkar, yeniden eklemek gerekir.
- Bazı telefonlarda (ör. Xiaomi) uygulama ayarlarından "Ana ekran kısayolları" izni açılmadan kısayol eklenmez.

### Fikirler (kullanıcı istemedi)

Ön plan servisi, sürükle bırak, iki panelli görünüm, diğer bulutlar ve ağ, Gradle projesine geçiş.
