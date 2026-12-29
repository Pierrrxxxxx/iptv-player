package com.example.iptvplayer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun GitHubSyncScreen(
    storage: PlaylistStorage,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val manager = remember { GitHubSyncManager.get(context) }
    val syncState by manager.state.collectAsState()

    val initialConfig = remember { storage.getGitHubConfig() }
    var owner by remember { mutableStateOf(initialConfig?.owner.orEmpty()) }
    var repo by remember { mutableStateOf(initialConfig?.repo.orEmpty()) }
    var path by remember { mutableStateOf(initialConfig?.path ?: "playlist.json") }
    var tokenInput by remember { mutableStateOf("") }
    var hasSavedToken by remember { mutableStateOf(storage.hasGitHubToken()) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    fun readTokenFile(uri: android.net.Uri) {
        val raw = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buffer = ByteArray(MAX_TOKEN_FILE_BYTES)
                var total = 0
                while (total < buffer.size) {
                    val read = stream.read(buffer, total, buffer.size - total)
                    if (read == -1) break
                    total += read
                }
                String(buffer, 0, total, Charsets.UTF_8)
            } ?: run {
                message = "File token tidak dapat dibaca."
                isError = true
                return
            }
        } catch (e: Exception) {
            message = "File token tidak dapat dibaca."
            isError = true
            return
        }
        val token = extractGitHubTokenFromText(raw)
        validateGitHubToken(token)?.let {
            message = "Isi file bukan token GitHub yang valid. Pastikan file .txt hanya berisi token."
            isError = true
            return
        }
        tokenInput = token
        message = "Token dimuat dari file. Tekan Simpan untuk menyimpan terenkripsi."
        isError = false
    }

    val tokenFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) readTokenFile(uri)
    }

    fun saveConfig() {
        val configError = validateGitHubConfig(owner, repo, path)
        if (configError != null) {
            message = configError
            isError = true
            return
        }
        if (tokenInput.isBlank() && !hasSavedToken) {
            message = "Token GitHub tidak boleh kosong."
            isError = true
            return
        }
        if (tokenInput.isNotBlank()) {
            validateGitHubToken(tokenInput)?.let {
                message = it
                isError = true
                return
            }
        }
        val saved = try {
            storage.saveGitHubConfig(owner, repo, path, tokenInput.takeIf { it.isNotBlank() })
        } catch (e: Exception) {
            false
        }
        if (!saved) {
            message = "Gagal mengenkripsi token di Android Keystore."
            isError = true
            return
        }
        tokenInput = ""
        hasSavedToken = storage.hasGitHubToken()
        manager.onConfigChanged()
        message = "Konfigurasi tersimpan. Playlist akan disinkronkan dari GitHub."
        isError = false
    }

    fun removeConfig() {
        manager.clearConfig()
        owner = ""
        repo = ""
        path = "playlist.json"
        tokenInput = ""
        hasSavedToken = false
        message = "Konfigurasi GitHub dihapus. Playlist lokal tetap tersimpan."
        isError = false
    }

    ScaledTvCanvas(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TvDimens.MainPaddingH, vertical = TvDimens.MainPaddingV),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = TvDimens.SetupMaxWidth)
                    .fillMaxWidth(),
            ) {
                Text(
                    text = "Sinkron Playlist GitHub",
                    fontSize = TvDimens.HeaderTitleFontSize,
                    fontWeight = FontWeight.Bold,
                    color = IptvColors.TextPrimary,
                )
                Spacer(Modifier.height(TvDimens.HeaderSubtitleGap))
                Text(
                    text = "Ambil playlist.json atau playlist.m3u dari repo GitHub private saat app dibuka, tiap 15 menit, atau lewat tombol Sinkron sekarang. Kalau gagal, salinan lokal tetap dipakai.",
                    fontSize = TvDimens.HeaderSubtitleFontSize,
                    color = IptvColors.TextMuted,
                )
                Spacer(Modifier.height(TvDimens.HeaderGap))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(IptvColors.Surface, RoundedCornerShape(TvDimens.CardRadius))
                        .padding(TvDimens.CardPadding),
                ) {
                    Text(
                        text = if (syncState.configured) "Status: GitHub tersimpan" else "Status: belum dikonfigurasi",
                        fontSize = TvDimens.LabelFontSize,
                        fontWeight = FontWeight.Bold,
                        color = if (syncState.configured) IptvColors.TextPrimary else IptvColors.Error,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = buildString {
                            if (syncState.configured) {
                                append("Repo: ${syncState.owner.orEmpty()}/${syncState.repo.orEmpty()}\n")
                                append("Path: ${syncState.path.orEmpty()}\n")
                                append("Token: tersimpan terenkripsi (${if (syncState.hasToken) "ada" else "belum ada"})")
                            } else {
                                append("Isi owner, repo, path file playlist, dan fine-grained token read-only.")
                            }
                            syncState.lastSuccessAt?.let { millis ->
                                val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
                                append("\nSinkron terakhir: ${fmt.format(Date(millis))}")
                            }
                            if (syncState.syncing) append("\nSedang sinkron...")
                            syncState.lastError?.let { append("\nCatatan: $it (salinan lokal tetap dipakai)") }
                        },
                        fontSize = TvDimens.HintFontSize,
                        color = IptvColors.TextMuted,
                    )
                    Spacer(Modifier.height(TvDimens.CardPadding))

                    Text(
                        text = "Owner",
                        fontSize = TvDimens.LabelFontSize,
                        fontWeight = FontWeight.Medium,
                        color = IptvColors.TextPrimary,
                    )
                    Spacer(Modifier.height(7.5.dp))
                    DesignTextField(
                        value = owner,
                        onValueChange = { owner = it },
                        placeholder = "nama-owner",
                        isError = false,
                        onSubmit = { saveConfig() },
                    )
                    Spacer(Modifier.height(TvDimens.CardPadding))

                    Text(
                        text = "Repo",
                        fontSize = TvDimens.LabelFontSize,
                        fontWeight = FontWeight.Medium,
                        color = IptvColors.TextPrimary,
                    )
                    Spacer(Modifier.height(7.5.dp))
                    DesignTextField(
                        value = repo,
                        onValueChange = { repo = it },
                        placeholder = "nama-repo",
                        isError = false,
                        onSubmit = { saveConfig() },
                    )
                    Spacer(Modifier.height(TvDimens.CardPadding))

                    Text(
                        text = "Path file playlist (playlist.json / playlist.m3u)",
                        fontSize = TvDimens.LabelFontSize,
                        fontWeight = FontWeight.Medium,
                        color = IptvColors.TextPrimary,
                    )
                    Spacer(Modifier.height(7.5.dp))
                    DesignTextField(
                        value = path,
                        onValueChange = { path = it },
                        placeholder = "playlist.json atau playlist.m3u",
                        isError = false,
                        onSubmit = { saveConfig() },
                    )
                    Spacer(Modifier.height(TvDimens.CardPadding))

                    Text(
                        text = "Fine-grained token read-only (Contents: Read)",
                        fontSize = TvDimens.LabelFontSize,
                        fontWeight = FontWeight.Medium,
                        color = IptvColors.TextPrimary,
                    )
                    Spacer(Modifier.height(7.5.dp))
                    DesignTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it },
                        placeholder = if (hasSavedToken) "Token tersimpan (kosongkan bila tidak diganti)" else "github_pat_...",
                        isError = false,
                        isPassword = true,
                        onSubmit = { saveConfig() },
                    )

                    if (message != null) {
                        Spacer(Modifier.height(9.dp))
                        Text(
                            text = message.orEmpty(),
                            fontSize = TvDimens.HintFontSize,
                            color = if (isError) IptvColors.Error else IptvColors.Accent,
                        )
                    }

                    Spacer(Modifier.height(TvDimens.CardPadding))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvButton(
                            text = "Impor Token (.txt)",
                            onClick = { tokenFilePicker.launch(arrayOf("*/*")) },
                        )
                        TvButton(
                            text = "Simpan",
                            onClick = { saveConfig() },
                            primary = true,
                        )
                        TvButton(
                            text = if (syncState.syncing) "Menyinkronkan..." else "Sinkron sekarang",
                            onClick = {
                                if (!syncState.configured) {
                                    message = "Simpan konfigurasi GitHub terlebih dahulu."
                                    isError = true
                                } else {
                                    message = "Sinkronisasi dimulai..."
                                    isError = false
                                    manager.syncNow()
                                }
                            },
                            enabled = syncState.configured && !syncState.syncing,
                        )
                        TvButton(
                            text = "Hapus Konfigurasi",
                            onClick = { removeConfig() },
                            enabled = syncState.configured || hasSavedToken,
                        )
                        TvButton(
                            text = "Kembali",
                            onClick = onBack,
                        )
                    }
                }
                Spacer(Modifier.height(15.dp))
                Text(
                    text = "Format playlist.json: [{\"id\":\"...\",\"name\":\"...\",\"url\":\"...\"}]. Format playlist.m3u: file M3U biasa (#EXTM3U + #EXTINF + URL stream). Playlist lokal yang kamu tambah sendiri tidak dihapus. Token dienkripsi dengan Android Keystore dan tidak ditulis ke log atau backup.",
                    fontSize = TvDimens.HintFontSize,
                    color = IptvColors.TextMuted,
                )
            }
        }
    }
}

private const val MAX_TOKEN_FILE_BYTES = 8192
