package com.example.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import coil.compose.AsyncImage
import com.example.R
import com.example.RepeateckApp
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOut
import com.example.data.RepeateckRepository
import com.example.i18n.LanguageManager
import com.example.model.AccountStatus
import com.example.model.Course
import com.example.model.Lecture
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserDevice
import com.example.model.UserRole
import com.example.model.WorkspaceMode
import com.example.security.DeviceSecurityReport
import com.example.ui.components.LanguageSelector
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CourseDetailScreen
import com.example.ui.screens.InstructorStudioScreen
import com.example.ui.screens.LecturePlayerScreen
import com.example.ui.screens.StudentExploreScreen
import com.example.ui.screens.UpdatesScreen
import com.example.viewmodel.RepeateckViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.serialization.Serializable

@Serializable data object RouteExplore
@Serializable data object RoutePractice
@Serializable data object RouteUpdates
@Serializable data object RouteStudio
@Serializable data object RouteAdmin
@Serializable data class RouteCourseDetail(val courseId: String)
@Serializable data class RoutePlayer(val courseId: String, val lectureId: String)

private data class NavTabItem(
    val route: Any,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val testTag: String,
    val badgeCount: Int = 0,
)

@Composable
fun RepeateckAppRoot(windowSizeClass: WindowSizeClass) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(Unit) {
        if (Firebase.auth.currentUser == null) {
            kotlinx.coroutines.delay(150L)
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedShell(
                currentUserId = user.uid,
                windowSizeClass = windowSizeClass,
                onSignOut = {
                    signOut(credentialManager = credentialManager, scope = scope) {
                        currentUser = null
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedShell(
    currentUserId: String,
    windowSizeClass: WindowSizeClass,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val viewModel: RepeateckViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) as RepeateckApp
                val dbId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                RepeateckViewModel(
                    appContext = app,
                    repository = RepeateckRepository(db),
                    videoManager = app.offlineVideoManager,
                    notificationHelper = app.notificationHelper,
                    securityManager = app.deviceSecurityManager,
                    currentUserId = currentUserId,
                )
            }
        }
    )

    val userState by viewModel.currentUser.collectAsStateWithLifecycle()
    val publishedCoursesState by viewModel.publishedCourses.collectAsStateWithLifecycle()
    val enrollmentsState by viewModel.enrollments.collectAsStateWithLifecycle()
    val progressState by viewModel.lectureProgress.collectAsStateWithLifecycle()
    val announcementsState by viewModel.announcements.collectAsStateWithLifecycle()
    val instructorCoursesState by viewModel.instructorCourses.collectAsStateWithLifecycle()
    val adminCoursesState by viewModel.adminAllCourses.collectAsStateWithLifecycle()
    val adminUsersState by viewModel.adminAllUsers.collectAsStateWithLifecycle()
    val lecturesState by viewModel.selectedCourseLectures.collectAsStateWithLifecycle()
    val myEnrollmentRequestState by viewModel.myEnrollmentRequest.collectAsStateWithLifecycle()
    val selectedCourseRequestsState by viewModel.selectedCourseRequests.collectAsStateWithLifecycle()
    val registeredDevicesState by viewModel.registeredDevices.collectAsStateWithLifecycle()
    val adminInspectedDevicesState by viewModel.adminInspectedUserDevices.collectAsStateWithLifecycle()
    val deviceLimitReached by viewModel.deviceLimitReached.collectAsStateWithLifecycle()
    val offlineDownloads by viewModel.vaultDownloads.collectAsStateWithLifecycle()
    val workspaceMode by viewModel.workspaceMode.collectAsStateWithLifecycle()
    val isEmailVerified by viewModel.isEmailVerified.collectAsStateWithLifecycle()

    val userAccount = (userState as? UiState.Success)?.data
    val registeredDevices = (registeredDevicesState as? UiState.Success)?.data ?: emptyList()
    val snackbarHostState = remember { SnackbarHostState() }
    var showProfileDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    if (userAccount?.parsedStatus == AccountStatus.SUSPENDED) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.account_paused_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(R.string.account_paused_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onSignOut) { Text(stringResource(R.string.action_sign_out)) }
            }
        }
        return
    }

    if (deviceLimitReached) {
        DeviceLimitReachedScreen(
            devices = registeredDevices,
            currentDeviceId = viewModel.currentDeviceIdentity.deviceId,
            onRemoveDevice = viewModel::removeOwnDevice,
            onRetry = viewModel::verifyAndRegisterCurrentDevice,
            onSignOut = onSignOut,
        )
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val isPlayerOrDetail = currentDest?.hasRoute<RoutePlayer>() == true ||
        currentDest?.hasRoute<RouteCourseDetail>() == true

    val isWideLayout = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact

    val announcementsCount = (announcementsState as? UiState.Success)?.data?.size ?: 0
    val role = userAccount?.parsedRole ?: UserRole.STUDENT

    val tabs = remember(role, announcementsCount) {
        buildList {
            add(NavTabItem(RouteExplore, R.string.nav_courses, Icons.Default.Explore, "nav_explore"))
            add(NavTabItem(RoutePractice, R.string.nav_practice, Icons.Default.BookmarkAdded, "nav_vault"))
            add(NavTabItem(RouteUpdates, R.string.nav_updates, Icons.Default.Notifications, "nav_updates", announcementsCount))
            if (role == UserRole.INSTRUCTOR || role == UserRole.ADMIN) {
                add(NavTabItem(RouteStudio, R.string.nav_studio, Icons.Default.VideoLibrary, "nav_studio"))
            }
            if (role == UserRole.ADMIN) {
                add(NavTabItem(RouteAdmin, R.string.nav_admin, Icons.Default.AdminPanelSettings, "nav_admin"))
            }
        }
    }

    val allKnownCourses: List<Course> = remember(publishedCoursesState, instructorCoursesState, adminCoursesState) {
        val list = mutableListOf<Course>()
        (adminCoursesState as? UiState.Success)?.data?.let(list::addAll)
        (instructorCoursesState as? UiState.Success)?.data?.let(list::addAll)
        (publishedCoursesState as? UiState.Success)?.data?.let(list::addAll)
        list.distinctBy { it.id }
    }

    val enrollments = (enrollmentsState as? UiState.Success)?.data ?: emptyList()
    val progressList = (progressState as? UiState.Success)?.data ?: emptyList()
    val progressMap = remember(progressList) { progressList.associateBy { it.lectureId } }

    val navigateToTopTab: (NavTabItem) -> Unit = { item ->
        when (item.route) {
            is RouteStudio -> viewModel.setWorkspaceMode(WorkspaceMode.INSTRUCTOR)
            is RouteAdmin -> viewModel.setWorkspaceMode(WorkspaceMode.ADMIN)
            else -> viewModel.setWorkspaceMode(WorkspaceMode.STUDENT)
        }
        navController.navigate(item.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (!isPlayerOrDetail) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.img_repeateck_logo),
                                contentDescription = stringResource(R.string.cd_repeateck_logo),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                            )
                            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = stringResource(role.labelRes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showProfileDialog = true },
                            modifier = Modifier.testTag("profile_button")
                        ) {
                            val photo = userAccount?.photoUrl
                            if (!photo.isNullOrBlank()) {
                                AsyncImage(
                                    model = photo,
                                    contentDescription = stringResource(R.string.cd_account_profile),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(32.dp).clip(CircleShape)
                                )
                            } else {
                                Icon(
                                    Icons.Default.Person,
                                    contentDescription = stringResource(R.string.cd_account_profile)
                                )
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (!isPlayerOrDetail && !isWideLayout) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    tabs.forEach { tab ->
                        val tabLabel = stringResource(tab.labelRes)
                        val selected = when (tab.route) {
                            is RouteExplore -> currentDest?.hasRoute<RouteExplore>() == true
                            is RoutePractice -> currentDest?.hasRoute<RoutePractice>() == true
                            is RouteUpdates -> currentDest?.hasRoute<RouteUpdates>() == true
                            is RouteStudio -> currentDest?.hasRoute<RouteStudio>() == true
                            is RouteAdmin -> currentDest?.hasRoute<RouteAdmin>() == true
                            else -> false
                        }
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateToTopTab(tab) },
                            icon = {
                                if (tab.badgeCount > 0) {
                                    BadgedBox(badge = { Badge { Text("${tab.badgeCount}") } }) {
                                        Icon(tab.icon, contentDescription = tabLabel)
                                    }
                                } else {
                                    Icon(tab.icon, contentDescription = tabLabel)
                                }
                            },
                            label = { Text(tabLabel, maxLines = 1) },
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!isPlayerOrDetail && isWideLayout) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                    tabs.forEach { tab ->
                        val tabLabel = stringResource(tab.labelRes)
                        val selected = when (tab.route) {
                            is RouteExplore -> currentDest?.hasRoute<RouteExplore>() == true
                            is RoutePractice -> currentDest?.hasRoute<RoutePractice>() == true
                            is RouteUpdates -> currentDest?.hasRoute<RouteUpdates>() == true
                            is RouteStudio -> currentDest?.hasRoute<RouteStudio>() == true
                            is RouteAdmin -> currentDest?.hasRoute<RouteAdmin>() == true
                            else -> false
                        }
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateToTopTab(tab) },
                            icon = {
                                if (tab.badgeCount > 0) {
                                    BadgedBox(badge = { Badge { Text("${tab.badgeCount}") } }) {
                                        Icon(tab.icon, contentDescription = tabLabel)
                                    }
                                } else {
                                    Icon(tab.icon, contentDescription = tabLabel)
                                }
                            },
                            label = { Text(tabLabel) },
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }

            NavHost(
                navController = navController,
                startDestination = RouteExplore,
                modifier = Modifier.weight(1f).fillMaxSize()
            ) {
                composable<RouteExplore> {
                    StudentExploreScreen(
                        coursesState = publishedCoursesState,
                        enrollmentsState = enrollmentsState,
                        userAccount = userAccount,
                        isWideLayout = isWideLayout,
                        onOpenCourse = { courseId ->
                            viewModel.setWorkspaceMode(WorkspaceMode.STUDENT)
                            viewModel.selectCourse(courseId)
                            navController.navigate(RouteCourseDetail(courseId))
                        },
                        onSeedStarterCurriculum = viewModel::seedStarterCurriculum
                    )
                }

                composable<RoutePractice> {
                    com.example.ui.screens.MyLearningScreen(
                        coursesState = publishedCoursesState,
                        enrollmentsState = enrollmentsState,
                        lectureProgressState = progressState,
                        vaultDownloads = offlineDownloads,
                        totalOfflineBytes = viewModel.videoManager.getTotalVaultBytes(),
                        onOpenCourse = { courseId ->
                            viewModel.setWorkspaceMode(WorkspaceMode.STUDENT)
                            viewModel.selectCourse(courseId)
                            navController.navigate(RouteCourseDetail(courseId))
                        },
                        onRemoveOffline = { courseId, lectureId ->
                            viewModel.videoManager.removeLectureFromVault(lectureId)
                            val stub = Lecture(id = lectureId, courseId = courseId)
                            viewModel.removeOfflineLecture(courseId, stub)
                        }
                    )
                }

                composable<RouteUpdates> {
                    val app = context.applicationContext as RepeateckApp
                    UpdatesScreen(
                        announcementsState = announcementsState,
                        userAccount = userAccount,
                        courses = allKnownCourses,
                        hasSystemNotificationPermission = app.notificationHelper.hasNotificationPermission(),
                        onPermissionResult = { granted ->
                            viewModel.notifyMessageRes(
                                if (granted) R.string.msg_system_alerts_enabled
                                else R.string.msg_system_alerts_denied
                            )
                        },
                        onToggleNotifications = viewModel::toggleNotifications,
                        onPublishAnnouncement = viewModel::publishAnnouncement
                    )
                }

                composable<RouteStudio> {
                    InstructorStudioScreen(
                        instructorCoursesState = instructorCoursesState,
                        selectedCourseLecturesState = lecturesState,
                        selectedCourseRequestsState = selectedCourseRequestsState,
                        onSelectCourseForEdit = { cid ->
                            viewModel.setWorkspaceMode(WorkspaceMode.INSTRUCTOR)
                            viewModel.selectCourse(cid)
                        },
                        onCreateCourse = viewModel::createCourse,
                        onUpdateCourseDetails = viewModel::updateCourseDetails,
                        onUpdateCourseStatus = viewModel::updateCourseStatus,
                        onDeleteCourse = viewModel::deleteCourse,
                        onAddLecture = viewModel::addLecture,
                        onDeleteLecture = viewModel::deleteLecture,
                        onApproveRequest = viewModel::approveEnrollmentRequest,
                        onRejectRequest = viewModel::rejectEnrollmentRequest,
                        onSeedStarterCurriculum = viewModel::seedStarterCurriculum
                    )
                }

                composable<RouteAdmin> {
                    AdminDashboardScreen(
                        allCoursesState = adminCoursesState,
                        allUsersState = adminUsersState,
                        announcementsState = announcementsState,
                        selectedCourseLecturesState = lecturesState,
                        selectedCourseRequestsState = selectedCourseRequestsState,
                        inspectedUserDevicesState = adminInspectedDevicesState,
                        currentUserId = currentUserId,
                        userEmail = userAccount?.email ?: Firebase.auth.currentUser?.email,
                        isEmailVerified = isEmailVerified,
                        onSendVerificationEmail = viewModel::sendEmailVerification,
                        onRefreshEmailVerification = viewModel::refreshEmailVerificationStatus,
                        onSelectCourseForEdit = { cid ->
                            viewModel.setWorkspaceMode(WorkspaceMode.ADMIN)
                            viewModel.selectCourse(cid)
                        },
                        onUpdateCourseDetails = viewModel::updateCourseDetails,
                        onUpdateCourseStatus = viewModel::updateCourseStatus,
                        onDeleteCourse = viewModel::deleteCourse,
                        onAddLecture = viewModel::addLecture,
                        onDeleteLecture = viewModel::deleteLecture,
                        onApproveRequest = viewModel::approveEnrollmentRequest,
                        onRejectRequest = viewModel::rejectEnrollmentRequest,
                        onUpdateUserRoleAndStatus = viewModel::updateUserRoleAndStatus,
                        onDeleteUser = viewModel::deleteUser,
                        onInspectUserDevices = viewModel::inspectUserDevicesAsAdmin,
                        onRemoveUserDevice = viewModel::removeUserDeviceAsAdmin,
                        onPublishAnnouncement = viewModel::publishAnnouncement,
                        onDeleteAnnouncement = viewModel::deleteAnnouncement,
                        onSeedStarterCurriculum = viewModel::seedStarterCurriculum
                    )
                }

                composable<RouteCourseDetail> { entry ->
                    val route = entry.toRoute<RouteCourseDetail>()
                    LaunchedEffect(route.courseId) {
                        viewModel.selectCourse(route.courseId)
                    }
                    val course = allKnownCourses.firstOrNull { it.id == route.courseId }
                    val enrollment = enrollments.firstOrNull { it.courseId == route.courseId }
                    val enrollmentRequest = (myEnrollmentRequestState as? UiState.Success)?.data
                        ?.takeIf { it.courseId == route.courseId }
                    val lectures = (lecturesState as? UiState.Success)?.data ?: emptyList()

                    CourseDetailScreen(
                        course = course,
                        lecturesState = lecturesState,
                        enrollment = enrollment,
                        enrollmentRequest = enrollmentRequest,
                        progressMap = progressMap,
                        vaultDownloads = offlineDownloads,
                        onBack = { navController.popBackStack() },
                        onEnroll = viewModel::enrollInCourse,
                        onRequestJoin = viewModel::submitJoinRequest,
                        onCancelJoinRequest = viewModel::cancelJoinRequest,
                        onPlayLecture = { c, lec ->
                            navController.navigate(RoutePlayer(c.id, lec.id))
                        },
                        onDownloadLecture = viewModel::downloadLectureOffline,
                        onRemoveDownload = { c, lec ->
                            viewModel.removeOfflineLecture(c.id, lec)
                        },
                        onToggleComplete = { c, lec, done ->
                            viewModel.toggleLectureCompleted(c, lec, done, lectures)
                        }
                    )
                }

                composable<RoutePlayer> { entry ->
                    val route = entry.toRoute<RoutePlayer>()
                    LaunchedEffect(route.courseId) {
                        viewModel.selectCourse(route.courseId)
                    }
                    val course = allKnownCourses.firstOrNull { it.id == route.courseId }
                    val lectures = (lecturesState as? UiState.Success)?.data ?: emptyList()
                    val lecture = lectures.firstOrNull { it.id == route.lectureId }

                    val watermarkIdentity = remember(userAccount, currentUserId) {
                        val label = userAccount?.email?.ifBlank { userAccount.displayName }
                            ?: userAccount?.displayName?.ifBlank { currentUserId }
                            ?: currentUserId
                        "$label • ${currentUserId.take(6)}"
                    }

                    LecturePlayerScreen(
                        course = course,
                        lecture = lecture,
                        allLectures = lectures,
                        userId = currentUserId,
                        watermarkText = watermarkIdentity,
                        securityReport = viewModel.deviceSecurityReport,
                        initialProgress = progressMap[route.lectureId],
                        downloadInfo = offlineDownloads[route.lectureId],
                        videoManager = viewModel.videoManager,
                        onBack = { navController.popBackStack() },
                        onSaveProgress = { c, lec, pos, done ->
                            viewModel.savePlaybackProgress(c, lec, pos, done, lectures)
                        },
                        onToggleComplete = { c, lec, done ->
                            viewModel.toggleLectureCompleted(c, lec, done, lectures)
                        },
                        onDownloadOffline = viewModel::downloadLectureOffline,
                        onSelectNextLecture = { nextLec ->
                            navController.navigate(RoutePlayer(route.courseId, nextLec.id)) {
                                popUpTo<RoutePlayer> { inclusive = true }
                            }
                        }
                    )
                }
            }
        }
    }

    if (showProfileDialog) {
        ProfileAccountDialog(
            userAccount = userAccount,
            workspaceMode = workspaceMode,
            isEmailVerified = isEmailVerified,
            devices = registeredDevices,
            currentDeviceId = viewModel.currentDeviceIdentity.deviceId,
            securityReport = viewModel.deviceSecurityReport,
            onSendVerificationEmail = viewModel::sendEmailVerification,
            onRefreshEmailVerification = viewModel::refreshEmailVerificationStatus,
            onRemoveDevice = viewModel::removeOwnDevice,
            onDismiss = { showProfileDialog = false },
            onSignOut = {
                showProfileDialog = false
                onSignOut()
            }
        )
    }
}

@Composable
private fun DeviceLimitReachedScreen(
    devices: List<UserDevice>,
    currentDeviceId: String,
    onRemoveDevice: (String) -> Unit,
    onRetry: () -> Unit,
    onSignOut: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .testTag("device_limit_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Devices,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp)
            )
            Spacer(Modifier.size(12.dp))
            Text(
                text = stringResource(R.string.device_limit_title, devices.size.coerceAtLeast(2)),
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(Modifier.size(8.dp))
            Text(
                text = stringResource(R.string.device_limit_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.size(16.dp))

            devices.forEach { dev ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Default.PhoneAndroid,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.deviceName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = stringResource(R.string.device_last_active, dev.platform),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (dev.deviceId != currentDeviceId) {
                            OutlinedButton(
                                onClick = { onRemoveDevice(dev.deviceId) },
                                modifier = Modifier.testTag("limit_remove_device_${dev.deviceId}")
                            ) {
                                Text(stringResource(R.string.device_remove))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.size(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier.weight(1f).testTag("device_limit_retry")
                ) {
                    Text(stringResource(R.string.action_refresh_devices))
                }
                Button(
                    onClick = onSignOut,
                    modifier = Modifier.weight(1f).testTag("device_limit_sign_out")
                ) {
                    Text(stringResource(R.string.action_sign_out))
                }
            }
        }
    }
}

@Composable
private fun ProfileAccountDialog(
    userAccount: UserAccount?,
    workspaceMode: WorkspaceMode,
    isEmailVerified: Boolean,
    devices: List<UserDevice>,
    currentDeviceId: String,
    securityReport: DeviceSecurityReport,
    onSendVerificationEmail: () -> Unit,
    onRefreshEmailVerification: () -> Unit,
    onRemoveDevice: (String) -> Unit,
    onDismiss: () -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val selectedLanguage by LanguageManager.selectedLanguage.collectAsStateWithLifecycle()
    val roleLabel = stringResource(userAccount?.parsedRole?.labelRes ?: UserRole.STUDENT.labelRes)
    val workspaceLabel = stringResource(workspaceMode.labelRes)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = userAccount?.displayName ?: stringResource(R.string.account_default_name),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = userAccount?.email ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilterChip(
                    selected = true,
                    onClick = {},
                    label = { Text(stringResource(R.string.account_role_view_chip, roleLabel, workspaceLabel)) }
                )

                val accountEmail = userAccount?.email?.ifBlank { null } ?: Firebase.auth.currentUser?.email
                if (!isEmailVerified && !accountEmail.isNullOrBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.email_verify_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = stringResource(R.string.email_verify_body, accountEmail),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            OutlinedButton(
                                onClick = onSendVerificationEmail,
                                modifier = Modifier.fillMaxWidth().testTag("profile_send_verification")
                            ) {
                                Text(stringResource(R.string.action_send_verification))
                            }
                            Button(
                                onClick = onRefreshEmailVerification,
                                modifier = Modifier.fillMaxWidth().testTag("profile_refresh_verification")
                            ) {
                                Text(stringResource(R.string.action_refresh_verification))
                            }
                        }
                    }
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.Security,
                                contentDescription = null,
                                tint = if (securityReport.isRooted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.security_status_title),
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Text(
                            text = when {
                                securityReport.isRooted -> stringResource(R.string.security_root_detected_title)
                                securityReport.isEmulator -> stringResource(R.string.security_emulator_debug_notice)
                                else -> stringResource(R.string.security_safe_device)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (securityReport.isRooted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(R.string.security_aes_active),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.registered_devices_title, devices.size),
                        style = MaterialTheme.typography.titleSmall
                    )
                    devices.forEach { dev ->
                        val isCurrent = dev.deviceId == currentDeviceId
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.PhoneAndroid,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dev.deviceName, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = if (isCurrent) {
                                            "${dev.platform} • ${stringResource(R.string.device_current_badge)}"
                                        } else {
                                            dev.platform
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!isCurrent) {
                                    IconButton(
                                        onClick = { onRemoveDevice(dev.deviceId) },
                                        modifier = Modifier.testTag("profile_remove_device_${dev.deviceId}")
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = stringResource(R.string.device_remove),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                LanguageSelector(
                    selectedLanguage = selectedLanguage,
                    onSelectLanguage = { lang -> LanguageManager.setLanguage(context, lang) }
                )
                Text(
                    text = stringResource(R.string.account_offline_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onSignOut,
                modifier = Modifier.testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_sign_out))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}
