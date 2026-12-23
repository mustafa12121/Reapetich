package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.i18n.LanguageManager
import com.example.model.UserAccount
import com.example.model.UserDevice
import com.example.model.WorkspaceMode
import com.example.security.DeviceSecurityReport
import com.example.ui.components.LanguageSelector
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

/**
 * Full-page profile (22 Dec 2026, replaces the old account popup).
 * Users control their own profile information — display name, phone,
 * bio, photo, notifications, language, devices — except the email,
 * which is shown read-only and cannot be changed. Role is also
 * read-only here (admin-controlled). Save feedback is inline.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    userAccount: UserAccount,
    workspaceMode: WorkspaceMode,
    isEmailVerified: Boolean,
    devices: List<UserDevice>,
    currentDeviceId: String,
    securityReport: DeviceSecurityReport,
    onBack: () -> Unit,
    onSaveProfile: (
        displayName: String,
        phone: String,
        bio: String,
        photoUrl: String,
        onResult: (Boolean) -> Unit,
    ) -> Unit,
    notificationsEnabled: Boolean = true,
    onToggleNotifications: (Boolean) -> Unit,
    onSendVerificationEmail: () -> Unit,
    onRefreshEmailVerification: () -> Unit,
    onRemoveDevice: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val selectedLanguage by LanguageManager.selectedLanguage.collectAsStateWithLifecycle()
    val roleLabel = stringResource(userAccount.parsedRole.labelRes)
    val workspaceLabel = stringResource(workspaceMode.labelRes)

    // Editable fields, seeded once per account so Firestore snapshot
    // updates after saving do not wipe what the user is typing.
    var displayName by remember(userAccount.uid) { mutableStateOf(userAccount.displayName) }
    var phone by remember(userAccount.uid) { mutableStateOf(userAccount.phone) }
    var bio by remember(userAccount.uid) { mutableStateOf(userAccount.bio) }
    var photoUrl by remember(userAccount.uid) { mutableStateOf(userAccount.photoUrl.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var nameError by remember { mutableStateOf(false) }
    var phoneError by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf(false) }

    val savedMsg = stringResource(R.string.msg_profile_saved)
    val failedMsg = stringResource(R.string.msg_profile_save_failed)

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            photoUrl = uri.toString()
            photoError = false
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
                title = { Text(stringResource(R.string.profile_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("profile_back")) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header: photo, name, email (read-only), role/view.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (photoUrl.isNotBlank()) {
                    AsyncImage(
                        model = photoUrl.trim(),
                        contentDescription = stringResource(R.string.cd_profile_photo_preview),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(64.dp).clip(CircleShape)
                    )
                } else {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Icon(
                            Icons.Default.Person,
                            contentDescription = stringResource(R.string.cd_account_profile),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(16.dp).size(32.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName.ifBlank { stringResource(R.string.account_default_name) },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = userAccount.email,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            FilterChip(
                selected = true,
                onClick = {},
                label = { Text(stringResource(R.string.account_role_view_chip, roleLabel, workspaceLabel)) }
            )
            Text(
                text = stringResource(R.string.profile_role_locked_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Editable profile information.
            Text(
                text = stringResource(R.string.profile_edit_title),
                style = MaterialTheme.typography.titleMedium
            )
            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it; nameError = false },
                label = { Text(stringResource(R.string.field_display_name)) },
                singleLine = true,
                isError = nameError,
                supportingText = if (nameError) {
                    { Text(stringResource(R.string.error_name_required)) }
                } else null,
                modifier = Modifier.fillMaxWidth().testTag("profile_name_input")
            )
            // Email is fixed: shown read-only, never sent on save.
            OutlinedTextField(
                value = userAccount.email,
                onValueChange = {},
                label = { Text(stringResource(R.string.field_email_readonly)) },
                singleLine = true,
                readOnly = true,
                enabled = false,
                supportingText = { Text(stringResource(R.string.profile_email_locked_note)) },
                modifier = Modifier.fillMaxWidth().testTag("profile_email_readonly")
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it; phoneError = false },
                label = { Text(stringResource(R.string.field_phone)) },
                singleLine = true,
                isError = phoneError,
                supportingText = if (phoneError) {
                    { Text(stringResource(R.string.error_phone_invalid)) }
                } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth().testTag("profile_phone_input")
            )
            OutlinedTextField(
                value = bio,
                onValueChange = { if (it.length <= 300) bio = it },
                label = { Text(stringResource(R.string.field_bio)) },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth().testTag("profile_bio_input")
            )
            OutlinedTextField(
                value = photoUrl,
                onValueChange = { photoUrl = it; photoError = false },
                label = { Text(stringResource(R.string.field_photo_url)) },
                singleLine = true,
                isError = photoError,
                supportingText = if (photoError) {
                    { Text(stringResource(R.string.error_photo_url_invalid)) }
                } else null,
                modifier = Modifier.fillMaxWidth().testTag("profile_photo_url_input")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { photoPicker.launch(arrayOf("image/*")) },
                    modifier = Modifier.weight(1f).testTag("profile_pick_photo")
                ) {
                    Text(stringResource(R.string.action_pick_photo))
                }
                if (photoUrl.isNotBlank()) {
                    OutlinedButton(
                        onClick = { photoUrl = "" },
                        modifier = Modifier.weight(1f).testTag("profile_remove_photo")
                    ) {
                        Text(stringResource(R.string.action_remove_photo))
                    }
                }
            }
            Text(
                text = stringResource(R.string.profile_photo_local_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            feedback?.let { (message, success) ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (success) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (success) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Button(
                onClick = {
                    val cleanName = displayName.trim()
                    val cleanPhone = phone.trim()
                    val cleanPhoto = photoUrl.trim()
                    nameError = cleanName.isBlank()
                    phoneError = cleanPhone.isNotEmpty() &&
                        !cleanPhone.all { it.isDigit() || it in "+ -()" }
                    photoError = cleanPhoto.isNotEmpty() &&
                        !cleanPhoto.startsWith("https://") &&
                        !cleanPhoto.startsWith("http://") &&
                        !cleanPhoto.startsWith("content://")
                    if (!nameError && !phoneError && !photoError && !busy) {
                        busy = true
                        feedback = null
                        onSaveProfile(cleanName, cleanPhone, bio.trim(), cleanPhoto) { success ->
                            busy = false
                            feedback = (if (success) savedMsg else failedMsg) to success
                        }
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag("profile_save")
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.action_save_profile))
            }

            // Notifications preference.
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.profile_notifications_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = stringResource(R.string.profile_notifications_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = notificationsEnabled,
                        onCheckedChange = onToggleNotifications,
                        modifier = Modifier.testTag("profile_notifications_switch")
                    )
                }
            }

            // Email verification (unchanged from the old popup).
            val accountEmail = userAccount.email.ifBlank { null } ?: Firebase.auth.currentUser?.email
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

            // Device security (unchanged).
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
                            tint = if (securityReport.isRooted) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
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
                        color = if (securityReport.isRooted) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Text(
                        text = stringResource(R.string.security_aes_active),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Registered devices (unchanged).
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

            Button(
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth().testTag("sign_out_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_sign_out))
            }
        }
    }
}
