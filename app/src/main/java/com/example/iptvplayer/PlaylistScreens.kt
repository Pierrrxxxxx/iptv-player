package com.example.iptvplayer

import android.content.Context
import android.view.inputmethod.InputMethodManager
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text

internal enum class PlaylistFormField {
    Name,
    Url,
}

@Composable
internal fun PlaylistFormScreen(
    title: String,
    name: String,
    url: String,
    focusField: PlaylistFormField,
    isLoading: Boolean,
    errorMessage: String?,
    canCancel: Boolean,
    submitLabel: String,
    focusResetKey: Int,
    onCheckUpdate: () -> Unit,
    onOpenGitHubSync: () -> Unit,
    onNameChange: (String) -> Unit,
    onUrlChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    val nameFocusRequester = remember { FocusRequester() }
    val urlFocusRequester = remember { FocusRequester() }

    fun submitAndCloseKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
        focusManager.clearFocus()
        view.clearFocus()
        view.context.findActivity()?.enableImmersiveMode()
        onSubmit()
    }

    LaunchedEffect(focusResetKey) {
        withFrameNanos { }
        view.context.findActivity()?.enableImmersiveMode()
        if (focusField == PlaylistFormField.Name) {
            nameFocusRequester.requestFocusSafely()
        } else {
            urlFocusRequester.requestFocusSafely()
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
                    text = title,
                    fontSize = TvDimens.HeaderTitleFontSize,
                    fontWeight = FontWeight.Bold,
                    color = IptvColors.TextPrimary,
                )
                Spacer(Modifier.height(TvDimens.HeaderSubtitleGap))
                Text(
                    text = "Satu playlist berisi satu URL M3U/M3U8. Data disimpan di perangkat ini.",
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
                        text = "Nama Playlist",
                        fontSize = TvDimens.LabelFontSize,
                        fontWeight = FontWeight.Medium,
                        color = IptvColors.TextPrimary,
                    )
                    Spacer(Modifier.height(7.5.dp))
                    DesignTextField(
                        value = name,
                        onValueChange = onNameChange,
                        placeholder = "Contoh: TV Rumah",
                        isError = errorMessage != null,
                        onSubmit = { submitAndCloseKeyboard() },
                        modifier = Modifier.focusRequester(nameFocusRequester),
                    )
                    Spacer(Modifier.height(TvDimens.CardPadding))
                    Text(
                        text = "URL Playlist M3U",
                        fontSize = TvDimens.LabelFontSize,
                        fontWeight = FontWeight.Medium,
                        color = IptvColors.TextPrimary,
                    )
                    Spacer(Modifier.height(7.5.dp))
                    DesignTextField(
                        value = url,
                        onValueChange = onUrlChange,
                        placeholder = "https://contoh.com/playlist.m3u",
                        isError = errorMessage != null,
                        isUrl = true,
                        onSubmit = { submitAndCloseKeyboard() },
                        modifier = Modifier.focusRequester(urlFocusRequester),
                    )
                    if (errorMessage != null) {
                        Spacer(Modifier.height(9.dp))
                        Text(
                            text = errorMessage,
                            fontSize = TvDimens.HintFontSize,
                            color = IptvColors.Error,
                        )
                    }
                    Spacer(Modifier.height(TvDimens.CardPadding))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvButton(
                            text = if (isLoading) "Memuat playlist..." else submitLabel,
                            onClick = { if (!isLoading) submitAndCloseKeyboard() },
                            enabled = !isLoading,
                            primary = true,
                        )
                        if (canCancel) {
                            TvButton(
                                text = "Batal",
                                onClick = { if (!isLoading) onCancel() },
                                enabled = !isLoading,
                            )
                        }
                        TvButton(
                            text = "Cek update",
                            onClick = { if (!isLoading) onCheckUpdate() },
                            enabled = !isLoading,
                        )
                        TvButton(
                            text = "GitHub",
                            onClick = { if (!isLoading) onOpenGitHubSync() },
                            enabled = !isLoading,
                        )
                    }
                }
                Spacer(Modifier.height(15.dp))
                Text(
                    text = "Tekan OK pada kolom untuk mengetik. Gunakan tombol atas/bawah untuk berpindah fokus.",
                    fontSize = TvDimens.HintFontSize,
                    color = IptvColors.TextMuted,
                )
            }
        }
    }
}

@Composable
internal fun DesignTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isError: Boolean,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    isUrl: Boolean = false,
    isPassword: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    var isFocused by remember { mutableStateOf(false) }
    val fieldShape = RoundedCornerShape(TvDimens.FieldRadius)

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused },
        enabled = true,
        singleLine = true,
        textStyle = TextStyle(
            color = IptvColors.TextPrimary,
            fontSize = TvDimens.InputFontSize,
        ),
        cursorBrush = SolidColor(IptvColors.Accent),
        visualTransformation = if (isPassword) {
            androidx.compose.ui.text.input.PasswordVisualTransformation()
        } else {
            androidx.compose.ui.text.input.VisualTransformation.None
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                isPassword -> KeyboardType.Password
                isUrl -> KeyboardType.Uri
                else -> KeyboardType.Text
            },
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(
            onDone = {
                focusManager.clearFocus()
                onSubmit()
            },
        ),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(IptvColors.SurfaceHigh, fieldShape)
                    .border(
                        width = TvDimens.BorderWidth,
                        color = when {
                            isError -> IptvColors.Error
                            isFocused -> IptvColors.Accent
                            else -> IptvColors.Outline
                        },
                        shape = fieldShape,
                    )
                    .padding(horizontal = TvDimens.FieldPadding, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = TvDimens.InputFontSize,
                        color = IptvColors.TextMuted,
                    )
                }
                innerTextField()
            }
        },
    )
}

@Composable
internal fun PlaylistManagerScreen(
    playlists: List<PlaylistSource>,
    activePlaylistId: String?,
    onActivate: (PlaylistSource) -> Unit,
    onAdd: () -> Unit,
    onRename: (PlaylistSource) -> Unit,
    onEditUrl: (PlaylistSource) -> Unit,
    onDelete: (PlaylistSource) -> Unit,
    onOpenGitHubSync: () -> Unit,
    onBack: () -> Unit,
) {
    val addFocusRequester = remember { FocusRequester() }
    val deleteCancelFocusRequester = remember { FocusRequester() }
    var pendingDelete by remember { mutableStateOf<PlaylistSource?>(null) }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        addFocusRequester.requestFocusSafely()
    }

    LaunchedEffect(pendingDelete) {
        if (pendingDelete != null) {
            withFrameNanos { }
            deleteCancelFocusRequester.requestFocusSafely()
        }
    }

    ScaledTvCanvas(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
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
                            text = "Kelola Playlist",
                            fontSize = TvDimens.HeaderTitleFontSize,
                            fontWeight = FontWeight.Bold,
                            color = IptvColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(TvDimens.HeaderSubtitleGap))
                        Text(
                            text = "${playlists.size} playlist",
                            fontSize = TvDimens.HeaderSubtitleFontSize,
                            color = IptvColors.TextMuted,
                        )
                    }
                    Spacer(Modifier.width(TvDimens.HeaderGap))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvButton(
                            text = "Tambah Playlist",
                            onClick = onAdd,
                            modifier = Modifier.focusRequester(addFocusRequester),
                            primary = true,
                        )
                        TvButton(
                            text = "GitHub",
                            onClick = onOpenGitHubSync,
                        )
                        TvButton(
                            text = "Kembali",
                            onClick = onBack,
                        )
                    }
                }
                Spacer(Modifier.height(TvDimens.HeaderGap))
                if (playlists.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Belum ada playlist.",
                            fontSize = TvDimens.LoadingFontSize,
                            color = IptvColors.TextMuted,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(TvDimens.GridGap),
                    ) {
                        items(
                            items = playlists,
                            key = { playlist -> playlist.id },
                        ) { playlist ->
                            val isActive = playlist.id == activePlaylistId
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(IptvColors.SurfaceHigh, RoundedCornerShape(TvDimens.TileRadius))
                                    .padding(TvDimens.TilePadding),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = playlist.name,
                                            fontSize = TvDimens.TileNameFontSize,
                                            fontWeight = FontWeight.Bold,
                                            color = IptvColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.height(1.5.dp))
                                        Text(
                                            text = playlist.url,
                                            fontSize = TvDimens.TileSourceFontSize,
                                            color = IptvColors.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (isActive) {
                                        Spacer(Modifier.width(9.dp))
                                        Text(
                                            text = "AKTIF",
                                            fontSize = TvDimens.HintFontSize,
                                            fontWeight = FontWeight.Bold,
                                            color = IptvColors.Accent,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(9.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (!isActive) {
                                        TvButton(
                                            text = "Aktifkan",
                                            onClick = { onActivate(playlist) },
                                            primary = true,
                                        )
                                    } else {
                                        Text(
                                            text = "Sedang aktif",
                                            fontSize = TvDimens.HintFontSize,
                                            color = IptvColors.Accent,
                                        )
                                    }
                                    TvButton(
                                        text = "Ganti Nama",
                                        onClick = { onRename(playlist) },
                                    )
                                    if (!playlist.isLocalM3u) {
                                        TvButton(
                                            text = "Edit URL",
                                            onClick = { onEditUrl(playlist) },
                                        )
                                    }
                                    TvButton(
                                        text = "Hapus",
                                        onClick = { pendingDelete = playlist },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            pendingDelete?.let { target ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xCC000000)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 420.dp)
                            .fillMaxWidth()
                            .background(IptvColors.Surface, RoundedCornerShape(TvDimens.CardRadius))
                            .border(
                                TvDimens.BorderWidth,
                                IptvColors.Error,
                                RoundedCornerShape(TvDimens.CardRadius),
                            )
                            .padding(TvDimens.CardPadding),
                    ) {
                        Text(
                            text = "Hapus playlist?",
                            fontSize = TvDimens.ErrorTitleFontSize,
                            fontWeight = FontWeight.Bold,
                            color = IptvColors.TextPrimary,
                        )
                        Spacer(Modifier.height(9.dp))
                        Text(
                            text = "\"${target.name}\" akan dihapus beserta favoritnya.",
                            fontSize = TvDimens.BodyFontSize,
                            color = IptvColors.TextMuted,
                        )
                        Spacer(Modifier.height(TvDimens.CardPadding))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TvButton(
                                text = "Batal",
                                onClick = { pendingDelete = null },
                                modifier = Modifier.focusRequester(deleteCancelFocusRequester),
                            )
                            TvButton(
                                text = "Hapus",
                                onClick = {
                                    pendingDelete = null
                                    onDelete(target)
                                },
                                primary = true,
                            )
                        }
                    }
                }
            }
        }
    }
}
