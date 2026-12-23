package com.example.ui.screens

import android.view.View
import android.view.WindowManager
import com.example.i18n.findActivity
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.R
import com.example.media.OfflineVideoManager
import com.example.media.VaultDownloadInfo
import com.example.media.VaultDownloadStatus
import com.example.model.Course
import com.example.model.Lecture
import com.example.model.LectureProgress
import com.example.security.DeviceSecurityReport
import com.example.ui.components.CourseBadgeChip
import com.example.ui.components.OfflinePlaybackNoticeCard
import com.example.ui.components.formatDuration
import com.example.ui.theme.PureWhite
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@OptIn(UnstableApi::class)
@Composable
fun LecturePlayerScreen(
    course: Course?,
    lecture: Lecture?,
    allLectures: List<Lecture>,
    userId: String,
    watermarkText: String,
    securityReport: DeviceSecurityReport,
    initialProgress: LectureProgress?,
    downloadInfo: VaultDownloadInfo?,
    videoManager: OfflineVideoManager,
    onBack: () -> Unit,
    onSaveProgress: (Course, Lecture, Long, Boolean) -> Unit,
    onToggleComplete: (Course, Lecture, Boolean) -> Unit,
    onDownloadOffline: (Course, Lecture) -> Unit,
    onSelectNextLecture: (Lecture) -> Unit,
    onReportDuration: (Course, Lecture, Long) -> Unit = { _, _, _ -> },
) {
    val context = LocalContext.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    // Keep FLAG_SECURE enabled while watching lessons to prevent screenshots and screen recording
    DisposableEffect(context) {
        val window = context.findActivity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    if (course == null || lecture == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    if (!lecture.isVideo) {
        // Text / exercise lesson: no player, no duration.
        var textCompleted by remember(lecture.id, initialProgress?.completed) {
            mutableStateOf(initialProgress?.completed == true)
        }
        val nextTextLecture = allLectures.let { list ->
            val idx = list.indexOfFirst { it.id == lecture.id }
            if (idx in 0 until list.lastIndex) list[idx + 1] else null
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("player_back_button")) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back_to_course)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(lecture.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(lecture.parsedContentType.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (lecture.coverUrl.isNotBlank()) {
                    item {
                        AsyncImage(
                            model = lecture.coverUrl,
                            contentDescription = lecture.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(MaterialTheme.shapes.large)
                        )
                    }
                }
                if (lecture.summary.isNotBlank()) {
                    item {
                        Text(
                            lecture.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                item {
                    Text(lecture.textBody, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Button(
                onClick = {
                    textCompleted = !textCompleted
                    onToggleComplete(course, lecture, textCompleted)
                },
                modifier = Modifier.fillMaxWidth().testTag("text_lesson_complete")
            ) {
                Text(
                    stringResource(
                        if (textCompleted) R.string.action_completed else R.string.action_mark_done
                    )
                )
            }
            if (nextTextLecture != null) {
                OutlinedButton(
                    onClick = { onSelectNextLecture(nextTextLecture) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.cd_next_lesson))
                }
            }
        }
        return
    }

    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var isCompleted by remember(lecture.id, initialProgress?.completed) {
        mutableStateOf(initialProgress?.completed == true)
    }

    // Periodically shift watermark anchor across screen corners during playback
    var watermarkCornerIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(lecture.id) {
        while (isActive) {
            delay(9000L)
            watermarkCornerIndex = (watermarkCornerIndex + 1) % 6
        }
    }

    val isPlaybackBlocked = securityReport.shouldBlockPlayback
    val isOfflineReady = downloadInfo?.status == VaultDownloadStatus.COMPLETED &&
        videoManager.isVaultReadyForUser(lecture.id, userId)
    val unreachableFallback = stringResource(R.string.player_video_unreachable)

    val exoPlayer = remember(lecture.id, isPlaybackBlocked) {
        if (isPlaybackBlocked) {
            null
        } else {
            val mediaSourceFactory = DefaultMediaSourceFactory(context)
                .setDataSourceFactory(videoManager.playbackDataSourceFactory)

            ExoPlayer.Builder(context)
                .setMediaSourceFactory(mediaSourceFactory)
                .build().apply {
                    val mediaItem = videoManager.buildMediaItem(
                        lecture = lecture,
                        userId = userId,
                        forOffline = isOfflineReady
                    )
                    setMediaItem(mediaItem)
                    val resumeMs = ((initialProgress?.positionSec ?: 0L) * 1000L)
                        .coerceAtLeast(0L)
                    if (resumeMs > 2000L && resumeMs < (lecture.durationSec * 1000L - 3000L)) {
                        seekTo(resumeMs)
                    }
                    prepare()
                    playWhenReady = true
                }
        }
    }

    LaunchedEffect(exoPlayer, playbackSpeed) {
        exoPlayer?.setPlaybackSpeed(playbackSpeed)
    }

    DisposableEffect(exoPlayer, lecture.id, unreachableFallback) {
        val player = exoPlayer
        if (player == null) {
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    playerError = unreachableFallback
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        val durSec = (player.duration / 1000L).takeIf { it > 0 }
                        if (durSec != null) onReportDuration(course, lecture, durSec)
                    }
                    if (playbackState == Player.STATE_ENDED) {
                        isCompleted = true
                        onSaveProgress(course, lecture, lecture.durationSec, true)
                    }
                }
            }
            player.addListener(listener)
            onDispose {
                val posSec = (player.currentPosition / 1000L).coerceAtLeast(0L)
                val durSec = (player.duration / 1000L).takeIf { it > 0 } ?: lecture.durationSec
                val autoDone = isCompleted || (durSec > 0 && posSec >= (durSec * 0.9f).toLong())
                onSaveProgress(course, lecture, posSec, autoDone)
                player.removeListener(listener)
                player.release()
            }
        }
    }

    // Periodic live progress checkpoint every 5 seconds
    LaunchedEffect(exoPlayer, lecture.id) {
        val player = exoPlayer ?: return@LaunchedEffect
        while (isActive) {
            delay(5000L)
            if (player.isPlaying) {
                val posSec = (player.currentPosition / 1000L).coerceAtLeast(0L)
                val durSec = (player.duration / 1000L).takeIf { it > 0 } ?: lecture.durationSec
                val autoDone = isCompleted || (durSec > 0 && posSec >= (durSec * 0.9f).toLong())
                if (autoDone && !isCompleted) isCompleted = true
                onSaveProgress(course, lecture, posSec, autoDone)
            }
        }
    }

    val nextLecture = remember(allLectures, lecture.id) {
        val idx = allLectures.indexOfFirst { it.id == lecture.id }
        if (idx in 0 until allLectures.lastIndex) allLectures[idx + 1] else null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("player_back_button")) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back_to_course)
                )
            }
            if (lecture.coverUrl.isNotBlank()) {
                AsyncImage(
                    model = lecture.coverUrl,
                    contentDescription = lecture.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 56.dp, height = 40.dp)
                        .clip(MaterialTheme.shapes.small)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = lecture.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = course.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            CourseBadgeChip(
                label = if (isOfflineReady) {
                    stringResource(R.string.badge_offline_ready)
                } else {
                    stringResource(R.string.app_name)
                }
            )
        }

        // Video Player Surface (16:9) — keep PlayerView scrubber LTR regardless of RTL locale
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(MaterialTheme.colorScheme.scrim)
        ) {
            if (isPlaybackBlocked || exoPlayer == null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                        .testTag("player_security_blocked"),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.GppBad,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(
                            if (securityReport.isRooted) R.string.security_root_detected_title
                            else R.string.security_emulator_blocked_title
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = PureWhite,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(
                            if (securityReport.isRooted) R.string.security_root_detected_body
                            else R.string.security_emulator_blocked_body
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = PureWhite.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            layoutDirection = View.LAYOUT_DIRECTION_LTR
                            player = exoPlayer
                            useController = true
                            keepScreenOn = true
                            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        }
                    },
                    update = { view ->
                        view.layoutDirection = View.LAYOUT_DIRECTION_LTR
                        if (view.player !== exoPlayer) {
                            view.player = exoPlayer
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Dynamic moving semi-transparent student identity watermark
                val watermarkAlignment = when (watermarkCornerIndex) {
                    0 -> Alignment.TopStart
                    1 -> Alignment.TopEnd
                    2 -> Alignment.CenterEnd
                    3 -> Alignment.BottomEnd
                    4 -> Alignment.BottomStart
                    else -> Alignment.CenterStart
                }
                val watermarkDesc = stringResource(R.string.player_watermark_desc)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.34f),
                    modifier = Modifier
                        .align(watermarkAlignment)
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                        .semantics { contentDescription = watermarkDesc }
                        .testTag("player_watermark")
                ) {
                    Text(
                        text = watermarkText,
                        style = MaterialTheme.typography.labelSmall,
                        color = PureWhite.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            playerError?.let { err ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(12.dp),
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        if (securityReport.isEmulator && !isPlaybackBlocked) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("player_emulator_debug_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.security_emulator_debug_notice),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            val next = !isCompleted
                            isCompleted = next
                            onToggleComplete(course, lecture, next)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("player_mark_complete")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(
                                if (isCompleted) R.string.action_completed else R.string.action_mark_done
                            )
                        )
                    }

                    if (lecture.allowOfflineVault) {
                        OutlinedButton(
                            onClick = {
                                if (!isOfflineReady &&
                                    downloadInfo?.status != VaultDownloadStatus.DOWNLOADING
                                ) {
                                    onDownloadOffline(course, lecture)
                                }
                            },
                            enabled = !isPlaybackBlocked &&
                                !isOfflineReady &&
                                downloadInfo?.status != VaultDownloadStatus.DOWNLOADING,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("player_vault_download")
                        ) {
                            Icon(
                                imageVector = if (isOfflineReady) Icons.Default.CloudDone else Icons.Default.DownloadForOffline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when {
                                    isOfflineReady -> stringResource(R.string.action_saved_offline)
                                    downloadInfo?.status == VaultDownloadStatus.DOWNLOADING ->
                                        stringResource(R.string.offline_status_saving, downloadInfo.percentDownloaded.toInt())
                                    else -> stringResource(R.string.action_save_offline)
                                }
                            )
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.playback_speed_label), style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)) { speed ->
                            FilterChip(
                                selected = playbackSpeed == speed,
                                onClick = { playbackSpeed = speed },
                                enabled = !isPlaybackBlocked,
                                label = { Text(stringResource(R.string.speed_multiplier, speed.toString())) },
                                modifier = Modifier.testTag("speed_chip_$speed")
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.PlayCircleOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(
                                    R.string.drm_duration_summary,
                                    stringResource(lecture.parsedDrmScheme.labelRes),
                                    formatDuration(lecture.durationSec)
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.EnhancedEncryption,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stringResource(R.string.security_aes_active),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(lecture.moduleTitle, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = lecture.summary.ifBlank { stringResource(R.string.lesson_default_summary) },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item { OfflinePlaybackNoticeCard() }

            if (nextLecture != null) {
                item {
                    Surface(
                        onClick = { onSelectNextLecture(nextLecture) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("player_next_lecture")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                Icons.Default.SkipNext,
                                contentDescription = stringResource(R.string.cd_next_lesson),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.graphicsLayer {
                                    if (isRtl) scaleX = -1f
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.up_next_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(nextLecture.title, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
