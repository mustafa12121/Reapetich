package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.Course
import com.example.model.CourseOrder
import com.example.model.PaymentMethod
import com.example.ui.components.courseCoverModel
import com.example.ui.components.CoursePriceText
import com.example.ui.components.formatPriceSdg

data class CheckoutSelection(
    val certificateLocal: Boolean,
    val certificateIntl: Boolean,
    val couponCode: String?,
    val couponDiscountPercent: Long,
)

private fun certificateTotalSdg(course: Course, local: Boolean, intl: Boolean): Long =
    if (!course.certificateAvailable) {
        0L
    } else {
        (if (local) course.certificateLocalPriceSdg.coerceAtLeast(0L) else 0L) +
            (if (intl) course.certificateIntlPriceSdg.coerceAtLeast(0L) else 0L)
    }

/**
 * Item 40: the coupon percent applies to the TOTAL (discounted course
 * price + selected certificates), not the course price alone. The
 * course's own discountPercent still applies to the course price only,
 * before the coupon. E.g. course 8K + certificates 68K with a 50%
 * coupon = -38K, total 38K.
 */
private fun orderSubtotalSdg(course: Course, local: Boolean, intl: Boolean): Long =
    course.discountedPriceSdg.coerceAtLeast(0L) + certificateTotalSdg(course, local, intl)

private fun couponDiscountSdg(subtotalSdg: Long, couponPercent: Long): Long =
    subtotalSdg.coerceAtLeast(0L) * couponPercent.coerceIn(0L, 100L) / 100L

private fun orderTotalSdg(course: Course, local: Boolean, intl: Boolean, couponPercent: Long): Long {
    val subtotal = orderSubtotalSdg(course, local, intl)
    return (subtotal - couponDiscountSdg(subtotal, couponPercent)).coerceAtLeast(0L)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckoutScreen(
    course: Course,
    onBack: () -> Unit,
    onValidateCoupon: (String, (Long?) -> Unit) -> Unit,
    onContinue: (CheckoutSelection) -> Unit,
    existingActiveOrder: CourseOrder? = null,
    onOpenMyOrders: () -> Unit = {},
) {
    var certificateLocal by remember { mutableStateOf(false) }
    var certificateIntl by remember { mutableStateOf(false) }
    var couponCode by remember { mutableStateOf("") }
    var couponPercent by remember { mutableLongStateOf(0L) }
    var couponMessage by remember { mutableStateOf<String?>(null) }
    val couponInvalidMessage = stringResource(R.string.coupon_invalid)

    val coursePriceSdg = course.discountedPriceSdg.coerceAtLeast(0L)
    val certTotalSdg = certificateTotalSdg(course, certificateLocal, certificateIntl)
    // Coupon applies to course + certificates (item 40).
    val couponDiscountSdg = couponDiscountSdg(coursePriceSdg + certTotalSdg, couponPercent)
    val totalSdg = orderTotalSdg(course, certificateLocal, certificateIntl, couponPercent)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = { Text(stringResource(R.string.checkout_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("checkout_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.order_summary_total),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formatPriceSdg(totalSdg),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Button(
                        enabled = existingActiveOrder == null,
                        onClick = {
                            onContinue(
                                CheckoutSelection(
                                    certificateLocal = certificateLocal,
                                    certificateIntl = certificateIntl,
                                    couponCode = couponCode.trim().takeIf { it.isNotBlank() && couponPercent > 0L },
                                    couponDiscountPercent = couponPercent,
                                )
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("checkout_continue")
                    ) {
                        Text(stringResource(R.string.cta_continue_to_payment))
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (existingActiveOrder != null) {
                item { ExistingActiveOrderCard(existingActiveOrder, onOpenMyOrders) }
            }
            item { OrderCourseSummaryCard(course = course) }

            if (course.certificateAvailable) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.checkout_add_certificate),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = stringResource(R.string.checkout_certificate_optional),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        CertificateOptionCard(
                            title = stringResource(R.string.certificate_local_title),
                            description = stringResource(R.string.certificate_local_desc),
                            priceSdg = course.certificateLocalPriceSdg,
                            checked = certificateLocal,
                            testTag = "certificate_local",
                            onCheckedChange = { certificateLocal = it }
                        )
                        CertificateOptionCard(
                            title = stringResource(R.string.certificate_intl_title),
                            description = stringResource(R.string.certificate_intl_desc),
                            priceSdg = course.certificateIntlPriceSdg,
                            checked = certificateIntl,
                            testTag = "certificate_intl",
                            onCheckedChange = { certificateIntl = it }
                        )
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.HourglassTop,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.checkout_certificate_later_note),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.coupon_label),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = couponCode,
                            onValueChange = {
                                couponCode = it
                                couponPercent = 0L
                                couponMessage = null
                            },
                            placeholder = { Text(stringResource(R.string.coupon_hint)) },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("coupon_input")
                        )
                        OutlinedButton(
                            onClick = {
                                onValidateCoupon(couponCode) { percent ->
                                    if (percent != null && percent > 0L) {
                                        couponPercent = percent
                                        couponMessage = null
                                    } else {
                                        couponPercent = 0L
                                        couponMessage = couponInvalidMessage
                                    }
                                }
                            },
                            enabled = couponCode.isNotBlank(),
                            modifier = Modifier.testTag("coupon_apply")
                        ) {
                            Text(stringResource(R.string.coupon_apply))
                        }
                    }
                    if (couponPercent > 0L) {
                        Text(
                            text = stringResource(R.string.coupon_applied, couponPercent),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    couponMessage?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            item {
                OrderSummaryCard(
                    course = course,
                    coursePriceSdg = coursePriceSdg,
                    discountSdg = couponDiscountSdg,
                    certificateTotalSdg = certTotalSdg,
                    totalSdg = totalSdg
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentScreen(
    course: Course,
    selection: CheckoutSelection,
    studentName: String = "",
    studentEmail: String = "",
    onBack: () -> Unit,
    onSubmitOrder: (PaymentMethod, String?, () -> Unit) -> Unit,
    existingActiveOrder: CourseOrder? = null,
    onOpenMyOrders: () -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val openFailedMessage = stringResource(R.string.payment_whatsapp_open_failed)
    var submitting by remember { mutableStateOf(false) }

    val totalSdg = orderTotalSdg(
        course,
        selection.certificateLocal,
        selection.certificateIntl,
        selection.couponDiscountPercent
    )
    val certTotalSdg = certificateTotalSdg(
        course,
        selection.certificateLocal,
        selection.certificateIntl
    )

    val totalFormatted = formatPriceSdg(totalSdg)
    val couponAmountFormatted = formatPriceSdg(
        couponDiscountSdg(
            orderSubtotalSdg(course, selection.certificateLocal, selection.certificateIntl),
            selection.couponDiscountPercent
        )
    )
    val receiptNote = stringResource(R.string.payment_receipt_note)

    fun openWhatsApp() {
        val certLine = when {
            selection.certificateLocal && selection.certificateIntl ->
                "الشهادة: محلية + دولية / Certificate: local + international"
            selection.certificateLocal -> "الشهادة: محلية / Certificate: local"
            selection.certificateIntl -> "الشهادة: دولية / Certificate: international"
            else -> "بدون شهادة / No certificate"
        }
        val message = buildString {
            appendLine("السلام عليكم مصطفى، دفعت رسوم الدورة وأرفق إيصال التحويل.")
            appendLine("Hello Mustafa, I paid for the course and I am attaching the transfer receipt.")
            appendLine("الدورة / Course: ${course.title}")
            appendLine(certLine)
            if (selection.couponDiscountPercent > 0L) {
                appendLine(
                    "كوبون الخصم / Coupon: ${selection.couponCode ?: ""} " +
                        "(-${selection.couponDiscountPercent}% = -$couponAmountFormatted)"
                )
            }
            appendLine("المبلغ الإجمالي / Total: $totalFormatted")
            appendLine("التحويل إلى بنكك / Bankak account: 9236083")
            appendLine("اسم الحساب / Account name: مصطفى اسماعيل مصطفى عبدالجليل (Mustafa Ismail Mustafa Abdaljalel)")
            if (studentName.isNotBlank()) appendLine("الاسم / Name: $studentName")
            if (studentEmail.isNotBlank()) appendLine("البريد / Email: $studentEmail")
        }.trim()
        val uri = android.net.Uri.parse(
            "https://wa.me/249998338166?text=" + android.net.Uri.encode(message)
        )
        try {
            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            android.widget.Toast.makeText(context, openFailedMessage, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = { Text(stringResource(R.string.payment_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("payment_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Button(
                    onClick = {
                        if (!submitting) {
                            submitting = true
                            // Save the pending order first; open WhatsApp only
                            // once it exists so the receipt can be matched.
                            onSubmitOrder(
                                PaymentMethod.WHATSAPP_RECEIPT,
                                receiptNote,
                            ) {
                                submitting = false
                                openWhatsApp()
                            }
                        }
                    },
                    enabled = !submitting && existingActiveOrder == null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .height(52.dp)
                        .testTag("payment_whatsapp_button")
                ) {
                    Icon(Icons.Default.Chat, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.cta_send_receipt_whatsapp))
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (existingActiveOrder != null) {
                item { ExistingActiveOrderCard(existingActiveOrder, onOpenMyOrders) }
            }
            item { OrderCourseSummaryCard(course = course) }

            item {
                OrderSummaryCard(
                    course = course,
                    coursePriceSdg = course.discountedPriceSdg.coerceAtLeast(0L),
                    discountSdg = couponDiscountSdg(
                        orderSubtotalSdg(course, selection.certificateLocal, selection.certificateIntl),
                        selection.couponDiscountPercent
                    ),
                    certificateTotalSdg = certTotalSdg,
                    totalSdg = totalSdg
                )
            }

            item {
                BankakAccountCard()
            }

            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Chat,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = stringResource(R.string.payment_whatsapp_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            text = stringResource(R.string.payment_whatsapp_body),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = formatPriceSdg(totalSdg),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderCourseSummaryCard(course: Course) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AsyncImage(
                model = courseCoverModel(course),
                contentDescription = course.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = course.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2
                )
                Text(
                    text = stringResource(R.string.detail_stat_lectures, course.lectureCount) +
                        " • " + stringResource(R.string.detail_lifetime_access),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            CoursePriceText(course = course, horizontalAlignment = Alignment.End)
        }
    }
}

@Composable
private fun CertificateOptionCard(
    title: String,
    description: String,
    priceSdg: Long,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (checked) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Checkbox(checked = checked, onCheckedChange = onCheckedChange)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "+" + formatPriceSdg(priceSdg),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun OrderSummaryCard(
    course: Course,
    coursePriceSdg: Long,
    discountSdg: Long,
    certificateTotalSdg: Long,
    totalSdg: Long,
) {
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ReceiptLong,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.order_summary_title),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.order_summary_course),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // Original crossed out, discounted price under it.
                CoursePriceText(
                    course = course,
                    newPriceStyle = MaterialTheme.typography.bodyMedium,
                    horizontalAlignment = Alignment.End
                )
            }
            if (certificateTotalSdg > 0L) {
                SummaryRow(
                    label = stringResource(R.string.order_summary_certificate),
                    value = formatPriceSdg(certificateTotalSdg)
                )
            }
            if (discountSdg > 0L) {
                // Coupon is on the subtotal (course + certificates).
                SummaryRow(
                    label = stringResource(R.string.order_summary_subtotal),
                    value = formatPriceSdg(coursePriceSdg + certificateTotalSdg)
                )
                SummaryRow(
                    label = stringResource(R.string.order_summary_discount),
                    value = "-" + formatPriceSdg(discountSdg)
                )
            }
            SummaryRow(
                label = stringResource(R.string.order_summary_total),
                value = formatPriceSdg(totalSdg),
                emphasized = true
            )
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, emphasized: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (emphasized) MaterialTheme.typography.titleMedium
            else MaterialTheme.typography.bodyMedium,
            color = if (emphasized) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = if (emphasized) MaterialTheme.typography.titleLarge
            else MaterialTheme.typography.bodyMedium,
            color = if (emphasized) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Bankak (بنكك) account students transfer to before sending the receipt. */
@Composable
private fun BankakAccountCard() {
    val clipboard = LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val copiedMessage = stringResource(R.string.bankak_copied)
    val accountName = stringResource(R.string.bankak_account_name)
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().testTag("bankak_account_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.bankak_title),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = stringResource(R.string.bankak_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "9236083",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f).testTag("bankak_account_number")
                )
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString("9236083"))
                        android.widget.Toast.makeText(
                            context, copiedMessage, android.widget.Toast.LENGTH_SHORT
                        ).show()
                    },
                    modifier = Modifier.testTag("bankak_copy_button")
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_copy))
                }
            }
            Text(
                text = stringResource(R.string.bankak_account_name_label) + ": " + accountName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("bankak_account_name")
            )
        }
    }
}

/** Item 38: shown instead of letting a duplicate active order be created. */
@Composable
private fun ExistingActiveOrderCard(order: CourseOrder, onOpenMyOrders: () -> Unit) {
    val statusColors = com.example.ui.components.orderStatusColors(order.parsedStatus)
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = statusColors.cardContainer),
        border = BorderStroke(1.5.dp, statusColors.border),
        modifier = Modifier.fillMaxWidth().testTag("existing_active_order")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                stringResource(R.string.duplicate_active_order_title),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                stringResource(
                    R.string.duplicate_active_order_body,
                    stringResource(order.parsedStatus.labelRes)
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            OutlinedButton(
                onClick = onOpenMyOrders,
                modifier = Modifier.testTag("open_my_orders")
            ) {
                Text(stringResource(R.string.action_view_my_orders))
            }
        }
    }
}
