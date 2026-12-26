# IPTV Player

Pemutar IPTV Android TV berbasis Kotlin dan Jetpack Compose for TV.

## Fitur

- Input URL playlist M3U/M3U8 yang disimpan lokal di perangkat.
- Parser M3U untuk mengambil nama channel, URL stream, dan kategori (`group-title` / `#EXTGRP`).
- Daftar channel dikelompokkan per kategori dengan grid 4 kolom; kanvas UI mengikuti TV 960x540dp dan diskalakan proporsional di layar lebih pendek.
- Favorit channel (tahan OK remote atau tahan sentuh) disimpan lokal, tampil di kategori `★ Favorit`, dan muncul paling atas di kategorinya.
- Judul dan subjudul kartu channel diambil dari nama M3U: `RCTI (Vision+)` menjadi judul `RCTI` dan subjudul `Vision+`.
- Pemutaran fullscreen HLS, DASH, progressive (MP4/MP3), dan MPEG-TS dengan Media3 ExoPlayer; playback baru dimulai setelah channel dipilih.
- Header `User-Agent` dan `Referer` dibaca dari `#EXTVLCOPT`, atribut `#EXTINF`, dan suffix `|User-Agent=...|Referer=...` pada URL stream, lalu dikirim saat memutar.
- Error pemutar ditampilkan di layar (nama kode error, penyebab, status HTTP, dan host saja tanpa URL lengkap) dengan tombol `Coba lagi`.
- Overlay pemutar menampilkan resolusi video yang sedang diputar (contoh `1920x1080 · FHD`) dan ikut berubah saat kualitas stream berubah.
- Auto reconnect saat error jaringan/stream putus/buffering >10 detik dengan jeda 2, 4, 8 detik (maksimal 5 kali), langsung mencoba lagi saat koneksi kembali, dan otomatis kembali ke posisi live untuk stream live. HTTP 401/403/404 tidak di-retry otomatis.
- Pemutar fullscreen immersive (status bar & navigation bar tersembunyi), orientasi landscape, dan layar tetap menyala selama memutar.
- Overlay nama channel dan tombol hilang otomatis setelah 4 detik; ketuk layar atau tekan OK remote untuk menampilkannya lagi.
- Ganti channel saat memutar dengan tombol atas/bawah remote, bahkan saat overlay tersembunyi.
- Tombol ukuran video `Fit`, `Zoom`, `Stretch` (default `Fit`); pilihan disimpan di perangkat.
- Seluruh kontrol dapat digunakan dengan D-pad dengan fokus yang jelas, dan tetap bisa disentuh di HP.
- Muncul di launcher Android TV (`LEANBACK_LAUNCHER`) dengan banner TV dan launcher HP (`LAUNCHER`).

## Kontrol

- **Daftar channel:** atas/bawah untuk berpindah channel, OK untuk memutar, `Ubah URL` untuk mengganti playlist.
- **Saat memutar:** atas/bawah untuk channel sebelumnya/berikutnya, kiri/kanan untuk berpindah fokus tombol, OK untuk memilih, Back untuk menutup overlay (tekan Back lagi saat overlay tersembunyi untuk kembali ke daftar channel).
- **Layar sentuh HP:** ketuk layar untuk menampilkan/menyembunyikan overlay, lalu gunakan tombol `Sebelumnya`, `Daftar Channel`, `Berikutnya`, dan ukuran video (`Fit`/`Zoom`/`Stretch`).

## Spesifikasi teknis

- Kotlin, Jetpack Compose for TV (`androidx.tv:tv-material`), Media3 ExoPlayer + HLS + DASH + extractor progressive/MPEG-TS
- `minSdk 24`, `targetSdk 35`
- `usesCleartextTraffic` aktif
- URL playlist disimpan di `SharedPreferences` perangkat dan tidak pernah ditulis ke repo

## Build dan signing

Workflow `.github/workflows/build-debug.yml` menjalankan unit test, membangun APK debug, dan mengunggah `app-debug.apk` sebagai artifact `iptv-player-debug-apk` pada push ke `main`, pull request, atau trigger manual.

Push tag `v*` (contoh `v0.2.0-alpha`) menjalankan job release: membangun APK release bertanda tangan dengan R8/minify + shrink resources dan membuat GitHub Release dengan APK terlampir. Tag yang mengandung `alpha` atau `beta` otomatis ditandai sebagai pre-release. APK release juga diunggah sebagai artifact `iptv-player-release-apk`.

APK debug dan release di CI ditandatangani dengan keystore yang sama di setiap build. Keystore dan kredensialnya hanya disimpan di GitHub Secrets:

- `DEBUG_KEYSTORE_BASE64` — file keystore PKCS12 yang di-encode base64
- `DEBUG_KEYSTORE_PASSWORD` — password keystore sekaligus key
- `DEBUG_KEY_ALIAS` — alias key

Tidak ada keystore, password, atau secret yang disimpan di repo. Build lokal tanpa environment variable tersebut akan memakai debug keystore default mesin lokal.

Catatan: APK dari build sebelum signing CI ini memakai key sementara yang berbeda, jadi perlu di-uninstall sekali sebelum memasang APK baru. Setelah itu APK dari CI bisa memperbarui versi sebelumnya.
