# HANDOFF.md

Catatan serah terima antar-agent. Baca file ini sebelum mulai tugas; catat di sini kalau butuh perubahan di area agent lain.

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
