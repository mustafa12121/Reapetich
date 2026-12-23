package com.example.ui.screens

import androidx.compose.material.icons.automirrored.filled.Send
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Announcement
import com.example.model.Course
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserRole
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun UpdatesScreen(
    announcementsState: UiState<List<Announcement>>,
    userAccount: UserAccount?,
    courses: List<Course>,
    hasSystemNotificationPermission: Boolean,
    onPermissionResult: (Boolean) -> Unit,
    notificationsEnabled: Boolean = true,
    onToggleNotifications: (Boolean) -> Unit,
    onPublishAnnouncement: (title: String, message: String, course: Course?, priority: String, audience: String) -> Unit,
) {
    var hasPermission by remember(hasSystemNotificationPermission) {
        mutableStateOf(hasSystemNotificationPermission)
    }
    var showBroadcastDialog by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            hasPermission = granted
            onPermissionResult(granted)
        }
    )

    val canBroadcast = userAccount?.parsedRole == UserRole.ADMIN ||
        userAccount?.parsedRole == UserRole.INSTRUCTOR

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    stringResource(R.string.updates_alerts_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    stringResource(R.string.updates_alerts_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = notificationsEnabled,
                            onCheckedChange = onToggleNotifications,
                            modifier = Modifier.testTag("notifications_toggle")
                        )
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPermission) {
                        OutlinedButton(
                            onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("grant_notification_permission_btn")
                        ) {
                            Text(stringResource(R.string.action_enable_phone_notifications))
                        }
                    }

                    if (canBroadcast) {
                        Button(
                            onClick = { showBroadcastDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("open_broadcast_dialog_btn")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.action_send_course_update))
                        }
                    }
                }
            }
        }

        when (announcementsState) {
            is UiState.Loading -> {
                item {
                    CircularProgressIndicator(modifier = Modifier.padding(24.dp))
                }
            }
            is UiState.Error -> {
                item {
                    Text(announcementsState.message, color = MaterialTheme.colorScheme.error)
                }
            }
            is UiState.Success -> {
                val itemsList = announcementsState.data
                if (itemsList.isEmpty()) {
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(stringResource(R.string.empty_updates_title), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(R.string.empty_updates_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(itemsList, key = { it.id }) { ann ->
                        AnnouncementCard(ann)
                    }
                }
            }
        }
    }

    if (showBroadcastDialog) {
        BroadcastUpdateDialog(
            courses = courses,
            isAdmin = userAccount?.parsedRole == UserRole.ADMIN,
            currentUserId = userAccount?.uid?.takeIf { it.isNotBlank() } ?: userAccount?.id.orEmpty(),
            onDismiss = { showBroadcastDialog = false },
            onSend = { title, msg, course, priority, audience ->
                onPublishAnnouncement(title, msg, course, priority, audience)
                showBroadcastDialog = false
            }
        )
    }
}

@Composable
fun AnnouncementCard(announcement: Announcement) {
    val isUrgent = announcement.priority == "urgent"
    val currentLocale = Locale.getDefault()
    val formatter = remember(currentLocale) { SimpleDateFormat("MMM d • HH:mm", currentLocale) }
    val dateStr = announcement.createdAt?.toDate()?.let { formatter.format(it) }
        ?: stringResource(R.string.just_now)
    val localizedAudience = when (announcement.targetAudience) {
        "students" -> stringResource(R.string.audience_students)
        "instructors" -> stringResource(R.string.audience_instructors)
        else -> stringResource(R.string.audience_all)
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (isUrgent) {
                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            1.dp,
            if (isUrgent) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("announcement_card_${announcement.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        if (isUrgent) R.string.badge_important_update else R.string.badge_lesson_update
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isUrgent) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                )
                Text(
                    text = dateStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(announcement.title, style = MaterialTheme.typography.titleMedium)
            if (!announcement.courseTitle.isNullOrBlank()) {
                Text(
                    text = announcement.courseTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            Text(
                text = announcement.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(R.string.announcement_meta, announcement.authorName, localizedAudience),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun BroadcastUpdateDialog(
    courses: List<Course>,
    isAdmin: Boolean = false,
    currentUserId: String = "",
    onDismiss: () -> Unit,
    onSend: (String, String, Course?, String, String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf("normal") }
    // Teachers: own courses only, course required, audience is that
    // course's enrolled students. Admin: any course/audience; choosing
    // a course narrows delivery to its enrolled students.
    val visibleCourses = if (isAdmin) courses else courses.filter { it.instructorId == currentUserId }
    var audience by remember { mutableStateOf(if (isAdmin) "all" else "students") }
    var selectedCourse by remember { mutableStateOf<Course?>(null) }
    val effectiveAudience = if (selectedCourse != null || !isAdmin) "students" else audience

    val priorityOptions = listOf(
        "normal" to stringResource(R.string.priority_normal),
        "urgent" to stringResource(R.string.priority_urgent),
    )
    val audienceOptions = listOf(
        "all" to stringResource(R.string.audience_all),
        "students" to stringResource(R.string.audience_students),
        "instructors" to stringResource(R.string.audience_instructors),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_send_update_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.field_update_title)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("broadcast_title_input")
                )
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text(stringResource(R.string.field_update_message)) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("broadcast_message_input")
                )
                Text(stringResource(R.string.label_priority), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    priorityOptions.forEach { (key, label) ->
                        FilterChip(
                            selected = priority == key,
                            onClick = { priority = key },
                            label = { Text(label) }
                        )
                    }
                }
                Text(stringResource(R.string.label_audience), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    audienceOptions.forEach { (key, label) ->
                        FilterChip(
                            selected = effectiveAudience == key,
                            enabled = isAdmin && selectedCourse == null,
                            onClick = { audience = key },
                            label = { Text(label) }
                        )
                    }
                }
                Text(
                    stringResource(
                        when {
                            selectedCourse != null -> R.string.audience_course_students_only
                            !isAdmin -> R.string.audience_teacher_own_course_only
                            else -> R.string.audience_admin_hint
                        }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (visibleCourses.isNotEmpty()) {
                    Text(stringResource(R.string.label_related_course), style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isAdmin) {
                            item {
                                FilterChip(
                                    selected = selectedCourse == null,
                                    onClick = { selectedCourse = null },
                                    label = { Text(stringResource(R.string.audience_general)) }
                                )
                            }
                        }
                        items(visibleCourses, key = { it.id }) { c ->
                            FilterChip(
                                selected = selectedCourse?.id == c.id,
                                onClick = { selectedCourse = c },
                                label = { Text(c.title.take(18)) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSend(title, message, selectedCourse, priority, effectiveAudience) },
                enabled = title.trim().length >= 2 && message.trim().length >= 2 && (isAdmin || selectedCourse != null),
                modifier = Modifier.testTag("confirm_send_broadcast")
            ) {
                Text(stringResource(R.string.action_send_update))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
