<div align="center">
  <img src="fastlane/metadata/android/en-US/images/icon.png" alt="Sharkord Android Icon" width="96" height="96" />
  <h1>Sharkord Android</h1>
  <p>A native, open-source Android client for self-hosted <a href="https://github.com/Sharkord/sharkord">Sharkord</a> servers.</p>

  <p>
    <a href="https://github.com/Vigno04/sharkord-android/releases/latest">
      <img src="https://img.shields.io/github/v/release/Vigno04/sharkord-android?style=flat-square" alt="Latest Release" />
    </a>
    <a href="LICENSE">
      <img src="https://img.shields.io/github/license/Vigno04/sharkord-android?style=flat-square" alt="MIT License" />
    </a>
    <img src="https://img.shields.io/badge/Android-9.0%2B%20(API%2028)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 9.0+" />
    <img src="https://img.shields.io/badge/Built%20with-Kotlin%20%26%20Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin & Jetpack Compose" />
  </p>

  <p><a href="README.md">English</a> • <a href="README.it.md">Italiano</a> • <a href="README.tr.md">Türkçe</a></p>
</div>

---

## Screenshots

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" alt="Login screen" width="250" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" alt="Channels & sidebar" width="250" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" alt="Voice & screen share" width="250" />
</p>

## Features

### Messaging & Media
- **Real-time Chat & Direct Messages** over tRPC WebSockets with typing indicators, unread badges, and message search.
- **Rich Formatting**: Send Markdown (`**bold**`, `*italic*`, `~~strike~~`, `` `code` ``, fenced code blocks) and view formatted HTML messages.
- **Threads, Replies, Reactions & Pinned Messages**: Full thread support, inline replies, emoji reactions (including custom server emojis and animated GIF/WebP), and pin management.
- **Attachments & Voice Notes**: Capture photos/videos, pick from gallery or files, record voice notes, and optionally compress media with hardware encoders before upload.
- **Link Embed Controls**: Hide individual previews, collapse extra embeds, or configure *Always show all embeds* / *Disable embeds* in Settings.

### Voice, Video & Screen Sharing
- **WebRTC / mediasoup Calls**: Join voice channels with foreground call controls (mute, deafen, disconnect) right from the notification shade.
- **Camera & Screen Sharing**: Configurable resolution, framerate, codec (`AV1`, `VP9`, `H264`, `VP8`), and screen-share degradation preference.
- **Audio Tuning**: Stereo microphone toggle, selectable audio bitrate (32–320 kbps), echo cancellation, noise suppression, auto gain control, and default audio route selection.
- **Floating Picture-in-Picture (PiP)**: Keep watching active video calls when leaving the app.

### Security & Reverse-Proxy Support
- **Biometric Unlock & Auto-Login**: Encrypted credential storage with fingerprint/biometric authentication.
- **Account Recovery Codes**: Save recovery codes on signup, reset forgotten passwords, or generate new codes anytime.
- **Reverse-Proxy / SSO Verification**: Automatically detects SSO or browser verification gates (e.g., Cloudflare Access, Authelia, Authentik, Pangolin) and opens an in-app WebView with shared cookies that closes automatically once verified.

### Server Administration
- Manage server settings, server icon, roles & permissions, channels, invites, custom emojis, storage, plugins, updates, and user moderation (Mod View, kick/ban, roles, and temporary password reset codes).

### Languages
Available in English, Italian, Turkish, Japanese, Czech, Spanish, French, Russian, and Chinese.

---

## Installation

### GitHub Releases
1. Go to the [Releases page](https://github.com/Vigno04/sharkord-android/releases/latest).
2. Download the APK matching your device architecture (most modern phones use `sharkord-v8a.apk`, or pick `sharkord-universal.apk`).
3. Open the downloaded `.apk` on your Android device to install it.

> **F-Droid**: Packaging is currently in review for F-Droid.

---

## Building from Source

**Requirements**: Android SDK (API 37), JDK 17+, Android 9.0+ (API 28) target device or emulator.

```bash
git clone https://github.com/Vigno04/sharkord-android.git
cd sharkord-android

# Run unit tests
./gradlew testDebugUnitTest

# Build debug APKs
./gradlew assembleDebug
```

---

## Contributing

Bug reports, translations, and pull requests are always welcome! See [CONTRIBUTING.md](CONTRIBUTING.md) or open an [issue](https://github.com/Vigno04/sharkord-android/issues).

## Support

If you find Sharkord Android useful, consider starring the repository or contributing to help others discover it.

If you'd like to help cover dev tools, testing hardware, and electricity bills :(, voluntary one-time tips are always appreciated *(no perks attached)*:

[![Sponsor on GitHub](https://img.shields.io/badge/Sponsor-GitHub%20Sponsors-0f172a?style=flat-square&logo=githubsponsors&logoColor=ea4aaa&labelColor=1e293b)](https://github.com/sponsors/Vigno04)
[![Support on Ko-fi](https://img.shields.io/badge/Support-Ko--fi-0f172a?style=flat-square&logo=ko-fi&logoColor=ffffff&labelColor=1e293b)](https://ko-fi.com/vigno04)

## License

Released under the [MIT License](LICENSE).
