package com.example.gallerypoc.feature.gallery.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.feature.gallery.R
import com.example.gallerypoc.feature.gallery.timeline.MonthSection
import com.example.gallerypoc.feature.gallery.timeline.TimelineFormatter
import java.time.YearMonth

@Composable
internal fun ScrubThumb(
    progress: Float,
    dateText: String,
    isScrubbing: Boolean,
    onScrub: (Float) -> Unit,
    onScrubStart: () -> Unit,
    onScrubEnd: () -> Unit,
    onJumpToMonth: () -> Unit,
    onPreviousMonth: (() -> Unit)?,
    onNextMonth: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val scrubLabel = stringResource(R.string.library_scrub_action)
    val previousLabel = stringResource(R.string.library_previous_month)
    val nextLabel = stringResource(R.string.library_next_month)
    val jumpLabel = stringResource(R.string.library_jump_to_month)
    val stateText = stringResource(R.string.library_scrub_state, dateText)
    val currentOnScrub by rememberUpdatedState(onScrub)
    val currentOnScrubStart by rememberUpdatedState(onScrubStart)
    val currentOnScrubEnd by rememberUpdatedState(onScrubEnd)
    val actions = buildList {
        onPreviousMonth?.let { action ->
            add(
                CustomAccessibilityAction(previousLabel) {
                    action()
                    true
                },
            )
        }
        onNextMonth?.let { action ->
            add(
                CustomAccessibilityAction(nextLabel) {
                    action()
                    true
                },
            )
        }
        add(
            CustomAccessibilityAction(jumpLabel) {
                onJumpToMonth()
                true
            },
        )
    }
    val clampedProgress = progress.coerceIn(0f, 1f)
    val thumbHeight = 56.dp

    BoxWithConstraints(
        modifier = modifier
            .width(48.dp)
            .semantics {
                contentDescription = scrubLabel
                stateDescription = stateText
                progressBarRangeInfo = ProgressBarRangeInfo(clampedProgress, 0f..1f)
                customActions = actions
                setProgress(label = scrubLabel) { value ->
                    currentOnScrubStart()
                    currentOnScrub(value)
                    currentOnScrubEnd()
                    true
                }
            }
            .pointerInput(Unit) {
                val thumbHeightPx = thumbHeight.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    currentOnScrubStart()
                    currentOnScrub(
                        scrubProgressForY(
                            y = down.position.y,
                            heightPx = size.height.toFloat(),
                            thumbHeightPx = thumbHeightPx,
                        ),
                    )
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        change.consume()
                        currentOnScrub(
                            scrubProgressForY(
                                y = change.position.y,
                                heightPx = size.height.toFloat(),
                                thumbHeightPx = thumbHeightPx,
                            ),
                        )
                    }
                    currentOnScrubEnd()
                }
            },
    ) {
        val trackWidth = 3.dp
        val thumbWidth = 6.dp
        val available = (maxHeight - thumbHeight).coerceAtLeast(0.dp)
        val thumbTop = available * clampedProgress

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = spacing.sm)
                .width(trackWidth)
                .fillMaxHeight()
                .background(colors.inkMuted.copy(alpha = 0.24f), CircleShape),
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = spacing.sm)
                .offset(y = thumbTop)
                .width(thumbWidth)
                .height(thumbHeight)
                .background(colors.ink.copy(alpha = 0.72f), CircleShape),
        )
        if (isScrubbing) {
            Surface(
                color = colors.ink,
                shape = GalleryTheme.shapes.floatingBar,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .wrapContentWidth(unbounded = true, align = Alignment.End)
                    .offset(y = (thumbTop - 16.dp).coerceAtLeast(0.dp))
                    .padding(end = spacing.xl),
            ) {
                Text(
                    text = dateText,
                    style = typography.label,
                    color = colors.canvas,
                    modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
                )
            }
        }
    }
}

/** Maps a touch y inside the scrub track to a progress value in `[0, 1]`. */
internal fun scrubProgressForY(y: Float, heightPx: Float, thumbHeightPx: Float): Float {
    if (heightPx <= thumbHeightPx) return 0f
    return ((y - thumbHeightPx / 2f) / (heightPx - thumbHeightPx)).coerceIn(0f, 1f)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JumpToMonthSheet(
    months: List<MonthSection>,
    currentMonth: YearMonth?,
    formatter: TimelineFormatter,
    onMonthSelected: (MonthSection) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val closeLabel = stringResource(R.string.library_close)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.canvas,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = spacing.xl),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.xl),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.library_jump_sheet_title),
                    style = typography.title,
                    color = colors.ink,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = closeLabel,
                        tint = colors.inkMuted,
                    )
                }
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp),
                contentPadding = PaddingValues(horizontal = spacing.lg),
            ) {
                items(items = months, key = { it.yearMonth.toString() }) { section ->
                    val label = formatter.monthSectionLabel(section.yearMonth)
                    val isCurrent = section.yearMonth == currentMonth
                    val count = pluralStringResource(
                        R.plurals.library_month_items,
                        section.mediaCount,
                        section.mediaCount,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = spacing.touchTarget)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = stringResource(
                                    R.string.library_jump_to_month_description,
                                    label,
                                ),
                                onClick = { onMonthSelected(section) },
                            )
                            .semantics(mergeDescendants = true) { this.selected = isCurrent }
                            .padding(horizontal = spacing.lg, vertical = spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            style = typography.body,
                            color = colors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = count,
                            style = typography.meta,
                            color = colors.inkMuted,
                            modifier = Modifier.padding(end = spacing.sm),
                        )
                        if (isCurrent) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = colors.ink,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
