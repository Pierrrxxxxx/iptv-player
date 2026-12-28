# HANDOFF.md

Catatan serah terima antar-agent. Baca file ini sebelum mulai tugas; catat di sini kalau butuh perubahan di area agent lain.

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
