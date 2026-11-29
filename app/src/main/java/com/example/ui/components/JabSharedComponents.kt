package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.SyncHealthState
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private data class SyncBannerStyle(
    val bg: Color,
    val fg: Color,
    val icon: ImageVector,
    val text: String
)

@Composable
fun SyncStatusBanner(
    syncHealth: SyncHealthState,
    offlineTestHold: Boolean,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val style = when (syncHealth) {
        is SyncHealthState.OnlineSynced -> SyncBannerStyle(
            bg = StatusSyncedBg,
            fg = StatusSyncedGreen,
            icon = Icons.Default.CloudDone,
            text = "Online and synchronised"
        )
        is SyncHealthState.OfflinePending -> SyncBannerStyle(
            bg = StatusPendingBg,
            fg = StatusPendingAmber,
            icon = Icons.Default.CloudOff,
            text = if (offlineTestHold) {
                "Offline test hold (${syncHealth.pendingCount} pending uploads)"
            } else if (syncHealth.pendingCount > 0) {
                "Offline with ${syncHealth.pendingCount} pending upload(s)"
            } else {
                "Offline mode active — local SQLite ready"
            }
        )
        is SyncHealthState.SyncFailed -> SyncBannerStyle(
            bg = StatusFailedBg,
            fg = StatusFailedRed,
            icon = Icons.Default.SyncProblem,
            text = "Synchronisation failed (${syncHealth.failedCount}) — tap to retry"
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onSyncNow)
            .testTag("sync_status_banner"),
        color = style.bg,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = style.icon,
                    contentDescription = "Synchronisation status",
                    tint = style.fg,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = style.text,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = style.fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (syncHealth !is SyncHealthState.OnlineSynced) {
                Icon(
                    imageVector = Icons.Default.Sync,
                    contentDescription = "Retry sync",
                    tint = style.fg,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun SwipeShiftControl(
    isShiftActive: Boolean,
    isBusy: Boolean,
    onStartShiftTriggered: () -> Unit,
    onEndShiftTriggered: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SwipeActionTrack(
            title = "SWIPE TO START SHIFT",
            subtitle = "Capture timestamp and GPS coordinates",
            accessibleLabel = "Start Shift (Accessible Action)",
            enabled = !isShiftActive && !isBusy,
            isBusy = isBusy && !isShiftActive,
            activeColor = JabTealPrimary,
            icon = Icons.AutoMirrored.Filled.ArrowForward,
            accessibleIcon = Icons.Default.PlayArrow,
            trackTag = "swipe_start_shift_track",
            buttonTag = "accessible_start_shift_button",
            onTriggered = onStartShiftTriggered
        )

        SwipeActionTrack(
            title = "SWIPE TO END SHIFT",
            subtitle = "Calculate total working hours",
            accessibleLabel = "End Shift (Accessible Action)",
            enabled = isShiftActive && !isBusy,
            isBusy = isBusy && isShiftActive,
            activeColor = Color(0xFFB3261E),
            icon = Icons.Default.Stop,
            accessibleIcon = Icons.Default.TimerOff,
            trackTag = "swipe_end_shift_track",
            buttonTag = "accessible_end_shift_button",
            onTriggered = onEndShiftTriggered
        )
    }
}

@Composable
private fun SwipeActionTrack(
    title: String,
    subtitle: String,
    accessibleLabel: String,
    enabled: Boolean,
    isBusy: Boolean,
    activeColor: Color,
    icon: ImageVector,
    accessibleIcon: ImageVector,
    trackTag: String,
    buttonTag: String,
    onTriggered: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var trackWidthPx by remember { mutableIntStateOf(0) }
    val thumbSizeDp = 54.dp
    val thumbSizePx = with(density) { thumbSizeDp.toPx() }
    val maxOffsetPx = (trackWidthPx - thumbSizePx - with(density) { 12.dp.toPx() }).coerceAtLeast(1f)
    val offsetX = remember { Animatable(0f) }

    LaunchedEffect(enabled) {
        if (!enabled) {
            offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
        }
    }

    val trackBg by animateColorAsState(
        targetValue = if (enabled || isBusy) activeColor else activeColor.copy(alpha = 0.28f),
        label = "swipeTrackColor"
    )
    val progressFraction = (offsetX.value / maxOffsetPx).coerceIn(0f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .clip(RoundedCornerShape(33.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            trackBg,
                            trackBg.copy(alpha = if (enabled) 0.84f + (0.16f * progressFraction) else 0.24f)
                        )
                    )
                )
                .onSizeChanged { trackWidthPx = it.width }
                .padding(6.dp)
                .testTag(trackTag),
            contentAlignment = Alignment.CenterStart
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 60.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (isBusy) "CAPTURING GPS..." else title,
                    color = if (enabled || isBusy) Color.White else Color.White.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = if (enabled || isBusy) Color.White.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.58f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                    .size(thumbSizeDp)
                    .clip(CircleShape)
                    .background(if (enabled || isBusy) Color.White else Color.White.copy(alpha = 0.65f))
                    .draggable(
                        enabled = enabled,
                        orientation = Orientation.Horizontal,
                        state = rememberDraggableState { delta ->
                            scope.launch {
                                val next = (offsetX.value + delta).coerceIn(0f, maxOffsetPx)
                                offsetX.snapTo(next)
                            }
                        },
                        onDragStopped = {
                            scope.launch {
                                if (offsetX.value >= maxOffsetPx * 0.68f) {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    offsetX.animateTo(maxOffsetPx, spring(stiffness = Spring.StiffnessMedium))
                                    onTriggered()
                                    offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                } else {
                                    offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                }
                            }
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = activeColor,
                        strokeWidth = 2.5.dp
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = if (enabled) activeColor else activeColor.copy(alpha = 0.45f),
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onTriggered,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag(buttonTag),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(
                imageVector = accessibleIcon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(accessibleLabel)
        }
    }
}

@Composable
fun KpiMetricCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        modifier = modifier,
        colors = CardDefaults.elevatedCardColors(containerColor = containerColor),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun StatusPill(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = RoundedCornerShape(50)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun EmptyStateCard(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_sync_empty),
                contentDescription = title,
                modifier = Modifier
                    .height(120.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Fit
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(actionLabel)
                }
            }
        }
    }
}
