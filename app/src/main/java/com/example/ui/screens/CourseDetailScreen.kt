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
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WorkspacePremium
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.media.VaultDownloadInfo
import com.example.media.VaultDownloadStatus
import com.example.model.Course
import com.example.model.CourseRating
import com.example.model.Enrollment
import com.example.model.EnrollmentMode
import com.example.model.EnrollmentRequest
import com.example.model.EnrollmentRequestStatus
import com.example.model.Lecture
import com.example.model.LectureProgress
import com.example.model.UiState
import com.example.ui.components.CourseBadgeChip
import com.example.ui.components.OfflinePlaybackNoticeCard
import com.example.ui.components.courseCoverModel
import com.example.ui.components.CoursePriceText
import com.example.ui.components.formatPriceSdg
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
    onCheckout: (Course) -> Unit = {},
    onOpenTrainer: (String) -> Unit = {},
    currentUserId: String = "",
    myRating: CourseRating? = null,
    onRateCourse: (Course, Long) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    var isFavourite by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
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
                },
                actions = {
                    IconButton(
                        onClick = {
                            val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    android.content.Intent.EXTRA_TEXT,
                                    course?.title ?: ""
                                )
                            }
                            context.startActivity(
                                android.content.Intent.createChooser(shareIntent, null)
                            )
                        },
                        modifier = Modifier.testTag("course_detail_share")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = stringResource(R.string.cd_share_course))
                    }
                    IconButton(
                        onClick = { isFavourite = !isFavourite },
                        modifier = Modifier.testTag("course_detail_favourite")
                    ) {
                        Icon(
                            imageVector = if (isFavourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = stringResource(R.string.cd_favourite_course),
                            tint = if (isFavourite) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            )
        },
        bottomBar = {
            val detailCourse = course
            if (detailCourse != null && enrollment == null && !detailCourse.isFree) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.detail_price_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            CoursePriceText(
                                course = detailCourse,
                                newPriceStyle = MaterialTheme.typography.titleLarge
                            )
                        }
                        Button(
                            onClick = { onCheckout(detailCourse) },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("course_subscribe_cta")
                        ) {
                            Text(stringResource(R.string.cta_subscribe_now))
                        }
                    }
                }
            }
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
                        model = courseCoverModel(course),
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
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (course.englishTitle.isNotBlank() && course.englishTitle != course.title) {
                        Text(
                            text = course.englishTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (course.ratingCount > 0L) {
                                    stringResource(R.string.course_rating_summary, course.rating, course.ratingCount)
                                } else {
                                    stringResource(R.string.course_no_ratings)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.People,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(
                                        R.string.course_students_count,
                                        course.studentsCount.coerceAtLeast(0L)
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    // Item 44: tabs switch real sections below.
                    // Content / overview tabs
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        listOf(
                            stringResource(R.string.detail_tab_content),
                            stringResource(R.string.detail_tab_overview)
                        ).forEachIndexed { index, label ->
                            val selected = selectedTab == index
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { selectedTab = index }
                                    .testTag("detail_tab_$index")
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }
                    if (selectedTab == 1) {
                    // Instructor card — tap opens the trainer page.
                    Card(
                        onClick = {
                            if (course.instructorId.isNotBlank()) onOpenTrainer(course.instructorId)
                        },
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth().testTag("detail_trainer_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(52.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = course.instructorName.take(1).uppercase(),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = course.instructorName,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Verified,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.detail_instructor_role),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = stringResource(R.string.detail_instructor_profile),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    // Stats row: lectures, duration, certificate
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DetailStatCard(
                            label = stringResource(R.string.detail_stat_lectures, course.lectureCount),
                            modifier = Modifier.weight(1f)
                        )
                        if (course.totalDurationSec > 0L) {
                            DetailStatCard(
                                label = stringResource(
                                    R.string.detail_stat_duration,
                                    formatDuration(course.totalDurationSec)
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (course.certificateAvailable) {
                            DetailStatCard(
                                label = stringResource(R.string.detail_stat_certificate),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    // Overview stats: students, rating, category/level.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DetailStatCard(
                            label = stringResource(
                                R.string.course_students_count,
                                course.studentsCount.coerceAtLeast(0L)
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        DetailStatCard(
                            label = if (course.ratingCount > 0L) {
                                stringResource(R.string.course_rating_summary, course.rating, course.ratingCount)
                            } else {
                                stringResource(R.string.course_no_ratings)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        DetailStatCard(
                            label = stringResource(
                                R.string.course_category_level,
                                localizedCategoryLabel(course.category),
                                localizedLevelLabel(course.level)
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    }

                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Overview only: about/description.
                    if (selectedTab == 1) {
                        Text(
                            text = stringResource(R.string.detail_overview_about),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = course.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Content only: course progress.
                    if (selectedTab == 0 && enrollment != null) {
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

                    CoursePrimaryCta(
                        course = course,
                        enrollment = enrollment,
                        enrollmentRequest = enrollmentRequest,
                        lectures = lectures,
                        onEnroll = onEnroll,
                        onRequestJoin = onRequestJoin,
                        onCancelJoinRequest = onCancelJoinRequest,
                        onPlayLecture = onPlayLecture,
                        onCheckout = onCheckout
                    )
                }
            }

            // Overview only: rating card.
            if (selectedTab == 1) {
            item {
                CourseRatingCard(
                    course = course,
                    enrollment = enrollment,
                    lectures = lectures,
                    lecturesLoaded = lecturesState is UiState.Success,
                    progressMap = progressMap,
                    currentUserId = currentUserId,
                    myRating = myRating,
                    onRateCourse = onRateCourse
                )
            }

            }

            // Content only: offline notice + lessons list.
            if (selectedTab == 0) {
            item { OfflinePlaybackNoticeCard() }

            item {
                Text(
                    text = stringResource(R.string.lessons_header_count, lectures.size),
                    style = MaterialTheme.typography.titleLarge
                )
            }

            val lessonsLocked = (course.parsedEnrollmentMode == EnrollmentMode.APPROVAL || !course.isFree) &&
                enrollment == null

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
}

/**
 * Item 44: primary join/start/subscribe action, shown on BOTH the
 * Content and Overview tabs so enrollment is always reachable.
 */
@Composable
private fun CoursePrimaryCta(
    course: Course,
    enrollment: Enrollment?,
    enrollmentRequest: EnrollmentRequest?,
    lectures: List<Lecture>,
    onEnroll: (Course) -> Unit,
    onRequestJoin: (Course) -> Unit,
    onCancelJoinRequest: (Course) -> Unit,
    onPlayLecture: (Course, Lecture) -> Unit,
    onCheckout: (Course) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val requiresApproval = course.parsedEnrollmentMode == EnrollmentMode.APPROVAL
    val isPaidCourse = !course.isFree
    val lessonsLocked = (requiresApproval || isPaidCourse) && enrollment == null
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

        isPaidCourse -> {
            // Sticky bottom bar carries price + subscribe; keep a
            // visible CTA here too for discoverability.
            Button(
                onClick = { onCheckout(course) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("course_primary_cta")
            ) {
                Icon(Icons.Default.WorkspacePremium, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.cta_subscribe_now) +
                        " • " + formatPriceSdg(course.discountedPriceSdg)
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

@Composable
private fun DetailStatCard(label: String, modifier: Modifier = Modifier) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 14.dp)
        )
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
                if (lecture.coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = lecture.coverUrl,
                        contentDescription = lecture.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 64.dp, height = 48.dp)
                            .clip(MaterialTheme.shapes.small)
                    )
                }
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
                            text = if (lecture.isVideo && lecture.durationSec > 0L) {
                                stringResource(
                                    R.string.drm_duration_summary,
                                    stringResource(lecture.parsedDrmScheme.labelRes),
                                    formatDuration(lecture.durationSec)
                                )
                            } else {
                                stringResource(lecture.parsedContentType.labelRes)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!locked && lecture.isVideo && lecture.allowOfflineVault) {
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

/**
 * Item 41: course rating. Activated only for an enrolled student who
 * completed every lecture; everyone else sees why it is locked. The
 * instructor cannot rate their own course. Submitting again changes
 * the student's existing rating (aggregate delta handled in repo).
 */
@Composable
private fun CourseRatingCard(
    course: Course,
    enrollment: Enrollment?,
    lectures: List<Lecture>,
    lecturesLoaded: Boolean,
    progressMap: Map<String, LectureProgress>,
    currentUserId: String,
    myRating: CourseRating?,
    onRateCourse: (Course, Long) -> Unit,
) {
    val progressCompletedCount = lectures.count { progressMap[it.id]?.completed == true }
    // Item 43: same criteria as repository/rules — enrollment
    // summary at 100% also activates rating (legacy progress docs).
    val summaryComplete = enrollment != null &&
        enrollment.totalLecturesCount > 0L &&
        enrollment.completedLecturesCount >= enrollment.totalLecturesCount &&
        enrollment.progressPercent >= 100L
    val completedCount = if (summaryComplete) lectures.size else progressCompletedCount
    val isOwnCourse = currentUserId.isNotBlank() && course.instructorId == currentUserId
    val courseCompleted = enrollment != null && lecturesLoaded &&
        lectures.isNotEmpty() && (summaryComplete || progressCompletedCount == lectures.size)
    var selectedStars by remember(course.id, myRating?.stars) {
        mutableIntStateOf((myRating?.stars ?: 0L).toInt())
    }
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth().testTag("course_rating_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.rating_title),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = if (course.ratingCount > 0L) {
                        stringResource(
                            R.string.course_rating_summary,
                            course.rating,
                            course.ratingCount
                        )
                    } else {
                        stringResource(R.string.course_no_ratings)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            when {
                isOwnCourse -> Text(
                    text = stringResource(R.string.rating_own_course),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                enrollment == null -> Text(
                    text = stringResource(R.string.rating_locked_not_enrolled),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                !courseCompleted -> Text(
                    text = stringResource(
                        R.string.rating_locked_incomplete,
                        completedCount,
                        lectures.size
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> {
                    if (myRating != null) {
                        Text(
                            text = stringResource(R.string.rating_your, myRating.stars),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (1..5).forEach { star ->
                            IconButton(
                                onClick = { selectedStars = star },
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("rating_star_$star")
                            ) {
                                Icon(
                                    imageVector = if (star <= selectedStars) {
                                        Icons.Default.Star
                                    } else {
                                        Icons.Default.StarBorder
                                    },
                                    contentDescription = stringResource(
                                        R.string.cd_rate_star,
                                        star
                                    ),
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                    }
                    Button(
                        onClick = { onRateCourse(course, selectedStars.toLong()) },
                        enabled = selectedStars in 1..5 &&
                            selectedStars.toLong() != (myRating?.stars ?: 0L),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("rating_submit")
                    ) {
                        Text(
                            stringResource(
                                if (myRating == null) R.string.rating_submit
                                else R.string.rating_update
                            )
                        )
                    }
                }
            }
        }
    }
}
