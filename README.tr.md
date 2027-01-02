<div align="center">
  <img src="fastlane/metadata/android/en-US/images/icon.png" alt="Sharkord Android Simgesi" width="96" height="96" />
  <h1>Sharkord Android</h1>
  <p>Kendi sunucunuzda barındırdığınız <a href="https://github.com/Sharkord/sharkord">Sharkord</a> sunucuları için yerel, açık kaynaklı bir Android istemcisi.</p>

  <p>
    <a href="https://github.com/Vigno04/sharkord-android/releases/latest">
      <img src="https://img.shields.io/github/v/release/Vigno04/sharkord-android?style=flat-square" alt="En Son Sürüm" />
    </a>
    <a href="LICENSE">
      <img src="https://img.shields.io/github/license/Vigno04/sharkord-android?style=flat-square" alt="MIT Lisansı" />
    </a>
    <img src="https://img.shields.io/badge/Android-9.0%2B%20(API%2028)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 9.0+" />
    <img src="https://img.shields.io/badge/Built%20with-Kotlin%20%26%20Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin ve Jetpack Compose ile geliştirildi" />
  </p>

  <p><a href="README.md">English</a> • <a href="README.it.md">Italiano</a> • <a href="README.tr.md">Türkçe</a></p>
</div>

---

## Ekran Görüntüleri

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" alt="Giriş ekranı" width="250" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" alt="Kanallar ve kenar çubuğu" width="250" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" alt="Sesli görüşme ve ekran paylaşımı" width="250" />
</p>

## Özellikler

### Mesajlaşma ve Medya

- **Gerçek zamanlı sohbet ve doğrudan mesajlar**: tRPC WebSocket'leri üzerinden yazıyor göstergeleri, okunmamış rozetleri ve mesaj araması.
- **Zengin biçimlendirme**: Markdown gönderin (`**kalın**`, `*italik*`, `~~üstü çizili~~`, `` `kod` ``, kod blokları) ve biçimlendirilmiş HTML mesajlarını görüntüleyin.
- **Konu başlıkları, yanıtlar, tepkiler ve sabitlenmiş mesajlar**: Tam konu başlığı desteği, satır içi yanıtlar, emoji tepkileri (özel sunucu emojileri ve animasyonlu GIF/WebP dahil) ve sabitleme yönetimi.
- **Ekler ve sesli notlar**: Fotoğraf/video çekin, galeriden veya dosyalardan seçin, sesli not kaydedin; isterseniz yüklemeden önce medyayı donanım kodlayıcılarla sıkıştırın.
- **Bağlantı önizleme denetimleri**: Tek tek önizlemeleri gizleyin, fazladan önizlemeleri daraltın veya Ayarlar'dan *Her zaman tüm önizlemeleri göster* / *Önizlemeleri devre dışı bırak* seçeneklerini yapılandırın.

### Ses, Video ve Ekran Paylaşımı

- **WebRTC / mediasoup Aramaları**: Bildirim panelinden ön plan arama kontrolleriyle (mikrofonu kapat, hoparlörü kapat, bağlantıyı kes) sesli kanallara katılın.
- **Kamera ve ekran paylaşımı**: Yapılandırılabilir çözünürlük, kare hızı, kodek (`AV1`, `VP9`, `H264`, `VP8`) ve ekran paylaşımı düşürme tercihi.
- **Ses ayarları**: Stereo mikrofon açma/kapama, seçilebilir ses bit hızı (32–320 kbps), yankı engelleme, gürültü bastırma, otomatik kazanç denetimi ve varsayılan ses yönlendirmesi seçimi.
- **Yüzen Resim İçinde Resim (PiP)**: Uygulamadan ayrıldığınızda etkin görüntülü aramaları izlemeye devam edin.

### Güvenlik ve Ters Proxy Desteği

- **Biyometrik kilit açma ve otomatik oturum açma**: Parmak izi/biyometrik kimlik doğrulamalı şifreli kimlik bilgisi deposu.
- **Hesap kurtarma kodları**: Kayıt olurken kurtarma kodlarını kaydedin, unutulan parolaları sıfırlayın veya istediğiniz zaman yeni kodlar oluşturun.
- **Ters proxy / SSO doğrulaması**: SSO veya tarayıcı doğrulama geçitlerini (ör. Cloudflare Access, Authelia, Authentik, Pangolin) otomatik algılar ve paylaşılan çerezlerle uygulama içi bir WebView açar; doğrulama tamamlanınca otomatik olarak kapanır.

### Sunucu Yönetimi

- Sunucu ayarlarını, sunucu simgesini, rolleri ve izinleri, kanalları, davetleri, özel emojileri, depolamayı, eklentileri, güncellemeleri ve kullanıcı moderasyonunu (Mod Görünümü, atma/yasaklama, roller ve geçici parola sıfırlama kodları) yönetin.

### Diller

İngilizce, İtalyanca, Türkçe, Japonca, Çekçe, İspanyolca, Fransızca, Rusça ve Çince dillerinde kullanılabilir.

---

## Kurulum

### GitHub Sürümleri

1. [Sürümler sayfasına](https://github.com/Vigno04/sharkord-android/releases/latest) gidin.
2. Cihazınızın mimarisine uygun APK'yı indirin (güncel telefonların çoğu için `sharkord-v8a.apk` ya da `sharkord-universal.apk` seçeneğini seçin).
3. İndirilen `.apk` dosyasını Android cihazınızda açıp yükleyin.

> **F-Droid**: Paketleme şu anda F-Droid incelemesi altındadır.

---

## Kaynaktan derleme

**Gereksinimler**: Android SDK (API 37.1), JDK 17+, Android 9.0+ (API 28) hedef cihaz veya emülatör.

```bash
git clone https://github.com/Vigno04/sharkord-android.git
cd sharkord-android

# Birim testlerini çalıştır
./gradlew testDebugUnitTest

# Hata ayıklama APK'larını derle
./gradlew assembleDebug
```

---

## Katkıda bulunma

Hata raporları, çeviriler ve pull request'ler her zaman memnuniyetle karşılanır! [CONTRIBUTING.md](CONTRIBUTING.md) dosyasına göz atın veya bir [issue](https://github.com/Vigno04/sharkord-android/issues) açın.

## Destek

Sharkord Android'i faydalı buluyorsanız depoya yıldız vermeyi veya başkalarının da keşfetmesine yardımcı olmak için katkıda bulunmayı düşünün.

## Lisans

[MIT Lisansı](LICENSE) altında yayımlanmıştır.
