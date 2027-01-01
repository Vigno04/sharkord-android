<div align="center">
  <img src="fastlane/metadata/android/en-US/images/icon.png" alt="Icona di Sharkord Android" width="96" height="96" />
  <h1>Sharkord Android</h1>
  <p>Un client Android nativo e open-source per server <a href="https://github.com/Sharkord/sharkord">Sharkord</a> self-hosted.</p>

  <p>
    <a href="https://github.com/Vigno04/sharkord-android/releases/latest">
      <img src="https://img.shields.io/github/v/release/Vigno04/sharkord-android?style=flat-square" alt="Ultima versione" />
    </a>
    <a href="LICENSE">
      <img src="https://img.shields.io/github/license/Vigno04/sharkord-android?style=flat-square" alt="Licenza MIT" />
    </a>
    <img src="https://img.shields.io/badge/Android-9.0%2B%20(API%2028)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 9.0+" />
    <img src="https://img.shields.io/badge/Built%20with-Kotlin%20%26%20Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Realizzato con Kotlin e Jetpack Compose" />
  </p>

  <p><a href="README.md">English</a> • <a href="README.it.md">Italiano</a> • <a href="README.tr.md">Türkçe</a></p>
</div>

---

## Screenshot

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" alt="Schermata di accesso" width="250" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" alt="Canali e barra laterale" width="250" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" alt="Voce e condivisione schermo" width="250" />
</p>

## Funzionalità

### Messaggistica e Media
- **Chat in tempo reale e messaggi diretti** tramite WebSocket tRPC, con indicatori di scrittura, badge di messaggi non letti e ricerca nei messaggi.
- **Formattazione avanzata**: invia Markdown (`**grassetto**`, `*corsivo*`, `~~barrato~~`, `` `codice` ``, blocchi di codice) e visualizza messaggi HTML formattati.
- **Thread, risposte, reazioni e messaggi fissati**: supporto completo ai thread, risposte in linea, reazioni emoji (incluse emoji personalizzate del server e GIF/WebP animate) e gestione dei messaggi fissati.
- **Allegati e note vocali**: scatta foto/video, scegli dalla galleria o dai file, registra note vocali e comprimi facoltativamente i media con encoder hardware prima del caricamento.
- **Controlli anteprime link**: nascondi singole anteprime, comprimi le anteprime aggiuntive o configura *Mostra sempre tutte le anteprime* / *Disabilita anteprime* nelle Impostazioni.

### Voce, Video e Condivisione schermo
- **Chiamate WebRTC / mediasoup**: entra nei canali vocali con controlli in primo piano (disattiva microfono, disattiva audio, disconnetti) direttamente dalla tendina delle notifiche.
- **Fotocamera e condivisione schermo**: risoluzione, frame rate, codec (`AV1`, `VP9`, `H264`, `VP8`) e preferenza di degradazione della condivisione schermo configurabili.
- **Regolazione audio**: microfono stereo attivabile/disattivabile, bitrate audio selezionabile (32–320 kbps), cancellazione dell'eco, soppressione del rumore, controllo automatico del guadagno e selezione dell'uscita audio predefinita.
- **Picture-in-Picture (PiP) flottante**: continua a seguire le videochiamate attive anche quando esci dall'app.

### Sicurezza e supporto Reverse Proxy
- **Sblocco biometrico e accesso automatico**: archiviazione crittografata delle credenziali con autenticazione tramite impronta digitale/biometria.
- **Codici di recupero account**: salva i codici di recupero in fase di registrazione, reimposta password dimenticate o genera nuovi codici in qualsiasi momento.
- **Verifica Reverse Proxy / SSO**: rileva automaticamente SSO o schermate di verifica browser (es. Cloudflare Access, Authelia, Authentik, Pangolin) e apre una WebView integrata con cookie condivisi che si chiude automaticamente a verifica completata.

### Amministrazione del server
- Gestisci impostazioni e icona del server, ruoli e permessi, canali, inviti, emoji personalizzate, archiviazione, plugin, aggiornamenti e moderazione utenti (Vista Moderatore, espulsione/ban, ruoli e codici temporanei di reimpostazione password).

### Lingue
Disponibile in inglese, italiano, turco, giapponese, ceco, spagnolo, francese, russo e cinese.

---

## Installazione

### GitHub Releases
1. Vai alla pagina [Releases](https://github.com/Vigno04/sharkord-android/releases/latest).
2. Scarica l'APK adatto all'architettura del tuo dispositivo (la maggior parte dei telefoni moderni usa `sharkord-v8a.apk`, oppure scegli `sharkord-universal.apk`).
3. Apri il file `.apk` scaricato sul tuo dispositivo Android per installarlo.

> **F-Droid**: il pacchetto è attualmente in fase di revisione per F-Droid.

---

## Compilazione da sorgente

**Requisiti**: Android SDK (API 37.1), JDK 17+, dispositivo o emulatore Android 9.0+ (API 28).

```bash
git clone https://github.com/Vigno04/sharkord-android.git
cd sharkord-android

# Esegui i test unitari
./gradlew testDebugUnitTest

# Compila gli APK di debug
./gradlew assembleDebug
```

---

## Contribuire

Segnalazioni di bug, traduzioni e pull request sono sempre benvenute! Consulta [CONTRIBUTING.md](CONTRIBUTING.md) oppure apri una [issue](https://github.com/Vigno04/sharkord-android/issues).

## Supporto

Se trovi utile Sharkord Android, considera di mettere una stella al repository o di contribuire per farlo scoprire ad altri.

## Licenza

Rilasciato sotto [Licenza MIT](LICENSE).
