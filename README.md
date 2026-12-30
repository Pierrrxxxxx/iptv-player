# IPTV Player

**Pemutar IPTV native yang ringan untuk Android TV dan HP — APK rilisnya sekitar 2 MB.**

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

- **APK release ±2 MB** — native Kotlin + Compose for TV, tanpa WebView dan tanpa SDK iklan/analytics.
- **Codec bawaan Android lewat Media3 ExoPlayer**, tanpa library FFmpeg/native besar.
- **R8 minify + resource shrinking** aktif di build release.
- **Playlist tidak dibundel**: APK hanya menyimpan URL playlist, konfigurasi repo GitHub, dan token read-only yang dienkripsi Android Keystore di perangkat.

## Fitur

| Fitur | Keterangan |
|---|---|
| Playlist M3U/M3U8 | Input URL playlist, disimpan di `SharedPreferences` perangkat; parser membaca `group-title`, `#EXTGRP`, `tvg-name`, `tvg-logo`, nama channel, dan URL stream. |
| Multi-playlist | Tambah, ganti nama, edit URL, hapus, dan pilih playlist aktif. Playlist lama otomatis dimigrasikan; favorit dan kategori tersembunyi disimpan per playlist. |
| Kelola kategori | Sembunyikan/tampilkan kategori lewat layar `Kelola Kategori`; pengaturan disimpan per playlist. |
| Header stream | `User-Agent`, `Referer`, `Origin`, dan header tambahan (misalnya token sesi) dibaca dari `#KODIPROP:inputstream.adaptive.stream_headers` (pemisah `\|` atau `&`), `#EXTHTTP:{json}`, `#EXTVLCOPT`, atribut `#EXTINF`, dan suffix URL stream, lalu dikirim saat memutar. Nama header dinormalisasi/didedup case-insensitive; value kosong diabaikan. |
| Format video | HLS, DASH, progressive (MP4/MP3), dan MPEG-TS; redirect lintas protokol diizinkan. |
| DRM Widevine & ClearKey | Parser membaca DRM dari `#KODIPROP` (`license_type`, `license_key=URL\|Header=Nilai`, `KID:KEY` ClearKey termasuk `KID:KEY&User-Agent=...`) maupun suffix URL `\|license_type=...&license_key=...` (format playlist `dhanytv` / `playlist-rumah`). Widevine diteruskan ke `MediaItem.DrmConfiguration`; ClearKey mendukung `KID:KEY` lokal (satu atau beberapa pasangan) untuk DASH `.mpd` atau license URL. Parser DASH ClearKey selalu memakai KID dari playlist. Header tidak pernah ditulis ke log. Di **Pengaturan → DRM per Channel** bisa mengisi manual license URL Widevine, ClearKey `KID:KEY`, atau header per channel secara lokal. Error pemutar menampilkan kode error, HTTP status, dan dukungan Widevine (L1/L3) atau ClearKey perangkat. Channel tanpa DRM tetap berjalan normal. |
| Daftar channel | Sidebar kategori + grid 4 kolom, kanvas TV 960×540dp dengan `LocalDensity` yang menyesuaikan layar, aman terhadap safe area/notch. |
| Kartu channel | Judul dan subjudul diambil dari nama M3U: `RCTI (Vision+)` menjadi **RCTI** / **Vision+**; badge inisial dipakai saat `tvg-logo` kosong/gagal; logo channel dimuat dengan Coil (Fit, cache memori + disk, decode sesuai ukuran kartu). |
| Favorit lokal | Tahan **OK** remote atau tahan sentuh pada kartu; disimpan lokal, muncul di kategori `★ Favorit`, dan diurutkan paling atas di kategorinya. |
| Sinkron playlist GitHub private | Owner, repo, path `playlist.json` (`[{"id","name","url"}]`) atau `playlist.m3u` (file M3U lokal berisi channel), dan fine-grained token read-only diisi di **Pengaturan → Sinkron GitHub**. Playlist diambil lewat GitHub Contents API (`Accept: application/vnd.github.raw+json`) saat app dibuka, tiap 15 menit, dan lewat tombol **Sinkron sekarang**. Kalau gagal, salinan lokal tetap dipakai. Playlist lokal yang ditambah sendiri tidak dihapus; entri dengan `id` atau `url` sama dengan playlist lama digabung jadi satu entri. Token dienkripsi Android Keystore, tidak masuk log, backup, atau repo. |
| Error yang jelas | Error sinkron GitHub menampilkan nama class exception dan kode HTTP di UI dan Logcat tanpa mencetak token. Overlay pemutar menampilkan kode error, penyebab, status HTTP, dan host saja (tanpa URL lengkap). |
| Pemutar immersive | Fullscreen landscape, status/navigation bar disembunyikan, layar tetap menyala selama memutar. |
| Pengaturan DRM | Menu **DRM per Channel** di Pengaturan berisi daftar channel playlist; tiap channel bisa diberi override license URL Widevine, ClearKey `KID:KEY`, atau header manual yang disimpan di perangkat dan dipakai saat memutar. |
| Overlay auto-hide | Nama channel, resolusi video, dan tombol hilang setelah 4 detik; ketuk layar atau tekan OK untuk menampilkan lagi. |
| Resolusi & ukuran video | Resolusi ditampilkan di overlay (`1920x1080 · FHD`); tombol `Fit`, `Zoom`, `Stretch` (default `Fit`), pilihan disimpan di perangkat. |
| Volume halus | Volume media sistem tetap dipakai untuk langkah normal; setelah langkah terendah, volume turun halus lewat 13 tingkat gain ExoPlayer sampai ±2% dari langkah terendah sehingga suara tetap bisa sangat pelan. Nilai tersimpan di perangkat dan audio mengikuti audio focus sistem. |
| Auto reconnect | Saat error jaringan/stream putus/buffering >10 detik: coba ulang dengan jeda 2, 4, 8 detik, maksimal 5 kali; langsung coba lagi saat koneksi kembali; live kembali ke posisi live. HTTP 401/403/404 tidak di-retry otomatis dan menampilkan tombol **Coba lagi**. |
| Update dari app | Tombol `Cek update` membaca daftar GitHub Releases (termasuk pre-release), membandingkan versi, menampilkan dialog, mengunduh APK dengan progress, lalu membuka installer lewat FileProvider; Android 8+ meminta izin `REQUEST_INSTALL_PACKAGES`. |
| Pengaturan | Satu tombol **Pengaturan** di sidebar membuka panel berisi Kelola Playlist, Kelola Kategori, DRM per Channel, Ubah URL, Sinkron GitHub, dan Cek update; Back menutup panel dan mengembalikan fokus ke tombol. |
| Remote & sentuh | Semua tombol dan kartu memakai `Modifier.clickable` native; fokus remote terlihat jelas dan tetap bisa disentuh di HP. |
| Launcher | Muncul di launcher Android TV (`LEANBACK_LAUNCHER`) dan launcher HP (`LAUNCHER`), dengan ikon dan banner TV kustom. |

## Cara install

APK tersedia di halaman [GitHub Releases](https://github.com/Pierrrxxxxx/iptv-player/releases). Versi aplikasi saat ini **1.0.0**; APK release bertanda tangan juga diunggah sebagai artifact GitHub Actions saat `main` di-build. Tag rilis `v1.0.0` belum dibuat.

### Android TV

1. Unduh `app-release.apk` dari halaman Releases, artifact GitHub Actions, atau salin lewat USB/jaringan.
2. Aktifkan izin **Install unknown apps** untuk aplikasi yang dipakai membuka APK.
3. Buka APK dan pilih **Install**.
4. Jalankan **IPTV Player** dari launcher Android TV; aplikasi muncul dengan banner TV.

### HP Android

1. Unduh `app-release.apk` dari halaman Releases atau artifact GitHub Actions.
2. Izinkan **Install unknown apps** untuk browser/file manager saat diminta.
3. Buka APK, install, lalu buka **IPTV Player**.
4. Aplikasi berjalan landscape; semua kontrol bisa disentuh dan juga mendukung D-pad.

> Butuh **Android 7.0+ (API 24)**. CA sistem tetap dipercaya; app hanya menambahkan trust anchor `ISRG Root X1` bawaan app agar `api.github.com` tetap terverifikasi di Android 7.0. Rantai sertifikat yang dicek: `*.github.com` → Let's Encrypt `YE2` → ISRG `Root YE` → `ISRG Root X2` (cross-sign) → `ISRG Root X1`. Jangan memasang APK dari signing key berbeda di atas instalasi lama; uninstall dulu bila perlu.

## Sinkron playlist dari repo GitHub private

Playlist bisa dikelola dari satu file di repo GitHub private, tanpa server sendiri.

1. Buat repo **private** (misalnya `playlist-rumah`) dan salah satu file berikut:
   - `playlist.json` berisi daftar URL playlist:

     ```json
     [
       {"id": "utama", "name": "Playlist Utama", "url": "https://contoh.example/playlist.m3u"},
       {"id": "kedua", "name": "Playlist Kedua", "url": "https://contoh.example/kedua.m3u"}
     ]
     ```

   - `playlist.m3u` berisi file M3U lokal dengan channel langsung di dalamnya:

     ```m3u
     #EXTM3U
     #EXTINF:-1 tvg-id="contoh-1" group-title="Rumah",Contoh Channel
     https://contoh.example/stream.m3u8
     ```

2. Buat **fine-grained personal access token** di GitHub yang hanya punya akses ke repo tersebut dengan izin **Contents: Read-only** (tidak perlu izin lain).
3. Di TV/HP buka **Pengaturan → Sinkron GitHub**, isi **Owner**, **Repo**, **Path** (`playlist.json` atau `playlist.m3u`), dan **Token** — token bisa ditempel manual atau diimpor dari file `.txt` berisi token saja lewat tombol **Impor Token (.txt)** — lalu pilih **Simpan**.
4. File diambil lewat GitHub Contents API (`https://api.github.com/repos/{owner}/{repo}/contents/{path}` dengan `Accept: application/vnd.github.raw+json` dan `Authorization: Bearer <token>`). Sinkron berjalan otomatis saat app dibuka, tiap 15 menit selama app hidup, dan lewat tombol **Sinkron sekarang**.

Catatan:

- Kalau fetch gagal (offline, token ditolak, repo/path tidak ada, rate limit, atau format salah), daftar playlist lokal terakhir tetap dipakai dan error ditampilkan tanpa token.
- Mode `playlist.m3u`: file dibaca sebagai M3U (terdeteksi dari ekstensi `.m3u`/`.m3u8` atau diawali `#EXTM3U`), channel disimpan lokal di perangkat, dan muncul sebagai satu playlist hasil sinkron. Path diisi `playlist.m3u`; file ini menggantikan playlist hasil sinkron sebelumnya (playlist lokal milikmu tetap aman).
- Playlist yang ditambah sendiri di perangkat tidak dihapus. Playlist hasil sinkron sebelumnya di-update berdasarkan `id`; kalau hilang dari file remote baru dihapus. Entri `playlist.json` yang `id` atau `url`-nya sama dengan playlist lama dari sistem server sebelumnya digabung menjadi satu entri, bukan diduplikasi.
- Token read-only dienkripsi AES-GCM dengan kunci Android Keystore (tidak bisa diekspor) dan tidak ditulis ke log, backup, atau repo. Menghapus konfigurasi juga menghapus kunci dan ciphertext token.
- **Rahasia**: jangan pernah commit token ke repo. Token hanya diisi di perangkat.

## Tombol remote

| Layar | Tombol | Aksi |
|---|---|---|
| Daftar channel | Atas / Bawah / Kiri / Kanan | Pindah fokus kategori atau kartu channel |
| Daftar channel | OK | Putar channel yang difokuskan |
| Daftar channel | Tahan OK | Tambah/hapus channel dari Favorit |
| Daftar channel | Back | Keluar aplikasi |
| Saat memutar | Atas / Bawah | Channel sebelumnya / berikutnya, tetap jalan walau overlay tersembunyi |
| Saat memutar | OK | Tampilkan overlay saat tersembunyi; pilih tombol saat overlay tampil |
| Saat memutar | Kiri / Kanan | Pindah fokus antar tombol overlay; saat overlay tersembunyi, kecilkan/perbesar volume |
| Saat memutar | Tombol volume | Ubah volume media; di langkah terendah turun halus sampai suara sangat pelan |
| Saat memutar | Back | Tutup overlay; tekan lagi saat overlay tersembunyi untuk kembali ke daftar channel |
| Layar sentuh | Ketuk layar | Tampilkan / sembunyikan overlay |
| Layar sentuh | Tahan kartu channel | Tambah/hapus Favorit |
| Overlay pemutar | Sebelumnya / Daftar Channel / Berikutnya / Ukuran | Ganti channel, kembali ke daftar, atau putar ukuran video `Fit → Zoom → Stretch` |

## Teknologi

- **Bahasa:** Kotlin 2.0.21
- **UI:** Jetpack Compose for TV (`androidx.tv:tv-material` 1.0.1, Compose BOM 2024.12.01)
- **Pemutar:** Media3 ExoPlayer 1.5.1 + HLS + DASH + extractor progressive/MPEG-TS
- **Sinkron GitHub:** GitHub Contents API + Android Keystore (AES-GCM)
- **Lainnya:** Kotlin Coroutines, `SharedPreferences` untuk playlist/favorit/ukuran video/volume halus/konfigurasi GitHub, token terenkripsi Keystore
- **Android:** `minSdk 24` (Android 7.0), `targetSdk 35`, `usesCleartextTraffic` aktif untuk stream playlist
- **Build:** Gradle 8.9, Android Gradle Plugin 8.7.3, JDK 17, R8 minify + resource shrinking untuk release

## Build lewat GitHub Actions

Workflow build ada di [`.github/workflows/build-debug.yml`](.github/workflows/build-debug.yml):

| Trigger | Job | Hasil |
|---|---|---|
| Push ke `main` | `build-debug` | Test + `app-debug.apk`, upload artifact `iptv-player-debug-apk` |
| Push ke `main` | `build-release` | Test + `app-release.apk` R8 bertanda tangan, verifikasi sertifikat sama dengan rilis alpha, upload artifact `iptv-player-release-apk` |
| Push branch lain / PR | `build-debug` | Test dan artifact debug |
| Push tag `v*` | `build-release` | Artifact release + **GitHub Release** dengan `app-release.apk` terlampir (tag mengandung `alpha`/`beta` otomatis pre-release) |

- Signing debug dan release memakai keystore yang sama dengan rilis alpha, disimpan hanya di GitHub Secrets: `DEBUG_KEYSTORE_BASE64`, `DEBUG_KEYSTORE_PASSWORD`, `DEBUG_KEY_ALIAS`.
- Workflow release memverifikasi SHA-256 sertifikat publik APK terhadap sertifikat rilis alpha sebelum artifact diunggah.
- Tidak ada keystore, password, atau secret yang disimpan di repo.

Contoh build lokal (butuh JDK 17 dan Android SDK):

```bash
./gradlew testDebugUnitTest assembleDebug
./gradlew testDebugUnitTest assembleRelease
```

Untuk release bertanda tangan di lokal, set environment variable `DEBUG_KEYSTORE_PATH`, `DEBUG_KEYSTORE_PASSWORD`, dan `DEBUG_KEY_ALIAS`; tanpa itu build lokal tidak memakai keystore CI.

## Roadmap

| Rencana | Status |
|---|---|
| Pencarian channel | Belum |
| EPG / TV guide dari `url-tvg` | Belum |
| Dukungan DRM | Widevine (L1/L3) dan ClearKey sudah |
| Picture-in-Picture | Belum |
| Kunci orang tua / PIN | Belum |
| Sinkronisasi favorit antar perangkat | Belum |
| Tema terang / kustom warna | Belum |

## Disclaimer

Aplikasi ini **hanya pemutar (player) IPTV**. Aplikasi ini **tidak menyediakan, meng-host, menjual, atau membundel channel, playlist, atau stream apa pun**. Pengguna memasukkan URL playlist sendiri dan bertanggung jawab penuh atas legalitas serta hak penggunaan konten yang diputar.

## Lisensi

[MIT License](LICENSE) © 2026 [Pierrrxxxxx](https://github.com/Pierrrxxxxx)
