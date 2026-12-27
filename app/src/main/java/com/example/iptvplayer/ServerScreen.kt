package com.example.iptvplayer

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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed interface PairingUiState {
    data object Idle : PairingUiState
    data object Starting : PairingUiState
    data class Waiting(val info: PairStartInfo, val deadlineMillis: Long) : PairingUiState
    data class Success(val message: String) : PairingUiState
    data class Error(val message: String) : PairingUiState
}

@Composable
internal fun ServerScreen(
    storage: PlaylistStorage,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val manager = remember { ServerSyncManager.get(context) }
    val syncState by manager.state.collectAsState()
    val scope = rememberCoroutineScope()

    var serverUrl by remember { mutableStateOf(storage.getServerUrl().orEmpty()) }
    var deviceName by remember { mutableStateOf("Android TV") }
    var pairingState by remember { mutableStateOf<PairingUiState>(PairingUiState.Idle) }
    var pairingJob by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(Unit) {
        manager.ensureStarted()
        onDispose { pairingJob?.cancel() }
    }

    // Repaint countdown once per second while waiting.
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(pairingState) {
        while (pairingState is PairingUiState.Waiting) {
            nowMillis = System.currentTimeMillis()
            delay(1_000)
        }
    }

    fun startPairing() {
        val urlError = validateServerUrl(serverUrl)
        if (urlError != null) {
            pairingState = PairingUiState.Error(urlError)
            return
        }
        val base = normalizeServerUrl(serverUrl)
        pairingJob?.cancel()
        pairingState = PairingUiState.Starting
        pairingJob = scope.launch {
            val client = ServerClient()
            try {
                val info = client.startPair(base, deviceName.trim().ifEmpty { "Android TV" })
                val deadline = System.currentTimeMillis() + info.expiresInSeconds * 1000L
                pairingState = PairingUiState.Waiting(info, deadline)
                while (System.currentTimeMillis() < deadline) {
                    delay(info.intervalSeconds * 1000L)
                    when (val outcome = client.pollPair(base, info.deviceCode)) {
                        is PairPollOutcome.Pending -> Unit
                        is PairPollOutcome.Approved -> {
                            manager.onPaired(base, outcome.token, outcome.deviceId)
                            pairingState = PairingUiState.Success("TV berhasil dipasangkan. Playlist akan disinkronkan.")
                            return@launch
                        }
                        is PairPollOutcome.Denied -> {
                            pairingState = PairingUiState.Error("Pairing ditolak. Minta owner menyetujui kode yang baru.")
                            return@launch
                        }
                        is PairPollOutcome.Expired -> {
                            pairingState = PairingUiState.Error("Kode pairing kedaluwarsa. Mulai pairing lagi.")
                            return@launch
                        }
                    }
                }
                pairingState = PairingUiState.Error("Kode pairing kedaluwarsa. Mulai pairing lagi.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: ServerException) {
                pairingState = PairingUiState.Error(e.message ?: "Pairing gagal.")
            } catch (e: Exception) {
                pairingState = PairingUiState.Error("Pairing gagal: ${e.message ?: "kesalahan tidak dikenal"}")
            }
        }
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
                    text = "Server & Pairing TV",
                    fontSize = TvDimens.HeaderTitleFontSize,
                    fontWeight = FontWeight.Bold,
                    color = IptvColors.TextPrimary,
                )
                Spacer(Modifier.height(TvDimens.HeaderSubtitleGap))
                Text(
                    text = "URL server diisi manual dan wajib https://. Setting playlist diambil dari server tiap 60 detik; salinan lokal tetap dipakai saat server mati.",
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
                        text = if (syncState.paired) "Status: terpasang" else "Status: belum terpasang",
                        fontSize = TvDimens.LabelFontSize,
                        fontWeight = FontWeight.Bold,
                        color = if (syncState.paired) IptvColors.TextPrimary else IptvColors.Error,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = buildString {
                            append("URL server: ${storage.getServerUrl() ?: "-"}\n")
                            append("Versi setting lokal: v${storage.getSettingsVersion()}")
                            syncState.lastSuccessAt?.let { millis ->
                                val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
                                append(" · sinkron terakhir ${fmt.format(Date(millis))}")
                            }
                            if (syncState.revoked) {
                                append("\nToken dicabut owner. Lakukan pairing ulang.")
                            }
                            syncState.lastError?.let { append("\nCatatan: $it (salinan lokal tetap dipakai)") }
                        },
                        fontSize = TvDimens.HintFontSize,
                        color = IptvColors.TextMuted,
                    )
                    Spacer(Modifier.height(TvDimens.CardPadding))

                    Text(
                        text = "URL Server",
                        fontSize = TvDimens.LabelFontSize,
                        fontWeight = FontWeight.Medium,
                        color = IptvColors.TextPrimary,
                    )
                    Spacer(Modifier.height(7.5.dp))
                    DesignTextField(
                        value = serverUrl,
                        onValueChange = {
                            serverUrl = it
                            if (pairingState is PairingUiState.Error) pairingState = PairingUiState.Idle
                        },
                        placeholder = "https://iptv.example.go.altare.global",
                        isError = pairingState is PairingUiState.Error,
                        isUrl = true,
                        onSubmit = { startPairing() },
                    )
                    Spacer(Modifier.height(TvDimens.CardPadding))

                    Text(
                        text = "Nama TV (terlihat di panel owner)",
                        fontSize = TvDimens.LabelFontSize,
                        fontWeight = FontWeight.Medium,
                        color = IptvColors.TextPrimary,
                    )
                    Spacer(Modifier.height(7.5.dp))
                    DesignTextField(
                        value = deviceName,
                        onValueChange = { deviceName = it.take(64) },
                        placeholder = "Android TV",
                        isError = false,
                        onSubmit = { startPairing() },
                    )

                    when (val state = pairingState) {
                        is PairingUiState.Waiting -> {
                            Spacer(Modifier.height(TvDimens.CardPadding))
                            val remaining = ((state.deadlineMillis - nowMillis).coerceAtLeast(0) / 1000).toInt()
                            Text(
                                text = "Kode pairing (berlaku ${remaining / 60}:${(remaining % 60).toString().padStart(2, '0')})",
                                fontSize = TvDimens.LabelFontSize,
                                color = IptvColors.TextPrimary,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = state.info.userCode,
                                fontSize = TvDimens.HeaderTitleFontSize,
                                fontWeight = FontWeight.Bold,
                                color = IptvColors.Accent,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Buka panel owner di browser, masukkan kode ini, lalu tekan Setujui.",
                                fontSize = TvDimens.HintFontSize,
                                color = IptvColors.TextMuted,
                            )
                        }
                        is PairingUiState.Success -> {
                            Spacer(Modifier.height(9.dp))
                            Text(state.message, fontSize = TvDimens.HintFontSize, color = IptvColors.Accent)
                        }
                        is PairingUiState.Error -> {
                            Spacer(Modifier.height(9.dp))
                            Text(state.message, fontSize = TvDimens.HintFontSize, color = IptvColors.Error)
                        }
                        else -> Unit
                    }

                    Spacer(Modifier.height(TvDimens.CardPadding))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        TvButton(
                            text = if (pairingState is PairingUiState.Starting) "Memulai..." else "Mulai Pairing",
                            onClick = { if (pairingState !is PairingUiState.Starting) startPairing() },
                            enabled = pairingState !is PairingUiState.Starting,
                            primary = true,
                        )
                        if (pairingState is PairingUiState.Waiting || pairingState is PairingUiState.Starting) {
                            TvButton(
                                text = "Batal",
                                onClick = {
                                    pairingJob?.cancel()
                                    pairingState = PairingUiState.Idle
                                },
                            )
                        }
                        TvButton(
                            text = "Sinkron sekarang",
                            onClick = {
                                if (!syncState.paired) {
                                    pairingState = PairingUiState.Error("Belum terpasang ke server.")
                                } else {
                                    manager.syncNow()
                                }
                            },
                            enabled = syncState.paired && pairingState !is PairingUiState.Waiting,
                        )
                        TvButton(
                            text = "Kembali",
                            onClick = onBack,
                        )
                    }
                    if (syncState.paired) {
                        Spacer(Modifier.height(9.dp))
                        TvButton(
                            text = "Lepas pairing di TV ini",
                            onClick = {
                                pairingJob?.cancel()
                                manager.clearLocalSession()
                                pairingState = PairingUiState.Idle
                            },
                            enabled = pairingState !is PairingUiState.Waiting,
                        )
                    }
                }
                Spacer(Modifier.height(15.dp))
                Text(
                    text = "Favorit, kategori tersembunyi, dan mode skala tetap tersimpan lokal di TV. Playlist lokal yang kamu tambah sendiri tidak dihapus oleh sinkronisasi server.",
                    fontSize = TvDimens.HintFontSize,
                    color = IptvColors.TextMuted,
                )
            }
        }
    }
}
