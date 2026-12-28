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
- Area OpenCode (contoh): parser M3U, penyimpanan data/`SharedPreferences`, repository/network client, sync server, updater logic, error/resolusi/scale logic, backend `server/`, unit test.
- Area Agy (contoh): komponen Compose, layout/focus visual, warna, tipografi, spacing, design token, tampilan layar/dialog, aset visual.
- File bersama (hanya OpenCode): `settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`, `server/build.gradle.kts`, `server/settings.gradle.kts`, semua file `gradle*`/wrapper, `.github/workflows/*`, `AndroidManifest.xml`, `proguard-rules.pro`, serta **navigasi** (`MainActivity.kt`, `enum AppScreen` dan perpindahan layar di `IptvApp.kt`).
- Jika file UI juga berisi state/logic (misalnya `IptvApp.kt`, `PlayerScreen.kt`, `ServerScreen.kt`), Agy hanya mengubah bagian tampilan/layout/styling; perubahan logic/fitur/navigasi diminta lewat `HANDOFF.md` untuk dikerjakan OpenCode.

## Aturan repo & eksekusi

- Repo **publik**: jangan pernah menulis password, token, API key, keystore, `.env`, atau URL playlist pribadi ke file, commit, log, maupun pesan error.
- Keystore signing hanya ada di GitHub Secrets: `DEBUG_KEYSTORE_BASE64`, `DEBUG_KEYSTORE_PASSWORD`, `DEBUG_KEY_ALIAS`.
- **Jangan build/test Gradle di HP.** Semua build dan test lewat GitHub Actions; commit, push, lalu pantau dengan `gh run watch`. Kalau gagal, baca `gh run view --log-failed`.
- Jangan membuat tag/release kecuali diminta eksplisit.
- `server/` sengaja berupa Gradle project terpisah dan **tidak** di-`include` di root `settings.gradle.kts`, supaya build APK tidak tersentuh.

## Tujuan app

IPTV Player adalah pemutar IPTV native yang ringan (±2 MB) untuk **Android TV dan HP Android 7.0+ (minSdk 24)**:

- Pengguna memasukkan URL playlist M3U/M3U8 sendiri (app tidak menyediakan/meng-host channel).
- Playlist lintas format: HLS, DASH, progressive (MP4/MP3), MPEG-TS; header `User-Agent`/`Referer` dibaca dari M3U/`#EXTVLCOPT`/suffix URL.
- UI TV kanvas 960×540dp (skala via `LocalDensity`), sidebar kategori, grid 4 kolom, D-pad + sentuh, fokus jelas.
- Fitur: multi-playlist, favorit lokal, kelola kategori tersembunyi, logo channel (Coil), overlay pemutar auto-hide 4 detik, resolusi video, ukuran video Fit/Zoom/Stretch, auto reconnect, update dari GitHub Releases via FileProvider.
- Server opsional (Ktor + Postgres + Flyway + Exposed): panel owner HTML, pairing TV device-flow, token device yang bisa dicabut, sinkronisasi playlist ber-version tiap 60 detik. Playlist lokal TV tetap aman.

## Struktur

```text
.
├── app/                              # Modul Android (Kotlin, Compose for TV, Media3)
│   ├── build.gradle.kts              # minSdk 24, targetSdk 35, version 1.0.0 (code 7), signing CI, R8
│   ├── proguard-rules.pro            # keep factory HLS/DASH Media3 + nama exception server
│   └── src/
│       ├── main/java/com/example/iptvplayer/
│       │   ├── MainActivity.kt        # activity landscape, immersive, root theme
│       │   ├── IptvApp.kt             # root state, routing AppScreen, layar daftar/setup, dialog
│       │   ├── M3uParser.kt           # parser M3U: kategori, tvg-logo, header, URL, KODIPROP DRM
│       │   ├── DrmConfig.kt           # model DRM, parser license_key/header, JSON override lokal
│       │   ├── WidevineSupport.kt     # deteksi dukungan Widevine + level L1/L3
│       │   ├── PlaylistRepository.kt  # fetch playlist via HttpURLConnection
│       │   ├── PlaylistStorage.kt     # SharedPreferences: playlist, favorit, kategori, DRM override, sesi server
│       │   ├── PlayerScreen.kt        # ExoPlayer, overlay, reconnect, resolusi, skala video
│       │   ├── PlayerErrorDetails.kt  # detail error tanpa URL lengkap
│       │   ├── PlaylistScreens.kt     # UI kelola playlist/form
│       │   ├── CategoryManagerScreen.kt
│       │   ├── ServerScreen.kt        # UI pairing & server
│       │   ├── ServerClient.kt        # HTTP client server di Dispatchers.IO, error terformat
│       │   ├── ServerSettings.kt      # validasi URL HTTPS, parsing & merge playlist server
│       │   ├── ServerSyncManager.kt   # loop sync 60 dtk, state paired/revoked/error
│       │   ├── AppUpdate.kt           # cek GitHub Releases & download APK
│       │   ├── UpdateDialog.kt        # UI update
│       │   ├── VideoResolution.kt     # label resolusi (FHD/HD/4K)
│       │   ├── VideoScaleMode.kt      # Fit/Zoom/Stretch
│       │   ├── DesignTokens.kt, FocusableButton.kt, ActivityUtils.kt
│       │   └── IptvApplication.kt     # Application + ImageLoader Coil
│       ├── main/res/                  # ikon, banner TV, network_security_config, ISRG Root X1, file_paths
│       └── test/java/...              # unit test JUnit4: parser, error, server client/settings, versi
├── server/                           # Gradle project sendiri (tidak di-include root)
│   ├── build.gradle.kts              # Ktor 3, Exposed, Flyway, Postgres, bcrypt, task hashPassword
│   ├── Dockerfile                    # multi-stage Gradle 8.9/JDK17 → JRE 17, port 8080
│   ├── .env.example, README.md, .dockerignore
│   └── src/
│       ├── main/kotlin/com/example/iptvserver/
│       │   ├── Application.kt         # routing API TV + panel owner, cookie/CSRF, healthz
│       │   ├── Config.kt              # env, parsing DATABASE_URL/PG*, rate limit, kode pairing
│       │   ├── Database.kt, Models.kt, Services.kt, Security.kt, Html.kt, HashPassword.kt
│       └── main/resources/db/migration/V1__init.sql
│       └── test/kotlin/.../ServerTest.kt
├── .github/workflows/
│   ├── build-debug.yml               # debug APK (semua branch/PR) + release APK (main/tag v*, GitHub Release)
│   └── server.yml                    # test server + push image GHCR :tahap1 hanya dari main
├── docs/screenshot-daftar-channel.png
├── README.md, LICENSE (MIT), AGENTS.md
└── settings.gradle.kts, build.gradle.kts, gradle.properties, gradlew*
```

### Penyimpanan data lokal (`PlaylistStorage`, SharedPreferences `iptv_player_settings`)

- `playlists_json`, `active_playlist_id` (migrasi otomatis dari `playlist_url` lama)
- `favorite_channels_<playlistId>`, `hidden_categories_<playlistId>`, `drm_overrides_<playlistId>`
- `video_scale_mode`, `player_volume_gain`
- `server_url`, `device_token`, `device_id`, `settings_version`, `managed_playlist_ids`, `last_settings_json`

### Server & kontrak API

- Env wajib: `OWNER_USERNAME`, `OWNER_PASSWORD_HASH` (bcrypt), `SESSION_SECRET` (≥32 char), plus `DATABASE_URL` atau `PGHOST/PGPORT/PGUSER/PGPASSWORD/PGDATABASE/PGSSLMODE`. Opsional `PORT` (default 8080), `PAIRING_TTL_SECONDS` (30–3600, default 300).
- API TV: `POST /api/device/pair/start`, `POST /api/device/pair/poll` (pakai `deviceCode` rahasia), `GET /api/device/settings?version=N` dengan Bearer token.
- Panel owner: `/login`, `/logout`, `/` (approve/deny pairing, revoke device), `/playlists` (form playlist), `/healthz`.
- Migrasi Flyway otomatis saat start/test. Image: `ghcr.io/pierrrxxxxx/iptv-player-server:tahap1` (linux/amd64, Altare).

## Cara build

### Lewat GitHub Actions (wajib; jangan Gradle di HP)

- Push/PR/debug: `.github/workflows/build-debug.yml` → `./gradlew testDebugUnitTest assembleDebug` → artifact `iptv-player-debug-apk`.
- Push ke `main` atau tag `v*`: job `build-release` → `./gradlew testDebugUnitTest assembleRelease` → verifikasi sertifikat SHA-256 `0994bcf5c3e1476aefac6c0c0c54a9bbc42c0d7261d90598f7c370ff81b1eee8` → artifact `iptv-player-release-apk`. Tag `v*` juga membuat GitHub Release (tag mengandung `alpha`/`beta` = pre-release).
- Server: `.github/workflows/server.yml` → service Postgres 17, `cd server && TEST_DATABASE_URL=... ./gradlew test` → jika lulus dan ref `main`, build & push image `:tahap1` ke GHCR.
- Pantau: `gh run watch <id>`; log gagal: `gh run view <id> --log-failed`.

### Build lokal (hanya jika memang dibutuhkan di mesin dengan JDK 17 + Android SDK)

```bash
./gradlew testDebugUnitTest assembleDebug
./gradlew testDebugUnitTest assembleRelease

cd server
./gradlew test                 # butuh TEST_DATABASE_URL, tanpa itu test di-skip
./gradlew hashPassword --args='password-anda'
```

Signing lokal opsional lewat env `DEBUG_KEYSTORE_PATH`, `DEBUG_KEYSTORE_PASSWORD`, `DEBUG_KEY_ALIAS`; tanpa itu build lokal tidak memakai keystore CI.

### Deploy server ke Altare

1. Postgres 17 TLS + attach ke Docker App.
2. Docker App image `ghcr.io/pierrrxxxxx/iptv-player-server:tahap1`, port 8080, health check `/healthz`.
3. Set variables owner + session secret; cek `https://<app>.go.altare.global/healthz` → `ok`, login `/login`.

## Keputusan penting

- **Native Kotlin + Compose for TV, tanpa WebView**, Media3 ExoPlayer; R8 minify + resource shrink aktif; `usesCleartextTraffic` aktif untuk stream playlist.
- **Skala UI** memakai override `LocalDensity` di root (`density = min(lebarPx/960, tinggiPx/540)`, fontScale sistem), layout `fillMaxSize`, sidebar tetap, grid 4 kolom `weight`, safe-area/notch.
- **Input & kontrol** memakai `Modifier.clickable`/`combinedClickable` native supaya jalan di sentuhan dan D-pad OK; overlay pemutar auto-hide 4 detik.
- **Multi-playlist + favorit + kategori tersembunyi** disimpan per playlist; playlist lama dimigrasi otomatis, key lama tidak dihapus.
- **Layout pasca-submit URL di Android TV**: `windowSoftInputMode="adjustNothing"`, tutup IME + clear focus saat submit, pasang ulang immersive mode, density dihitung dari ukuran layar penuh.
- **Auto reconnect**: backoff 2/4/8 detik maksimal 5 kali, retry langsung saat jaringan kembali, live kembali ke posisi live, reset setelah stabil/ganti channel; HTTP 401/403/404 tidak di-retry otomatis dan menampilkan tombol Coba lagi.
- **Server sinkron playlist saja** (tahap 1): favorit, kategori tersembunyi, dan scale mode tetap lokal. Playlist hasil server di-upsert berdasarkan id; playlist lokal yang tidak pernah dikelola server tidak dihapus. Salinan lokal tetap dipakai saat server mati.
- **Pairing ala OAuth device flow**: `deviceCode` rahasia untuk polling TV, `userCode` pendek 8 karakter untuk owner; sekali pakai + TTL + rate limit; token device disimpan hash dan bisa dicabut (401 → TV pairing ulang).
- **Keamanan server**: panel HTML server-rendered mobile-friendly (form playlist, bukan editor JSON), cookie sesi HttpOnly + SameSite=Lax + Secure di HTTPS, CSRF token, tidak ada registrasi publik, seed owner dari env, koneksi database mengikuti format Altare (`DATABASE_URL` / `PG*`), URL server TV wajib `https://`.
- **Update dari app** membaca `/releases?per_page=30` (termasuk pre-release), membandingkan SemVer, download APK dengan progress, install lewat FileProvider; Android 8+ minta `REQUEST_INSTALL_PACKAGES`.
- **Signing konsisten**: debug dan release CI memakai keystore yang sama dengan rilis alpha; workflow memverifikasi fingerprint sertifikat sebelum upload. `versionName 1.0.0`, `versionCode 7`; tag `v1.0.0` belum dibuat.
- **Image server** hanya di-build/push dari `main`, tag `:tahap1` dipertahankan agar deployment Altare tidak putus.
- **Keamanan error**: pesan error server/pairing menampilkan nama class exception + HTTP status, token Bearer disanitasi; error pemutar hanya menampilkan host tanpa URL lengkap.
- **Volume halus pemutar**: tombol volume memakai langkah `STREAM_MUSIC` sistem sampai langkah terendah yang terdengar, lalu turun lewat 13 tingkat gain ExoPlayer (`PlayerVolume.kt`, ±3 dB per langkah, minimum 1,8% gain) sebelum membisukan sistem; D-pad kiri/kanan saat overlay tertutup memakai jalur yang sama; gain disimpan di `player_volume_gain`; ExoPlayer memakai `AudioAttributes` media/movie dengan audio focus otomatis.
- **DRM Widevine**: parser membaca `#KODIPROP:inputstream.adaptive.license_type` dan `license_key` (URL + header setelah `|`) ke `Channel.drm`; `PlayerScreen` meneruskan ke `MediaItem.DrmConfiguration` (`C.WIDEVINE_UUID`, `setForceDefaultLicenseUri(true)`, `setLicenseRequestHeaders`). Override manual per channel lewat **Pengaturan → DRM per Channel** disimpan lokal di `drm_overrides_<playlistId>` (JSON per channel key hash, fallback ke DRM playlist jika kosong). Error player menampilkan `ERROR_CODE_DRM_*`, HTTP status, dan dukungan Widevine perangkat (`detectWidevineCapability`, L1/L3); jangan pernah log license URL/header/token.

## Yang pernah gagal / sudah diperbaiki

- **Scaling canvas dengan `graphicsLayer`/scale/offset/requiredSize** membuat sidebar/header terpotong dan area kanan-bawah kosong → diganti override `LocalDensity` + safe-area padding.
- **`combinedClickable`/`focusable` opt-in & import** sempat gagal compile di CI → ditambahkan opt-in/import yang benar.
- **Item channel memakai komponen TV yang hanya merespons D-pad** → channel tidak merespons sentuhan; diganti `Modifier.clickable` native + fokus sendiri.
- **Layout Android TV rusak setelah input URL** karena IME + `adjustResize` + `safeDrawingPadding` menghitung density saat layar menyusut → `adjustNothing`, tutup IME, clear focus, immersive ulang, `imePadding` ganda dihapus.
- **Parser header pipe suffix** dan flatten error cause sempat salah → commit `562a13b` memperbaiki parsing header dan error cause.
- **Pairing TV gagal dengan "kesalahan tidak dikenal"**:
  - Penyebab 1: request blocking `HttpURLConnection` berjalan di Main dispatcher → `NetworkOnMainThreadException`. Diperbaiki dengan `ServerClient` + `withContext(Dispatchers.IO)`.
  - Penyebab 2: Android 7.0 belum mempercayai ISRG Root X1 (rantai Let's Encrypt) → ditambahkan trust anchor `isrg_root_x1.pem` lewat `network_security_config.xml` tanpa mematikan validasi TLS; ditambah `-keepnames` exception server dan test redaksi token.
- **Celah pairing** (token bisa diambil dengan kode yang tampil di TV) → dipisah `deviceCode` rahasia vs `userCode` owner; pairing code sekali pakai + TTL + rate limit.
- **Favorit bisa tertimpa** jika semua setting disinkron satu arah dari server → tahap 1 hanya playlist; favorit/kategori/scale tetap lokal.
- **Editor JSON di panel owner** merepotkan dari HP → diganti form HTML biasa.
- **CI server sempat gagal**:
  - test mengikuti redirect → redirect following dimatikan di test;
  - assertion JUnit salah versi (JUnit4 vs JUnit5) → dibetulkan;
  - Exposed belum terhubung ke datasource → diperbaiki;
  - migrasi harus jalan sebelum truncate DB test → urutan diperbaiki;
  - API sync playlist internal dibuat `internal` agar test app tidak bocor.
- **Verifikasi signing release pernah gagal** saat `apksigner`/parsing fingerprint kosong → langkah verifikasi dibuat lebih robust (cek `apksigner` ada, output lengkap saat gagal, pencocokan fingerprint) dan CI `5569509` sukses.
- **Rilis `v0.3.1-alpha` sempat gagal test parser logo** untuk `tvg-logo` kosong berkutip → diperbaiki di `38ca3b1`.
- **Perlu uninstall sekali** untuk APK lama yang ditandatangani debug key sementara sebelum signing CI konsisten.

## Status saat ini

- Branch `main` bersih di commit `5569509` (`Make release signing verification robust`); `origin/main` sinkron.
- Branch `feat/server-pairing-tahap1` sudah di-merge ke `main` (ref branch masih ada di `27afba1`).
- Versi app: `versionName = "1.0.0"`, `versionCode = 7`; tag rilis yang ada baru sampai `v0.3.1-alpha` — **tag `v1.0.0` belum dibuat**.
- CI terakhir di `main` (`5569509`) hijau:
  - `Build APK` run `52084388474` — artifact `iptv-player-release-apk` (±2.39 MB, signature terverifikasi).
  - `Test and Publish Server Image` run `52084388569` — image `ghcr.io/pierrrxxxxx/iptv-player-server:tahap1` ter-push.
- Fitur yang sudah jadi: seluruh fitur di README (playlist M3U + header, multi-playlist, favorit, kategori, logo Coil, pemutar immersive + overlay + resolusi + skala, volume halus + audio focus, DRM Widevine dari `#KODIPROP` + override manual per channel, auto reconnect, updater GitHub Releases, panel Pengaturan, ui TV/HP), server pairing + sinkronisasi playlist, workflow CI debug/release/server, README + LICENSE MIT + screenshot + ikon/banner baru.
- Audit session & repo: tidak ada secret/keystore/URL playlist pribadi yang ter-commit.

## Next step

1. **Tes manual pairing + ganti playlist di satu TV** memakai APK release artifact dan server yang sudah di-deploy ke Altare (approve `userCode`, cek sync ±60 detik, cek playlist lokal tidak terhapus, cek revoke token → TV minta pairing ulang). Ini belum dilakukan.
2. Setelah tes manual lolos dan disetujui user: buat tag `v1.0.0` dan push agar GitHub Release final + APK terlampir terbit. (Jangan buat tag tanpa instruksi.)
3. Ganti `docs/screenshot-daftar-channel.png` dengan screenshot APK asli bila diinginkan (saat ini dari desain HTML).
4. Roadmap yang belum dikerjakan: pencarian channel, EPG/TV guide dari `url-tvg`, DRM ClearKey, Picture-in-Picture, kunci orang tua/PIN, sinkronisasi favorit antar perangkat, tema terang/kustom.
5. Rapikan branch lama `feat/server-pairing-tahap1` jika sudah tidak dipakai (hapus lokal/remote hanya setelah konfirmasi).
