package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.R
import com.example.core.util.Formatters
import com.example.domain.model.DownloadCategory
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTask
import com.example.ui.components.EmptyStatePanel
import com.example.ui.theme.TelemetryLabelStyle
import java.io.File

@Composable
fun MediaScreen(
    allTasks: List<DownloadTask>,
    onShare: (DownloadTask) -> Unit,
    onDelete: (DownloadTask) -> Unit,
    onOpen: (DownloadTask) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val completed = remember(allTasks) {
        allTasks.filter { it.status == DownloadStatus.COMPLETED && File(it.destination).exists() }
    }
    val videos = remember(completed) { completed.filter { it.category == DownloadCategory.VIDEOS } }
    val audios = remember(completed) { completed.filter { it.category == DownloadCategory.MUSIC } }
    val images = remember(completed) { completed.filter { it.category == DownloadCategory.IMAGES } }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Videos, 1 = Audio, 2 = Images
    var playingTask by remember { mutableStateOf<DownloadTask?>(null) }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build()
    }

    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }

    fun startPlayback(task: DownloadTask) {
        playingTask = task
        val item = MediaItem.fromUri(Uri.fromFile(File(task.destination)))
        exoPlayer.setMediaItem(item)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    fun stopPlayback() {
        exoPlayer.stop()
        playingTask = null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("media_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.media_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text("${stringResource(R.string.media_videos)} (${videos.size})") }
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text("${stringResource(R.string.media_audio)} (${audios.size})") }
                )
                FilterChip(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    label = { Text("${stringResource(R.string.media_images)} (${images.size})") }
                )
            }

            // Inline Media3 ExoPlayer surface when playing local video or audio
            playingTask?.let { task ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${stringResource(R.string.media_now_playing)}: ${task.filename}",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { stopPlayback() }) {
                                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.media_stop))
                            }
                        }
                        if (task.category == DownloadCategory.VIDEOS) {
                            AndroidView(
                                factory = { ctx ->
                                    PlayerView(ctx).apply {
                                        player = exoPlayer
                                        useController = true
                                    }
                                },
                                update = { view -> view.player = exoPlayer },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        } else {
                            AndroidView(
                                factory = { ctx ->
                                    PlayerView(ctx).apply {
                                        player = exoPlayer
                                        useController = true
                                        controllerShowTimeoutMs = 0
                                    }
                                },
                                update = { view -> view.player = exoPlayer },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(88.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        }
                    }
                }
            }
        }

        when (selectedTab) {
            0 -> {
                if (videos.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.PlayCircle,
                        title = stringResource(R.string.media_empty_title),
                        body = stringResource(R.string.media_empty_body)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(videos, key = { it.id }) { task ->
                            MediaRowCard(
                                task = task,
                                isVideo = true,
                                onPlay = { startPlayback(task) },
                                onShare = { onShare(task) },
                                onDelete = { onDelete(task) }
                            )
                        }
                    }
                }
            }
            1 -> {
                if (audios.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.AudioFile,
                        title = stringResource(R.string.media_empty_title),
                        body = stringResource(R.string.media_empty_body)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(audios, key = { it.id }) { task ->
                            MediaRowCard(
                                task = task,
                                isVideo = false,
                                onPlay = { startPlayback(task) },
                                onShare = { onShare(task) },
                                onDelete = { onDelete(task) }
                            )
                        }
                    }
                }
            }
            else -> {
                if (images.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.PlayCircle,
                        title = stringResource(R.string.media_empty_title),
                        body = stringResource(R.string.media_empty_body)
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(140.dp),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(images, key = { it.id }) { task ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                                    .clickable { onOpen(task) }
                            ) {
                                AsyncImage(
                                    model = File(task.destination),
                                    contentDescription = task.filename,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaRowCard(
    task: DownloadTask,
    isVideo: Boolean,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var videoThumb by remember(task.destination) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var audioMeta by remember(task.destination) { mutableStateOf<com.example.media.AudioFileMetadata?>(null) }

    androidx.compose.runtime.LaunchedEffect(task.destination, isVideo) {
        val file = File(task.destination)
        if (file.exists()) {
            if (isVideo) {
                videoThumb = com.example.media.MediaMetadataExtractor.getVideoThumbnail(file)
            } else {
                audioMeta = com.example.media.MediaMetadataExtractor.getAudioMetadata(file)
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            .clickable { onPlay() }
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                val bmp = videoThumb
                if (isVideo && bmp != null) {
                    androidx.compose.foundation.Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = task.filename,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = if (isVideo) Icons.Outlined.Videocam else Icons.Outlined.AudioFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                val displayTitle = audioMeta?.title ?: task.filename
                Text(displayTitle, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val subtitle = if (!isVideo && audioMeta != null) {
                    val artist = audioMeta?.artist?.let { "$it · " }.orEmpty()
                    val dur = if ((audioMeta?.durationMs ?: 0L) > 0L) {
                        "${Formatters.formatDurationMs(audioMeta!!.durationMs)} · "
                    } else ""
                    val kbps = if ((audioMeta?.bitrateBps ?: 0L) > 0L) {
                        "${audioMeta!!.bitrateBps / 1000} kbps"
                    } else Formatters.formatBytes(task.totalBytes)
                    "$artist$dur$kbps"
                } else {
                    "${Formatters.formatBytes(task.totalBytes)} · ${task.mimeType}"
                }
                Text(
                    text = subtitle,
                    style = TelemetryLabelStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onPlay) {
                Icon(Icons.Outlined.PlayArrow, contentDescription = stringResource(R.string.action_open))
            }
            IconButton(onClick = onShare) {
                Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.action_share))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.action_delete))
            }
        }
    }
}

