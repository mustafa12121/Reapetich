package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AccountStatus
import com.example.model.Announcement
import com.example.model.Course
import com.example.model.CourseStatus
import com.example.model.EnrollmentRequest
import com.example.model.Lecture
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserDevice
import com.example.model.UserRole

@Composable
fun AdminDashboardScreen(
    allCoursesState: UiState<List<Course>>,
    allUsersState: UiState<List<UserAccount>>,
    announcementsState: UiState<List<Announcement>>,
    selectedCourseLecturesState: UiState<List<Lecture>>,
    selectedCourseRequestsState: UiState<List<EnrollmentRequest>>,
    inspectedUserDevicesState: UiState<List<UserDevice>>,
    currentUserId: String,
    userEmail: String?,
    isEmailVerified: Boolean,
    onSendVerificationEmail: () -> Unit,
    onRefreshEmailVerification: () -> Unit,
    onSelectCourseForEdit: (String) -> Unit,
    onOpenEditCourse: (Course) -> Unit = {},
    onOpenManageLessons: (Course) -> Unit = {},
    onUpdateCourseStatus: (String, CourseStatus) -> Unit,
    onDeleteCourse: (String) -> Unit,
    onOpenManageCategories: () -> Unit = {},
    onOpenAdminOrders: () -> Unit = {},
    onOpenAdminCoupons: () -> Unit = {},
    onCountCourseEnrollments: (String, (Long) -> Unit) -> Unit = { _, cb -> cb(0L) },
    onDeleteLecture: (Course, Lecture) -> Unit,
    onApproveRequest: (Course, EnrollmentRequest) -> Unit,
    onRejectRequest: (Course, EnrollmentRequest) -> Unit,
    onUpdateUserRoleAndStatus: (String, UserRole, AccountStatus) -> Unit,
    onDeleteUser: (String, String) -> Unit,
    onInspectUserDevices: (String?) -> Unit,
    onRemoveUserDevice: (String, String) -> Unit,
    onPublishAnnouncement: (String, String, Course?, String, String) -> Unit,
    onDeleteAnnouncement: (String) -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showBroadcastDialog by remember { mutableStateOf(false) }
    var requestsCourse by remember { mutableStateOf<Course?>(null) }
    var inspectingDevicesUser by remember { mutableStateOf<UserAccount?>(null) }
    var deletingUser by remember { mutableStateOf<UserAccount?>(null) }
    var deletingCourse by remember { mutableStateOf<Course?>(null) }
    var deletingEnrolledCount by remember { mutableStateOf<Long?>(null) }

    val courses = (allCoursesState as? UiState.Success)?.data ?: emptyList()
    val users = (allUsersState as? UiState.Success)?.data ?: emptyList()
    val announcements = (announcementsState as? UiState.Success)?.data ?: emptyList()

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (!isEmailVerified && !userEmail.isNullOrBlank()) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.email_verify_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = stringResource(R.string.email_verify_body, userEmail),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onSendVerificationEmail,
                                modifier = Modifier.weight(1f).testTag("admin_send_verification")
                            ) {
                                Text(stringResource(R.string.action_send_verification), maxLines = 1)
                            }
                            Button(
                                onClick = onRefreshEmailVerification,
                                modifier = Modifier.weight(1f).testTag("admin_refresh_verification")
                            ) {
                                Text(stringResource(R.string.action_refresh_verification), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        item {
            val adminTabs = listOf(
                stringResource(R.string.admin_tab_overview),
                stringResource(R.string.admin_tab_courses, courses.size),
                stringResource(R.string.admin_tab_users, users.size)
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                adminTabs.forEachIndexed { idx, label ->
                    SegmentedButton(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = 3),
                        modifier = Modifier.testTag("admin_tab_$idx")
                    ) {
                        Text(label, maxLines = 1)
                    }
                }
            }
        }

        when (selectedTab) {
            0 -> {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AdminKpiCard(
                            label = stringResource(R.string.kpi_published),
                            value = courses.count { it.parsedStatus == CourseStatus.PUBLISHED }.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        AdminKpiCard(
                            label = stringResource(R.string.kpi_users),
                            value = users.size.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        AdminKpiCard(
                            label = stringResource(R.string.kpi_updates),
                            value = announcements.size.toString(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { showBroadcastDialog = true },
                            modifier = Modifier.weight(1f).testTag("admin_broadcast_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(stringResource(R.string.action_send_update))
                        }
                    }
                }

                item {
                    OutlinedButton(
                        onClick = onOpenManageCategories,
                        modifier = Modifier.fillMaxWidth().testTag("admin_manage_categories_button")
                    ) {
                        Text(stringResource(R.string.action_manage_categories))
                    }
                }

                item {
                    OutlinedButton(
                        onClick = onOpenAdminCoupons,
                        modifier = Modifier.fillMaxWidth().testTag("admin_coupons_button")
                    ) {
                        Text(stringResource(R.string.action_manage_coupons))
                    }
                }

                item {
                    Button(
                        onClick = onOpenAdminOrders,
                        modifier = Modifier.fillMaxWidth().testTag("admin_orders_button")
                    ) {
                        Text(stringResource(R.string.action_review_orders))
                    }
                }

                item {
                    Text(stringResource(R.string.admin_published_updates_header), style = MaterialTheme.typography.titleMedium)
                }

                if (announcements.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.admin_no_updates),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(announcements, key = { it.id }) { ann ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                AnnouncementCard(ann)
                            }
                            IconButton(
                                onClick = { onDeleteAnnouncement(ann.id) },
                                modifier = Modifier.testTag("admin_delete_ann_${ann.id}")
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = stringResource(R.string.cd_delete_update),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            1 -> {
                when (allCoursesState) {
                    is UiState.Loading -> item { CircularProgressIndicator(Modifier.padding(24.dp)) }
                    is UiState.Error -> item { Text(allCoursesState.message, color = MaterialTheme.colorScheme.error) }
                    is UiState.Success -> {
                        if (courses.isEmpty()) {
                            item {
                                Text(
                                    stringResource(R.string.admin_no_courses),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        } else {
                            items(courses, key = { it.id }) { course ->
                                StudioCourseCard(
                                    course = course,
                                    onEditCourse = { onOpenEditCourse(course) },
                                    onEditLectures = {
                                        onSelectCourseForEdit(course.id)
                                        onOpenManageLessons(course)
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
                                    onDelete = {
                                        deletingCourse = course
                                        deletingEnrolledCount = null
                                        onCountCourseEnrollments(course.id) { count ->
                                            deletingEnrolledCount = count
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            2 -> {
                when (allUsersState) {
                    is UiState.Loading -> item { CircularProgressIndicator(Modifier.padding(24.dp)) }
                    is UiState.Error -> item { Text(allUsersState.message, color = MaterialTheme.colorScheme.error) }
                    is UiState.Success -> {
                        items(users, key = { it.uid }) { account ->
                            AdminUserRow(
                                account = account,
                                isSelf = account.uid == currentUserId,
                                onRoleChange = { role ->
                                    onUpdateUserRoleAndStatus(account.uid, role, account.parsedStatus)
                                },
                                onToggleSuspend = {
                                    val nextStatus = if (account.parsedStatus == AccountStatus.ACTIVE) {
                                        AccountStatus.SUSPENDED
                                    } else {
                                        AccountStatus.ACTIVE
                                    }
                                    onUpdateUserRoleAndStatus(account.uid, account.parsedRole, nextStatus)
                                },
                                onInspectDevices = {
                                    onInspectUserDevices(account.uid)
                                    inspectingDevicesUser = account
                                },
                                onDeleteUser = {
                                    deletingUser = account
                                }
                            )
                        }
                    }
                }
            }
        }
    }


    deletingCourse?.let { course ->
        DeleteCourseDialog(
            course = course,
            enrolledCount = deletingEnrolledCount,
            onDismiss = { deletingCourse = null },
            onConfirmDelete = {
                onDeleteCourse(course.id)
                deletingCourse = null
            }
        )
    }

    if (showBroadcastDialog) {
        BroadcastUpdateDialog(
            courses = courses,
            isAdmin = true,
            currentUserId = currentUserId,
            onDismiss = { showBroadcastDialog = false },
            onSend = { title, msg, course, priority, audience ->
                onPublishAnnouncement(title, msg, course, priority, audience)
                showBroadcastDialog = false
            }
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

    inspectingDevicesUser?.let { account ->
        AdminUserDevicesDialog(
            userAccount = account,
            devicesState = inspectedUserDevicesState,
            onDismiss = {
                inspectingDevicesUser = null
                onInspectUserDevices(null)
            },
            onRemoveDevice = { deviceId ->
                onRemoveUserDevice(account.uid, deviceId)
            }
        )
    }

    deletingUser?.let { account ->
        AlertDialog(
            onDismissRequest = { deletingUser = null },
            title = { Text(stringResource(R.string.dialog_delete_user_title)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.dialog_delete_user_body,
                        account.displayName,
                        account.email.ifBlank { account.uid }
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteUser(account.uid, account.displayName)
                        deletingUser = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_user_button")
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingUser = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun AdminKpiCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AdminUserRow(
    account: UserAccount,
    isSelf: Boolean,
    onRoleChange: (UserRole) -> Unit,
    onToggleSuspend: () -> Unit,
    onInspectDevices: () -> Unit,
    onDeleteUser: () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_user_${account.uid}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(
                            text = if (isSelf) {
                                stringResource(R.string.admin_user_you, account.displayName)
                            } else {
                                account.displayName
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = account.email.ifBlank { account.uid },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!isSelf) {
                    IconButton(
                        onClick = onDeleteUser,
                        modifier = Modifier.testTag("admin_delete_user_${account.uid}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete_user),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onInspectDevices,
                    modifier = Modifier.testTag("admin_devices_${account.uid}")
                ) {
                    Icon(Icons.Default.Devices, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.admin_devices_action))
                }
                if (!isSelf) {
                    OutlinedButton(onClick = onToggleSuspend) {
                        Text(
                            stringResource(
                                if (account.parsedStatus == AccountStatus.ACTIVE) {
                                    R.string.action_pause_user
                                } else {
                                    R.string.action_activate_user
                                }
                            )
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                UserRole.entries.forEach { role ->
                    FilterChip(
                        selected = account.parsedRole == role,
                        onClick = { if (!isSelf || role == UserRole.ADMIN) onRoleChange(role) },
                        label = { Text(stringResource(role.labelRes)) },
                        modifier = Modifier.testTag("role_chip_${account.uid}_${role.key}")
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminUserDevicesDialog(
    userAccount: UserAccount,
    devicesState: UiState<List<UserDevice>>,
    onDismiss: () -> Unit,
    onRemoveDevice: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.admin_user_devices_title, userAccount.displayName)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (devicesState) {
                    is UiState.Loading -> CircularProgressIndicator()
                    is UiState.Error -> Text(devicesState.message, color = MaterialTheme.colorScheme.error)
                    is UiState.Success -> {
                        val list = devicesState.data
                        if (list.isEmpty()) {
                            Text(
                                text = stringResource(R.string.admin_no_devices),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            list.forEach { dev ->
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.PhoneAndroid,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(dev.deviceName, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = dev.platform,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = { onRemoveDevice(dev.deviceId) },
                                            modifier = Modifier.testTag("admin_remove_device_${dev.deviceId}")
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
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}
