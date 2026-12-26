# IPTV Player

**Pemutar IPTV native yang ringan untuk Android TV dan HP — APK rilisnya cuma sekitar 2 MB.**

<p align="center">
  <a href="https://github.com/Pierrrxxxxx/iptv-player/releases">
    <img src="https://img.shields.io/github/v/release/Pierrrxxxxx/iptv-player?include_prereleases&label=rilis&color=60A5FA" alt="Rilis terbaru">
  </a>
  <a href="https://github.com/Pierrrxxxxx/iptv-player/actions/workflows/build-debug.yml">
    <img src="https://github.com/Pierrrxxxxx/iptv-player/actions/workflows/build-debug.yml/badge.svg?branch=main" alt="Status build">
  </a>
  <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 7.0+">
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/lisensi-MIT-yellow.svg" alt="Lisensi MIT">
  </a>
</p>

<p align="center">
  <img src="docs/screenshot-daftar-channel.png" alt="Tampilan Daftar Channel IPTV Player" width="100%">
</p>

<p align="center"><em>Tampilan Daftar Channel di kanvas TV 960×540dp: sidebar kategori, grid 4 kolom, dan fokus tile yang jelas.</em></p>

## Kenapa ringan?

- **APK release ±2 MB** — `app-release.apk` rilis `v0.2.0-alpha` berukuran 2,03 MB.
- **Native Kotlin + Jetpack Compose for TV**, tanpa WebView dan tanpa SDK iklan/analytics.
- **Codec bawaan Android lewat Media3 ExoPlayer**, tanpa library FFmpeg/native besar.
- **R8 minify + resource shrinking** aktif di build release.
- **Playlist tidak dibundel**: APK hanya menyimpan URL playlist yang kamu masukkan sendiri di perangkat.

## Fitur

| Fitur | Keterangan |
|---|---|
| Playlist M3U/M3U8 | Input URL playlist, disimpan di `SharedPreferences` perangkat; parser membaca `group-title`, `#EXTGRP`, `tvg-name`, `tvg-logo`, nama channel, dan URL stream. |
| Multi-playlist | Tambah, ganti nama, edit URL, hapus, dan pilih playlist aktif. Playlist lama otomatis dimigrasikan; favorit dan kategori tersembunyi disimpan per playlist. |
| Kelola kategori | Sembunyikan/tampilkan kategori lewat layar `Kelola Kategori`; pengaturan disimpan per playlist. |
| Header stream | `User-Agent` dan `Referer` dibaca dari `#EXTVLCOPT`, atribut `#EXTINF`, dan suffix header pada URL stream, lalu dikirim saat memutar. |
| Format video | HLS, DASH, progressive (MP4/MP3), dan MPEG-TS; redirect lintas protokol diizinkan. |
| Daftar channel | Sidebar kategori + grid 4 kolom, kanvas TV 960×540dp dengan `LocalDensity` yang menyesuaikan layar, aman terhadap safe area/notch. |
| Kartu channel | Judul dan subjudul diambil dari nama M3U: `RCTI (Vision+)` menjadi **RCTI** / **Vision+**; badge inisial dipakai saat `tvg-logo` kosong/gagal; logo channel dimuat dengan Coil (Fit, cache memori + disk, decode sesuai ukuran kartu). |
| Favorit lokal | Tahan **OK** remote atau tahan sentuh pada kartu; disimpan lokal, muncul di kategori `★ Favorit`, dan diurutkan paling atas di kategorinya. |
| Pemutar immersive | Fullscreen landscape, status/navigation bar disembunyikan, layar tetap menyala selama memutar. |
| Overlay auto-hide | Nama channel, resolusi video, dan tombol hilang setelah 4 detik; ketuk layar atau tekan OK untuk menampilkan lagi. |
| Resolusi video | Ditampilkan di overlay, contoh `1920x1080 · FHD`, dan ikut berubah saat kualitas stream berubah. |
| Ukuran video | Tombol `Fit`, `Zoom`, `Stretch` (default `Fit`), pilihan disimpan di perangkat. |
| Auto reconnect | Saat error jaringan/stream putus/buffering >10 detik: coba ulang dengan jeda 2, 4, 8 detik, maksimal 5 kali; langsung coba lagi saat koneksi kembali; live kembali ke posisi live. HTTP 401/403/404 tidak di-retry otomatis dan menampilkan tombol **Coba lagi**. |
| Error yang jelas | Overlay error menampilkan nama kode error, penyebab, status HTTP, dan host saja (tanpa URL lengkap). |
| Update dari app | Tombol `Cek update` membaca daftar GitHub Releases (termasuk pre-release), membandingkan versi, menampilkan dialog, mengunduh APK dengan progress, lalu membuka installer lewat FileProvider; Android 8+ meminta izin `REQUEST_INSTALL_PACKAGES`. |
| Pengaturan | Satu tombol **Pengaturan** di sidebar membuka panel berisi Kelola Playlist, Kelola Kategori, Ubah URL, dan Cek update; Back menutup panel dan mengembalikan fokus ke tombol. |
| Remote & sentuh | Semua tombol dan kartu memakai `Modifier.clickable` native; fokus remote terlihat jelas dan tetap bisa disentuh di HP. |
| Launcher | Muncul di launcher Android TV (`LEANBACK_LAUNCHER`) dan launcher HP (`LAUNCHER`). |

## Cara install

APK tersedia di halaman [GitHub Releases](https://github.com/Pierrrxxxxx/iptv-player/releases). Rilis terbaru saat ini adalah **`v0.3.1-alpha`** (pre-release).

### Android TV

1. Unduh `app-release.apk` dari halaman Releases (bisa lewat browser TV, aplikasi Downloader, atau salin lewat USB/jaringan).
2. Aktifkan izin **Install unknown apps** untuk aplikasi yang dipakai membuka APK.
3. Buka APK dan pilih **Install**.
4. Jalankan **IPTV Player** dari launcher Android TV; aplikasi muncul dengan banner TV.

### HP Android

1. Unduh `app-release.apk` dari halaman Releases.
2. Izinkan **Install unknown apps** untuk browser/file manager saat diminta.
3. Buka APK, install, lalu buka **IPTV Player**.
4. Aplikasi berjalan landscape; semua kontrol bisa disentuh dan juga mendukung D-pad.

> Butuh **Android 7.0+ (API 24)**. Kalau sebelumnya pernah memasang APK dari build lama dengan kunci signing berbeda, uninstall dulu sebelum memasang APK dari CI.

## Cara pakai

1. Buka aplikasi, masukkan URL playlist M3U/M3U8, lalu tekan **Simpan & Muat**.
2. Pilih kategori di sidebar, pilih channel, dan tekan **OK** atau sentuh kartunya untuk memutar.
3. Untuk mengganti playlist, tekan **Ubah URL** di sidebar.

### Tombol remote

| Layar | Tombol | Aksi |
|---|---|---|
| Daftar channel | Atas / Bawah / Kiri / Kanan | Pindah fokus kategori atau kartu channel |
| Daftar channel | OK | Putar channel yang difokuskan |
| Daftar channel | Tahan OK | Tambah/hapus channel dari Favorit |
| Daftar channel | Back | Keluar aplikasi |
| Saat memutar | Atas / Bawah | Channel sebelumnya / berikutnya, tetap jalan walau overlay tersembunyi |
| Saat memutar | OK | Tampilkan overlay saat tersembunyi; pilih tombol saat overlay tampil |
| Saat memutar | Kiri / Kanan | Pindah fokus antar tombol overlay |
| Saat memutar | Back | Tutup overlay; tekan lagi saat overlay tersembunyi untuk kembali ke daftar channel |
| Layar sentuh | Ketuk layar | Tampilkan / sembunyikan overlay |
| Layar sentuh | Tahan kartu channel | Tambah/hapus Favorit |
| Overlay pemutar | Sebelumnya / Daftar Channel / Berikutnya / Ukuran | Ganti channel, kembali ke daftar, atau putar ukuran video `Fit → Zoom → Stretch` |

## Teknologi

- **Bahasa:** Kotlin 2.0.21
- **UI:** Jetpack Compose for TV (`androidx.tv:tv-material` 1.0.1, Compose BOM 2024.12.01)
- **Pemutar:** Media3 ExoPlayer 1.5.1 + HLS + DASH + extractor progressive/MPEG-TS
- **Lainnya:** Kotlin Coroutines, `SharedPreferences` untuk playlist/favorit/ukuran video
- **Android:** `minSdk 24` (Android 7.0), `targetSdk 35`, `usesCleartextTraffic` aktif
- **Build:** Gradle 8.9, Android Gradle Plugin 8.7.3, JDK 17, R8 + resource shrinking untuk release

## Build lewat GitHub Actions

Workflow ada di [`.github/workflows/build-debug.yml`](.github/workflows/build-debug.yml):

| Trigger | Job | Hasil |
|---|---|---|
| Push ke `main`, pull request, atau manual | `build-debug` | Menjalankan unit test, membangun `app-debug.apk`, upload artifact `iptv-player-debug-apk` |
| Push tag `v*` | `build-release` | Menjalankan unit test, membangun release R8 bertanda tangan, upload artifact `iptv-player-release-apk`, lalu membuat **GitHub Release** dengan `app-release.apk` terlampir |

- Tag yang mengandung `alpha` atau `beta` otomatis ditandai **pre-release**.
- Signing memakai keystore yang sama untuk debug dan release; kredensial hanya disimpan di GitHub Secrets: `DEBUG_KEYSTORE_BASE64`, `DEBUG_KEYSTORE_PASSWORD`, `DEBUG_KEY_ALIAS`.
- Tidak ada keystore, password, atau secret yang disimpan di repo.

Contoh build lokal (butuh JDK 17 dan Android SDK):

```bash
./gradlew testDebugUnitTest assembleDebug
./gradlew testDebugUnitTest assembleRelease
```

Untuk release bertanda tangan di lokal, set environment variable `DEBUG_KEYSTORE_PATH`, `DEBUG_KEYSTORE_PASSWORD`, dan `DEBUG_KEY_ALIAS`; tanpa itu build lokal memakai debug keystore mesin setempat.

## Roadmap

| Rencana | Status |
|---|---|
| Pencarian channel | Belum |
| EPG / TV guide dari `url-tvg` | Belum |
| Dukungan DRM (Widevine/ClearKey) | Belum |
| Picture-in-Picture | Belum |
| Kunci orang tua / PIN | Belum |
| Sinkronisasi favorit antar perangkat | Belum |
| Tema terang / kustom warna | Belum |

## Disclaimer

Aplikasi ini **hanya pemutar (player) IPTV**. Aplikasi ini **tidak menyediakan, meng-host, menjual, atau membundel channel, playlist, atau stream apa pun**. Pengguna memasukkan URL playlist sendiri dan bertanggung jawab penuh atas legalitas serta hak penggunaan konten yang diputar.

## Lisensi

[MIT License](LICENSE) © 2026 [Pierrrxxxxx](https://github.com/Pierrrxxxxx)
