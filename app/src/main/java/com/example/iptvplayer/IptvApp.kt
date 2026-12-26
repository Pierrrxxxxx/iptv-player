package com.example.iptvplayer

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.ui.platform.LocalFocusManager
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
                    onSelectCategory = { selectedCategoryName = it },
                    onChannelClick = { channel ->
                        Log.d(
                            "IptvApp",
                            "Channel diklik: id=${channel.id}, nama=${channel.name} -> buka Player",
                        )
                        selectedChannelId = channel.id
                        screen = AppScreen.Player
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

    LaunchedEffect(Unit) {
        urlFocusRequester.requestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(IptvColors.Background)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 40.dp, vertical = 36.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth(),
        ) {
            Text(
                text = "IPTV Player",
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                color = IptvColors.TextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Masukkan URL playlist M3U. Playlist akan disimpan di perangkat ini.",
                fontSize = 16.sp,
                color = IptvColors.TextMuted,
            )
            Spacer(Modifier.height(28.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(IptvColors.Surface, RoundedCornerShape(20.dp))
                    .padding(24.dp),
            ) {
                Text(
                    text = "URL Playlist M3U",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = IptvColors.TextPrimary,
                )
                Spacer(Modifier.height(10.dp))
                PlaylistUrlField(
                    value = url,
                    onValueChange = onUrlChange,
                    onSubmit = onSubmit,
                    isError = errorMessage != null,
                    modifier = Modifier.focusRequester(urlFocusRequester),
                )
                if (errorMessage != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = errorMessage,
                        fontSize = 14.sp,
                        color = IptvColors.Error,
                    )
                }
                Spacer(Modifier.height(24.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvButton(
                        text = if (isLoading) "Memuat playlist..." else "Simpan & Muat",
                        onClick = { if (!isLoading) onSubmit() },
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
            Spacer(Modifier.height(20.dp))
            Text(
                text = "Tekan OK pada kolom URL untuk mengetik. Gunakan tombol atas/bawah untuk berpindah fokus.",
                fontSize = 14.sp,
                color = IptvColors.TextMuted,
            )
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
    val fieldShape = RoundedCornerShape(16.dp)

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
            fontSize = 18.sp,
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
                        width = 2.dp,
                        color = when {
                            isError -> IptvColors.Error
                            isFocused -> IptvColors.Accent
                            else -> IptvColors.Outline
                        },
                        shape = fieldShape,
                    )
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = "https://contoh.com/playlist.m3u",
                        fontSize = 18.sp,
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(IptvColors.Background)
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (errorMessage != null) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .background(IptvColors.Surface, RoundedCornerShape(20.dp))
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Playlist gagal dimuat",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = IptvColors.TextPrimary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = errorMessage,
                    fontSize = 16.sp,
                    color = IptvColors.ErrorSoft,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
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
                fontSize = 20.sp,
                color = IptvColors.TextMuted,
            )
        }
    }
}

@Composable
private fun ChannelBrowserScreen(
    playlist: Playlist,
    selectedChannelId: Int?,
    selectedCategoryName: String?,
    onSelectCategory: (String) -> Unit,
    onChannelClick: (Channel) -> Unit,
    onEditUrl: () -> Unit,
) {
    val fallbackCategory = remember(playlist) {
        playlist.groups.firstOrNull { it.name == "Indonesia Channels" }?.name
            ?: playlist.groups.first().name
    }
    val activeCategory = selectedCategoryName
        ?.takeIf { name -> playlist.groups.any { it.name == name } }
        ?: fallbackCategory
    val currentGroup = playlist.groups.firstOrNull { it.name == activeCategory }
        ?: playlist.groups.first()
    val firstChannelFocusRequester = remember { FocusRequester() }

    LaunchedEffect(activeCategory) {
        withFrameNanos { }
        firstChannelFocusRequester.requestFocus()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(IptvColors.Background),
    ) {
        val compact = maxWidth < 900.dp
        val sidebarWidth = if (compact) 216.dp else 280.dp
        val horizontalPadding = if (compact) 24.dp else 40.dp
        val verticalPadding = if (compact) 24.dp else 36.dp

        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .width(sidebarWidth)
                    .fillMaxHeight()
                    .background(IptvColors.Surface)
                    .padding(
                        horizontal = if (compact) 14.dp else 20.dp,
                        vertical = verticalPadding,
                    ),
            ) {
                Text(
                    text = "${playlist.groups.size} kategori · ${playlist.channelCount} channel",
                    fontSize = 14.sp,
                    color = IptvColors.TextMuted,
                    modifier = Modifier
                        .padding(horizontal = 18.dp)
                        .padding(bottom = 14.dp),
                )
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(
                        items = playlist.groups,
                        key = { group -> group.name },
                    ) { group ->
                        CategoryButton(
                            name = group.name,
                            selected = group.name == activeCategory,
                            onClick = { onSelectCategory(group.name) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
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
                    .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentGroup.name,
                            fontSize = if (compact) 30.sp else 36.sp,
                            fontWeight = FontWeight.Bold,
                            color = IptvColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${currentGroup.channels.size} channel",
                            fontSize = 16.sp,
                            color = IptvColors.TextMuted,
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    Text(
                        text = if (compact) {
                            "OK: Putar · Back: Keluar"
                        } else {
                            "OK: Putar · Kiri: Kategori · Back: Keluar"
                        },
                        fontSize = 14.sp,
                        color = IptvColors.TextMuted,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(28.dp))
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val columns = when {
                        maxWidth >= 560.dp -> 4
                        maxWidth >= 400.dp -> 3
                        else -> 2
                    }
                    val gap = if (compact) 16.dp else 22.dp
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                        verticalArrangement = Arrangement.spacedBy(gap),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        itemsIndexed(
                            items = currentGroup.channels,
                            key = { _, channel -> channel.id },
                        ) { index, channel ->
                            ChannelTile(
                                channel = channel,
                                isCurrent = channel.id == selectedChannelId,
                                onClick = { onChannelClick(channel) },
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
    val shape = RoundedCornerShape(24.dp)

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
            .height(48.dp)
            .background(containerColor, shape)
            .border(2.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = name,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ChannelTile(
    channel: Channel,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val highlighted = isFocused || isPressed
    val shape = RoundedCornerShape(20.dp)
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.07f else 1f,
        label = "channelTileScale",
    )

    val containerColor = if (highlighted) IptvColors.FocusBg else IptvColors.SurfaceHigh
    val contentColor = if (highlighted) IptvColors.FocusText else IptvColors.TextPrimary
    val sourceLabel = channelSourceLabel(channel.url)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(154.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (isFocused) 18.dp else 0.dp,
                shape = shape,
                clip = false,
            )
            .background(containerColor, shape)
            .then(
                if (isCurrent && !highlighted) {
                    Modifier.border(2.dp, IptvColors.Accent, shape)
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(18.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(IptvColors.Accent, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = channelInitials(channel.name),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = IptvColors.AccentOn,
                )
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = channel.name,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (isCurrent) "▶ $sourceLabel" else sourceLabel,
                    fontSize = 14.sp,
                    color = contentColor.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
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

private fun channelSourceLabel(url: String): String {
    val host = extractHost(url).removePrefix("www.")
    return host.takeIf { it != "-" && it.isNotEmpty() } ?: "Stream"
}
