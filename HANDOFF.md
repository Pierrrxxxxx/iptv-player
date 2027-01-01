# HANDOFF.md

Catatan serah terima antar-agent. Baca file ini sebelum mulai tugas; catat di sini kalau butuh perubahan di area agent lain.

## 2027-01-01 — Agy (icon & banner Google modern + aksen warna beranda)

- Mengganti aset visual agar selaras bergaya aplikasi Google modern (gradasi biru putih):
  - `app/src/main/res/drawable/ic_launcher.png` (512×512 RGB PNG, background putih `#FFFFFF`, glyph segitiga play + 2 gelombang sinyal dengan layer gradasi biru Google transparan).
  - `app/src/main/res/drawable/tv_banner.png` (640×360 RGB PNG, background putih `#FFFFFF`, icon baru di kiri + teks `TV PLAYER` bergradasi biru Google `#1967D2` → `#4285F4`).
- Menyelaraskan palet & tampilan beranda di `DesignTokens.kt` dan `IptvApp.kt` tanpa mengubah logic, data, maupun navigasi:
  - `DesignTokens.kt`: memperbarui token `IptvColors` ke dark tonal Google Blue (`Background = #0B1018`, `Surface = #111827`, `SurfaceHigh = #182235`, `SurfaceHighest = #212F47`, `Accent = #7CB4FF`, `AccentStrong = #1A73E8`, `AccentMid = #4285F4`, `AccentIce = #DCEBFF`, `NavActiveBg = #1A3A6E`, `FocusBg = #F4F8FF`, `Outline = #334766`, `OutlineVariant = #1F2B40`).
  - `IptvApp.kt`: glow gradasi biru halus di latar `BrowserStatusScreen` dan `ChannelBrowserScreen`, brand mark header sidebar menampilkan `R.drawable.ic_launcher` di wadah rounded putih, pill jumlah channel memakai gradasi biru Google dengan border halus, kategori aktif memakai gradasi horizontal biru Google, dan pasangan warna pertama `badgeTonalPairs` diselaraskan ke `#DCEBFF` / `#1557B0`.
- Tidak ada perubahan di `app/build.gradle.kts`, `AndroidManifest.xml`, maupun logic/navigasi.
- **Permintaan untuk OpenCode (diminta eksplisit oleh user: "buat release ya")**: silakan bump `versionCode` (8 → 9) dan `versionName` (`1.1.0` → `1.1.1` atau `1.2.0`) di `app/build.gradle.kts`, lalu buat tag & rilis GitHub baru lewat workflow `build-debug.yml`.

## 2026-12-30 — OpenCode (rilis stabil v1.1.0)

- `feat/github-playlist-sync` di-fast-forward ke `main`; versi dinaikkan ke `versionName 1.1.0`, `versionCode 8` (update checker mendeteksi rilis baru dan Android mengizinkan upgrade).
- Rilis `v1.1.0` dibuat dari `main` lewat tag `v*`; workflow `build-debug.yml` membangun `assembleRelease`, memverifikasi signature keystore alpha, upload artifact, dan publish GitHub Release + `app-release.apk`.
- Isi rilis: dukungan header playlist (`stream_headers`, `#EXTHTTP`, inline ClearKey `&Header=`), ClearKey overriding PSSH, override manual ClearKey, label error Widevine/ClearKey, poles UI Agy, plus sinkron playlist GitHub private yang sebelumnya belum masuk `main`.

## 2026-12-30 — Agy (poles UI DRM ClearKey & kartu error pemutar)

- Memoles tampilan `DrmSettingsScreen.kt` dan kartu error di `PlayerScreen.kt` tanpa mengubah logic, validasi, data, maupun navigasi:
  - `DrmSettingsScreen.kt`:
    - Hint di atas daftar channel dibungkus kartu tonal (`IptvColors.Surface` + border hairline `OutlineVariant`, `lineHeight = 14.sp`, `maxLines = 3`) agar nyaman dibaca dan tidak terpotong di kanvas TV 960×540.
    - Baris channel diberi border hairline (accent lembut untuk yang punya override manual), badge tonal (`Manual` / `Widevine` / `ClearKey` / `DRM lain`), dan warna status yang konsisten: `Playlist: ClearKey` kini ikut memakai `IptvColors.Accent` (sebelumnya `TextMuted`), `DRM lain` memakai `TextCategory`, tanpa DRM memakai `TextMuted`. Isi key ClearKey tetap tidak ditampilkan.
    - `ChannelDrmEditDialog`: padding overlay `24×18dp`, `background`/`border` + `clip` dipindah ke luar `verticalScroll` agar bingkai kartu tetap rapi saat di-scroll, warna teks DRM playlist disamakan (`Accent` untuk Widevine/ClearKey lokal), `lineHeight` hint diperhalus, dan pesan error dibungkus kotak error lembut tanpa batas `maxLines` agar pesan panjang terbaca utuh. Urutan fokus tetap: field license → header → tombol.
  - `PlayerScreen.kt`:
    - Kartu error pemutar diperlebar sedikit (`max = 600.dp`), padding vertikal dirapikan (`top = 72.dp, bottom = 108.dp`), daftar baris detail diberi `weight(1f, fill = false).verticalScroll(...)` supaya judul dan tombol `Coba lagi` selalu terlihat saat penyebab error ClearKey panjang atau `fontScale` besar, ditambah divider hairline di atas tombol.
    - `PlayerErrorRow`: lebar label dinaikkan ke `92.dp` dengan jarak `10.dp`, `lineHeight = 16.sp`, dan batas `value` dinaikkan ke `maxLines = 6` agar saran ClearKey tidak terpotong.
- Tidak ada perubahan logic/validasi (`normalizeClearKey`, `ChannelDrmOverride`, `parseDrmHeadersText`, `isSupportedLicenseUrl`, `showFatalError`, `drmSupportLabel`, `detectClearKeyCapability`, `PlayerErrorDetails`), tidak ada bump version, tidak ada tag/release.
- Catatan untuk OpenCode: siap melanjutkan persiapan rilis; build & test diverifikasi lewat GitHub Actions di branch `feat/github-playlist-sync`.

## 2026-12-30 — OpenCode (header playlist + ClearKey override, kompatibel dhanytv)

- Menyesuaikan parser & pemutar agar playlist gaya `dhanytv.m3u` (DASH ClearKey statis + header) dan `playlist-rumah` jalan tanpa ubah mesin DRM:
  - `M3uParser.kt`: `Channel` punya `headers: Map<String,String>` ternormalisasi. Sumber header: atribut `#EXTINF`, `#EXTVLCOPT`, `#EXTHTTP:{json}` baru, `#KODIPROP:inputstream.adaptive.stream_headers=...` baru (pemisah `|` atau `&`), header inline ClearKey `KID:KEY&User-Agent=...`, dan suffix URL. Prioritas: suffix URL > `stream_headers` > `#EXTHTTP` > `#EXTVLCOPT` > `#EXTINF`. `userAgent`/`referer` tetap diisi dari hasil gabungan untuk kompatibilitas.
  - `DrmConfig.kt`: helper `parseStreamHeaders`, `parseExthttpHeaders`, `canonicalHeaderName`, `putDrmHeader`, `copyDrmHeaders` (nama `user-agent`→`User-Agent`, `referer`/`referrer`/`http-referrer`→`Referer`, `origin`→`Origin`, dedup case-insensitive, value kosong diabaikan). `parseKodiLicenseKey` membaca `&User-Agent=...` setelah ClearKey `KID:KEY` tanpa memotong query `&` pada license URL. `ChannelDrmOverride` mendapat field `clearKey` (JSON `clear_key`; JSON lama tanpa field itu tetap terbaca); override ClearKey dipetakan ke `ChannelDrm(licenseType=clearkey, clearKey=...)`.
  - `PlayerScreen.kt`: semua `channel.headers` dikirim ke `DefaultHttpDataSource` (`User-Agent` lewat `setUserAgent`, `Referer` digabung dari `channel.referer`, sisanya sebagai default request properties). Error player memakai label `Widevine`/`ClearKey`; channel ClearKey yang gagal `ERROR_CODE_DRM_*` diberi saran perbarui playlist/override. `WidevineSupport.kt`: `detectClearKeyCapability()`. `PlayerErrorDetails.kt`: field `drmSupportLabel`.
  - `ClearKeySupport.kt`: parser DASH selalu membuang PSSH ClearKey/Common bawaan manifest lalu menyuntik Common PSSH berisi KID dari playlist (bukan hanya saat belum ada PSSH).
  - `DrmSettingsScreen.kt`: field manual menerima license URL Widevine atau ClearKey `KID:KEY` (32 hex : 32 hex, bisa beberapa dipisah koma); status channel ClearKey ditampilkan tanpa membocorkan key. Perubahan teks/field di dialog ini minimal; untuk Agy silakan poles tampilannya tanpa mengubah validasi/logika.
- Test baru di `M3uParserTest.kt` (stream_headers/EXTHTTP, prioritas header, ClearKey `KID:KEY&User-Agent`, suffix ClearKey + embedded referer) dan `DrmConfigTest.kt` (header inline, query URL, parser header, override ClearKey/legacy). Build/test lewat GitHub Actions.
- Catatan data `dhanytv.m3u` (30 Des 2026): 70 entri DRM (68 ClearKey statis DASH, 1 ClearKey URL HLS, 1 Widevine URL HLS); 46 channel hanya punya UA/Referer dari `stream_headers`/`#EXTHTTP`; 7 dari 43 manifest ClearKey yang bisa di-fetch KID-nya sudah beda dari playlist (key upstream dirotasi) — bisa diatasi update playlist atau override ClearKey manual.

## 2026-12-29 — OpenCode (DRM dari suffix URL playlist + ClearKey)

- Playlist `playlist-rumah` menaruh DRM di suffix URL (`...mpd|license_type=com.widevine.alpha&license_key=URL&User-Agent=...` / `license_type=clearkey&license_key=KID:KEY`), sebelumnya parser hanya membaca `#KODIPROP` sehingga DRM playlist tidak pernah aktif dan channel harus diisi manual.
  - `M3uParser.kt`: `splitPipeHeaders` kini mengenali parameter `license_type` dan `license_key` di suffix URL (termasuk URL license dengan query `&`), lalu menggabungkannya dengan `#KODIPROP`; suffix URL menang bila keduanya ada.
  - `DrmConfig.kt`: `ChannelDrm` punya field `clearKey` dan flag `isClearKey`; `parseKodiLicenseKey` menerima `KID:KEY` (satu atau beberapa pasangan dipisah koma/titik koma) selain URL; tipe `clearkey`/`org.w3.clearkey` dikenali.
  - `ClearKeySupport.kt`: ClearKey lokal via `DefaultDrmSessionManager` + `LocalMediaDrmCallback` (respons JWK JSON) dan parser DASH kustom yang menyuntikkan Common PSSH berisi KID channel; ClearKey dengan license URL tetap lewat `MediaItem.DrmConfiguration`.
  - `PlayerScreen.kt`: channel ClearKey lokal memakai `DashMediaSource.Factory` dengan DRM manager dari `ClearKeySupport.kt`; Widevine tetap seperti sebelumnya (license URL + header).
  - Test ditambah di `M3uParserTest.kt` dan `DrmConfigTest.kt` untuk suffix URL Widevine, ClearKey pipe suffix, dan `KID:KEY` ganda.
- Catatan untuk playlist: key ClearKey statis bisa rotasi (RCTI terdeteksi berganti KID/key), jadi entri `MNC Group DRM` di `playlist-rumah` diubah memakai license URL Widevine (`adem1.serv00.net/vision/adem_vision2.php?id=<channel>&type=license`) agar sama seperti isi manual dan selalu mengambil key terbaru.
- Tidak ada perubahan UI/layout; `DrmSettingsScreen` tetap menampilkan DRM playlist apa adanya (`Playlist: DRM lain (clearkey)` untuk ClearKey). Untuk Agy: tidak ada permintaan perubahan tampilan.

## 2026-12-29 — OpenCode (Perbaikan crash FocusRequester saat simpan DRM)

- Crash `IllegalStateException: FocusRequester is not initialized` saat menyimpan/menutup dialog DRM manual: `DrmSettingsScreen` selalu meminta fokus ke tombol channel pertama setelah dialog ditutup, padahal tombol itu bisa sudah keluar komposisi LazyColumn (daftar di-scroll).
  - Fokus kini dikembalikan ke tombol channel yang barusan diedit (FocusRequester per channel), dengan fallback ke tombol Kembali.
  - Ditambahkan helper `FocusUtils.kt` (`requestFocusSafely()`) dan semua pemanggilan `requestFocus()` di layar lain diganti agar tidak melempar exception bila node target belum/tidak terpasang (misalnya setelah kembali dari layar DRM, ganti kategori, atau layar berpindah saat frame berjalan).
- Perubahan menyentuh sedikit baris fokus di `IptvApp.kt`, `PlayerScreen.kt`, `PlaylistScreens.kt`, `CategoryManagerScreen.kt`, `UpdateDialog.kt`; tidak ada perubahan logic/navigasi/data. Untuk Agy: tidak ada permintaan perubahan tampilan.

## 2026-12-29 — OpenCode (Impor token .txt + rilis)

- Menambahkan tombol **Impor Token (.txt)** di `GitHubSyncScreen`: memilih file `.txt` lewat file picker Android, membaca maksimal 8 KB, membersihkan BOM/whitespace, memvalidasi token, lalu mengisi field token (tidak di-log). Test `extractGitHubTokenFromText` ditambahkan.
- Menyiapkan rilis `v1.0.0` lewat workflow `build-debug.yml` (job `build-release`, APK release bertanda tangan + GitHub Release).

## 2026-12-29 — OpenCode (Dukungan M3U lokal di sync GitHub)

- Sinkron GitHub sekarang mendukung path file M3U lokal (`playlist.m3u`/`.m3u8` atau body diawali `#EXTM3U`), bukan hanya `playlist.json`.
  - `GitHubPlaylistSync.kt`: deteksi M3U via ekstensi/isi, parse dengan `M3uParser` (minimal 1 channel), hasilkan `GitHubPlaylist` id `github-local-m3u` dengan flag `isLocalM3u`; isi file dikirim ke storage lewat `localM3uContent`. Batas respons dinaikkan ke 2 MB.
  - `PlaylistStorage.kt`: `PlaylistSource.isLocalM3u` disimpan sebagai `local_m3u`, isi file di `local_m3u_content_<id>` (ikut terhapus saat playlist dihapus/diganti mode JSON).
  - `PlaylistRepository.kt` + `IptvApp.kt`: playlist M3U lokal diparse dari SharedPreferences tanpa fetch jaringan; sinkron ulang otomatis memuat ulang playlist aktif; tombol Edit URL/Ubah URL disembunyikan untuk playlist M3U lokal.
  - `GitHubSyncScreen.kt`: teks path/format diperbarui untuk `playlist.json` dan `playlist.m3u`.
  - Test `GitHubPlaylistSyncTest.kt` ditambah untuk deteksi/parse M3U lokal dan merge yang menggantikan playlist JSON managed tanpa menghapus playlist lokal pengguna.
  - Repo `playlist-rumah` (private) sudah berisi contoh `playlist.m3u` + README; upload file M3U lokal ke repo lalu isi path `playlist.m3u` di app.

## 2026-12-29 — OpenCode (Sinkron playlist GitHub private)

- Menghapus sistem server/pairing lama: folder `server/`, `.github/workflows/server.yml`, `ServerClient/ServerSettings/ServerSyncManager/ServerScreen` beserta test-nya. Kunci sesi server lama (termasuk token plaintext) dibersihkan saat migrasi; `playlists_json`, favorit, kategori tersembunyi, DRM override, volume, dan scale mode tidak disentuh. Branch `feat/server-pairing-tahap1` sudah di-merge ke `main` (dicek) dan tidak dihapus.
- Menambahkan sinkron playlist dari repo GitHub private:
  - `GitHubPlaylistSync.kt`: parser `playlist.json` format `[{"id","name","url"}]`, validasi config, client GitHub Contents API (`Accept: application/vnd.github.raw+json`, Bearer token, ETag/`If-None-Match`), merge dedup berdasarkan id/url (termasuk playlist lama dari server; tidak dobel), loop 15 menit + cek saat app dibuka + `syncNow()`. Gagal fetch → salinan lokal tetap dipakai.
  - `TokenVault.kt`: enkripsi token AES-GCM dengan kunci non-exportable Android Keystore; hanya ciphertext+IV di SharedPreferences; token tidak masuk log; backup/transfer dikecualikan lewat `backup_rules.xml` dan `data_extraction_rules.xml`.
  - `GitHubSyncScreen.kt`: isian Owner, Repo, Path, Token (disamarkan), tombol Simpan, Sinkron sekarang, Hapus Konfigurasi, status/error. Menu Pengaturan "Server & Pairing" diganti "Sinkron GitHub".
  - Test `GitHubPlaylistSyncTest.kt` (parser, validasi, merge/dedup, redaksi token).
  - Trust anchor `ISRG Root X1` tetap ada bersama CA sistem; rantai `api.github.com` dicek dan terverifikasi dengan root tersebut (Android 7.0).
  - `README.md` dan `AGENTS.md` diperbarui.
- Tampilan `GitHubSyncScreen` dan field token dibuat seadanya; untuk Agy: silakan poles layout/visual tanpa mengubah logika validasi/enkripsi/sync.

## 2026-12-29 — OpenCode (DRM Widevine)

- Menambahkan dukungan **DRM Widevine**:
  - `M3uParser.kt` + `DrmConfig.kt`: membaca `#KODIPROP:inputstream.adaptive.license_type` dan `license_key=URL|Header=...` (header juga bisa dipisah `&`), disimpan di `Channel.drm`; channel tanpa DRM tetap `null`.
  - `PlayerScreen.kt`: `MediaItem.DrmConfiguration` scheme `C.WIDEVINE_UUID` dengan license URL + `setLicenseRequestHeaders` + `setForceDefaultLicenseUri(true)`; log hanya `id` channel, tanpa URL/header/token.
  - `WidevineSupport.kt` + `PlayerErrorDetails.kt`: error pemutar menampilkan `ERROR_CODE_*`, HTTP status, `Widevine L1/L3/Tidak didukung`, penyebab tersanitasi.
  - `PlaylistStorage.kt`: override manual per channel di `drm_overrides_<playlistId>` (JSON, key hash nama+URL, ikut terhapus saat playlist dihapus/dihapus server).
  - `DrmSettingsScreen.kt` + `IptvApp.kt`: menu **Pengaturan → DRM per Channel** (`AppScreen.Drm`), daftar channel, dialog isi license URL + header manual, hapus override.
  - Unit test `DrmConfigTest.kt` + tambahan `M3uParserTest.kt`; README/AGENTS diperbarui.
- Tampilan `DrmSettingsScreen` dan baris error Widevine dibuat seadanya; untuk Agy: silakan poles layout/dialog/tipografi bila perlu tanpa mengubah logika DRM.

## 2026-12-29 — OpenCode

- Menambahkan **volume halus pemutar** agar volume terendah bisa jauh lebih pelan:
  - `PlayerVolume.kt` berisi skala gain ExoPlayer 13 tingkat (±3 dB per langkah, minimum 1,8%) dan logika langkah volume (langkah `STREAM_MUSIC` sistem dulu, lalu gain halus di langkah terendah, lalu mute sistem).
  - `PlayerScreen.kt`: tombol volume fisik di-intercept untuk volume halus, D-pad kiri/kanan saat overlay tertutup ikut mengatur volume, overlay kecil `Volume rendah N%` + progress bar muncul 1,8 detik, gain disimpan lewat `PlaylistStorage` (`player_volume_gain`), dan ExoPlayer memakai `AudioAttributes` media/movie dengan audio focus otomatis.
  - `README.md`, `AGENTS.md`, dan unit test `PlayerVolumeTest.kt` diperbarui.
- Perubahan berada di area logic/data OpenCode; tampilan overlay volume dan teks hint dibuat seadanya. Untuk Agy: silakan poles posisi/visual overlay volume dan teks hint bila perlu, tanpa mengubah logika `adjustVolume`/`computePlaybackVolumeStep`.

## 2026-12-29 — Agy

- Memperbarui tampilan **beranda** (`BrowserStatusScreen`, `ChannelBrowserScreen`, `SettingsMenuItem`, `CategoryButton`, `ChannelTile`) dan token warna/ukuran Material You (dark tonal) di `DesignTokens.kt` dan `IptvApp.kt`.
- Perubahan hanya UI/layout/styling: surface tonal bertingkat, pembatas hairline, sidebar dengan header ringkas & badge jumlah channel per kategori, header beranda dengan chip jumlah channel & chip hint tombol, kartu channel rounded `18dp` dengan border/fokus animasi, badge inisial pastel tonal & backing lembut untuk logo yang berhasil dimuat, indikator favorit/sedang diputar, serta dialog Pengaturan dan state kosong/loading yang lebih rapi.
- Tidak ada perubahan logic, data, navigasi, maupun file bersama.
- Build & test dijalankan lewat GitHub Actions (tidak di HP).
- Tidak ada permintaan perubahan untuk area OpenCode.

## 2026-12-29 — OpenCode

- Menambahkan bagian **Peran** dan **Alur kerja (tiap tugas)** ke `AGENTS.md` sesuai instruksi user.
- Tidak ada perubahan kode; build APK/server tidak diperlukan untuk perubahan dokumentasi ini.
- Tidak ada permintaan perubahan untuk area Agy (UI/layout/styling).
