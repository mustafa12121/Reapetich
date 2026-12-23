package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Coupon
import com.example.model.Course
import java.text.DateFormat
import java.util.Date

/**
 * Admin-only discount/coupon codes management as a full page
 * (Mustafa 22 Dec 2026 — separate page, not a popup). Create/edit form
 * at the top, list of codes with status below.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminCouponsScreen(
    coupons: List<Coupon>,
    courses: List<Course>,
    onBack: () -> Unit,
    onSaveCoupon: (
        originalCode: String?,
        code: String,
        discountPercent: Long,
        active: Boolean,
        courseIds: List<String>,
        expiresAtMillis: Long?,
        usageLimit: Long,
        onResult: (Boolean) -> Unit,
    ) -> Unit,
    onSetCouponActive: (String, Boolean, (Boolean) -> Unit) -> Unit,
    onDeleteCoupon: (String, (Boolean) -> Unit) -> Unit,
) {
    var editingCode by remember { mutableStateOf<String?>(null) }
    var codeText by remember { mutableStateOf("") }
    var percentText by remember { mutableStateOf("") }
    var active by remember { mutableStateOf(true) }
    var selectedCourseIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var expiresAtMillis by remember { mutableStateOf<Long?>(null) }
    var usageLimitText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<Pair<Boolean, Int>?>(null) }
    var deleting by remember { mutableStateOf<Coupon?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }

    fun resetForm() {
        editingCode = null
        codeText = ""
        percentText = ""
        active = true
        selectedCourseIds = emptySet()
        expiresAtMillis = null
        usageLimitText = ""
    }

    fun startEdit(coupon: Coupon) {
        editingCode = coupon.code.ifBlank { coupon.id }
        codeText = coupon.code.ifBlank { coupon.id }
        percentText = coupon.discountPercent.toString()
        active = coupon.active
        selectedCourseIds = coupon.scopedCourseIds.toSet()
        expiresAtMillis = coupon.expiresAt?.toDate()?.time
        usageLimitText = if (coupon.usageLimit > 0L) coupon.usageLimit.toString() else ""
        banner = null
    }

    val codeValid = codeText.trim().uppercase().matches(Regex("[A-Z0-9_-]{3,40}"))
    val percent = percentText.toLongOrNull()
    val percentValid = percent != null && percent in 1L..100L
    val usageLimit = if (usageLimitText.isBlank()) 0L else usageLimitText.toLongOrNull()
    val limitValid = usageLimit != null && usageLimit >= 0L
    val formValid = codeValid && percentValid && limitValid && !busy

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = { Text(stringResource(R.string.admin_coupons_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("admin_coupons_back")) {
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
                    stringResource(R.string.admin_coupons_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            banner?.let { (success, messageRes) ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (success) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            stringResource(messageRes),
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            stringResource(
                                if (editingCode == null) R.string.admin_coupons_new
                                else R.string.admin_coupons_edit
                            ),
                            style = MaterialTheme.typography.titleMedium
                        )
                        OutlinedTextField(
                            value = codeText,
                            onValueChange = { codeText = it.uppercase().take(40) },
                            label = { Text(stringResource(R.string.admin_coupons_code)) },
                            singleLine = true,
                            isError = codeText.isNotBlank() && !codeValid,
                            supportingText = if (codeText.isNotBlank() && !codeValid) {
                                { Text(stringResource(R.string.admin_coupons_invalid_code)) }
                            } else null,
                            modifier = Modifier.fillMaxWidth().testTag("coupon_code_input")
                        )
                        OutlinedTextField(
                            value = percentText,
                            onValueChange = { percentText = it.filter { ch -> ch.isDigit() }.take(3) },
                            label = { Text(stringResource(R.string.admin_coupons_percent)) },
                            singleLine = true,
                            isError = percentText.isNotBlank() && !percentValid,
                            supportingText = if (percentText.isNotBlank() && !percentValid) {
                                { Text(stringResource(R.string.admin_coupons_invalid_percent)) }
                            } else null,
                            modifier = Modifier.fillMaxWidth().testTag("coupon_percent_input")
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.admin_coupons_active))
                            Switch(
                                checked = active,
                                onCheckedChange = { active = it },
                                modifier = Modifier.testTag("coupon_active_switch")
                            )
                        }
                        Text(
                            stringResource(R.string.admin_coupons_courses),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            stringResource(R.string.admin_coupons_courses_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        courses.forEach { course ->
                            FilterChip(
                                selected = course.id in selectedCourseIds,
                                onClick = {
                                    selectedCourseIds = if (course.id in selectedCourseIds) {
                                        selectedCourseIds - course.id
                                    } else {
                                        selectedCourseIds + course.id
                                    }
                                },
                                label = { Text(course.title) },
                                modifier = Modifier.testTag("coupon_course_${course.id}")
                            )
                        }
                        Text(
                            stringResource(R.string.admin_coupons_expiry),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                expiresAtMillis?.let {
                                    DateFormat.getDateInstance().format(Date(it))
                                } ?: stringResource(R.string.admin_coupons_no_expiry),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            OutlinedButton(onClick = { showDatePicker = true }) {
                                Text(stringResource(R.string.admin_coupons_pick_expiry))
                            }
                            if (expiresAtMillis != null) {
                                TextButton(onClick = { expiresAtMillis = null }) {
                                    Text(stringResource(R.string.admin_coupons_clear_expiry))
                                }
                            }
                        }
                        OutlinedTextField(
                            value = usageLimitText,
                            onValueChange = { usageLimitText = it.filter { ch -> ch.isDigit() }.take(7) },
                            label = { Text(stringResource(R.string.admin_coupons_usage_limit)) },
                            singleLine = true,
                            isError = usageLimitText.isNotBlank() && !limitValid,
                            supportingText = if (usageLimitText.isNotBlank() && !limitValid) {
                                { Text(stringResource(R.string.admin_coupons_invalid_limit)) }
                            } else null,
                            modifier = Modifier.fillMaxWidth().testTag("coupon_limit_input")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = formValid,
                                onClick = {
                                    busy = true
                                    banner = null
                                    onSaveCoupon(
                                        editingCode,
                                        codeText.trim().uppercase(),
                                        percent ?: 0L,
                                        active,
                                        selectedCourseIds.toList(),
                                        expiresAtMillis,
                                        usageLimit ?: 0L,
                                    ) { success ->
                                        busy = false
                                        if (success) {
                                            banner = true to R.string.admin_coupons_saved
                                            resetForm()
                                        } else {
                                            banner = false to R.string.admin_coupons_save_failed
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("coupon_save")
                            ) {
                                if (busy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(Modifier.size(8.dp))
                                }
                                Text(stringResource(R.string.admin_coupons_save))
                            }
                            if (editingCode != null) {
                                OutlinedButton(onClick = { resetForm() }) {
                                    Text(stringResource(R.string.action_cancel))
                                }
                            }
                        }
                    }
                }
            }

            if (coupons.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.admin_coupons_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(coupons, key = { it.id.ifBlank { it.code } }) { coupon ->
                CouponCard(
                    coupon = coupon,
                    courses = courses,
                    onEdit = { startEdit(coupon) },
                    onToggleActive = {
                        onSetCouponActive(
                            coupon.code.ifBlank { coupon.id },
                            !coupon.active
                        ) { success ->
                            banner = if (success) {
                                true to R.string.admin_coupons_saved
                            } else {
                                false to R.string.admin_coupons_save_failed
                            }
                        }
                    },
                    onDelete = { deleting = coupon },
                )
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = expiresAtMillis
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        // End of the picked day (UTC millis from picker + 1 day).
                        expiresAtMillis = datePickerState.selectedDateMillis?.plus(86_400_000L)
                        showDatePicker = false
                    }
                ) { Text(stringResource(R.string.admin_coupons_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    deleting?.let { coupon ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.admin_coupons_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.admin_coupons_delete_body,
                        coupon.code.ifBlank { coupon.id }
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteCoupon(coupon.code.ifBlank { coupon.id }) { success ->
                            banner = if (success) {
                                true to R.string.admin_coupons_deleted
                            } else {
                                false to R.string.admin_coupons_save_failed
                            }
                            if (success && editingCode == coupon.code.ifBlank { coupon.id }) {
                                resetForm()
                            }
                        }
                        deleting = null
                    }
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun CouponCard(
    coupon: Coupon,
    courses: List<Course>,
    onEdit: () -> Unit,
    onToggleActive: () -> Unit,
    onDelete: () -> Unit,
) {
    val now = System.currentTimeMillis()
    val expired = coupon.expiresAt != null && coupon.expiresAt.toDate().time <= now
    val exhausted = coupon.usageLimit > 0L && coupon.usedCount >= coupon.usageLimit
    val statusRes = when {
        !coupon.active -> R.string.admin_coupons_inactive
        expired -> R.string.admin_coupons_expired
        exhausted -> R.string.admin_coupons_exhausted
        else -> R.string.admin_coupons_active
    }
    val scopeLabel = if (coupon.scopedCourseIds.isEmpty()) {
        stringResource(R.string.admin_coupons_all_courses)
    } else {
        coupon.scopedCourseIds.joinToString { id ->
            courses.firstOrNull { it.id == id }?.title ?: id
        }
    }
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    coupon.code.ifBlank { coupon.id },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    stringResource(R.string.coupon_applied, coupon.discountPercent),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                stringResource(statusRes),
                style = MaterialTheme.typography.bodySmall,
                color = if (statusRes == R.string.admin_coupons_active) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.error
                }
            )
            Text(
                scopeLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                if (coupon.usageLimit > 0L) {
                    stringResource(R.string.admin_coupons_used, coupon.usedCount, coupon.usageLimit)
                } else {
                    stringResource(R.string.admin_coupons_used_unlimited, coupon.usedCount)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            coupon.expiresAt?.let { expiry ->
                Text(
                    stringResource(
                        R.string.admin_coupons_expires_on,
                        DateFormat.getDateInstance().format(expiry.toDate())
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit) {
                    Text(stringResource(R.string.action_edit))
                }
                OutlinedButton(onClick = onToggleActive) {
                    Text(
                        stringResource(
                            if (coupon.active) R.string.admin_coupons_deactivate
                            else R.string.admin_coupons_activate
                        )
                    )
                }
                TextButton(onClick = onDelete) {
                    Text(
                        stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
