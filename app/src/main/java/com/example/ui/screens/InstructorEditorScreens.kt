package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.Course
import com.example.model.CourseCategory
import com.example.model.DrmScheme
import com.example.model.EnrollmentMode
import com.example.model.Lecture
import com.example.model.LectureContentType
import com.example.ui.components.courseCoverRes
import com.example.ui.components.formatDuration
import com.example.ui.components.localizedCoverLabel
import com.example.ui.components.localizedLevelLabel

/**
 * Cover image field: image URL input + device image picker with preview.
 * A picked device image is stored as its content:// URI, which only works
 * on that device until an upload host is connected; an https URL cover is
 * the shareable route students can see.
 */
@Composable
fun CoverImageField(
    labelRes: Int,
    coverUrl: String,
    fallbackCoverKey: String,
    onCoverUrlChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onCoverUrlChange(uri.toString())
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(labelRes), style = MaterialTheme.typography.labelMedium)
        AsyncImage(
            model = coverUrl.trim().ifBlank { courseCoverRes(fallbackCoverKey) },
            contentDescription = stringResource(R.string.cd_cover_image_preview),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(MaterialTheme.shapes.large)
                .testTag("cover_image_preview")
        )
        OutlinedTextField(
            value = coverUrl,
            onValueChange = onCoverUrlChange,
            label = { Text(stringResource(R.string.field_cover_image_url)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("cover_image_url_input")
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { picker.launch(arrayOf("image/*")) },
                modifier = Modifier.weight(1f).testTag("pick_cover_image_button")
            ) {
                Text(stringResource(R.string.action_pick_cover_image))
            }
            if (coverUrl.isNotBlank()) {
                OutlinedButton(
                    onClick = { onCoverUrlChange("") },
                    modifier = Modifier.weight(1f).testTag("remove_cover_image_button")
                ) {
                    Text(stringResource(R.string.action_remove_cover_image))
                }
            }
        }
        Text(
            stringResource(R.string.cover_image_local_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EditorTopBar(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("editor_back_button")) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.action_cancel)
            )
        }
        Text(title, style = MaterialTheme.typography.headlineSmall)
    }
}

/**
 * Full-screen course create/edit page (not a popup).
 * [course] null = create a new course; non-null = edit that course.
 */
@Composable
fun CourseEditorScreen(
    course: Course?,
    categories: List<CourseCategory> = emptyList(),
    onBack: () -> Unit,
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
        categoryId: String,
        priceSdg: Long,
        priceUsdCents: Long,
        discountPercent: Long,
        certificateAvailable: Boolean,
        certificateLocalPriceSdg: Long,
        certificateIntlPriceSdg: Long,
        coverUrl: String,
    ) -> Unit,
    onSave: (
        title: String,
        subtitle: String,
        description: String,
        category: String,
        level: String,
        coverKey: String,
        enrollmentMode: EnrollmentMode,
        drmProtected: Boolean,
        categoryId: String,
        priceSdg: Long,
        priceUsdCents: Long,
        discountPercent: Long,
        certificateAvailable: Boolean,
        certificateLocalPriceSdg: Long,
        certificateIntlPriceSdg: Long,
        coverUrl: String,
    ) -> Unit,
) {
    val courseKey = course?.id ?: "new"
    var title by remember(courseKey) { mutableStateOf(course?.title.orEmpty()) }
    var subtitle by remember(courseKey) { mutableStateOf(course?.subtitle.orEmpty()) }
    var description by remember(courseKey) { mutableStateOf(course?.description.orEmpty()) }
    var category by remember(courseKey) {
        mutableStateOf(course?.category?.ifBlank { "General" } ?: "General")
    }
    var categoryId by remember(courseKey) { mutableStateOf(course?.categoryId.orEmpty()) }
    var level by remember(courseKey) {
        mutableStateOf(course?.level?.ifBlank { "Beginner" } ?: "Beginner")
    }
    var coverKey by remember(courseKey) {
        mutableStateOf(course?.coverKey?.ifBlank { "homerow" } ?: "homerow")
    }
    var coverUrl by remember(courseKey) { mutableStateOf(course?.coverUrl.orEmpty()) }
    var enrollmentMode by remember(courseKey) {
        mutableStateOf(course?.parsedEnrollmentMode ?: EnrollmentMode.AUTO)
    }
    var publishImmediately by remember(courseKey) { mutableStateOf(true) }
    var drmProtected by remember(courseKey) { mutableStateOf(course?.drmProtected ?: true) }
    var commerce by remember(courseKey) {
        mutableStateOf(
            if (course == null) {
                CommerceState(
                    isFree = true, priceSdgText = "", priceUsdText = "", discountText = "",
                    certificateAvailable = false,
                    certLocalText = Course.DEFAULT_CERTIFICATE_LOCAL_PRICE_SDG.toString(),
                    certIntlText = Course.DEFAULT_CERTIFICATE_INTL_PRICE_SDG.toString(),
                )
            } else {
                CommerceState(
                    isFree = course.isFree,
                    priceSdgText = if (course.priceSdg > 0) course.priceSdg.toString() else "",
                    priceUsdText = if (course.priceUsdCents > 0) {
                        (course.priceUsdCents / 100.0).toString()
                    } else {
                        ""
                    },
                    discountText = if (course.discountPercent > 0) {
                        course.discountPercent.toString()
                    } else {
                        ""
                    },
                    certificateAvailable = course.certificateAvailable,
                    certLocalText = course.certificateLocalPriceSdg.toString(),
                    certIntlText = course.certificateIntlPriceSdg.toString(),
                )
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        EditorTopBar(
            title = stringResource(
                if (course == null) R.string.dialog_create_course_title
                else R.string.dialog_edit_course_title
            ),
            onBack = onBack
        )
        CoverImageField(
            labelRes = R.string.label_course_cover_image,
            coverUrl = coverUrl,
            fallbackCoverKey = coverKey,
            onCoverUrlChange = { coverUrl = it }
        )
        OutlinedTextField(
            value = title, onValueChange = { title = it },
            label = { Text(stringResource(R.string.field_course_title)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("course_title_input")
        )
        OutlinedTextField(
            value = subtitle, onValueChange = { subtitle = it },
            label = { Text(stringResource(R.string.field_course_subtitle)) },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = description, onValueChange = { description = it },
            label = { Text(stringResource(R.string.field_course_overview)) },
            minLines = 3, modifier = Modifier.fillMaxWidth()
        )
        CategoryPicker(categories, categoryId, category) { cat ->
            categoryId = cat?.id.orEmpty()
            category = cat?.name ?: "General"
        }
        Text(stringResource(R.string.label_topic_artwork), style = MaterialTheme.typography.labelMedium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(COVER_OPTIONS) { key ->
                FilterChip(
                    selected = coverKey == key,
                    onClick = { coverKey = key },
                    label = { Text(localizedCoverLabel(key)) }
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
        CommerceFields(commerce) { commerce = it }
        // Paid courses enroll through checkout + order approval, so the
        // Automatic/Approval choice is not optional there: hide the whole
        // Enrollment Mode section while Free Course is off, show it again
        // when the course is free. The chosen free mode is kept in state
        // while hidden, so toggling back restores it.
        if (commerce.isFree) {
            EnrollmentModePicker(selected = enrollmentMode, onSelect = { enrollmentMode = it })
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.toggle_protect_video), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = drmProtected, onCheckedChange = { drmProtected = it })
        }
        if (course == null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.toggle_publish_immediately), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = publishImmediately, onCheckedChange = { publishImmediately = it })
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.weight(1f).testTag("cancel_course_editor")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
            Button(
                onClick = {
                    // Paid: enrollment is checkout + order approval, never
                    // Automatic. Free: keep the mode chosen in the picker.
                    val effectiveEnrollmentMode =
                        if (commerce.isFree) enrollmentMode else EnrollmentMode.APPROVAL
                    if (course == null) {
                        onCreate(
                            title, subtitle, description, category, level, coverKey,
                            publishImmediately, effectiveEnrollmentMode, drmProtected, categoryId,
                            commerce.priceSdg(), commerce.priceUsdCents(), commerce.discount(),
                            commerce.certificateAvailable,
                            commerce.certLocalText.toLongOrNull()
                                ?: Course.DEFAULT_CERTIFICATE_LOCAL_PRICE_SDG,
                            commerce.certIntlText.toLongOrNull()
                                ?: Course.DEFAULT_CERTIFICATE_INTL_PRICE_SDG,
                            coverUrl.trim(),
                        )
                    } else {
                        onSave(
                            title, subtitle, description, category, level, coverKey,
                            effectiveEnrollmentMode, drmProtected, categoryId,
                            commerce.priceSdg(), commerce.priceUsdCents(), commerce.discount(),
                            commerce.certificateAvailable,
                            commerce.certLocalText.toLongOrNull()
                                ?: Course.DEFAULT_CERTIFICATE_LOCAL_PRICE_SDG,
                            commerce.certIntlText.toLongOrNull()
                                ?: Course.DEFAULT_CERTIFICATE_INTL_PRICE_SDG,
                            coverUrl.trim(),
                        )
                    }
                    onBack()
                },
                enabled = title.trim().length >= 2,
                modifier = Modifier.weight(1f).testTag("confirm_course_editor")
            ) {
                Text(
                    stringResource(
                        if (course == null) R.string.action_create
                        else R.string.action_save_changes
                    )
                )
            }
        }
        Spacer(Modifier.size(16.dp))
    }
}

/**
 * Full-screen lessons page (not a popup): existing lessons with edit/delete,
 * plus the add/edit lesson form with a lesson cover image.
 */
@Composable
fun LessonsEditorScreen(
    course: Course,
    lectures: List<Lecture>,
    onBack: () -> Unit,
    onAddLecture: (
        title: String,
        summary: String,
        moduleTitle: String,
        videoUrl: String,
        drmLicenseUrl: String?,
        drmScheme: DrmScheme,
        allowOfflineVault: Boolean,
        contentType: LectureContentType,
        textBody: String,
        coverUrl: String,
    ) -> Unit,
    onUpdateLecture: (
        lecture: Lecture,
        title: String,
        summary: String,
        moduleTitle: String,
        videoUrl: String,
        drmLicenseUrl: String?,
        drmScheme: DrmScheme,
        allowOfflineVault: Boolean,
        contentType: LectureContentType,
        textBody: String,
        coverUrl: String,
    ) -> Unit,
    onDeleteLecture: (Lecture) -> Unit,
) {
    val defaultModule = stringResource(R.string.default_module_title)
    var editingLecture by remember(course.id) { mutableStateOf<Lecture?>(null) }
    var title by remember(course.id) { mutableStateOf("") }
    var summary by remember(course.id) { mutableStateOf("") }
    var moduleTitle by remember(course.id, defaultModule) { mutableStateOf(defaultModule) }
    var videoUrl by remember(course.id) { mutableStateOf("") }
    var drmLicenseUrl by remember(course.id) { mutableStateOf("") }
    var drmScheme by remember(course.id) { mutableStateOf(DrmScheme.AES_VAULT) }
    var contentType by remember(course.id) { mutableStateOf(LectureContentType.VIDEO) }
    var textBody by remember(course.id) { mutableStateOf("") }
    var coverUrl by remember(course.id) { mutableStateOf("") }
    var allowOffline by remember(course.id) { mutableStateOf(true) }

    fun clearForm() {
        editingLecture = null
        title = ""
        summary = ""
        moduleTitle = defaultModule
        videoUrl = ""
        drmLicenseUrl = ""
        drmScheme = DrmScheme.AES_VAULT
        contentType = LectureContentType.VIDEO
        textBody = ""
        coverUrl = ""
        allowOffline = true
    }

    fun startEditing(lecture: Lecture) {
        editingLecture = lecture
        title = lecture.title
        summary = lecture.summary
        moduleTitle = lecture.moduleTitle
        videoUrl = lecture.videoUrl
        drmLicenseUrl = lecture.drmLicenseUrl.orEmpty()
        drmScheme = lecture.parsedDrmScheme
        contentType = lecture.parsedContentType
        textBody = lecture.textBody
        coverUrl = lecture.coverUrl
        allowOffline = lecture.allowOfflineVault
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        EditorTopBar(
            title = stringResource(R.string.dialog_manage_lessons_title, course.title),
            onBack = onBack
        )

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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (lec.coverUrl.isNotBlank()) {
                            AsyncImage(
                                model = lec.coverUrl,
                                contentDescription = lec.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 64.dp, height = 48.dp)
                                    .clip(MaterialTheme.shapes.small)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(lec.title, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (lec.isVideo && lec.durationSec > 0L) {
                                    stringResource(
                                        R.string.drm_duration_summary,
                                        stringResource(lec.parsedDrmScheme.labelRes),
                                        formatDuration(lec.durationSec)
                                    )
                                } else {
                                    stringResource(lec.parsedContentType.labelRes)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { startEditing(lec) },
                            modifier = Modifier.testTag("edit_lecture_${lec.id}")
                        ) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = stringResource(R.string.action_edit_lesson)
                            )
                        }
                        IconButton(onClick = {
                            if (editingLecture?.id == lec.id) clearForm()
                            onDeleteLecture(lec)
                        }) {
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

        Text(
            stringResource(
                if (editingLecture == null) R.string.label_add_new_lesson
                else R.string.label_edit_lesson
            ),
            style = MaterialTheme.typography.titleSmall
        )
        CoverImageField(
            labelRes = R.string.label_lesson_cover_image,
            coverUrl = coverUrl,
            fallbackCoverKey = course.coverKey,
            onCoverUrlChange = { coverUrl = it }
        )
        Text(stringResource(R.string.field_lesson_type), style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LectureContentType.entries.forEach { type ->
                FilterChip(
                    selected = contentType == type,
                    onClick = { contentType = type },
                    label = { Text(stringResource(type.labelRes)) },
                    modifier = Modifier.testTag("lesson_type_${type.key}")
                )
            }
        }
        OutlinedTextField(
            value = title, onValueChange = { title = it },
            label = { Text(stringResource(R.string.field_lesson_title)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("lecture_title_input")
        )
        OutlinedTextField(
            value = moduleTitle, onValueChange = { moduleTitle = it },
            label = { Text(stringResource(R.string.field_module)) },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = summary, onValueChange = { summary = it },
            label = { Text(stringResource(R.string.field_practice_notes)) },
            modifier = Modifier.fillMaxWidth()
        )
        if (contentType == LectureContentType.VIDEO) {
            OutlinedTextField(
                value = videoUrl, onValueChange = { videoUrl = it },
                label = { Text(stringResource(R.string.field_video_url)) },
                placeholder = { Text(stringResource(R.string.hint_video_url)) },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Text(
                stringResource(R.string.lesson_duration_from_video),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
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
                    value = drmLicenseUrl, onValueChange = { drmLicenseUrl = it },
                    label = { Text(stringResource(R.string.field_license_url)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.toggle_allow_offline), style = MaterialTheme.typography.bodySmall)
                Switch(checked = allowOffline, onCheckedChange = { allowOffline = it })
            }
        } else {
            OutlinedTextField(
                value = textBody, onValueChange = { textBody = it },
                label = { Text(stringResource(R.string.field_lesson_text_body)) },
                minLines = 4, modifier = Modifier.fillMaxWidth()
            )
            Text(
                stringResource(R.string.lesson_no_duration),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { if (editingLecture != null) clearForm() else onBack() },
                modifier = Modifier.weight(1f).testTag("cancel_lesson_editor")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
            Button(
                onClick = {
                    val cleanVideoUrl =
                        if (contentType == LectureContentType.VIDEO) videoUrl.trim() else ""
                    val cleanLicenseUrl = if (
                        contentType == LectureContentType.VIDEO &&
                        drmScheme == DrmScheme.WIDEVINE
                    ) {
                        drmLicenseUrl.trim().ifBlank { null }
                    } else {
                        null
                    }
                    val cleanTextBody =
                        if (contentType == LectureContentType.VIDEO) "" else textBody
                    val offline = allowOffline && contentType == LectureContentType.VIDEO
                    val editing = editingLecture
                    if (editing == null) {
                        onAddLecture(
                            title, summary, moduleTitle, cleanVideoUrl, cleanLicenseUrl,
                            drmScheme, offline, contentType, cleanTextBody, coverUrl.trim()
                        )
                    } else {
                        onUpdateLecture(
                            editing, title, summary, moduleTitle, cleanVideoUrl,
                            cleanLicenseUrl, drmScheme, offline, contentType,
                            cleanTextBody, coverUrl.trim()
                        )
                    }
                    clearForm()
                },
                enabled = title.trim().length >= 2 &&
                    (if (contentType == LectureContentType.VIDEO) {
                        videoUrl.trim().startsWith("http")
                    } else {
                        textBody.trim().isNotBlank()
                    }),
                modifier = Modifier.weight(1f).testTag("confirm_add_lecture")
            ) {
                Text(
                    stringResource(
                        if (editingLecture == null) R.string.action_add_lesson
                        else R.string.action_save_changes
                    )
                )
            }
        }
        Spacer(Modifier.size(16.dp))
    }
}
