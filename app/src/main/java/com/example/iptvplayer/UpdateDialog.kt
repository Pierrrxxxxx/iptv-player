package com.example.iptvplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import java.io.File

@Composable
internal fun UpdateDialogOverlay(
    state: UpdateUiState,
    currentVersion: String,
    onDismiss: () -> Unit,
    onRetryCheck: () -> Unit,
    onDownload: (AppRelease) -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onInstallAgain: (AppRelease, File) -> Unit,
) {
    if (state is UpdateUiState.Hidden) return
    val focusRequester = remember { FocusRequester() }
    val stateKey = when (state) {
        is UpdateUiState.Checking -> "checking"
        is UpdateUiState.UpToDate -> "uptodate"
        is UpdateUiState.Available -> "available:${state.release.version}"
        is UpdateUiState.Downloading -> "downloading:${state.release.version}"
        is UpdateUiState.NeedsPermission -> "permission:${state.release.version}"
        is UpdateUiState.Error -> "error"
        UpdateUiState.Hidden -> "hidden"
    }

    LaunchedEffect(stateKey) {
        withFrameNanos { }
        focusRequester.requestFocusSafely()
    }

    ScaledTvCanvas(
        modifier = Modifier.fillMaxSize(),
        backgroundColor = Color(0xCC000000),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .background(IptvColors.Surface, RoundedCornerShape(TvDimens.CardRadius))
                    .border(
                        TvDimens.BorderWidth,
                        IptvColors.Accent,
                        RoundedCornerShape(TvDimens.CardRadius),
                    )
                    .padding(TvDimens.CardPadding),
            ) {
                when (state) {
                    is UpdateUiState.Checking -> {
                        UpdateTitle("Cek update")
                        Spacer(Modifier.height(9.dp))
                        UpdateText("Memeriksa daftar rilis terbaru di GitHub…")
                        Spacer(Modifier.height(TvDimens.CardPadding))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TvButton(
                                text = "Tutup",
                                onClick = onDismiss,
                                modifier = Modifier.focusRequester(focusRequester),
                            )
                        }
                    }

                    is UpdateUiState.UpToDate -> {
                        UpdateTitle("Sudah versi terbaru")
                        Spacer(Modifier.height(9.dp))
                        UpdateText(
                            buildString {
                                append("Kamu memakai versi $currentVersion.")
                                if (!state.latestTag.isNullOrBlank()) {
                                    append(" Rilis terbaru di GitHub: ${state.latestTag}.")
                                }
                            },
                        )
                        Spacer(Modifier.height(TvDimens.CardPadding))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TvButton(
                                text = "Tutup",
                                onClick = onDismiss,
                                modifier = Modifier.focusRequester(focusRequester),
                                primary = true,
                            )
                        }
                    }

                    is UpdateUiState.Available -> {
                        UpdateTitle("Update tersedia")
                        Spacer(Modifier.height(9.dp))
                        UpdateText("Versi terbaru: ${state.release.tagName}")
                        state.release.name.takeIf { it.isNotBlank() && it != state.release.tagName }?.let {
                            Spacer(Modifier.height(3.dp))
                            UpdateText(it, muted = true)
                        }
                        if (state.release.prerelease) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "Pre-release",
                                fontSize = TvDimens.HintFontSize,
                                fontWeight = FontWeight.Bold,
                                color = IptvColors.Accent,
                            )
                        }
                        if (state.release.body.isNotBlank()) {
                            Spacer(Modifier.height(9.dp))
                            Text(
                                text = state.release.body,
                                fontSize = TvDimens.HintFontSize,
                                color = IptvColors.TextMuted,
                                maxLines = 5,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        AppUpdateChecker.formatSize(state.release.apkSize)?.let { size ->
                            Spacer(Modifier.height(9.dp))
                            UpdateText("Ukuran APK: $size", muted = true)
                        }
                        Spacer(Modifier.height(TvDimens.CardPadding))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TvButton(
                                text = "Download",
                                onClick = { onDownload(state.release) },
                                modifier = Modifier.focusRequester(focusRequester),
                                primary = true,
                            )
                            TvButton(
                                text = "Tutup",
                                onClick = onDismiss,
                            )
                        }
                    }

                    is UpdateUiState.Downloading -> {
                        UpdateTitle("Mengunduh update")
                        Spacer(Modifier.height(9.dp))
                        UpdateText("Versi ${state.release.tagName}")
                        Spacer(Modifier.height(12.dp))
                        val fraction = state.progress?.let { (it / 100f).coerceIn(0f, 1f) } ?: 0.35f
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(9.dp)
                                .background(IptvColors.SurfaceHigh, RoundedCornerShape(4.5.dp)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .height(9.dp)
                                    .background(IptvColors.Accent, RoundedCornerShape(4.5.dp)),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        UpdateText(
                            text = state.progress?.let { "$it%" } ?: "Mengunduh…",
                            muted = true,
                        )
                        Spacer(Modifier.height(TvDimens.CardPadding))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TvButton(
                                text = "Batal",
                                onClick = onDismiss,
                                modifier = Modifier.focusRequester(focusRequester),
                            )
                        }
                    }

                    is UpdateUiState.NeedsPermission -> {
                        UpdateTitle("Izin diperlukan")
                        Spacer(Modifier.height(9.dp))
                        UpdateText(
                            "Aktifkan izin \"Install unknown apps\" untuk IPTV Player, lalu kembali dan tekan Coba Install.",
                        )
                        Spacer(Modifier.height(TvDimens.CardPadding))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TvButton(
                                text = "Buka Pengaturan",
                                onClick = onOpenPermissionSettings,
                                modifier = Modifier.focusRequester(focusRequester),
                                primary = true,
                            )
                            TvButton(
                                text = "Coba Install",
                                onClick = { onInstallAgain(state.release, state.file) },
                            )
                            TvButton(
                                text = "Tutup",
                                onClick = onDismiss,
                            )
                        }
                    }

                    is UpdateUiState.Error -> {
                        UpdateTitle("Gagal cek update")
                        Spacer(Modifier.height(9.dp))
                        UpdateText(state.message)
                        Spacer(Modifier.height(TvDimens.CardPadding))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TvButton(
                                text = "Coba Lagi",
                                onClick = onRetryCheck,
                                modifier = Modifier.focusRequester(focusRequester),
                                primary = true,
                            )
                            TvButton(
                                text = "Tutup",
                                onClick = onDismiss,
                            )
                        }
                    }

                    UpdateUiState.Hidden -> Unit
                }
            }
        }
    }
}

@Composable
private fun UpdateTitle(text: String) {
    Text(
        text = text,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        color = IptvColors.TextPrimary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun UpdateText(
    text: String,
    muted: Boolean = false,
) {
    Text(
        text = text,
        fontSize = TvDimens.BodyFontSize,
        color = if (muted) IptvColors.TextMuted else IptvColors.TextPrimary,
        maxLines = 6,
        overflow = TextOverflow.Ellipsis,
    )
}
