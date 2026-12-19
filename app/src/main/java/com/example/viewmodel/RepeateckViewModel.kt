package com.example.viewmodel

import android.content.Context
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
import com.example.model.Course
import com.example.model.CourseStatus
import com.example.model.DrmScheme
import com.example.model.EnrollmentMode
import com.example.model.EnrollmentRequest
import com.example.model.Lecture
import com.example.model.LectureProgress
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
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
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

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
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
        viewModelScope.launch {
            val firebaseUser = Firebase.auth.currentUser
            if (firebaseUser != null && firebaseUser.uid == currentUserId) {
                if (!firebaseUser.isEmailVerified) {
                    runCatching {
                        firebaseUser.reload().await()
                        firebaseUser.getIdToken(true).await()
                    }
                }
                val refreshedUser = Firebase.auth.currentUser ?: firebaseUser
                _isEmailVerified.value = refreshedUser.isEmailVerified
                repository.ensureUserProfile(refreshedUser)
                verifyAndRegisterCurrentDevice()
                withContext(Dispatchers.IO) {
                    runCatching {
                        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                            viewModelScope.launch {
                                repository.updateNotificationSettings(currentUserId, true, token)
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
                    _snackbarMessage.tryEmit(err.localizedMessage ?: str(R.string.auth_error_failed))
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
                _snackbarMessage.tryEmit(err.localizedMessage ?: str(R.string.auth_error_failed))
            }
        }
    }

    fun verifyAndRegisterCurrentDevice() {
        if (_isCheckingDevice.value) return
        viewModelScope.launch {
            _isCheckingDevice.value = true
            val res = repository.registerOrHeartbeatDevice(currentUserId, currentDeviceIdentity)
            _isCheckingDevice.value = false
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
                _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_device_remove_failed))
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
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_device_remove_failed)) }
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
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_unable_to_enroll)) }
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
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_request_failed)) }
        }
    }

    fun cancelJoinRequest(course: Course) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.cancelJoinRequest(currentUserId, course.id)
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_request_cancelled)) }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_remove_failed)) }
        }
    }

    fun approveEnrollmentRequest(course: Course, request: EnrollmentRequest) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.approveEnrollmentRequest(course, request)
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_request_approved, request.studentName)) }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_request_action_failed)) }
        }
    }

    fun rejectEnrollmentRequest(course: Course, request: EnrollmentRequest) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.rejectEnrollmentRequest(course.id, request.userId)
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_request_rejected, request.studentName)) }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_request_action_failed)) }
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
                _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_progress_update_failed))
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
                _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_offline_download_failed))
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
            )
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_course_created)) }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_course_create_failed)) }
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
            )
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_course_updated)) }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_course_update_failed)) }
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
                    _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_status_update_failed))
                }
        }
    }

    fun deleteCourse(courseId: String) {
        viewModelScope.launch {
            val user = (currentUser.value as? UiState.Success)?.data
            val asAdmin = user?.parsedRole == UserRole.ADMIN && _workspaceMode.value == WorkspaceMode.ADMIN
            repository.deleteCourse(courseId, asAdmin = asAdmin)
                .onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_course_removed)) }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_delete_failed)) }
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
        durationSec: Long,
        allowOfflineVault: Boolean,
        orderIndex: Long,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.addLecture(
                course = course,
                title = title,
                summary = summary,
                moduleTitle = moduleTitle,
                videoUrl = videoUrl,
                drmLicenseUrl = drmLicenseUrl,
                drmScheme = drmScheme,
                durationSec = durationSec,
                allowOfflineVault = allowOfflineVault,
                orderIndex = orderIndex,
            )
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_lesson_added, course.title)) }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_lesson_add_failed)) }
        }
    }

    fun deleteLecture(course: Course, lecture: Lecture) {
        viewModelScope.launch {
            repository.deleteLecture(course, lecture)
                .onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_lesson_deleted)) }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_delete_failed)) }
        }
    }

    fun updateUserRoleAndStatus(targetUid: String, role: UserRole, status: AccountStatus) {
        viewModelScope.launch {
            repository.updateUserRoleAndStatus(targetUid, role, status)
                .onSuccess {
                    _snackbarMessage.tryEmit(str(R.string.msg_user_role_updated, str(role.labelRes)))
                }
                .onFailure {
                    _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_user_update_failed))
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
                _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_user_delete_failed))
            }
        }
    }

    fun toggleNotifications(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateNotificationSettings(currentUserId, enabled)
                .onSuccess {
                    _snackbarMessage.tryEmit(
                        str(if (enabled) R.string.msg_alerts_enabled else R.string.msg_alerts_muted)
                    )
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
                authorId = currentUserId,
                authorName = authorName,
                priority = priority,
                targetAudience = targetAudience,
            )
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_broadcast_sent)) }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_broadcast_failed)) }
        }
    }

    fun deleteAnnouncement(announcementId: String) {
        viewModelScope.launch {
            repository.deleteAnnouncement(announcementId)
                .onSuccess { _snackbarMessage.tryEmit(str(R.string.msg_announcement_removed)) }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_remove_failed)) }
        }
    }

    fun seedStarterCurriculum() {
        viewModelScope.launch {
            val user = (currentUser.value as? UiState.Success)?.data
            _isBusy.value = true
            val res = repository.seedStarterCurriculum(
                instructorId = currentUserId,
                instructorName = user?.displayName ?: str(R.string.default_coach_name)
            )
            _isBusy.value = false
            res.onSuccess { count ->
                val msg = if (count > 0) {
                    str(R.string.msg_starter_seeded, count)
                } else {
                    str(R.string.msg_starter_already_live)
                }
                _snackbarMessage.tryEmit(msg)
            }.onFailure {
                _snackbarMessage.tryEmit(it.localizedMessage ?: str(R.string.msg_seeding_failed))
            }
        }
    }

    fun notifyMessage(msg: String) {
        _snackbarMessage.tryEmit(msg)
    }

    fun notifyMessageRes(@StringRes resId: Int) {
        _snackbarMessage.tryEmit(str(resId))
    }

    private fun <T> Flow<T>.toUiStateFlow(tagSuffix: String): Flow<UiState<T>> {
        return map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w("RepeateckVM", "Error in $tagSuffix", rootError)
                emit(UiState.Error(rootError.message ?: str(R.string.msg_sync_failed)))
            }
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5000L
    }
}
