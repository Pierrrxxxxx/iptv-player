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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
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
import java.io.File
import coil.compose.AsyncImage
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AppScreen {
    Setup,
    Browser,
    Player,
    Playlists,
    Categories,
    Server,
}

@Composable
fun IptvApp(storage: PlaylistStorage) {
    val repository = remember { PlaylistRepository() }
    val scope = rememberCoroutineScope()
    val rootView = LocalView.current

    val initialPlaylists = remember { storage.getPlaylists() }
    val initialActive = remember { storage.getActivePlaylist() }
    var playlists by remember { mutableStateOf(initialPlaylists) }
    var activePlaylist by remember { mutableStateOf(initialActive) }
    var activePlaylistId by remember { mutableStateOf(initialActive?.id) }
    var savedUrl by remember { mutableStateOf(initialActive?.url) }
    var playlist by remember { mutableStateOf<Playlist?>(null) }
    var screen by remember {
        mutableStateOf(if (initialActive == null) AppScreen.Setup else AppScreen.Browser)
    }
    var selectedChannelId by remember { mutableStateOf<Int?>(null) }
    var selectedCategoryName by remember { mutableStateOf<String?>(null) }
    var favoriteKeys by remember {
        mutableStateOf(initialActive?.id?.let { storage.getFavoriteKeys(it) } ?: emptySet())
    }
    var hiddenCategories by remember {
        mutableStateOf(initialActive?.id?.let { storage.getHiddenCategories(it) } ?: emptySet())
    }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var loadRequestId by remember { mutableStateOf(0) }

    var editingPlaylistId by remember { mutableStateOf<String?>(null) }
    var formTitle by remember { mutableStateOf("Tambah Playlist") }
    var formName by remember { mutableStateOf(if (initialPlaylists.isEmpty()) "Playlist 1" else "") }
    var formUrl by remember { mutableStateOf("") }
    var formFocusField by remember { mutableStateOf(PlaylistFormField.Name) }
    var formError by remember { mutableStateOf<String?>(null) }
    var formReturnScreen by remember { mutableStateOf(AppScreen.Playlists) }

    val context = LocalContext.current
    val appVersion = remember(context) { currentAppVersion(context) }
    var focusResetKey by remember { mutableStateOf(0) }
    var updateState by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Hidden) }
    var updateCheckJob by remember { mutableStateOf<Job?>(null) }
    var updateDownloadJob by remember { mutableStateOf<Job?>(null) }

    fun loadPlaylist(source: PlaylistSource?) {
        if (source == null) {
            loadRequestId += 1
            playlist = null
            savedUrl = null
            isLoading = false
            errorMessage = null
            screen = AppScreen.Setup
            return
        }

        val url = source.url.trim()
        val validationError = validatePlaylistUrl(url)
        if (validationError != null) {
            loadRequestId += 1
            playlist = null
            savedUrl = url
            isLoading = false
            errorMessage = validationError
            screen = AppScreen.Browser
            return
        }

        val requestId = ++loadRequestId
        isLoading = true
        errorMessage = null
        savedUrl = url
        scope.launch {
            try {
                val loaded = repository.load(url)
                if (requestId != loadRequestId) return@launch
                playlist = loaded
                selectedChannelId = null
                selectedCategoryName = null
                favoriteKeys = storage.getFavoriteKeys(source.id)
                hiddenCategories = storage.getHiddenCategories(source.id)
                screen = AppScreen.Browser
            } catch (e: PlaylistException) {
                if (requestId == loadRequestId) {
                    errorMessage = e.message ?: "Gagal memuat playlist."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (requestId == loadRequestId) {
                    errorMessage = "Terjadi kesalahan saat memuat playlist."
                }
            } finally {
                if (requestId == loadRequestId) {
                    isLoading = false
                }
            }
        }
    }

    fun openAddPlaylist(returnTo: AppScreen) {
        editingPlaylistId = null
        formTitle = "Tambah Playlist"
        formName = "Playlist ${playlists.size + 1}"
        formUrl = ""
        formFocusField = PlaylistFormField.Name
        formError = null
        formReturnScreen = returnTo
        screen = AppScreen.Setup
    }

    fun openEditPlaylist(
        source: PlaylistSource,
        field: PlaylistFormField,
        returnTo: AppScreen,
    ) {
        editingPlaylistId = source.id
        formTitle = if (field == PlaylistFormField.Name) {
            "Ganti Nama Playlist"
        } else {
            "Edit URL Playlist"
        }
        formName = source.name
        formUrl = source.url
        formFocusField = field
        formError = null
        formReturnScreen = returnTo
        screen = AppScreen.Setup
    }

    fun savePlaylistForm() {
        val name = formName.trim()
        val url = formUrl.trim()
        if (name.isEmpty()) {
            formError = "Nama playlist tidak boleh kosong."
            return
        }
        validatePlaylistUrl(url)?.let {
            formError = it
            return
        }
        formError = null
        errorMessage = null

        val editingId = editingPlaylistId
        if (editingId == null) {
            val hadActiveBefore = activePlaylist != null
            val added = storage.addPlaylist(name, url)
            playlists = storage.getPlaylists()
            activePlaylist = storage.getActivePlaylist()
            activePlaylistId = activePlaylist?.id
            if (!hadActiveBefore) {
                favoriteKeys = storage.getFavoriteKeys(added.id)
                screen = AppScreen.Browser
                loadPlaylist(added)
            } else {
                screen = formReturnScreen
            }
        } else {
            val wasActive = activePlaylist?.id == editingId
            val oldUrl = activePlaylist?.url
            if (!storage.updatePlaylist(editingId, name, url)) {
                formError = "Gagal menyimpan playlist."
                return
            }
            playlists = storage.getPlaylists()
            activePlaylist = storage.getActivePlaylist()
            activePlaylistId = activePlaylist?.id
            if (wasActive) {
                val updatedActive = activePlaylist
                if (updatedActive != null && updatedActive.url != oldUrl) {
                    favoriteKeys = storage.getFavoriteKeys(updatedActive.id)
                    selectedChannelId = null
                    selectedCategoryName = null
                    playlist = null
                    screen = AppScreen.Browser
                    loadPlaylist(updatedActive)
                } else {
                    screen = formReturnScreen
                }
            } else {
                screen = formReturnScreen
            }
        }
    }

    fun activatePlaylist(source: PlaylistSource) {
        storage.setActivePlaylist(source.id)
        activePlaylist = source
        activePlaylistId = source.id
        favoriteKeys = storage.getFavoriteKeys(source.id)
        hiddenCategories = storage.getHiddenCategories(source.id)
        selectedChannelId = null
        selectedCategoryName = null
        playlist = null
        errorMessage = null
        screen = AppScreen.Browser
        loadPlaylist(source)
    }

    fun deletePlaylist(source: PlaylistSource) {
        val wasActive = activePlaylist?.id == source.id
        val newActive = storage.deletePlaylist(source.id)
        playlists = storage.getPlaylists()
        if (wasActive) {
            activePlaylist = newActive
            activePlaylistId = newActive?.id
            favoriteKeys = newActive?.id?.let { storage.getFavoriteKeys(it) } ?: emptySet()
            hiddenCategories = newActive?.id?.let { storage.getHiddenCategories(it) } ?: emptySet()
            selectedChannelId = null
            selectedCategoryName = null
            if (newActive != null) {
                playlist = null
                errorMessage = null
                screen = AppScreen.Browser
                loadPlaylist(newActive)
            } else {
                playlist = null
                savedUrl = null
                editingPlaylistId = null
                formTitle = "Tambah Playlist"
                formName = "Playlist 1"
                formUrl = ""
                formFocusField = PlaylistFormField.Name
                formError = null
                formReturnScreen = AppScreen.Playlists
                screen = AppScreen.Setup
            }
        } else {
            activePlaylist = storage.getActivePlaylist()
            activePlaylistId = activePlaylist?.id
        }
    }

    fun startUpdateCheck() {
        updateCheckJob?.cancel()
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        updateState = UpdateUiState.Checking
        updateCheckJob = scope.launch {
            try {
                val latest = AppUpdateChecker.fetchLatestRelease()
                    ?: throw AppUpdateException("Belum ada rilis dengan APK di GitHub.")
                updateState = if (isRemoteVersionNewer(appVersion, latest.version)) {
                    UpdateUiState.Available(latest)
                } else {
                    UpdateUiState.UpToDate(appVersion, latest.tagName)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateState = UpdateUiState.Error(e.message ?: "Gagal memeriksa update.")
            }
        }
    }

    fun dismissUpdate() {
        updateCheckJob?.cancel()
        updateCheckJob = null
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        updateState = UpdateUiState.Hidden
        focusResetKey += 1
    }

    fun startUpdateDownload(release: AppRelease) {
        if (updateDownloadJob?.isActive == true) return
        updateState = UpdateUiState.Downloading(release, null)
        updateDownloadJob = scope.launch {
            try {
                val file = AppUpdateChecker.downloadApk(context, release) { progress ->
                    val current = updateState
                    if (current is UpdateUiState.Downloading && current.release.version == release.version) {
                        updateState = UpdateUiState.Downloading(release, progress)
                    }
                }
                if (AppUpdateChecker.needsInstallPermission(context)) {
                    updateState = UpdateUiState.NeedsPermission(release, file)
                } else if (AppUpdateChecker.openInstaller(context, file)) {
                    updateState = UpdateUiState.Hidden
                    focusResetKey += 1
                } else {
                    updateState = UpdateUiState.Error("Tidak dapat membuka installer APK.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateState = UpdateUiState.Error(e.message ?: "Gagal mengunduh update.")
            }
        }
    }

    fun handleInstallAgain(release: AppRelease, file: File) {
        if (AppUpdateChecker.needsInstallPermission(context)) {
            AppUpdateChecker.openInstallPermissionSettings(context)
        } else if (AppUpdateChecker.openInstaller(context, file)) {
            updateState = UpdateUiState.Hidden
            focusResetKey += 1
        } else {
            updateState = UpdateUiState.Error("Tidak dapat membuka installer APK.")
        }
    }

    LaunchedEffect(Unit) {
        if (initialActive != null) {
            loadPlaylist(initialActive)
        }
    }

    LaunchedEffect(screen) {
        withFrameNanos { }
        rootView.context.findActivity()?.enableImmersiveMode()
    }

    val syncManager = remember { ServerSyncManager.get(context) }
    LaunchedEffect(Unit) {
        syncManager.playlistUpdates.collect {
            val updatedPlaylists = storage.getPlaylists()
            val updatedActive = storage.getActivePlaylist()
            playlists = updatedPlaylists
            activePlaylist = updatedActive
            activePlaylistId = updatedActive?.id
            if (updatedActive != null && updatedActive.url != savedUrl && screen != AppScreen.Server) {
                loadPlaylist(updatedActive)
            }
        }
    }

    BackHandler(enabled = screen == AppScreen.Setup && playlists.isNotEmpty()) {
        formError = null
        screen = formReturnScreen
    }

    BackHandler(enabled = screen == AppScreen.Playlists) {
        screen = if (activePlaylist != null) AppScreen.Browser else AppScreen.Setup
    }

    BackHandler(enabled = screen == AppScreen.Categories) {
        screen = AppScreen.Browser
    }

    BackHandler(enabled = screen == AppScreen.Server) {
        screen = if (activePlaylist != null) AppScreen.Browser else AppScreen.Setup
    }

    BackHandler(enabled = updateState !is UpdateUiState.Hidden) {
        dismissUpdate()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (screen) {
        AppScreen.Setup -> PlaylistFormScreen(
            title = formTitle,
            name = formName,
            url = formUrl,
            focusField = formFocusField,
            isLoading = isLoading,
            errorMessage = formError,
            canCancel = playlists.isNotEmpty(),
            submitLabel = if (editingPlaylistId == null) "Tambah & Simpan" else "Simpan",
            focusResetKey = focusResetKey,
            onCheckUpdate = { startUpdateCheck() },
            onOpenServer = { screen = AppScreen.Server },
            onNameChange = {
                formName = it
                if (formError != null) formError = null
            },
            onUrlChange = {
                formUrl = it
                if (formError != null) formError = null
            },
            onSubmit = { savePlaylistForm() },
            onCancel = {
                formError = null
                screen = formReturnScreen
            },
        )

        AppScreen.Playlists -> PlaylistManagerScreen(
            playlists = playlists,
            activePlaylistId = activePlaylistId,
            onActivate = { activatePlaylist(it) },
            onAdd = { openAddPlaylist(AppScreen.Playlists) },
            onRename = { openEditPlaylist(it, PlaylistFormField.Name, AppScreen.Playlists) },
            onEditUrl = { openEditPlaylist(it, PlaylistFormField.Url, AppScreen.Playlists) },
            onDelete = { deletePlaylist(it) },
            onOpenServer = { screen = AppScreen.Server },
            onBack = {
                screen = if (activePlaylist != null) AppScreen.Browser else AppScreen.Setup
            },
        )

        AppScreen.Server -> ServerScreen(
            storage = storage,
            onBack = { screen = if (activePlaylist != null) AppScreen.Browser else AppScreen.Setup },
        )

        AppScreen.Categories -> {
            val currentPlaylist = playlist
            if (currentPlaylist == null) {
                LaunchedEffect(Unit) {
                    screen = AppScreen.Browser
                }
            } else {
                CategoryManagerScreen(
                    playlistName = activePlaylist?.name ?: "Playlist",
                    groups = currentPlaylist.groups,
                    hiddenCategories = hiddenCategories,
                    onToggle = { category ->
                        val playlistId = activePlaylist?.id
                        if (playlistId != null) {
                            val updated = if (category in hiddenCategories) {
                                hiddenCategories - category
                            } else {
                                hiddenCategories + category
                            }
                            hiddenCategories = updated
                            storage.saveHiddenCategories(playlistId, updated)
                            Log.d(
                                "IptvApp",
                                "Kategori ${if (category in updated) "disembunyikan" else "ditampilkan"}: $category",
                            )
                        }
                    },
                    onBack = { screen = AppScreen.Browser },
                )
            }
        }

        AppScreen.Browser -> {
            val currentPlaylist = playlist
            if (currentPlaylist == null) {
                BrowserStatusScreen(
                    isLoading = isLoading,
                    errorMessage = errorMessage,
                    onRetry = { loadPlaylist(activePlaylist) },
                    onManagePlaylists = { screen = AppScreen.Playlists },
                )
            } else {
                ChannelBrowserScreen(
                    playlist = currentPlaylist,
                    selectedChannelId = selectedChannelId,
                    selectedCategoryName = selectedCategoryName,
                    favoriteKeys = favoriteKeys,
                    hiddenCategories = hiddenCategories,
                    focusResetKey = focusResetKey,
                    onCheckUpdate = { startUpdateCheck() },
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
                        val playlistId = activePlaylist?.id
                        if (playlistId != null) {
                            val key = channel.favoriteKey()
                            val wasFavorite = key in favoriteKeys
                            val updated = if (wasFavorite) favoriteKeys - key else favoriteKeys + key
                            favoriteKeys = updated
                            storage.saveFavoriteKeys(playlistId, updated)
                            Log.d(
                                "IptvApp",
                                "Favorit ${if (wasFavorite) "dihapus" else "ditambah"}: " +
                                    "id=${channel.id}, nama=${channel.name}",
                            )
                        }
                    },
                    onManagePlaylists = { screen = AppScreen.Playlists },
                    onManageCategories = { screen = AppScreen.Categories },
                    onOpenServer = { screen = AppScreen.Server },
                    onEditUrl = {
                        activePlaylist?.let {
                            openEditPlaylist(it, PlaylistFormField.Url, AppScreen.Browser)
                        }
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

        UpdateDialogOverlay(
            state = updateState,
            currentVersion = appVersion,
            onDismiss = { dismissUpdate() },
            onRetryCheck = { startUpdateCheck() },
            onDownload = { release -> startUpdateDownload(release) },
            onOpenPermissionSettings = { AppUpdateChecker.openInstallPermissionSettings(context) },
            onInstallAgain = { release, file -> handleInstallAgain(release, file) },
        )
    }
}

@Composable
private fun BrowserStatusScreen(
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onManagePlaylists: () -> Unit,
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
                            text = "Kelola Playlist",
                            onClick = onManagePlaylists,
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
    hiddenCategories: Set<String>,
    focusResetKey: Int,
    onCheckUpdate: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onChannelClick: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onManagePlaylists: () -> Unit,
    onManageCategories: () -> Unit,
    onOpenServer: () -> Unit,
    onEditUrl: () -> Unit,
) {
    val favoriteChannels = remember(playlist, favoriteKeys) {
        playlist.channels.filter { it.favoriteKey() in favoriteKeys }
    }
    val visibleGroups = remember(playlist, hiddenCategories) {
        playlist.groups.filter { group -> group.name !in hiddenCategories }
    }
    val displayGroups = remember(playlist, favoriteKeys, hiddenCategories) {
        val favoriteGroup = ChannelGroup(FAVORITES_CATEGORY, favoriteChannels)
        listOf(favoriteGroup) + visibleGroups.map { group ->
            val (favorites, others) = group.channels.partition { it.favoriteKey() in favoriteKeys }
            group.copy(channels = favorites + others)
        }
    }
    val fallbackCategory = remember(visibleGroups) {
        visibleGroups.firstOrNull { it.name == "Indonesia Channels" }?.name
            ?: visibleGroups.firstOrNull()?.name
            ?: FAVORITES_CATEGORY
    }
    val activeCategory = selectedCategoryName
        ?.takeIf { name -> displayGroups.any { it.name == name } }
        ?: fallbackCategory
    val currentGroup = displayGroups.firstOrNull { it.name == activeCategory }
        ?: displayGroups.first()
    val channelIds = currentGroup.channels.map { it.id }
    val firstChannelFocusRequester = remember { FocusRequester() }
    val emptyFocusRequester = remember { FocusRequester() }
    val settingsButtonFocusRequester = remember { FocusRequester() }
    val settingsFirstItemFocusRequester = remember { FocusRequester() }
    var settingsOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun closeSettings(restoreFocus: Boolean) {
        settingsOpen = false
        if (restoreFocus) {
            scope.launch {
                withFrameNanos { }
                settingsButtonFocusRequester.requestFocus()
            }
        }
    }

    BackHandler(enabled = settingsOpen) {
        closeSettings(restoreFocus = true)
    }

    LaunchedEffect(settingsOpen) {
        if (settingsOpen) {
            withFrameNanos { }
            settingsFirstItemFocusRequester.requestFocus()
        }
    }

    LaunchedEffect(activeCategory, channelIds, focusResetKey) {
        withFrameNanos { }
        if (currentGroup.channels.isNotEmpty()) {
            firstChannelFocusRequester.requestFocus()
        } else {
            emptyFocusRequester.requestFocus()
        }
    }

    ScaledTvCanvas(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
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
                    text = "Pengaturan",
                    onClick = { settingsOpen = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(settingsButtonFocusRequester),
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
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (visibleGroups.isEmpty()) {
                                    "Semua kategori sedang disembunyikan."
                                } else {
                                    "Belum ada channel favorit.\nTahan OK atau tahan sentuh pada channel untuk menambahkan."
                                },
                                fontSize = TvDimens.HeaderSubtitleFontSize,
                                color = IptvColors.TextMuted,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(TvDimens.HeaderGap))
                            if (visibleGroups.isEmpty()) {
                                TvButton(
                                    text = "Kelola Kategori",
                                    onClick = onManageCategories,
                                    modifier = Modifier.focusRequester(emptyFocusRequester),
                                    primary = true,
                                )
                            } else {
                                val firstVisibleCategory = visibleGroups.first().name
                                TvButton(
                                    text = "Buka $firstVisibleCategory",
                                    onClick = { onSelectCategory(firstVisibleCategory) },
                                    modifier = Modifier.focusRequester(emptyFocusRequester),
                                    primary = true,
                                )
                            }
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
        if (settingsOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xB3000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { closeSettings(restoreFocus = true) },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .width(300.dp)
                        .clip(RoundedCornerShape(TvDimens.CardRadius))
                        .background(IptvColors.Surface)
                        .border(
                            TvDimens.BorderWidth,
                            IptvColors.Outline,
                            RoundedCornerShape(TvDimens.CardRadius),
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .padding(TvDimens.CardPadding),
                    verticalArrangement = Arrangement.spacedBy(TvDimens.CategoryGap),
                ) {
                    Text(
                        text = "Pengaturan",
                        fontSize = TvDimens.LabelFontSize,
                        fontWeight = FontWeight.Bold,
                        color = IptvColors.TextPrimary,
                        modifier = Modifier.padding(
                            horizontal = TvDimens.CategoryPaddingH,
                            vertical = 4.dp,
                        ),
                    )
                    SettingsMenuItem(
                        text = "Kelola Playlist",
                        onClick = {
                            closeSettings(restoreFocus = false)
                            onManagePlaylists()
                        },
                        modifier = Modifier.focusRequester(settingsFirstItemFocusRequester),
                    )
                    SettingsMenuItem(
                        text = "Kelola Kategori",
                        onClick = {
                            closeSettings(restoreFocus = false)
                            onManageCategories()
                        },
                    )
                    SettingsMenuItem(
                        text = "Ubah URL",
                        onClick = {
                            closeSettings(restoreFocus = false)
                            onEditUrl()
                        },
                    )
                    SettingsMenuItem(
                        text = "Server & Pairing",
                        onClick = {
                            closeSettings(restoreFocus = false)
                            onOpenServer()
                        },
                    )
                    SettingsMenuItem(
                        text = "Cek update",
                        onClick = {
                            closeSettings(restoreFocus = false)
                            onCheckUpdate()
                        },
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun SettingsMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvButton(
        text = text,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    )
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
    var logoFailed by remember(channel.logoUrl) { mutableStateOf(false) }
    val logoUrl = channel.logoUrl?.takeIf { !logoFailed && it.isNotBlank() }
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
                    if (logoUrl != null) {
                        AsyncImage(
                            model = logoUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            onError = { logoFailed = true },
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(TvDimens.BadgeRadius)),
                        )
                    }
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
