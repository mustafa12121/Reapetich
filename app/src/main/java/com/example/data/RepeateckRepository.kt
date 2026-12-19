package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AccountStatus
import com.example.model.Announcement
import com.example.model.Course
import com.example.model.CourseStatus
import com.example.model.DrmScheme
import com.example.model.Enrollment
import com.example.model.EnrollmentMode
import com.example.model.EnrollmentRequest
import com.example.model.EnrollmentRequestStatus
import com.example.model.Lecture
import com.example.model.LectureProgress
import com.example.model.UserAccount
import com.example.model.UserDevice
import com.example.model.UserRole
import com.example.security.DeviceIdentity
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

sealed interface DeviceRegistrationStatus {
    data object Authorized : DeviceRegistrationStatus
    data class LimitReached(val devices: List<UserDevice>) : DeviceRegistrationStatus
}

class RepeateckRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google first.")
    }

    private fun <T> Flow<T>.logAndRethrow(path: String, uid: String): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
        }
        throw error
    }

    suspend fun ensureUserProfile(user: FirebaseUser): Result<UserAccount> {
        val uid = user.uid
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            val isBootstrappedAdmin = user.isEmailVerified &&
                user.email.equals(BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true)

            val resolvedDisplayName = user.displayName
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.take(100)
                ?: user.email?.substringBefore('@')?.trim()?.takeIf { it.isNotBlank() }?.take(100)
                ?: "Learner"

            if (!snap.exists()) {
                val initialRole = if (isBootstrappedAdmin) UserRole.ADMIN.key else UserRole.STUDENT.key
                val payload = mapOf(
                    "uid" to uid,
                    "displayName" to resolvedDisplayName,
                    "email" to user.email?.take(150),
                    "photoUrl" to user.photoUrl?.toString()?.take(500),
                    "role" to initialRole,
                    "status" to AccountStatus.ACTIVE.key,
                    "notificationsEnabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                docRef.set(payload).await()

                val created = docRef.get().await()
                    .toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: UserAccount(uid = uid, displayName = resolvedDisplayName, role = initialRole)
                Result.success(created)
            } else {
                val existing = snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: UserAccount(uid = uid)
                val authDisplayName = user.displayName?.trim()?.takeIf { it.isNotBlank() }?.take(100)
                val needsRolePromo = isBootstrappedAdmin && existing.role != UserRole.ADMIN.key
                val needsNameSync = authDisplayName != null &&
                    (existing.displayName.isBlank() || existing.displayName == "Learner") &&
                    existing.displayName != authDisplayName
                if (needsRolePromo || needsNameSync) {
                    val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
                    if (needsRolePromo) updates["role"] = UserRole.ADMIN.key
                    if (needsNameSync && authDisplayName != null) updates["displayName"] = authDisplayName
                    docRef.update(updates).await()
                }
                Result.success(existing)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeCurrentUser(uid: String): Flow<UserAccount?> = flow {
        require(uid.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logAndRethrow(path, uid)
        )
    }

    fun observePublishedCourses(): Flow<List<Course>> = flow {
        val uid = requireUserId()
        val path = "courses"
        emitAll(
            db.collection("courses")
                .whereEqualTo("status", CourseStatus.PUBLISHED.key)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Course::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(path, uid)
        )
    }

    fun observeInstructorCourses(instructorId: String): Flow<List<Course>> = flow {
        val uid = requireUserId()
        val path = "courses"
        emitAll(
            db.collection("courses")
                .whereEqualTo("instructorId", instructorId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Course::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(path, uid)
        )
    }

    fun observeAllCourses(): Flow<List<Course>> = flow {
        val uid = requireUserId()
        val path = "courses"
        emitAll(
            db.collection("courses")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Course::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(path, uid)
        )
    }

    fun observeAllUsers(): Flow<List<UserAccount>> = flow {
        val uid = requireUserId()
        val path = "users"
        emitAll(
            db.collection("users")
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(path, uid)
        )
    }

    fun observeCourseLectures(
        courseId: String,
        instructorIdFilter: String? = null,
        includeUnpublishedForAdmin: Boolean = false,
    ): Flow<List<Lecture>> = flow {
        val uid = requireUserId()
        val path = "courses/$courseId/lectures"
        val baseRef = db.collection("courses").document(courseId).collection("lectures")
        val query = when {
            includeUnpublishedForAdmin -> baseRef
            !instructorIdFilter.isNullOrBlank() -> baseRef.whereEqualTo("instructorId", instructorIdFilter)
            else -> baseRef.whereEqualTo("courseStatus", CourseStatus.PUBLISHED.key)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(Lecture::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.orderIndex }
                }
                .logAndRethrow(path, uid)
        )
    }

    fun observeEnrollments(userId: String): Flow<List<Enrollment>> = flow {
        val uid = requireUserId()
        val path = "users/$userId/enrollments"
        emitAll(
            db.collection("users").document(userId).collection("enrollments")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Enrollment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(path, uid)
        )
    }

    fun observeLectureProgress(userId: String): Flow<List<LectureProgress>> = flow {
        val uid = requireUserId()
        val path = "users/$userId/lectureProgress"
        emitAll(
            db.collection("users").document(userId).collection("lectureProgress")
                .snapshots()
                .map { snap ->
                    snap.toObjects(LectureProgress::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logAndRethrow(path, uid)
        )
    }

    fun observeUserDevices(userId: String): Flow<List<UserDevice>> = flow {
        val uid = requireUserId()
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/devices"
        emitAll(
            db.collection("users").document(userId).collection("devices")
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserDevice::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.lastActiveAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(path, uid)
        )
    }

    fun observePublishedAnnouncements(): Flow<List<Announcement>> = flow {
        val uid = requireUserId()
        val path = "announcements"
        emitAll(
            db.collection("announcements")
                .whereEqualTo("published", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Announcement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(path, uid)
        )
    }

    fun observeMyEnrollmentRequest(courseId: String, userId: String): Flow<EnrollmentRequest?> = flow {
        val uid = requireUserId()
        require(courseId.isNotBlank() && userId.isNotBlank())
        val path = "courses/$courseId/enrollmentRequests/$userId"
        emitAll(
            db.collection("courses").document(courseId)
                .collection("enrollmentRequests").document(userId)
                .snapshots()
                .map { snap ->
                    snap.toObject(EnrollmentRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logAndRethrow(path, uid)
        )
    }

    fun observeCourseEnrollmentRequests(
        courseId: String,
        instructorIdFilter: String? = null,
        includeAllForAdmin: Boolean = false,
    ): Flow<List<EnrollmentRequest>> = flow {
        val uid = requireUserId()
        val path = "courses/$courseId/enrollmentRequests"
        val baseRef = db.collection("courses").document(courseId).collection("enrollmentRequests")
        val query = if (includeAllForAdmin) {
            baseRef
        } else {
            val instructorFilter = instructorIdFilter?.takeIf { it.isNotBlank() } ?: uid
            baseRef.whereEqualTo("instructorId", instructorFilter)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(EnrollmentRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareBy<EnrollmentRequest> {
                                when (it.parsedStatus) {
                                    EnrollmentRequestStatus.PENDING -> 0
                                    EnrollmentRequestStatus.APPROVED -> 1
                                    EnrollmentRequestStatus.REJECTED -> 2
                                }
                            }.thenByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                        )
                }
                .logAndRethrow(path, uid)
        )
    }

    suspend fun enrollInCourse(userId: String, course: Course): Result<Unit> {
        val path = "users/$userId/enrollments/${course.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user enrollment." }
            require(course.id.isNotBlank()) { "Course ID must not be blank" }

            val docRef = db.collection("users").document(userId)
                .collection("enrollments").document(course.id)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to userId,
                    "courseId" to course.id,
                    "courseTitle" to course.title.take(120),
                    "completedLecturesCount" to 0L,
                    "totalLecturesCount" to course.lectureCount.coerceIn(0L, 500L),
                    "progressPercent" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun submitJoinRequest(
        userId: String,
        course: Course,
        studentName: String,
        studentEmail: String?,
    ): Result<Unit> {
        val path = "courses/${course.id}/enrollmentRequests/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user join request." }
            require(course.id.isNotBlank()) { "Course ID must not be blank" }

            val safeName = studentName.trim().ifBlank { "Repeateck Learner" }.take(100)
            val safeEmail = studentEmail?.trim()?.takeIf { it.isNotBlank() }?.take(150)

            val docRef = db.collection("courses").document(course.id)
                .collection("enrollmentRequests").document(userId)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to userId,
                    "courseId" to course.id,
                    "courseTitle" to course.title.ifBlank { "Typing Course" }.take(120),
                    "instructorId" to course.instructorId,
                    "studentName" to safeName,
                    "studentEmail" to safeEmail,
                    "status" to EnrollmentRequestStatus.PENDING.key,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                val currentStatus = snap.getString("status")
                if (currentStatus == EnrollmentRequestStatus.REJECTED.key) {
                    val updates = mutableMapOf<String, Any>(
                        "status" to EnrollmentRequestStatus.PENDING.key,
                        "studentName" to safeName,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    if (safeEmail != null) {
                        updates["studentEmail"] = safeEmail
                    }
                    docRef.update(updates).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun cancelJoinRequest(userId: String, courseId: String): Result<Unit> {
        val path = "courses/$courseId/enrollmentRequests/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user cancellation." }
            db.collection("courses").document(courseId)
                .collection("enrollmentRequests").document(userId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun approveEnrollmentRequest(
        course: Course,
        request: EnrollmentRequest,
    ): Result<Unit> {
        val path = "courses/${course.id}/enrollmentRequests/${request.userId}"
        return try {
            requireUserId()
            val reqRef = db.collection("courses").document(course.id)
                .collection("enrollmentRequests").document(request.userId)
            val enrollmentRef = db.collection("users").document(request.userId)
                .collection("enrollments").document(course.id)
            val enrollmentSnap = enrollmentRef.get().await()

            val batch = db.batch()
            batch.update(
                reqRef,
                mapOf(
                    "status" to EnrollmentRequestStatus.APPROVED.key,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            if (!enrollmentSnap.exists()) {
                batch.set(
                    enrollmentRef,
                    mapOf(
                        "userId" to request.userId,
                        "courseId" to course.id,
                        "courseTitle" to course.title.ifBlank { "Typing Course" }.take(120),
                        "completedLecturesCount" to 0L,
                        "totalLecturesCount" to course.lectureCount.coerceIn(0L, 500L),
                        "progressPercent" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun rejectEnrollmentRequest(
        courseId: String,
        studentId: String,
    ): Result<Unit> {
        val path = "courses/$courseId/enrollmentRequests/$studentId"
        return try {
            requireUserId()
            db.collection("courses").document(courseId)
                .collection("enrollmentRequests").document(studentId)
                .update(
                    mapOf(
                        "status" to EnrollmentRequestStatus.REJECTED.key,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveLectureProgress(
        userId: String,
        course: Course,
        lecture: Lecture,
        positionSec: Long,
        completed: Boolean,
        offlineDownloaded: Boolean,
        allCourseLectures: List<Lecture>,
        existingProgressMap: Map<String, LectureProgress>,
    ): Result<Unit> {
        val path = "users/$userId/lectureProgress/${lecture.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user progress write." }

            val safeDuration = lecture.durationSec.coerceIn(1L, 86400L)
            val safePos = positionSec.coerceIn(0L, safeDuration)

            val progressRef = db.collection("users").document(userId)
                .collection("lectureProgress").document(lecture.id)
            val progressSnap = progressRef.get().await()

            val batch = db.batch()
            if (!progressSnap.exists()) {
                batch.set(
                    progressRef,
                    mapOf(
                        "userId" to userId,
                        "courseId" to course.id,
                        "lectureId" to lecture.id,
                        "positionSec" to safePos,
                        "durationSec" to safeDuration,
                        "completed" to completed,
                        "offlineDownloaded" to offlineDownloaded,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            } else {
                val alreadyCompleted = progressSnap.getBoolean("completed") == true
                val finalCompleted = completed || alreadyCompleted
                batch.update(
                    progressRef,
                    mapOf(
                        "positionSec" to safePos,
                        "durationSec" to safeDuration,
                        "completed" to finalCompleted,
                        "offlineDownloaded" to offlineDownloaded,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }

            val enrollmentRef = db.collection("users").document(userId)
                .collection("enrollments").document(course.id)
            val enrollmentSnap = enrollmentRef.get().await()

            val totalLectures = allCourseLectures.size.coerceAtLeast(course.lectureCount.toInt()).coerceAtLeast(1)
            val completedCount = allCourseLectures.count { lec ->
                if (lec.id == lecture.id) {
                    completed || existingProgressMap[lec.id]?.completed == true
                } else {
                    existingProgressMap[lec.id]?.completed == true
                }
            }.coerceAtMost(totalLectures)
            val percent = ((completedCount * 100.0) / totalLectures).toLong().coerceIn(0L, 100L)

            if (!enrollmentSnap.exists()) {
                batch.set(
                    enrollmentRef,
                    mapOf(
                        "userId" to userId,
                        "courseId" to course.id,
                        "courseTitle" to course.title.take(120),
                        "completedLecturesCount" to completedCount.toLong(),
                        "totalLecturesCount" to totalLectures.toLong(),
                        "progressPercent" to percent,
                        "lastLectureId" to lecture.id,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            } else {
                batch.update(
                    enrollmentRef,
                    mapOf(
                        "courseTitle" to course.title.take(120),
                        "completedLecturesCount" to completedCount.toLong(),
                        "totalLecturesCount" to totalLectures.toLong(),
                        "progressPercent" to percent,
                        "lastLectureId" to lecture.id,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleLectureCompleted(
        userId: String,
        course: Course,
        lecture: Lecture,
        completed: Boolean,
        offlineDownloaded: Boolean,
        allCourseLectures: List<Lecture>,
        existingProgressMap: Map<String, LectureProgress>,
    ): Result<Unit> {
        val currentPos = existingProgressMap[lecture.id]?.positionSec ?: if (completed) lecture.durationSec else 0L
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val safeDuration = lecture.durationSec.coerceIn(1L, 86400L)
            val progressRef = db.collection("users").document(userId)
                .collection("lectureProgress").document(lecture.id)
            val progressSnap = progressRef.get().await()

            val batch = db.batch()
            if (!progressSnap.exists()) {
                batch.set(
                    progressRef,
                    mapOf(
                        "userId" to userId,
                        "courseId" to course.id,
                        "lectureId" to lecture.id,
                        "positionSec" to currentPos.coerceIn(0L, safeDuration),
                        "durationSec" to safeDuration,
                        "completed" to completed,
                        "offlineDownloaded" to offlineDownloaded,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            } else {
                batch.update(
                    progressRef,
                    mapOf(
                        "completed" to completed,
                        "offlineDownloaded" to offlineDownloaded,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }

            val totalLectures = allCourseLectures.size.coerceAtLeast(course.lectureCount.toInt()).coerceAtLeast(1)
            val completedCount = allCourseLectures.count { lec ->
                if (lec.id == lecture.id) completed else existingProgressMap[lec.id]?.completed == true
            }.coerceAtMost(totalLectures)
            val percent = ((completedCount * 100.0) / totalLectures).toLong().coerceIn(0L, 100L)

            val enrollmentRef = db.collection("users").document(userId)
                .collection("enrollments").document(course.id)
            val enrollmentSnap = enrollmentRef.get().await()
            if (enrollmentSnap.exists()) {
                batch.update(
                    enrollmentRef,
                    mapOf(
                        "completedLecturesCount" to completedCount.toLong(),
                        "totalLecturesCount" to totalLectures.toLong(),
                        "progressPercent" to percent,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            } else {
                batch.set(
                    enrollmentRef,
                    mapOf(
                        "userId" to userId,
                        "courseId" to course.id,
                        "courseTitle" to course.title.take(120),
                        "completedLecturesCount" to completedCount.toLong(),
                        "totalLecturesCount" to totalLectures.toLong(),
                        "progressPercent" to percent,
                        "lastLectureId" to lecture.id,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$userId/lectureProgress/${lecture.id}")
            Result.failure(e)
        }
    }

    suspend fun updateOfflineVaultFlag(
        userId: String,
        courseId: String,
        lecture: Lecture,
        downloaded: Boolean,
    ): Result<Unit> {
        val path = "users/$userId/lectureProgress/${lecture.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val progressRef = db.collection("users").document(userId)
                .collection("lectureProgress").document(lecture.id)
            val snap = progressRef.get().await()
            if (!snap.exists()) {
                progressRef.set(
                    mapOf(
                        "userId" to userId,
                        "courseId" to courseId,
                        "lectureId" to lecture.id,
                        "positionSec" to 0L,
                        "durationSec" to lecture.durationSec.coerceIn(1L, 86400L),
                        "completed" to false,
                        "offlineDownloaded" to downloaded,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                progressRef.update(
                    mapOf(
                        "offlineDownloaded" to downloaded,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun createCourse(
        title: String,
        subtitle: String,
        description: String,
        category: String,
        level: String,
        coverKey: String,
        status: CourseStatus,
        enrollmentMode: EnrollmentMode,
        drmProtected: Boolean,
        instructorId: String,
        instructorName: String,
    ): Result<String> {
        val docRef = db.collection("courses").document()
        return try {
            requireUserId()
            val cleanTitle = title.trim()
            require(cleanTitle.length in 2..120) { "Course title must be 2–120 characters." }

            val validCovers = listOf("homerow", "speed", "accuracy", "compose", "security", "cloud")
            val payload = mapOf(
                "title" to cleanTitle,
                "subtitle" to subtitle.trim().take(240),
                "description" to description.trim().take(2000),
                "category" to category.trim().ifBlank { "Basics" }.take(60),
                "level" to level.takeIf { it in listOf("Beginner", "Intermediate", "Advanced") }.orEmpty().ifBlank { "Beginner" },
                "coverKey" to coverKey.takeIf { it in validCovers }.orEmpty().ifBlank { "homerow" },
                "instructorId" to instructorId,
                "instructorName" to instructorName.trim().ifBlank { "Instructor" }.take(100),
                "status" to status.key,
                "enrollmentMode" to enrollmentMode.key,
                "drmProtected" to drmProtected,
                "lectureCount" to 0L,
                "totalDurationSec" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateCourseDetails(
        courseId: String,
        title: String,
        subtitle: String,
        description: String,
        category: String,
        level: String,
        coverKey: String,
        enrollmentMode: EnrollmentMode,
        drmProtected: Boolean,
    ): Result<Unit> {
        val path = "courses/$courseId"
        return try {
            requireUserId()
            val cleanTitle = title.trim()
            require(cleanTitle.length in 2..120) { "Course title must be 2–120 characters." }

            val validCovers = listOf("homerow", "speed", "accuracy", "compose", "security", "cloud")
            db.collection("courses").document(courseId)
                .update(
                    mapOf(
                        "title" to cleanTitle,
                        "subtitle" to subtitle.trim().take(240),
                        "description" to description.trim().take(2000),
                        "category" to category.trim().ifBlank { "Basics" }.take(60),
                        "level" to level.takeIf { it in listOf("Beginner", "Intermediate", "Advanced") }.orEmpty().ifBlank { "Beginner" },
                        "coverKey" to coverKey.takeIf { it in validCovers }.orEmpty().ifBlank { "homerow" },
                        "enrollmentMode" to enrollmentMode.key,
                        "drmProtected" to drmProtected,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCourseStatus(
        courseId: String,
        newStatus: CourseStatus,
        asAdmin: Boolean = false,
    ): Result<Unit> {
        val path = "courses/$courseId"
        return try {
            val uid = requireUserId()
            val courseRef = db.collection("courses").document(courseId)
            val lecturesQuery = if (asAdmin) {
                courseRef.collection("lectures")
            } else {
                courseRef.collection("lectures").whereEqualTo("instructorId", uid)
            }
            val lecturesSnap = lecturesQuery.get().await()
            val batch = db.batch()
            batch.update(
                courseRef,
                mapOf(
                    "status" to newStatus.key,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            lecturesSnap.documents.forEach { lecDoc ->
                batch.update(
                    lecDoc.reference,
                    mapOf(
                        "courseStatus" to newStatus.key,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCourse(
        courseId: String,
        asAdmin: Boolean = false,
    ): Result<Unit> {
        val path = "courses/$courseId"
        return try {
            val uid = requireUserId()
            val courseRef = db.collection("courses").document(courseId)
            val lectures = (if (asAdmin) {
                courseRef.collection("lectures")
            } else {
                courseRef.collection("lectures").whereEqualTo("instructorId", uid)
            }).get().await()
            val requests = (if (asAdmin) {
                courseRef.collection("enrollmentRequests")
            } else {
                courseRef.collection("enrollmentRequests").whereEqualTo("instructorId", uid)
            }).get().await()

            val batch = db.batch()
            lectures.documents.forEach { batch.delete(it.reference) }
            requests.documents.forEach { batch.delete(it.reference) }
            batch.delete(courseRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addLecture(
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
    ): Result<String> {
        val lectureRef = db.collection("courses").document(course.id).collection("lectures").document()
        return try {
            requireUserId()
            val cleanTitle = title.trim()
            val cleanUrl = videoUrl.trim()
            require(cleanTitle.length in 2..140) { "Lesson title must be 2–140 characters." }
            require(cleanUrl.length in 8..1000 && (cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://"))) {
                "Enter a valid http/https video stream URL."
            }
            val safeDuration = durationSec.coerceIn(1L, 86400L)

            val payload = mapOf(
                "courseId" to course.id,
                "instructorId" to course.instructorId,
                "courseStatus" to course.status,
                "title" to cleanTitle,
                "summary" to summary.trim().take(1000),
                "moduleTitle" to moduleTitle.trim().ifBlank { "Module 1" }.take(100),
                "orderIndex" to orderIndex.coerceIn(0L, 500L),
                "videoUrl" to cleanUrl,
                "drmLicenseUrl" to drmLicenseUrl?.trim()?.takeIf { it.isNotBlank() }?.take(1000),
                "drmScheme" to drmScheme.key,
                "durationSec" to safeDuration,
                "allowOfflineVault" to allowOfflineVault,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }

            val courseRef = db.collection("courses").document(course.id)
            val batch = db.batch()
            batch.set(lectureRef, payload)
            batch.update(
                courseRef,
                mapOf(
                    "lectureCount" to (course.lectureCount + 1L).coerceAtMost(500L),
                    "totalDurationSec" to (course.totalDurationSec + safeDuration).coerceAtMost(3600000L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(lectureRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, lectureRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteLecture(course: Course, lecture: Lecture): Result<Unit> {
        val path = "courses/${course.id}/lectures/${lecture.id}"
        return try {
            requireUserId()
            val batch = db.batch()
            batch.delete(db.collection("courses").document(course.id).collection("lectures").document(lecture.id))
            batch.update(
                db.collection("courses").document(course.id),
                mapOf(
                    "lectureCount" to (course.lectureCount - 1L).coerceAtLeast(0L),
                    "totalDurationSec" to (course.totalDurationSec - lecture.durationSec).coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserRoleAndStatus(
        targetUserId: String,
        newRole: UserRole,
        newStatus: AccountStatus,
    ): Result<Unit> {
        val path = "users/$targetUserId"
        return try {
            val adminUid = requireUserId()
            val batch = db.batch()
            batch.update(
                db.collection("users").document(targetUserId),
                mapOf(
                    "role" to newRole.key,
                    "status" to newStatus.key,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            val adminDocRef = db.collection("admins").document(targetUserId)
            if (newRole == UserRole.ADMIN) {
                batch.set(
                    adminDocRef,
                    mapOf(
                        "uid" to targetUserId,
                        "grantedBy" to adminUid,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
            } else if (targetUserId != adminUid) {
                batch.delete(adminDocRef)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteUserAccount(targetUserId: String): Result<Unit> {
        val path = "users/$targetUserId"
        return try {
            val adminUid = requireUserId()
            check(targetUserId != adminUid) { "Admins cannot delete their own active account." }

            val userRef = db.collection("users").document(targetUserId)
            val enrollments = userRef.collection("enrollments").get().await()
            val progress = userRef.collection("lectureProgress").get().await()
            val devices = userRef.collection("devices").get().await()

            val refsToDelete = buildList {
                enrollments.documents.forEach { add(it.reference) }
                progress.documents.forEach { add(it.reference) }
                devices.documents.forEach { add(it.reference) }
                add(db.collection("admins").document(targetUserId))
                add(userRef)
            }

            refsToDelete.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun updateNotificationSettings(
        userId: String,
        enabled: Boolean,
        fcmToken: String? = null,
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val updates = mutableMapOf<String, Any>(
                "notificationsEnabled" to enabled,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (!fcmToken.isNullOrBlank()) {
                updates["fcmToken"] = fcmToken.take(500)
            }
            db.collection("users").document(userId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun registerOrHeartbeatDevice(
        userId: String,
        identity: DeviceIdentity,
        maxDevices: Int = MAX_DEVICES_PER_USER,
    ): Result<DeviceRegistrationStatus> {
        val path = "users/$userId/devices/${identity.deviceId}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user device registration." }

            val devicesRef = db.collection("users").document(userId).collection("devices")
            val snap = devicesRef.get().await()
            val existing = snap.toObjects(UserDevice::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.lastActiveAt ?: it.createdAt ?: Timestamp(0, 0) }

            val safeName = identity.deviceName.trim().ifBlank { "Android Device" }.take(100)
            val safePlatform = identity.platform.trim().ifBlank { "Android" }.take(60)

            val currentDoc = snap.documents.firstOrNull { it.id == identity.deviceId }
            if (currentDoc != null) {
                currentDoc.reference.update(
                    mapOf(
                        "deviceName" to safeName,
                        "platform" to safePlatform,
                        "lastActiveAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
                Result.success(DeviceRegistrationStatus.Authorized)
            } else if (existing.size < maxDevices) {
                devicesRef.document(identity.deviceId).set(
                    mapOf(
                        "userId" to userId,
                        "deviceId" to identity.deviceId,
                        "deviceName" to safeName,
                        "platform" to safePlatform,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "lastActiveAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
                Result.success(DeviceRegistrationStatus.Authorized)
            } else {
                Result.success(DeviceRegistrationStatus.LimitReached(existing))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeUserDevice(userId: String, deviceId: String): Result<Unit> {
        val path = "users/$userId/devices/$deviceId"
        return try {
            requireUserId()
            db.collection("users").document(userId)
                .collection("devices").document(deviceId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun publishAnnouncement(
        title: String,
        message: String,
        courseId: String?,
        courseTitle: String?,
        authorId: String,
        authorName: String,
        priority: String,
        targetAudience: String,
    ): Result<String> {
        val docRef = db.collection("announcements").document()
        return try {
            requireUserId()
            val cleanTitle = title.trim()
            val cleanMsg = message.trim()
            require(cleanTitle.length in 2..120) { "Title must be 2–120 characters." }
            require(cleanMsg.length in 2..1000) { "Message must be 2–1000 characters." }

            val payload = mapOf(
                "title" to cleanTitle,
                "message" to cleanMsg,
                "courseId" to courseId?.takeIf { it.isNotBlank() }?.take(128),
                "courseTitle" to courseTitle?.takeIf { it.isNotBlank() }?.take(120),
                "authorId" to authorId,
                "authorName" to authorName.trim().ifBlank { "Repeateck Admin" }.take(100),
                "priority" to if (priority == "urgent") "urgent" else "normal",
                "targetAudience" to if (targetAudience in listOf("all", "students", "instructors")) targetAudience else "all",
                "published" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteAnnouncement(announcementId: String): Result<Unit> {
        val path = "announcements/$announcementId"
        return try {
            requireUserId()
            db.collection("announcements").document(announcementId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun seedStarterCurriculum(instructorId: String, instructorName: String): Result<Int> {
        return try {
            requireUserId()
            val safeName = instructorName.trim().ifBlank { "Repeateck Coach" }.take(100)

            val starterCourses = listOf(
                Triple(
                    "course_typing_homerow",
                    mapOf(
                        "title" to "Home Row Foundations",
                        "subtitle" to "Posture, A-S-D-F & J-K-L-; finger placement, and eyes on screen",
                        "description" to "Start touch typing the right way! Learn comfortable sitting posture, keep your fingers anchored on the home row, and reach every key cleanly without looking down.",
                        "category" to "Basics",
                        "level" to "Beginner",
                        "coverKey" to "homerow",
                        "instructorId" to instructorId,
                        "instructorName" to safeName,
                        "status" to CourseStatus.PUBLISHED.key,
                        "enrollmentMode" to EnrollmentMode.AUTO.key,
                        "drmProtected" to true,
                        "lectureCount" to 2L,
                        "totalDurationSec" to 780L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                    listOf(
                        "lec_typing_posture" to mapOf(
                            "courseId" to "course_typing_homerow",
                            "instructorId" to instructorId,
                            "courseStatus" to CourseStatus.PUBLISHED.key,
                            "title" to "1. Posture & Home Row Hand Position",
                            "summary" to "Set your wrists comfortably, feel the F and J bumps, and anchor all eight fingers on the home row.",
                            "moduleTitle" to "Module 1: Finger Placement",
                            "orderIndex" to 0L,
                            "videoUrl" to "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4",
                            "drmScheme" to DrmScheme.AES_VAULT.key,
                            "durationSec" to 420L,
                            "allowOfflineVault" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                        "lec_typing_reaches" to mapOf(
                            "courseId" to "course_typing_homerow",
                            "instructorId" to instructorId,
                            "courseStatus" to CourseStatus.PUBLISHED.key,
                            "title" to "2. Reaching Top & Bottom Rows Smoothly",
                            "summary" to "Practice simple top-row and bottom-row finger reaches while returning straight back to home row.",
                            "moduleTitle" to "Module 2: Key Reaches",
                            "orderIndex" to 1L,
                            "videoUrl" to "https://storage.googleapis.com/exoplayer-test-media-1/mp4/android-screens-25s.mp4",
                            "drmScheme" to DrmScheme.AES_VAULT.key,
                            "durationSec" to 360L,
                            "allowOfflineVault" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                ),
                Triple(
                    "course_typing_speed",
                    mapOf(
                        "title" to "Speed Building & Rhythm",
                        "subtitle" to "Steady cadence, common word patterns & reaching 60+ WPM",
                        "description" to "Move beyond letter-by-letter typing. Build a smooth, relaxed rhythm, recognize high-frequency word patterns, and raise your speed naturally without rushing.",
                        "category" to "Speed",
                        "level" to "Intermediate",
                        "coverKey" to "speed",
                        "instructorId" to instructorId,
                        "instructorName" to safeName,
                        "status" to CourseStatus.PUBLISHED.key,
                        "enrollmentMode" to EnrollmentMode.AUTO.key,
                        "drmProtected" to true,
                        "lectureCount" to 2L,
                        "totalDurationSec" to 1020L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                    listOf(
                        "lec_speed_cadence" to mapOf(
                            "courseId" to "course_typing_speed",
                            "instructorId" to instructorId,
                            "courseStatus" to CourseStatus.PUBLISHED.key,
                            "title" to "1. Building Steady Rhythm Without Pausing",
                            "summary" to "Learn how even spacing between keystrokes makes you faster than short bursts followed by stops.",
                            "moduleTitle" to "Module 1: Flow & Cadence",
                            "orderIndex" to 0L,
                            "videoUrl" to "https://storage.googleapis.com/exoplayer-test-media-1/mp4/android-screens-10s.mp4",
                            "drmScheme" to DrmScheme.AES_VAULT.key,
                            "durationSec" to 480L,
                            "allowOfflineVault" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                        "lec_speed_words" to mapOf(
                            "courseId" to "course_typing_speed",
                            "instructorId" to instructorId,
                            "courseStatus" to CourseStatus.PUBLISHED.key,
                            "title" to "2. High-Frequency Word Drills for 60+ WPM",
                            "summary" to "Drill everyday words and letter pairs so your fingers flow across whole words automatically.",
                            "moduleTitle" to "Module 2: Speed Drills",
                            "orderIndex" to 1L,
                            "videoUrl" to "https://storage.googleapis.com/wvmedia/clear/h264/tears/tears.mpd",
                            "drmScheme" to DrmScheme.AES_VAULT.key,
                            "durationSec" to 540L,
                            "allowOfflineVault" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                ),
                Triple(
                    "course_typing_accuracy",
                    mapOf(
                        "title" to "Precision & Error-Free Typing",
                        "subtitle" to "Fix common finger slips, numbers, punctuation & muscle memory",
                        "description" to "Speed means more when your typing stays clean. Train reliable finger memory for tricky keys, punctuation, and error recovery.",
                        "category" to "Accuracy",
                        "level" to "Beginner",
                        "coverKey" to "accuracy",
                        "instructorId" to instructorId,
                        "instructorName" to safeName,
                        "status" to CourseStatus.PUBLISHED.key,
                        "enrollmentMode" to EnrollmentMode.AUTO.key,
                        "drmProtected" to true,
                        "lectureCount" to 1L,
                        "totalDurationSec" to 450L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                    listOf(
                        "lec_accuracy_slips" to mapOf(
                            "courseId" to "course_typing_accuracy",
                            "instructorId" to instructorId,
                            "courseStatus" to CourseStatus.PUBLISHED.key,
                            "title" to "1. Fixing Finger Slips & Muscle Memory",
                            "summary" to "Spot your most frequent mistyped letters and practice targeted drills for 98%+ accuracy.",
                            "moduleTitle" to "Module 1: Accuracy Habits",
                            "orderIndex" to 0L,
                            "videoUrl" to "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4",
                            "drmScheme" to DrmScheme.AES_VAULT.key,
                            "durationSec" to 450L,
                            "allowOfflineVault" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                )
            )

            val publishedIds = db.collection("courses")
                .whereEqualTo("status", CourseStatus.PUBLISHED.key)
                .get()
                .await()
                .documents
                .map { it.id }
                .toSet()
            val ownIds = runCatching {
                db.collection("courses")
                    .whereEqualTo("instructorId", instructorId)
                    .get()
                    .await()
                    .documents
                    .map { it.id }
                    .toSet()
            }.getOrDefault(emptySet())
            val existingCourseIds = publishedIds + ownIds

            val existingAnnIds = runCatching {
                db.collection("announcements")
                    .whereEqualTo("published", true)
                    .get()
                    .await()
                    .documents
                    .map { it.id }
                    .toSet()
            }.getOrDefault(emptySet())

            val batch = db.batch()
            var seededCourses = 0
            var hasWrites = false

            for ((courseId, coursePayload, lectures) in starterCourses) {
                if (courseId !in existingCourseIds) {
                    val courseRef = db.collection("courses").document(courseId)
                    batch.set(courseRef, coursePayload)
                    for ((lecId, lecPayload) in lectures) {
                        batch.set(courseRef.collection("lectures").document(lecId), lecPayload)
                    }
                    seededCourses++
                    hasWrites = true
                }
            }

            if ("ann_repeateck_welcome" !in existingAnnIds) {
                val annRef = db.collection("announcements").document("ann_repeateck_welcome")
                batch.set(
                    annRef,
                    mapOf(
                        "title" to "Welcome to Repeateck!",
                        "message" to "Learn it. Type it. Master it. Start with Home Row Foundations and save lessons inside the app for offline practice.",
                        "courseId" to "course_typing_homerow",
                        "courseTitle" to "Home Row Foundations",
                        "authorId" to instructorId,
                        "authorName" to safeName,
                        "priority" to "normal",
                        "targetAudience" to "all",
                        "published" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                hasWrites = true
            }

            if (hasWrites) {
                batch.commit().await()
            }
            Result.success(seededCourses)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "courses")
            Result.failure(e)
        }
    }

    companion object {
        const val BOOTSTRAPPED_ADMIN_EMAIL = "mustafaasmael1234@gmail.com"
        const val MAX_DEVICES_PER_USER = 2
    }
}
