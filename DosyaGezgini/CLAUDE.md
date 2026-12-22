# Dosya Gezgini

Android için, bilgisayardaki dosya gezgini gibi çalışan dosya yöneticisi. Arayüz dili Türkçe.

- Paket: `tr.dosyagezgini.app`, sürüm 1.1 (versionCode 2)
- minSdk 23 (Android 6), targetSdk 34
- Durum: derleniyor ve imzalanıyor. **Gerçek cihazda veya emülatörde henüz hiç çalıştırılmadı.**

## Amaç

Kullanıcı, telefonunda "PC'deki gibi" bir klasör sistemi istedi. Önce bir klasör düzeni hazırlandı (`PC/00_Gelen`, `01_Masaustu`, `02_Belgeler`...), sonra bunu kullanacağı, APK olarak indirip kurabileceği bir uygulama istedi. Uygulama bu düzeni tek dokunuşla kurabiliyor.

## Derleme ve test

```bash
# Ubuntu 24.04, JDK 21 ile derlendi
sudo apt install aapt apksigner zipalign dalvik-exchange libandroid-23-java android-framework-res
./build.sh            # çıktı: DosyaGezgini.apk (imzalı)

# Dosya işlemleri testleri (Android gerekmez)
mkdir -p build/t
javac -encoding UTF-8 -d build/t src/tr/dosyagezgini/app/FileOps.java test/T.java
LC_ALL=C.UTF-8 java -cp build/t T      # son satır: "28 OK"

# Cihaza kurma
adb install -r DosyaGezgini.apk

# Simgeleri yeniden üretme (yalnız simge değişirse)
pip install cairosvg && mkdir -p build && python3 gen.py
```

Testler `/dev/shm` kullanır (birimler arası taşımayı denemek için), bu yüzden Linux'ta çalışır. Windows'ta çalıştırma: `FileOps` yol ayracını `/` varsaydığı için "self" denetimi klasörü sonsuza dek kendi içine kopyalar.

1.1 sürümü Windows'ta, `build.sh` adımları Google'ın araçlarıyla elle yürütülerek derlendi: build-tools 34 (`aapt`, `d8`, `zipalign`, `apksigner`), kod için `android-23`, kaynaklar için `android-34` `android.jar`. JDK 17 kullan; bu sürümdeki `d8`, JDK 21 çıktısında çöküyor.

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
| `src/.../Types.java` | Uzantıya göre tür adı, renk, not defterinde açılabilirlik |
| `src/.../Thumbs.java` | Resim ve video önizlemeleri |
| `src/.../Ui.java` | Renkler, tema, ortak görünüm yardımcıları, dosya simgesi |
| `src/.../App.java` | Çökme kaydı (`crash.txt`) |
| `test/T.java` | `FileOps` testleri |

## Ekranlar

1. **İzin ekranı:** tüm dosyalara erişim izni yoksa çıkar.
2. **Ana ekran:** sekmeler, gezinme düğmeleri, adres çubuğu, komut çubuğu, liste, durum çubuğu.
   - 640 dp ve üzeri: gezinti bölmesi solda sabit, komutlar üstte, liste sütunlu.
   - Daha dar: gezinti bölmesi ☰ ile açılır, komutlar altta, tarih ve boyut adın altında.
3. **Bu Bilgisayar** (`::pc`): birimlerin doluluk çubukları ve klasör kısayolları.
4. **Geri Dönüşüm Kutusu** (`::kutu`): geri yükle, kalıcı sil, boşalt.
5. **Arama sonuçları:** sekmenin `query` alanı doluyken gösterilir.
6. **Not defteri:** ayrı etkinlik.
7. **Pencereler:** ad sorma, çakışma, ilerleme, özellikler, tema, ZIP seçenekleri, geçen seferki çökme.

## Özellikler

- Sekmeler, sekme başına geçmiş, tıklanabilir adres çubuğu, yolu elle yazma
- Kes, kopyala, yapıştır, yeniden adlandır, sil, paylaş, yeni klasör, yeni metin belgesi
- Çakışmada değiştir, atla, ikisini de koru; "tümüne uygula"
- İlerleme ve iptal
- ZIP sıkıştırma ve ayıklama
- Ayrıntı ve simge görünümü; ada, tarihe, türe, boyuta göre sıralama
- Alt klasörlerde arama (en çok 3000 sonuç; harf büyüklüğü ve Türkçe karakter farkı yok sayılır)
- Klasörü telefonun ana ekranına ekleme: klasör seçiliyken Diğer > "Ana ekrana ekle", seçim yokken "Bu klasörü ana ekrana ekle"
- Hızlı erişime sabitleme, gizli dosyalar, tema (telefonla aynı, açık, koyu)
- Klavye: Ctrl+C/X/V/A/F/L/T/W, Ctrl+Shift+N, F2, F5, Delete, Shift+Delete, Alt+yön tuşları, Backspace
- Fare: sağ tık menüsü, Ctrl ve Shift ile çoklu seçim
- PC klasör düzenini kurma (`MainActivity.LAYOUT`)

Etkileşim: dokunmak açar, basılı tutmak veya simgeye dokunmak seçer. Seçim varken dokunmak seçime ekler ya da çıkarır.

## Kararlar

Kullanıcının istedikleri: PC'deki gibi kullanım, indirip kurulabilir APK, telefonun ana ekranına klasör koyabilme. Aşağıdakiler geliştirme sırasında Claude'un seçimleri; kullanıcı ayrıca onaylamadı, gerekirse değiştirilebilir.

| Karar | Neden |
|---|---|
| Gradle ve AndroidX yok | Derleme ortamından Google ve Maven depolarına erişilemiyordu, Ubuntu paketleri kullanıldı |
| `MANAGE_EXTERNAL_STORAGE` izni | Android 11+ üzerinde bütün klasörlerle doğrudan çalışmak için gerekli. Play Store'da yayınlamak ayrıca onay ister |
| İnternet izni yok | Dosyalar telefondan çıkmasın |
| `REQUEST_INSTALL_PACKAGES` izni | APK dosyalarını uygulamadan açabilmek için |
| Silme önce çöp kutusuna | Her birimin kökündeki `.GeriDonusum/<zaman>/{info,data/}`. Aynı birimde kaldığı için taşıma anlık |
| Kopya önce geçici `.dgpart` dosyasına | Yarım kalan kopya hedefin yerine geçmesin. Taşımada kaynak, boyut doğrulandıktan sonra silinir |
| ZIP'te hedef dışına çıkan yollar atlanır | Kötü niyetli arşivlere karşı |
| Kısayol `FolderActivity` üzerinden açılır | `MainActivity` `singleTask` olduğu için doğrudan başlatmak kaydedilmemiş not defterini kapatırdı |
| Kısayolun klasörü yeni sekmede açılır | Süren işler bozulmasın, geri tuşu ana ekrana dönsün. Klasör zaten açıksa o sekmeye geçilir |
| Not defteri sınırı 512 KB | Büyük metinde arayüz takılmasın. Kodlama (UTF-8, UTF-16, windows-1254) ve satır sonu korunur |
| Sekmeler ve pano statik alanlarda | Etkinlik yeniden oluşunca kaybolmasın. Süreç kapanınca sıfırlanırlar |

## Değiştirirken koru

- Dosya işlemi mantığı `FileOps` içinde ve Android'den bağımsız kalsın; değişince `test/T.java` testlerini genişlet ve çalıştır.
- Uzun dosya işlemleri `MainActivity.op()` üzerinden, ana iş parçacığı dışında yürür.
- Arka plandan dönen sonuçlar `gen` ve `dead` ile denetlenir; eski klasörün sonucu yeni ekrana yazılmamalı.
- `FilesProvider` dışa kapalı (`exported=false`) kalmalı, tek tek izinle açılır.
- Yeni sürümde `AndroidManifest.xml` içindeki `versionCode` artırılmalı.

## İmza

`imza.jks`, takma ad `app`. Kurulu uygulamanın üstüne güncelleme yapabilmek için aynı anahtar gerekir. Parola `IMZA_PAROLA` ortam değişkeninden, yoksa `imza.parola` dosyasından okunur. Anahtar ve parola dosyası `.gitignore` içindedir; depo (`aslanxxx1453-cyber/MobileProjects`) herkese açık olduğu için ikisi de git'e girmemeli, ayrıca yedeklenmeli. `build.sh` anahtarı bulamazsa yenisini üretir ve o APK eskisinin üstüne kurulmaz.

## Biten işler

- Yukarıdaki özelliklerin kodu
- İmzalı APK (v1, v2, v3 imzaları doğrulandı)
- `FileOps` testleri (28 denetim): kopyalama, çakışma, taşıma, birimler arası taşıma, çöp kutusu, ZIP, iptal, arama, sıralama, adlandırma

## Kalan işler

1. **Cihazda ilk deneme.** Açılış, izin akışı, dar ve geniş ekran, koyu tema, dosya açma ve paylaşma, ana ekran kısayolu, SD kart, klavye ve fare. Arayüz kodunun hiçbiri çalışırken görülmedi.
2. Kullanıcının denemede bulacağı hataları düzeltmek. Çökme olursa uygulama sonraki açılışta hata metnini gösterir.

### Bilinen sınırlar

- Uzun işlemler için ön plan servisi yok; uygulama arka plana geçince Android işlemi durdurabilir.
- Android 11+ üzerinde `Android/data` ve `Android/obb` içi açılamaz (sistem kısıtlaması).
- Yalnız ZIP desteklenir; RAR, 7z ve parolalı ZIP yok.
- Klasörler doğrudan paylaşılamaz, önce ZIP yapılmalı.
- Çöp kutusu kendiliğinden boşalmaz.
- Klasörün adı veya yeri değişirse ana ekran kısayolu güncellenmez; "Klasör bulunamadı" uyarısı çıkar, yeniden eklemek gerekir.
- Bazı telefonlarda (ör. Xiaomi) uygulama ayarlarından "Ana ekran kısayolları" izni açılmadan kısayol eklenmez.

### Fikirler (kullanıcı istemedi)

Ön plan servisi, sürükle bırak, iki panelli görünüm, ağ ve bulut bağlantıları, Gradle projesine geçiş.
