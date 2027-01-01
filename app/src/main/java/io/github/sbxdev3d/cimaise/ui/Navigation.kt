package io.github.sbxdev3d.cimaise.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings.ACTION_DISPLAY_SETTINGS
import android.provider.Settings.ACTION_DREAM_SETTINGS
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.Library
import io.github.sbxdev3d.cimaise.data.Period
import io.github.sbxdev3d.cimaise.data.PlayedTrack
import io.github.sbxdev3d.cimaise.data.Track
import io.github.sbxdev3d.cimaise.data.placeToGoOn
import io.github.sbxdev3d.cimaise.playback.isInLibrary
import io.github.sbxdev3d.cimaise.playback.title
import io.github.sbxdev3d.cimaise.playback.toPlayedTrack
import kotlinx.coroutines.launch
import java.time.LocalDate

private enum class Tab(val route: String, @StringRes val label: Int, @DrawableRes val icon: Int) {
    Home("home", R.string.home, R.drawable.ic_home),
    Albums("albums", R.string.albums, R.drawable.ic_albums),
    Bands("bands", R.string.bands, R.drawable.ic_bands),
    Playlist("playlist", R.string.playlist, R.drawable.ic_playlist),
}

private val TabRoutes = Tab.entries.map { it.route }

private const val SCREEN_FADE_MS = 700
private const val PAGE_FADE_MS = 200

@Composable
fun CimaiseNavigation(
    viewModel: MusicViewModel,
    posture: Posture,
    /** Everything here is behind the exhibition. */
    isCovered: Boolean,
    onExhibition: () -> Unit,
) {
    val nav = rememberNavController()
    val library by viewModel.library.collectAsStateWithLifecycle()
    val playerState by viewModel.player.state.collectAsStateWithLifecycle()
    val coverSize by viewModel.settings.coverSize.collectAsStateWithLifecycle()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route

    // Tells Android, and the benchmark, when the app is ready to use and not only on screen.
    ReportDrawnWhen { library != null }

    val openAlbum = { id: Long -> nav.navigate("album/$id") }
    val openBand = { name: String -> nav.navigate("band/${Uri.encode(name)}") }
    val back: () -> Unit = { nav.popBackStack() }

    val scope = rememberCoroutineScope()
    val sheet = rememberPlayerSheetState()
    val (pages, table) = posture
    // An open foldable phone has the player on its right page, unless it stands on a table.
    val usesSheet = pages == null || table != null
    val playerShown = library != null && playerState.current != null && usesSheet && sheet.isOpen
    var lyricsOn by rememberSaveable { mutableStateOf(false) }

    // Until the navigation is ready again, the tab that was open.
    var savedTab by rememberSaveable { mutableStateOf(Tab.Home) }
    val currentTab = if (route == null) savedTab else nav.currentTab()
    SideEffect { savedTab = currentTab }
    val detailShown = route != null && route !in TabRoutes
    val tabStates = rememberSaveableStateHolder()

    val showPlayer: () -> Unit = {
        nav.popBackStack(nav.currentTab().route, inclusive = false)
        if (table != null) scope.launch { sheet.show() }
    }
    if (pages != null) {
        val playing = playerState.current != null
        LaunchedEffect(table != null, playing) {
            if (table != null && playing && !detailShown) sheet.show()
        }
        LaunchedEffect(detailShown) {
            // Closed again, the phone goes on showing the page rather than the player.
            if (detailShown) sheet.close()
        }
    }

    val resources = LocalResources.current
    var notice by remember { mutableStateOf<Notice?>(null) }
    LaunchedEffect(viewModel, resources) {
        viewModel.messages.collect { notice = Notice(resources.getString(it.text, *it.details)) }
    }
    /** What is to be added to a named playlist, while the choice of the playlist is open. */
    var saving by remember { mutableStateOf<List<PlayedTrack>?>(null) }
    val favourites by viewModel.favourites.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val delete by rememberUpdatedState(rememberDeletion(viewModel))
    val actions = remember(viewModel, resources, favourites, context) {
        fun announce(@StringRes text: Int, tracks: List<Track>) {
            val name = tracks.singleOrNull()?.title ?: tracks.first().album
            notice = Notice(resources.getString(text, name))
        }
        PlaylistActions(
            playNext = {
                viewModel.player.playNext(it)
                announce(R.string.plays_next, it)
            },
            add = {
                viewModel.player.add(it)
                announce(R.string.added_to_playlist, it)
            },
            save = { tracks -> saving = tracks.map(::PlayedTrack) },
            favourites = favourites,
            toggleFavourite = { viewModel.toggleFavourite(PlayedTrack(it)) },
            moreLike = viewModel::playMoreLike,
            share = { context.startActivity(viewModel.files.sharing(it)) },
            details = viewModel::showDetails,
            delete = { delete(it) },
        )
    }

    val browsing = remember(viewModel, nav, actions) {
        BrowseActions(
            play = viewModel::play,
            shuffle = viewModel::shuffle,
            openFolder = { nav.navigate("folder/${Uri.encode(it)}") },
            playlist = actions,
        )
    }

    // From a tab, whatever is open on the other page of a foldable phone gives way.
    val open = { screen: String -> nav.navigate(screen) { popUpTo(nav.currentTab().route) } }

    @Composable
    fun TabContent(tab: Tab, music: Library) {
        when (tab) {
            Tab.Home -> {
                val home by viewModel.home.collectAsStateWithLifecycle()
                val yearToReview by viewModel.yearToReview.collectAsStateWithLifecycle()
                if (music.albums.isEmpty()) {
                    Column {
                        ScreenHeader(stringResource(R.string.home)) {
                            ActionIcon(R.drawable.ic_settings, stringResource(R.string.settings)) {
                                open("settings")
                            }
                        }
                        Message(stringResource(R.string.library_empty))
                    }
                } else {
                    HomeScreen(
                        home,
                        { open("album/$it") },
                        { open("band/${Uri.encode(it)}") },
                        { open("search") },
                        onSettings = { open("settings") },
                        onShuffle = viewModel::shuffleEverything,
                        onBrowse = { open("browse") },
                        onListening = {
                            viewModel.period.value = Period.month(LocalDate.now())
                            open("listening")
                        },
                        yearToReview,
                        onReview = { open("review/$it") },
                        actions,
                    )
                }
            }
            Tab.Albums -> {
                val sort by viewModel.albumSort.collectAsStateWithLifecycle()
                AlbumsScreen(
                    music.albums,
                    sort,
                    onSort = { viewModel.albumSort.value = it },
                    coverSize,
                    onCoverSize = viewModel.settings::setCoverSize,
                    { open("album/$it") },
                    { open("search") },
                    actions,
                )
            }
            Tab.Bands -> { BandsScreen(music.bands, { open("band/${Uri.encode(it)}") }, { open("search") }) }
            Tab.Playlist -> {
                PlaylistScreen(playerState, viewModel.player, onSaved = { open("playlists") }) { removed ->
                    notice = Notice(resources.getString(R.string.removed, removed.item.title)) {
                        viewModel.player.undo(removed)
                    }
                }
            }
        }
    }

    // When a phone is opened or closed, screens move between the two layouts rather than start again.
    val tabContent by rememberUpdatedState<@Composable (Tab, Library) -> Unit> { tab, music -> TabContent(tab, music) }
    val tabScreens = remember(tabStates) {
        Tab.entries.associateWith { tab ->
            movableContentOf { music: Library -> tabStates.SaveableStateProvider(tab.route) { tabContent(tab, music) } }
        }
    }

    @Composable
    fun NavigatedContent(music: Library) {
        fun NavGraphBuilder.page(
            route: String,
            arguments: List<NamedNavArgument> = emptyList(),
            content: @Composable (NavBackStackEntry) -> Unit,
        ) = composable(route, arguments) { entry ->
            if (pages == null) {
                content(entry)
            } else {
                val closes = remember(entry) { nav.previousBackStackEntry?.destination?.route in TabRoutes }
                CompositionLocalProvider(LocalBackCloses provides closes) {
                    // Also keeps touches from the player underneath.
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content(entry) }
                }
            }
        }

        val transitions = if (pages == null) null else tween<Float>(PAGE_FADE_MS)
        NavHost(
            nav,
            startDestination = Tab.Home.route,
            modifier = Modifier.fillMaxSize(),
            enterTransition = { fadeIn(transitions ?: tween(SCREEN_FADE_MS)) },
            exitTransition = {
                // The player must not show through between two pages.
                if (transitions == null || targetState.destination.route in TabRoutes) {
                    fadeOut(transitions ?: tween(SCREEN_FADE_MS))
                } else {
                    ExitTransition.KeepUntilTransitionsFinished
                }
            },
            popEnterTransition = {
                if (transitions == null) fadeIn(tween(SCREEN_FADE_MS)) else EnterTransition.None
            },
            popExitTransition = { fadeOut(transitions ?: tween(SCREEN_FADE_MS)) },
        ) {
            Tab.entries.forEach { tab ->
                // On an open foldable phone, tabs have the left page: this one is left to the player.
                composable(tab.route) { if (pages == null) tabScreens.getValue(tab)(music) }
            }
            page("playlists") {
                val playlists by viewModel.playlists.collectAsStateWithLifecycle()
                val filled by viewModel.filledPlaylists.collectAsStateWithLifecycle()
                var naming by rememberSaveable { mutableStateOf(false) }
                // Any type: apps do not agree on the one of M3U files.
                val import = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument(),
                ) { file -> file?.let(viewModel::importPlaylist) }
                SavedPlaylistsScreen(
                    playlists,
                    filled,
                    onOpen = { nav.navigate("playlist/$it") },
                    onOpenFilled = { nav.navigate("filled/${it.name}") },
                    onSaveCurrent = { naming = true }.takeIf { playerState.queue.any { it.isInLibrary } },
                    onImport = { import.launch(arrayOf("*/*")) },
                    onBack = back,
                )
                if (naming) {
                    NameDialog(R.string.save_current, "", onDismiss = { naming = false }) { name ->
                        viewModel.createPlaylist(name, playerState.queue.filter { it.isInLibrary }.map { it.toPlayedTrack() })
                    }
                }
            }
            page("playlist/{id}", listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                val playlists by viewModel.playlists.collectAsStateWithLifecycle()
                val playlist = playlists?.firstOrNull { it.id == entry.arguments?.getLong("id") }
                val name = playlist?.let { nameOf(it) }.orEmpty()
                val export = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
                ) { file -> if (file != null && playlist != null) viewModel.exportPlaylist(file, name, playlist) }
                if (playlist == null) return@page
                SavedPlaylistScreen(
                    playlist,
                    playingId = playerState.current?.mediaId?.toLongOrNull(),
                    actions = SavedPlaylistActions(
                        play = viewModel.player::play,
                        shuffle = viewModel.player::shuffle,
                        rename = { viewModel.renamePlaylist(playlist.id, it) },
                        export = { export.launch("$name.m3u") },
                        delete = {
                            back()
                            viewModel.deletePlaylist(playlist)
                            notice = Notice(resources.getString(R.string.removed, playlist.name)) {
                                viewModel.putBack(playlist)
                            }
                        },
                        move = viewModel::moveInPlaylist,
                        remove = { removed ->
                            viewModel.removeFromPlaylist(removed)
                            notice = Notice(resources.getString(R.string.removed, removed.track.title)) {
                                viewModel.putBack(removed)
                            }
                        },
                    ),
                    onBack = back,
                )
            }
            page("filled/{kind}") { entry ->
                val filled by viewModel.filledPlaylists.collectAsStateWithLifecycle()
                filled.firstOrNull { it.kind.name == entry.arguments?.getString("kind") }?.let {
                    AutoPlaylistScreen(it, playerState.current?.mediaId?.toLongOrNull(), browsing, back)
                }
            }
            page("album/{id}", listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                val positions by viewModel.positions.collectAsStateWithLifecycle()
                music.album(entry.arguments?.getLong("id") ?: 0)?.let { album ->
                    AlbumScreen(
                        album,
                        playingId = playerState.current?.mediaId?.toLongOrNull(),
                        goOnFrom = remember(album, positions) { placeToGoOn(album.tracks, positions) },
                        onPlay = viewModel.player::play,
                        onShuffle = viewModel.player::shuffle,
                        actions = actions,
                        onBack = back,
                    )
                }
            }
            page("band/{name}") { entry ->
                val sort by viewModel.bandSort.collectAsStateWithLifecycle()
                music.band(entry.arguments?.getString("name").orEmpty())?.let {
                    BandScreen(
                        it,
                        sort,
                        onSort = { new -> viewModel.bandSort.value = new },
                        coverSize,
                        viewModel.settings::setCoverSize,
                        openAlbum,
                        actions,
                        back,
                    )
                }
            }
            page("listening") {
                val period by viewModel.period.collectAsStateWithLifecycle()
                val listening by viewModel.listening.collectAsStateWithLifecycle()
                val firstDay by viewModel.firstDay.collectAsStateWithLifecycle()
                ListeningScreen(
                    period,
                    // Not the numbers of another month under the name of this one.
                    listening?.takeIf { it.period == period },
                    firstDay,
                    onPeriod = { viewModel.period.value = it },
                    openAlbum,
                    openBand,
                    onReview = { nav.navigate("review/$it") },
                    playerState.current?.mediaId?.toLongOrNull(),
                    browsing,
                    back,
                )
            }
            page("review/{year}", listOf(navArgument("year") { type = NavType.IntType })) { entry ->
                val year = entry.arguments?.getInt("year") ?: return@page
                val flow = remember(year) { viewModel.review(Period.year(LocalDate.of(year, 1, 1))) }
                val review by flow.collectAsStateWithLifecycle(null)
                ReviewScreen(year, review, openAlbum, openBand, browsing, back)
            }
            page("browse") {
                val browse by viewModel.browse.collectAsStateWithLifecycle()
                BrowseScreen(
                    browse,
                    playingId = playerState.current?.mediaId?.toLongOrNull(),
                    onGenre = { nav.navigate("genre/${Uri.encode(it)}") },
                    onComposer = { nav.navigate("composer/${Uri.encode(it)}") },
                    onYear = { nav.navigate("year/$it") },
                    browsing,
                    back,
                )
            }
            page("genre/{name}") { entry ->
                val browse by viewModel.browse.collectAsStateWithLifecycle()
                browse?.genre(entry.arguments?.getString("name").orEmpty())?.let {
                    GroupScreen(it, coverSize, viewModel.settings::setCoverSize, openAlbum, browsing, back)
                }
            }
            page("composer/{name}") { entry ->
                val browse by viewModel.browse.collectAsStateWithLifecycle()
                browse?.composer(entry.arguments?.getString("name").orEmpty())?.let {
                    GroupScreen(it, coverSize, viewModel.settings::setCoverSize, openAlbum, browsing, back)
                }
            }
            page("year/{name}") { entry ->
                val browse by viewModel.browse.collectAsStateWithLifecycle()
                browse?.year(entry.arguments?.getString("name").orEmpty())?.let {
                    GroupScreen(it, coverSize, viewModel.settings::setCoverSize, openAlbum, browsing, back)
                }
            }
            page("folder/{path}") { entry ->
                val browse by viewModel.browse.collectAsStateWithLifecycle()
                val path = entry.arguments?.getString("path").orEmpty()
                remember(browse, path) { browse?.folder(path) }?.let {
                    FolderScreen(it, playerState.current?.mediaId?.toLongOrNull(), browsing, back)
                }
            }
            page("search") {
                val index by viewModel.searchIndex.collectAsStateWithLifecycle()
                SearchScreen(
                    index,
                    playingId = playerState.current?.mediaId?.toLongOrNull(),
                    onAlbum = openAlbum,
                    onBand = openBand,
                    // The rest of its album follows, as when it is chosen on the album page.
                    onTrack = { track ->
                        val tracks = music.album(track.albumId)?.tracks ?: listOf(track)
                        viewModel.player.play(tracks, tracks.indexOf(track).coerceAtLeast(0))
                    },
                    actions = actions,
                    onBack = back,
                )
            }
            page("folders") {
                val folders by viewModel.folders.collectAsStateWithLifecycle()
                val excluded by viewModel.settings.excludedFolders.collectAsStateWithLifecycle()
                FoldersScreen(folders, excluded, viewModel::setFolderIncluded, back)
            }
            page("equaliser") {
                val sound by viewModel.settings.sound.collectAsStateWithLifecycle()
                EqualiserScreen(
                    sound.equaliser,
                    onGains = { viewModel.settings.setSound(sound.copy(equaliser = it)) },
                    back,
                )
            }
            page("exhibition") {
                val settings by viewModel.settings.exhibition.collectAsStateWithLifecycle()
                ExhibitionSettingsScreen(
                    settings,
                    viewModel.settings::setExhibition,
                    onStart = onExhibition,
                    onScreenSaver = {
                        // Some makers leave the first out. The choice is then among the settings of the screen.
                        val found = listOf(ACTION_DREAM_SETTINGS, ACTION_DISPLAY_SETTINGS).any { screen ->
                            try {
                                context.startActivity(Intent(screen))
                                true
                            } catch (_: ActivityNotFoundException) {
                                false
                            }
                        }
                        if (!found) notice = Notice(resources.getString(R.string.open_failed))
                    },
                    back,
                )
            }
            page("settings") {
                val theme by viewModel.settings.theme.collectAsStateWithLifecycle()
                val sound by viewModel.settings.sound.collectAsStateWithLifecycle()
                val volume by viewModel.settings.volume.collectAsStateWithLifecycle()
                val measuring by viewModel.measuring.collectAsStateWithLifecycle()
                val keepMood by viewModel.settings.keepMood.collectAsStateWithLifecycle()
                val hearing by viewModel.hearing.collectAsStateWithLifecycle()
                val minSeconds by viewModel.settings.minSeconds.collectAsStateWithLifecycle()
                val folders by viewModel.folders.collectAsStateWithLifecycle()
                val excluded by viewModel.settings.excludedFolders.collectAsStateWithLifecycle()
                val saveBackup = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/json"),
                ) { file -> file?.let(viewModel::saveBackup) }
                // Any type: many file managers do not recognise JSON.
                val restoreBackup = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument(),
                ) { file -> file?.let(viewModel::restoreBackup) }
                val autoBackup by viewModel.autoBackup.collectAsStateWithLifecycle()
                val backupFolder = rememberLauncherForActivityResult(
                    ChooseFolder(),
                ) { folder -> folder?.let(viewModel::startAutoBackup) }
                SettingsScreen(
                    theme = theme,
                    onTheme = viewModel.settings::setTheme,
                    onExhibition = { nav.navigate("exhibition") },
                    minSeconds = minSeconds,
                    onMinSeconds = viewModel::setMinSeconds,
                    sound = sound,
                    onSound = viewModel::setSound,
                    measuring = measuring,
                    onMeasure = viewModel::toggleMeasuring,
                    keepMood = keepMood,
                    onKeepMood = viewModel.settings::setKeepMood,
                    hearing = hearing,
                    onHear = viewModel::toggleHearing,
                    volume = volume,
                    onVolume = viewModel.settings::setVolume,
                    phoneSteps = viewModel.volume.phoneSteps,
                    onEqualiser = { nav.navigate("equaliser") },
                    folders = folders.map { it.name }.filter { it !in excluded },
                    onFolders = { nav.navigate("folders") },
                    albumCount = music.albums.size,
                    onScan = viewModel::refresh,
                    onSaveBackup = { saveBackup.launch("cimaise-${LocalDate.now()}.json") },
                    autoBackup = autoBackup,
                    onBackupFolder = { backupFolder.launch(null) },
                    onStopAutoBackup = viewModel::stopAutoBackup,
                    onRestoreBackup = { restoreBackup.launch(arrayOf("*/*")) },
                    onBack = back,
                )
            }
        }
    }

    val navigatedContent by rememberUpdatedState<@Composable (Library) -> Unit> { NavigatedContent(it) }
    val screens = remember { movableContentOf { music: Library -> navigatedContent(music) } }

    val isFavourite = playerState.current?.mediaId?.toLongOrNull() in favourites
    val onFavourite = playerState.current?.takeIf { it.isInLibrary }
        ?.let { item -> { viewModel.toggleFavourite(item.toPlayedTrack()) } }

    // Behind the open player, the other screens must not be read out.
    val behind = if (playerShown || isCovered) Modifier.clearAndSetSemantics { } else Modifier
    if (pages == null) {
        Column(Modifier.fillMaxSize().then(behind)) {
            Box(
                Modifier
                    .weight(1f)
                    .statusBarsPadding(),
            ) {
                library?.let { screens(it) }
            }
            NoticeBar(notice, onDone = { notice = null })
            MiniPlayer(playerState, viewModel.player, sheet, onClick = { scope.launch { sheet.settle(open = true) } })
            TabBar(route, onTab = nav::openTab)
        }
    } else {
        Book(
            pages,
            behind,
            left = {
                Column {
                    Box(
                        Modifier
                            .weight(1f)
                            .statusBarsPadding(),
                    ) {
                        val music = library ?: return@Box
                        if (lyricsOn) {
                            LyricsPage(playerState, viewModel.player, viewModel.lyrics, onClose = { lyricsOn = false }) {
                                tabScreens.getValue(currentTab)(music)
                            }
                        } else {
                            tabScreens.getValue(currentTab)(music)
                        }
                    }
                    NoticeBar(notice, onDone = { notice = null })
                    TabBar(currentTab.route) { tab ->
                        // Behind the lyrics, the tab is still where it was left.
                        if (!lyricsOn || tab != currentTab) nav.openTab(tab)
                        lyricsOn = false
                    }
                }
            },
            right = {
                val music = library ?: return@Book
                Box(if (detailShown) Modifier.clearAndSetSemantics { } else Modifier) {
                    PlayerPage(
                        playerState,
                        viewModel.player,
                        isFavourite,
                        onFavourite,
                        viewModel.lyrics,
                        lyricsOn,
                        onLyrics = { lyricsOn = it },
                    )
                    if (playerState.connected && playerState.current == null) {
                        Message(
                            stringResource(R.string.playlist_empty),
                            Modifier
                                .statusBarsPadding()
                                .padding(top = 64.dp),
                        )
                    }
                }
                Column {
                    Box(
                        Modifier
                            .weight(1f)
                            .statusBarsPadding(),
                    ) {
                        screens(music)
                    }
                    if (detailShown) {
                        Surface(color = MaterialTheme.colorScheme.background) {
                            Column(Modifier.navigationBarsPadding()) {
                                MiniPlayer(playerState, viewModel.player, sheet, onClick = showPlayer)
                            }
                        }
                    }
                }
            },
        )
    }

    saving?.let { tracks ->
        val playlists by viewModel.playlists.collectAsStateWithLifecycle()
        SaveDialog(
            playlists?.filter { !it.isFavourites } ?: return@let,
            onAdd = { viewModel.addToPlaylist(it, tracks) },
            onCreate = { viewModel.createPlaylist(it, tracks) },
            onDismiss = { saving = null },
        )
    }

    val details by viewModel.details.collectAsStateWithLifecycle()
    details?.let { DetailsDialog(it, onDismiss = { viewModel.details.value = null }) }

    val showOpened by rememberUpdatedState {
        if (pages == null) {
            scope.launch { sheet.settle(open = true) }
        } else {
            showPlayer()
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.opened.collect { showOpened() }
    }

    // Comes after the other screens, so that it covers them and is the first to receive Back.
    if (library != null && usesSheet && !isCovered) {
        PlayerSheet(
            playerState,
            viewModel.player,
            sheet,
            isFavourite,
            onFavourite,
            viewModel.lyrics,
            lyricsOn,
            onLyrics = { lyricsOn = it },
            table,
            onPlaylist = {
                nav.openTab(Tab.Playlist)
                scope.launch { sheet.settle(open = false) }
            },
        )
    }
}

/** The two pages of an open foldable phone. Nothing crosses the fold. */
@Composable
private fun Book(pages: Halves, modifier: Modifier, left: @Composable () -> Unit, right: @Composable () -> Unit) {
    val density = LocalDensity.current
    val sides = WindowInsets.safeDrawing
    Row(modifier.fillMaxSize()) {
        Box(
            Modifier
                .width(with(density) { pages.first.toDp() })
                .fillMaxHeight()
                .consumeWindowInsets(sides.only(WindowInsetsSides.End)),
        ) {
            left()
        }
        if (pages.gap > 0) {
            Spacer(Modifier.width(with(density) { pages.gap.toDp() }))
        } else {
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .consumeWindowInsets(sides.only(WindowInsetsSides.Start)),
        ) {
            right()
        }
    }
}

/** Home is under every other tab. */
private fun NavController.currentTab() = Tab.entries.lastOrNull { it != Tab.Home && isOpen(it) } ?: Tab.Home

/** Goes back to where the tab was left or, from inside the same tab, to its first screen. */
private fun NavController.openTab(tab: Tab) {
    if (isOpen(tab)) {
        // Home is under every other tab, which then keeps its place.
        val leavesAnother = Tab.entries.any { it != tab && it != Tab.Home && isOpen(it) }
        popBackStack(tab.route, inclusive = false, saveState = leavesAnother)
        return
    }
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private fun NavController.isOpen(tab: Tab): Boolean = try {
    getBackStackEntry(tab.route)
    true
} catch (_: IllegalArgumentException) {
    false
}

@Composable
private fun TabBar(route: String?, onTab: (Tab) -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .heightIn(min = 68.dp)
            .height(IntrinsicSize.Min)
            .selectableGroup(),
    ) {
        Tab.entries.forEach { tab ->
            val selected = tab.route == route
            val color = with(MaterialTheme.colorScheme) { if (selected) onBackground else onSurfaceVariant }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .selectable(selected, role = Role.Tab) { onTab(tab) },
            ) {
                Icon(painterResource(tab.icon), contentDescription = null, tint = color)
                Text(
                    stringResource(tab.label),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = color,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Until Android 9, the phone's own storage is only listed when asked for. */
private class ChooseFolder : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?): Intent =
        super.createIntent(context, input).putExtra("android.content.extra.SHOW_ADVANCED", true)
}
