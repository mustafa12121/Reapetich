package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.media.VaultDownloadInfo
import com.example.media.VaultDownloadStatus
import com.example.model.Course
import com.example.model.PublicProfile
import com.example.model.CourseOrder
import com.example.model.Enrollment
import com.example.model.LectureProgress
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.ui.components.CourseCatalogCard
import com.example.ui.components.OfflinePlaybackNoticeCard
import com.example.ui.components.formatBytes
import com.example.ui.components.formatDuration
import com.example.ui.components.formatPriceSdg
import com.example.ui.components.localizedCategoryLabel
import coil.compose.AsyncImage

private const val CATEGORY_ALL_KEY = "__all__"

@Composable
fun StudentExploreScreen(
    coursesState: UiState<List<Course>>,
    enrollmentsState: UiState<List<Enrollment>>,
    userAccount: UserAccount?,
    isWideLayout: Boolean,
    onOpenCourse: (String) -> Unit,
    publicProfiles: List<PublicProfile> = emptyList(),
    onOpenTrainer: (String) -> Unit = {},
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(CATEGORY_ALL_KEY) }

    val enrollmentsMap = remember(enrollmentsState) {
        (enrollmentsState as? UiState.Success)?.data?.associateBy { it.courseId } ?: emptyMap()
    }
    val latestEnrollment = remember(enrollmentsState) {
        (enrollmentsState as? UiState.Success)?.data?.firstOrNull()
    }

    when (coursesState) {
        is UiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = coursesState.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
        is UiState.Success -> {
            val allCourses = coursesState.data
            val categories = remember(allCourses) {
                listOf(CATEGORY_ALL_KEY) + allCourses.map { it.category }.distinct().sorted()
            }
            val filtered = remember(allCourses, searchQuery, selectedCategory) {
                allCourses.filter { c ->
                    val matchesCat = selectedCategory == CATEGORY_ALL_KEY || c.category == selectedCategory
                    val q = searchQuery.trim()
                    val matchesQuery = q.isBlank() ||
                        c.title.contains(q, ignoreCase = true) ||
                        c.subtitle.contains(q, ignoreCase = true) ||
                        c.instructorName.contains(q, ignoreCase = true)
                    matchesCat && matchesQuery
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(if (isWideLayout) 2 else 1),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.home_greeting,
                                    userAccount?.displayName?.ifBlank { null }
                                        ?: stringResource(R.string.account_default_name)
                                ),
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.weight(1f)
                            )
                            val supportContext = LocalContext.current
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .testTag("whatsapp_support_button")
                                    .clickable {
                                    try {
                                        supportContext.startActivity(
                                            android.content.Intent(
                                                android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse("https://wa.me/249998338166")
                                            )
                                        )
                                    } catch (e: Exception) {
                                        // No browser/WhatsApp available; ignore.
                                    }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Chat,
                                        contentDescription = stringResource(R.string.action_whatsapp_support),
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.action_whatsapp_support),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(stringResource(R.string.search_courses_hint)) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_courses_input")
                        )

                        // Trainers derived from published courses,
                        // keyed by instructorId; tap opens trainer page.
                        val profilesById = remember(publicProfiles) {
                            publicProfiles.associateBy { it.uid.ifBlank { it.id } }
                        }
                        val trainers = allCourses
                            .filter { it.instructorId.isNotBlank() }
                            .distinctBy { it.instructorId }
                            .map { course ->
                                val profile = profilesById[course.instructorId]
                                Triple(
                                    course.instructorId,
                                    profile?.displayName?.ifBlank { null } ?: course.instructorName,
                                    profile?.photoUrl?.takeIf { it.isNotBlank() }
                                )
                            }
                            .filter { it.second.isNotBlank() }
                        if (trainers.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.home_trainers_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(trainers, key = { it.first }) { (trainerId, trainerName, trainerPhoto) ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .testTag("trainer_$trainerId")
                                            .clickable { onOpenTrainer(trainerId) }
                                            .padding(vertical = 4.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier.size(60.dp)
                                        ) {
                                            if (trainerPhoto != null) {
                                                AsyncImage(
                                                    model = trainerPhoto,
                                                    contentDescription = trainerName,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .size(60.dp)
                                                        .clip(CircleShape)
                                                )
                                            } else {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = trainerName.take(1).uppercase(),
                                                        style = MaterialTheme.typography.titleLarge,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = trainerName,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(categories) { cat ->
                                val chipLabel = if (cat == CATEGORY_ALL_KEY) {
                                    stringResource(R.string.category_all)
                                } else {
                                    localizedCategoryLabel(cat)
                                }
                                val chipTag = if (cat == CATEGORY_ALL_KEY) "All" else cat
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(chipLabel) },
                                    modifier = Modifier.testTag("category_chip_$chipTag")
                                )
                            }
                        }

                        if (latestEnrollment != null) {
                            val enrolledCourse = allCourses.firstOrNull { it.id == latestEnrollment.courseId }
                            if (enrolledCourse != null) {
                                Card(
                                    onClick = { onOpenCourse(enrolledCourse.id) },
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                    ),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("continue_learning_card")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = stringResource(R.string.continue_welcome_title),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = enrolledCourse.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            LinearProgressIndicator(
                                                progress = { (latestEnrollment.progressPercent / 100f).coerceIn(0f, 1f) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(50)),
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                            Text(
                                                text = stringResource(
                                                    R.string.continue_lessons_progress,
                                                    latestEnrollment.completedLecturesCount,
                                                    latestEnrollment.totalLecturesCount,
                                                    latestEnrollment.progressPercent
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.PlayArrow,
                                                    contentDescription = stringResource(R.string.cd_resume_course),
                                                    tint = MaterialTheme.colorScheme.onPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Keyboard,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(42.dp)
                                )
                                Text(
                                    text = stringResource(R.string.empty_courses_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = stringResource(R.string.empty_courses_body),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = stringResource(R.string.home_recommended_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    items(filtered, key = { it.id }) { course ->
                        CourseCatalogCard(
                            course = course,
                            enrollment = enrollmentsMap[course.id],
                            onClick = { onOpenCourse(course.id) },
                            onOpenTrainer = onOpenTrainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MyLearningScreen(
    coursesState: UiState<List<Course>>,
    enrollmentsState: UiState<List<Enrollment>>,
    myOrdersState: UiState<List<CourseOrder>> = UiState.Success(emptyList()),
    lectureProgressState: UiState<List<LectureProgress>>,
    vaultDownloads: Map<String, VaultDownloadInfo>,
    totalOfflineBytes: Long,
    onOpenCourse: (String) -> Unit,
    onRemoveOffline: (courseId: String, lectureId: String) -> Unit,
    onOpenTrainer: (String) -> Unit = {},
    initialTab: Int = 0,
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    val coursesMap = remember(coursesState) {
        (coursesState as? UiState.Success)?.data?.associateBy { it.id } ?: emptyMap()
    }
    val enrollments = (enrollmentsState as? UiState.Success)?.data ?: emptyList()
    // Live: status changes by admin/orders manager appear here at once.
    val myOrders = (myOrdersState as? UiState.Success)?.data ?: emptyList()
    val progressList = (lectureProgressState as? UiState.Success)?.data ?: emptyList()

    val offlineItems = remember(progressList, vaultDownloads) {
        val activeOrCompletedIds = vaultDownloads.filterValues {
            it.status == VaultDownloadStatus.COMPLETED ||
                it.status == VaultDownloadStatus.DOWNLOADING ||
                it.status == VaultDownloadStatus.QUEUED
        }.keys
        val progressByLec = progressList.associateBy { it.lectureId }
        (activeOrCompletedIds + progressList.filter { it.offlineDownloaded }.map { it.lectureId })
            .distinct()
            .mapNotNull { lecId ->
                val dl = vaultDownloads[lecId]
                val prog = progressByLec[lecId]
                if (dl != null || prog?.offlineDownloaded == true) {
                    Triple(lecId, dl, prog)
                } else null
            }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            val tabLabels = listOf(
                stringResource(R.string.tab_enrolled_count, enrollments.size),
                stringResource(R.string.tab_my_orders_count, myOrders.size),
                stringResource(R.string.tab_offline_count, offlineItems.size)
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                tabLabels.forEachIndexed { idx, label ->
                    SegmentedButton(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = tabLabels.size),
                        modifier = Modifier.testTag("vault_tab_$idx")
                    ) {
                        Text(label)
                    }
                }
            }
        }

        if (selectedTab == 0) {
            if (enrollments.isEmpty()) {
                item {
                    EmptyPracticePlaceholder(
                        title = stringResource(R.string.empty_enrolled_title),
                        subtitle = stringResource(R.string.empty_enrolled_body)
                    )
                }
            } else {
                items(enrollments, key = { it.courseId }) { enrollment ->
                    val course = coursesMap[enrollment.courseId]
                    if (course != null) {
                        CourseCatalogCard(
                            course = course,
                            enrollment = enrollment,
                            onClick = { onOpenCourse(course.id) },
                            onOpenTrainer = onOpenTrainer
                        )
                    } else {
                        Card(
                            onClick = { onOpenCourse(enrollment.courseId) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(enrollment.courseTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(R.string.course_percent_completed, enrollment.progressPercent),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }
            }
        } else if (selectedTab == 1) {
            if (myOrders.isEmpty()) {
                item {
                    EmptyPracticePlaceholder(
                        title = stringResource(R.string.empty_my_orders_title),
                        subtitle = stringResource(R.string.empty_my_orders_body)
                    )
                }
            } else {
                items(myOrders, key = { it.id }) { order ->
                    MyOrderCard(order = order, onClick = { onOpenCourse(order.courseId) })
                }
            }
        } else {
            item {
                OfflinePlaybackNoticeCard()
            }
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.offline_storage_used),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = formatBytes(totalOfflineBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
            if (offlineItems.isEmpty()) {
                item {
                    EmptyPracticePlaceholder(
                        title = stringResource(R.string.empty_offline_title),
                        subtitle = stringResource(R.string.empty_offline_body)
                    )
                }
            } else {
                items(offlineItems, key = { it.first }) { (lectureId, dlInfo, prog) ->
                    val courseTitle = prog?.courseId?.let { coursesMap[it]?.title }
                        ?: stringResource(R.string.offline_fallback_course)
                    Card(
                        onClick = { prog?.courseId?.let(onOpenCourse) },
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_item_$lectureId")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.OfflinePin,
                                contentDescription = stringResource(R.string.cd_offline_ready_lesson),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = courseTitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = stringResource(R.string.offline_lesson_label, lectureId.take(24)),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                val statusText = when (dlInfo?.status) {
                                    VaultDownloadStatus.DOWNLOADING ->
                                        stringResource(R.string.offline_status_saving, dlInfo.percentDownloaded.toInt())
                                    VaultDownloadStatus.QUEUED ->
                                        stringResource(R.string.offline_status_preparing)
                                    VaultDownloadStatus.FAILED ->
                                        stringResource(R.string.offline_status_paused)
                                    else ->
                                        stringResource(
                                            R.string.offline_status_ready,
                                            formatBytes(dlInfo?.bytesDownloaded ?: 0L)
                                        )
                                }
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                if (prog != null && prog.durationSec > 0) {
                                    Text(
                                        text = stringResource(
                                            R.string.offline_watched_ratio,
                                            formatDuration(prog.positionSec),
                                            formatDuration(prog.durationSec)
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    onRemoveOffline(prog?.courseId ?: "", lectureId)
                                },
                                modifier = Modifier.testTag("delete_vault_$lectureId")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = stringResource(R.string.cd_remove_offline_lesson),
                                    tint = MaterialTheme.colorScheme.error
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
private fun EmptyPracticePlaceholder(title: String, subtitle: String) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}


@Composable
private fun MyOrderCard(order: CourseOrder, onClick: () -> Unit) {
    val statusColors = com.example.ui.components.orderStatusColors(order.parsedStatus)
    val dateText = (order.createdAt)?.let {
        java.text.DateFormat.getDateTimeInstance(
            java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT
        ).format(java.util.Date(it.seconds * 1000L))
    } ?: ""
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = statusColors.cardContainer),
        border = BorderStroke(1.5.dp, statusColors.border),
        modifier = Modifier.fillMaxWidth().testTag("my_order_${order.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    order.courseTitle,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = statusColors.chipContainer
                ) {
                    Text(
                        stringResource(order.parsedStatus.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColors.chipContent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                stringResource(
                    R.string.my_order_total_method,
                    formatPriceSdg(order.totalSdg),
                    stringResource(order.parsedPaymentMethod.labelRes),
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            if (dateText.isNotBlank()) {
                Text(
                    dateText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                stringResource(
                    when (order.parsedStatus) {
                        com.example.model.OrderStatus.APPROVED -> R.string.my_order_status_approved_hint
                        com.example.model.OrderStatus.PENDING_REVIEW -> R.string.my_order_status_pending_hint
                        com.example.model.OrderStatus.AWAITING_PAYMENT -> R.string.my_order_status_awaiting_hint
                        com.example.model.OrderStatus.REJECTED -> R.string.my_order_status_rejected_hint
                        com.example.model.OrderStatus.CANCELLED -> R.string.my_order_status_cancelled_hint
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
