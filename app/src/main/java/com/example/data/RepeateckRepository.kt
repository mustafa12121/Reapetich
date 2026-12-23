package com.example.data

import android.content.Context
import android.net.Uri
import com.example.R
import com.example.model.AccountStatus
import com.example.model.Announcement
import com.example.model.Coupon
import com.example.model.Course
import com.example.model.CourseCategory
import com.example.model.CourseOrder
import com.example.model.CourseRating
import com.example.model.CourseTag
import com.example.model.CourseStatus
import com.example.model.DrmScheme
import com.example.model.Enrollment
import com.example.model.EnrollmentMode
import com.example.model.EnrollmentRequest
import com.example.model.EnrollmentRequestStatus
import com.example.model.Lecture
import com.example.model.LectureContentType
import com.example.model.LectureProgress
import com.example.model.OrderStatus
import com.example.model.PublicProfile
import com.example.model.PaymentMethod
import com.example.model.UserAccount
import com.example.model.UserDevice
import com.example.model.UserRole
import com.example.security.DeviceIdentity
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.tasks.await

/** Item 38: an active order already exists for this student+course. */
class DuplicateActiveOrderException(val existingStatus: OrderStatus) :
    IllegalStateException("Active order already exists: ${existingStatus.key}")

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
                syncPublicProfile(uid, created.displayName, created.photoUrl, created.bio, created.role)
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
                syncPublicProfile(
                    uid = uid,
                    displayName = if (needsNameSync && authDisplayName != null) authDisplayName else existing.displayName,
                    photoUrl = existing.photoUrl,
                    bio = existing.bio,
                    role = if (needsRolePromo) UserRole.ADMIN.key else existing.role,
                )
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

    /**
     * Best-effort sync of the public-safe profile (name/photo/bio/role
     * only — never email/phone) into "publicProfiles" for trainer
     * pages. Failures are swallowed so sign-in/profile save never
     * break before the matching Firestore rules are deployed; the
     * next sign-in re-syncs.
     */
    private suspend fun syncPublicProfile(
        uid: String,
        displayName: String,
        photoUrl: String?,
        bio: String,
        role: String,
    ) {
        runCatching {
            val payload = mutableMapOf<String, Any>(
                "uid" to uid,
                "displayName" to displayName.trim().ifBlank { "Learner" }.take(100),
                "bio" to bio.trim().take(300),
                "role" to role,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val cleanPhoto = photoUrl?.trim()?.take(500)
            if (cleanPhoto.isNullOrBlank()) {
                payload["photoUrl"] = FieldValue.delete()
            } else {
                payload["photoUrl"] = cleanPhoto
            }
            // Bounded: an offline Firestore write await can hang until
            // the server acks; never let profile sync stall sign-in.
            withTimeoutOrNull(5_000) {
                db.collection("publicProfiles").document(uid)
                    .set(payload, SetOptions.merge()).await()
            }
        }
    }

    /** All public trainer profiles (signed-in read; public-safe fields only). */
    fun observePublicProfiles(): Flow<List<PublicProfile>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("publicProfiles")
                .snapshots()
                .map { snap ->
                    snap.toObjects(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                // Item 31: before the publicProfiles rules deploy this
                // query is denied; degrade to "no public profiles"
                // (trainer pages fall back to course instructorName)
                // instead of a permanent error state.
                .catch { error ->
                    val code = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()?.code
                    if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        emit(emptyList())
                    } else {
                        throw error
                    }
                }
                .logAndRethrow("publicProfiles", uid)
        )
    }

    fun observePublicProfile(trainerId: String): Flow<PublicProfile?> = flow {
        val uid = requireUserId()
        require(trainerId.isNotBlank()) { "Trainer ID must not be blank" }
        emitAll(
            db.collection("publicProfiles").document(trainerId)
                .snapshots()
                .map { snap ->
                    snap.toObject(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logAndRethrow("publicProfiles/$trainerId", uid)
        )
    }

    /**
     * Best-effort +1 to a course's public studentsCount after a NEW
     * enrollment was created by the student themself. Separate from
     * the enrollment write so enrolling never breaks before the
     * matching rules deploy; instructor/admin reconcile (below)
     * corrects any missed increment.
     */
    private suspend fun incrementStudentsCountBestEffort(courseId: String, userId: String) {
        runCatching {
            // Atomic pair: course +1 AND enrollment marked counted.
            // Rules only allow the +1 while the enrollment is not yet
            // marked counted, so it cannot be repeated to inflate.
            val batch = db.batch()
            batch.update(
                db.collection("courses").document(courseId),
                mapOf(
                    "studentsCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.update(
                db.collection("users").document(userId)
                    .collection("enrollments").document(courseId),
                mapOf(
                    "studentsCounted" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
        }
    }

    /**
     * Reconcile a course's studentsCount with the real enrollment
     * count (collection group). Only the course instructor/admin may
     * list those enrollments, so this runs from their sessions and
     * fixes counts that were stale (pre-22-Dec enrollments were
     * never counted) or missed an increment.
     */
    suspend fun reconcileStudentsCount(course: Course): Result<Unit> {
        return try {
            requireUserId()
            val actual = countCourseEnrollments(course.id).getOrThrow()
            if (actual != course.studentsCount) {
                db.collection("courses").document(course.id).update(
                    mapOf(
                        "studentsCount" to actual,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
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


    fun observeCategories(): Flow<List<CourseCategory>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("categories")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CourseCategory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareBy<CourseCategory> { it.sortOrder }.thenBy { it.name.lowercase() })
                }
                .logAndRethrow("categories", uid)
        )
    }

    suspend fun saveCategory(categoryId: String?, name: String, nameAr: String, asAdmin: Boolean = false): Result<String> {
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(60)
            require(cleanName.length in 2..60) { "Category name must be 2-60 characters." }
            val ref = if (categoryId.isNullOrBlank()) {
                db.collection("categories").document()
            } else {
                db.collection("categories").document(categoryId)
            }
            val payload = mutableMapOf<String, Any>(
                "name" to cleanName,
                "nameAr" to nameAr.trim().take(60),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (categoryId.isNullOrBlank()) {
                payload["sortOrder"] = System.currentTimeMillis() / 1000L
                payload["createdBy"] = uid
                payload["createdAt"] = FieldValue.serverTimestamp()
                ref.set(payload).await()
            } else {
                ref.update(payload).await()
                // Keep denormalized course category names in sync.
                val courses = (if (asAdmin) {
                    db.collection("courses").whereEqualTo("categoryId", categoryId)
                } else {
                    db.collection("courses").whereEqualTo("categoryId", categoryId)
                        .whereEqualTo("instructorId", uid)
                }).get().await()
                courses.documents.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { doc ->
                        batch.update(doc.reference, mapOf(
                            "category" to cleanName,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ))
                    }
                    batch.commit().await()
                }
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "categories")
            Result.failure(e)
        }
    }

    suspend fun deleteCategory(categoryId: String, asAdmin: Boolean = false): Result<Unit> {
        return try {
            val uid = requireUserId()
            val courses = (if (asAdmin) {
                db.collection("courses").whereEqualTo("categoryId", categoryId)
            } else {
                db.collection("courses").whereEqualTo("categoryId", categoryId)
                    .whereEqualTo("instructorId", uid)
            }).get().await()
            courses.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc ->
                    batch.update(doc.reference, mapOf(
                        "category" to "General",
                        "categoryId" to "",
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ))
                }
                batch.commit().await()
            }
            db.collection("categories").document(categoryId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "categories/$categoryId")
            Result.failure(e)
        }
    }

    /** Courses carrying a field value, scoped to own courses unless admin. */
    private suspend fun coursesWhere(field: String, value: String, asAdmin: Boolean, uid: String) =
        (if (asAdmin) {
            db.collection("courses").whereEqualTo(field, value)
        } else {
            db.collection("courses").whereEqualTo(field, value)
                .whereEqualTo("instructorId", uid)
        }).get().await()

    private suspend fun batchUpdateCourses(
        docs: List<com.google.firebase.firestore.DocumentSnapshot>,
        fields: Map<String, Any>,
    ) {
        docs.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { doc ->
                batch.update(doc.reference, fields + ("updatedAt" to FieldValue.serverTimestamp()))
            }
            batch.commit().await()
        }
    }

    /**
     * Legacy category (a name on courses, no categories doc): saving it
     * creates the category and points those courses at it.
     */
    suspend fun promoteLegacyCategory(
        oldName: String, name: String, nameAr: String, asAdmin: Boolean = false,
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(60)
            require(cleanName.length in 2..60) { "Category name must be 2-60 characters." }
            val ref = db.collection("categories").document()
            ref.set(mapOf(
                "name" to cleanName,
                "nameAr" to nameAr.trim().take(60),
                "sortOrder" to System.currentTimeMillis() / 1000L,
                "createdBy" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )).await()
            val courses = coursesWhere("category", oldName, asAdmin, uid)
            batchUpdateCourses(courses.documents, mapOf(
                "category" to cleanName, "categoryId" to ref.id,
            ))
            Result.success(Unit)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "categories")
            Result.failure(e)
        }
    }

    /** Delete a legacy category name: its courses move to General. */
    suspend fun deleteLegacyCategory(name: String, asAdmin: Boolean = false): Result<Unit> {
        return try {
            val uid = requireUserId()
            val courses = coursesWhere("category", name, asAdmin, uid)
            batchUpdateCourses(courses.documents, mapOf(
                "category" to "General", "categoryId" to "",
            ))
            Result.success(Unit)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "categories")
            Result.failure(e)
        }
    }

    /**
     * Rename a tag everywhere it appears: the course tags list and/or the
     * legacy level value carrying the same name.
     */
    suspend fun renameTag(oldTag: String, newTag: String, asAdmin: Boolean = false): Result<Unit> {
        return try {
            val uid = requireUserId()
            val clean = newTag.trim().take(40)
            require(clean.length in 2..40) { "Tag must be 2-40 characters." }
            val tagged = (if (asAdmin) {
                db.collection("courses").whereArrayContains("tags", oldTag)
            } else {
                db.collection("courses").whereArrayContains("tags", oldTag)
                    .whereEqualTo("instructorId", uid)
            }).get().await()
            tagged.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc ->
                    batch.update(doc.reference, mapOf(
                        "tags" to FieldValue.arrayRemove(oldTag),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ))
                }
                batch.commit().await()
                val batch2 = db.batch()
                chunk.forEach { doc ->
                    batch2.update(doc.reference, mapOf("tags" to FieldValue.arrayUnion(clean)))
                }
                batch2.commit().await()
            }
            val leveled = coursesWhere("level", oldTag, asAdmin, uid)
            batchUpdateCourses(leveled.documents, mapOf("level" to clean))
            syncTagDocs(oldTag, clean)
            Result.success(Unit)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "courses")
            Result.failure(e)
        }
    }

    /** Delete a tag: removed from tags lists; level carrying it resets. */
    suspend fun deleteTag(tag: String, asAdmin: Boolean = false): Result<Unit> {
        return try {
            val uid = requireUserId()
            val tagged = (if (asAdmin) {
                db.collection("courses").whereArrayContains("tags", tag)
            } else {
                db.collection("courses").whereArrayContains("tags", tag)
                    .whereEqualTo("instructorId", uid)
            }).get().await()
            tagged.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc ->
                    batch.update(doc.reference, mapOf(
                        "tags" to FieldValue.arrayRemove(tag),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ))
                }
                batch.commit().await()
            }
            val leveled = coursesWhere("level", tag, asAdmin, uid)
            batchUpdateCourses(leveled.documents, mapOf("level" to "Beginner"))
            syncTagDocs(tag, null)
            Result.success(Unit)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "courses")
            Result.failure(e)
        }
    }

    fun observeTags(): Flow<List<CourseTag>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("tags")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CourseTag::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.name.isNotBlank() }
                        .sortedBy { it.name.lowercase() }
                }
                .logAndRethrow("tags", uid)
        )
    }

    /** Add a standalone tag (admin-managed) so it exists before any course uses it. */
    suspend fun addTag(name: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            val clean = name.trim().take(40)
            require(clean.length in 2..40) { "Tag must be 2-40 characters." }
            val existing = db.collection("tags").whereEqualTo("name", clean).limit(1).get().await()
            if (!existing.isEmpty) return Result.success(Unit)
            db.collection("tags").document().set(mapOf(
                "name" to clean,
                "createdBy" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )).await()
            Result.success(Unit)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "tags")
            Result.failure(e)
        }
    }

    private suspend fun syncTagDocs(oldTag: String, newTag: String?) {
        val docs = db.collection("tags").whereEqualTo("name", oldTag).get().await()
        docs.documents.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { doc ->
                if (newTag == null) batch.delete(doc.reference)
                else batch.update(doc.reference, mapOf(
                    "name" to newTag,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ))
            }
            batch.commit().await()
        }
        if (newTag != null && docs.isEmpty) addTag(newTag)
    }

    /** Mark announcements seen up to now; badge counts only newer ones. */
    suspend fun markAnnouncementsSeen(userId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("users").document(userId).update(
                mapOf(
                    "announcementsLastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId")
            Result.failure(e)
        }
    }

    /**
     * Only announcements targeted at the signed-in user: recipientIds
     * is snapshotted at send time (audience role, or students enrolled
     * in the chosen course), plus the author. Badge, Updates list and
     * local notifications all derive from this, so targeting applies
     * everywhere. Legacy announcements without recipientIds are no
     * longer shown here (admins still see them in the admin list).
     */
    fun observePublishedAnnouncements(): Flow<List<Announcement>> = flow {
        val uid = requireUserId()
        val path = "announcements"
        emitAll(
            db.collection("announcements")
                .whereArrayContains("recipientIds", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Announcement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.published }
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                // Item 31: until the v8 recipientIds rules deploy, this
                // query is PERMISSION_DENIED under the old rules. Fall
                // back to the pre-v8 published query (client-filtered
                // to targeted-or-legacy announcements) so Updates keeps
                // working instead of erroring/freezing. Once the new
                // rules deploy the primary query succeeds and the
                // fallback is never used; under new rules the legacy
                // query would be denied, which the retry layer handles.
                .catch { error ->
                    val code = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()?.code
                    if (code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw error
                    emitAll(
                        db.collection("announcements")
                            .whereEqualTo("published", true)
                            .snapshots()
                            .map { snap ->
                                snap.toObjects(Announcement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                                    .filter { it.recipientIds.isEmpty() || uid in it.recipientIds }
                                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                            }
                    )
                }
                .logAndRethrow(path, uid)
        )
    }

    /** Every announcement, for the admin dashboard only (rules: admin). */
    fun observeAllAnnouncements(): Flow<List<Announcement>> = flow {
        val uid = requireUserId()
        val path = "announcements"
        emitAll(
            db.collection("announcements")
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
                    "studentsCounted" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
                incrementStudentsCountBestEffort(course.id, userId)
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
                    "courseTitle" to course.title.ifBlank { "Computer Course" }.take(120),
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
                batch.update(
                    db.collection("courses").document(course.id),
                    mapOf(
                        "studentsCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                batch.set(
                    enrollmentRef,
                    mapOf(
                        "userId" to request.userId,
                        "courseId" to course.id,
                        "courseTitle" to course.title.ifBlank { "Computer Course" }.take(120),
                        "completedLecturesCount" to 0L,
                        "totalLecturesCount" to course.lectureCount.coerceIn(0L, 500L),
                        "progressPercent" to 0L,
                        "studentsCounted" to true,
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

    // ---- Commerce: orders, coupons, payment proof (21 Dec 2026) ----
    // Orders live in the top-level "orders" collection so admins can review
    // bank-transfer receipts. Firestore rules must allow: student creates/reads
    // own orders, admin/instructor reads and updates orders for review.

    fun observeMyOrders(userId: String): Flow<List<CourseOrder>> = flow {
        val uid = requireUserId()
        val path = "orders"
        emitAll(
            db.collection("orders").whereEqualTo("userId", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CourseOrder::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(path, uid)
        )
    }

    fun observeAllOrders(): Flow<List<CourseOrder>> = flow {
        val uid = requireUserId()
        val path = "orders"
        emitAll(
            db.collection("orders")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CourseOrder::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(path, uid)
        )
    }

    /** All coupons for the admin discount-codes page (rules: admin list only). */
    fun observeCoupons(): Flow<List<Coupon>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("coupons")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Coupon::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareByDescending<Coupon> { it.active }.thenBy { it.code.ifBlank { it.id } })
                }
                .logAndRethrow("coupons", uid)
        )
    }

    /**
     * Create or update a coupon. The document id is the uppercase code, so
     * codes are unique; renaming a code creates the new doc (preserving
     * usedCount/createdAt) and deletes the old one. Admin-only via rules
     * and the ViewModel guard.
     */
    suspend fun saveCoupon(
        originalCode: String?,
        code: String,
        discountPercent: Long,
        active: Boolean,
        courseIds: List<String>,
        expiresAtMillis: Long?,
        usageLimit: Long,
    ): Result<String> {
        val safeCode = code.trim().uppercase()
        return try {
            requireUserId()
            require(safeCode.matches(Regex("[A-Z0-9_-]{3,40}"))) { "Invalid coupon code." }
            require(discountPercent in 1L..100L) { "Discount percent must be 1-100." }
            require(usageLimit in 0L..1_000_000L) { "Invalid usage limit." }
            val cleanCourseIds = courseIds.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(100)
            val ref = db.collection("coupons").document(safeCode)
            val existingSnap = ref.get().await()
            val isRename = !originalCode.isNullOrBlank() && originalCode.uppercase() != safeCode
            require(originalCode.isNullOrBlank() || isRename || existingSnap.exists()) { "Coupon not found." }
            require(!(originalCode.isNullOrBlank() && existingSnap.exists())) { "Coupon code already exists." }
            require(!(isRename && existingSnap.exists())) { "Coupon code already exists." }
            val previous = when {
                isRename -> db.collection("coupons").document(originalCode!!.uppercase()).get().await()
                    .toObject(Coupon::class.java)
                existingSnap.exists() -> existingSnap.toObject(Coupon::class.java)
                else -> null
            }
            val payload = mutableMapOf<String, Any>(
                "code" to safeCode,
                "discountPercent" to discountPercent,
                "active" to active,
                "courseIds" to cleanCourseIds,
                "usageLimit" to usageLimit,
                "usedCount" to (previous?.usedCount ?: 0L),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (cleanCourseIds.size == 1) payload["courseId"] = cleanCourseIds.first()
            if (expiresAtMillis != null) {
                payload["expiresAt"] = Timestamp(java.util.Date(expiresAtMillis))
            }
            if (previous?.createdAt != null) {
                payload["createdAt"] = previous.createdAt
            } else {
                payload["createdAt"] = FieldValue.serverTimestamp()
            }
            val batch = db.batch()
            batch.set(ref, payload)
            if (isRename) {
                batch.delete(db.collection("coupons").document(originalCode!!.uppercase()))
            } else if (cleanCourseIds.size != 1 || expiresAtMillis == null) {
                // set() above already replaces the doc, dropping stale
                // courseId/expiresAt fields.
            }
            batch.commit().await()
            Result.success(safeCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "coupons/$safeCode")
            Result.failure(e)
        }
    }

    suspend fun setCouponActive(code: String, active: Boolean): Result<Unit> {
        val safeCode = code.trim().uppercase()
        return try {
            requireUserId()
            db.collection("coupons").document(safeCode).update(
                mapOf("active" to active, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "coupons/$safeCode")
            Result.failure(e)
        }
    }

    suspend fun deleteCoupon(code: String): Result<Unit> {
        val safeCode = code.trim().uppercase()
        return try {
            requireUserId()
            db.collection("coupons").document(safeCode).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "coupons/$safeCode")
            Result.failure(e)
        }
    }

    /** Returns the coupon discount percent, or null if invalid/inactive/expired/exhausted/wrong course. */
    suspend fun validateCoupon(code: String, courseId: String): Result<Long?> {
        val safeCode = code.trim().uppercase().take(40)
        val path = "coupons/$safeCode"
        return try {
            requireUserId()
            if (safeCode.isBlank()) return Result.success(null)
            val snap = db.collection("coupons").document(safeCode).get().await()
            if (!snap.exists()) return Result.success(null)
            val coupon = snap.toObject(Coupon::class.java) ?: return Result.success(null)
            if (!coupon.isUsableNow() || !coupon.appliesTo(courseId)) {
                Result.success(null)
            } else {
                Result.success(coupon.discountPercent.coerceIn(1L, 100L))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    // ---- Course ratings (item 41, 23 Dec 2026) ----
    // One rating per student per course at
    // courses/{courseId}/ratings/{userId}. Only a student who has
    // COMPLETED the course (enrolled + at least one lecture + every
    // lecture completed) may rate; the instructor cannot rate their
    // own course. The course aggregate (rating average, ratingCount,
    // ratingSum) is updated in the same transaction, handling a
    // changed rating by its delta so the count does not grow.

    /** The signed-in student's own rating of a course, live. */
    fun observeMyCourseRating(courseId: String): Flow<CourseRating?> = flow {
        val uid = requireUserId()
        val path = "courses/$courseId/ratings/$uid"
        emitAll(
            db.collection("courses").document(courseId)
                .collection("ratings").document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            CourseRating::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .logAndRethrow(path, uid)
        )
    }

    suspend fun submitCourseRating(course: Course, stars: Long): Result<Unit> {
        val path = "courses/${course.id}/ratings"
        return try {
            val uid = requireUserId()
            require(course.id.isNotBlank()) { "Course ID must not be blank" }
            require(stars in 1L..5L) { "Rating must be 1-5 stars." }
            require(course.instructorId != uid) { "You cannot rate your own course." }
            // Completion is re-checked here from live data, not trusted
            // from the UI: enrolled, lectures exist, and every lecture
            // has a completed progress doc for this student.
            val enrollmentSnap = db.collection("users").document(uid)
                .collection("enrollments").document(course.id).get().await()
            check(enrollmentSnap.exists()) { "Enroll in the course before rating it." }
            // Item 43: match the UI/rules criteria exactly. UI lists
            // only PUBLISHED lectures and progress by lectureId; rules
            // check the enrollment summary (100%). The old repo check
            // counted unpublished lectures too and required the
            // progress doc's courseId field to match, so a legacy
            // progress doc (blank/stale courseId, never repaired on
            // update) or a draft lecture blocked rating at 100%.
            val lectureIds = db.collection("courses").document(course.id)
                .collection("lectures").get().await().documents
                .filter { it.getString("courseStatus") == CourseStatus.PUBLISHED.key }
                .map { it.id }
            val summaryTotal = enrollmentSnap.getLong("totalLecturesCount") ?: 0L
            val summaryDone = enrollmentSnap.getLong("completedLecturesCount") ?: 0L
            val summaryComplete = summaryTotal > 0L && summaryDone >= summaryTotal &&
                (enrollmentSnap.getLong("progressPercent") ?: 0L) >= 100L
            // No courseId filter: match by document id OR lectureId
            // field, so legacy progress docs still count.
            val completedIds = db.collection("users").document(uid)
                .collection("lectureProgress")
                .get().await().documents
                .filter { it.getBoolean("completed") == true }
                .flatMap { listOf(it.id, it.getString("lectureId").orEmpty()) }
                .toSet()
            val progressComplete = lectureIds.isNotEmpty() &&
                lectureIds.all { it in completedIds }
            check(summaryComplete || progressComplete) {
                "Complete all lessons before rating this course."
            }
            // If progress proves completion but the summary is stale
            // (legacy), repair it so the rules check passes too.
            if (!summaryComplete && progressComplete) {
                db.collection("users").document(uid)
                    .collection("enrollments").document(course.id)
                    .update(
                        mapOf(
                            "completedLecturesCount" to lectureIds.size.toLong(),
                            "totalLecturesCount" to lectureIds.size.toLong(),
                            "progressPercent" to 100L,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
            }
            val courseRef = db.collection("courses").document(course.id)
            val ratingRef = courseRef.collection("ratings").document(uid)
            db.runTransaction { transaction ->
                // All reads first.
                val courseSnap = transaction.get(courseRef)
                val ratingSnap = transaction.get(ratingRef)
                check(courseSnap.exists()) { "Course no longer exists." }
                check(courseSnap.getString("instructorId") != uid) {
                    "You cannot rate your own course."
                }
                val oldStars = if (ratingSnap.exists()) {
                    (ratingSnap.getLong("stars") ?: 0L).coerceIn(0L, 5L)
                } else {
                    0L
                }
                val oldCount = (courseSnap.getLong("ratingCount") ?: 0L).coerceAtLeast(0L)
                // Legacy courses may have an average/count without a
                // stored sum; derive it once, then keep it exact.
                val oldSum = courseSnap.getLong("ratingSum")
                    ?: Math.round((courseSnap.getDouble("rating") ?: 0.0) * oldCount)
                val newCount = if (ratingSnap.exists()) oldCount.coerceAtLeast(1L) else oldCount + 1L
                val newSum = (oldSum + stars - oldStars).coerceIn(newCount, newCount * 5L)
                val newAverage = if (newCount > 0L) newSum.toDouble() / newCount.toDouble() else 0.0
                val ratingPayload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "courseId" to course.id,
                    "instructorId" to (courseSnap.getString("instructorId") ?: course.instructorId),
                    "stars" to stars,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (ratingSnap.exists()) {
                    ratingSnap.getTimestamp("createdAt")?.let { ratingPayload["createdAt"] = it }
                        ?: ratingPayload.put("createdAt", FieldValue.serverTimestamp())
                } else {
                    ratingPayload["createdAt"] = FieldValue.serverTimestamp()
                }
                transaction.set(ratingRef, ratingPayload)
                transaction.update(
                    courseRef,
                    mapOf(
                        "rating" to newAverage,
                        "ratingCount" to newCount,
                        "ratingSum" to newSum,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /** Deterministic active-order marker (item 38): one per student+course. */
    private fun activeOrderRef(userId: String, courseId: String) =
        db.collection("activeOrders").document("${userId}__${courseId}")

    private fun activeOrderPayload(userId: String, courseId: String, orderId: String, status: OrderStatus) =
        mapOf(
            "userId" to userId,
            "courseId" to courseId,
            "orderId" to orderId,
            "status" to status.key,
            "updatedAt" to FieldValue.serverTimestamp(),
        )

    /**
     * Creates an order. Totals are recomputed here from the course fields so
     * the client UI cannot set its own price. WhatsApp-receipt orders start
     * PENDING_REVIEW: the student sends the receipt on WhatsApp and the
     * admin approves after Mustafa confirms it.
     */
    suspend fun createOrder(
        userId: String,
        course: Course,
        studentName: String,
        studentEmail: String?,
        certificateLocal: Boolean,
        certificateIntl: Boolean,
        couponCode: String?,
        couponDiscountPercent: Long,
        paymentMethod: PaymentMethod,
        paymentProofNote: String?,
    ): Result<String> {
        val path = "orders"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user order." }
            require(course.id.isNotBlank()) { "Course ID must not be blank" }
            // Item 38: no second active order for the same course.
            // Pre-query catches legacy duplicates (no marker yet); the
            // marker read inside the transaction closes the race.
            val existingActive = db.collection("orders")
                .whereEqualTo("userId", userId)
                .whereEqualTo("courseId", course.id)
                .get().await().documents
                .map { OrderStatus.fromKey(it.getString("status")) }
                .firstOrNull { it.isActive }
            if (existingActive != null) throw DuplicateActiveOrderException(existingActive)

            // priceSdg is the ORIGINAL price; the course discount is
            // applied here so checkout totals always use the new price.
            val coursePriceSdg = course.discountedPriceSdg.coerceAtLeast(0L)
            val coursePriceUsdCents = course.discountedPriceUsdCents.coerceAtLeast(0L)
            val safeCertificateLocal = certificateLocal && course.certificateAvailable
            val safeCertificateIntl = certificateIntl && course.certificateAvailable
            val certificateTotalSdg =
                (if (safeCertificateLocal) course.certificateLocalPriceSdg.coerceAtLeast(0L) else 0L) +
                    (if (safeCertificateIntl) course.certificateIntlPriceSdg.coerceAtLeast(0L) else 0L)
            val safeProofNote = paymentProofNote?.trim()?.takeIf { it.isNotBlank() }?.take(300)
            val status = if (paymentMethod == PaymentMethod.WHATSAPP_RECEIPT ||
                (paymentMethod == PaymentMethod.BANK_TRANSFER && safeProofNote != null)
            ) {
                OrderStatus.PENDING_REVIEW
            } else {
                OrderStatus.AWAITING_PAYMENT
            }
            val safeCouponCode = couponCode?.trim()?.uppercase()?.takeIf { it.isNotBlank() }?.take(40)
            val docRef = db.collection("orders").document()
            // Re-validate the coupon inside the transaction (never trust the
            // percent passed from the UI) and consume one use atomically, so
            // active/expiry/course/usage-limit all hold at order time.
            val markerRef = activeOrderRef(userId, course.id)
            db.runTransaction { transaction ->
                // All reads first.
                val markerSnap = transaction.get(markerRef)
                if (markerSnap.exists()) {
                    val markerStatus = OrderStatus.fromKey(markerSnap.getString("status"))
                    if (markerStatus.isActive) {
                        throw DuplicateActiveOrderException(markerStatus)
                    }
                }
                var safeCouponPercent = 0L
                if (safeCouponCode != null) {
                    val couponRef = db.collection("coupons").document(safeCouponCode)
                    val coupon = transaction.get(couponRef).toObject(Coupon::class.java)
                    require(coupon != null && coupon.isUsableNow() && coupon.appliesTo(course.id)) {
                        "Coupon is not valid for this course."
                    }
                    safeCouponPercent = coupon.discountPercent.coerceIn(1L, 100L)
                    transaction.update(
                        couponRef,
                        mapOf(
                            "usedCount" to coupon.usedCount + 1L,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
                // Item 40: coupon percent applies to the TOTAL —
                // discounted course price + selected certificates.
                // (Certificates are SDG-only, so the USD total is the
                // course USD price with the coupon applied.)
                val subtotalSdg = coursePriceSdg + certificateTotalSdg
                val couponDiscountSdg = subtotalSdg * safeCouponPercent / 100L
                val couponDiscountUsdCents = coursePriceUsdCents * safeCouponPercent / 100L
                val totalSdg = (subtotalSdg - couponDiscountSdg).coerceAtLeast(0L)
                val totalUsdCents = (coursePriceUsdCents - couponDiscountUsdCents).coerceAtLeast(0L)
                val payload = mapOf(
                    "userId" to userId,
                    "courseId" to course.id,
                    "courseTitle" to course.title.take(120),
                    "instructorId" to course.instructorId,
                    "studentName" to studentName.trim().ifBlank { "Repeateck Learner" }.take(100),
                    "studentEmail" to studentEmail?.trim()?.takeIf { it.isNotBlank() }?.take(150),
                    "coursePriceSdg" to coursePriceSdg,
                    "coursePriceUsdCents" to coursePriceUsdCents,
                    "subtotalSdg" to subtotalSdg,
                    "discountSdg" to couponDiscountSdg,
                    "couponCode" to safeCouponCode,
                    "couponDiscountPercent" to safeCouponPercent,
                    "certificateLocal" to safeCertificateLocal,
                    "certificateIntl" to safeCertificateIntl,
                    "certificateTotalSdg" to certificateTotalSdg,
                    "totalSdg" to totalSdg,
                    "totalUsdCents" to totalUsdCents,
                    "paymentMethod" to paymentMethod.key,
                    "status" to status.key,
                    "paymentProofNote" to safeProofNote,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                transaction.set(docRef, payload)
                // Claim the unique active-order slot atomically (rules
                // require this marker to match the new order).
                transaction.set(markerRef, activeOrderPayload(userId, course.id, docRef.id, status))
                null
            }.await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /** Attach/replace receipt proof. proofUrl is null until storage upload is connected. */
    suspend fun submitPaymentProof(
        orderId: String,
        proofUrl: String?,
        proofNote: String?,
    ): Result<Unit> {
        val path = "orders/$orderId"
        return try {
            requireUserId()
            val orderRef = db.collection("orders").document(orderId)
            val orderSnap = orderRef.get().await()
            check(orderSnap.exists()) { "Order no longer exists." }
            val updates = mutableMapOf<String, Any>(
                "status" to OrderStatus.PENDING_REVIEW.key,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            proofUrl?.trim()?.takeIf { it.isNotBlank() }?.let { updates["paymentProofUrl"] = it.take(500) }
            proofNote?.trim()?.takeIf { it.isNotBlank() }?.let { updates["paymentProofNote"] = it.take(300) }
            val ownerId = orderSnap.getString("userId").orEmpty()
            val orderedCourseId = orderSnap.getString("courseId").orEmpty()
            val batch = db.batch()
            batch.update(orderRef, updates)
            if (ownerId.isNotBlank() && orderedCourseId.isNotBlank()) {
                batch.set(
                    activeOrderRef(ownerId, orderedCourseId),
                    activeOrderPayload(ownerId, orderedCourseId, orderId, OrderStatus.PENDING_REVIEW)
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

    /**
     * Change an order's status (items 33-34, fixed 39). Admin or orders
     * manager (rules enforce; instructor review of own-course orders
     * also kept). Atomic (single transaction, order re-read inside):
     * - -> APPROVED enrolls the student (enrollment with sourceOrderId
     *   + studentsCount+1 if new/uncounted).
     * - Leaving APPROVED (cancelled/rejected/pending/awaiting) ALWAYS
     *   deletes the enrollment so course access stops, UNLESS another
     *   DIFFERENT approved order for the same student+course exists.
     *   Cancelling/rejecting also deletes a pre-existing enrollment
     *   (self-enrolled before the order, sourceOrderId mismatch, admin's
     *   own enrollment): access follows the order, not categorisation.
     * - Re-applying the SAME cancelled/rejected status is a repair, not
     *   a no-op: if the order was approved before (statusHistory) or an
     *   enrollment still exists, it is removed and studentsCount
     *   decremented (floor 0) if it was counted. Same-status with
     *   nothing to repair is a no-op success.
     * - The activeOrders marker (item 38) is kept in sync: claimed by
     *   an active order, transferred to another still-active duplicate
     *   when its order closes, otherwise marked with the closed status
     *   so a fresh order becomes possible.
     */
    suspend fun changeOrderStatus(
        order: CourseOrder,
        course: Course?,
        newStatus: OrderStatus,
        reason: String? = null,
    ): Result<Unit> {
        val path = "orders/${order.id}"
        return try {
            val uid = requireUserId()
            require(order.id.isNotBlank()) { "Order ID must not be blank" }
            if (newStatus == OrderStatus.APPROVED) {
                require(course != null && course.id == order.courseId) {
                    "Course must be loaded to approve an order."
                }
            }
            // Other orders for this student+course (legacy duplicates
            // included): another approved one keeps access alive; another
            // active one inherits the marker when this order closes.
            val siblings = db.collection("orders")
                .whereEqualTo("userId", order.userId)
                .whereEqualTo("courseId", order.courseId)
                .get().await().documents
                .filter { it.id != order.id }
                .map { it.id to OrderStatus.fromKey(it.getString("status")) }
            val otherApproved = siblings.any { it.second == OrderStatus.APPROVED }
            val otherActive = siblings.firstOrNull { it.second == OrderStatus.APPROVED }
                ?: siblings.firstOrNull { it.second.isActive }
            val orderRef = db.collection("orders").document(order.id)
            val enrollmentRef = db.collection("users").document(order.userId)
                .collection("enrollments").document(order.courseId)
            val courseRef = db.collection("courses").document(order.courseId)
            val markerRef = activeOrderRef(order.userId, order.courseId)
            db.runTransaction { transaction ->
                // All reads first (Firestore transaction requirement).
                val fresh = transaction.get(orderRef)
                val enrollmentSnap = transaction.get(enrollmentRef)
                val courseSnap = transaction.get(courseRef)
                val markerSnap = transaction.get(markerRef)
                check(fresh.exists()) { "Order no longer exists." }
                val currentStatus = OrderStatus.fromKey(fresh.getString("status"))
                val history = (fresh.get("statusHistory") as? List<*>)
                    ?.filterIsInstance<String>().orEmpty()
                val wasApprovedBefore = currentStatus == OrderStatus.APPROVED ||
                    history.any { it.startsWith("${OrderStatus.APPROVED.key}|") }
                val shouldUnenroll = newStatus != OrderStatus.APPROVED &&
                    !otherApproved && enrollmentSnap.exists() &&
                    (currentStatus == OrderStatus.APPROVED ||
                        newStatus == OrderStatus.CANCELLED ||
                        newStatus == OrderStatus.REJECTED ||
                        wasApprovedBefore)
                val markerOrderId = markerSnap.getString("orderId")
                val markerStatus = OrderStatus.fromKey(markerSnap.getString("status"))
                val markerNeedsSync = when {
                    newStatus.isActive ->
                        !markerSnap.exists() || markerOrderId == order.id || !markerStatus.isActive
                    markerSnap.exists() && markerOrderId == order.id ->
                        otherActive != null || markerStatus != newStatus
                    !markerSnap.exists() -> otherActive == null
                    else -> false
                }
                if (currentStatus == newStatus && !shouldUnenroll && !markerNeedsSync) {
                    return@runTransaction null
                }
                val updates = mutableMapOf<String, Any>(
                    "status" to newStatus.key,
                    "reviewedBy" to uid,
                    "statusHistory" to (history +
                        "${newStatus.key}|$uid|${System.currentTimeMillis()}")
                        .takeLast(50),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (newStatus == OrderStatus.REJECTED) {
                    reason?.trim()?.takeIf { it.isNotBlank() }
                        ?.let { updates["rejectionReason"] = it.take(300) }
                }
                transaction.update(orderRef, updates)

                if (newStatus == OrderStatus.APPROVED && course != null) {
                    if (!enrollmentSnap.exists()) {
                        transaction.update(
                            courseRef,
                            mapOf(
                                "studentsCount" to FieldValue.increment(1L),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        )
                        transaction.set(
                            enrollmentRef,
                            mapOf(
                                "userId" to order.userId,
                                "courseId" to course.id,
                                "courseTitle" to course.title.ifBlank { order.courseTitle }.take(120),
                                "completedLecturesCount" to 0L,
                                "totalLecturesCount" to course.lectureCount.coerceIn(0L, 500L),
                                "progressPercent" to 0L,
                                "studentsCounted" to true,
                                "sourceOrderId" to order.id,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        )
                    } else if (enrollmentSnap.getBoolean("studentsCounted") != true) {
                        transaction.update(
                            courseRef,
                            mapOf(
                                "studentsCount" to FieldValue.increment(1L),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        )
                        transaction.update(
                            enrollmentRef,
                            mapOf(
                                "studentsCounted" to true,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        )
                    }
                } else if (shouldUnenroll) {
                    val wasCounted =
                        enrollmentSnap.getBoolean("studentsCounted") == true
                    transaction.delete(enrollmentRef)
                    if (wasCounted && courseSnap.exists()) {
                        val count = courseSnap.getLong("studentsCount") ?: 0L
                        transaction.update(
                            courseRef,
                            mapOf(
                                "studentsCount" to (count - 1L).coerceAtLeast(0L),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        )
                    }
                }

                if (markerNeedsSync) {
                    when {
                        newStatus.isActive -> transaction.set(
                            markerRef,
                            activeOrderPayload(order.userId, order.courseId, order.id, newStatus)
                        )
                        otherActive != null && markerOrderId == order.id ->
                            transaction.set(
                                markerRef,
                                activeOrderPayload(
                                    order.userId, order.courseId,
                                    otherActive.first, otherActive.second
                                )
                            )
                        else -> transaction.set(
                            markerRef,
                            activeOrderPayload(order.userId, order.courseId, order.id, newStatus)
                        )
                    }
                }
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /** Approve = status change to APPROVED (enrolls). Kept for callers. */
    suspend fun approveOrder(order: CourseOrder, course: Course): Result<Unit> =
        changeOrderStatus(order, course, OrderStatus.APPROVED)

    /** Reject = status change to REJECTED (unenrolls if was approved). */
    suspend fun rejectOrder(orderId: String, reason: String?): Result<Unit> {
        return try {
            val snap = db.collection("orders").document(orderId).get().await()
            val order = snap.toObject(CourseOrder::class.java)
                ?: return Result.failure(IllegalStateException("Order not found."))
            val course = db.collection("courses").document(order.courseId)
                .get().await().toObject(Course::class.java)
            changeOrderStatus(order.copy(id = orderId), course, OrderStatus.REJECTED, reason)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "orders/$orderId")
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
                        // Item 43: repair legacy identity fields.
                        "userId" to userId,
                        "courseId" to course.id,
                        "lectureId" to lecture.id,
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
                        "studentsCounted" to false,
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
            // Progress auto-created the enrollment: count the student.
            if (!enrollmentSnap.exists()) incrementStudentsCountBestEffort(course.id, userId)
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
                        "userId" to userId,
                        "courseId" to course.id,
                        "lectureId" to lecture.id,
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
                        "studentsCounted" to false,
                        "lastLectureId" to lecture.id,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            batch.commit().await()
            if (!enrollmentSnap.exists()) incrementStudentsCountBestEffort(course.id, userId)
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
        categoryId: String = "",
        priceSdg: Long = 0L,
        priceUsdCents: Long = 0L,
        discountPercent: Long = 0L,
        certificateAvailable: Boolean = false,
        certificateLocalPriceSdg: Long = Course.DEFAULT_CERTIFICATE_LOCAL_PRICE_SDG,
        certificateIntlPriceSdg: Long = Course.DEFAULT_CERTIFICATE_INTL_PRICE_SDG,
        coverUrl: String = "",
    ): Result<String> {
        val docRef = db.collection("courses").document()
        return try {
            requireUserId()
            val cleanTitle = title.trim()
            require(cleanTitle.length in 2..120) { "Course title must be 2–120 characters." }

            val validCovers = listOf("homerow", "speed", "accuracy", "compose", "security", "cloud")
            // Paid courses enroll via checkout + order approval; the
            // Automatic/Approval choice only exists for free courses.
            val effectiveEnrollmentMode =
                if (priceSdg > 0L || priceUsdCents > 0L) EnrollmentMode.APPROVAL else enrollmentMode
            val payload = mapOf(
                "title" to cleanTitle,
                "subtitle" to subtitle.trim().take(240),
                "description" to description.trim().take(2000),
                "category" to category.trim().ifBlank { "General" }.take(60),
                "categoryId" to categoryId.trim().take(80),
                "level" to level.takeIf { it in listOf("Beginner", "Intermediate", "Advanced") }.orEmpty().ifBlank { "Beginner" },
                "tags" to emptyList<String>(),
                "coverKey" to coverKey.takeIf { it in validCovers }.orEmpty().ifBlank { "homerow" },
                "coverUrl" to coverUrl.trim().take(2000),
                "instructorId" to instructorId,
                "instructorName" to instructorName.trim().ifBlank { "Instructor" }.take(100),
                "status" to status.key,
                "enrollmentMode" to effectiveEnrollmentMode.key,
                "drmProtected" to drmProtected,
                "lectureCount" to 0L,
                "totalDurationSec" to 0L,
                "englishTitle" to cleanTitle,
                "priceSdg" to priceSdg.coerceIn(0L, 100_000_000L),
                "priceUsdCents" to priceUsdCents.coerceIn(0L, 10_000_000L),
                "discountPercent" to discountPercent.coerceIn(0L, 90L),
                "studentsCount" to 0L,
                "rating" to 0.0,
                "ratingCount" to 0L,
                "ratingSum" to 0L,
                "certificateAvailable" to certificateAvailable,
                "certificateLocalPriceSdg" to certificateLocalPriceSdg.coerceIn(0L, 100_000_000L),
                "certificateIntlPriceSdg" to certificateIntlPriceSdg.coerceIn(0L, 100_000_000L),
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
        categoryId: String = "",
        priceSdg: Long = 0L,
        priceUsdCents: Long = 0L,
        discountPercent: Long = 0L,
        certificateAvailable: Boolean = false,
        certificateLocalPriceSdg: Long = Course.DEFAULT_CERTIFICATE_LOCAL_PRICE_SDG,
        certificateIntlPriceSdg: Long = Course.DEFAULT_CERTIFICATE_INTL_PRICE_SDG,
        coverUrl: String = "",
    ): Result<Unit> {
        val path = "courses/$courseId"
        return try {
            requireUserId()
            val cleanTitle = title.trim()
            require(cleanTitle.length in 2..120) { "Course title must be 2–120 characters." }

            val validCovers = listOf("homerow", "speed", "accuracy", "compose", "security", "cloud")
            // Paid courses enroll via checkout + order approval; the
            // Automatic/Approval choice only exists for free courses.
            val effectiveEnrollmentMode =
                if (priceSdg > 0L || priceUsdCents > 0L) EnrollmentMode.APPROVAL else enrollmentMode
            db.collection("courses").document(courseId)
                .update(
                    mapOf(
                        "title" to cleanTitle,
                        "subtitle" to subtitle.trim().take(240),
                        "description" to description.trim().take(2000),
                        "category" to category.trim().ifBlank { "General" }.take(60),
                        "categoryId" to categoryId.trim().take(80),
                        "level" to level.takeIf { it in listOf("Beginner", "Intermediate", "Advanced") }.orEmpty().ifBlank { "Beginner" },
                        "coverKey" to coverKey.takeIf { it in validCovers }.orEmpty().ifBlank { "homerow" },
                        "coverUrl" to coverUrl.trim().take(2000),
                        "enrollmentMode" to effectiveEnrollmentMode.key,
                        "drmProtected" to drmProtected,
                        "priceSdg" to priceSdg.coerceIn(0L, 100_000_000L),
                        "priceUsdCents" to priceUsdCents.coerceIn(0L, 10_000_000L),
                        "discountPercent" to discountPercent.coerceIn(0L, 90L),
                        "certificateAvailable" to certificateAvailable,
                        "certificateLocalPriceSdg" to certificateLocalPriceSdg.coerceIn(0L, 100_000_000L),
                        "certificateIntlPriceSdg" to certificateIntlPriceSdg.coerceIn(0L, 100_000_000L),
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

    /**
     * Cascade delete: course, lectures, join requests, every student's
     * enrollment + lecture progress for this course, course announcements,
     * and orders are cancelled. Offline downloads are purged on each
     * student's device when enrollments sync (see ViewModel purge).
     * Requires firestore.rules allowing instructor/admin collection-group
     * deletes for enrollments/lectureProgress of their course.
     */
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
            val enrollments = db.collectionGroup("enrollments")
                .whereEqualTo("courseId", courseId).get().await()
            val progress = db.collectionGroup("lectureProgress")
                .whereEqualTo("courseId", courseId).get().await()
            // Filtered so Firestore rules can prove access for instructors;
            // admins may query the whole course.
            val orders = (if (asAdmin) {
                db.collection("orders").whereEqualTo("courseId", courseId)
            } else {
                db.collection("orders").whereEqualTo("courseId", courseId)
                    .whereEqualTo("instructorId", uid)
            }).get().await()
            val ratings = courseRef.collection("ratings").get().await()
            val announcements = (if (asAdmin) {
                db.collection("announcements").whereEqualTo("courseId", courseId)
            } else {
                db.collection("announcements").whereEqualTo("courseId", courseId)
                    .whereEqualTo("authorId", uid)
            }).get().await()

            val deletions = mutableListOf<com.google.firebase.firestore.DocumentReference>()
            deletions += lectures.documents.map { it.reference }
            deletions += requests.documents.map { it.reference }
            deletions += enrollments.documents.map { it.reference }
            deletions += progress.documents.map { it.reference }
            deletions += announcements.documents.map { it.reference }
            deletions += ratings.documents.map { it.reference }
            deletions.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it) }
                batch.commit().await()
            }
            // Orders are financial records: cancel, do not erase.
            orders.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc ->
                    batch.update(doc.reference, mapOf(
                        "status" to OrderStatus.CANCELLED.key,
                        "rejectionReason" to "course_deleted",
                        "reviewedBy" to uid,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ))
                    // Keep the active-order marker in sync (item 38).
                    val ownerId = doc.getString("userId").orEmpty()
                    if (ownerId.isNotBlank()) {
                        batch.set(
                            activeOrderRef(ownerId, courseId),
                            activeOrderPayload(ownerId, courseId, doc.id, OrderStatus.CANCELLED)
                        )
                    }
                }
                batch.commit().await()
            }
            courseRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    /** Enrolled-student count for the delete confirmation (collection group). */
    suspend fun countCourseEnrollments(courseId: String): Result<Long> {
        return try {
            requireUserId()
            val snap = db.collectionGroup("enrollments")
                .whereEqualTo("courseId", courseId).get().await()
            Result.success(snap.size().toLong())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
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
        probedDurationSec: Long,
        allowOfflineVault: Boolean,
        orderIndex: Long,
        contentType: LectureContentType = LectureContentType.VIDEO,
        textBody: String = "",
        coverUrl: String = "",
    ): Result<String> {
        val lectureRef = db.collection("courses").document(course.id).collection("lectures").document()
        return try {
            requireUserId()
            val cleanTitle = title.trim()
            val cleanUrl = videoUrl.trim()
            require(cleanTitle.length in 2..140) { "Lesson title must be 2–140 characters." }
            if (contentType == LectureContentType.VIDEO) {
                require(cleanUrl.length in 8..1000 && (cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://"))) {
                    "Enter a valid http/https video stream URL."
                }
            } else {
                require(textBody.trim().isNotBlank()) { "Enter the lesson text." }
            }
            // Duration comes from the video itself (probed by caller); non-video = 0.
            val safeDuration = if (contentType == LectureContentType.VIDEO) {
                probedDurationSec.coerceIn(0L, 86400L)
            } else {
                0L
            }

            val payload = mapOf(
                "courseId" to course.id,
                "instructorId" to course.instructorId,
                "courseStatus" to course.status,
                "title" to cleanTitle,
                "summary" to summary.trim().take(1000),
                "moduleTitle" to moduleTitle.trim().ifBlank { "Module 1" }.take(100),
                "orderIndex" to orderIndex.coerceIn(0L, 500L),
                "videoUrl" to if (contentType == LectureContentType.VIDEO) cleanUrl else "",
                "contentType" to contentType.key,
                "textBody" to if (contentType == LectureContentType.VIDEO) "" else textBody.trim().take(20000),
                "coverUrl" to coverUrl.trim().take(2000),
                "drmLicenseUrl" to drmLicenseUrl?.trim()?.takeIf { it.isNotBlank() }?.take(1000),
                "drmScheme" to drmScheme.key,
                "durationSec" to safeDuration,
                "allowOfflineVault" to (allowOfflineVault && contentType == LectureContentType.VIDEO),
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

    suspend fun updateLecture(
        course: Course,
        lecture: Lecture,
        title: String,
        summary: String,
        moduleTitle: String,
        videoUrl: String,
        drmLicenseUrl: String?,
        drmScheme: DrmScheme,
        probedDurationSec: Long,
        allowOfflineVault: Boolean,
        contentType: LectureContentType = LectureContentType.VIDEO,
        textBody: String = "",
        coverUrl: String = "",
    ): Result<Unit> {
        val path = "courses/${course.id}/lectures/${lecture.id}"
        return try {
            requireUserId()
            val cleanTitle = title.trim()
            val cleanUrl = videoUrl.trim()
            require(cleanTitle.length in 2..140) { "Lesson title must be 2–140 characters." }
            if (contentType == LectureContentType.VIDEO) {
                require(cleanUrl.length in 8..1000 && (cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://"))) {
                    "Enter a valid http/https video stream URL."
                }
            } else {
                require(textBody.trim().isNotBlank()) { "Enter the lesson text." }
            }
            // Duration from the video itself; keep known duration if probe failed.
            val safeDuration = when {
                contentType != LectureContentType.VIDEO -> 0L
                probedDurationSec > 0L -> probedDurationSec.coerceIn(0L, 86400L)
                lecture.isVideo -> lecture.durationSec
                else -> 0L
            }
            val batch = db.batch()
            batch.update(
                db.collection("courses").document(course.id).collection("lectures").document(lecture.id),
                mapOf(
                    "title" to cleanTitle,
                    "summary" to summary.trim().take(1000),
                    "moduleTitle" to moduleTitle.trim().ifBlank { "Module 1" }.take(100),
                    "videoUrl" to if (contentType == LectureContentType.VIDEO) cleanUrl else "",
                    "contentType" to contentType.key,
                    "textBody" to if (contentType == LectureContentType.VIDEO) "" else textBody.trim().take(20000),
                    "coverUrl" to coverUrl.trim().take(2000),
                    "drmLicenseUrl" to drmLicenseUrl?.trim()?.takeIf { it.isNotBlank() }?.take(1000),
                    "drmScheme" to drmScheme.key,
                    "durationSec" to safeDuration,
                    "allowOfflineVault" to (allowOfflineVault && contentType == LectureContentType.VIDEO),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
            )
            batch.update(
                db.collection("courses").document(course.id),
                mapOf(
                    "totalDurationSec" to (course.totalDurationSec - lecture.durationSec + safeDuration)
                        .coerceIn(0L, 3600000L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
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

    /** Store duration probed from the actual video (player/metadata). */
    suspend fun updateLectureDuration(course: Course, lecture: Lecture, durationSec: Long): Result<Unit> {
        if (!lecture.isVideo || durationSec <= 0L || durationSec == lecture.durationSec) {
            return Result.success(Unit)
        }
        val safe = durationSec.coerceIn(1L, 86400L)
        return try {
            requireUserId()
            val batch = db.batch()
            batch.update(
                db.collection("courses").document(course.id).collection("lectures").document(lecture.id),
                mapOf("durationSec" to safe, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.update(
                db.collection("courses").document(course.id),
                mapOf(
                    "totalDurationSec" to (course.totalDurationSec - lecture.durationSec + safe)
                        .coerceIn(0L, 3600000L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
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
            runCatching {
                val target = db.collection("users").document(targetUserId).get().await()
                    .toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (target != null) {
                    syncPublicProfile(targetUserId, target.displayName, target.photoUrl, target.bio, newRole.key)
                }
            }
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
                add(db.collection("publicProfiles").document(targetUserId))
                add(userRef)
            }

            refsToDelete.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it) }
                batch.commit().await()
            }

            // Keep public studentsCount accurate: this student no
            // longer counts on any course they were enrolled in.
            enrollments.documents.forEach { enrollmentDoc ->
                val courseId = enrollmentDoc.getString("courseId") ?: enrollmentDoc.id
                runCatching {
                    val courseRef = db.collection("courses").document(courseId)
                    val courseSnap = courseRef.get().await()
                    val count = courseSnap.getLong("studentsCount") ?: 0L
                    if (courseSnap.exists() && count > 0L) {
                        courseRef.update(
                            mapOf(
                                "studentsCount" to (count - 1L),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        ).await()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    /**
     * Self-service profile edit (22 Dec 2026). Only displayName, phone,
     * bio and photoUrl are written; email and role are never touched here
     * (Firestore rules also block self changes to them). An empty photo
     * removes the stored photoUrl field.
     */
    suspend fun updateOwnProfile(
        userId: String,
        displayName: String,
        phone: String,
        bio: String,
        photoUrl: String,
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user profile update." }
            val cleanName = displayName.trim().take(100)
            require(cleanName.isNotBlank()) { "Display name must not be blank." }
            val cleanPhoto = photoUrl.trim().take(500)
            val updates = mutableMapOf<String, Any>(
                "displayName" to cleanName,
                "phone" to phone.trim().take(20),
                "bio" to bio.trim().take(300),
                "photoUrl" to if (cleanPhoto.isBlank()) FieldValue.delete() else cleanPhoto,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val role = runCatching {
                db.collection("users").document(userId).get().await()
                    .getString("role") ?: UserRole.STUDENT.key
            }.getOrDefault(UserRole.STUDENT.key)
            db.collection("users").document(userId).update(updates).await()
            syncPublicProfile(userId, cleanName, cleanPhoto, bio, role)
            // Keep FirebaseAuth profile in sync where applicable. A picked
            // device image (content://) stays Firestore/local only; only
            // http(s) photos go to Auth. Best-effort: Firestore already saved.
            runCatching {
                val request = UserProfileChangeRequest.Builder()
                    .setDisplayName(cleanName)
                    .apply {
                        if (cleanPhoto.startsWith("http://") || cleanPhoto.startsWith("https://")) {
                            setPhotoUri(Uri.parse(cleanPhoto))
                        }
                    }
                    .build()
                auth.currentUser?.updateProfile(request)?.await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /** Token-only update: must NOT touch notificationsEnabled. Item 31:
     *  sign-in used to call updateNotificationSettings(uid, true, token),
     *  silently re-enabling alerts the user had muted (switch ON in
     *  Mustafa's screenshot right after "alerts muted"). */
    suspend fun updateFcmToken(userId: String, fcmToken: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            check(uid == userId)
            if (fcmToken.isNotBlank()) {
                db.collection("users").document(userId).update(
                    mapOf(
                        "fcmToken" to fcmToken.take(500),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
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
        courseInstructorId: String?,
        authorId: String,
        authorName: String,
        authorIsAdmin: Boolean,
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
            val cleanCourseId = courseId?.takeIf { it.isNotBlank() }?.take(128)

            // Targeting (Mustafa, 22 Dec 2026), enforced here and in
            // Firestore rules:
            // - Course chosen: ONLY students enrolled in that course.
            // - Teachers: only about their OWN courses (course required).
            // - Admin, no course: all / students / instructors by role.
            val audience: String
            val recipients: Set<String>
            if (cleanCourseId != null) {
                require(authorIsAdmin || courseInstructorId == authorId) {
                    "Teachers can only send updates about their own courses."
                }
                audience = "students"
                val enrolled = db.collectionGroup("enrollments")
                    .whereEqualTo("courseId", cleanCourseId).get().await()
                recipients = enrolled.documents
                    .mapNotNull { it.getString("userId")?.takeIf { id -> id.isNotBlank() } }
                    .toSet()
            } else {
                require(authorIsAdmin) {
                    "Teachers must choose one of their own courses."
                }
                audience = if (targetAudience in listOf("all", "students", "instructors")) {
                    targetAudience
                } else "all"
                val users = db.collection("users").get().await()
                recipients = users.documents.filter { doc ->
                    if (doc.getString("status") != "active") return@filter false
                    when (audience) {
                        "students" -> doc.getString("role") == "student"
                        "instructors" -> doc.getString("role") in listOf("instructor", "admin")
                        else -> true
                    }
                }.map { it.id }.toSet()
            }
            // Author always included so they see their own update.
            val recipientIds = (recipients + authorId).take(10000)

            val payload = mapOf(
                "title" to cleanTitle,
                "message" to cleanMsg,
                "courseId" to cleanCourseId,
                "courseTitle" to courseTitle?.takeIf { it.isNotBlank() }?.take(120),
                "authorId" to authorId,
                "authorName" to authorName.trim().ifBlank { "Repeateck Admin" }.take(100),
                "priority" to if (priority == "urgent") "urgent" else "normal",
                "targetAudience" to audience,
                "recipientIds" to recipientIds,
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

    companion object {
        const val BOOTSTRAPPED_ADMIN_EMAIL = "mustafaasmael1234@gmail.com"
        const val MAX_DEVICES_PER_USER = 2
    }
}
