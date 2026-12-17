package com.example.gallerypoc

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.gallerypoc.core.database.MediaIndexTransactions
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.core.designsystem.theme.GalleryVaultTheme
import com.example.gallerypoc.core.media.MediaAccess
import com.example.gallerypoc.core.model.SystemClock
import com.example.gallerypoc.feature.gallery.albums.AlbumsRoute
import com.example.gallerypoc.feature.gallery.albums.AlbumsViewModel
import com.example.gallerypoc.feature.gallery.library.GalleryTab
import com.example.gallerypoc.feature.gallery.library.LibraryRoute
import com.example.gallerypoc.feature.gallery.library.LibraryViewModel
import com.example.gallerypoc.feature.gallery.preferences.LibraryPreferenceState
import com.example.gallerypoc.feature.gallery.preferences.LibraryPreferences
import com.example.gallerypoc.feature.gallery.search.SearchRoute
import com.example.gallerypoc.feature.gallery.search.SearchViewModel
import com.example.gallerypoc.feature.gallery.settings.SettingsRoute
import com.example.gallerypoc.feature.gallery.timeline.MediaKey
import com.example.gallerypoc.feature.gallery.timeline.TimelineFilter
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayoutMode
import com.example.gallerypoc.feature.gallery.viewer.ExternalViewPolicy
import com.example.gallerypoc.feature.gallery.viewer.ExternalViewRequest
import com.example.gallerypoc.feature.gallery.viewer.ExternalViewerRoute
import com.example.gallerypoc.feature.gallery.viewer.ViewerLaunch
import com.example.gallerypoc.feature.gallery.viewer.ViewerRoute
import com.example.gallerypoc.feature.gallery.viewer.ViewerViewModel
import com.example.gallerypoc.feature.gallery.viewer.viewerSharedKey
import com.example.gallerypoc.permissions.MediaPermissionPolicy
import dagger.hilt.android.AndroidEntryPoint

private const val PERMISSION_PREFS: String = "permissions"
private const val KEY_MEDIA_ACCESS_REQUESTED: String = "media_access_requested"
private const val HARNESS_ACTIVITY_CLASS: String = "com.example.gallerypoc.debug.DebugHarnessActivity"

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private var externalRequest by mutableStateOf<ExternalViewRequest?>(null)
    private var fullyDrawnReported = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        externalRequest = parseExternalIntent(intent)
        val app = application as GalleryVaultApp
        setContent {
            val preferences = remember { LibraryPreferences(applicationContext) }
            val preferenceState by preferences.state.collectAsState(
                initial = LibraryPreferenceState(),
            )
            GalleryVaultTheme(reduceTransparency = preferenceState.reduceTransparency) {
                GalleryVaultRoot(
                    activity = this@MainActivity,
                    app = app,
                    preferences = preferences,
                    reduceTransparency = preferenceState.reduceTransparency,
                    externalRequest = externalRequest,
                    onCloseExternal = ::closeExternalViewer,
                    onLibraryFullyDrawn = {
                        if (!fullyDrawnReported) {
                            fullyDrawnReported = true
                            reportFullyDrawn()
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseExternalIntent(intent)?.let { request -> externalRequest = request }
    }

    override fun onResume() {
        super.onResume()
        (application as GalleryVaultApp).mediaIndexCoordinator.onResume()
    }

    private fun closeExternalViewer() {
        externalRequest = null
        finish()
    }

    private fun parseExternalIntent(intent: Intent?): ExternalViewRequest? {
        if (intent == null) return null
        val uri = intent.data
        val mimeType = intent.type ?: uri?.let { data ->
            runCatching { contentResolver.getType(data) }.getOrNull()
        }
        return ExternalViewPolicy.parse(intent.action, uri?.toString(), mimeType)
    }
}

private sealed interface GalleryDestination {
    data class Tab(val tab: GalleryTab) : GalleryDestination
    data class Viewer(val launch: ViewerLaunch) : GalleryDestination
    data object Settings : GalleryDestination
}

private val ViewerLaunchSaver: Saver<ViewerLaunch?, List<String>> = Saver(
    save = { launch -> launch?.toSaveableList() ?: emptyList() },
    restore = { values -> ViewerLaunch.fromSaveableList(values) },
)

@Composable
private fun GalleryVaultRoot(
    activity: MainActivity,
    app: GalleryVaultApp,
    preferences: LibraryPreferences,
    reduceTransparency: Boolean,
    externalRequest: ExternalViewRequest?,
    onCloseExternal: () -> Unit,
    onLibraryFullyDrawn: () -> Unit,
) {
    var viewerLaunch by rememberSaveable(stateSaver = ViewerLaunchSaver) {
        mutableStateOf<ViewerLaunch?>(null)
    }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var selectedTabName by rememberSaveable { mutableStateOf(GalleryTab.LIBRARY.name) }
    val selectedTab = GalleryTab.entries.firstOrNull { it.name == selectedTabName }
        ?: GalleryTab.LIBRARY

    val requiredPermissions = remember {
        MediaPermissionPolicy.requiredPermissions(Build.VERSION.SDK_INT)
    }
    val permissionPrefs = remember(app) {
        app.getSharedPreferences(PERMISSION_PREFS, Context.MODE_PRIVATE)
    }
    var hasRequested by remember {
        mutableStateOf(
            permissionPrefs.getBoolean(KEY_MEDIA_ACCESS_REQUESTED, false),
        )
    }
    var mediaAccess by remember { mutableStateOf(app.mediaAccessProvider.currentAccess()) }
    var shouldShowRationale by remember {
        mutableStateOf(requiredPermissions.any(activity::shouldShowRequestPermissionRationale))
    }

    fun refreshPermissionState() {
        mediaAccess = app.mediaAccessProvider.currentAccess()
        shouldShowRationale = requiredPermissions.any(activity::shouldShowRequestPermissionRationale)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        refreshPermissionState()
        app.mediaIndexCoordinator.onPermissionChanged()
    }
    val requestAccess: () -> Unit = {
        permissionPrefs.edit().putBoolean(KEY_MEDIA_ACCESS_REQUESTED, true).apply()
        hasRequested = true
        permissionLauncher.launch(requiredPermissions.toTypedArray())
    }
    val permissionPermanentlyDenied = MediaPermissionPolicy.isPermanentlyDenied(
        access = mediaAccess,
        hasRequested = hasRequested,
        shouldShowRationale = shouldShowRationale,
    )
    val openSystemSettings: () -> Unit = {
        runCatching {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", app.packageName, null),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(intent)
        }
    }
    val openDiagnostics: (() -> Unit)? = if (BuildConfig.DEBUG) {
        {
            runCatching {
                val intent = Intent()
                    .setClassName(app.packageName, HARNESS_ACTIVITY_CLASS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                app.startActivity(intent)
            }
        }
    } else {
        null
    }

    LifecycleResumeEffect(Unit) {
        refreshPermissionState()
        onPauseOrDispose {}
    }
    BackHandler(enabled = externalRequest == null && showSettings) { showSettings = false }
    BackHandler(
        enabled = externalRequest == null && !showSettings && viewerLaunch == null &&
            selectedTab != GalleryTab.LIBRARY,
    ) {
        selectedTabName = GalleryTab.LIBRARY.name
    }

    val mediaIndexTransactions = remember(app) {
        MediaIndexTransactions(app.database, SystemClock)
    }
    val libraryViewModel: LibraryViewModel = viewModel(
        factory = LibraryViewModel.factory(
            context = app,
            timelineDao = app.database.timelineDao(),
            galleryDao = app.database.galleryDao(),
            mediaIndexTransactions = mediaIndexTransactions,
            clock = SystemClock,
        ),
    )
    val viewerViewModel: ViewerViewModel = viewModel(
        factory = ViewerViewModel.factory(
            timelineDao = app.database.timelineDao(),
            mediaIndexTransactions = mediaIndexTransactions,
        ),
    )
    val albumsViewModel: AlbumsViewModel = viewModel(
        factory = AlbumsViewModel.factory(app, app.database.galleryDao()),
    )
    val searchViewModel: SearchViewModel = viewModel(
        factory = SearchViewModel.factory(app.database.galleryDao(), SystemClock),
    )

    if (externalRequest != null) {
        ExternalViewerRoute(request = externalRequest, onClose = onCloseExternal)
        return
    }

    val destination: GalleryDestination = viewerLaunch?.let(GalleryDestination::Viewer)
        ?: if (showSettings) GalleryDestination.Settings else GalleryDestination.Tab(selectedTab)
    val switchTab: (GalleryTab) -> Unit = { tab ->
        if (tab != selectedTab) selectedTabName = tab.name
    }
    val showInLibrary: (MediaKey) -> Unit = { key ->
        viewerLaunch = null
        showSettings = false
        selectedTabName = GalleryTab.LIBRARY.name
        libraryViewModel.showInLibrary(key)
    }
    val openAuxMedia: (LocalMediaEntity) -> Unit = { entity ->
        val state = libraryViewModel.uiState.value
        viewerLaunch = ViewerLaunch(
            key = MediaKey(entity.volumeName, entity.mediaStoreId),
            filter = TimelineFilter.ALL,
            hiddenBucketIds = state.hiddenBucketIds - entity.bucketId,
            layoutMode = TimelineLayoutMode.forColumns(state.columns),
            today = state.today,
        )
    }
    val showEntityInLibrary: (LocalMediaEntity) -> Unit = { entity ->
        showInLibrary(MediaKey(entity.volumeName, entity.mediaStoreId))
    }
    val motion = GalleryTheme.motion
    val heroBoundsTransform = remember(motion) {
        BoundsTransform { _, _ ->
            spring(
                dampingRatio = motion.hero.dampingRatio,
                stiffness = motion.hero.stiffness,
            )
        }
    }
    SharedTransitionLayout {
        val sharedScope = this
        AnimatedContent(
            targetState = destination,
            contentKey = { target ->
                when (target) {
                    is GalleryDestination.Viewer -> "viewer"
                    GalleryDestination.Settings -> "settings"
                    is GalleryDestination.Tab -> "tab:${target.tab.name}"
                }
            },
            label = "library-viewer",
        ) { target ->
            val visibilityScope = this
            val sharedTileModifier: @Composable (MediaKey) -> Modifier = { key ->
                with(sharedScope) {
                    Modifier.sharedElement(
                        sharedContentState = rememberSharedContentState(
                            key = key.viewerSharedKey(),
                        ),
                        animatedVisibilityScope = visibilityScope,
                        boundsTransform = heroBoundsTransform,
                    )
                }
            }
            when (target) {
                is GalleryDestination.Tab -> when (target.tab) {
                    GalleryTab.LIBRARY -> LibraryRoute(
                        viewModel = libraryViewModel,
                        mediaAccess = mediaAccess,
                        permissionPermanentlyDenied = permissionPermanentlyDenied,
                        onRequestMediaAccess = requestAccess,
                        onOpenSystemSettings = openSystemSettings,
                        onOpenMedia = { launch -> viewerLaunch = launch },
                        sharedTileModifier = sharedTileModifier,
                        onOpenAlbums = { switchTab(GalleryTab.ALBUMS) },
                        onOpenSearch = { switchTab(GalleryTab.SEARCH) },
                        onOpenSettings = { showSettings = true },
                        onFullyDrawn = onLibraryFullyDrawn,
                    )

                    GalleryTab.ALBUMS -> AlbumsRoute(
                        viewModel = albumsViewModel,
                        onSelectTab = switchTab,
                        onOpenMedia = openAuxMedia,
                        onShowInLibrary = showEntityInLibrary,
                    )

                    GalleryTab.SEARCH -> SearchRoute(
                        viewModel = searchViewModel,
                        onSelectTab = switchTab,
                        onOpenMedia = openAuxMedia,
                        onShowInLibrary = showEntityInLibrary,
                    )
                }

                GalleryDestination.Settings -> SettingsRoute(
                    albumsViewModel = albumsViewModel,
                    preferences = preferences,
                    reduceTransparency = reduceTransparency,
                    mediaAccess = mediaAccess,
                    versionName = BuildConfig.VERSION_NAME,
                    onOpenSystemSettings = openSystemSettings,
                    onOpenDiagnostics = openDiagnostics,
                    onBack = { showSettings = false },
                )

                is GalleryDestination.Viewer -> ViewerRoute(
                    viewModel = viewerViewModel,
                    launch = target.launch,
                    onClose = { viewerLaunch = null },
                    onShowInLibrary = showInLibrary,
                    sharedModifier = sharedTileModifier,
                )
            }
        }
    }
}
