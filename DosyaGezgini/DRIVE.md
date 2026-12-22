# Google Drive'ı bağlama

Bir kez yapılır, ücretsizdir. Bilgisayarda yapmak daha rahattır.

1. [console.cloud.google.com](https://console.cloud.google.com) adresine Drive'ını kullandığın Google hesabıyla gir ve yeni bir proje oluştur (ör. "Dosya Gezgini").
2. [Google Drive API](https://console.cloud.google.com/apis/library/drive.googleapis.com) sayfasını aç, **Enable / Etkinleştir**'e bas.
3. [Google Auth Platform](https://console.cloud.google.com/auth/overview) sayfasında **Get started / Başlayın**'a bas. Uygulama adını ve e-postanı yaz, kitle olarak **External / Harici** seç.
4. **Audience / Kitle** sayfasında **Publish app / Uygulamayı yayınla**'ya bas. Atlarsan Google izni 7 günde bir düşürür. Yayınlamak uygulamayı mağazaya koymaz.
5. **Clients / İstemciler** sayfasında **Create client**, tür olarak **Desktop app / Masaüstü uygulaması** seç. Açılan pencerede **Download JSON**'a bas; dosya sonradan indirilemeyebilir.
6. `client_secret….json` dosyasını telefona aktar.
7. Uygulamada ☰ > **Google Drive** > **Drive'ı bağla ve klasör gibi aç** > **Dosya seç** ile dosyayı göster, tarayıcıda hesabına girip izin ver.

"Google bu uygulamayı doğrulamadı" uyarısı çıkar; uygulama senin kendi kaydın olduğu için **Advanced / Gelişmiş** > **Go to … / … sitesine git** ile devam et.

`client_secret….json` dosyasını kimseyle paylaşma ve bu depoya koyma. Bağladıktan sonra telefondan silebilirsin.
