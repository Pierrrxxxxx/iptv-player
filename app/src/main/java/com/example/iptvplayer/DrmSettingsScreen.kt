package com.example.iptvplayer

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text

@Composable
internal fun DrmSettingsScreen(
    playlistName: String,
    channels: List<Channel>,
    overrides: Map<String, ChannelDrmOverride>,
    onSaveOverride: (Channel, ChannelDrmOverride?) -> Unit,
    onBack: () -> Unit,
) {
    val backFocusRequester = remember { FocusRequester() }
    val channelFocusRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    var editingChannel by remember { mutableStateOf<Channel?>(null) }
    var focusRequestChannelId by remember { mutableStateOf<Int?>(null) }
    var focusResetKey by remember { mutableStateOf(0) }

    LaunchedEffect(focusResetKey, channels.size) {
        withFrameNanos { }
        val targetRequester = focusRequestChannelId?.let { channelFocusRequesters[it] }
        val firstRequester = channels.firstOrNull()?.let { channelFocusRequesters[it.id] }
        when {
            targetRequester != null && targetRequester.requestFocusSafely() -> Unit
            focusRequestChannelId == null &&
                firstRequester != null &&
                firstRequester.requestFocusSafely() -> Unit

            else -> backFocusRequester.requestFocusSafely()
        }
    }

    ScaledTvCanvas(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = TvDimens.MainPaddingH, vertical = TvDimens.MainPaddingV),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "DRM per Channel",
                        fontSize = TvDimens.HeaderTitleFontSize,
                        fontWeight = FontWeight.Bold,
                        color = IptvColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(TvDimens.HeaderSubtitleGap))
                    Text(
                        text = "$playlistName • ${channels.size} channel",
                        fontSize = TvDimens.HeaderSubtitleFontSize,
                        color = IptvColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(TvDimens.HeaderGap))
                TvButton(
                    text = "Kembali",
                    onClick = onBack,
                    modifier = Modifier.focusRequester(backFocusRequester),
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(IptvColors.Surface, RoundedCornerShape(TvDimens.FieldRadius))
                    .border(
                        TvDimens.HairlineBorderWidth,
                        IptvColors.OutlineVariant,
                        RoundedCornerShape(TvDimens.FieldRadius),
                    )
                    .padding(horizontal = 13.dp, vertical = 9.dp),
            ) {
                Text(
                    text = "DRM dari #KODIPROP / suffix URL dipakai otomatis. Isi manual di sini hanya untuk menimpa license URL Widevine, ClearKey KID:KEY, atau header channel tertentu; simpan kosong untuk kembali ke playlist.",
                    fontSize = TvDimens.HintFontSize,
                    lineHeight = 14.sp,
                    color = IptvColors.TextCategory,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(12.dp))
            if (channels.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Belum ada channel.",
                        fontSize = TvDimens.LoadingFontSize,
                        color = IptvColors.TextMuted,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(TvDimens.CategoryGap),
                ) {
                    items(
                        items = channels,
                        key = { channel -> channel.id },
                    ) { channel ->
                        val override = overrides[channel.drmOverrideKey()]
                        val playlistDrm = channel.drm?.takeIf { it.isWidevine }
                        val hasPlaylistClearKey =
                            channel.drm?.isClearKey == true && !channel.drm?.clearKey.isNullOrBlank()
                        val hasActiveDrm = override != null || playlistDrm != null || hasPlaylistClearKey
                        val status = when {
                            override != null && override.isClearKey ->
                                "Manual: ClearKey • ${override.headers.size} header"

                            override != null && playlistDrm != null ->
                                "Manual: ${extractHost(override.licenseUrl)} • Playlist: Widevine"

                            override != null ->
                                "Manual: ${extractHost(override.licenseUrl)} • ${override.headers.size} header"

                            playlistDrm != null ->
                                "Playlist: Widevine (${extractHost(playlistDrm.licenseUrl)})"

                            hasPlaylistClearKey ->
                                "Playlist: ClearKey"

                            channel.drm != null ->
                                "Playlist: DRM lain (${channel.drm?.licenseType ?: "tidak dikenal"})"

                            else -> "Tanpa DRM playlist"
                        }
                        val statusColor = when {
                            hasActiveDrm -> IptvColors.Accent
                            channel.drm != null -> IptvColors.TextCategory
                            else -> IptvColors.TextMuted
                        }
                        val badgeLabel = when {
                            override != null -> "Manual"
                            playlistDrm != null -> "Widevine"
                            hasPlaylistClearKey -> "ClearKey"
                            channel.drm != null -> "DRM lain"
                            else -> null
                        }
                        val rowShape = RoundedCornerShape(TvDimens.TileRadius)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(IptvColors.SurfaceHigh, rowShape)
                                .border(
                                    TvDimens.HairlineBorderWidth,
                                    if (override != null) {
                                        IptvColors.Accent.copy(alpha = 0.4f)
                                    } else {
                                        IptvColors.OutlineVariant
                                    },
                                    rowShape,
                                )
                                .padding(horizontal = TvDimens.TilePadding, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = channel.name,
                                        modifier = Modifier.weight(1f, fill = false),
                                        fontSize = TvDimens.TileNameFontSize,
                                        fontWeight = FontWeight.Bold,
                                        color = IptvColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    badgeLabel?.let { label ->
                                        DrmStatusBadge(
                                            text = label,
                                            isAccent = hasActiveDrm,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${channel.category} • ",
                                        fontSize = TvDimens.TileSourceFontSize,
                                        color = IptvColors.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = status,
                                        modifier = Modifier.weight(1f),
                                        fontSize = TvDimens.TileSourceFontSize,
                                        fontWeight = if (hasActiveDrm) FontWeight.Medium else FontWeight.Normal,
                                        color = statusColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            TvButton(
                                text = if (override != null) "Edit Manual" else "Atur Manual",
                                onClick = { editingChannel = channel },
                                primary = override != null,
                                modifier = Modifier.focusRequester(
                                    channelFocusRequesters.getOrPut(channel.id) { FocusRequester() },
                                ),
                            )
                        }
                    }
                }
            }
        }

        editingChannel?.let { channel ->
            ChannelDrmEditDialog(
                channel = channel,
                existingOverride = overrides[channel.drmOverrideKey()],
                onSave = { override ->
                    onSaveOverride(channel, override)
                    editingChannel = null
                    focusRequestChannelId = channel.id
                    focusResetKey += 1
                },
                onDismiss = {
                    editingChannel = null
                    focusRequestChannelId = channel.id
                    focusResetKey += 1
                },
            )
        }
    }
}

@Composable
private fun ChannelDrmEditDialog(
    channel: Channel,
    existingOverride: ChannelDrmOverride?,
    onSave: (ChannelDrmOverride?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    val licenseFocusRequester = remember { FocusRequester() }
    var licenseUrl by remember(channel.id) {
        mutableStateOf(
            existingOverride?.let { override ->
                if (override.isClearKey) override.clearKey.orEmpty() else override.licenseUrl
            }.orEmpty(),
        )
    }
    var headersText by remember(channel.id) {
        mutableStateOf(formatDrmHeaders(existingOverride?.headers.orEmpty()))
    }
    var errorMessage by remember(channel.id) { mutableStateOf<String?>(null) }

    fun hideKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
        focusManager.clearFocus()
        view.clearFocus()
        view.context.findActivity()?.enableImmersiveMode()
    }

    LaunchedEffect(channel.id) {
        withFrameNanos { }
        licenseFocusRequester.requestFocusSafely()
    }

    fun submit() {
        val cleanInput = licenseUrl.trim()
        val parsedHeaders = parseDrmHeadersText(headersText)
        when {
            cleanInput.isEmpty() && headersText.isBlank() -> {
                hideKeyboard()
                onSave(null)
            }

            cleanInput.isEmpty() -> {
                errorMessage = "License URL / KID:KEY wajib diisi (atau kosongkan header juga untuk menghapus manual)."
            }

            parsedHeaders == null -> {
                errorMessage = "Format header tidak valid. Contoh: Authorization: Bearer ... | User-Agent=..."
            }

            else -> {
                val clearKey = normalizeClearKey(cleanInput)
                when {
                    clearKey != null -> {
                        hideKeyboard()
                        onSave(
                            ChannelDrmOverride(
                                licenseUrl = "",
                                headers = parsedHeaders,
                                clearKey = clearKey,
                            ),
                        )
                    }

                    isSupportedLicenseUrl(cleanInput) -> {
                        hideKeyboard()
                        onSave(ChannelDrmOverride(cleanInput, parsedHeaders))
                    }

                    else -> {
                        errorMessage = "Isi License URL http(s) atau ClearKey KID:KEY (32 hex : 32 hex)."
                    }
                }
            }
        }
    }

    val dialogShape = RoundedCornerShape(TvDimens.CardRadius)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xCC000000))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    hideKeyboard()
                    onDismiss()
                },
            )
            .padding(horizontal = 24.dp, vertical = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .clip(dialogShape)
                .background(IptvColors.Surface, dialogShape)
                .border(TvDimens.BorderWidth, IptvColors.Accent, dialogShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TvDimens.CardPadding, vertical = 18.dp),
        ) {
            Text(
                text = "DRM Manual: ${channel.name}",
                fontSize = TvDimens.ErrorTitleFontSize,
                fontWeight = FontWeight.Bold,
                color = IptvColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            val playlistDrm = channel.drm?.takeIf { it.isWidevine }
            val hasPlaylistClearKey =
                channel.drm?.isClearKey == true && !channel.drm?.clearKey.isNullOrBlank()
            Text(
                text = when {
                    playlistDrm != null ->
                        "DRM playlist: Widevine (${extractHost(playlistDrm.licenseUrl)}) • ${playlistDrm.headers.size} header"

                    hasPlaylistClearKey ->
                        "DRM playlist: ClearKey lokal (${channel.drm?.headers?.size ?: 0} header)"

                    channel.drm?.isClearKey == true ->
                        "DRM playlist: ClearKey (${channel.drm?.headers?.size ?: 0} header)"

                    channel.drm != null ->
                        "DRM playlist: ${channel.drm?.licenseType ?: "tidak dikenal"}"

                    else -> "DRM playlist: tidak ada"
                },
                fontSize = TvDimens.HintFontSize,
                color = if (playlistDrm != null || hasPlaylistClearKey) {
                    IptvColors.Accent
                } else {
                    IptvColors.TextMuted
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "License URL (Widevine) / KID:KEY ClearKey",
                fontSize = TvDimens.LabelFontSize,
                fontWeight = FontWeight.Medium,
                color = IptvColors.TextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            DesignTextField(
                value = licenseUrl,
                onValueChange = {
                    licenseUrl = it
                    if (errorMessage != null) errorMessage = null
                },
                placeholder = "https://license.example.com/widevine atau 32hex:32hex",
                isError = errorMessage != null,
                isUrl = true,
                onSubmit = {},
                modifier = Modifier.focusRequester(licenseFocusRequester),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "ClearKey statis: KID:KEY (masing-masing 32 hex, pisahkan koma bila lebih dari satu).",
                fontSize = TvDimens.HintFontSize,
                lineHeight = 13.5.sp,
                color = IptvColors.TextMuted,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Header (opsional)",
                fontSize = TvDimens.LabelFontSize,
                fontWeight = FontWeight.Medium,
                color = IptvColors.TextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            DesignTextField(
                value = headersText,
                onValueChange = {
                    headersText = it
                    if (errorMessage != null) errorMessage = null
                },
                placeholder = "Authorization: Bearer ... | User-Agent=...",
                isError = errorMessage != null,
                onSubmit = {},
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Pisahkan beberapa header dengan | atau ; (format Nama: Nilai atau Nama=Nilai).",
                fontSize = TvDimens.HintFontSize,
                lineHeight = 13.5.sp,
                color = IptvColors.TextMuted,
            )
            if (errorMessage != null) {
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Color(0x2EF87171),
                            RoundedCornerShape(TvDimens.FieldRadius),
                        )
                        .border(
                            TvDimens.HairlineBorderWidth,
                            IptvColors.Error.copy(alpha = 0.6f),
                            RoundedCornerShape(TvDimens.FieldRadius),
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = errorMessage ?: "",
                        fontSize = TvDimens.HintFontSize,
                        lineHeight = 14.sp,
                        color = IptvColors.ErrorSoft,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvButton(
                    text = "Simpan",
                    onClick = { submit() },
                    primary = true,
                )
                if (existingOverride != null) {
                    TvButton(
                        text = "Hapus Manual",
                        onClick = {
                            hideKeyboard()
                            onSave(null)
                        },
                    )
                }
                Spacer(Modifier.weight(1f))
                TvButton(
                    text = "Batal",
                    onClick = {
                        hideKeyboard()
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun DrmStatusBadge(
    text: String,
    isAccent: Boolean,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .background(
                color = if (isAccent) IptvColors.NavActiveBg else IptvColors.SurfaceHighest,
                shape = shape,
            )
            .border(
                width = TvDimens.HairlineBorderWidth,
                color = if (isAccent) IptvColors.Accent.copy(alpha = 0.4f) else IptvColors.OutlineVariant,
                shape = shape,
            )
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isAccent) IptvColors.NavActiveText else IptvColors.TextMuted,
            maxLines = 1,
        )
    }
}
