# AGENTS.md — IPTV Player

Dokumen ini merangkum tujuan, struktur, cara build, keputusan, riwayat yang gagal, status, dan next step proyek. Ditulis dari seluruh session OpenCode di workspace ini + pengecekan kode repo per 29 Desember 2026.

## Peran

- Kalo lu OpenCode: fokus fitur, logic, data. UI seadanya. File bersama (config, dependency, navigasi) cuma lu yang ubah.
- Kalo lu Antigravity: fokus UI/layout/styling. Jangan ubah logic.

## Alur kerja (tiap tugas)

1. Sebelum mulai, baca HANDOFF.md.
2. Jangan edit area agent lain. Kalo butuh, catat di HANDOFF.md.
3. Selesai: build, update HANDOFF.md, commit.

## Aturan kepemilikan agent

- **OpenCode** pegang **fitur, logic, data**.
- **Agy** pegang **UI/layout/styling**.
- **Jangan edit area agent lain.** Kalau butuh perubahan di area lain, catat di `HANDOFF.md`.
- **File bersama (config, dependency, navigasi) cuma diubah OpenCode.**
- Area OpenCode (contoh): parser M3U, penyimpanan data/`SharedPreferences`, repository/network client, sinkron playlist GitHub, updater logic, error/resolusi/scale logic, unit test.
- Area Agy (contoh): komponen Compose, layout/focus visual, warna, tipografi, spacing, design token, tampilan layar/dialog, aset visual.
- File bersama (hanya OpenCode): `settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`, semua file `gradle*`/wrapper, `.github/workflows/*`, `AndroidManifest.xml`, `proguard-rules.pro`, serta **navigasi** (`MainActivity.kt`, `enum AppScreen` dan perpindahan layar di `IptvApp.kt`).
- Jika file UI juga berisi state/logic (misalnya `IptvApp.kt`, `PlayerScreen.kt`, `GitHubSyncScreen.kt`), Agy hanya mengubah bagian tampilan/layout/styling; perubahan logic/fitur/navigasi diminta lewat `HANDOFF.md` untuk dikerjakan OpenCode.

## Aturan repo & eksekusi

- Repo **publik**: jangan pernah menulis password, token, API key, keystore, `.env`, atau URL playlist pribadi ke file, commit, log, maupun pesan error.
- Keystore signing hanya ada di GitHub Secrets: `DEBUG_KEYSTORE_BASE64`, `DEBUG_KEYSTORE_PASSWORD`, `DEBUG_KEY_ALIAS`.
- **Jangan build/test Gradle di HP.** Semua build dan test lewat GitHub Actions; commit, push, lalu pantau dengan `gh run watch`. Kalau gagal, baca `gh run view --log-failed`.
- Jangan membuat tag/release kecuali diminta eksplisit.

## Tujuan app

IPTV Player adalah pemutar IPTV native yang ringan (±2 MB) untuk **Android TV dan HP Android 7.0+ (minSdk 24)**:

- Pengguna memasukkan URL playlist M3U/M3U8 sendiri (app tidak menyediakan/meng-host channel).
- Playlist lintas format: HLS, DASH, progressive (MP4/MP3), MPEG-TS; header `User-Agent`/`Referer` dibaca dari M3U/`#EXTVLCOPT`/suffix URL.
- UI TV kanvas 960×540dp (skala via `LocalDensity`), sidebar kategori, grid 4 kolom, D-pad + sentuh, fokus jelas.
- Fitur: multi-playlist, favorit lokal, kelola kategori tersembunyi, logo channel (Coil), overlay pemutar auto-hide 4 detik, resolusi video, ukuran video Fit/Zoom/Stretch, auto reconnect, update dari GitHub Releases via FileProvider.
- Sinkron playlist dari repo GitHub private lewat Contents API (`Accept: application/vnd.github.raw+json`): owner, repo, path `playlist.json` format `[{"id","name","url"}]` atau `playlist.m3u` file M3U lokal (channel disimpan di SharedPreferences), fine-grained token read-only. Cek saat app dibuka, tiap 15 menit, dan tombol Sinkron sekarang; fallback ke salinan lokal. Token dienkripsi Android Keystore (AES-GCM), tidak masuk log/backup/repo.

## Struktur

```text
.
├── app/                              # Modul Android (Kotlin, Compose for TV, Media3)
│   ├── build.gradle.kts              # minSdk 24, targetSdk 35, version 1.0.0 (code 7), signing CI, R8
│   ├── proguard-rules.pro            # keep factory HLS/DASH Media3 + nama exception GitHub
│   └── src/
│       ├── main/java/com/example/iptvplayer/
│       │   ├── MainActivity.kt        # activity landscape, immersive, root theme
│       │   ├── IptvApp.kt             # root state, routing AppScreen, layar daftar/setup, dialog
│       │   ├── M3uParser.kt           # parser M3U: kategori, tvg-logo, header, URL, KODIPROP DRM
│       │   ├── DrmConfig.kt           # model DRM, parser license_key/header, JSON override lokal
│       │   ├── WidevineSupport.kt     # deteksi dukungan Widevine + level L1/L3
│       │   ├── PlaylistRepository.kt  # fetch playlist via HttpURLConnection
│       │   ├── PlaylistStorage.kt     # SharedPreferences: playlist, favorit, kategori, DRM override, config GitHub
│       │   ├── PlayerScreen.kt        # ExoPlayer, overlay, reconnect, resolusi, skala video
│       │   ├── PlayerErrorDetails.kt  # detail error tanpa URL lengkap
│       │   ├── PlaylistScreens.kt     # UI kelola playlist/form
│       │   ├── CategoryManagerScreen.kt
│       │   ├── GitHubSyncScreen.kt    # UI konfigurasi owner/repo/path/token + Sinkron sekarang
│       │   ├── GitHubPlaylistSync.kt  # parser playlist.json, merge dedup, client Contents API, loop 15 mnt
│       │   ├── TokenVault.kt          # enkripsi token AES-GCM via Android Keystore
│       │   ├── AppUpdate.kt           # cek GitHub Releases & download APK
│       │   ├── UpdateDialog.kt        # UI update
│       │   ├── VideoResolution.kt     # label resolusi (FHD/HD/4K)
│       │   ├── VideoScaleMode.kt      # Fit/Zoom/Stretch
│       │   ├── DesignTokens.kt, FocusableButton.kt, ActivityUtils.kt
│       │   └── IptvApplication.kt     # Application + ImageLoader Coil
│       ├── main/res/                  # ikon, banner TV, network_security_config, ISRG Root X1, file_paths
│       └── test/java/...              # unit test JUnit4: parser, error, GitHub playlist sync, versi
├── .github/workflows/
│   └── build-debug.yml               # debug APK (semua branch/PR) + release APK (main/tag v*, GitHub Release)
├── docs/screenshot-daftar-channel.png
├── README.md, LICENSE (MIT), AGENTS.md
└── settings.gradle.kts, build.gradle.kts, gradle.properties, gradlew*
```

### Penyimpanan data lokal (`PlaylistStorage`, SharedPreferences `iptv_player_settings`)

- `playlists_json`, `active_playlist_id` (migrasi otomatis dari `playlist_url` lama)
- `favorite_channels_<playlistId>`, `hidden_categories_<playlistId>`, `drm_overrides_<playlistId>`
- `video_scale_mode`, `player_volume_gain`
- `github_owner`, `github_repo`, `github_path`, `github_token_encrypted`, `github_etag`, `github_last_success`, `github_last_error`, `github_managed_playlist_ids`, `legacy_server_playlist_ids`
- Kunci sesi server lama dibersihkan saat migrasi; `playlists_json` tidak disentuh. Sesi server lama (`feat/server-pairing-tahap1`) sudah di-merge, folder `server/` dan workflow `server.yml` dihapus.

### Sinkron playlist GitHub

- Endpoint: `GET https://api.github.com/repos/{owner}/{repo}/contents/{path}` dengan `Accept: application/vnd.github.raw+json`, `Authorization: Bearer <token>`, `X-GitHub-Api-Version: 2022-11-28`; ETag/`If-None-Match` didukung.
- Format `playlist.json`: `[{"id","name","url"}]`; entri invalid/duplikat dilewati.
- Format `playlist.m3u`/`.m3u8` (atau body diawali `#EXTM3U`): diparse dengan `M3uParser`, minimal 1 channel valid; disimpan sebagai `PlaylistSource` dengan `isLocalM3u=true`, id `github-local-m3u`, dan isi file di `local_m3u_content_<id>`. Path remote JSON sebelumnya yang dikelola sync akan dihapus saat beralih ke mode M3U (playlist lokal tetap aman); `Edit URL`/`Ubah URL` disembunyikan untuk playlist M3U lokal.
- Merge: playlist lokal tidak dihapus; hanya playlist yang dikelola sync GitHub (atau id lama dari server) yang di-update/hapus. Entri dengan `id` atau `url` sama dengan playlist lama dari server digabung jadi satu entri. Playlist lama server yang tidak ada di GitHub tetap disimpan.
- Token fine-grained (Contents: Read-only) dienkripsi AES-GCM dengan kunci Android Keystore; tidak ditulis ke log/backup/repo.

## Cara build

### Lewat GitHub Actions (wajib; jangan Gradle di HP)

- Push/PR/debug: `.github/workflows/build-debug.yml` → `./gradlew testDebugUnitTest assembleDebug` → artifact `iptv-player-debug-apk`.
- Push ke `main` atau tag `v*`: job `build-release` → `./gradlew testDebugUnitTest assembleRelease` → verifikasi sertifikat SHA-256 `0994bcf5c3e1476aefac6c0c0c54a9bbc42c0d7261d90598f7c370ff81b1eee8` → artifact `iptv-player-release-apk`. Tag `v*` juga membuat GitHub Release (tag mengandung `alpha`/`beta` = pre-release).
- Pantau: `gh run watch <id>`; log gagal: `gh run view <id> --log-failed`.

### Build lokal (hanya jika memang dibutuhkan di mesin dengan JDK 17 + Android SDK)

```bash
./gradlew testDebugUnitTest assembleDebug
./gradlew testDebugUnitTest assembleRelease
```

Signing lokal opsional lewat env `DEBUG_KEYSTORE_PATH`, `DEBUG_KEYSTORE_PASSWORD`, `DEBUG_KEY_ALIAS`; tanpa itu build lokal tidak memakai keystore CI.

## Keputusan penting

- **Native Kotlin + Compose for TV, tanpa WebView**, Media3 ExoPlayer; R8 minify + resource shrink aktif; `usesCleartextTraffic` aktif untuk stream playlist.
- **Skala UI** memakai override `LocalDensity` di root (`density = min(lebarPx/960, tinggiPx/540)`, fontScale sistem), layout `fillMaxSize`, sidebar tetap, grid 4 kolom `weight`, safe-area/notch.
- **Input & kontrol** memakai `Modifier.clickable`/`combinedClickable` native supaya jalan di sentuhan dan D-pad OK; overlay pemutar auto-hide 4 detik.
- **Multi-playlist + favorit + kategori tersembunyi** disimpan per playlist; playlist lama dimigrasi otomatis, key lama tidak dihapus.
- **Layout pasca-submit URL di Android TV**: `windowSoftInputMode="adjustNothing"`, tutup IME + clear focus saat submit, pasang ulang immersive mode, density dihitung dari ukuran layar penuh.
- **Auto reconnect**: backoff 2/4/8 detik maksimal 5 kali, retry langsung saat jaringan kembali, live kembali ke posisi live, reset setelah stabil/ganti channel; HTTP 401/403/404 tidak di-retry otomatis dan menampilkan tombol Coba lagi.
- **Update dari app** membaca `/releases?per_page=30` (termasuk pre-release), membandingkan SemVer, download APK dengan progress, install lewat FileProvider; Android 8+ minta `REQUEST_INSTALL_PACKAGES`.
- **Signing konsisten**: debug dan release CI memakai keystore yang sama dengan rilis alpha; workflow memverifikasi fingerprint sertifikat sebelum upload. `versionName 1.0.0`, `versionCode 7`; tag `v1.0.0` belum dibuat.
- **Sinkron playlist GitHub**: hanya playlist yang dikelola sync GitHub yang di-update/hapus; playlist lokal aman. Entri dengan `id` atau `url` sama dengan playlist lama server digabung (tidak dobel). Fallback ke salinan lokal saat gagal. Token dienkripsi Android Keystore (AES-GCM), tidak masuk log/backup/repo.
- **Keamanan error**: pesan error sinkron GitHub menampilkan nama class exception + HTTP status, token disanitasi; error pemutar hanya menampilkan host tanpa URL lengkap.
- **Volume halus pemutar**: tombol volume memakai langkah `STREAM_MUSIC` sistem sampai langkah terendah yang terdengar, lalu turun lewat 13 tingkat gain ExoPlayer (`PlayerVolume.kt`, ±3 dB per langkah, minimum 1,8% gain) sebelum membisukan sistem; D-pad kiri/kanan saat overlay tertutup memakai jalur yang sama; gain disimpan di `player_volume_gain`; ExoPlayer memakai `AudioAttributes` media/movie dengan audio focus otomatis.
- **DRM Widevine**: parser membaca `#KODIPROP:inputstream.adaptive.license_type` dan `license_key` (URL + header setelah `|`) ke `Channel.drm`; `PlayerScreen` meneruskan ke `MediaItem.DrmConfiguration` (`C.WIDEVINE_UUID`, `setForceDefaultLicenseUri(true)`, `setLicenseRequestHeaders`). Override manual per channel lewat **Pengaturan → DRM per Channel** disimpan lokal di `drm_overrides_<playlistId>` (JSON per channel key hash, fallback ke DRM playlist jika kosong). Error player menampilkan `ERROR_CODE_DRM_*`, HTTP status, dan dukungan Widevine perangkat (`detectWidevineCapability`, L1/L3); jangan pernah log license URL/header/token.
- **Header playlist & kompatibilitas dhanytv**: `M3uParser` menggabungkan header per channel dari atribut `#EXTINF`, `#EXTVLCOPT`, `#EXTHTTP:{json}`, `#KODIPROP:...stream_headers=...` (pemisah `|` atau `&`), dan suffix URL; prioritas suffix URL > `stream_headers` > `#EXTHTTP` > `#EXTVLCOPT` > atribut `#EXTINF`. Nama header dinormalisasi di `DrmConfig.kt` (`putDrmHeader`/`canonicalHeaderName`; `user-agent`→`User-Agent`, `referer`/`referrer`/`http-referrer`→`Referer`, duplikat case-insensitive dibuang, value kosong diabaikan) dan disimpan di `Channel.headers`; `PlayerScreen` mengirim semua header itu ke `DefaultHttpDataSource` (kecuali `User-Agent` lewat `setUserAgent`). `parseKodiLicenseKey` juga membaca header setelah `&` pada ClearKey `KID:KEY` tanpa memotong query `&` pada license URL. `ClearKeySupport` selalu mengganti PSSH ClearKey/Common bawaan manifest dengan Common PSSH berisi KID dari playlist. Override manual mendukung ClearKey `KID:KEY` (`ChannelDrmOverride.clearKey`, JSON `clear_key`, kompatibel dengan JSON lama) selain Widevine license URL. Error ClearKey memakai label `ClearKey` (`detectClearKeyCapability`) dan menyarankan perbarui playlist/override bila `ERROR_CODE_DRM_*`.

## Yang pernah gagal / sudah diperbaiki

- **Scaling canvas dengan `graphicsLayer`/scale/offset/requiredSize** membuat sidebar/header terpotong dan area kanan-bawah kosong → diganti override `LocalDensity` + safe-area padding.
- **`combinedClickable`/`focusable` opt-in & import** sempat gagal compile di CI → ditambahkan opt-in/import yang benar.
- **Item channel memakai komponen TV yang hanya merespons D-pad** → channel tidak merespons sentuhan; diganti `Modifier.clickable` native + fokus sendiri.
- **Layout Android TV rusak setelah input URL** karena IME + `adjustResize` + `safeDrawingPadding` menghitung density saat layar menyusut → `adjustNothing`, tutup IME, clear focus, immersive ulang, `imePadding` ganda dihapus.
- **Parser header pipe suffix** dan flatten error cause sempat salah → commit `562a13b` memperbaiki parsing header dan error cause.
- **Android 7.0 tidak mempercayai ISRG Root X1 secara bawaan** → trust anchor `isrg_root_x1.pem` ditambahkan lewat `network_security_config.xml` dengan tetap mempertahankan CA sistem. Rantai `api.github.com` dicek: `*.github.com` → Let's Encrypt YE2 → ISRG Root YE → ISRG Root X2 → ISRG Root X1 (terverifikasi dengan root tersebut).
- **Verifikasi signing release pernah gagal** saat `apksigner`/parsing fingerprint kosong → langkah verifikasi dibuat lebih robust (cek `apksigner` ada, output lengkap saat gagal, pencocokan fingerprint) dan CI `5569509` sukses.
- **Rilis `v0.3.1-alpha` sempat gagal test parser logo** untuk `tvg-logo` kosong berkutip → diperbaiki di `38ca3b1`.
- **Perlu uninstall sekali** untuk APK lama yang ditandatangani debug key sementara sebelum signing CI konsisten.

## Status saat ini

- Branch `main` bersih di commit `5569509` (`Make release signing verification robust`); `origin/main` sinkron.
- Branch `feat/server-pairing-tahap1` sudah di-merge ke `main` (ref branch masih ada di `27afba1`, tidak dihapus).
- Versi app: `versionName = "1.0.0"`, `versionCode = 7`; tag rilis yang ada baru sampai `v0.3.1-alpha` — **tag `v1.0.0` belum dibuat**.
- CI terakhir di `main` (`5569509`) hijau:
  - `Build APK` run `52084388474` — artifact `iptv-player-release-apk` (±2.39 MB, signature terverifikasi).
- Fitur yang sudah jadi: seluruh fitur di README (playlist M3U + header, multi-playlist, favorit, kategori, logo Coil, pemutar immersive + overlay + resolusi + skala, volume halus + audio focus, DRM Widevine dari `#KODIPROP` + override manual per channel, auto reconnect, updater GitHub Releases, panel Pengaturan, ui TV/HP), sinkron playlist GitHub private, workflow CI debug/release, README + LICENSE MIT + screenshot + ikon/banner baru.
- Audit session & repo: tidak ada secret/keystore/URL playlist pribadi yang ter-commit.

## Next step

1. **Tes manual sinkron GitHub** di perangkat: isi owner/repo/path/token, cek sync saat app dibuka + tiap 15 menit + tombol Sinkron sekarang, cek fallback lokal saat gagal, cek playlist lokal & playlist lama tidak dobel/hilang.
2. Buat tag rilis hanya setelah instruksi eksplisit user.
3. Ganti `docs/screenshot-daftar-channel.png` dengan screenshot APK asli bila diinginkan (saat ini dari desain HTML).
4. Roadmap yang belum dikerjakan: pencarian channel, EPG/TV guide dari `url-tvg`, Picture-in-Picture, kunci orang tua/PIN, sinkronisasi favorit antar perangkat, tema terang/kustom. (DRM ClearKey & header playlist sudah dikerjakan; lihat HANDOFF 2026-12-30.)
5. Rapikan branch lama `feat/server-pairing-tahap1` jika sudah tidak dipakai (hapus lokal/remote hanya setelah konfirmasi).
