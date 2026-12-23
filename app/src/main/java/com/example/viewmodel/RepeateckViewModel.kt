package com.example.viewmodel

import android.content.Context
import android.media.MediaMetadataRetriever
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.DeviceRegistrationStatus
import com.example.data.RepeateckRepository
import com.example.i18n.LanguageManager
import com.example.media.OfflineVideoManager
import com.example.media.VaultDownloadInfo
import com.example.model.AccountStatus
import com.example.model.Announcement
import com.example.model.Coupon
import com.example.model.Course
import com.example.model.CourseCategory
import com.example.model.CourseOrder
import com.example.model.CourseRating
import com.example.model.OrderStatus
import com.example.model.CourseStatus
import com.example.model.CourseTag
import com.example.model.DrmScheme
import com.example.model.EnrollmentMode
import com.example.model.EnrollmentRequest
import com.example.model.Lecture
import com.example.model.LectureContentType
import com.example.model.LectureProgress
import com.example.model.PaymentMethod
import com.example.model.PublicProfile
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserDevice
import com.example.model.UserRole
import com.example.model.WorkspaceMode
import com.example.notifications.NotificationHelper
import com.example.security.DeviceIdentity
import com.example.security.DeviceSecurityManager
import com.example.security.DeviceSecurityReport
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class RepeateckViewModel(
    private val appContext: Context,
    private val repository: RepeateckRepository,
    val videoManager: OfflineVideoManager,
    private val notificationHelper: NotificationHelper,
    val securityManager: DeviceSecurityManager,
    val currentUserId: String,
) : ViewModel() {

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val snackbarMessage: SharedFlow<String> = _snackbarMessage.asSharedFlow()

    private val _workspaceMode = MutableStateFlow(WorkspaceMode.STUDENT)
    val workspaceMode: StateFlow<WorkspaceMode> = _workspaceMode.asStateFlow()

    private val _selectedCourseId = MutableStateFlow<String?>(null)
    val selectedCourseId: StateFlow<String?> = _selectedCourseId.asStateFlow()

    private val _adminInspectedUserId = MutableStateFlow<String?>(null)

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    val currentDeviceIdentity: DeviceIdentity = securityManager.getDeviceIdentity()
    val deviceSecurityReport: DeviceSecurityReport = securityManager.inspectEnvironment()

    private val _deviceLimitReached = MutableStateFlow(false)
    val deviceLimitReached: StateFlow<Boolean> = _deviceLimitReached.asStateFlow()

    private val _isCheckingDevice = MutableStateFlow(false)
    private var hasSeededInitialNotifications = false

    private val _isEmailVerified = MutableStateFlow(Firebase.auth.currentUser?.isEmailVerified == true)
    val isEmailVerified: StateFlow<Boolean> = _isEmailVerified.asStateFlow()

    /**
     * Optimistic notifications toggle (item 31): the switch used to be
     * bound only to the Firestore profile, so on a slow/denied write it
     * snapped back and looked frozen. Null = follow profile value.
     */
    private val _notificationsOverride = MutableStateFlow<Boolean?>(null)
    val notificationsOverride: StateFlow<Boolean?> = _notificationsOverride.asStateFlow()

    private fun loc(): Context = LanguageManager.localizedContext(appContext)
    private fun str(@StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) loc().getString(id) else loc().getString(id, *args)

    val currentUser: StateFlow<UiState<UserAccount?>> = repository.observeCurrentUser(currentUserId)
        .toUiStateFlow("observeCurrentUser")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val publishedCourses: StateFlow<UiState<List<Course>>> = repository.observePublishedCourses()
        .toUiStateFlow("observePublishedCourses")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val enrollments = repository.observeEnrollments(currentUserId)
        .toUiStateFlow("observeEnrollments")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    /** Own rating of the selected course (item 41), null if not rated. */
    val mySelectedCourseRating: StateFlow<UiState<CourseRating?>> = _selectedCourseId
        .flatMapLatest { courseId ->
            if (courseId.isNullOrBlank()) {
                flowOf(UiState.Success(null))
            } else {
                repository.observeMyCourseRating(courseId)
                    .toUiStateFlow("observeMyCourseRating")
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val myOrders: StateFlow<UiState<List<CourseOrder>>> = repository.observeMyOrders(currentUserId)
        .toUiStateFlow("observeMyOrders")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val lectureProgress: StateFlow<UiState<List<LectureProgress>>> = repository.observeLectureProgress(currentUserId)
        .toUiStateFlow("observeLectureProgress")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val announcements: StateFlow<UiState<List<Announcement>>> = repository.observePublishedAnnouncements()
        .onEach { list ->
            val profile = (currentUser.value as? UiState.Success)?.data
            val notificationsEnabled = profile?.notificationsEnabled != false
            if (!hasSeededInitialNotifications) {
                hasSeededInitialNotifications = true
                notificationHelper.seedSeenIds(list.map { it.id })
            } else if (notificationsEnabled) {
                list.firstOrNull()?.let { latest ->
                    notificationHelper.showAnnouncementIfNew(
                        announcementId = latest.id,
                        title = latest.title,
                        message = latest.message,
                        courseTitle = latest.courseTitle,
                        isUrgent = latest.priority == "urgent"
                    )
                }
            }
        }
        .toUiStateFlow("observePublishedAnnouncements")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    /** All announcements for admin dashboard management (admins only). */
    val adminAnnouncements: StateFlow<UiState<List<Announcement>>> = currentUser
        .flatMapLatest { state ->
            val user = (state as? UiState.Success)?.data
            if (user?.parsedRole == UserRole.ADMIN) {
                repository.observeAllAnnouncements().toUiStateFlow("observeAllAnnouncements")
            } else {
                flowOf(UiState.Success(emptyList()))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    /** Public-safe trainer profiles (name/photo/bio/role) for trainer pages. */
    val publicProfiles: StateFlow<UiState<List<PublicProfile>>> = repository.observePublicProfiles()
        .toUiStateFlow("observePublicProfiles")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val categories: StateFlow<UiState<List<CourseCategory>>> = repository.observeCategories()
        .toUiStateFlow("observeCategories")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val tags: StateFlow<UiState<List<CourseTag>>> = repository.observeTags()
        .toUiStateFlow("observeTags")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    /** All orders for order review (admin + orders manager only). */
    val allOrders: StateFlow<UiState<List<CourseOrder>>> = currentUser
        .flatMapLatest { state ->
            val user = (state as? UiState.Success)?.data
            if (user?.parsedRole == UserRole.ADMIN ||
                user?.parsedRole == UserRole.ORDERS_MANAGER
            ) {
                repository.observeAllOrders().toUiStateFlow("observeAllOrders")
            } else {
                flowOf(UiState.Success(emptyList()))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    /** All discount codes for the admin coupons page (admins only). */
    val adminCoupons: StateFlow<UiState<List<Coupon>>> = currentUser
        .flatMapLatest { state ->
            val user = (state as? UiState.Success)?.data
            if (user?.parsedRole == UserRole.ADMIN) {
                repository.observeCoupons().toUiStateFlow("observeCoupons")
            } else {
                flowOf(UiState.Success(emptyList()))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    /** Badge: only announcements newer than the user's last-seen time. */
    val unseenAnnouncementsCount: StateFlow<Int> = combine(announcements, currentUser) { annState, userState ->
        val list = (annState as? UiState.Success)?.data ?: emptyList()
        val lastSeen = (userState as? UiState.Success)?.data?.announcementsLastSeenAt
        if (lastSeen == null) {
            list.size
        } else {
            list.count { ann ->
                val created = ann.createdAt
                created != null && created > lastSeen
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

    fun markAnnouncementsSeen() {
        viewModelScope.launch {
            repository.markAnnouncementsSeen(currentUserId)
        }
    }

    // Category/tag management is admin-only (Mustafa, 21 Dec 2026).
    // onResult lets the page show inline feedback and keep the typed
    // input when a write fails instead of silently clearing the form.
    fun saveCategory(
        categoryId: String?, name: String, nameAr: String,
        onResult: (Boolean) -> Unit = {},
    ) {
        if (!isAdminUser()) {
            _snackbarMessage.tryEmit(str(R.string.msg_admin_only))
            onResult(false); return
        }
        viewModelScope.launch {
            repository.saveCategory(categoryId, name, nameAr, asAdmin = true)
                .onSuccess {
                    _snackbarMessage.tryEmit(str(R.string.msg_category_saved))
                    onResult(true)
                }
                .onFailure {
                    _snackbarMessage.tryEmit(str(R.string.msg_category_failed))
                    onResult(false)
                }
        }
    }

    fun deleteCategory(categoryId: String, onResult: (Boolean) -> Unit = {}) {
        if (!isAdminUser()) {
            _snackbarMessage.tryEmit(str(R.string.msg_admin_only))
            onResult(false); return
        }
        viewModelScope.launch {
            repository.deleteCategory(categoryId, asAdmin = true)
                .onSuccess {
                    _snackbarMessage.tryEmit(str(R.string.msg_category_deleted))
                    onResult(true)
                }
                .onFailure {
                    _snackbarMessage.tryEmit(str(R.string.msg_category_failed))
                    onResult(false)
                }
        }
    }

    private fun isAdminUser(): Boolean =
        (currentUser.value as? UiState.Success)?.data?.parsedRole == UserRole.ADMIN

    /** Orders manager (item 33): orders only, nothing else admin. */
    private fun canManageOrders(): Boolean {
        val role = (currentUser.value as? UiState.Success)?.data?.parsedRole
        return role == UserRole.ADMIN || role == UserRole.ORDERS_MANAGER
    }

    fun promoteLegacyCategory(
        oldName: String, name: String, nameAr: String,
        onResult: (Boolean) -> Unit = {},
    ) {
        if (!isAdminUser()) {
            _snackbarMessage.tryEmit(str(R.string.msg_admin_only))
            onResult(false); return
        }
        viewModelScope.launch {
            repository.promoteLegacyCategory(oldName, name, nameAr, asAdmin = true)
                .onSuccess {
                    _snackbarMessage.tryEmit(str(R.string.msg_category_saved))
                    onResult(true)
                }
                .onFailure {
                    _snackbarMessage.tryEmit(str(R.string.msg_category_failed))
                    onResult(false)
                }
        }
    }

    fun deleteLegacyCategory(name: String, onResult: (Boolean) -> Unit = {}) {
        if (!isAdminUser()) {
            _snackbarMessage.tryEmit(str(R.string.msg_admin_only))
            onResult(false); return
        }
        viewModelScope.launch {
            repository.deleteLegacyCategory(name, asAdmin = true)
                .onSuccess {
                    _snackbarMessage.tryEmit(str(R.string.msg_category_deleted))
                    onResult(true)
                }
                .onFailure {
                    _snackbarMessage.tryEmit(str(R.string.msg_category_failed))
                    onResult(false)
                }
        }
    }

    fun addTag(name: String, onResult: (Boolean) -> Unit = {}) {
        if (!isAdminUser()) {
            _snackbarMessage.tryEmit(str(R.string.msg_admin_only))
            onResult(false); return
        }
        viewModelScope.launch {
            repository.addTag(name)
                .onSuccess {
                    _snackbarMessage.tryEmit(str(R.string.msg_tag_added))
                    onResult(true)
                }
                .onFailure {
                    _snackbarMessage.tryEmit(str(R.string.msg_category_failed))
                    onResult(false)
                }
        }
    }

    fun renameTag(oldTag: String, newTag: String, onResult: (Boolean) -> Unit = {}) {
        if (!isAdminUser()) {
            _snackbarMessage.tryEmit(str(R.string.msg_admin_only))
            onResult(false); return
        }
        viewModelScope.launch {
            repository.renameTag(oldTag, newTag, asAdmin = true)
                .onSuccess {
                    _snackbarMessage.tryEmit(str(R.string.msg_tag_saved))
                    onResult(true)
                }
                .onFailure {
                    _snackbarMessage.tryEmit(str(R.string.msg_category_failed))
                    onResult(false)
                }
        }
    }

    fun deleteTag(tag: String, onResult: (Boolean) -> Unit = {}) {
        if (!isAdminUser()) {
            _snackbarMessage.tryEmit(str(R.string.msg_admin_only))
            onResult(false); return
        }
        viewModelScope.launch {
            repository.deleteTag(tag, asAdmin = true)
                .onSuccess {
                    _snackbarMessage.tryEmit(str(R.string.msg_tag_deleted))
                    onResult(true)
                }
                .onFailure {
                    _snackbarMessage.tryEmit(str(R.string.msg_category_failed))
                    onResult(false)
                }
        }
    }

    val instructorCourses: StateFlow<UiState<List<Course>>> = currentUser
        .flatMapLatest { state ->
            val user = (state as? UiState.Success)?.data
            if (user != null && (user.parsedRole == UserRole.INSTRUCTOR || user.parsedRole == UserRole.ADMIN)) {
                repository.observeInstructorCourses(currentUserId).toUiStateFlow("observeInstructorCourses")
            } else {
                flowOf(UiState.Success(emptyList()))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val adminAllCourses: StateFlow<UiState<List<Course>>> = currentUser
        .flatMapLatest { state ->
            val user = (state as? UiState.Success)?.data
            if (user?.parsedRole == UserRole.ADMIN) {
                repository.observeAllCourses().toUiStateFlow("observeAllCourses")
            } else {
                flowOf(UiState.Success(emptyList()))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val adminAllUsers: StateFlow<UiState<List<UserAccount>>> = currentUser
        .flatMapLatest { state ->
            val user = (state as? UiState.Success)?.data
            if (user?.parsedRole == UserRole.ADMIN) {
                repository.observeAllUsers().toUiStateFlow("observeAllUsers")
            } else {
                flowOf(UiState.Success(emptyList()))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val selectedCourseLectures: StateFlow<UiState<List<Lecture>>> = combine(
        _selectedCourseId,
        currentUser,
        _workspaceMode
    ) { courseId, userState, mode ->
        Triple(courseId, (userState as? UiState.Success)?.data, mode)
    }.flatMapLatest { (courseId, user, mode) ->
        if (courseId.isNullOrBlank()) {
            flowOf(UiState.Success(emptyList()))
        } else {
            val isAdmin = user?.parsedRole == UserRole.ADMIN && mode == WorkspaceMode.ADMIN
            val instructorFilter = if (user?.parsedRole in listOf(UserRole.INSTRUCTOR, UserRole.ADMIN) &&
                mode == WorkspaceMode.INSTRUCTOR
            ) currentUserId else null

            repository.observeCourseLectures(
                courseId = courseId,
                instructorIdFilter = instructorFilter,
                includeUnpublishedForAdmin = isAdmin
            ).toUiStateFlow("observeCourseLectures")
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val myEnrollmentRequest: StateFlow<UiState<EnrollmentRequest?>> = _selectedCourseId
        .flatMapLatest { courseId ->
            if (courseId.isNullOrBlank()) {
                flowOf(UiState.Success(null))
            } else {
                repository.observeMyEnrollmentRequest(courseId, currentUserId)
                    .toUiStateFlow("observeMyEnrollmentRequest")
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val selectedCourseRequests: StateFlow<UiState<List<EnrollmentRequest>>> = combine(
        _selectedCourseId,
        currentUser,
        _workspaceMode
    ) { courseId, userState, mode ->
        Triple(courseId, (userState as? UiState.Success)?.data, mode)
    }.flatMapLatest { (courseId, user, mode) ->
        val isAdmin = user?.parsedRole == UserRole.ADMIN && mode == WorkspaceMode.ADMIN
        val isInstructor = user?.parsedRole in listOf(UserRole.INSTRUCTOR, UserRole.ADMIN) &&
            mode == WorkspaceMode.INSTRUCTOR
        if (courseId.isNullOrBlank() || (!isAdmin && !isInstructor)) {
            flowOf(UiState.Success(emptyList()))
        } else {
            repository.observeCourseEnrollmentRequests(
                courseId = courseId,
                instructorIdFilter = if (isAdmin) null else currentUserId,
                includeAllForAdmin = isAdmin
            ).toUiStateFlow("observeCourseEnrollmentRequests")
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val registeredDevices: StateFlow<UiState<List<UserDevice>>> = repository.observeUserDevices(currentUserId)
        .onEach { devices ->
            val currentExists = devices.any { it.deviceId == currentDeviceIdentity.deviceId }
            if (currentExists) {
                _deviceLimitReached.value = false
            } else if (devices.size >= RepeateckRepository.MAX_DEVICES_PER_USER) {
                _deviceLimitReached.value = true
            }
        }
        .toUiStateFlow("observeUserDevices")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val adminInspectedUserDevices: StateFlow<UiState<List<UserDevice>>> = combine(
        _adminInspectedUserId,
        currentUser
    ) { targetUid, userState ->
        val isAdmin = (userState as? UiState.Success)?.data?.parsedRole == UserRole.ADMIN
        if (isAdmin && !targetUid.isNullOrBlank()) targetUid else null
    }.flatMapLatest { targetUid ->
        if (targetUid == null) {
            flowOf(UiState.Success(emptyList()))
        } else {
            repository.observeUserDevices(targetUid).toUiStateFlow("observeAdminUserDevices")
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))

    val vaultDownloads: StateFlow<Map<String, VaultDownloadInfo>> = videoManager.downloads

    init {
        // Deleted-course cleanup: downloads for courses the student is no
        // longer enrolled in (course deleted / enrollment removed) are purged.
        viewModelScope.launch {
            enrollments.collect { state ->
                if (state is UiState.Success) {
                    val validCourseIds = state.data.map { it.courseId }.toSet()
                    withContext(Dispatchers.IO) {
                        runCatching { videoManager.purgeDownloadsNotInCourses(validCourseIds) }
                    }
                }
            }
        }
        // Students-count reconcile (22 Dec 2026): instructor/admin
        // sessions recount enrollments per course once, fixing stale
        // studentsCount values shown on course cards/trainer pages.
        val reconciledCourseIds = mutableSetOf<String>()
        val reconcileAttempts = mutableMapOf<String, Int>()
        viewModelScope.launch {
            combine(instructorCourses, adminAllCourses) { own, all ->
                val ownList = (own as? UiState.Success)?.data ?: emptyList()
                val allList = (all as? UiState.Success)?.data ?: emptyList()
                (ownList + allList).distinctBy { it.id }
            }.collect { courses ->
                courses.forEach { course ->
                    // Item 31: bounded + attempt-capped, and only marked
                    // done on success. Previously one slow/denied
                    // reconcile blocked this collector for every other
                    // course and was never retried.
                    if (course.id in reconciledCourseIds) return@forEach
                    val attempts = reconcileAttempts[course.id] ?: 0
                    if (attempts >= 3) return@forEach
                    reconcileAttempts[course.id] = attempts + 1
                    launch {
                        val result = withTimeoutOrNull(10_000) {
                            repository.reconcileStudentsCount(course)
                        }
                        if (result?.isSuccess == true) {
                            reconciledCourseIds.add(course.id)
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            val firebaseUser = Firebase.auth.currentUser
            if (firebaseUser != null && firebaseUser.uid == currentUserId) {
                // Item 31: every step bounded and independent — a slow
                // network (power cuts / poor signal) must not stall
                // profile creation or device registration behind an
                // unbounded reload/token/profile await.
                if (!firebaseUser.isEmailVerified) {
                    withTimeoutOrNull(8_000) {
                        runCatching {
                            firebaseUser.reload().await()
                            firebaseUser.getIdToken(true).await()
                        }
                    }
                }
                val refreshedUser = Firebase.auth.currentUser ?: firebaseUser
                _isEmailVerified.value = refreshedUser.isEmailVerified
                launch { verifyAndRegisterCurrentDevice() }
                withTimeoutOrNull(15_000) {
                    repository.ensureUserProfile(refreshedUser)
                }
                withContext(Dispatchers.IO) {
                    runCatching {
                        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                            viewModelScope.launch {
                                repository.updateFcmToken(currentUserId, token)
                            }
                        }
                    }
                }
            }
        }
    }

    fun sendEmailVerification() {
        val user = Firebase.auth.currentUser ?: return
        viewModelScope.launch {
            runCatching { user.sendEmailVerification().await() }
                .onSuccess {
                    _snackbarMessage.tryEmit(str(R.string.msg_verification_sent, user.email.orEmpty()))
                }
                .onFailure { err ->
                    _snackbarMessage.tryEmit(str(R.string.auth_error_failed))
                }
        }
    }

    fun refreshEmailVerificationStatus() {
        val user = Firebase.auth.currentUser ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val result = runCatching {
                user.reload().await()
                user.getIdToken(true).await()
                val refreshed = Firebase.auth.currentUser ?: user
                val verified = refreshed.isEmailVerified
                _isEmailVerified.value = verified
                if (verified) {
                    repository.ensureUserProfile(refreshed)
                }
                verified
            }
            _isBusy.value = false
            result.onSuccess { verified ->
                _snackbarMessage.tryEmit(
                    str(if (verified) R.string.msg_verification_confirmed else R.string.msg_verification_still_pending)
                )
            }.onFailure { err ->
                _snackbarMessage.tryEmit(str(R.string.auth_error_failed))
            }
        }
    }

    fun verifyAndRegisterCurrentDevice() {
        if (_isCheckingDevice.value) return
        viewModelScope.launch {
            _isCheckingDevice.value = true
            val res = try {
                withTimeoutOrNull(15_000) {
                    repository.registerOrHeartbeatDevice(currentUserId, currentDeviceIdentity)
                } ?: Result.failure(IllegalStateException("device check timed out"))
            } finally {
                _isCheckingDevice.value = false
            }
            res.onSuccess { status ->
                _deviceLimitReached.value = status is DeviceRegistrationStatus.LimitReached
            }.onFailure {
                _snackbarMessage.tryEmit(str(R.string.msg_device_sync_failed))
            }
        }
    }

    fun removeOwnDevice(deviceId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.removeUserDevice(currentUserId, deviceId)
            _isBusy.value = false
            res.onSuccess {
                _snackbarMessage.tryEmit(str(R.string.msg_device_removed))
                if (deviceId != currentDeviceIdentity.deviceId) {
                    verifyAndRegisterCurrentDevice()
                } else {
                    _deviceLimitReached.value = false
                }
            }.onFailure {
                _snackbarMessage.tryEmit(str(R.string.msg_device_remove_failed))
            }
        }
    }

    fun inspectUserDevicesAsAdmin(targetUserId: String?) {
        _adminInspectedUserId.value = targetUserId
    }

    fun removeUserDeviceAsAdmin(targetUserId: String, deviceId: String) {
        viewModelScope.launch {
            repository.removeUserDevice(targetUserId, deviceId)
                .onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_device_removed)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_device_remove_failed)) }
        }
    }

    fun selectCourse(courseId: String?) {
        _selectedCourseId.value = courseId
    }

    fun setWorkspaceMode(mode: WorkspaceMode) {
        _workspaceMode.value = mode
    }

    fun enrollInCourse(course: Course) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.enrollInCourse(currentUserId, course)
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_joined_course, course.title)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_unable_to_enroll)) }
        }
    }

    fun submitJoinRequest(course: Course) {
        viewModelScope.launch {
            val user = (currentUser.value as? UiState.Success)?.data
            val studentName = user?.displayName?.ifBlank { null } ?: str(R.string.account_default_name)
            val studentEmail = user?.email
            _isBusy.value = true
            val res = repository.submitJoinRequest(currentUserId, course, studentName, studentEmail)
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_request_sent)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_request_failed)) }
        }
    }

    fun cancelJoinRequest(course: Course) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.cancelJoinRequest(currentUserId, course.id)
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_request_cancelled)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_remove_failed)) }
        }
    }

    fun approveEnrollmentRequest(course: Course, request: EnrollmentRequest) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.approveEnrollmentRequest(course, request)
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_request_approved, request.studentName)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_request_action_failed)) }
        }
    }

    fun rejectEnrollmentRequest(course: Course, request: EnrollmentRequest) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.rejectEnrollmentRequest(course.id, request.userId)
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_request_rejected, request.studentName)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_request_action_failed)) }
        }
    }

    // Discount-code management is admin-only (Mustafa 22 Dec 2026).
    fun saveCoupon(
        originalCode: String?,
        code: String,
        discountPercent: Long,
        active: Boolean,
        courseIds: List<String>,
        expiresAtMillis: Long?,
        usageLimit: Long,
        onResult: (Boolean) -> Unit = {},
    ) {
        if (!isAdminUser()) {
            _snackbarMessage.tryEmit(str(R.string.msg_admin_only))
            onResult(false); return
        }
        viewModelScope.launch {
            repository.saveCoupon(
                originalCode, code, discountPercent, active,
                courseIds, expiresAtMillis, usageLimit
            ).onSuccess { onResult(true) }
                .onFailure { onResult(false) }
        }
    }

    fun setCouponActive(code: String, active: Boolean, onResult: (Boolean) -> Unit = {}) {
        if (!isAdminUser()) {
            _snackbarMessage.tryEmit(str(R.string.msg_admin_only))
            onResult(false); return
        }
        viewModelScope.launch {
            repository.setCouponActive(code, active)
                .onSuccess { onResult(true) }
                .onFailure { onResult(false) }
        }
    }

    fun deleteCoupon(code: String, onResult: (Boolean) -> Unit = {}) {
        if (!isAdminUser()) {
            _snackbarMessage.tryEmit(str(R.string.msg_admin_only))
            onResult(false); return
        }
        viewModelScope.launch {
            repository.deleteCoupon(code)
                .onSuccess { onResult(true) }
                .onFailure { onResult(false) }
        }
    }

    fun validateCoupon(code: String, courseId: String, onResult: (Long?) -> Unit) {
        viewModelScope.launch {
            val res = repository.validateCoupon(code, courseId)
            onResult(res.getOrNull())
        }
    }

    fun placeOrder(
        course: Course,
        certificateLocal: Boolean,
        certificateIntl: Boolean,
        couponCode: String?,
        couponDiscountPercent: Long,
        paymentMethod: PaymentMethod,
        paymentProofNote: String?,
        onCreated: (String) -> Unit,
    ) {
        viewModelScope.launch {
            val user = (currentUser.value as? UiState.Success)?.data
            val studentName = user?.displayName?.ifBlank { null } ?: str(R.string.account_default_name)
            _isBusy.value = true
            val res = repository.createOrder(
                userId = currentUserId,
                course = course,
                studentName = studentName,
                studentEmail = user?.email,
                certificateLocal = certificateLocal,
                certificateIntl = certificateIntl,
                couponCode = couponCode,
                couponDiscountPercent = couponDiscountPercent,
                paymentMethod = paymentMethod,
                paymentProofNote = paymentProofNote,
            )
            _isBusy.value = false
            res.onSuccess { orderId ->
                _snackbarMessage.tryEmit(str(R.string.msg_order_submitted))
                onCreated(orderId)
            }.onFailure { error ->
                val duplicate = error as? com.example.data.DuplicateActiveOrderException
                _snackbarMessage.tryEmit(
                    if (duplicate != null) {
                        str(
                            R.string.msg_duplicate_active_order,
                            str(duplicate.existingStatus.labelRes)
                        )
                    } else {
                        str(R.string.msg_order_failed)
                    }
                )
            }
        }
    }

    /** Item 41: rate a completed course (repository re-checks completion). */
    fun submitCourseRating(course: Course, stars: Long) {
        if (course.instructorId == currentUserId) {
            _snackbarMessage.tryEmit(str(R.string.rating_own_course)); return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.submitCourseRating(course, stars)
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_rating_saved)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_rating_failed)) }
        }
    }

    fun submitPaymentProof(orderId: String, proofUrl: String?, proofNote: String?) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.submitPaymentProof(orderId, proofUrl, proofNote)
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_order_submitted)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_order_failed)) }
        }
    }

    fun approveOrder(order: CourseOrder, course: Course) {
        if (!canManageOrders()) {
            _snackbarMessage.tryEmit(str(R.string.msg_orders_only)); return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.approveOrder(order, course)
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_order_approved)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_order_failed)) }
        }
    }

    fun rejectOrder(order: CourseOrder, reason: String? = null) {
        if (!canManageOrders()) {
            _snackbarMessage.tryEmit(str(R.string.msg_orders_only)); return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.rejectOrder(order.id, reason)
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_order_rejected)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_order_failed)) }
        }
    }

    /** Item 34: change order status (enroll/unenroll handled in repo). */
    fun changeOrderStatus(order: CourseOrder, course: Course?, newStatus: OrderStatus) {
        if (!canManageOrders()) {
            _snackbarMessage.tryEmit(str(R.string.msg_orders_only)); return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.changeOrderStatus(order, course, newStatus)
            _isBusy.value = false
            res.onSuccess {
                _snackbarMessage.tryEmit(
                    str(R.string.msg_order_status_changed, str(newStatus.labelRes))
                )
            }.onFailure { _snackbarMessage.tryEmit(str(R.string.msg_order_failed)) }
        }
    }

    fun savePlaybackProgress(
        course: Course,
        lecture: Lecture,
        positionSec: Long,
        completed: Boolean,
        allCourseLectures: List<Lecture>,
    ) {
        viewModelScope.launch {
            val progressMap = (lectureProgress.value as? UiState.Success)?.data
                ?.associateBy { it.lectureId } ?: emptyMap()
            val isDownloaded = videoManager.isVaultReadyForUser(lecture.id, currentUserId) ||
                (progressMap[lecture.id]?.offlineDownloaded == true)
            repository.saveLectureProgress(
                userId = currentUserId,
                course = course,
                lecture = lecture,
                positionSec = positionSec,
                completed = completed,
                offlineDownloaded = isDownloaded,
                allCourseLectures = allCourseLectures,
                existingProgressMap = progressMap,
            )
        }
    }

    fun toggleLectureCompleted(
        course: Course,
        lecture: Lecture,
        completed: Boolean,
        allCourseLectures: List<Lecture>,
    ) {
        viewModelScope.launch {
            val progressMap = (lectureProgress.value as? UiState.Success)?.data
                ?.associateBy { it.lectureId } ?: emptyMap()
            val isDownloaded = videoManager.isVaultReadyForUser(lecture.id, currentUserId) ||
                (progressMap[lecture.id]?.offlineDownloaded == true)
            repository.toggleLectureCompleted(
                userId = currentUserId,
                course = course,
                lecture = lecture,
                completed = completed,
                offlineDownloaded = isDownloaded,
                allCourseLectures = allCourseLectures,
                existingProgressMap = progressMap,
            ).onFailure {
                _snackbarMessage.tryEmit(str(R.string.msg_progress_update_failed))
            }
        }
    }

    fun downloadLectureOffline(course: Course, lecture: Lecture) {
        if (deviceSecurityReport.shouldBlockPlayback) {
            _snackbarMessage.tryEmit(str(R.string.msg_download_blocked_security))
            return
        }
        viewModelScope.launch {
            _snackbarMessage.tryEmit(str(R.string.msg_saving_offline, lecture.title))
            val res = videoManager.downloadLectureToVault(lecture, currentUserId) {
                repository.updateOfflineVaultFlag(currentUserId, course.id, lecture, true)
            }
            res.onFailure {
                _snackbarMessage.tryEmit(str(R.string.msg_offline_download_failed))
            }
        }
    }

    fun removeOfflineLecture(courseId: String, lecture: Lecture) {
        viewModelScope.launch {
            videoManager.removeLectureFromVault(lecture.id)
            repository.updateOfflineVaultFlag(currentUserId, courseId, lecture, false)
            _snackbarMessage.tryEmit(str(R.string.msg_removed_offline))
        }
    }

    fun createCourse(
        title: String,
        subtitle: String,
        description: String,
        category: String,
        level: String,
        coverKey: String,
        publishImmediately: Boolean,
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
    ) {
        viewModelScope.launch {
            val user = (currentUser.value as? UiState.Success)?.data
            val instructorName = user?.displayName ?: str(R.string.default_instructor_name)
            _isBusy.value = true
            val res = repository.createCourse(
                title = title,
                subtitle = subtitle,
                description = description,
                category = category,
                level = level,
                coverKey = coverKey,
                status = if (publishImmediately) CourseStatus.PUBLISHED else CourseStatus.DRAFT,
                enrollmentMode = enrollmentMode,
                drmProtected = drmProtected,
                instructorId = currentUserId,
                instructorName = instructorName,
                categoryId = categoryId,
                priceSdg = priceSdg,
                priceUsdCents = priceUsdCents,
                discountPercent = discountPercent,
                certificateAvailable = certificateAvailable,
                certificateLocalPriceSdg = certificateLocalPriceSdg,
                certificateIntlPriceSdg = certificateIntlPriceSdg,
                coverUrl = coverUrl,
            )
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_course_created)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_course_create_failed)) }
        }
    }

    fun updateCourseDetails(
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
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.updateCourseDetails(
                courseId = courseId,
                title = title,
                subtitle = subtitle,
                description = description,
                category = category,
                level = level,
                coverKey = coverKey,
                enrollmentMode = enrollmentMode,
                drmProtected = drmProtected,
                categoryId = categoryId,
                priceSdg = priceSdg,
                priceUsdCents = priceUsdCents,
                discountPercent = discountPercent,
                certificateAvailable = certificateAvailable,
                certificateLocalPriceSdg = certificateLocalPriceSdg,
                certificateIntlPriceSdg = certificateIntlPriceSdg,
                coverUrl = coverUrl,
            )
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_course_updated)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_course_update_failed)) }
        }
    }

    fun updateCourseStatus(courseId: String, status: CourseStatus) {
        viewModelScope.launch {
            val user = (currentUser.value as? UiState.Success)?.data
            val asAdmin = user?.parsedRole == UserRole.ADMIN && _workspaceMode.value == WorkspaceMode.ADMIN
            repository.updateCourseStatus(courseId, status, asAdmin = asAdmin)
                .onSuccess {
                    _snackbarMessage.tryEmit(str(R.string.msg_course_marked_status, str(status.labelRes)))
                }
                .onFailure {
                    _snackbarMessage.tryEmit(str(R.string.msg_status_update_failed))
                }
        }
    }

    fun deleteCourse(courseId: String) {
        viewModelScope.launch {
            val user = (currentUser.value as? UiState.Success)?.data
            val asAdmin = user?.parsedRole == UserRole.ADMIN && _workspaceMode.value == WorkspaceMode.ADMIN
            repository.deleteCourse(courseId, asAdmin = asAdmin)
                .onSuccess {
                    videoManager.purgeCourseDownloads(courseId)
                    _snackbarMessage.tryEmit(str(R.string.msg_course_deleted_cascade))
                }
                .onFailure { err ->
                    // Missing/building collection-group index: explain, don't dump the raw error.
                    val msg = err.localizedMessage.orEmpty()
                    if (msg.contains("FAILED_PRECONDITION") || msg.contains("requires an index") ||
                        msg.contains("COLLECTION_GROUP")
                    ) {
                        _snackbarMessage.tryEmit(str(R.string.msg_delete_index_building))
                    } else {
                        _snackbarMessage.tryEmit(str(R.string.msg_delete_failed))
                    }
                }
        }
    }

    fun countCourseEnrollments(courseId: String, onResult: (Long) -> Unit) {
        viewModelScope.launch {
            repository.countCourseEnrollments(courseId)
                .onSuccess { onResult(it) }
                .onFailure { err ->
                    val msg = err.localizedMessage.orEmpty()
                    if (msg.contains("FAILED_PRECONDITION") || msg.contains("COLLECTION_GROUP")) {
                        _snackbarMessage.tryEmit(str(R.string.msg_delete_index_building))
                    }
                    onResult(0L)
                }
        }
    }

    fun addLecture(
        course: Course,
        title: String,
        summary: String,
        moduleTitle: String,
        videoUrl: String,
        drmLicenseUrl: String?,
        drmScheme: DrmScheme,
        allowOfflineVault: Boolean,
        orderIndex: Long,
        contentType: LectureContentType = LectureContentType.VIDEO,
        textBody: String = "",
        coverUrl: String = "",
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            // Duration is probed from the video itself, never typed in.
            val probedDurationSec = if (contentType == LectureContentType.VIDEO) {
                probeVideoDurationSec(videoUrl.trim())
            } else {
                0L
            }
            val res = repository.addLecture(
                course = course,
                title = title,
                summary = summary,
                moduleTitle = moduleTitle,
                videoUrl = videoUrl,
                drmLicenseUrl = drmLicenseUrl,
                drmScheme = drmScheme,
                probedDurationSec = probedDurationSec,
                allowOfflineVault = allowOfflineVault,
                orderIndex = orderIndex,
                contentType = contentType,
                textBody = textBody,
                coverUrl = coverUrl,
            )
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_lesson_added, course.title)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_lesson_add_failed)) }
        }
    }

    fun updateLecture(
        course: Course,
        lecture: Lecture,
        title: String,
        summary: String,
        moduleTitle: String,
        videoUrl: String,
        drmLicenseUrl: String?,
        drmScheme: DrmScheme,
        allowOfflineVault: Boolean,
        contentType: LectureContentType = LectureContentType.VIDEO,
        textBody: String = "",
        coverUrl: String = "",
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val probedDurationSec = if (contentType == LectureContentType.VIDEO) {
                probeVideoDurationSec(videoUrl.trim())
            } else {
                0L
            }
            val res = repository.updateLecture(
                course = course,
                lecture = lecture,
                title = title,
                summary = summary,
                moduleTitle = moduleTitle,
                videoUrl = videoUrl,
                drmLicenseUrl = drmLicenseUrl,
                drmScheme = drmScheme,
                probedDurationSec = probedDurationSec,
                allowOfflineVault = allowOfflineVault,
                contentType = contentType,
                textBody = textBody,
                coverUrl = coverUrl,
            )
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_lesson_updated)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_lesson_update_failed)) }
        }
    }

    private suspend fun probeVideoDurationSec(url: String): Long = withContext(Dispatchers.IO) {
        if (!url.startsWith("http")) return@withContext 0L
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(url, HashMap<String, String>())
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            (ms / 1000L).coerceIn(0L, 86400L)
        } catch (e: Exception) {
            Log.w("RepeateckVM", "Duration probe failed: ${e.message}")
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Player learned the real duration; store it back. */
    fun reportVideoDuration(course: Course, lecture: Lecture, durationSec: Long) {
        if (!lecture.isVideo || durationSec <= 0L || durationSec == lecture.durationSec) return
        viewModelScope.launch {
            repository.updateLectureDuration(course, lecture, durationSec)
        }
    }

    fun deleteLecture(course: Course, lecture: Lecture) {
        viewModelScope.launch {
            repository.deleteLecture(course, lecture)
                .onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_lesson_deleted)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_delete_failed)) }
        }
    }

    fun updateUserRoleAndStatus(targetUid: String, role: UserRole, status: AccountStatus) {
        viewModelScope.launch {
            repository.updateUserRoleAndStatus(targetUid, role, status)
                .onSuccess {
                    _snackbarMessage.tryEmit(str(R.string.msg_user_role_updated, str(role.labelRes)))
                }
                .onFailure {
                    _snackbarMessage.tryEmit(str(R.string.msg_user_update_failed))
                }
        }
    }

    fun deleteUser(targetUid: String, displayName: String) {
        if (targetUid == currentUserId) return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.deleteUserAccount(targetUid)
            _isBusy.value = false
            res.onSuccess {
                _snackbarMessage.tryEmit(str(R.string.msg_user_deleted, displayName))
            }.onFailure {
                _snackbarMessage.tryEmit(str(R.string.msg_user_delete_failed))
            }
        }
    }

    /** Save self-edited profile fields; result reported inline on the page. */
    fun updateProfile(
        displayName: String,
        phone: String,
        bio: String,
        photoUrl: String,
        onResult: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val res = repository.updateOwnProfile(currentUserId, displayName, phone, bio, photoUrl)
            onResult(res.isSuccess)
        }
    }

    fun toggleNotifications(enabled: Boolean) {
        // Optimistic: switch moves immediately (item 31).
        _notificationsOverride.value = enabled
        viewModelScope.launch {
            val result = withTimeoutOrNull(15_000) {
                repository.updateNotificationSettings(currentUserId, enabled)
            }
            if (result?.isSuccess == true) {
                _snackbarMessage.tryEmit(
                    str(if (enabled) R.string.msg_alerts_enabled else R.string.msg_alerts_muted)
                )
            } else {
                _notificationsOverride.value = !enabled
                _snackbarMessage.tryEmit(str(R.string.msg_sync_failed))
            }
        }
    }

    fun publishAnnouncement(
        title: String,
        message: String,
        course: Course? = null,
        priority: String = "normal",
        targetAudience: String = "all",
    ) {
        viewModelScope.launch {
            val user = (currentUser.value as? UiState.Success)?.data
            val authorName = user?.displayName ?: str(R.string.default_admin_name)
            _isBusy.value = true
            val res = repository.publishAnnouncement(
                title = title,
                message = message,
                courseId = course?.id,
                courseTitle = course?.title,
                courseInstructorId = course?.instructorId,
                authorId = currentUserId,
                authorName = authorName,
                authorIsAdmin = user?.parsedRole == UserRole.ADMIN,
                priority = priority,
                targetAudience = targetAudience,
            )
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_broadcast_sent)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_broadcast_failed)) }
        }
    }

    fun deleteAnnouncement(announcementId: String) {
        viewModelScope.launch {
            repository.deleteAnnouncement(announcementId)
                .onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_announcement_removed)) }
                .onFailure { _snackbarMessage.tryEmit(str(R.string.msg_remove_failed)) }
        }
    }

    fun notifyMessage(msg: String) {
        _snackbarMessage.tryEmit(msg)
    }

    fun notifyMessageRes(@StringRes resId: Int) {
        _snackbarMessage.tryEmit(str(resId))
    }

    /**
     * Item 31 (admin freeze): previously a single Firestore error —
     * e.g. PERMISSION_DENIED on a query whose rules are not deployed
     * yet — completed this flow forever: the screen stayed on a stale
     * Error/empty state, the role never loaded (header stuck on
     * "Student", admin tabs missing) and nothing recovered until the
     * app was restarted. Now: emit Error, back off, and RESUBSCRIBE,
     * so the UI recovers by itself when rules deploy / network returns.
     * Also bound the wait for the first emission so a silent listener
     * (offline, no cache) becomes a visible Error+retry instead of an
     * endless Loading screen.
     */
    private fun <T> Flow<T>.toUiStateFlow(tagSuffix: String): Flow<UiState<T>> = flow {
        var attempt = 0
        while (true) {
            try {
                // Wrapped: a legitimate first value can itself be null
                // (e.g. profile doc not created yet).
                val firstBox = withTimeoutOrNull(FIRST_EMISSION_TIMEOUT_MS) {
                    listOf(this@toUiStateFlow.first())
                } ?: throw IllegalStateException("Timed out waiting for $tagSuffix")
                attempt = 0
                emit(UiState.Success(firstBox[0]))
                // Continue with live updates (first value may repeat).
                this@toUiStateFlow.collect { value ->
                    attempt = 0
                    emit(UiState.Success(value))
                }
                break // upstream completed normally
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val firestoreError = generateSequence<Throwable>(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                Log.w("RepeateckVM", "Error in $tagSuffix (attempt $attempt)", firestoreError ?: error)
                emit(UiState.Error(str(R.string.msg_sync_retrying)))
                attempt++
                delay(minOf(2_000L * attempt, 30_000L))
            }
        }
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5000L
        private const val FIRST_EMISSION_TIMEOUT_MS = 15_000L
    }
}
