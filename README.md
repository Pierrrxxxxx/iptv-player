# IPTV Player

Pemutar IPTV Android TV tahap 1: memutar satu URL HLS tes publik secara fullscreen.

## Spesifikasi

- Kotlin + Jetpack Compose for TV (`androidx.tv:tv-material`)
- Media3 ExoPlayer dengan dukungan HLS
- `minSdk 24`, `targetSdk 35`
- Muncul di launcher Android TV (`LEANBACK_LAUNCHER`) dengan banner TV dan launcher HP (`LAUNCHER`)
- `usesCleartextTraffic` aktif
- Hanya memutar satu stream HLS tes publik, tanpa kontrol atau fitur tambahan

## Build

APK debug dibangun otomatis oleh GitHub Actions (`.github/workflows/build-debug.yml`) pada setiap push ke `main`, pull request, atau trigger manual. Workflow mengunggah `app-debug.apk` sebagai artifact `iptv-player-debug-apk`.

Build lokal (opsional):

```bash
./gradlew assembleDebug
```
