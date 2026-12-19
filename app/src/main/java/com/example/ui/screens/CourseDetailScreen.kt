package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.media.VaultDownloadInfo
import com.example.media.VaultDownloadStatus
import com.example.model.Course
import com.example.model.Enrollment
import com.example.model.EnrollmentMode
import com.example.model.EnrollmentRequest
import com.example.model.EnrollmentRequestStatus
import com.example.model.Lecture
import com.example.model.LectureProgress
import com.example.model.UiState
import com.example.ui.components.CourseBadgeChip
import com.example.ui.components.OfflinePlaybackNoticeCard
import com.example.ui.components.courseCoverRes
import com.example.ui.components.formatDuration
import com.example.ui.components.localizedCategoryLabel
import com.example.ui.components.localizedLevelLabel
import com.example.ui.theme.PureWhite

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseDetailScreen(
    course: Course?,
    lecturesState: UiState<List<Lecture>>,
    enrollment: Enrollment?,
    enrollmentRequest: EnrollmentRequest?,
    progressMap: Map<String, LectureProgress>,
    vaultDownloads: Map<String, VaultDownloadInfo>,
    onBack: () -> Unit,
    onEnroll: (Course) -> Unit,
    onRequestJoin: (Course) -> Unit,
    onCancelJoinRequest: (Course) -> Unit,
    onPlayLecture: (Course, Lecture) -> Unit,
    onDownloadLecture: (Course, Lecture) -> Unit,
    onRemoveDownload: (Course, Lecture) -> Unit,
    onToggleComplete: (Course, Lecture, Boolean) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = { Text(course?.title ?: stringResource(R.string.course_details_title), maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("course_detail_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { innerPadding ->
        if (course == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val lectures = (lecturesState as? UiState.Success)?.data ?: emptyList()

        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .clip(MaterialTheme.shapes.large)
                ) {
                    AsyncImage(
                        model = courseCoverRes(course.coverKey),
                        contentDescription = course.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        MaterialTheme.colorScheme.scrim.copy(alpha = 0.78f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CourseBadgeChip(
                                label = stringResource(
                                    R.string.course_category_level,
                                    localizedCategoryLabel(course.category),
                                    localizedLevelLabel(course.level)
                                )
                            )
                            if (course.parsedEnrollmentMode == EnrollmentMode.APPROVAL) {
                                CourseBadgeChip(
                                    label = stringResource(R.string.badge_approval_required),
                                    accentColor = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }
                        Text(
                            text = course.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = PureWhite
                        )
                        Text(
                            text = stringResource(R.string.course_coach_meta, course.instructorName, course.lectureCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.9f)
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = course.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (enrollment != null) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        stringResource(R.string.course_progress_label),
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        stringResource(
                                            R.string.course_progress_ratio,
                                            enrollment.progressPercent,
                                            enrollment.completedLecturesCount,
                                            enrollment.totalLecturesCount
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { (enrollment.progressPercent / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(50)),
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }

                    val requiresApproval = course.parsedEnrollmentMode == EnrollmentMode.APPROVAL
                    val lessonsLocked = requiresApproval && enrollment == null
                    val targetLecture = lectures.firstOrNull { it.id == enrollment?.lastLectureId }
                        ?: lectures.firstOrNull()

                    when {
                        enrollment != null -> {
                            Button(
                                onClick = {
                                    if (targetLecture != null) {
                                        onPlayLecture(course, targetLecture)
                                    }
                                },
                                enabled = targetLecture != null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("course_primary_cta")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (enrollment.lastLectureId != null) {
                                        stringResource(R.string.cta_continue_practice)
                                    } else {
                                        stringResource(R.string.cta_start_first_lesson)
                                    }
                                )
                            }
                        }

                        !requiresApproval -> {
                            Button(
                                onClick = { onEnroll(course) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("course_primary_cta")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.cta_join_course))
                            }
                        }

                        enrollmentRequest?.parsedStatus == EnrollmentRequestStatus.PENDING -> {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.HourglassTop,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary
                                    )
                                    Text(
                                        text = stringResource(R.string.approval_pending_notice),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { onCancelJoinRequest(course) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("course_primary_cta")
                            ) {
                                Text(stringResource(R.string.cta_cancel_request))
                            }
                        }

                        enrollmentRequest?.parsedStatus == EnrollmentRequestStatus.REJECTED -> {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(R.string.approval_rejected_notice),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                            Button(
                                onClick = { onRequestJoin(course) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("course_primary_cta")
                            ) {
                                Icon(Icons.Default.Lock, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.cta_request_again))
                            }
                        }

                        enrollmentRequest?.parsedStatus == EnrollmentRequestStatus.APPROVED -> {
                            Button(
                                onClick = { onEnroll(course) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("course_primary_cta")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.cta_join_course))
                            }
                        }

                        else -> {
                            Button(
                                onClick = { onRequestJoin(course) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("course_primary_cta")
                            ) {
                                Icon(Icons.Default.Lock, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.cta_request_join))
                            }
                        }
                    }

                    if (lessonsLocked) {
                        Text(
                            text = stringResource(R.string.approval_locked_lessons),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item { OfflinePlaybackNoticeCard() }

            item {
                Text(
                    text = stringResource(R.string.lessons_header_count, lectures.size),
                    style = MaterialTheme.typography.titleLarge
                )
            }

            val lessonsLocked = course.parsedEnrollmentMode == EnrollmentMode.APPROVAL && enrollment == null

            when (lecturesState) {
                is UiState.Loading -> {
                    item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Text(
                            text = lecturesState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                is UiState.Success -> {
                    if (lectures.isEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.lessons_preparing),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(lectures, key = { it.id }) { lecture ->
                            val prog = progressMap[lecture.id]
                            val dlInfo = vaultDownloads[lecture.id]
                            LectureRowCard(
                                lecture = lecture,
                                locked = lessonsLocked,
                                progress = prog,
                                downloadInfo = dlInfo,
                                onPlay = { onPlayLecture(course, lecture) },
                                onDownload = { onDownloadLecture(course, lecture) },
                                onRemoveDownload = { onRemoveDownload(course, lecture) },
                                onToggleComplete = { completed -> onToggleComplete(course, lecture, completed) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LectureRowCard(
    lecture: Lecture,
    locked: Boolean,
    progress: LectureProgress?,
    downloadInfo: VaultDownloadInfo?,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    onToggleComplete: (Boolean) -> Unit,
) {
    val isCompleted = progress?.completed == true
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (locked) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lecture_card_${lecture.id}")
            .clickable(enabled = !locked, onClick = onPlay)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (locked) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = stringResource(R.string.cd_lesson_locked),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    IconButton(
                        onClick = { onToggleComplete(!isCompleted) },
                        modifier = Modifier.testTag("toggle_complete_${lecture.id}")
                    ) {
                        Icon(
                            imageVector = if (isCompleted) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                            contentDescription = stringResource(
                                if (isCompleted) R.string.cd_completed else R.string.cd_mark_completed
                            ),
                            tint = if (isCompleted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = lecture.moduleTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (locked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = lecture.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (locked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayCircleOutline,
                            contentDescription = null,
                            tint = if (locked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(
                                R.string.drm_duration_summary,
                                stringResource(lecture.parsedDrmScheme.labelRes),
                                formatDuration(lecture.durationSec)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!locked && lecture.allowOfflineVault) {
                    when (downloadInfo?.status) {
                        VaultDownloadStatus.DOWNLOADING, VaultDownloadStatus.QUEUED -> {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(48.dp)
                            ) {
                                CircularProgressIndicator(
                                    progress = { (downloadInfo.percentDownloaded / 100f).coerceIn(0.05f, 1f) },
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 3.dp
                                )
                            }
                        }
                        VaultDownloadStatus.COMPLETED -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.CloudDone,
                                    contentDescription = stringResource(R.string.cd_saved_offline),
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                IconButton(
                                    onClick = onRemoveDownload,
                                    modifier = Modifier.testTag("remove_vault_${lecture.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = stringResource(R.string.cd_remove_offline_lesson),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                        else -> {
                            IconButton(
                                onClick = onDownload,
                                modifier = Modifier.testTag("download_vault_${lecture.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DownloadForOffline,
                                    contentDescription = stringResource(R.string.cd_save_offline),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            if (!locked && progress != null && progress.positionSec > 0 && lecture.durationSec > 0) {
                val pct = (progress.positionSec.toFloat() / lecture.durationSec.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { pct },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
