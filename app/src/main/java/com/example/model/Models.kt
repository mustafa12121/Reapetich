package com.example.model

import androidx.annotation.Keep
import androidx.annotation.StringRes
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class UserRole(val key: String, @StringRes val labelRes: Int) {
    STUDENT("student", R.string.role_student),
    INSTRUCTOR("instructor", R.string.role_instructor),
    ADMIN("admin", R.string.role_admin);

    companion object {
        fun fromKey(raw: String?): UserRole =
            entries.firstOrNull { it.key == raw } ?: STUDENT
    }
}

enum class AccountStatus(val key: String, @StringRes val labelRes: Int) {
    ACTIVE("active", R.string.status_active),
    SUSPENDED("suspended", R.string.status_suspended);

    companion object {
        fun fromKey(raw: String?): AccountStatus =
            entries.firstOrNull { it.key == raw } ?: ACTIVE
    }
}

enum class CourseStatus(val key: String, @StringRes val labelRes: Int) {
    DRAFT("draft", R.string.course_status_draft),
    PUBLISHED("published", R.string.course_status_published),
    ARCHIVED("archived", R.string.course_status_archived);

    companion object {
        fun fromKey(raw: String?): CourseStatus =
            entries.firstOrNull { it.key == raw } ?: DRAFT
    }
}

enum class EnrollmentMode(val key: String, @StringRes val labelRes: Int) {
    AUTO("auto", R.string.enrollment_mode_auto),
    APPROVAL("approval", R.string.enrollment_mode_approval);

    companion object {
        fun fromKey(raw: String?): EnrollmentMode =
            entries.firstOrNull { it.key == raw } ?: AUTO
    }
}

enum class EnrollmentRequestStatus(val key: String, @StringRes val labelRes: Int) {
    PENDING("pending", R.string.request_status_pending),
    APPROVED("approved", R.string.request_status_approved),
    REJECTED("rejected", R.string.request_status_rejected);

    companion object {
        fun fromKey(raw: String?): EnrollmentRequestStatus =
            entries.firstOrNull { it.key == raw } ?: PENDING
    }
}

enum class DrmScheme(val key: String, @StringRes val labelRes: Int) {
    WIDEVINE("widevine", R.string.drm_protected_stream),
    AES_VAULT("aes_vault", R.string.drm_in_app_offline);

    companion object {
        fun fromKey(raw: String?): DrmScheme =
            entries.firstOrNull { it.key == raw } ?: AES_VAULT
    }
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val role: String = UserRole.STUDENT.key,
    val status: String = AccountStatus.ACTIVE.key,
    val notificationsEnabled: Boolean = true,
    val fcmToken: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedRole: UserRole get() = UserRole.fromKey(role)
    val parsedStatus: AccountStatus get() = AccountStatus.fromKey(status)
}

@Keep
@IgnoreExtraProperties
data class Course(
    @DocumentId val id: String = "",
    val title: String = "",
    val subtitle: String = "",
    val description: String = "",
    val category: String = "Typing",
    val level: String = "Beginner",
    val coverKey: String = "homerow",
    val instructorId: String = "",
    val instructorName: String = "",
    val status: String = CourseStatus.DRAFT.key,
    val enrollmentMode: String = EnrollmentMode.AUTO.key,
    val drmProtected: Boolean = true,
    val lectureCount: Long = 0L,
    val totalDurationSec: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedStatus: CourseStatus get() = CourseStatus.fromKey(status)
    val parsedEnrollmentMode: EnrollmentMode get() = EnrollmentMode.fromKey(enrollmentMode)
}

@Keep
@IgnoreExtraProperties
data class EnrollmentRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val courseId: String = "",
    val courseTitle: String = "",
    val instructorId: String = "",
    val studentName: String = "",
    val studentEmail: String = "",
    val status: String = EnrollmentRequestStatus.PENDING.key,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedStatus: EnrollmentRequestStatus get() = EnrollmentRequestStatus.fromKey(status)
}

@Keep
@IgnoreExtraProperties
data class Lecture(
    @DocumentId val id: String = "",
    val courseId: String = "",
    val instructorId: String = "",
    val courseStatus: String = CourseStatus.DRAFT.key,
    val title: String = "",
    val summary: String = "",
    val moduleTitle: String = "Module 1",
    val orderIndex: Long = 0L,
    val videoUrl: String = "",
    val drmLicenseUrl: String? = null,
    val drmScheme: String = DrmScheme.AES_VAULT.key,
    val durationSec: Long = 120L,
    val allowOfflineVault: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedDrmScheme: DrmScheme get() = DrmScheme.fromKey(drmScheme)
}

@Keep
@IgnoreExtraProperties
data class Enrollment(
    @DocumentId val id: String = "",
    val userId: String = "",
    val courseId: String = "",
    val courseTitle: String = "",
    val completedLecturesCount: Long = 0L,
    val totalLecturesCount: Long = 0L,
    val progressPercent: Long = 0L,
    val lastLectureId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class LectureProgress(
    @DocumentId val id: String = "",
    val userId: String = "",
    val courseId: String = "",
    val lectureId: String = "",
    val positionSec: Long = 0L,
    val durationSec: Long = 0L,
    val completed: Boolean = false,
    val offlineDownloaded: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Announcement(
    @DocumentId val id: String = "",
    val title: String = "",
    val message: String = "",
    val courseId: String? = null,
    val courseTitle: String? = null,
    val authorId: String = "",
    val authorName: String = "",
    val priority: String = "normal",
    val targetAudience: String = "all",
    val published: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class UserDevice(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceId: String = "",
    val deviceName: String = "",
    val platform: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val lastActiveAt: Timestamp? = null,
)

enum class WorkspaceMode(@StringRes val labelRes: Int) {
    STUDENT(R.string.role_student),
    INSTRUCTOR(R.string.role_instructor),
    ADMIN(R.string.role_admin)
}
