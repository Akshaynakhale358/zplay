package com.metrolist.android.ui.menu

import androidx.compose.runtime.Composable
import com.metrolist.shared.model.PodcastItem
import com.metrolist.shared.ui.menu.MediaDownloadState
import com.metrolist.shared.ui.menu.MediaMenuSheetContent
import com.metrolist.shared.ui.menu.podcastMediaMenuModel

@Composable
fun PodcastMenu(
    podcast: PodcastItem,
    onDismiss: () -> Unit,
    onPlay: (() -> Unit)? = null,
    onShuffle: (() -> Unit)? = null,
    onPlayOldestFirst: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
    onRemoveFromLibrary: (() -> Unit)? = null,
) {
    val pin = rememberSpeedDialToggle(podcast)
    val model =
        podcastMediaMenuModel(
            podcast = podcast,
            onDismiss = onDismiss,
            isPinned = pin.isPinned,
            onPlay = onPlay,
            onShuffle = onShuffle,
            onPlayOldestFirst = onPlayOldestFirst,
            onShare = onShare,
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onTogglePin = pin.toggle,
            pinMoves = pin.moves,
            onRemoveFromLibrary = onRemoveFromLibrary,
        )
    MediaMenuBottomSheet(model = model, onDismissRequest = onDismiss, canDismiss = { true }) {
        MediaMenuSheetContent(model)
    }
}
