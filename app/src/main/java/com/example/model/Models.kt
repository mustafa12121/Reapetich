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
    ADMIN("admin", R.string.role_admin),
    // Orders manager (22 Dec 2026): paid-course orders ONLY. No user
    // management, no course management, no admin dashboard.
    ORDERS_MANAGER("orders_manager", R.string.role_orders_manager);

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

enum class PaymentMethod(val key: String, @StringRes val labelRes: Int) {
    // Current flow: student sends the transfer receipt on WhatsApp.
    WHATSAPP_RECEIPT("whatsapp_receipt", R.string.payment_whatsapp_receipt),
    // Legacy values kept so older orders still parse/display.
    BANK_TRANSFER("bank_transfer", R.string.payment_bank_transfer),
    BANK_CARD("bank_card", R.string.payment_bank_card);

    companion object {
        fun fromKey(raw: String?): PaymentMethod =
            entries.firstOrNull { it.key == raw } ?: WHATSAPP_RECEIPT
    }
}

enum class OrderStatus(val key: String, @StringRes val labelRes: Int) {
    AWAITING_PAYMENT("awaiting_payment", R.string.order_status_awaiting_payment),
    PENDING_REVIEW("pending_review", R.string.order_status_pending_review),
    APPROVED("approved", R.string.order_status_approved),
    REJECTED("rejected", R.string.order_status_rejected),
    CANCELLED("cancelled", R.string.order_status_cancelled);

    /** Item 38: active orders block a new order for the same course. */
    val isActive: Boolean
        get() = this == AWAITING_PAYMENT || this == PENDING_REVIEW || this == APPROVED

    companion object {
        fun fromKey(raw: String?): OrderStatus =
            entries.firstOrNull { it.key == raw } ?: AWAITING_PAYMENT
    }
}

enum class LectureContentType(val key: String, @StringRes val labelRes: Int) {
    VIDEO("video", R.string.lesson_type_video),
    TEXT("text", R.string.lesson_type_text),
    EXERCISE("exercise", R.string.lesson_type_exercise);

    companion object {
        fun fromKey(raw: String?): LectureContentType =
            entries.firstOrNull { it.key == raw } ?: VIDEO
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
    // Self-editable profile fields (22 Dec 2026). Email and role are NOT
    // self-editable: email is fixed, role is admin-controlled.
    val phone: String = "",
    val bio: String = "",
    val role: String = UserRole.STUDENT.key,
    val status: String = AccountStatus.ACTIVE.key,
    val notificationsEnabled: Boolean = true,
    val announcementsLastSeenAt: Timestamp? = null,
    val fcmToken: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedRole: UserRole get() = UserRole.fromKey(role)
    val parsedStatus: AccountStatus get() = AccountStatus.fromKey(status)
}

/**
 * Public-safe trainer profile (22 Dec 2026), stored in the top-level
 * "publicProfiles" collection so every signed-in user can view a
 * trainer page. Contains ONLY display name, photo, bio and role —
 * never email, phone, FCM token or other private account fields
 * (those stay in "users", readable only by the owner/admin).
 */
@Keep
@IgnoreExtraProperties
data class PublicProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
    val bio: String = "",
    val role: String = UserRole.STUDENT.key,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedRole: UserRole get() = UserRole.fromKey(role)
}

@Keep
@IgnoreExtraProperties
data class Course(
    @DocumentId val id: String = "",
    val title: String = "",
    val subtitle: String = "",
    val description: String = "",
    val category: String = "Computer Basics",
    val categoryId: String = "",
    val level: String = "Beginner",
    val tags: List<String> = emptyList(),
    val coverKey: String = "homerow",
    // Cover image: http(s) URL (shareable) or device content:// URI (local only).
    val coverUrl: String = "",
    val instructorId: String = "",
    val instructorName: String = "",
    val status: String = CourseStatus.DRAFT.key,
    val enrollmentMode: String = EnrollmentMode.AUTO.key,
    val drmProtected: Boolean = true,
    val lectureCount: Long = 0L,
    val totalDurationSec: Long = 0L,
    // Commerce (21 Dec 2026 update). priceSdg == 0 means the course is free.
    val englishTitle: String = "",
    val priceSdg: Long = 0L,
    val priceUsdCents: Long = 0L,
    val discountPercent: Long = 0L,
    val studentsCount: Long = 0L,
    val rating: Double = 0.0,
    val ratingCount: Long = 0L,
    // Sum of all stars (item 41) so the average can be maintained
    // exactly when a student changes their rating.
    val ratingSum: Long = 0L,
    val certificateAvailable: Boolean = true,
    val certificateLocalPriceSdg: Long = DEFAULT_CERTIFICATE_LOCAL_PRICE_SDG,
    val certificateIntlPriceSdg: Long = DEFAULT_CERTIFICATE_INTL_PRICE_SDG,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedStatus: CourseStatus get() = CourseStatus.fromKey(status)
    val isFree: Boolean get() = priceSdg <= 0L && priceUsdCents <= 0L

    /**
     * Paid courses always use approval-required semantics (checkout, then
     * order/receipt approval) — the stored mode only applies to free
     * courses. This also fixes legacy paid courses saved as AUTO.
     */
    val parsedEnrollmentMode: EnrollmentMode
        get() = if (isFree) EnrollmentMode.fromKey(enrollmentMode) else EnrollmentMode.APPROVAL
    val safeDiscountPercent: Long get() = discountPercent.coerceIn(0L, 90L)
    val discountedPriceSdg: Long
        get() = priceSdg - (priceSdg * safeDiscountPercent / 100L)
    val discountedPriceUsdCents: Long
        get() = priceUsdCents - (priceUsdCents * safeDiscountPercent / 100L)

    companion object {
        const val DEFAULT_CERTIFICATE_LOCAL_PRICE_SDG: Long = 29_000L
        const val DEFAULT_CERTIFICATE_INTL_PRICE_SDG: Long = 39_000L
    }
}

@Keep
@IgnoreExtraProperties
data class CourseOrder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val courseId: String = "",
    val courseTitle: String = "",
    val instructorId: String = "",
    val studentName: String = "",
    val studentEmail: String? = null,
    val coursePriceSdg: Long = 0L,
    val coursePriceUsdCents: Long = 0L,
    // Course (after course discount) + certificates, before coupon.
    val subtotalSdg: Long = 0L,
    // Coupon amount, computed on subtotalSdg (item 40).
    val discountSdg: Long = 0L,
    val couponCode: String? = null,
    val couponDiscountPercent: Long = 0L,
    val certificateLocal: Boolean = false,
    val certificateIntl: Boolean = false,
    val certificateTotalSdg: Long = 0L,
    val totalSdg: Long = 0L,
    val totalUsdCents: Long = 0L,
    val paymentMethod: String = PaymentMethod.WHATSAPP_RECEIPT.key,
    val status: String = OrderStatus.AWAITING_PAYMENT.key,
    val paymentProofUrl: String? = null,
    val paymentProofNote: String? = null,
    val reviewedBy: String? = null,
    val rejectionReason: String? = null,
    // Append-only "statusKey|uid|epochMillis" entries (item 34).
    val statusHistory: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedStatus: OrderStatus get() = OrderStatus.fromKey(status)
    val parsedPaymentMethod: PaymentMethod get() = PaymentMethod.fromKey(paymentMethod)
}

/**
 * One student's rating of a course (item 41), stored at
 * courses/{courseId}/ratings/{userId} so a student has exactly one
 * rating per course and can change it. Only students who completed
 * the course may rate (enforced in UI + repository + rules).
 */
@Keep
@IgnoreExtraProperties
data class CourseRating(
    @DocumentId val id: String = "",
    val userId: String = "",
    val courseId: String = "",
    val instructorId: String = "",
    val stars: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Coupon(
    @DocumentId val id: String = "",
    // Document id IS the code (uppercase), so codes are unique by construction.
    val code: String = "",
    val discountPercent: Long = 0L,
    val active: Boolean = true,
    // Legacy single-course scope; courseIds (below) is the current scope.
    val courseId: String? = null,
    // Empty = applies to all courses.
    val courseIds: List<String> = emptyList(),
    // Null = never expires.
    val expiresAt: Timestamp? = null,
    // 0 = unlimited uses.
    val usageLimit: Long = 0L,
    val usedCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val scopedCourseIds: List<String>
        get() = (courseIds + listOfNotNull(courseId?.takeIf { it.isNotBlank() })).distinct()
    fun appliesTo(courseIdToCheck: String): Boolean =
        scopedCourseIds.isEmpty() || courseIdToCheck in scopedCourseIds
    fun isUsableNow(nowMillis: Long = System.currentTimeMillis()): Boolean =
        active && discountPercent in 1L..100L &&
            (expiresAt == null || expiresAt.toDate().time > nowMillis) &&
            (usageLimit <= 0L || usedCount < usageLimit)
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
    val contentType: String = LectureContentType.VIDEO.key,
    val textBody: String = "",
    // Lesson cover image: http(s) URL or device content:// URI (local only).
    val coverUrl: String = "",
    // Video only: probed from the video itself, never typed in. 0 = unknown / non-video.
    val durationSec: Long = 0L,
    val allowOfflineVault: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedDrmScheme: DrmScheme get() = DrmScheme.fromKey(drmScheme)
    val parsedContentType: LectureContentType get() = LectureContentType.fromKey(contentType)
    val isVideo: Boolean get() = parsedContentType == LectureContentType.VIDEO
}

@Keep
@IgnoreExtraProperties
data class CourseCategory(
    @DocumentId val id: String = "",
    val name: String = "",
    val nameAr: String = "",
    val sortOrder: Long = 0L,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun displayName(arabic: Boolean): String =
        if (arabic && nameAr.isNotBlank()) nameAr else name
}

@Keep
@IgnoreExtraProperties
data class CourseTag(
    @DocumentId val id: String = "",
    val name: String = "",
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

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
    // True once this enrollment has been included in the course's
    // public studentsCount (prevents double-counting / inflation).
    val studentsCounted: Boolean = false,
    // Order that created this enrollment (paid courses), if any.
    val sourceOrderId: String? = null,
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
    // Recipient snapshot at send time (22 Dec 2026): only these users
    // see/get this announcement. Course announcements snapshot the
    // students enrolled at send time; new enrollees do not get old ones.
    val recipientIds: List<String> = emptyList(),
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
    ADMIN(R.string.role_admin),
    ORDERS_MANAGER(R.string.role_orders_manager)
}
