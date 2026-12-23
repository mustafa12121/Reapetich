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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.sp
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
import com.example.model.AccountStatus
import com.example.model.Course
import com.example.model.Lecture
import com.example.model.UiState
import com.example.model.UserDevice
import com.example.model.UserRole
import com.example.model.WorkspaceMode
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AdminCouponsScreen
import com.example.ui.screens.AdminOrdersScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CheckoutScreen
import com.example.ui.screens.CheckoutSelection
import com.example.ui.screens.CourseDetailScreen
import com.example.ui.screens.PaymentScreen
import com.example.ui.screens.CategoriesScreen
import com.example.ui.screens.CourseEditorScreen
import com.example.ui.screens.InstructorStudioScreen
import com.example.ui.screens.LessonsEditorScreen
import com.example.ui.screens.LecturePlayerScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.StudentExploreScreen
import com.example.ui.screens.TrainerScreen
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
@Serializable data class RouteCheckout(val courseId: String)
@Serializable data object RouteCreateCourse
@Serializable data object RouteManageCategories
@Serializable data object RouteAdminOrders
@Serializable data object RouteAdminCoupons
@Serializable data object RouteProfile
@Serializable data class RouteTrainer(val trainerId: String)
@Serializable data class RouteEditCourse(val courseId: String)
@Serializable data class RouteManageLessons(val courseId: String)
@Serializable data class RoutePayment(
    val courseId: String,
    val certificateLocal: Boolean,
    val certificateIntl: Boolean,
    val couponCode: String?,
    val couponDiscountPercent: Long,
)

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
    val adminAnnouncementsState by viewModel.adminAnnouncements.collectAsStateWithLifecycle()
    val categoriesState by viewModel.categories.collectAsStateWithLifecycle()
    val publicProfilesState by viewModel.publicProfiles.collectAsStateWithLifecycle()
    val tagsState by viewModel.tags.collectAsStateWithLifecycle()
    val allOrdersState by viewModel.allOrders.collectAsStateWithLifecycle()
    val myOrdersState by viewModel.myOrders.collectAsStateWithLifecycle()
    val adminCouponsState by viewModel.adminCoupons.collectAsStateWithLifecycle()
    val unseenAnnouncementsCount by viewModel.unseenAnnouncementsCount.collectAsStateWithLifecycle()
    val instructorCoursesState by viewModel.instructorCourses.collectAsStateWithLifecycle()
    val adminCoursesState by viewModel.adminAllCourses.collectAsStateWithLifecycle()
    val adminUsersState by viewModel.adminAllUsers.collectAsStateWithLifecycle()
    val lecturesState by viewModel.selectedCourseLectures.collectAsStateWithLifecycle()
    val myEnrollmentRequestState by viewModel.myEnrollmentRequest.collectAsStateWithLifecycle()
    val myRatingState by viewModel.mySelectedCourseRating.collectAsStateWithLifecycle()
    val selectedCourseRequestsState by viewModel.selectedCourseRequests.collectAsStateWithLifecycle()
    val registeredDevicesState by viewModel.registeredDevices.collectAsStateWithLifecycle()
    val adminInspectedDevicesState by viewModel.adminInspectedUserDevices.collectAsStateWithLifecycle()
    val deviceLimitReached by viewModel.deviceLimitReached.collectAsStateWithLifecycle()
    val offlineDownloads by viewModel.vaultDownloads.collectAsStateWithLifecycle()
    val workspaceMode by viewModel.workspaceMode.collectAsStateWithLifecycle()
    val notificationsOverride by viewModel.notificationsOverride.collectAsStateWithLifecycle()
    val isEmailVerified by viewModel.isEmailVerified.collectAsStateWithLifecycle()

    val userAccount = (userState as? UiState.Success)?.data
    val registeredDevices = (registeredDevicesState as? UiState.Success)?.data ?: emptyList()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collect { msg ->
            // Item 31: replace, never queue — a backlog of snackbars
            // looked like a stuck/frozen screen.
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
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
        currentDest?.hasRoute<RouteCourseDetail>() == true ||
        currentDest?.hasRoute<RouteCheckout>() == true ||
        currentDest?.hasRoute<RoutePayment>() == true ||
        currentDest?.hasRoute<RouteCreateCourse>() == true ||
        currentDest?.hasRoute<RouteEditCourse>() == true ||
        currentDest?.hasRoute<RouteManageLessons>() == true ||
        currentDest?.hasRoute<RouteManageCategories>() == true ||
        (currentDest?.hasRoute<RouteAdminOrders>() == true &&
            userAccount?.parsedRole != UserRole.ORDERS_MANAGER) ||
        currentDest?.hasRoute<RouteAdminCoupons>() == true ||
        currentDest?.hasRoute<RouteProfile>() == true ||
        currentDest?.hasRoute<RouteTrainer>() == true

    val isWideLayout = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact

    // Badge counts only unseen announcements.
    val announcementsCount = unseenAnnouncementsCount
    val categories = (categoriesState as? UiState.Success)?.data ?: emptyList()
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
            if (role == UserRole.ORDERS_MANAGER) {
                // Orders ONLY: no Studio, no Admin (item 33).
                add(NavTabItem(RouteAdminOrders, R.string.nav_orders, Icons.Default.ReceiptLong, "nav_orders"))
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
    val myOrders = (myOrdersState as? UiState.Success)?.data ?: emptyList()
    var myLearningInitialTab by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableIntStateOf(0)
    }
    val progressList = (progressState as? UiState.Success)?.data ?: emptyList()
    val progressMap = remember(progressList) { progressList.associateBy { it.lectureId } }

    val navigateToTopTab: (NavTabItem) -> Unit = { item ->
        when (item.route) {
            is RouteStudio -> viewModel.setWorkspaceMode(WorkspaceMode.INSTRUCTOR)
            is RouteAdmin -> viewModel.setWorkspaceMode(WorkspaceMode.ADMIN)
            is RouteAdminOrders -> viewModel.setWorkspaceMode(WorkspaceMode.ORDERS_MANAGER)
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
                                    // Item 31: while the profile/role is
                                    // still loading, say so instead of
                                    // wrongly labelling an admin "Student".
                                    text = if (userAccount == null) {
                                        stringResource(R.string.role_loading)
                                    } else {
                                        stringResource(role.labelRes)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { navController.navigate(RouteProfile) },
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
                            is RouteAdminOrders -> currentDest?.hasRoute<RouteAdminOrders>() == true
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
                            label = { Text(tabLabel, maxLines = 1, softWrap = false, fontSize = 11.sp) },
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
        // Item 31: visible, non-blocking sync state. The shell stays
        // fully responsive while data loads/retries in background.
        if (userAccount == null && !isPlayerOrDetail) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(
                        if (userState is UiState.Error) R.string.msg_sync_retrying
                        else R.string.profile_loading
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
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
                            is RouteAdminOrders -> currentDest?.hasRoute<RouteAdminOrders>() == true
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
                            label = { Text(tabLabel, maxLines = 1, softWrap = false, fontSize = 11.sp) },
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
                        publicProfiles = (publicProfilesState as? UiState.Success)?.data ?: emptyList(),
                        onOpenTrainer = { trainerId ->
                            navController.navigate(RouteTrainer(trainerId))
                        },
                    )
                }

                composable<RoutePractice> {
                    com.example.ui.screens.MyLearningScreen(
                        coursesState = publishedCoursesState,
                        enrollmentsState = enrollmentsState,
                        myOrdersState = myOrdersState,
                        initialTab = myLearningInitialTab,
                        lectureProgressState = progressState,
                        vaultDownloads = offlineDownloads,
                        totalOfflineBytes = viewModel.videoManager.getTotalVaultBytes(),
                        onOpenCourse = { courseId ->
                            viewModel.setWorkspaceMode(WorkspaceMode.STUDENT)
                            viewModel.selectCourse(courseId)
                            navController.navigate(RouteCourseDetail(courseId))
                        },
                        onOpenTrainer = { trainerId ->
                            navController.navigate(RouteTrainer(trainerId))
                        },
                        onRemoveOffline = { courseId, lectureId ->
                            viewModel.videoManager.removeLectureFromVault(lectureId)
                            val stub = Lecture(id = lectureId, courseId = courseId)
                            viewModel.removeOfflineLecture(courseId, stub)
                        }
                    )
                }

                composable<RouteUpdates> {
                    LaunchedEffect(Unit) { viewModel.markAnnouncementsSeen() }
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
                        notificationsEnabled = notificationsOverride
                            ?: (userAccount?.notificationsEnabled != false),
                        onToggleNotifications = viewModel::toggleNotifications,
                        onPublishAnnouncement = viewModel::publishAnnouncement
                    )
                }

                composable<RouteStudio> {
                    if (role != UserRole.INSTRUCTOR && role != UserRole.ADMIN) {
                        AdminOnlyNotice(onBack = { navController.popBackStack() })
                    } else InstructorStudioScreen(
                        instructorCoursesState = instructorCoursesState,
                        selectedCourseLecturesState = lecturesState,
                        selectedCourseRequestsState = selectedCourseRequestsState,
                        onSelectCourseForEdit = { cid ->
                            viewModel.setWorkspaceMode(WorkspaceMode.INSTRUCTOR)
                            viewModel.selectCourse(cid)
                        },
                        onOpenCreateCourse = { navController.navigate(RouteCreateCourse) },
                        onOpenEditCourse = { course ->
                            navController.navigate(RouteEditCourse(course.id))
                        },
                        onOpenManageLessons = { course ->
                            navController.navigate(RouteManageLessons(course.id))
                        },
                        onUpdateCourseStatus = viewModel::updateCourseStatus,
                        onDeleteCourse = viewModel::deleteCourse,
                        onCountCourseEnrollments = viewModel::countCourseEnrollments,
                        onDeleteLecture = viewModel::deleteLecture,
                        onApproveRequest = viewModel::approveEnrollmentRequest,
                        onRejectRequest = viewModel::rejectEnrollmentRequest,
                    )
                }

                composable<RouteAdmin> {
                    if (role != UserRole.ADMIN) {
                        AdminOnlyNotice(onBack = { navController.popBackStack() })
                    } else AdminDashboardScreen(
                        allCoursesState = adminCoursesState,
                        allUsersState = adminUsersState,
                        announcementsState = adminAnnouncementsState,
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
                        onOpenEditCourse = { course ->
                            navController.navigate(RouteEditCourse(course.id))
                        },
                        onOpenManageLessons = { course ->
                            navController.navigate(RouteManageLessons(course.id))
                        },
                        onUpdateCourseStatus = viewModel::updateCourseStatus,
                        onDeleteCourse = viewModel::deleteCourse,
                        onOpenManageCategories = { navController.navigate(RouteManageCategories) },
                        onOpenAdminOrders = { navController.navigate(RouteAdminOrders) },
                        onOpenAdminCoupons = { navController.navigate(RouteAdminCoupons) },
                        onCountCourseEnrollments = viewModel::countCourseEnrollments,
                        onDeleteLecture = viewModel::deleteLecture,
                        onApproveRequest = viewModel::approveEnrollmentRequest,
                        onRejectRequest = viewModel::rejectEnrollmentRequest,
                        onUpdateUserRoleAndStatus = viewModel::updateUserRoleAndStatus,
                        onDeleteUser = viewModel::deleteUser,
                        onInspectUserDevices = viewModel::inspectUserDevicesAsAdmin,
                        onRemoveUserDevice = viewModel::removeUserDeviceAsAdmin,
                        onPublishAnnouncement = viewModel::publishAnnouncement,
                        onDeleteAnnouncement = viewModel::deleteAnnouncement,
                    )
                }

                composable<RouteManageCategories> {
                    // Admin only: teachers/instructors never see this page.
                    if (role == UserRole.ADMIN) {
                        CategoriesScreen(
                            categories = categories,
                            storedTags = (tagsState as? UiState.Success)?.data ?: emptyList(),
                            courses = allKnownCourses,
                            onBack = { navController.popBackStack() },
                            onSaveCategory = viewModel::saveCategory,
                            onDeleteCategory = viewModel::deleteCategory,
                            onPromoteLegacyCategory = viewModel::promoteLegacyCategory,
                            onDeleteLegacyCategory = viewModel::deleteLegacyCategory,
                            onAddTag = viewModel::addTag,
                            onRenameTag = viewModel::renameTag,
                            onDeleteTag = viewModel::deleteTag,
                        )
                    } else {
                        AdminOnlyNotice(onBack = { navController.popBackStack() })
                    }
                }

                composable<RouteAdminOrders> {
                    if (role == UserRole.ADMIN || role == UserRole.ORDERS_MANAGER) {
                        AdminOrdersScreen(
                            orders = (allOrdersState as? UiState.Success)?.data ?: emptyList(),
                            courses = allKnownCourses,
                            embedded = role == UserRole.ORDERS_MANAGER,
                            onBack = { navController.popBackStack() },
                            onApproveOrder = viewModel::approveOrder,
                            onRejectOrder = { order -> viewModel.rejectOrder(order) },
                            onChangeOrderStatus = viewModel::changeOrderStatus,
                        )
                    } else {
                        AdminOnlyNotice(onBack = { navController.popBackStack() })
                    }
                }

                composable<RouteAdminCoupons> {
                    // Admin only: discount codes page, not a popup.
                    if (role == UserRole.ADMIN) {
                        AdminCouponsScreen(
                            coupons = (adminCouponsState as? UiState.Success)?.data ?: emptyList(),
                            courses = allKnownCourses,
                            onBack = { navController.popBackStack() },
                            onSaveCoupon = viewModel::saveCoupon,
                            onSetCouponActive = viewModel::setCouponActive,
                            onDeleteCoupon = viewModel::deleteCoupon,
                        )
                    } else {
                        AdminOnlyNotice(onBack = { navController.popBackStack() })
                    }
                }

                composable<RouteCreateCourse> {
                    if (role != UserRole.INSTRUCTOR && role != UserRole.ADMIN) {
                        AdminOnlyNotice(onBack = { navController.popBackStack() })
                    } else CourseEditorScreen(
                        course = null,
                        categories = categories,
                        onBack = { navController.popBackStack() },
                        onCreate = { title, sub, desc, cat, level, cover, pub, mode, drm, catId, sdg, usd, disc, cert, certLocal, certIntl, coverUrl ->
                            viewModel.createCourse(
                                title, sub, desc, cat, level, cover, pub, mode, drm,
                                catId, sdg, usd, disc, cert, certLocal, certIntl, coverUrl
                            )
                        },
                        onSave = { _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> }
                    )
                }

                composable<RouteEditCourse> { entry ->
                    val route = entry.toRoute<RouteEditCourse>()
                    val course = allKnownCourses.firstOrNull { it.id == route.courseId }
                    if (role != UserRole.INSTRUCTOR && role != UserRole.ADMIN) {
                        AdminOnlyNotice(onBack = { navController.popBackStack() })
                    } else if (course != null) {
                        CourseEditorScreen(
                            course = course,
                            categories = categories,
                            onBack = { navController.popBackStack() },
                            onCreate = { _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
                            onSave = { title, sub, desc, cat, level, cover, mode, drm, catId, sdg, usd, disc, cert, certLocal, certIntl, coverUrl ->
                                viewModel.updateCourseDetails(
                                    course.id, title, sub, desc, cat, level, cover, mode, drm,
                                    catId, sdg, usd, disc, cert, certLocal, certIntl, coverUrl
                                )
                            }
                        )
                    }
                }

                composable<RouteManageLessons> { entry ->
                    val route = entry.toRoute<RouteManageLessons>()
                    LaunchedEffect(route.courseId) {
                        viewModel.selectCourse(route.courseId)
                    }
                    val course = allKnownCourses.firstOrNull { it.id == route.courseId }
                    val lectures = (lecturesState as? UiState.Success)?.data ?: emptyList()
                    if (role != UserRole.INSTRUCTOR && role != UserRole.ADMIN) {
                        AdminOnlyNotice(onBack = { navController.popBackStack() })
                    } else if (course != null) {
                        LessonsEditorScreen(
                            course = course,
                            lectures = lectures,
                            onBack = { navController.popBackStack() },
                            onAddLecture = { title, sum, mod, url, lic, scheme, allowOffline, type, body, coverUrl ->
                                viewModel.addLecture(
                                    course, title, sum, mod, url, lic, scheme, allowOffline,
                                    lectures.size.toLong(), type, body, coverUrl
                                )
                            },
                            onUpdateLecture = { lecture, title, sum, mod, url, lic, scheme, allowOffline, type, body, coverUrl ->
                                viewModel.updateLecture(
                                    course, lecture, title, sum, mod, url, lic, scheme,
                                    allowOffline, type, body, coverUrl
                                )
                            },
                            onDeleteLecture = { lec -> viewModel.deleteLecture(course, lec) }
                        )
                    }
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
                        },
                        onCheckout = { c ->
                            navController.navigate(RouteCheckout(c.id))
                        },
                        onOpenTrainer = { trainerId ->
                            navController.navigate(RouteTrainer(trainerId))
                        },
                        currentUserId = currentUserId,
                        myRating = (myRatingState as? UiState.Success)?.data
                            ?.takeIf { it.courseId == route.courseId },
                        onRateCourse = viewModel::submitCourseRating
                    )
                }

                composable<RouteTrainer> { entry ->
                    val route = entry.toRoute<RouteTrainer>()
                    val trainerCourses = allKnownCourses
                        .filter { it.instructorId == route.trainerId }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                    val trainerProfile = (publicProfilesState as? UiState.Success)?.data
                        ?.firstOrNull { it.uid == route.trainerId || it.id == route.trainerId }
                    TrainerScreen(
                        profile = trainerProfile,
                        fallbackName = trainerCourses.firstOrNull()?.instructorName ?: "",
                        courses = trainerCourses,
                        enrollmentsByCourseId = enrollments.associateBy { it.courseId },
                        onBack = { navController.popBackStack() },
                        onOpenCourse = { courseId ->
                            viewModel.setWorkspaceMode(WorkspaceMode.STUDENT)
                            viewModel.selectCourse(courseId)
                            navController.navigate(RouteCourseDetail(courseId))
                        }
                    )
                }

                composable<RouteCheckout> { entry ->
                    val route = entry.toRoute<RouteCheckout>()
                    val course = allKnownCourses.firstOrNull { it.id == route.courseId }
                    if (course != null) {
                        CheckoutScreen(
                            course = course,
                            existingActiveOrder = myOrders.firstOrNull {
                                it.courseId == course.id && it.parsedStatus.isActive
                            },
                            onOpenMyOrders = {
                                myLearningInitialTab = 1
                                navController.navigate(RoutePractice) {
                                    popUpTo<RouteExplore> { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onBack = { navController.popBackStack() },
                            onValidateCoupon = { code, onResult ->
                                viewModel.validateCoupon(code, course.id, onResult)
                            },
                            onContinue = { selection: CheckoutSelection ->
                                navController.navigate(
                                    RoutePayment(
                                        courseId = course.id,
                                        certificateLocal = selection.certificateLocal,
                                        certificateIntl = selection.certificateIntl,
                                        couponCode = selection.couponCode,
                                        couponDiscountPercent = selection.couponDiscountPercent,
                                    )
                                )
                            }
                        )
                    }
                }

                composable<RoutePayment> { entry ->
                    val route = entry.toRoute<RoutePayment>()
                    val course = allKnownCourses.firstOrNull { it.id == route.courseId }
                    if (course != null) {
                        PaymentScreen(
                            course = course,
                            selection = CheckoutSelection(
                                certificateLocal = route.certificateLocal,
                                certificateIntl = route.certificateIntl,
                                couponCode = route.couponCode,
                                couponDiscountPercent = route.couponDiscountPercent,
                            ),
                            studentName = userAccount?.displayName ?: "",
                            studentEmail = userAccount?.email ?: "",
                            existingActiveOrder = myOrders.firstOrNull {
                                it.courseId == course.id && it.parsedStatus.isActive
                            },
                            onOpenMyOrders = {
                                myLearningInitialTab = 1
                                navController.navigate(RoutePractice) {
                                    popUpTo<RouteExplore> { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onBack = { navController.popBackStack() },
                            onSubmitOrder = { method, proofNote, onCreated ->
                                viewModel.placeOrder(
                                    course = course,
                                    certificateLocal = route.certificateLocal,
                                    certificateIntl = route.certificateIntl,
                                    couponCode = route.couponCode,
                                    couponDiscountPercent = route.couponDiscountPercent,
                                    paymentMethod = method,
                                    paymentProofNote = proofNote,
                                ) {
                                    onCreated()
                                    navController.popBackStack<RouteCourseDetail>(inclusive = false)
                                }
                            }
                        )
                    }
                }

                composable<RouteProfile> {
                    val account = userAccount
                    if (account != null) {
                        ProfileScreen(
                            userAccount = account,
                            workspaceMode = workspaceMode,
                            isEmailVerified = isEmailVerified,
                            devices = registeredDevices,
                            currentDeviceId = viewModel.currentDeviceIdentity.deviceId,
                            securityReport = viewModel.deviceSecurityReport,
                            onBack = { navController.popBackStack() },
                            onSaveProfile = viewModel::updateProfile,
                            notificationsEnabled = notificationsOverride
                                ?: account.notificationsEnabled,
                            onToggleNotifications = viewModel::toggleNotifications,
                            onSendVerificationEmail = viewModel::sendEmailVerification,
                            onRefreshEmailVerification = viewModel::refreshEmailVerificationStatus,
                            onRemoveDevice = viewModel::removeOwnDevice,
                            onSignOut = onSignOut,
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(stringResource(R.string.profile_loading))
                        }
                    }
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
                        onReportDuration = viewModel::reportVideoDuration,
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
private fun AdminOnlyNotice(onBack: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(R.string.msg_admin_only),
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onBack) { Text(stringResource(R.string.action_back)) }
    }
}
