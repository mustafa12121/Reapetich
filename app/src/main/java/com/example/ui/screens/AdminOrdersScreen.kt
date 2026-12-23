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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Course
import com.example.model.CourseOrder
import com.example.model.OrderStatus
import com.example.ui.components.formatPriceSdg
import com.example.ui.components.orderStatusColors
import java.text.DateFormat
import java.util.Date

private enum class OrderSort { TIME_NEWEST, TIME_OLDEST, STUDENT, COURSE }

/**
 * Order review for admin + orders manager (items 33-35): WhatsApp-receipt
 * orders, status filter + sort (time/student/course) + search, quick
 * approve/reject, and full status control on every order. Approving
 * enrolls; moving away from approved unenrolls (repository).
 * [embedded] = orders-manager top tab (no back bar; shell provides nav).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminOrdersScreen(
    orders: List<CourseOrder>,
    courses: List<Course>,
    onBack: () -> Unit,
    onApproveOrder: (CourseOrder, Course) -> Unit,
    onRejectOrder: (CourseOrder) -> Unit,
    onChangeOrderStatus: (CourseOrder, Course?, OrderStatus) -> Unit = { _, _, _ -> },
    embedded: Boolean = false,
) {
    var filter by remember { mutableStateOf<OrderStatus?>(OrderStatus.PENDING_REVIEW) }
    var sort by remember { mutableStateOf(OrderSort.TIME_NEWEST) }
    var query by remember { mutableStateOf("") }
    var approving by remember { mutableStateOf<CourseOrder?>(null) }
    var rejecting by remember { mutableStateOf<CourseOrder?>(null) }
    var changing by remember { mutableStateOf<Pair<CourseOrder, OrderStatus>?>(null) }

    val sorted = remember(orders, filter, sort, query) {
        val q = query.trim().lowercase()
        val filtered = orders.filter { order ->
            (filter == null || order.parsedStatus == filter) &&
                (q.isEmpty() || order.studentName.lowercase().contains(q) ||
                    (order.studentEmail?.lowercase()?.contains(q) == true) ||
                    order.courseTitle.lowercase().contains(q))
        }
        when (sort) {
            OrderSort.TIME_NEWEST ->
                filtered.sortedByDescending { it.createdAt?.seconds ?: 0L }
            OrderSort.TIME_OLDEST ->
                filtered.sortedBy { it.createdAt?.seconds ?: 0L }
            OrderSort.STUDENT -> filtered.sortedWith(
                compareBy<CourseOrder> { it.studentName.lowercase() }
                    .thenByDescending { it.createdAt?.seconds ?: 0L }
            )
            OrderSort.COURSE -> filtered.sortedWith(
                compareBy<CourseOrder> { it.courseTitle.lowercase() }
                    .thenByDescending { it.createdAt?.seconds ?: 0L }
            )
        }
    }
    val pendingCount = orders.count { it.parsedStatus == OrderStatus.PENDING_REVIEW }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (!embedded) TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = { Text(stringResource(R.string.admin_orders_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("admin_orders_back")) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().padding(innerPadding)
        ) {
            item {
                Text(
                    stringResource(R.string.admin_orders_pending_count, pendingCount),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.size(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    FilterChip(
                        selected = filter == null,
                        onClick = { filter = null },
                        label = { Text(stringResource(R.string.admin_orders_filter_all)) }
                    )
                    listOf(
                        OrderStatus.PENDING_REVIEW,
                        OrderStatus.APPROVED,
                        OrderStatus.REJECTED,
                        OrderStatus.AWAITING_PAYMENT,
                        OrderStatus.CANCELLED,
                    ).forEach { status ->
                        FilterChip(
                            selected = filter == status,
                            onClick = { filter = status },
                            label = { Text(stringResource(status.labelRes)) }
                        )
                    }
                }
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.admin_orders_search)) },
                    modifier = Modifier.fillMaxWidth().testTag("admin_orders_search")
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    stringResource(R.string.admin_orders_sort_by),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.size(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf(
                        OrderSort.TIME_NEWEST to R.string.admin_orders_sort_newest,
                        OrderSort.TIME_OLDEST to R.string.admin_orders_sort_oldest,
                        OrderSort.STUDENT to R.string.admin_orders_sort_student,
                        OrderSort.COURSE to R.string.admin_orders_sort_course,
                    ).forEach { (value, labelRes) ->
                        FilterChip(
                            selected = sort == value,
                            onClick = { sort = value },
                            label = { Text(stringResource(labelRes)) },
                            modifier = Modifier.testTag("admin_orders_sort_${value.name}")
                        )
                    }
                }
            }

            if (sorted.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.admin_orders_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(sorted, key = { it.id }) { order ->
                OrderReviewCard(
                    order = order,
                    courseKnown = courses.any { it.id == order.courseId },
                    onApprove = { approving = order },
                    onReject = { rejecting = order },
                    onChangeStatus = { status -> changing = order to status },
                )
            }
        }
    }

    approving?.let { order ->
        val course = courses.firstOrNull { it.id == order.courseId }
        AlertDialog(
            onDismissRequest = { approving = null },
            title = { Text(stringResource(R.string.admin_orders_approve_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.admin_orders_approve_body,
                        order.studentName,
                        order.courseTitle,
                        formatPriceSdg(order.totalSdg),
                    )
                )
            },
            confirmButton = {
                TextButton(
                    enabled = course != null,
                    onClick = {
                        if (course != null) onApproveOrder(order, course)
                        approving = null
                    }
                ) { Text(stringResource(R.string.action_approve_order)) }
            },
            dismissButton = {
                TextButton(onClick = { approving = null }) {
                    Text(stringResource(R.string.action_cancel_edit))
                }
            }
        )
    }

    changing?.let { (order, newStatus) ->
        val course = courses.firstOrNull { it.id == order.courseId }
        AlertDialog(
            onDismissRequest = { changing = null },
            title = { Text(stringResource(R.string.admin_orders_change_status_title)) },
            text = {
                Text(
                    stringResource(
                        when {
                            newStatus == OrderStatus.APPROVED ->
                                R.string.admin_orders_change_to_approved_body
                            order.parsedStatus == OrderStatus.APPROVED ||
                                newStatus == OrderStatus.CANCELLED ||
                                newStatus == OrderStatus.REJECTED ->
                                R.string.admin_orders_change_from_approved_body
                            else -> R.string.admin_orders_change_status_body
                        },
                        order.studentName,
                        order.courseTitle,
                        stringResource(newStatus.labelRes),
                    )
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newStatus != OrderStatus.APPROVED || course != null,
                    onClick = {
                        onChangeOrderStatus(order, course, newStatus)
                        changing = null
                    }
                ) { Text(stringResource(R.string.admin_orders_change_status_action)) }
            },
            dismissButton = {
                TextButton(onClick = { changing = null }) {
                    Text(stringResource(R.string.action_cancel_edit))
                }
            }
        )
    }

    rejecting?.let { order ->
        AlertDialog(
            onDismissRequest = { rejecting = null },
            title = { Text(stringResource(R.string.admin_orders_reject_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.admin_orders_reject_body,
                        order.studentName,
                        order.courseTitle,
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRejectOrder(order)
                    rejecting = null
                }) {
                    Text(
                        stringResource(R.string.action_reject_order),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { rejecting = null }) {
                    Text(stringResource(R.string.action_cancel_edit))
                }
            }
        )
    }
}

@Composable
private fun OrderReviewCard(
    order: CourseOrder,
    courseKnown: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onChangeStatus: (OrderStatus) -> Unit = {},
) {
    val dateText = order.createdAt?.let {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(it.seconds * 1000L))
    } ?: ""
    val certificateText = when {
        order.certificateLocal && order.certificateIntl ->
            stringResource(R.string.certificate_both)
        order.certificateLocal -> stringResource(R.string.certificate_local_title)
        order.certificateIntl -> stringResource(R.string.certificate_intl_title)
        else -> stringResource(R.string.certificate_none)
    }

    val statusColors = orderStatusColors(order.parsedStatus)
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = statusColors.cardContainer),
        border = BorderStroke(1.5.dp, statusColors.border),
        modifier = Modifier.fillMaxWidth().testTag("order_card_${order.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    order.courseTitle,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                androidx.compose.material3.Surface(
                    shape = MaterialTheme.shapes.small,
                    color = statusColors.chipContainer
                ) {
                    Text(
                        stringResource(order.parsedStatus.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColors.chipContent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                stringResource(R.string.admin_orders_student, order.studentName) +
                    (order.studentEmail?.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                stringResource(R.string.admin_orders_certificate, certificateText),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!order.couponCode.isNullOrBlank()) {
                Text(
                    stringResource(
                        R.string.admin_orders_coupon,
                        order.couponCode,
                        order.couponDiscountPercent,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                stringResource(
                    R.string.admin_orders_total_method,
                    formatPriceSdg(order.totalSdg),
                    stringResource(order.parsedPaymentMethod.labelRes),
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            if (dateText.isNotBlank()) {
                Text(
                    dateText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (order.parsedStatus == OrderStatus.PENDING_REVIEW ||
                order.parsedStatus == OrderStatus.AWAITING_PAYMENT
            ) {
                Spacer(Modifier.size(6.dp))
                if (!courseKnown) {
                    Text(
                        stringResource(R.string.admin_orders_course_missing),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onApprove,
                        enabled = courseKnown,
                        modifier = Modifier.weight(1f).testTag("approve_order_${order.id}")
                    ) { Text(stringResource(R.string.action_approve_order)) }
                    OutlinedButton(
                        onClick = onReject,
                        modifier = Modifier.weight(1f).testTag("reject_order_${order.id}")
                    ) {
                        Text(
                            stringResource(R.string.action_reject_order),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            Spacer(Modifier.size(8.dp))
            Text(
                stringResource(R.string.admin_orders_change_status),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.size(4.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                OrderStatus.entries.forEach { status ->
                    FilterChip(
                        selected = order.parsedStatus == status,
                        enabled = status != OrderStatus.APPROVED || courseKnown,
                        onClick = { onChangeStatus(status) },
                        label = { Text(stringResource(status.labelRes)) },
                        modifier = Modifier.testTag("order_status_${order.id}_${status.key}")
                    )
                }
            }
            order.statusHistory.lastOrNull()?.let { entry ->
                val parts = entry.split("|")
                val at = parts.getOrNull(2)?.toLongOrNull()
                if (at != null) {
                    Text(
                        stringResource(
                            R.string.admin_orders_last_change,
                            DateFormat.getDateTimeInstance(
                                DateFormat.MEDIUM, DateFormat.SHORT
                            ).format(Date(at))
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
