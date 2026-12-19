package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.model.Course
import com.example.model.DrmScheme
import com.example.model.EnrollmentMode
import com.example.model.EnrollmentRequest
import com.example.model.EnrollmentRequestStatus
import com.example.model.Lecture
import com.example.model.UiState
import com.example.ui.components.formatDuration
import com.example.ui.components.localizedCategoryLabel
import com.example.ui.components.localizedLevelLabel

private val COURSE_TOPIC_OPTIONS = listOf(
    "Home Row" to "homerow",
    "Speed" to "speed",
    "Accuracy" to "accuracy",
    "Basics" to "homerow",
)

private val COURSE_LEVEL_OPTIONS = listOf("Beginner", "Intermediate", "Advanced")

@Composable
fun CreateCourseDialog(
    onDismiss: () -> Unit,
    onCreate: (
        title: String,
        subtitle: String,
        description: String,
        category: String,
        level: String,
        coverKey: String,
        publishImmediately: Boolean,
        enrollmentMode: EnrollmentMode,
        drmProtected: Boolean,
    ) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var subtitle by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Home Row") }
    var level by remember { mutableStateOf("Beginner") }
    var coverKey by remember { mutableStateOf("homerow") }
    var enrollmentMode by remember { mutableStateOf(EnrollmentMode.AUTO) }
    var publishImmediately by remember { mutableStateOf(true) }
    var drmProtected by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_create_course_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.field_course_title)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("course_title_input")
                )
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text(stringResource(R.string.field_course_subtitle)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.field_course_overview)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(stringResource(R.string.label_topic_artwork), style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(COURSE_TOPIC_OPTIONS.take(3)) { (cat, key) ->
                        FilterChip(
                            selected = category == cat,
                            onClick = {
                                category = cat
                                coverKey = key
                            },
                            label = { Text(localizedCategoryLabel(cat)) }
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(COURSE_LEVEL_OPTIONS) { lvl ->
                        FilterChip(
                            selected = level == lvl,
                            onClick = { level = lvl },
                            label = { Text(localizedLevelLabel(lvl)) }
                        )
                    }
                }
                EnrollmentModePicker(
                    selected = enrollmentMode,
                    onSelect = { enrollmentMode = it }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.toggle_protect_video), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = drmProtected, onCheckedChange = { drmProtected = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.toggle_publish_immediately), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = publishImmediately, onCheckedChange = { publishImmediately = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(
                        title,
                        subtitle,
                        description,
                        category,
                        level,
                        coverKey,
                        publishImmediately,
                        enrollmentMode,
                        drmProtected
                    )
                },
                enabled = title.trim().length >= 2,
                modifier = Modifier.testTag("confirm_create_course")
            ) {
                Text(stringResource(R.string.action_create))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
fun EditCourseDialog(
    course: Course,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        subtitle: String,
        description: String,
        category: String,
        level: String,
        coverKey: String,
        enrollmentMode: EnrollmentMode,
        drmProtected: Boolean,
    ) -> Unit,
) {
    var title by remember(course.id) { mutableStateOf(course.title) }
    var subtitle by remember(course.id) { mutableStateOf(course.subtitle) }
    var description by remember(course.id) { mutableStateOf(course.description) }
    var category by remember(course.id) { mutableStateOf(course.category.ifBlank { "Home Row" }) }
    var level by remember(course.id) { mutableStateOf(course.level.ifBlank { "Beginner" }) }
    var coverKey by remember(course.id) { mutableStateOf(course.coverKey.ifBlank { "homerow" }) }
    var enrollmentMode by remember(course.id) { mutableStateOf(course.parsedEnrollmentMode) }
    var drmProtected by remember(course.id) { mutableStateOf(course.drmProtected) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_edit_course_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.field_course_title)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_course_title_input")
                )
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text(stringResource(R.string.field_course_subtitle)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.field_course_overview)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(stringResource(R.string.label_topic_artwork), style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(COURSE_TOPIC_OPTIONS) { (cat, key) ->
                        FilterChip(
                            selected = category.equals(cat, ignoreCase = true),
                            onClick = {
                                category = cat
                                coverKey = key
                            },
                            label = { Text(localizedCategoryLabel(cat)) }
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(COURSE_LEVEL_OPTIONS) { lvl ->
                        FilterChip(
                            selected = level.equals(lvl, ignoreCase = true),
                            onClick = { level = lvl },
                            label = { Text(localizedLevelLabel(lvl)) }
                        )
                    }
                }
                EnrollmentModePicker(
                    selected = enrollmentMode,
                    onSelect = { enrollmentMode = it }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.toggle_protect_video), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = drmProtected, onCheckedChange = { drmProtected = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(title, subtitle, description, category, level, coverKey, enrollmentMode, drmProtected)
                },
                enabled = title.trim().length >= 2,
                modifier = Modifier.testTag("confirm_edit_course")
            ) {
                Text(stringResource(R.string.action_save_changes))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun EnrollmentModePicker(
    selected: EnrollmentMode,
    onSelect: (EnrollmentMode) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.enrollment_mode_label),
            style = MaterialTheme.typography.labelMedium
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EnrollmentMode.entries.forEach { mode ->
                FilterChip(
                    selected = selected == mode,
                    onClick = { onSelect(mode) },
                    label = { Text(stringResource(mode.labelRes)) },
                    modifier = Modifier.testTag("enrollment_mode_chip_${mode.key}")
                )
            }
        }
        Text(
            text = stringResource(
                if (selected == EnrollmentMode.AUTO) {
                    R.string.enrollment_mode_auto_hint
                } else {
                    R.string.enrollment_mode_approval_hint
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun EnrollmentRequestsDialog(
    course: Course,
    requestsState: UiState<List<EnrollmentRequest>>,
    onDismiss: () -> Unit,
    onApprove: (EnrollmentRequest) -> Unit,
    onReject: (EnrollmentRequest) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_requests_title, course.title)) },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 380.dp)
            ) {
                when (requestsState) {
                    is UiState.Loading -> {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                    is UiState.Error -> {
                        Text(
                            text = requestsState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    is UiState.Success -> {
                        val list = requestsState.data
                        if (list.isEmpty()) {
                            Text(
                                text = stringResource(R.string.requests_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterStart)
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                list.forEach { req ->
                                    EnrollmentRequestRow(
                                        request = req,
                                        onApprove = { onApprove(req) },
                                        onReject = { onReject(req) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun EnrollmentRequestRow(
    request: EnrollmentRequest,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val status = request.parsedStatus
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("enrollment_request_row_${request.userId}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(request.studentName, style = MaterialTheme.typography.titleSmall)
                    if (request.studentEmail.isNotBlank()) {
                        Text(
                            text = request.studentEmail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = when (status) {
                        EnrollmentRequestStatus.PENDING -> MaterialTheme.colorScheme.tertiaryContainer
                        EnrollmentRequestStatus.APPROVED -> MaterialTheme.colorScheme.secondaryContainer
                        EnrollmentRequestStatus.REJECTED -> MaterialTheme.colorScheme.errorContainer
                    }
                ) {
                    Text(
                        text = stringResource(status.labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = when (status) {
                            EnrollmentRequestStatus.PENDING -> MaterialTheme.colorScheme.onTertiaryContainer
                            EnrollmentRequestStatus.APPROVED -> MaterialTheme.colorScheme.onSecondaryContainer
                            EnrollmentRequestStatus.REJECTED -> MaterialTheme.colorScheme.onErrorContainer
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (status != EnrollmentRequestStatus.APPROVED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onApprove,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("approve_request_${request.userId}")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.action_approve))
                    }
                    if (status != EnrollmentRequestStatus.REJECTED) {
                        OutlinedButton(
                            onClick = onReject,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reject_request_${request.userId}")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(stringResource(R.string.action_reject))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CourseLecturesEditorDialog(
    course: Course,
    lectures: List<Lecture>,
    onDismiss: () -> Unit,
    onAddLecture: (
        title: String,
        summary: String,
        moduleTitle: String,
        videoUrl: String,
        drmLicenseUrl: String?,
        drmScheme: DrmScheme,
        durationSec: Long,
        allowOfflineVault: Boolean,
    ) -> Unit,
    onDeleteLecture: (Lecture) -> Unit,
) {
    val defaultModule = stringResource(R.string.default_module_title)
    var title by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var moduleTitle by remember(defaultModule) { mutableStateOf(defaultModule) }
    var videoUrl by remember { mutableStateOf("") }
    var drmLicenseUrl by remember { mutableStateOf("") }
    var drmScheme by remember { mutableStateOf(DrmScheme.AES_VAULT) }
    var durationSecText by remember { mutableStateOf("300") }
    var allowOffline by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_manage_lessons_title, course.title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (lectures.isNotEmpty()) {
                    Text(
                        stringResource(R.string.label_existing_lessons, lectures.size),
                        style = MaterialTheme.typography.labelMedium
                    )
                    lectures.forEach { lec ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(lec.title, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        stringResource(
                                            R.string.drm_duration_summary,
                                            stringResource(lec.parsedDrmScheme.labelRes),
                                            formatDuration(lec.durationSec)
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onDeleteLecture(lec) }) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = stringResource(R.string.cd_remove_lesson),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }

                Text(stringResource(R.string.label_add_new_lesson), style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.field_lesson_title)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("lecture_title_input")
                )
                OutlinedTextField(
                    value = moduleTitle,
                    onValueChange = { moduleTitle = it },
                    label = { Text(stringResource(R.string.field_module)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text(stringResource(R.string.field_practice_notes)) },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = videoUrl,
                    onValueChange = { videoUrl = it },
                    label = { Text(stringResource(R.string.field_video_url)) },
                    placeholder = { Text(stringResource(R.string.hint_video_url)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DrmScheme.entries.forEach { scheme ->
                        FilterChip(
                            selected = drmScheme == scheme,
                            onClick = { drmScheme = scheme },
                            label = { Text(stringResource(scheme.labelRes)) }
                        )
                    }
                }
                if (drmScheme == DrmScheme.WIDEVINE) {
                    OutlinedTextField(
                        value = drmLicenseUrl,
                        onValueChange = { drmLicenseUrl = it },
                        label = { Text(stringResource(R.string.field_license_url)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = durationSecText,
                    onValueChange = { durationSecText = it.filter { ch -> ch.isDigit() } },
                    label = { Text(stringResource(R.string.field_duration_sec)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.toggle_allow_offline), style = MaterialTheme.typography.bodySmall)
                    Switch(checked = allowOffline, onCheckedChange = { allowOffline = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val dur = durationSecText.toLongOrNull()?.coerceAtLeast(1L) ?: 180L
                    onAddLecture(
                        title,
                        summary,
                        moduleTitle,
                        videoUrl.trim(),
                        if (drmScheme == DrmScheme.WIDEVINE) drmLicenseUrl.trim().ifBlank { null } else null,
                        drmScheme,
                        dur,
                        allowOffline
                    )
                    title = ""
                    summary = ""
                    videoUrl = ""
                },
                enabled = title.trim().length >= 2 && videoUrl.trim().startsWith("http"),
                modifier = Modifier.testTag("confirm_add_lecture")
            ) {
                Text(stringResource(R.string.action_add_lesson))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } }
    )
}
