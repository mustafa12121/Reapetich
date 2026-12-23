package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Course
import com.example.model.CourseCategory
import com.example.model.EnrollmentMode
import com.example.model.EnrollmentRequest
import com.example.model.EnrollmentRequestStatus
import com.example.model.UiState
import java.util.Locale

internal val COURSE_LEVEL_OPTIONS = listOf("Beginner", "Intermediate", "Advanced")
internal val COVER_OPTIONS = listOf("homerow", "speed", "accuracy", "compose", "security", "cloud")

/** Price + certificate controls shared by create/edit course dialogs. */
internal data class CommerceState(
    val isFree: Boolean,
    val priceSdgText: String,
    val priceUsdText: String,
    val discountText: String,
    val certificateAvailable: Boolean,
    val certLocalText: String,
    val certIntlText: String,
)

@Composable
internal fun CommerceFields(
    state: CommerceState,
    onChange: (CommerceState) -> Unit,
) {
    Text(stringResource(R.string.label_price), style = MaterialTheme.typography.labelMedium)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.toggle_free_course), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = state.isFree, onCheckedChange = { onChange(state.copy(isFree = it)) })
    }
    if (!state.isFree) {
        OutlinedTextField(
            value = state.priceSdgText,
            onValueChange = { onChange(state.copy(priceSdgText = it.filter { ch -> ch.isDigit() })) },
            label = { Text(stringResource(R.string.field_price_sdg)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().testTag("course_price_sdg_input")
        )
        OutlinedTextField(
            value = state.priceUsdText,
            onValueChange = { v ->
                onChange(state.copy(priceUsdText = v.filter { ch -> ch.isDigit() || ch == '.' }))
            },
            label = { Text(stringResource(R.string.field_price_usd)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth().testTag("course_price_usd_input")
        )
        OutlinedTextField(
            value = state.discountText,
            onValueChange = { onChange(state.copy(discountText = it.filter { ch -> ch.isDigit() }.take(2))) },
            label = { Text(stringResource(R.string.field_discount_percent)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.toggle_certificate_available), style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = state.certificateAvailable,
            onCheckedChange = { onChange(state.copy(certificateAvailable = it)) },
            modifier = Modifier.testTag("course_certificate_toggle")
        )
    }
    if (state.certificateAvailable) {
        OutlinedTextField(
            value = state.certLocalText,
            onValueChange = { onChange(state.copy(certLocalText = it.filter { ch -> ch.isDigit() })) },
            label = { Text(stringResource(R.string.field_certificate_local_price)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.certIntlText,
            onValueChange = { onChange(state.copy(certIntlText = it.filter { ch -> ch.isDigit() })) },
            label = { Text(stringResource(R.string.field_certificate_intl_price)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

internal fun CommerceState.priceSdg(): Long =
    if (isFree) 0L else priceSdgText.toLongOrNull()?.coerceAtLeast(0L) ?: 0L

internal fun CommerceState.priceUsdCents(): Long =
    if (isFree) 0L else ((priceUsdText.toDoubleOrNull() ?: 0.0) * 100).toLong().coerceAtLeast(0L)

internal fun CommerceState.discount(): Long =
    if (isFree) 0L else (discountText.toLongOrNull() ?: 0L).coerceIn(0L, 90L)

@Composable
internal fun CategoryPicker(
    categories: List<CourseCategory>,
    selectedId: String,
    selectedName: String,
    onSelect: (CourseCategory?) -> Unit,
) {
    val arabic = Locale.getDefault().language == "ar"
    Text(stringResource(R.string.label_category), style = MaterialTheme.typography.labelMedium)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            FilterChip(
                selected = selectedId.isBlank(),
                onClick = { onSelect(null) },
                label = { Text(stringResource(R.string.category_general)) }
            )
        }
        items(categories) { cat ->
            FilterChip(
                selected = selectedId == cat.id || (selectedId.isBlank() && selectedName == cat.name),
                onClick = { onSelect(cat) },
                label = { Text(cat.displayName(arabic)) }
            )
        }
    }
}

/** Multi-step delete: enrolled count + type the course name exactly. */
@Composable
fun DeleteCourseDialog(
    course: Course,
    enrolledCount: Long?,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit,
) {
    var typedName by remember(course.id) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_delete_course_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (enrolledCount == null) {
                    CircularProgressIndicator()
                } else {
                    Text(
                        stringResource(
                            R.string.dialog_delete_course_body,
                            enrolledCount,
                            course.title
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Text(
                    stringResource(R.string.dialog_delete_course_type_name),
                    style = MaterialTheme.typography.labelMedium
                )
                OutlinedTextField(
                    value = typedName,
                    onValueChange = { typedName = it },
                    label = { Text(course.title) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("delete_course_name_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                enabled = enrolledCount != null && typedName.trim() == course.title.trim(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("confirm_delete_course")
            ) { Text(stringResource(R.string.action_delete_course_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
internal fun EnrollmentModePicker(
    selected: EnrollmentMode,
    onSelect: (EnrollmentMode) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.enrollment_mode_label),
            style = MaterialTheme.typography.labelMedium
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EnrollmentMode.entries.forEach { mode ->
                FilterChip(
                    selected = selected == mode,
                    onClick = { onSelect(mode) },
                    label = { Text(stringResource(mode.labelRes)) },
                    modifier = Modifier.testTag("enrollment_mode_chip_${mode.key}")
                )
            }
        }
        Text(
            text = stringResource(
                if (selected == EnrollmentMode.AUTO) {
                    R.string.enrollment_mode_auto_hint
                } else {
                    R.string.enrollment_mode_approval_hint
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun EnrollmentRequestsDialog(
    course: Course,
    requestsState: UiState<List<EnrollmentRequest>>,
    onDismiss: () -> Unit,
    onApprove: (EnrollmentRequest) -> Unit,
    onReject: (EnrollmentRequest) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_requests_title, course.title)) },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 380.dp)
            ) {
                when (requestsState) {
                    is UiState.Loading -> {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                    is UiState.Error -> {
                        Text(
                            text = requestsState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    is UiState.Success -> {
                        val list = requestsState.data
                        if (list.isEmpty()) {
                            Text(
                                text = stringResource(R.string.requests_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterStart)
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                list.forEach { req ->
                                    EnrollmentRequestRow(
                                        request = req,
                                        onApprove = { onApprove(req) },
                                        onReject = { onReject(req) }
                                    )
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

@Composable
private fun EnrollmentRequestRow(
    request: EnrollmentRequest,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val status = request.parsedStatus
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("enrollment_request_row_${request.userId}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(request.studentName, style = MaterialTheme.typography.titleSmall)
                    if (request.studentEmail.isNotBlank()) {
                        Text(
                            text = request.studentEmail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = when (status) {
                        EnrollmentRequestStatus.PENDING -> MaterialTheme.colorScheme.tertiaryContainer
                        EnrollmentRequestStatus.APPROVED -> MaterialTheme.colorScheme.secondaryContainer
                        EnrollmentRequestStatus.REJECTED -> MaterialTheme.colorScheme.errorContainer
                    }
                ) {
                    Text(
                        text = stringResource(status.labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = when (status) {
                            EnrollmentRequestStatus.PENDING -> MaterialTheme.colorScheme.onTertiaryContainer
                            EnrollmentRequestStatus.APPROVED -> MaterialTheme.colorScheme.onSecondaryContainer
                            EnrollmentRequestStatus.REJECTED -> MaterialTheme.colorScheme.onErrorContainer
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (status != EnrollmentRequestStatus.APPROVED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onApprove,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("approve_request_${request.userId}")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.action_approve))
                    }
                    if (status != EnrollmentRequestStatus.REJECTED) {
                        OutlinedButton(
                            onClick = onReject,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reject_request_${request.userId}")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(stringResource(R.string.action_reject))
                        }
                    }
                }
            }
        }
    }
}
