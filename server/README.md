# IPTV Server (Ktor + Postgres)

Tahap 1: login owner, pairing TV (device flow), token per device yang bisa dicabut, dan setting playlist ber-version.

## Environment

Semua rahasia lewat environment variable. Salin `.env.example` menjadi `.env` (tidak di-commit) untuk lokal.

| Variable | Wajib | Keterangan |
| --- | --- | --- |
| `PORT` | tidak | Port listen di `0.0.0.0`. Altare mengisi otomatis; default 8080. |
| `DATABASE_URL` | ya* | `postgresql://user:pass@host:port/db?sslmode=require`. Di Altare terisi otomatis saat Postgres di-attach. |
| `PGHOST`, `PGPORT`, `PGUSER`, `PGPASSWORD`, `PGDATABASE`, `PGSSLMODE` | ya* | Alternatif jika `DATABASE_URL` tidak ada; format yang sama dengan yang di-set Altare. |
| `OWNER_USERNAME` | ya | Username owner awal. |
| `OWNER_PASSWORD_HASH` | ya | Hash bcrypt (`$2a$`/`$2b$`/`$2y$`). |
| `SESSION_SECRET` | ya | Minimal 32 karakter, untuk menandatangani cookie sesi dan CSRF. |
| `PAIRING_TTL_SECONDS` | tidak | Umur kode pairing, default 300 (30–3600). |

\* Salah satu dari `DATABASE_URL` atau kombinasi `PG*` wajib ada. Koneksi TLS mengikuti `sslmode` di URL/`PGSSLMODE`.

Generate hash password:

```sh
cd server
./gradlew hashPassword --args='password-anda'
# atau tanpa gradle:
htpasswd -bnBC 12 "" 'password-anda' | tr -d ':\n'
```

Generate `SESSION_SECRET`:

```sh
openssl rand -base64 48
```

## Endpoint

TV (JSON):
- `POST /api/device/pair/start` `{deviceName}` → `{deviceCode, userCode, expiresInSeconds, intervalSeconds}`. `deviceCode` rahasia hanya untuk polling TV; `userCode` pendek untuk diketik owner di panel. Rate limited per IP.
- `POST /api/device/pair/poll` `{deviceCode}` → `pending`, atau `approved` + `deviceToken` sekali saja.
- `GET /api/device/settings?version=N` dengan `Authorization: Bearer <token>` → `304` jika versi sama, atau `{version, playlists, updatedAt}`. Token dicabut → `401`.

Panel owner (HTML, cookie sesi + CSRF):
- `GET/POST /login`, `POST /logout`
- `GET /` — setujui/tolak kode pairing, daftar device, cabut token
- `GET/POST /playlists` — form playlist (nama + URL M3U)

Health check: `GET /healthz` → `ok`.

## Test lokal

Butuh Postgres. Migrasi Flyway jalan otomatis saat server start/test.

```sh
createdb iptv_test
cd server
TEST_DATABASE_URL=postgresql://iptv:iptv@localhost:5432/iptv_test ./gradlew test
```

Test membutuhkan `TEST_DATABASE_URL`; tanpa itu test di-skip.

## Deploy ke Altare

1. **Database.** Di console Altare buka Storage → Postgres → Create database (PostgreSQL 17, TLS). Salin connection string atau biarkan Attach yang mengisi.
2. **Image.** GitHub Actions membangun dan mem-push image linux/amd64 dari branch `main` ke GHCR dengan tag `tahap1` (tag dipertahankan agar deployment Altare tetap jalan):

   ```text
   ghcr.io/pierrrxxxxx/iptv-player-server:tahap1
   ```

   Branch lain hanya menjalankan test server dan tidak mem-push image. Untuk build lokal:

   ```sh
   docker build --platform linux/amd64 -t ghcr.io/USER/iptv-server:latest server/
   docker push ghcr.io/USER/iptv-server:latest
   ```

   Dockerfile memakai multi-stage build (Gradle 8.9 + JDK 17, runtime JRE 17) dan menjalankan `/app/bin/iptv-server` yang listen di `0.0.0.0:$PORT`.
3. **App.** Buat Docker App di Altare dengan image di atas, port `8080` (Altare mengisi variable `PORT` dan mengarahkan trafik HTTPS ke port tersebut), health check path `/healthz`.
4. **Database attach.** Di Overview Postgres pilih Connect to an app → app tadi. Altare menambahkan `DATABASE_URL` + `PGHOST/PGPORT/PGUSER/PGPASSWORD/PGDATABASE/PGSSLMODE` (dengan `sslmode=require`) dan me-redeploy app. Server membaca `DATABASE_URL` lebih dulu, lalu fallback ke `PG*`.
5. **Variables.** Set `OWNER_USERNAME`, `OWNER_PASSWORD_HASH`, `SESSION_SECRET` (dan opsional `PAIRING_TTL_SECONDS`) di Settings → Image → Variables. Jangan menaruh `.env` di image.
6. **Cek.** Buka `https://<nama-app>.go.altare.global/healthz` → `ok`, lalu `/login` untuk masuk panel owner. URL HTTPS inilah yang diisi di menu Server TV.

Migrasi database berjalan otomatis saat container start (Flyway di classpath). Backup mengikuti backup harian Postgres Altare.

Catatan keamanan: panel dan API hanya melayani HTTPS dari Altare; cookie sesi memakai `Secure` ketika request datang via HTTPS (`X-Forwarded-Proto: https`). Server tidak pernah menjalankan perintah shell ke device.
