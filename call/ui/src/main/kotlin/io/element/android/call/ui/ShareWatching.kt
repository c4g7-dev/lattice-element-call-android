/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import io.element.android.call.api.ElementCallRoomMember
import io.element.android.call.api.ElementCallShareViewer
import io.element.android.call.api.ElementCallStageLayout
import io.element.android.call.api.rtc.MatrixRtcVideoFrame
import io.element.android.call.api.rtc.id.UserId
import io.element.android.call.api.rtc.screenShareTileOf
import io.element.android.call.ui.preview.ElementCallPreview
import io.element.android.call.ui.preview.PreviewsDayNight
import io.element.android.call.ui.theme.ElementCallAvatar
import io.element.android.call.ui.theme.ElementCallAvatarSize
import io.element.android.call.ui.theme.ElementCallTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.emptyFlow

/**
 * Lattice: a remote share nobody here watches, in place of its picture: its sharer's avatar, "{name} is streaming" and Watch
 * stream (spec-watching §4). Where the tile is too short for all three the avatar shrinks, then goes, then the words, which
 * the tile's name says too; the button never.
 */
@Composable
internal fun UnwatchedShare(
    tile: CallTileData,
    isCompact: Boolean,
    onWatch: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // A phone's spotlight upright is 16:9 of its width, too short for the spotlight's own avatar size.
        val avatarSize = when {
            isCompact -> COMPACT_AVATAR.takeIf { maxHeight >= COMPACT_AVATAR_MIN_HEIGHT }
            maxHeight >= LARGE_AVATAR_MIN_HEIGHT -> ElementCallAvatarSize.Spotlight
            maxHeight >= MEDIUM_AVATAR_MIN_HEIGHT -> MEDIUM_AVATAR
            else -> null
        }
        val showsText = !isCompact || maxHeight >= COMPACT_TEXT_MIN_HEIGHT
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = if (isCompact) 2.dp else 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 12.dp),
        ) {
            if (avatarSize != null) {
                ElementCallAvatar(userId = tile.userId, roomMember = tile.roomMember, size = avatarSize)
            }
            if (showsText) {
                Text(
                    text = stringResource(R.string.element_call_watch_is_streaming, tile.displayName),
                    style = if (isCompact) ElementCallTheme.typography.bodySmMedium else ElementCallTheme.typography.bodyLgMedium,
                    color = ElementCallTheme.colors.textPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onWatch != null) {
                Button(
                    onClick = onWatch,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElementCallTheme.colors.textPrimary,
                        contentColor = ElementCallTheme.colors.bgSubtlePrimary,
                    ),
                    contentPadding = if (isCompact) PaddingValues(horizontal = 14.dp, vertical = 4.dp) else ButtonDefaults.ContentPadding,
                    modifier = Modifier
                        .heightIn(min = if (isCompact) 32.dp else 40.dp)
                        .testTag(ElementCallTestTags.watchStream(tile.shareKey)),
                ) {
                    Text(
                        text = stringResource(R.string.element_call_watch_stream),
                        style = if (isCompact) ElementCallTheme.typography.bodySmMedium else ElementCallTheme.typography.bodyMdMedium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Lattice: the eye and the number of people who see a share, as a pill over its tile or in our sharing banner. A tap opens
 * the list, when [onClick] is given; a screen reader hears "{count} watching", or "No one is watching".
 */
@Composable
internal fun ShareViewersPill(
    count: Int,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    background: Color = ElementCallTheme.colors.overlayScrim,
) {
    val description = if (count == 0) {
        stringResource(R.string.element_call_watch_none)
    } else {
        pluralStringResource(R.plurals.element_call_watch_count, count, count)
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(background)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .clearAndSetSemantics {
                contentDescription = description
                if (onClick != null) {
                    role = Role.Button
                    onClick {
                        onClick()
                        true
                    }
                }
            }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = ElementCallTheme.icons.visibilityOn,
            contentDescription = null,
            tint = ElementCallTheme.colors.onOverlay,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = count.toString(),
            style = ElementCallTheme.typography.bodySmMedium,
            color = ElementCallTheme.colors.onOverlay,
        )
    }
}

/**
 * Lattice: Stop watching on a watched share's own chrome: the struck-through eye, and its words where the tile is large
 * enough for them.
 */
@Composable
internal fun StopWatchingButton(
    isLabelled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.element_call_watch_stop)
    Row(
        modifier = modifier
            .clip(if (isLabelled) RoundedCornerShape(percent = 50) else CircleShape)
            .background(ElementCallTheme.colors.overlayScrim)
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    onClick()
                    true
                }
            }
            .padding(horizontal = if (isLabelled) 10.dp else 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = ElementCallTheme.icons.visibilityOff,
            contentDescription = null,
            tint = ElementCallTheme.colors.onOverlay,
            modifier = Modifier.size(16.dp),
        )
        if (isLabelled) {
            Text(
                text = label,
                style = ElementCallTheme.typography.bodySmMedium,
                color = ElementCallTheme.colors.onOverlay,
                maxLines = 1,
            )
        }
    }
}

/**
 * Lattice: a share tile's own watching chrome, top left where no hand is ever drawn on a share: the eye and count while
 * somebody sees it, and on a watched share Stop watching.
 */
@Composable
internal fun ShareWatchControls(
    tile: CallTileData,
    isLarge: Boolean,
    onStopWatching: (() -> Unit)?,
    onShowViewers: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val showsCount = tile.viewers.isNotEmpty()
    val showsStop = onStopWatching != null && !tile.isUnwatchedShare
    if (!showsCount && !showsStop) return
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (showsCount) {
            ShareViewersPill(
                count = tile.viewers.size,
                onClick = onShowViewers,
                modifier = Modifier.testTag(ElementCallTestTags.shareViewers(tile.shareKey)),
            )
        }
        if (showsStop) {
            StopWatchingButton(
                isLabelled = isLarge,
                onClick = onStopWatching,
                modifier = Modifier.testTag(ElementCallTestTags.stopWatching(tile.shareKey)),
            )
        }
    }
}

/** Lattice: who sees a share, opened from its eye (spec-watching §4). */
@Composable
internal fun ElementCallShareViewersSheet(state: ElementCallScreenState, viewers: ImmutableList<CallShareViewer>) {
    val dismiss = { state.eventSink(ElementCallScreenEvent.DismissShareViewers) }
    ElementCallSettingsModalSheet(onDismiss = dismiss, testTag = ElementCallTestTags.SHARE_VIEWERS_SHEET) {
        ElementCallShareViewersContent(viewers = viewers)
    }
}

/** "Watching", then the people, us first as "You", each older app with its line; empty, "No one is watching". */
@Composable
internal fun ElementCallShareViewersContent(viewers: ImmutableList<CallShareViewer>, modifier: Modifier = Modifier) {
    ElementCallSettingsPage(
        title = stringResource(R.string.element_call_watch_list_title),
        modifier = modifier,
    ) {
        ElementCallSettingsSection(title = null) {
            if (viewers.isEmpty()) {
                ElementCallSettingsPlainRow(stringResource(R.string.element_call_watch_none))
            }
            viewers.forEachIndexed { index, viewer ->
                if (index > 0) HorizontalDivider(color = ElementCallTheme.colors.borderControl, modifier = Modifier.padding(horizontal = 16.dp))
                ShareViewerRow(viewer)
            }
        }
    }
}

@Composable
private fun ShareViewerRow(viewer: CallShareViewer) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ElementCallAvatar(userId = viewer.userId, roomMember = viewer.roomMember, size = VIEWER_AVATAR)
        Column {
            Text(
                text = if (viewer.isYou) stringResource(R.string.element_call_you) else viewer.displayName,
                style = ElementCallTheme.typography.bodyLgMedium,
                color = ElementCallTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (viewer.isOlderApp) {
                Text(
                    text = stringResource(R.string.element_call_watch_older_app),
                    style = ElementCallTheme.typography.bodyMdRegular,
                    color = ElementCallTheme.colors.textSecondary,
                )
            }
        }
    }
}

private val COMPACT_AVATAR = 40.dp
private val COMPACT_AVATAR_MIN_HEIGHT = 150.dp
private val COMPACT_TEXT_MIN_HEIGHT = 76.dp
private val MEDIUM_AVATAR = 56.dp
private val MEDIUM_AVATAR_MIN_HEIGHT = 168.dp
private val LARGE_AVATAR_MIN_HEIGHT = 240.dp
private val VIEWER_AVATAR = 32.dp

// The sheet itself needs a real window, so its content is previewed instead, as the volume sheet's is.
@PreviewsDayNight
@Composable
internal fun ElementCallShareViewersContentPreview(
    @PreviewParameter(CallShareViewersImmutableListPreviewParam::class) viewers: ImmutableList<CallShareViewer>,
) = ElementCallPreview {
    ElementCallShareViewersContent(viewers = viewers, modifier = Modifier.background(ElementCallTheme.colors.bgSubtlePrimary))
}

/** Made-up people: us, two watching, one on an older app; and nobody. */
internal class CallShareViewersImmutableListPreviewParam : PreviewParameterProvider<ImmutableList<CallShareViewer>> {
    override val values: Sequence<ImmutableList<CallShareViewer>>
        get() = sequenceOf(
            persistentListOf(
                aShareViewer("@me:example.org", "Robin Vale", isYou = true),
                aShareViewer("@ines:example.org", "Inès Okafor"),
                aShareViewer("@marta:example.org", "Marta Lindqvist"),
                aShareViewer("@tomasz:example.org", "Tomasz Brenner", isOlderApp = true),
            ),
            persistentListOf(),
        )
}

internal fun aShareViewer(userId: String, name: String, isYou: Boolean = false, isOlderApp: Boolean = false) = CallShareViewer(
    userId = UserId(userId),
    roomMember = ElementCallRoomMember(userId = UserId(userId), displayName = name, avatarUrl = null),
    isYou = isYou,
    isOlderApp = isOlderApp,
)

@PreviewsDayNight
@Composable
internal fun ElementCallScreenWatchingPreview(@PreviewParameter(WatchingElementCallScreenStatePreviewParam::class) state: ElementCallScreenState) =
    ElementCallPreview {
        ElementCallScreen(state = state)
    }

/** Lattice: opt-in watching on the call screen, with made-up people. */
open class WatchingElementCallScreenStatePreviewParam : PreviewParameterProvider<ElementCallScreenState> {
    override val values: Sequence<ElementCallScreenState>
        get() = sequenceOf(
            // Ada shares and nobody here watches it: her avatar, "is streaming" and Watch stream; Marta watches it.
            anElementCallScreenState(
                memberCount = 4,
                participants = listOf(aLocalParticipant(), aRemoteSharingParticipant(), aCrowdParticipant(1), aCrowdParticipant(2)),
                videoFrames = mapOf(A_REMOTE_MEMBER_ID to emptyFlow()),
                roomMembers = WATCH_PREVIEW_MEMBERS,
                watchedShares = emptySet(),
                shareViewers = mapOf(A_REMOTE_MEMBER_ID to listOf(ElementCallShareViewer(aCrowdParticipant(1).userId, isOlderApp = false))),
            ),
            // Watched: the picture, three who see it, one on an older app, and Stop watching.
            anElementCallScreenState(
                memberCount = 4,
                participants = listOf(aLocalParticipant(), aRemoteSharingParticipant(), aCrowdParticipant(1), aCrowdParticipant(2)),
                videoFrames = mapOf("$A_REMOTE_MEMBER_ID#SCREEN_SHARE" to emptyFlow(), A_REMOTE_MEMBER_ID to emptyFlow()),
                roomMembers = WATCH_PREVIEW_MEMBERS,
                watchedShares = setOf(A_REMOTE_MEMBER_ID),
                shareViewers = mapOf(
                    A_REMOTE_MEMBER_ID to listOf(
                        ElementCallShareViewer(aLocalParticipant().userId, isOlderApp = false),
                        ElementCallShareViewer(aCrowdParticipant(1).userId, isOlderApp = false),
                        ElementCallShareViewer(aCrowdParticipant(2).userId, isOlderApp = true),
                    ),
                ),
            ),
            // We share: the banner counts who sees it.
            anElementCallScreenState(
                memberCount = 3,
                participants = listOf(aLocalParticipant(), aRemoteParticipant(), aCrowdParticipant(1)),
                videoFrames = mapOf(A_REMOTE_MEMBER_ID to emptyFlow()),
                roomMembers = WATCH_PREVIEW_MEMBERS,
                isScreenShareAvailable = true,
                isScreenSharing = true,
                watchedShares = emptySet(),
                shareViewers = mapOf(
                    A_LOCAL_MEMBER_ID to listOf(
                        ElementCallShareViewer(aRemoteParticipant().userId, isOlderApp = false),
                        ElementCallShareViewer(aCrowdParticipant(1).userId, isOlderApp = true),
                    ),
                ),
            ),
            // We share and nobody sees it yet: the banner says zero.
            anElementCallScreenState(
                memberCount = 3,
                participants = listOf(aLocalParticipant(), aRemoteParticipant(), aCrowdParticipant(1)),
                roomMembers = WATCH_PREVIEW_MEMBERS,
                isScreenShareAvailable = true,
                isScreenSharing = true,
                watchedShares = emptySet(),
            ),
            // The equal grid: a share not watched in a grid tile, the compact way.
            anElementCallScreenState(
                memberCount = 5,
                participants = listOf(aLocalParticipant(), aRemoteSharingParticipant()) + (1..3).map { aCrowdParticipant(it) },
                roomMembers = WATCH_PREVIEW_MEMBERS,
                stageLayout = ElementCallStageLayout.EQUAL_GRID,
                watchedShares = emptySet(),
                shareViewers = mapOf(A_REMOTE_MEMBER_ID to listOf(ElementCallShareViewer(aCrowdParticipant(3).userId, isOlderApp = false))),
            ),
        )
}

@PreviewsDayNight
@Composable
internal fun ElementCallScreenTwoSharesPreview(@PreviewParameter(TwoSharesElementCallScreenStatePreviewParam::class) state: ElementCallScreenState) =
    ElementCallPreview {
        ElementCallScreen(state = state)
    }

/** Lattice: one person sharing two screens at once (spec-multistream), with made-up people. */
open class TwoSharesElementCallScreenStatePreviewParam : PreviewParameterProvider<ElementCallScreenState> {
    override val values: Sequence<ElementCallScreenState>
        get() = sequenceOf(
            // Both of Ada's screens watched, side by side in the grid, each named for which it is and counting its own viewers.
            aTwoSharesState(
                watchedShares = setOf(A_REMOTE_MEMBER_ID, "$A_REMOTE_MEMBER_ID#2"),
                shareViewers = mapOf(
                    A_REMOTE_MEMBER_ID to listOf(
                        ElementCallShareViewer(aLocalParticipant().userId, isOlderApp = false),
                        ElementCallShareViewer(aCrowdParticipant(1).userId, isOlderApp = false),
                        ElementCallShareViewer(aCrowdParticipant(2).userId, isOlderApp = true),
                    ),
                    "$A_REMOTE_MEMBER_ID#2" to listOf(
                        ElementCallShareViewer(aLocalParticipant().userId, isOlderApp = false),
                        ElementCallShareViewer(aCrowdParticipant(2).userId, isOlderApp = true),
                    ),
                ),
            ),
            // The first watched, the second not: Watch stream on the second only.
            aTwoSharesState(
                watchedShares = setOf(A_REMOTE_MEMBER_ID),
                shareViewers = mapOf(
                    A_REMOTE_MEMBER_ID to listOf(ElementCallShareViewer(aLocalParticipant().userId, isOlderApp = false)),
                    "$A_REMOTE_MEMBER_ID#2" to listOf(ElementCallShareViewer(aCrowdParticipant(1).userId, isOlderApp = false)),
                ),
            ),
            // The automatic layout: the shares in the spotlight, the second not watched.
            aTwoSharesState(
                watchedShares = setOf(A_REMOTE_MEMBER_ID),
                shareViewers = mapOf(A_REMOTE_MEMBER_ID to listOf(ElementCallShareViewer(aLocalParticipant().userId, isOlderApp = false))),
                stageLayout = ElementCallStageLayout.AUTOMATIC,
            ),
        )

    private fun aTwoSharesState(
        watchedShares: Set<String>,
        shareViewers: Map<String, List<ElementCallShareViewer>>,
        stageLayout: ElementCallStageLayout = ElementCallStageLayout.EQUAL_GRID,
    ) = anElementCallScreenState(
        memberCount = 4,
        participants = listOf(aLocalParticipant(), aRemoteTwoSharesParticipant(), aCrowdParticipant(1), aCrowdParticipant(2)),
        // Ada's camera and the shares watched, as the presenter opens them: a share not watched has none.
        videoFrames = watchedShares.associate { key ->
            val share = screenShareTileOf(key)
            "${share.memberId}#${share.kind.videoStreamKind}" to emptyFlow<MatrixRtcVideoFrame>()
        } + (A_REMOTE_MEMBER_ID to emptyFlow()),
        roomMembers = WATCH_PREVIEW_MEMBERS,
        stageLayout = stageLayout,
        watchedShares = watchedShares,
        shareViewers = shareViewers,
    )
}

/** Made-up names for the watching previews. */
private val WATCH_PREVIEW_MEMBERS = listOf(
    aLocalParticipant().userId to "Robin Vale",
    aRemoteParticipant().userId to "Ada Moreau",
    aCrowdParticipant(1).userId to "Marta Lindqvist",
    aCrowdParticipant(2).userId to "Tomasz Brenner",
    aCrowdParticipant(3).userId to "Inès Okafor",
).associate { (userId, name) -> userId to ElementCallRoomMember(userId = userId, displayName = name, avatarUrl = null) }
