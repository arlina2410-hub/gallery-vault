package com.example.gallerypoc

import android.Manifest
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.gallerypoc.core.backup.provider.AuthorizationStep
import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import com.example.gallerypoc.core.database.MediaIndexTransactions
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.core.designsystem.theme.GalleryVaultTheme
import com.example.gallerypoc.core.media.EnqueueOutcome
import com.example.gallerypoc.core.media.MediaAccess
import com.example.gallerypoc.core.media.PickedMediaEnqueuer
import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.RemoteIndexEntry
import com.example.gallerypoc.core.model.RemoteRef
import com.example.gallerypoc.core.model.SystemClock
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.feature.gallery.albums.AlbumsRoute
import com.example.gallerypoc.feature.gallery.albums.AlbumsViewModel
import com.example.gallerypoc.feature.gallery.library.GalleryTab
import com.example.gallerypoc.feature.gallery.library.LibraryRoute
import com.example.gallerypoc.feature.gallery.library.LibraryViewModel
import com.example.gallerypoc.feature.gallery.search.SearchRoute
import com.example.gallerypoc.feature.gallery.search.SearchViewModel
import com.example.gallerypoc.feature.gallery.timeline.MediaKey
import com.example.gallerypoc.feature.gallery.timeline.TimelineFilter
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayoutMode
import com.example.gallerypoc.feature.gallery.viewer.ViewerLaunch
import com.example.gallerypoc.feature.gallery.viewer.ViewerRoute
import com.example.gallerypoc.feature.gallery.viewer.ViewerViewModel
import com.example.gallerypoc.feature.gallery.viewer.viewerSharedKey
import com.example.gallerypoc.provider.telegram.TdClientHost
import com.example.gallerypoc.provider.telegram.TelegramAccount
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            GalleryVaultTheme {
                GalleryVaultRoot(app = application as GalleryVaultApp)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as GalleryVaultApp).mediaIndexCoordinator.onResume()
    }
}

private sealed interface GalleryDestination {
    data class Tab(val tab: GalleryTab) : GalleryDestination
    data class Viewer(val launch: ViewerLaunch) : GalleryDestination
}

private val ViewerLaunchSaver: Saver<ViewerLaunch?, List<String>> = Saver(
    save = { launch -> launch?.toSaveableList() ?: emptyList() },
    restore = { values -> ViewerLaunch.fromSaveableList(values) },
)

@Composable
private fun GalleryVaultRoot(app: GalleryVaultApp) {
    var showHarness by rememberSaveable { mutableStateOf(false) }
    var viewerLaunch by rememberSaveable(stateSaver = ViewerLaunchSaver) {
        mutableStateOf<ViewerLaunch?>(null)
    }
    var selectedTabName by rememberSaveable { mutableStateOf(GalleryTab.LIBRARY.name) }
    val selectedTab = GalleryTab.entries.firstOrNull { it.name == selectedTabName }
        ?: GalleryTab.LIBRARY
    var mediaAccess by remember { mutableStateOf(app.mediaAccessProvider.currentAccess()) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        mediaAccess = app.mediaAccessProvider.currentAccess()
        app.mediaIndexCoordinator.onPermissionChanged()
    }
    val requestAccess: () -> Unit = {
        permissionLauncher.launch(requiredMediaPermissions())
    }

    LaunchedEffect(Unit) {
        if (mediaAccess == MediaAccess.NONE) {
            permissionLauncher.launch(requiredMediaPermissions())
        }
    }
    LifecycleResumeEffect(Unit) {
        mediaAccess = app.mediaAccessProvider.currentAccess()
        onPauseOrDispose {}
    }
    BackHandler(enabled = showHarness) { showHarness = false }
    BackHandler(enabled = !showHarness && viewerLaunch == null &&
        selectedTab != GalleryTab.LIBRARY) {
        selectedTabName = GalleryTab.LIBRARY.name
    }

    if (showHarness) {
        HarnessScreen(app = app)
    } else {
        val context = LocalContext.current
        val galleryDao = app.database.galleryDao()
        val mediaIndexTransactions = remember(app) {
            MediaIndexTransactions(app.database, SystemClock)
        }
        val libraryViewModel: LibraryViewModel = viewModel(
            factory = LibraryViewModel.factory(
                context = context,
                timelineDao = app.database.timelineDao(),
                galleryDao = galleryDao,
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
            factory = AlbumsViewModel.factory(context, galleryDao),
        )
        val searchViewModel: SearchViewModel = viewModel(
            factory = SearchViewModel.factory(galleryDao, SystemClock),
        )
        val destination = viewerLaunch?.let(GalleryDestination::Viewer)
            ?: GalleryDestination.Tab(selectedTab)
        val switchTab: (GalleryTab) -> Unit = { tab ->
            if (tab != selectedTab) selectedTabName = tab.name
        }
        val showInLibrary: (MediaKey) -> Unit = { key ->
            viewerLaunch = null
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
                            onRequestMediaAccess = requestAccess,
                            onOpenMedia = { launch -> viewerLaunch = launch },
                            sharedTileModifier = sharedTileModifier,
                            onOpenAlbums = { switchTab(GalleryTab.ALBUMS) },
                            onOpenSearch = { switchTab(GalleryTab.SEARCH) },
                            onOpenDiagnostics = if (BuildConfig.DEBUG) {
                                { showHarness = true }
                            } else {
                                null
                            },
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
}

private fun requiredMediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )

    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
    )

    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

@Composable
private fun HarnessScreen(app: GalleryVaultApp) {
    val host = app.telegramHost
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = "Gallery POC", style = MaterialTheme.typography.headlineMedium)
            Text(text = "Build: ${BuildConfig.BUILD_TYPE}", style = MaterialTheme.typography.bodyMedium)
            Text(text = "Phase 0 harness", style = MaterialTheme.typography.titleMedium)

            TdlibVersionPanel(host)
            TestDcToggle(app)
            if (host.isConfigured) AuthPanel(host) else CredentialsMissingPanel()
            PickMediaPanel(app)
            QueuePanel(app)
            if (BuildConfig.DEBUG) FaultPanel(app)
            IndexRestorePanel(app)
        }
    }
}

@Composable
private fun TdlibVersionPanel(host: TdClientHost) {
    var version by remember { mutableStateOf("Loading TDLib…") }
    LaunchedEffect(host) {
        version = try {
            "TDLib ${host.tdlibVersion()}"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            "TDLib version unavailable"
        }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(text = version, modifier = Modifier.padding(16.dp))
    }
}

@Composable
private fun TestDcToggle(app: GalleryVaultApp) {
    if (!BuildConfig.DEBUG) return
    var enabled by remember { mutableStateOf(app.isTestDcEnabled()) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "Use Telegram test DC", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Debug only. Applies after restarting the app.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    app.setTestDcEnabled(it)
                },
            )
        }
    }
}
@Composable
private fun CredentialsMissingPanel() {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "Telegram credentials are missing", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Add TG_API_ID and TG_API_HASH to local.properties (never commit it), " +
                    "then rebuild the app. See docs/HUMAN_TASKS.md (H-1).",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun PickMediaPanel(app: GalleryVaultApp) {
    val context = LocalContext.current
    val targets by remember { app.database.backupTargetDao().observeActive() }
        .collectAsState(initial = emptyList())
    val target = targets.firstOrNull()
    val scope = rememberCoroutineScope()
    val enqueuer = remember(context) {
        PickedMediaEnqueuer(context.contentResolver, app.database, SystemClock)
    }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(10),
    ) { uris ->
        val activeTarget = target ?: return@rememberLauncherForActivityResult
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            try {
                val lines = mutableListOf<String>()
                for (uri in uris) {
                    lines += when (val outcome = enqueuer.enqueue(uri, activeTarget.targetId)) {
                        is EnqueueOutcome.Queued -> buildString {
                            append("QUEUED ")
                            append(outcome.sha256.take(12))
                            append("… ")
                            append(outcome.sizeBytes)
                            append(" B")
                            if (!outcome.newRecord) append(" (already queued)")
                        }

                        is EnqueueOutcome.Failed -> outcome.reason
                    }
                }
                status = lines.joinToString("\n")
            } finally {
                busy = false
            }
        }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "Pick photos and videos", style = MaterialTheme.typography.titleMedium)
            Text(
                text = if (target == null) {
                    "Sign in first: a backup target is created after Telegram authorization."
                } else {
                    "Selected files are hashed and queued for the active target."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                enabled = target != null && !busy,
                onClick = {
                    picker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                    )
                },
            ) {
                Text(if (busy) "Hashing…" else "Pick files")
            }
            if (status.isNotEmpty()) {
                Text(text = status, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun QueuePanel(app: GalleryVaultApp) {
    val engine = app.uploadEngine
    val records by remember { app.database.backupRecordDao().observeQueue() }
        .collectAsState(initial = emptyList())
    val mode by engine.mode.collectAsState()
    val progress by engine.progress.collectAsState()
    val scope = rememberCoroutineScope()
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "Backup queue (${records.size}) · engine ${mode.name}",
                style = MaterialTheme.typography.titleMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { engine.pause() }) { Text("Pause") }
                Button(onClick = { engine.resume() }) { Text("Resume") }
                Button(onClick = { scope.launch { engine.pauseNow() } }) { Text("Pause now") }
            }
            if (records.isEmpty()) {
                Text(text = "No records yet.", style = MaterialTheme.typography.bodyMedium)
            } else {
                records.take(20).forEach { record ->
                    Text(
                        text = "${record.state.name}  ${record.blobSha256.take(12)}…",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    record.clientTxId?.let { tx ->
                        progress[tx]?.let { bytes ->
                            Text(text = "  uploaded $bytes B", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    record.nextRetryAtMs?.let { at ->
                        Text(text = "  next_retry_at_ms=$at", style = MaterialTheme.typography.bodySmall)
                    }
                    if (record.state == BackupState.RATE_LIMITED ||
                        record.state == BackupState.FAILED_RETRYABLE ||
                        record.state == BackupState.NEEDS_ATTENTION
                    ) {
                        Button(onClick = { scope.launch { engine.retry(record.recordId) } }) {
                            Text("Retry")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FaultPanel(app: GalleryVaultApp) {
    val rules by app.faultInjector.activeRules.collectAsState()
    var spec by remember { mutableStateOf("AFTER_BEGIN_UPLOAD_BEFORE_SEND:EMIT_ERROR:FLOOD_WAIT_5") }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "Fault injection (debug)", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = spec,
                onValueChange = { spec = it },
                label = { Text("POINT:ACTION[:arg]") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { app.faultInjector.install(spec) }) { Text("Install") }
                Button(onClick = { app.faultInjector.clear() }) { Text("Clear") }
            }
            rules.entries.forEach { (point, action) ->
                Text(text = "$point = $action", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun AuthPanel(host: TdClientHost) {
    val auth by host.authState.collectAsState()
    val account by host.account.collectAsState()
    val error by host.authError.collectAsState()
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "Telegram sign-in", style = MaterialTheme.typography.titleMedium)
            error?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            when (val state = auth) {
                is ProviderAuthState.Ready -> AuthorizedPanel(host, account)
                is ProviderAuthState.NeedsAuthorization -> AuthStepPanel(host, state.step)
                ProviderAuthState.SignedOut -> Text(
                    "Signed out. Restart the app to sign in again.",
                    style = MaterialTheme.typography.bodyMedium,
                )

                is ProviderAuthState.Failed -> Text(
                    "Sign-in failed (${state.error.kind.name}" +
                        state.error.code?.let { " $it" }.orEmpty() + ").",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun AuthorizedPanel(host: TdClientHost, account: TelegramAccount?) {
    val scope = rememberCoroutineScope()
    val label = if (account == null) {
        "Signed in. Preparing the account…"
    } else {
        val tier = if (account.isPremium) "Premium" else "free account"
        "Signed in as user ${account.userId} ($tier)"
    }
    Text(text = label, style = MaterialTheme.typography.bodyMedium)
    Button(onClick = { scope.launch { host.logOut() } }) {
        Text("Log out")
    }
}

@Composable
private fun AuthStepPanel(host: TdClientHost, step: AuthorizationStep) {
    when (step) {
        AuthorizationStep.PHONE -> CredentialForm(
            label = "Phone number",
            hint = "Test DC format: 99966XYYYY",
            keyboardType = KeyboardType.Phone,
            onSubmit = { host.submitPhone(it.trim()) },
        )

        AuthorizationStep.CODE -> CredentialForm(
            label = "Login code",
            keyboardType = KeyboardType.Number,
            onSubmit = { host.submitCode(it.trim()) },
        )

        AuthorizationStep.PASSWORD -> CredentialForm(
            label = "2FA password",
            password = true,
            onSubmit = { host.submitPassword(it) },
        )

        AuthorizationStep.EMAIL -> CredentialForm(
            label = "Email address",
            keyboardType = KeyboardType.Email,
            onSubmit = { host.submitEmail(it.trim()) },
        )

        AuthorizationStep.EMAIL_CODE -> CredentialForm(
            label = "Email code",
            keyboardType = KeyboardType.Number,
            onSubmit = { host.submitEmailCode(it.trim()) },
        )

        AuthorizationStep.OTHER -> Text(
            "Waiting for TDLib…",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** Credentials stay in composition memory only and are cleared as soon as they are submitted. */
@Composable
private fun CredentialForm(
    label: String,
    onSubmit: suspend (String) -> Unit,
    hint: String? = null,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    var value by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    if (hint != null) {
        Text(text = hint, style = MaterialTheme.typography.bodySmall)
    }
    OutlinedTextField(
        value = value,
        onValueChange = { value = it },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        enabled = value.isNotBlank(),
        onClick = {
            val submitted = value
            value = ""
            scope.launch { onSubmit(submitted) }
        },
    ) {
        Text("Continue")
    }
}

@Composable
private fun IndexRestorePanel(app: GalleryVaultApp) {
    val scope = rememberCoroutineScope()
    val targets by remember { app.database.backupTargetDao().observeActive() }
        .collectAsState(initial = emptyList())
    val records by remember { app.database.backupRecordDao().observeQueue() }
        .collectAsState(initial = emptyList())
    val targetId = targets.firstOrNull()?.targetId
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirmWipe by remember { mutableStateOf(false) }
    var thumbnails by remember { mutableStateOf<List<androidx.compose.ui.graphics.ImageBitmap>>(emptyList()) }

    fun run(label: String, action: suspend () -> String) {
        scope.launch {
            busy = true
            status = label
            status = try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                "Failed: $label"
            } finally {
                busy = false
            }
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "Cloud index and restore", style = MaterialTheme.typography.titleMedium)
            Text(
                text = records.count { it.remoteMessageId != null }
                    .let { "$it records have a remote message" },
                style = MaterialTheme.typography.bodySmall,
            )
            Button(
                enabled = targetId != null && !busy,
                onClick = {
                    val id = targetId ?: return@Button
                    run("Rebuilding index…") { rebuildIndex(app, id) }
                },
            ) {
                Text("Rebuild index")
            }
            Button(
                enabled = !busy && records.any { it.remoteMessageId != null },
                onClick = { run("Auditing remote messages…") { auditExistence(app) } },
            ) {
                Text("Audit existence")
            }
            Button(
                enabled = !busy && records.any { it.remoteMessageId != null },
                onClick = { run("Downloading and verifying…") { restoreOne(app) } },
            ) {
                Text("Download + verify")
            }
            Button(
                enabled = !busy,
                onClick = {
                    run("Counting remote messages…") {
                        val counts = app.telegramHost.countRemoteMessagesBySha256()
                        if (counts.isEmpty()) {
                            "No #gv_v1 messages in the destination chat"
                        } else {
                            counts.entries.sortedByDescending { it.value }.joinToString("\n") {
                                "sha ${it.key.take(12)}… × ${it.value}"
                            }
                        }
                    }
                },
            ) {
                Text("Count remote messages by SHA-256")
            }
            Button(
                enabled = !busy && records.any { it.remoteMessageId != null },
                onClick = {
                    run("Loading thumbnails…") {
                        thumbnails = loadThumbnails(app)
                        "Loaded ${thumbnails.size} thumbnail(s); originals untouched"
                    }
                },
            ) {
                Text("Load cloud thumbnails")
            }
            if (thumbnails.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    thumbnails.forEach { thumbnail ->
                        Image(
                            bitmap = thumbnail,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(72.dp),
                        )
                    }
                }
            }
            if (status.isNotEmpty()) {
                Text(text = status, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "Wipe harness data", style = MaterialTheme.typography.titleMedium)
            Button(
                enabled = !busy,
                onClick = { run("Clearing Room…") { app.wipeRoomOnly(); "Room cleared" } },
            ) {
                Text("Wipe Room only")
            }
            Button(
                enabled = !busy,
                onClick = {
                    if (!confirmWipe) {
                        confirmWipe = true
                        status = "Tap again to wipe app data and sign out"
                        return@Button
                    }
                    confirmWipe = false
                    scope.launch { app.wipeEverything() }
                },
            ) {
                Text(if (confirmWipe) "Tap again to wipe everything" else "Wipe everything")
            }
        }
    }
}

private suspend fun rebuildIndex(app: GalleryVaultApp, targetId: String): String {
    val saved = app.backupTransactions.remoteIndexCursor(targetId)
    val resuming = saved != null && saved != "done"
    if (!resuming) app.backupTransactions.resetRemoteIndex(targetId)
    var cursor = saved.takeIf { resuming }
    var pages = 0
    var entries = 0
    var skipped = 0
    while (true) {
        val page = app.backupProvider.scanIndexPage(cursor)
        app.backupTransactions.applyRemoteIndexPage(
            targetId = targetId,
            entries = page.entries.map { entry ->
                RemoteIndexEntry(
                    blobSha256 = entry.caption.blobSha256,
                    sizeBytes = entry.caption.sizeBytes,
                    mimeType = entry.caption.mimeType,
                    remoteRef = entry.remoteRef,
                )
            },
            cursor = page.nextCursor,
        )
        pages += 1
        entries += page.entries.size
        skipped += page.skippedMalformed
        if (page.nextCursor == "done") break
        cursor = page.nextCursor
    }
    return "Index: $pages page(s), $entries item(s), $skipped skipped"
}

private suspend fun auditExistence(app: GalleryVaultApp): String {
    val refs = app.database.backupRecordDao().listAll().mapNotNull { record ->
        val messageId = record.remoteMessageId ?: return@mapNotNull null
        record to RemoteRef(messageId, record.remoteFileUniqueId, record.remoteThumbUniqueId)
    }
    val exists = app.backupProvider.exists(refs.map { it.second })
    var missing = 0
    for ((record, ref) in refs) {
        if (exists[ref] == false && app.backupTransactions.markRemoteMissing(record.recordId)) {
            missing += 1
        }
    }
    return "Audit: ${refs.size} checked, $missing marked REMOTE_MISSING"
}

private suspend fun restoreOne(app: GalleryVaultApp): String {
    val record = app.database.backupRecordDao().listAll()
        .firstOrNull { it.remoteMessageId != null && it.state == BackupState.BACKED_UP }
        ?: return "No BACKED_UP record with a remote message"
    val restoreId = app.restoreEngine.enqueue(record.recordId, "restored-${record.recordId}.bin")
        ?: return "Restore job could not be created"
    val state = app.restoreEngine.run(restoreId)
    return "Restore state: ${state.name}"
}

private suspend fun loadThumbnails(app: GalleryVaultApp): List<androidx.compose.ui.graphics.ImageBitmap> {
    return app.database.backupRecordDao().listAll()
        .mapNotNull { record ->
            val messageId = record.remoteMessageId ?: return@mapNotNull null
            record to RemoteRef(messageId, record.remoteFileUniqueId, record.remoteThumbUniqueId)
        }
        .take(12)
        .mapNotNull { (record, ref) ->
            val file = File(app.cacheDir, "thumb-${record.recordId}.jpg")
            runCatching {
                app.backupProvider.downloadThumbnail(ref, file)
                BitmapFactory.decodeFile(file.path)?.asImageBitmap()
            }.getOrNull()
        }
}
