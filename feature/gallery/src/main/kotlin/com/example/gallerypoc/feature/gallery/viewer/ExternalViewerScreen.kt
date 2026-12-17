package com.example.gallerypoc.feature.gallery.viewer

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.core.designsystem.theme.GalleryVaultTheme
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.feature.gallery.R
import com.example.gallerypoc.feature.gallery.timeline.TimelineFormatter
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * Full-screen viewer for one ACTION_VIEW image or video. It relies only on the temporary URI grant
 * and hides every action that would need a database row or write access.
 */
@Composable
fun ExternalViewerRoute(
    request: ExternalViewRequest,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceTransparency = GalleryTheme.reduceTransparency
    DarkSystemBars()
    GalleryVaultTheme(darkTheme = true, reduceTransparency = reduceTransparency) {
        ExternalViewerScreen(
            request = request,
            onClose = onClose,
            modifier = modifier,
        )
    }
}

@Composable
private fun ExternalViewerScreen(
    request: ExternalViewRequest,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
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
    val entity = remember(request) { request.toEntity() }
    val uri = remember(request) { Uri.parse(request.uri) }
    var chromeVisible by rememberSaveable(request.uri) { mutableStateOf(true) }
    var actionsExpanded by remember { mutableStateOf(false) }

    val actionUnavailable = stringResource(R.string.viewer_action_unavailable)
    val shareTitle = stringResource(R.string.viewer_share_chooser_title)
    val openWithTitle = stringResource(R.string.viewer_open_with_chooser_title)
    val showMessage: (String) -> Unit = { message ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    fun launchChooser(title: String, intent: Intent) {
        val chooser = ViewerActions.chooser(context, intent, title)
        if (!ViewerActions.launch(context, chooser)) showMessage(actionUnavailable)
    }

    fun share() {
        launchChooser(
            title = shareTitle,
            intent = ViewerActions.shareIntent(uri, request.mimeType),
        )
    }

    fun openInAnotherApp() {
        launchChooser(
            title = openWithTitle,
            intent = ViewerActions.viewIntent(uri, request.mimeType),
        )
    }

    BackHandler { onClose() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(animationSpec = motion.fade),
            exit = fadeOut(animationSpec = motion.fade),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .zIndex(1f),
        ) {
            ViewerTopBar(
                dateText = "",
                onBack = onClose,
                actionsExpanded = actionsExpanded,
                onActionsExpandedChange = { actionsExpanded = it },
                onInfo = null,
                isFavorite = false,
                onToggleFavorite = null,
                onShare = {
                    actionsExpanded = false
                    share()
                },
                onEdit = null,
                onUseAs = null,
                onShowInLibrary = null,
                onDelete = null,
                onOpenInAnotherApp = {
                    actionsExpanded = false
                    openInAnotherApp()
                },
            )
        }

        when (request.mediaType) {
            MediaType.PHOTO -> ViewerPhotoPage(
                entity = entity,
                chromeVisible = chromeVisible,
                sharedModifier = Modifier,
                formatter = formatter,
                zoneId = zoneId,
                onToggleChrome = { chromeVisible = !chromeVisible },
                onZoomChanged = {},
                onDismiss = onClose,
                onLoadErrorClose = onClose,
                descriptionOverride = stringResource(R.string.media_photo_type),
            )

            MediaType.VIDEO -> ViewerVideoPage(
                entity = entity,
                controller = videoController,
                active = true,
                chromeVisible = chromeVisible,
                formatter = formatter,
                zoneId = zoneId,
                onToggleChrome = { chromeVisible = !chromeVisible },
                onOpenInAnotherApp = { openInAnotherApp() },
                sharedModifier = Modifier,
                descriptionOverride = stringResource(R.string.media_video_type),
            )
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
}
