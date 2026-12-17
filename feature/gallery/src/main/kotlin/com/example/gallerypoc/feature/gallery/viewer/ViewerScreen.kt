package com.example.gallerypoc.feature.gallery.viewer

import android.Manifest
import android.app.Activity
import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.request.ImageRequest
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.core.designsystem.theme.GalleryVaultTheme
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.feature.gallery.R
import com.example.gallerypoc.feature.gallery.timeline.MediaKey
import com.example.gallerypoc.feature.gallery.timeline.TimelineFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.saket.telephoto.ExperimentalTelephotoApi
import me.saket.telephoto.flick.FlickToDismiss
import me.saket.telephoto.flick.FlickToDismissState
import me.saket.telephoto.flick.rememberFlickToDismissState
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import java.time.Instant
import java.time.ZoneId

private enum class DeleteRequestKind {
    SYSTEM_DELETE,
    CONSENT_RETRY,
}

private data class PendingDeleteRequest(
    val kind: DeleteRequestKind,
    val uri: Uri,
)

@Composable
internal fun DarkSystemBars() {
    val view = LocalView.current
    DisposableEffect(view) {
        val controller = view.context.findActivity()?.window?.let { window ->
            WindowCompat.getInsetsController(window, view)
        }
        val previousStatusIcons = controller?.isAppearanceLightStatusBars
        val previousNavigationIcons = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            if (controller != null && previousStatusIcons != null) {
                controller.isAppearanceLightStatusBars = previousStatusIcons
            }
            if (controller != null && previousNavigationIcons != null) {
                controller.isAppearanceLightNavigationBars = previousNavigationIcons
            }
        }
    }
}

@Composable
fun ViewerRoute(
    viewModel: ViewerViewModel,
    launch: ViewerLaunch,
    onClose: () -> Unit,
    onShowInLibrary: ((MediaKey) -> Unit)? = null,
    sharedModifier: @Composable (MediaKey) -> Modifier = { Modifier },
    modifier: Modifier = Modifier,
) {
    val reduceTransparency = GalleryTheme.reduceTransparency
    DarkSystemBars()
    GalleryVaultTheme(darkTheme = true, reduceTransparency = reduceTransparency) {
        ViewerScreen(
            viewModel = viewModel,
            launch = launch,
            onClose = onClose,
            onShowInLibrary = onShowInLibrary,
            sharedModifier = sharedModifier,
            modifier = modifier,
        )
    }
}

@Composable
private fun ViewerScreen(
    viewModel: ViewerViewModel,
    launch: ViewerLaunch,
    onClose: () -> Unit,
    onShowInLibrary: ((MediaKey) -> Unit)?,
    sharedModifier: @Composable (MediaKey) -> Modifier,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val motion = GalleryTheme.motion
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val formatter = remember(locale) { TimelineFormatter(locale) }
    val zoneId = remember { ZoneId.systemDefault() }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val videoController = rememberVideoPlayerController()

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(launch) { viewModel.open(launch) }

    val keys = remember(state.items) { state.items.map { it.mediaKey } }
    val initialPage = remember(keys, state.currentKey) {
        ViewerPaging.indexOfKey(keys, state.currentKey).coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { state.items.size },
    )

    val latestKeys = rememberUpdatedState(keys)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .drop(1)
            .collect { page ->
                latestKeys.value.getOrNull(page)?.let(viewModel::selectKey)
            }
    }

    LaunchedEffect(keys) {
        if (keys.isEmpty()) return@LaunchedEffect
        val target = ViewerPaging.indexOfKey(keys, state.currentKey)
        if (target >= 0) {
            if (pagerState.currentPage != target) pagerState.scrollToPage(target)
        } else {
            val fallback = ViewerPaging.fallbackIndex(pagerState.currentPage, keys.size)
                ?: return@LaunchedEffect
            if (pagerState.currentPage != fallback) pagerState.scrollToPage(fallback)
            viewModel.selectKey(keys[fallback])
        }
    }

    val currentItem = state.items.firstOrNull { it.mediaKey == state.currentKey }
        ?: state.items.getOrNull(pagerState.currentPage)

    var chromeVisible by rememberSaveable(launch.key) { mutableStateOf(true) }
    var zoomedKey by remember { mutableStateOf<MediaKey?>(null) }
    var infoEntity by remember { mutableStateOf<LocalMediaEntity?>(null) }
    var actionsExpanded by remember { mutableStateOf(false) }
    var deleteDialogEntity by remember { mutableStateOf<LocalMediaEntity?>(null) }
    var pendingDeleteRequest by remember { mutableStateOf<PendingDeleteRequest?>(null) }
    var backProgress by remember { mutableFloatStateOf(0f) }

    val closeViewer: () -> Unit = {
        viewModel.close()
        onClose()
    }

    val actionUnavailable = stringResource(R.string.viewer_action_unavailable)
    val deleteFailed = stringResource(R.string.viewer_delete_failed)
    val shareTitle = stringResource(R.string.viewer_share_chooser_title)
    val editTitle = stringResource(R.string.viewer_edit_chooser_title)
    val useAsTitle = stringResource(R.string.viewer_use_as_chooser_title)
    val openWithTitle = stringResource(R.string.viewer_open_with_chooser_title)

    val showMessage: (String) -> Unit = { message ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    val deleteResultLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val pending = pendingDeleteRequest
        pendingDeleteRequest = null
        if (result.resultCode == Activity.RESULT_OK && pending != null) {
            when (pending.kind) {
                DeleteRequestKind.SYSTEM_DELETE -> Unit
                DeleteRequestKind.CONSENT_RETRY -> scope.launch {
                    when (ViewerDelete.deleteDirectOrConsent(context.contentResolver, pending.uri)) {
                        DirectDeleteOutcome.Deleted -> Unit
                        else -> showMessage(deleteFailed)
                    }
                }
            }
        }
    }

    fun launchChooser(title: String, intent: Intent) {
        val chooser = ViewerActions.chooser(context, intent, title)
        if (!ViewerActions.launch(context, chooser)) showMessage(actionUnavailable)
    }

    fun shareEntity(entity: LocalMediaEntity) {
        val uri = Uri.parse(entity.contentUri)
        launchChooser(
            title = shareTitle,
            intent = ViewerActions.shareIntent(uri, entity.viewerMimeType()),
        )
    }

    fun editEntity(entity: LocalMediaEntity) {
        val uri = Uri.parse(entity.contentUri)
        launchChooser(
            title = editTitle,
            intent = ViewerActions.editIntent(uri, entity.viewerMimeType()),
        )
    }

    fun useAsEntity(entity: LocalMediaEntity) {
        val uri = Uri.parse(entity.contentUri)
        launchChooser(
            title = useAsTitle,
            intent = ViewerActions.useAsIntent(uri, entity.viewerMimeType()),
        )
    }

    fun openInAnotherApp(entity: LocalMediaEntity) {
        val uri = Uri.parse(entity.contentUri)
        launchChooser(
            title = openWithTitle,
            intent = ViewerActions.viewIntent(uri, entity.viewerMimeType()),
        )
    }

    fun requestDelete(entity: LocalMediaEntity) {
        if (ViewerDeletePolicy.usesSystemDeleteRequest(Build.VERSION.SDK_INT)) {
            val uri = Uri.parse(entity.contentUri)
            val pendingIntent = runCatching {
                ViewerDelete.systemDeleteRequest(context, uri)
            }.getOrNull()
            if (pendingIntent == null) {
                showMessage(deleteFailed)
                return
            }
            pendingDeleteRequest = PendingDeleteRequest(DeleteRequestKind.SYSTEM_DELETE, uri)
            val request = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
            if (runCatching { deleteResultLauncher.launch(request) }.isFailure) {
                pendingDeleteRequest = null
                showMessage(deleteFailed)
            }
        } else {
            deleteDialogEntity = entity
        }
    }

    PredictiveBackHandler(
        enabled = infoEntity == null &&
            deleteDialogEntity == null &&
            pendingDeleteRequest == null &&
            !actionsExpanded,
    ) { progressFlow ->
        try {
            progressFlow.collect { event ->
                backProgress = event.progress.coerceIn(0f, 1f)
            }
        } catch (cancelled: CancellationException) {
            backProgress = 0f
            throw cancelled
        }
        backProgress = 0f
        closeViewer()
    }

    val dateText = currentItem?.let { entity ->
        val localDate = Instant.ofEpochMilli(entity.sortTimeMs).atZone(zoneId).toLocalDate()
        formatter.livingDate(localDate, launch.today, launch.layoutMode)
    }.orEmpty()
    val shareAction: (() -> Unit)? = currentItem?.let { entity ->
        {
            actionsExpanded = false
            shareEntity(entity)
        }
    }
    val favoriteAction: (() -> Unit)? = currentItem?.let { entity ->
        {
            actionsExpanded = false
            viewModel.setFavorite(!entity.isFavorite)
        }
    }
    val editAction: (() -> Unit)? = currentItem?.let { entity ->
        {
            actionsExpanded = false
            editEntity(entity)
        }
    }
    val useAsAction: (() -> Unit)? = currentItem?.let { entity ->
        {
            actionsExpanded = false
            useAsEntity(entity)
        }
    }
    val deleteAction: (() -> Unit)? = currentItem?.let { entity ->
        {
            actionsExpanded = false
            requestDelete(entity)
        }
    }
    val showInLibraryAction: (() -> Unit)? = if (onShowInLibrary != null) {
        currentItem?.let { entity ->
            {
                actionsExpanded = false
                onShowInLibrary(MediaKey(entity.volumeName, entity.mediaStoreId))
            }
        }
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Top bar is composed before the pager and raised with zIndex so TalkBack reaches
        // Back, the Living Date and actions before the media content while drawing stays on top.
        AnimatedVisibility(
            visible = chromeVisible || currentItem == null,
            enter = fadeIn(animationSpec = motion.fade),
            exit = fadeOut(animationSpec = motion.fade),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .zIndex(1f),
        ) {
            ViewerTopBar(
                dateText = dateText,
                onBack = closeViewer,
                actionsExpanded = actionsExpanded,
                onActionsExpandedChange = { actionsExpanded = it },
                onInfo = currentItem?.let { entity -> { infoEntity = entity } },
                isFavorite = currentItem?.isFavorite == true,
                onToggleFavorite = favoriteAction,
                onShare = shareAction,
                onEdit = editAction,
                onUseAs = useAsAction,
                onShowInLibrary = showInLibraryAction,
                onDelete = deleteAction,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val scale = 1f - backProgress * 0.08f
                    scaleX = scale
                    scaleY = scale
                    alpha = 1f - backProgress * 0.25f
                },
        ) {
            when {
                state.items.isEmpty() -> {
                    when {
                        state.isLoading -> {
                            val loadingLabel = stringResource(R.string.viewer_loading)
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = spacing.xl),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                CircularProgressIndicator(
                                    color = colors.accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .semantics { contentDescription = loadingLabel },
                                )
                                Spacer(modifier = Modifier.height(spacing.lg))
                                Text(
                                    text = loadingLabel,
                                    style = typography.meta,
                                    color = colors.inkMuted,
                                )
                            }
                        }

                        state.loadFailed -> ViewerMessage(
                            title = stringResource(R.string.viewer_error_title),
                            body = stringResource(R.string.viewer_error_body),
                            actionLabel = stringResource(R.string.viewer_close),
                            onAction = closeViewer,
                        )

                        else -> ViewerMessage(
                            title = stringResource(R.string.viewer_empty_title),
                            body = stringResource(R.string.viewer_empty_body),
                            actionLabel = stringResource(R.string.viewer_close),
                            onAction = closeViewer,
                        )
                    }
                }

                else -> {
                    val pagerLocked = zoomedKey != null && zoomedKey == currentItem?.mediaKey
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        userScrollEnabled = !pagerLocked,
                        key = { page ->
                            keys.getOrNull(page)?.stableId ?: "viewer:page:$page"
                        },
                        beyondViewportPageCount = 1,
                    ) { page ->
                        val entity = state.items.getOrNull(page) ?: return@HorizontalPager
                        val mediaSharedModifier = sharedModifier(entity.mediaKey)
                        when (entity.mediaType) {
                            MediaType.PHOTO -> ViewerPhotoPage(
                                entity = entity,
                                chromeVisible = chromeVisible,
                                sharedModifier = mediaSharedModifier,
                                formatter = formatter,
                                zoneId = zoneId,
                                onToggleChrome = { chromeVisible = !chromeVisible },
                                onZoomChanged = { zoomed ->
                                    if (zoomed) {
                                        zoomedKey = entity.mediaKey
                                    } else if (zoomedKey == entity.mediaKey) {
                                        zoomedKey = null
                                    }
                                },
                                onDismiss = closeViewer,
                                onLoadErrorClose = closeViewer,
                            )

                            MediaType.VIDEO -> ViewerVideoPage(
                                entity = entity,
                                controller = videoController,
                                active = pagerState.currentPage == page,
                                chromeVisible = chromeVisible,
                                formatter = formatter,
                                zoneId = zoneId,
                                onToggleChrome = { chromeVisible = !chromeVisible },
                                onOpenInAnotherApp = { openInAnotherApp(entity) },
                                sharedModifier = mediaSharedModifier,
                            )
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(2f)
                .navigationBarsPadding()
                .padding(horizontal = spacing.lg, vertical = spacing.xl),
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = colors.surface,
                contentColor = colors.ink,
                actionColor = colors.accent,
            )
        }
    }

    val dialogTarget = deleteDialogEntity
    if (dialogTarget != null) {
        val deleteTitle = if (dialogTarget.mediaType == MediaType.VIDEO) {
            R.string.viewer_delete_video_title
        } else {
            R.string.viewer_delete_photo_title
        }
        AlertDialog(
            onDismissRequest = { deleteDialogEntity = null },
            title = {
                Text(
                    text = stringResource(deleteTitle),
                    style = typography.title,
                    color = colors.ink,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.viewer_delete_body),
                    style = typography.body,
                    color = colors.inkMuted,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteDialogEntity = null
                        val uri = Uri.parse(dialogTarget.contentUri)
                        scope.launch {
                            when (val outcome = ViewerDelete.deleteDirectOrConsent(
                                context.contentResolver,
                                uri,
                            )) {
                                DirectDeleteOutcome.Deleted -> Unit
                                is DirectDeleteOutcome.NeedsConsent -> {
                                    pendingDeleteRequest = PendingDeleteRequest(
                                        DeleteRequestKind.CONSENT_RETRY,
                                        uri,
                                    )
                                    val request = IntentSenderRequest.Builder(
                                        outcome.intentSender,
                                    ).build()
                                    if (runCatching {
                                            deleteResultLauncher.launch(request)
                                        }.isFailure
                                    ) {
                                        pendingDeleteRequest = null
                                        showMessage(deleteFailed)
                                    }
                                }

                                DirectDeleteOutcome.Failed -> showMessage(deleteFailed)
                            }
                        }
                    },
                ) {
                    Text(
                        text = stringResource(R.string.viewer_delete_confirm),
                        style = typography.label,
                        color = colors.danger,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteDialogEntity = null }) {
                    Text(
                        text = stringResource(R.string.viewer_delete_cancel),
                        style = typography.label,
                        color = colors.ink,
                    )
                }
            },
            containerColor = colors.surface,
            titleContentColor = colors.ink,
            textContentColor = colors.inkMuted,
        )
    }

    val openInfo = infoEntity
    if (openInfo != null) {
        ViewerInfoSheet(
            entity = openInfo,
            formatter = formatter,
            zoneId = zoneId,
            onDismiss = { infoEntity = null },
        )
    }
}

private enum class PhotoLoadState {
    LOADING,
    LOADED,
    FAILED,
}

@Composable
private fun ViewerMessage(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = spacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = typography.title,
            color = colors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(spacing.sm))
        Text(
            text = body,
            style = typography.body,
            color = colors.inkMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(spacing.xl))
        Button(onClick = onAction) {
            Text(text = actionLabel, style = typography.label)
        }
    }
}

@OptIn(ExperimentalTelephotoApi::class)
@Composable
internal fun ViewerPhotoPage(
    entity: LocalMediaEntity,
    chromeVisible: Boolean,
    sharedModifier: Modifier,
    formatter: TimelineFormatter,
    zoneId: ZoneId,
    onToggleChrome: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onLoadErrorClose: () -> Unit,
    descriptionOverride: String? = null,
) {
    val context = LocalContext.current
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val scope = rememberCoroutineScope()
    val key = entity.mediaKey
    val zoomableState = rememberZoomableState()
    val imageState = rememberZoomableImageState(zoomableState)
    val isZoomed by remember(zoomableState) {
        derivedStateOf { (zoomableState.zoomFraction ?: 0f) > ZOOMED_EPSILON }
    }
    val flickState = rememberFlickToDismissState()
    var loadState by remember(entity.contentUri) { mutableStateOf(PhotoLoadState.LOADING) }
    val request = remember(context, entity.contentUri) {
        ImageRequest.Builder(context)
            .data(Uri.parse(entity.contentUri))
            .listener(
                onStart = { scope.launch { loadState = PhotoLoadState.LOADING } },
                onSuccess = { _, _ -> scope.launch { loadState = PhotoLoadState.LOADED } },
                onError = { _, _ -> scope.launch { loadState = PhotoLoadState.FAILED } },
            )
            .build()
    }
    val description = descriptionOverride ?: stringResource(
        R.string.viewer_photo_description,
        formatter.tileDate(entity.sortTimeMs, zoneId),
    )
    val chromeToggleLabel = stringResource(
        if (chromeVisible) R.string.viewer_hide_chrome else R.string.viewer_show_chrome,
    )

    LaunchedEffect(zoomableState, isZoomed) { onZoomChanged(isZoomed) }
    DisposableEffect(key) {
        onDispose { onZoomChanged(false) }
    }
    LaunchedEffect(flickState) {
        snapshotFlow { flickState.gestureState }
            .distinctUntilChanged()
            .filter { it is FlickToDismissState.GestureState.Dismissed }
            .first()
        onDismiss()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        FlickToDismiss(
            state = flickState,
            modifier = Modifier.fillMaxSize(),
            enabled = !isZoomed,
        ) {
            ZoomableAsyncImage(
                model = request,
                contentDescription = description,
                modifier = Modifier
                    .fillMaxSize()
                    .then(sharedModifier)
                    .semantics {
                        onClick(label = chromeToggleLabel) {
                            onToggleChrome()
                            true
                        }
                    },
                state = imageState,
                contentScale = ContentScale.Fit,
                onClick = { onToggleChrome() },
            )
        }
        when (loadState) {
            PhotoLoadState.LOADING -> {
                val loadingLabel = stringResource(R.string.viewer_loading)
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(
                        color = colors.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier
                            .size(32.dp)
                            .semantics { contentDescription = loadingLabel },
                    )
                    Spacer(modifier = Modifier.height(spacing.lg))
                    Text(
                        text = loadingLabel,
                        style = typography.meta,
                        color = colors.inkMuted,
                    )
                }
            }

            PhotoLoadState.FAILED -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f))
                    .padding(horizontal = spacing.xl),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.viewer_error_title),
                    style = typography.title,
                    color = colors.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(modifier = Modifier.height(spacing.sm))
                Text(
                    text = stringResource(R.string.viewer_error_body),
                    style = typography.body,
                    color = colors.inkMuted,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(spacing.xl))
                Button(onClick = onLoadErrorClose) {
                    Text(
                        text = stringResource(R.string.viewer_close),
                        style = typography.label,
                    )
                }
            }

            PhotoLoadState.LOADED -> Unit
        }
    }
}

@Composable
internal fun ViewerTopBar(
    dateText: String,
    onBack: () -> Unit,
    actionsExpanded: Boolean,
    onActionsExpandedChange: (Boolean) -> Unit,
    onInfo: (() -> Unit)?,
    isFavorite: Boolean,
    onToggleFavorite: (() -> Unit)?,
    onShare: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onUseAs: (() -> Unit)?,
    onShowInLibrary: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onOpenInAnotherApp: (() -> Unit)? = null,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val backLabel = stringResource(R.string.viewer_back)
    val infoLabel = stringResource(R.string.viewer_details)
    val actionsLabel = stringResource(R.string.viewer_actions)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.92f),
                    0.78f to Color.Black.copy(alpha = 0.86f),
                    0.86f to Color.Black.copy(alpha = 0.84f),
                    1f to Color.Transparent,
                ),
            )
            .statusBarsPadding()
            .padding(horizontal = spacing.xs)
            .padding(bottom = spacing.lg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = backLabel,
                    tint = colors.ink,
                )
            }
            if (dateText.isNotEmpty()) {
                Text(
                    text = dateText,
                    style = typography.date,
                    color = colors.ink,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = spacing.xs)
                        .semantics { heading() },
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
            if (onInfo != null) {
                IconButton(onClick = onInfo) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = infoLabel,
                        tint = colors.ink,
                    )
                }
            }
            if (onToggleFavorite != null || onShare != null || onOpenInAnotherApp != null ||
                onEdit != null || onUseAs != null || onShowInLibrary != null || onDelete != null
            ) {
                Box {
                    IconButton(onClick = { onActionsExpandedChange(true) }) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = actionsLabel,
                            tint = colors.ink,
                        )
                    }
                    DropdownMenu(
                        expanded = actionsExpanded,
                        onDismissRequest = { onActionsExpandedChange(false) },
                    ) {
                        if (onShare != null) {
                            ViewerMenuItem(
                                text = stringResource(R.string.viewer_share),
                                onClick = {
                                    onActionsExpandedChange(false)
                                    onShare()
                                },
                                leading = {
                                    Icon(
                                        imageVector = Icons.Filled.Share,
                                        contentDescription = null,
                                        tint = colors.ink,
                                    )
                                },
                            )
                        }
                        if (onOpenInAnotherApp != null) {
                            ViewerMenuItem(
                                text = stringResource(R.string.viewer_open_in_another_app),
                                onClick = {
                                    onActionsExpandedChange(false)
                                    onOpenInAnotherApp()
                                },
                                leading = null,
                            )
                        }
                        if (onToggleFavorite != null) {
                            ViewerMenuItem(
                                text = stringResource(
                                    if (isFavorite) R.string.viewer_unfavorite
                                    else R.string.viewer_favorite,
                                ),
                                onClick = {
                                    onActionsExpandedChange(false)
                                    onToggleFavorite()
                                },
                                leading = {
                                    Icon(
                                        imageVector = if (isFavorite) Icons.Filled.Favorite
                                        else Icons.Filled.FavoriteBorder,
                                        contentDescription = null,
                                        tint = if (isFavorite) colors.accent else colors.ink,
                                    )
                                },
                            )
                        }
                        if (onEdit != null) {
                            ViewerMenuItem(
                                text = stringResource(R.string.viewer_edit),
                                onClick = {
                                    onActionsExpandedChange(false)
                                    onEdit()
                                },
                                leading = {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = null,
                                        tint = colors.ink,
                                    )
                                },
                            )
                        }
                        if (onUseAs != null) {
                            ViewerMenuItem(
                                text = stringResource(R.string.viewer_use_as),
                                onClick = {
                                    onActionsExpandedChange(false)
                                    onUseAs()
                                },
                                leading = null,
                            )
                        }
                        if (onShowInLibrary != null) {
                            ViewerMenuItem(
                                text = stringResource(R.string.library_show_in_library),
                                onClick = {
                                    onActionsExpandedChange(false)
                                    onShowInLibrary()
                                },
                                leading = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.List,
                                        contentDescription = null,
                                        tint = colors.ink,
                                    )
                                },
                            )
                        }
                        if (onDelete != null) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = spacing.xs),
                                color = colors.inkMuted.copy(alpha = 0.24f),
                            )
                            ViewerMenuItem(
                                text = stringResource(R.string.viewer_delete),
                                onClick = {
                                    onActionsExpandedChange(false)
                                    onDelete()
                                },
                                leading = {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = null,
                                        tint = colors.danger,
                                    )
                                },
                                textColor = colors.danger,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerMenuItem(
    text: String,
    onClick: () -> Unit,
    leading: (@Composable () -> Unit)?,
    textColor: Color = GalleryTheme.colors.ink,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    DropdownMenuItem(
        text = {
            Text(
                text = text,
                style = typography.body,
                color = textColor,
            )
        },
        onClick = onClick,
        leadingIcon = leading,
    )
}

private fun LocalMediaEntity.viewerMimeType(): String =
    mimeType.ifBlank {
        if (mediaType == MediaType.VIDEO) "video/*" else "image/*"
    }

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val ZOOMED_EPSILON: Float = 0.01f
