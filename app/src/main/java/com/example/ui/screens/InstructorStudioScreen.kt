package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.model.CourseStatus
import com.example.model.DrmScheme
import com.example.model.EnrollmentMode
import com.example.model.EnrollmentRequest
import com.example.model.Lecture
import com.example.model.UiState
import com.example.ui.components.formatDuration
import java.util.Locale

@Composable
fun InstructorStudioScreen(
    instructorCoursesState: UiState<List<Course>>,
    selectedCourseLecturesState: UiState<List<Lecture>>,
    selectedCourseRequestsState: UiState<List<EnrollmentRequest>>,
    onSelectCourseForEdit: (String) -> Unit,
    onCreateCourse: (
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
    onUpdateCourseDetails: (
        courseId: String,
        title: String,
        subtitle: String,
        description: String,
        category: String,
        level: String,
        coverKey: String,
        enrollmentMode: EnrollmentMode,
        drmProtected: Boolean,
    ) -> Unit,
    onUpdateCourseStatus: (String, CourseStatus) -> Unit,
    onDeleteCourse: (String) -> Unit,
    onAddLecture: (
        course: Course,
        title: String,
        summary: String,
        moduleTitle: String,
        videoUrl: String,
        drmLicenseUrl: String?,
        drmScheme: DrmScheme,
        durationSec: Long,
        allowOfflineVault: Boolean,
        orderIndex: Long,
    ) -> Unit,
    onDeleteLecture: (Course, Lecture) -> Unit,
    onApproveRequest: (Course, EnrollmentRequest) -> Unit,
    onRejectRequest: (Course, EnrollmentRequest) -> Unit,
    onSeedStarterCurriculum: () -> Unit,
) {
    var showCreateCourse by remember { mutableStateOf(false) }
    var editingLecturesCourse by remember { mutableStateOf<Course?>(null) }
    var editingSettingsCourse by remember { mutableStateOf<Course?>(null) }
    var requestsCourse by remember { mutableStateOf<Course?>(null) }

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
                    onClick = { showCreateCourse = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("create_course_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.action_new_course))
                }
                OutlinedButton(
                    onClick = onSeedStarterCurriculum,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("studio_seed_button")
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.action_starter_courses))
                }
            }
        }

        when (instructorCoursesState) {
            is UiState.Loading -> item { CircularProgressIndicator(Modifier.padding(24.dp)) }
            is UiState.Error -> item {
                Text(instructorCoursesState.message, color = MaterialTheme.colorScheme.error)
            }
            is UiState.Success -> {
                val list = instructorCoursesState.data
                if (list.isEmpty()) {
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
                                Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(stringResource(R.string.studio_empty_title), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(R.string.studio_empty_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(list, key = { it.id }) { course ->
                        StudioCourseCard(
                            course = course,
                            onEditCourse = { editingSettingsCourse = course },
                            onEditLectures = {
                                onSelectCourseForEdit(course.id)
                                editingLecturesCourse = course
                            },
                            onViewRequests = {
                                onSelectCourseForEdit(course.id)
                                requestsCourse = course
                            },
                            onTogglePublish = {
                                val next = if (course.parsedStatus == CourseStatus.PUBLISHED) {
                                    CourseStatus.DRAFT
                                } else {
                                    CourseStatus.PUBLISHED
                                }
                                onUpdateCourseStatus(course.id, next)
                            },
                            onDelete = { onDeleteCourse(course.id) }
                        )
                    }
                }
            }
        }
    }

    if (showCreateCourse) {
        CreateCourseDialog(
            onDismiss = { showCreateCourse = false },
            onCreate = { title, sub, desc, cat, level, cover, pub, mode, drm ->
                onCreateCourse(title, sub, desc, cat, level, cover, pub, mode, drm)
                showCreateCourse = false
            }
        )
    }

    editingSettingsCourse?.let { course ->
        EditCourseDialog(
            course = course,
            onDismiss = { editingSettingsCourse = null },
            onSave = { title, sub, desc, cat, level, cover, mode, drm ->
                onUpdateCourseDetails(course.id, title, sub, desc, cat, level, cover, mode, drm)
                editingSettingsCourse = null
            }
        )
    }

    editingLecturesCourse?.let { course ->
        val lectures = (selectedCourseLecturesState as? UiState.Success)?.data ?: emptyList()
        CourseLecturesEditorDialog(
            course = course,
            lectures = lectures,
            onDismiss = { editingLecturesCourse = null },
            onAddLecture = { title, sum, mod, url, lic, scheme, dur, allowOffline ->
                onAddLecture(course, title, sum, mod, url, lic, scheme, dur, allowOffline, lectures.size.toLong())
            },
            onDeleteLecture = { lec -> onDeleteLecture(course, lec) }
        )
    }

    requestsCourse?.let { course ->
        EnrollmentRequestsDialog(
            course = course,
            requestsState = selectedCourseRequestsState,
            onDismiss = { requestsCourse = null },
            onApprove = { req -> onApproveRequest(course, req) },
            onReject = { req -> onRejectRequest(course, req) }
        )
    }
}

@Composable
fun StudioCourseCard(
    course: Course,
    onEditCourse: () -> Unit,
    onEditLectures: () -> Unit,
    onViewRequests: () -> Unit,
    onTogglePublish: () -> Unit,
    onDelete: () -> Unit,
) {
    val isPublished = course.parsedStatus == CourseStatus.PUBLISHED
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(course.parsedStatus.labelRes).uppercase(Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isPublished) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
                    )
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (course.parsedEnrollmentMode == EnrollmentMode.APPROVAL) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        }
                    ) {
                        Text(
                            text = stringResource(course.parsedEnrollmentMode.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (course.parsedEnrollmentMode == EnrollmentMode.APPROVAL) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = stringResource(
                        R.string.studio_course_meta,
                        course.lectureCount,
                        formatDuration(course.totalDurationSec)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(course.title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = course.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onEditLectures,
                    modifier = Modifier.weight(1f).testTag("edit_lectures_${course.id}")
                ) {
                    Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.action_lessons), maxLines = 1)
                }
                OutlinedButton(
                    onClick = onEditCourse,
                    modifier = Modifier.weight(1f).testTag("edit_course_${course.id}")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.action_edit_course), maxLines = 1)
                }
                IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_course_${course.id}")) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_course),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onViewRequests,
                    modifier = Modifier.weight(1f).testTag("requests_course_${course.id}")
                ) {
                    Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.action_requests), maxLines = 1)
                }
                Button(
                    onClick = onTogglePublish,
                    modifier = Modifier.weight(1f).testTag("toggle_publish_${course.id}")
                ) {
                    Icon(Icons.Default.Publish, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(
                        stringResource(
                            if (isPublished) R.string.action_unpublish else R.string.action_publish
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}
