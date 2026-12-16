package com.example.gallerypoc.core.designsystem.preview

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.gallerypoc.core.designsystem.components.GalleryTopBar
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.core.designsystem.theme.GalleryVaultTheme
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

@Preview(name = "Light", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun DesignSystemLightPreview() {
    GalleryVaultTheme(darkTheme = false) {
        DesignSystemPreviewContent()
    }
}

@Preview(
    name = "Dark",
    showBackground = true,
    widthDp = 360,
    heightDp = 640,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun DesignSystemDarkPreview() {
    GalleryVaultTheme(darkTheme = true) {
        DesignSystemPreviewContent()
    }
}

@Preview(name = "200% font", showBackground = true, widthDp = 360, heightDp = 640, fontScale = 2f)
@Composable
private fun DesignSystemLargeFontPreview() {
    GalleryVaultTheme(darkTheme = false) {
        DesignSystemPreviewContent()
    }
}

@Preview(name = "RTL", showBackground = true, widthDp = 360, heightDp = 640, locale = "ar")
@Composable
private fun DesignSystemRtlPreview() {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        GalleryVaultTheme(darkTheme = false) {
            DesignSystemPreviewContent()
        }
    }
}

@Composable
private fun DesignSystemPreviewContent() {
    val colors = GalleryTheme.colors
    val spacing = GalleryTheme.spacing
    val hazeState = rememberHazeState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        // Stand-in for photos scrolling under the glass header. Text starts below it so ink is
        // always shown on the theme canvas, never on an untested backdrop.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .hazeSource(hazeState)
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF5B7C99),
                            Color(0xFFB9A48C),
                            Color(0xFF3E4A3D),
                        ),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 200.dp, start = spacing.lg, end = spacing.lg, bottom = spacing.xxl),
        ) {
            Text(
                text = "Yesterday",
                style = GalleryTheme.typography.section,
                color = colors.ink,
            )
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = "Photos you take or download show up here.",
                style = GalleryTheme.typography.body,
                color = colors.ink,
            )
            Spacer(Modifier.height(spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                PreviewChip(label = "All", selected = true)
                PreviewChip(label = "Camera", selected = false)
                PreviewChip(label = "Videos", selected = false)
            }
            Spacer(Modifier.height(spacing.md))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "IMG_0421.jpg",
                    style = GalleryTheme.typography.meta,
                    color = colors.inkMuted,
                )
                Text(
                    text = "0:42",
                    style = GalleryTheme.typography.micro,
                    color = colors.inkMuted,
                )
            }
        }
        GalleryTopBar(
            title = "16 December",
            modifier = Modifier.align(Alignment.TopCenter),
            hazeState = hazeState,
            onOverflowClick = {},
        )
    }
}

@Composable
private fun PreviewChip(
    label: String,
    selected: Boolean,
) {
    val colors = GalleryTheme.colors
    val spacing = GalleryTheme.spacing
    Box(
        modifier = Modifier
            .widthIn(min = spacing.touchTarget)
            .heightIn(min = spacing.touchTarget)
            .clip(RoundedCornerShape(percent = 50))
            .background(if (selected) colors.accent else colors.surface)
            .padding(horizontal = spacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = GalleryTheme.typography.label,
            color = if (selected) colors.onAccent else colors.ink,
        )
    }
}
