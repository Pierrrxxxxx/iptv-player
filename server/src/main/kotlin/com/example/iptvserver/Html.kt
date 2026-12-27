package com.example.iptvserver

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

fun String.escapeHtml(): String = buildString(length) {
    for (ch in this@escapeHtml) {
        when (ch) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&#39;")
            else -> append(ch)
        }
    }
}

private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC)

private fun formatTime(millis: Long?): String =
    if (millis == null) "-" else timeFormatter.format(Instant.ofEpochMilli(millis))

private fun page(title: String, body: String): String = """
<!doctype html>
<html lang="id">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${title.escapeHtml()}</title>
<style>
  :root { color-scheme: dark; }
  * { box-sizing: border-box; }
  body { margin: 0; font-family: system-ui, -apple-system, sans-serif; background: #111827; color: #e5e7eb; }
  header { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; justify-content: space-between; padding: 14px 16px; background: #1f2937; }
  header a { color: #93c5fd; text-decoration: none; }
  main { max-width: 760px; margin: 0 auto; padding: 16px; }
  h1 { font-size: 1.3rem; margin: 0; }
  h2 { font-size: 1.05rem; margin: 24px 0 8px; }
  .card { background: #1f2937; border-radius: 10px; padding: 14px; margin-top: 12px; }
  label { display: block; font-size: .9rem; margin-bottom: 4px; color: #cbd5e1; }
  input[type=text], input[type=password], input[type=url] {
    width: 100%; padding: 10px; border-radius: 8px; border: 1px solid #374151; background: #0f172a; color: #f9fafb; font-size: 16px;
  }
  button { padding: 10px 14px; border-radius: 8px; border: 0; background: #3b82f6; color: white; font-size: 15px; cursor: pointer; }
  button.secondary { background: #374151; }
  button.danger { background: #b91c1c; }
  .row { display: flex; flex-direction: column; gap: 8px; }
  .inline { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
  .msg { padding: 10px 12px; border-radius: 8px; margin: 12px 0; }
  .msg.ok { background: #064e3b; color: #a7f3d0; }
  .msg.err { background: #7f1d1d; color: #fecaca; }
  table { width: 100%; border-collapse: collapse; font-size: .9rem; }
  th, td { text-align: left; padding: 8px 6px; border-bottom: 1px solid #374151; vertical-align: top; }
  .muted { color: #9ca3af; font-size: .85rem; }
  .playlist-row { border-top: 1px solid #374151; padding-top: 10px; margin-top: 10px; display: flex; flex-direction: column; gap: 8px; }
  .playlist-row:first-child { border-top: 0; padding-top: 0; margin-top: 0; }
  .code-input { letter-spacing: 2px; text-transform: uppercase; }
  @media (max-width: 520px) { th.hide-sm, td.hide-sm { display: none; } }
</style>
</head>
<body>
$body
</body>
</html>
""".trimIndent()

fun renderLogin(error: String?, csrfToken: String): String {
    val message = if (error != null) """<div class="msg err">${error.escapeHtml()}</div>""" else ""
    return page(
        "Login Owner",
        """
<main>
  <h1>IPTV Server · Login Owner</h1>
  $message
  <div class="card">
    <form method="post" action="/login" class="row">
      <input type="hidden" name="csrf" value="${csrfToken.escapeHtml()}">
      <div>
        <label for="username">Username</label>
        <input id="username" type="text" name="username" autocomplete="username" required>
      </div>
      <div>
        <label for="password">Password</label>
        <input id="password" type="password" name="password" autocomplete="current-password" required>
      </div>
      <button type="submit">Masuk</button>
    </form>
  </div>
  <p class="muted">Akun owner hanya berasal dari environment variable server; tidak ada pendaftaran.</p>
</main>
""",
    )
}

fun renderDashboard(
    csrfToken: String,
    devices: List<DeviceRow>,
    sessions: List<PairingSessionRow>,
    message: String?,
    messageIsError: Boolean,
): String {
    val msg = if (message != null) {
        """<div class="msg ${if (messageIsError) "err" else "ok"}">${message.escapeHtml()}</div>"""
    } else ""
    val deviceRows = if (devices.isEmpty()) {
        """<tr><td colspan="4" class="muted">Belum ada device terpasang.</td></tr>"""
    } else {
        devices.joinToString("") { device ->
            val status = if (device.revokedAt != null) "Dicabut ${formatTime(device.revokedAt)}" else "Aktif"
            val action = if (device.revokedAt == null) {
                """
<form method="post" action="/devices/revoke" style="margin:0">
  <input type="hidden" name="csrf" value="${csrfToken.escapeHtml()}">
  <input type="hidden" name="id" value="${device.id}">
  <button type="submit" class="danger">Cabut</button>
</form>
"""
            } else ""
            """
<tr>
  <td>${device.name.escapeHtml()}</td>
  <td>${status.escapeHtml()}<br><span class="muted">Dibuat ${formatTime(device.createdAt)}</span></td>
  <td class="hide-sm">${formatTime(device.lastSeenAt)}</td>
  <td>$action</td>
</tr>
"""
        }
    }
    val sessionRows = if (sessions.isEmpty()) {
        """<tr><td colspan="3" class="muted">Belum ada permintaan pairing.</td></tr>"""
    } else {
        sessions.joinToString("") { s ->
            """
<tr>
  <td>${s.deviceName.escapeHtml()}</td>
  <td>${s.status.escapeHtml()}</td>
  <td>${formatTime(s.expiresAt)}</td>
</tr>
"""
        }
    }
    return page(
        "Panel Owner",
        """
<header>
  <h1>Panel Owner</h1>
  <nav class="inline">
    <a href="/playlists">Playlist</a>
    <form method="post" action="/logout" style="margin:0">
      <input type="hidden" name="csrf" value="${csrfToken.escapeHtml()}">
      <button type="submit" class="secondary">Keluar</button>
    </form>
  </nav>
</header>
<main>
  $msg
  <h2>Setujui TV baru</h2>
  <div class="card">
    <p class="muted">Ketik kode 8 karakter yang tampil di TV. Kode sekali pakai dan akan kedaluwarsa.</p>
    <form method="post" action="/pair/approve" class="row">
      <input type="hidden" name="csrf" value="${csrfToken.escapeHtml()}">
      <div>
        <label for="userCode">Kode TV</label>
        <input id="userCode" class="code-input" type="text" name="userCode" placeholder="ABCD-EFGH" maxlength="12" autocomplete="off" required>
      </div>
      <div class="inline">
        <button type="submit" name="action" value="approve">Setujui</button>
        <button type="submit" name="action" value="deny" class="secondary">Tolak</button>
      </div>
    </form>
  </div>

  <h2>Device terpasang</h2>
  <div class="card">
    <table>
      <thead><tr><th>Nama</th><th>Status</th><th class="hide-sm">Terakhir cek</th><th></th></tr></thead>
      <tbody>$deviceRows</tbody>
    </table>
  </div>

  <h2>Permintaan pairing terbaru</h2>
  <div class="card">
    <table>
      <thead><tr><th>Device</th><th>Status</th><th>Kedaluwarsa</th></tr></thead>
      <tbody>$sessionRows</tbody>
    </table>
  </div>
</main>
""",
    )
}

fun renderPlaylists(
    csrfToken: String,
    playlists: List<PlaylistDto>,
    version: Int,
    message: String?,
    messageIsError: Boolean,
): String {
    val msg = if (message != null) {
        """<div class="msg ${if (messageIsError) "err" else "ok"}">${message.escapeHtml()}</div>"""
    } else ""
    val rows = buildString {
        playlists.forEachIndexed { index, playlist ->
            append(
                """
<div class="playlist-row">
  <input type="hidden" name="playlistId" value="${playlist.id.escapeHtml()}">
  <div>
    <label>Nama playlist</label>
    <input type="text" name="playlistName" value="${playlist.name.escapeHtml()}" maxlength="100">
  </div>
  <div>
    <label>URL M3U</label>
    <input type="url" name="playlistUrl" value="${playlist.url.escapeHtml()}" maxlength="2048" placeholder="http:// atau https://">
  </div>
  <label class="inline"><input type="checkbox" name="delete" value="$index"> Hapus playlist ini</label>
</div>
""",
            )
        }
        // One blank row for adding a new playlist without JavaScript.
        append(
            """
<div class="playlist-row">
  <input type="hidden" name="playlistId" value="">
  <div>
    <label>Tambah playlist (nama)</label>
    <input type="text" name="playlistName" value="" maxlength="100" placeholder="Opsional">
  </div>
  <div>
    <label>Tambah playlist (URL)</label>
    <input type="url" name="playlistUrl" value="" maxlength="2048" placeholder="http:// atau https://">
  </div>
</div>
""",
        )
    }
    return page(
        "Playlist · Panel Owner",
        """
<header>
  <h1>Playlist</h1>
  <nav class="inline">
    <a href="/">Device</a>
    <form method="post" action="/logout" style="margin:0">
      <input type="hidden" name="csrf" value="${csrfToken.escapeHtml()}">
      <button type="submit" class="secondary">Keluar</button>
    </form>
  </nav>
</header>
<main>
  $msg
  <p class="muted">Versi setting saat ini: <strong>v${version}</strong>. Perubahan versi akan diambil TV dalam ±60 detik. Favorit, kategori tersembunyi, dan mode skala tetap lokal di TV.</p>
  <div class="card">
    <form method="post" action="/playlists" class="row">
      <input type="hidden" name="csrf" value="${csrfToken.escapeHtml()}">
      <div id="playlistRows">$rows</div>
      <div class="inline" style="margin-top:12px">
        <button type="submit">Simpan</button>
        <button type="button" class="secondary" id="addRow">Tambah baris</button>
      </div>
    </form>
  </div>
</main>
<script>
document.getElementById('addRow').addEventListener('click', function () {
  var rows = document.getElementById('playlistRows');
  var blank = rows.querySelector('.playlist-row:last-child').cloneNode(true);
  blank.querySelectorAll('input').forEach(function (input) {
    if (input.type === 'checkbox') { input.checked = false; } else { input.value = ''; }
  });
  rows.appendChild(blank);
});
</script>
""",
    )
}
