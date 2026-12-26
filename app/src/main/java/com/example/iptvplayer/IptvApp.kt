package com.example.iptvplayer

import android.content.Context
import android.util.Log
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AppScreen {
    Setup,
    Browser,
    Player,
}

@Composable
fun IptvApp(storage: PlaylistStorage) {
    val repository = remember { PlaylistRepository() }
    val scope = rememberCoroutineScope()

    var savedUrl by remember { mutableStateOf(storage.getPlaylistUrl()) }
    var urlInput by remember { mutableStateOf(savedUrl.orEmpty()) }
    var playlist by remember { mutableStateOf<Playlist?>(null) }
    var screen by remember {
        mutableStateOf(if (savedUrl == null) AppScreen.Setup else AppScreen.Browser)
    }
    var selectedChannelId by remember { mutableStateOf<Int?>(null) }
    var selectedCategoryName by remember { mutableStateOf<String?>(null) }
    var favoriteKeys by remember { mutableStateOf(storage.getFavoriteKeys()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun loadPlaylist(rawUrl: String) {
        if (isLoading) return

        val url = rawUrl.trim()
        val validationError = validatePlaylistUrl(url)
        if (validationError != null) {
            errorMessage = validationError
            return
        }

        isLoading = true
        errorMessage = null
        scope.launch {
            try {
                val loadedPlaylist = repository.load(url)
                playlist = loadedPlaylist
                savedUrl = url
                urlInput = url
                storage.savePlaylistUrl(url)
                selectedChannelId = null
                selectedCategoryName = null
                screen = AppScreen.Browser
            } catch (e: PlaylistException) {
                errorMessage = e.message ?: "Gagal memuat playlist."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorMessage = "Terjadi kesalahan saat memuat playlist."
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        val initialUrl = savedUrl
        if (initialUrl != null) {
            loadPlaylist(initialUrl)
        }
    }

    val rootView = LocalView.current
    LaunchedEffect(screen) {
        withFrameNanos { }
        rootView.context.findActivity()?.enableImmersiveMode()
    }

    BackHandler(enabled = screen == AppScreen.Setup && playlist != null) {
        errorMessage = null
        screen = AppScreen.Browser
    }

    when (screen) {
        AppScreen.Setup -> SetupScreen(
            url = urlInput,
            onUrlChange = {
                urlInput = it
                if (errorMessage != null) errorMessage = null
            },
            isLoading = isLoading,
            errorMessage = errorMessage,
            canCancel = playlist != null,
            onSubmit = { loadPlaylist(urlInput) },
            onCancel = {
                errorMessage = null
                screen = AppScreen.Browser
            },
        )

        AppScreen.Browser -> {
            val currentPlaylist = playlist
            if (currentPlaylist == null) {
                BrowserStatusScreen(
                    isLoading = isLoading,
                    errorMessage = errorMessage,
                    onRetry = { loadPlaylist(savedUrl ?: urlInput) },
                    onEditUrl = {
                        urlInput = savedUrl.orEmpty()
                        errorMessage = null
                        screen = AppScreen.Setup
                    },
                )
            } else {
                ChannelBrowserScreen(
                    playlist = currentPlaylist,
                    selectedChannelId = selectedChannelId,
                    selectedCategoryName = selectedCategoryName,
                    favoriteKeys = favoriteKeys,
                    onSelectCategory = { selectedCategoryName = it },
                    onChannelClick = { channel ->
                        Log.d(
                            "IptvApp",
                            "Channel diklik: id=${channel.id}, nama=${channel.name} -> buka Player",
                        )
                        selectedChannelId = channel.id
                        screen = AppScreen.Player
                    },
                    onToggleFavorite = { channel ->
                        val key = channel.favoriteKey()
                        val wasFavorite = key in favoriteKeys
                        val updated = if (wasFavorite) favoriteKeys - key else favoriteKeys + key
                        favoriteKeys = updated
                        storage.saveFavoriteKeys(updated)
                        Log.d(
                            "IptvApp",
                            "Favorit ${if (wasFavorite) "dihapus" else "ditambah"}: " +
                                "id=${channel.id}, nama=${channel.name}",
                        )
                    },
                    onEditUrl = {
                        urlInput = savedUrl.orEmpty()
                        errorMessage = null
                        screen = AppScreen.Setup
                    },
                )
            }
        }

        AppScreen.Player -> {
            val currentPlaylist = playlist
            val currentChannel = currentPlaylist?.channels?.firstOrNull { it.id == selectedChannelId }

            if (currentPlaylist == null || currentChannel == null) {
                LaunchedEffect(Unit) {
                    selectedChannelId = null
                    screen = AppScreen.Browser
                }
            } else {
                val orderedChannels = currentPlaylist.orderedChannels
                val currentIndex = orderedChannels
                    .indexOfFirst { it.id == currentChannel.id }
                    .coerceAtLeast(0)

                PlayerScreen(
                    channel = currentChannel,
                    channelNumber = currentIndex + 1,
                    channelCount = orderedChannels.size,
                    storage = storage,
                    onPrevious = {
                        if (orderedChannels.size > 1) {
                            val previousIndex =
                                (currentIndex - 1 + orderedChannels.size) % orderedChannels.size
                            selectedChannelId = orderedChannels[previousIndex].id
                        }
                    },
                    onNext = {
                        if (orderedChannels.size > 1) {
                            val nextIndex = (currentIndex + 1) % orderedChannels.size
                            selectedChannelId = orderedChannels[nextIndex].id
                        }
                    },
                    onBackToList = {
                        screen = AppScreen.Browser
                    },
                )
            }
        }
    }
}

@Composable
private fun SetupScreen(
    url: String,
    onUrlChange: (String) -> Unit,
    isLoading: Boolean,
    errorMessage: String?,
    canCancel: Boolean,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
) {
    val urlFocusRequester = remember { FocusRequester() }
    val context = LocalContext.current
    val view = LocalView.current
    val focusManager = LocalFocusManager.current

    fun submitAndCloseKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
        focusManager.clearFocus()
        view.clearFocus()
        view.context.findActivity()?.enableImmersiveMode()
        onSubmit()
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        view.context.findActivity()?.enableImmersiveMode()
        urlFocusRequester.requestFocus()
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
                    text = "IPTV Player",
                    fontSize = TvDimens.HeaderTitleFontSize,
                    fontWeight = FontWeight.Bold,
                    color = IptvColors.TextPrimary,
                )
                Spacer(Modifier.height(TvDimens.HeaderSubtitleGap))
                Text(
                    text = "Masukkan URL playlist M3U. Playlist akan disimpan di perangkat ini.",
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
                        text = "URL Playlist M3U",
                        fontSize = TvDimens.LabelFontSize,
                        fontWeight = FontWeight.Medium,
                        color = IptvColors.TextPrimary,
                    )
                    Spacer(Modifier.height(7.5.dp))
                    PlaylistUrlField(
                        value = url,
                        onValueChange = onUrlChange,
                        onSubmit = { submitAndCloseKeyboard() },
                        isError = errorMessage != null,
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
                            text = if (isLoading) "Memuat playlist..." else "Simpan & Muat",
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
                    }
                }
                Spacer(Modifier.height(15.dp))
                Text(
                    text = "Tekan OK pada kolom URL untuk mengetik. Gunakan tombol atas/bawah untuk berpindah fokus.",
                    fontSize = TvDimens.HintFontSize,
                    color = IptvColors.TextMuted,
                )
            }
        }
    }
}

@Composable
private fun PlaylistUrlField(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    isError: Boolean,
    modifier: Modifier = Modifier,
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
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Uri,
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
                        text = "https://contoh.com/playlist.m3u",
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
private fun BrowserStatusScreen(
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onEditUrl: () -> Unit,
) {
    val retryFocusRequester = remember { FocusRequester() }

    LaunchedEffect(errorMessage) {
        if (errorMessage != null) {
            retryFocusRequester.requestFocus()
        }
    }

    ScaledTvCanvas(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = TvDimens.MainPaddingH, vertical = TvDimens.MainPaddingV),
            contentAlignment = Alignment.Center,
        ) {
            if (errorMessage != null) {
                Column(
                    modifier = Modifier
                        .widthIn(max = TvDimens.StatusMaxWidth)
                        .fillMaxWidth()
                        .background(IptvColors.Surface, RoundedCornerShape(TvDimens.CardRadius))
                        .padding(TvDimens.CardPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Playlist gagal dimuat",
                        fontSize = TvDimens.ErrorTitleFontSize,
                        fontWeight = FontWeight.Bold,
                        color = IptvColors.TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(9.dp))
                    Text(
                        text = errorMessage,
                        fontSize = TvDimens.BodyFontSize,
                        color = IptvColors.ErrorSoft,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(TvDimens.CardPadding))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvButton(
                            text = "Coba Lagi",
                            onClick = onRetry,
                            modifier = Modifier.focusRequester(retryFocusRequester),
                            primary = true,
                        )
                        TvButton(
                            text = "Ubah URL",
                            onClick = onEditUrl,
                        )
                    }
                }
            } else {
                Text(
                    text = if (isLoading) "Memuat playlist..." else "Menyiapkan playlist...",
                    fontSize = TvDimens.LoadingFontSize,
                    color = IptvColors.TextMuted,
                )
            }
        }
    }
}

@Composable
private fun ChannelBrowserScreen(
    playlist: Playlist,
    selectedChannelId: Int?,
    selectedCategoryName: String?,
    favoriteKeys: Set<String>,
    onSelectCategory: (String) -> Unit,
    onChannelClick: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onEditUrl: () -> Unit,
) {
    val favoriteChannels = remember(playlist, favoriteKeys) {
        playlist.channels.filter { it.favoriteKey() in favoriteKeys }
    }
    val displayGroups = remember(playlist, favoriteKeys) {
        val favoriteGroup = ChannelGroup(FAVORITES_CATEGORY, favoriteChannels)
        listOf(favoriteGroup) + playlist.groups.map { group ->
            val (favorites, others) = group.channels.partition { it.favoriteKey() in favoriteKeys }
            group.copy(channels = favorites + others)
        }
    }
    val fallbackCategory = remember(playlist) {
        playlist.groups.firstOrNull { it.name == "Indonesia Channels" }?.name
            ?: playlist.groups.first().name
    }
    val activeCategory = selectedCategoryName
        ?.takeIf { name -> displayGroups.any { it.name == name } }
        ?: fallbackCategory
    val currentGroup = displayGroups.firstOrNull { it.name == activeCategory }
        ?: displayGroups.first()
    val channelIds = currentGroup.channels.map { it.id }
    val firstChannelFocusRequester = remember { FocusRequester() }
    val emptyFocusRequester = remember { FocusRequester() }

    LaunchedEffect(activeCategory, channelIds) {
        withFrameNanos { }
        if (currentGroup.channels.isNotEmpty()) {
            firstChannelFocusRequester.requestFocus()
        } else {
            emptyFocusRequester.requestFocus()
        }
    }

    ScaledTvCanvas(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .width(TvDimens.SidebarWidth)
                    .fillMaxHeight()
                    .background(IptvColors.Surface)
                    .padding(
                        horizontal = TvDimens.SidebarPaddingH,
                        vertical = TvDimens.SidebarPaddingV,
                    ),
            ) {
                Text(
                    text = "${playlist.groups.size} kategori · ${playlist.channelCount} channel",
                    fontSize = TvDimens.MetaFontSize,
                    color = IptvColors.TextMuted,
                    modifier = Modifier
                        .padding(horizontal = TvDimens.CategoryPaddingH)
                        .padding(bottom = TvDimens.MetaPaddingBottom),
                )
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(TvDimens.CategoryGap),
                ) {
                    items(
                        items = displayGroups,
                        key = { group -> group.name },
                    ) { group ->
                        CategoryButton(
                            name = group.name,
                            selected = group.name == activeCategory,
                            onClick = { onSelectCategory(group.name) },
                        )
                    }
                }
                Spacer(Modifier.height(TvDimens.CategoryGap))
                TvButton(
                    text = "Ubah URL",
                    onClick = onEditUrl,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(
                        horizontal = TvDimens.MainPaddingH,
                        vertical = TvDimens.MainPaddingV,
                    ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentGroup.name,
                            fontSize = TvDimens.HeaderTitleFontSize,
                            fontWeight = FontWeight.Bold,
                            color = IptvColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(TvDimens.HeaderSubtitleGap))
                        Text(
                            text = "${currentGroup.channels.size} channel",
                            fontSize = TvDimens.HeaderSubtitleFontSize,
                            color = IptvColors.TextMuted,
                        )
                    }
                    Spacer(Modifier.width(TvDimens.HeaderGap))
                    Text(
                        text = "OK: Putar · Tahan OK: Favorit · Kiri: Kategori · Back: Keluar",
                        fontSize = TvDimens.HintFontSize,
                        color = IptvColors.TextMuted,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(TvDimens.HeaderGap))
                if (currentGroup.channels.isEmpty()) {
                    val firstRealCategory = playlist.groups.first().name
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Belum ada channel favorit.\nTahan OK atau tahan sentuh pada channel untuk menambahkan.",
                                fontSize = TvDimens.HeaderSubtitleFontSize,
                                color = IptvColors.TextMuted,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(TvDimens.HeaderGap))
                            TvButton(
                                text = "Buka $firstRealCategory",
                                onClick = { onSelectCategory(firstRealCategory) },
                                modifier = Modifier.focusRequester(emptyFocusRequester),
                                primary = true,
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(TvDimens.GridGap),
                        verticalArrangement = Arrangement.spacedBy(TvDimens.GridGap),
                        contentPadding = PaddingValues(bottom = TvDimens.GridGap),
                    ) {
                        itemsIndexed(
                            items = currentGroup.channels,
                            key = { _, channel -> channel.id },
                        ) { index, channel ->
                            ChannelTile(
                                channel = channel,
                                isCurrent = channel.id == selectedChannelId,
                                isFavorite = channel.favoriteKey() in favoriteKeys,
                                onClick = { onChannelClick(channel) },
                                onLongClick = { onToggleFavorite(channel) },
                                modifier = if (index == 0) {
                                    Modifier.focusRequester(firstChannelFocusRequester)
                                } else {
                                    Modifier
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryButton(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val shape = RoundedCornerShape(TvDimens.CategoryRadius)

    val containerColor = when {
        selected -> IptvColors.NavActiveBg
        isFocused || isPressed -> IptvColors.SurfaceHigh
        else -> Color.Transparent
    }
    val contentColor = when {
        selected -> IptvColors.NavActiveText
        isFocused || isPressed -> IptvColors.TextPrimary
        else -> IptvColors.TextCategory
    }
    val borderColor = if (isFocused || isPressed) IptvColors.Accent else Color.Transparent

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(TvDimens.CategoryHeight)
            .background(containerColor, shape)
            .border(TvDimens.BorderWidth, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = TvDimens.CategoryPaddingH),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = name,
            fontSize = TvDimens.CategoryFontSize,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelTile(
    channel: Channel,
    isCurrent: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val highlighted = isFocused || isPressed
    val shape = RoundedCornerShape(TvDimens.TileRadius)
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.07f else 1f,
        label = "channelTileScale",
    )
    var okPressJob by remember { mutableStateOf<Job?>(null) }
    var okLongPressTriggered by remember { mutableStateOf(false) }

    val display = remember(channel.name) { parseChannelDisplay(channel.name) }
    val containerColor = if (highlighted) IptvColors.FocusBg else IptvColors.SurfaceHigh
    val contentColor = if (highlighted) IptvColors.FocusText else IptvColors.TextPrimary
    val subtitle = when {
        display.source != null && isCurrent -> "▶ ${display.source}"
        display.source != null -> display.source
        isCurrent -> "▶ Sedang diputar"
        else -> null
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(TvDimens.TileHeight)
            .onPreviewKeyEvent { event ->
                if (!isOkKey(event.key)) {
                    false
                } else {
                    when (event.type) {
                        KeyEventType.KeyDown -> {
                            if (event.nativeKeyEvent.repeatCount == 0) {
                                okLongPressTriggered = false
                                okPressJob?.cancel()
                                okPressJob = scope.launch {
                                    delay(OK_LONG_PRESS_MS)
                                    okLongPressTriggered = true
                                    onLongClick()
                                }
                            } else if (!okLongPressTriggered) {
                                okPressJob?.cancel()
                                okLongPressTriggered = true
                                onLongClick()
                            }
                            true
                        }

                        KeyEventType.KeyUp -> {
                            okPressJob?.cancel()
                            okPressJob = null
                            if (!okLongPressTriggered) {
                                onClick()
                            }
                            okLongPressTriggered = false
                            true
                        }

                        else -> false
                    }
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (isFocused) TvDimens.TileFocusElevation else 0.dp,
                shape = shape,
                clip = false,
            )
            .background(containerColor, shape)
            .then(
                if (isCurrent && !highlighted) {
                    Modifier.border(TvDimens.BorderWidth, IptvColors.Accent, shape)
                } else {
                    Modifier
                },
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = true,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(TvDimens.TilePadding),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(TvDimens.BadgeSize)
                        .background(IptvColors.Accent, RoundedCornerShape(TvDimens.BadgeRadius)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = channelInitials(display.title),
                        fontSize = TvDimens.BadgeFontSize,
                        fontWeight = FontWeight.Bold,
                        color = IptvColors.AccentOn,
                    )
                }
                if (isFavorite) {
                    Text(
                        text = "★",
                        fontSize = TvDimens.FavoriteStarFontSize,
                        color = if (highlighted) IptvColors.FocusText else IptvColors.Accent,
                    )
                }
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = display.title,
                    fontSize = TvDimens.TileNameFontSize,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(1.5.dp))
                    Text(
                        text = subtitle,
                        fontSize = TvDimens.TileSourceFontSize,
                        color = contentColor.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private data class ChannelDisplay(
    val title: String,
    val source: String?,
)

private val trailingSourceRegex = Regex("""^(.*?)\s*\(([^()]*)\)\s*$""")

private fun parseChannelDisplay(rawName: String): ChannelDisplay {
    val trimmed = rawName.trim()
    val match = trailingSourceRegex.matchEntire(trimmed)
    if (match != null) {
        val title = match.groupValues[1].trim()
        val source = match.groupValues[2].trim()
        if (title.isNotEmpty() && source.isNotEmpty()) {
            return ChannelDisplay(title = title, source = source)
        }
    }
    return ChannelDisplay(title = trimmed, source = null)
}

private fun channelInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (words.isEmpty()) return "TV"
    val fromWords = words.mapNotNull { word -> word.firstOrNull { it.isLetterOrDigit() } }.joinToString("")
    val raw = when {
        fromWords.length >= 2 -> fromWords.take(2)
        else -> words.first().filter { it.isLetterOrDigit() }.take(2)
    }
    return raw.uppercase(Locale.ROOT).ifEmpty { "TV" }
}

private fun isOkKey(key: Key): Boolean =
    key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

private const val OK_LONG_PRESS_MS = 550L
