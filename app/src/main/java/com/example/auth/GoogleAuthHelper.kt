package com.example.auth

import android.content.Context
import android.util.Log
import com.example.i18n.findActivity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope,
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val cred = credentialManager.getCredential(context, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

@Composable
fun GoogleSignInButton(
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var isLoading by remember { mutableStateOf(false) }

    Button(
        onClick = {
            isLoading = true
            onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                    isLoading = false
                    onAuthSuccess()
                },
                onAuthError = { msg ->
                    isLoading = false
                    onAuthError(msg)
                },
                scope = scope,
                onAuthCancelled = { isLoading = false }
            )
        },
        enabled = !isLoading,
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("google_sign_in_button"),
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.5.dp
            )
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Login,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = androidx.compose.ui.res.stringResource(R.string.sign_in_with_google),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
) {
    val loc = com.example.i18n.LanguageManager.localizedContext(context)
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError(loc.getString(R.string.auth_error_missing_client_id))
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val activity = context.findActivity()
            if (activity == null) {
                onAuthError(loc.getString(R.string.auth_error_non_activity))
                return@launch
            }
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError(loc.getString(R.string.auth_error_unexpected_cred))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: loc.getString(R.string.auth_error_failed))
        }
    }
}

fun signOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {},
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

object EmailAuthValidator {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun isValidEmail(email: String): Boolean = EMAIL_REGEX.matches(email.trim())

    fun isValidPassword(password: String): Boolean = password.length >= 6
}

fun signInWithEmail(
    context: Context,
    email: String,
    password: String,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
) {
    val loc = com.example.i18n.LanguageManager.localizedContext(context)
    val cleanEmail = email.trim()
    if (!EmailAuthValidator.isValidEmail(cleanEmail)) {
        onAuthError(loc.getString(R.string.auth_error_invalid_email))
        return
    }
    if (!EmailAuthValidator.isValidPassword(password)) {
        onAuthError(loc.getString(R.string.auth_error_short_password))
        return
    }
    scope.launch {
        try {
            Firebase.auth.signInWithEmailAndPassword(cleanEmail, password).await()
            onAuthSuccess()
        } catch (e: Exception) {
            Log.w("Auth", "Email sign-in failed", e)
            onAuthError(mapFirebaseAuthError(context, e))
        }
    }
}

fun signUpWithEmail(
    context: Context,
    fullName: String,
    email: String,
    password: String,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
) {
    val loc = com.example.i18n.LanguageManager.localizedContext(context)
    val cleanName = fullName.trim().take(100)
    val cleanEmail = email.trim()
    if (cleanName.length < 2) {
        onAuthError(loc.getString(R.string.auth_error_name_required))
        return
    }
    if (!EmailAuthValidator.isValidEmail(cleanEmail)) {
        onAuthError(loc.getString(R.string.auth_error_invalid_email))
        return
    }
    if (!EmailAuthValidator.isValidPassword(password)) {
        onAuthError(loc.getString(R.string.auth_error_short_password))
        return
    }
    scope.launch {
        try {
            val result = Firebase.auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val firebaseUser = result.user
            if (firebaseUser != null) {
                runCatching {
                    val profileUpdates = userProfileChangeRequest {
                        displayName = cleanName
                    }
                    firebaseUser.updateProfile(profileUpdates).await()
                    firebaseUser.reload().await()
                }
                runCatching {
                    if (!firebaseUser.isEmailVerified) {
                        firebaseUser.sendEmailVerification().await()
                    }
                }
                runCatching {
                    val dbId = context.applicationContext.getString(R.string.firestore_database_id)
                    FirebaseFirestore.getInstance(dbId)
                        .collection("users")
                        .document(firebaseUser.uid)
                        .update(
                            mapOf(
                                "displayName" to cleanName,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        )
                        .await()
                }
            }
            onAuthSuccess()
        } catch (e: Exception) {
            Log.w("Auth", "Email sign-up failed", e)
            onAuthError(mapFirebaseAuthError(context, e))
        }
    }
}

fun sendPasswordReset(
    context: Context,
    email: String,
    onSuccess: (String) -> Unit,
    onError: (String) -> Unit,
    scope: CoroutineScope,
) {
    val loc = com.example.i18n.LanguageManager.localizedContext(context)
    val cleanEmail = email.trim()
    if (!EmailAuthValidator.isValidEmail(cleanEmail)) {
        onError(loc.getString(R.string.auth_error_invalid_email))
        return
    }
    scope.launch {
        try {
            Firebase.auth.sendPasswordResetEmail(cleanEmail).await()
            onSuccess(loc.getString(R.string.msg_password_reset_sent, cleanEmail))
        } catch (e: Exception) {
            Log.w("Auth", "Password reset failed", e)
            onError(mapFirebaseAuthError(context, e))
        }
    }
}

fun mapFirebaseAuthError(context: Context, error: Exception): String {
    val loc = com.example.i18n.LanguageManager.localizedContext(context)
    val authError = error as? FirebaseAuthException
    return when (authError?.errorCode) {
        "ERROR_OPERATION_NOT_ALLOWED" -> loc.getString(R.string.auth_error_email_disabled)
        "ERROR_INVALID_CREDENTIAL",
        "ERROR_WRONG_PASSWORD",
        "ERROR_USER_NOT_FOUND" -> loc.getString(R.string.auth_error_wrong_credentials)
        "ERROR_INVALID_EMAIL" -> loc.getString(R.string.auth_error_invalid_email)
        "ERROR_EMAIL_ALREADY_IN_USE" -> loc.getString(R.string.auth_error_email_in_use)
        "ERROR_WEAK_PASSWORD" -> loc.getString(R.string.auth_error_short_password)
        "ERROR_TOO_MANY_REQUESTS" -> loc.getString(R.string.auth_error_too_many_requests)
        "ERROR_USER_DISABLED" -> loc.getString(R.string.auth_error_user_disabled)
        else -> error.localizedMessage ?: loc.getString(R.string.auth_error_failed)
    }
}

fun resendVerificationEmail(
    context: Context,
    onSuccess: (String) -> Unit,
    onError: (String) -> Unit,
    scope: CoroutineScope,
) {
    val loc = com.example.i18n.LanguageManager.localizedContext(context)
    val user = Firebase.auth.currentUser
    if (user == null) {
        onError(loc.getString(R.string.auth_error_failed))
        return
    }
    scope.launch {
        try {
            user.sendEmailVerification().await()
            onSuccess(loc.getString(R.string.msg_verification_sent, user.email.orEmpty()))
        } catch (e: Exception) {
            Log.w("Auth", "Send verification email failed", e)
            onError(mapFirebaseAuthError(context, e))
        }
    }
}

fun refreshEmailVerification(
    context: Context,
    onResult: (Boolean) -> Unit,
    onError: (String) -> Unit,
    scope: CoroutineScope,
) {
    val loc = com.example.i18n.LanguageManager.localizedContext(context)
    val user = Firebase.auth.currentUser
    if (user == null) {
        onError(loc.getString(R.string.auth_error_failed))
        return
    }
    scope.launch {
        try {
            user.reload().await()
            user.getIdToken(true).await()
            onResult(Firebase.auth.currentUser?.isEmailVerified == true)
        } catch (e: Exception) {
            Log.w("Auth", "Reload verification failed", e)
            onError(mapFirebaseAuthError(context, e))
        }
    }
}


