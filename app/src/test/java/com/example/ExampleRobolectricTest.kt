package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.example.i18n.AppLanguage
import com.example.i18n.LanguageManager
import com.example.i18n.findActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Repeateck", appName)
    }

    @Test
    fun `arabic resources load localized tagline and rtl direction`() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val arContext = LanguageManager.localizedContext(base, AppLanguage.ARABIC)
        assertEquals("تعلّمها. اكتبها. أتقنها.", arContext.getString(R.string.tagline))
        assertEquals("الدورات", arContext.getString(R.string.nav_courses))
        assertEquals(
            android.view.View.LAYOUT_DIRECTION_RTL,
            arContext.resources.configuration.layoutDirection
        )
    }

    @Test
    fun `system language resolves arabic by default unless phone is english`() {
        val arConfig = Configuration().apply { setLocale(Locale("ar")) }
        val frConfig = Configuration().apply { setLocale(Locale("fr")) }
        val enConfig = Configuration().apply { setLocale(Locale("en")) }

        assertEquals(
            "ar",
            LanguageManager.resolveEffectiveLocale(AppLanguage.SYSTEM, arConfig).language
        )
        assertEquals(
            "ar",
            LanguageManager.resolveEffectiveLocale(AppLanguage.SYSTEM, frConfig).language
        )
        assertEquals(
            "en",
            LanguageManager.resolveEffectiveLocale(AppLanguage.SYSTEM, enConfig).language
        )
    }

    @Test
    fun `enrollment mode and request status parse keys and localized labels`() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val enContext = LanguageManager.localizedContext(base, AppLanguage.ENGLISH)
        val arContext = LanguageManager.localizedContext(base, AppLanguage.ARABIC)

        assertEquals(com.example.model.EnrollmentMode.AUTO, com.example.model.EnrollmentMode.fromKey(null))
        assertEquals(com.example.model.EnrollmentMode.AUTO, com.example.model.EnrollmentMode.fromKey("auto"))
        assertEquals(com.example.model.EnrollmentMode.APPROVAL, com.example.model.EnrollmentMode.fromKey("approval"))

        assertEquals(com.example.model.EnrollmentRequestStatus.PENDING, com.example.model.EnrollmentRequestStatus.fromKey("pending"))
        assertEquals(com.example.model.EnrollmentRequestStatus.APPROVED, com.example.model.EnrollmentRequestStatus.fromKey("approved"))
        assertEquals(com.example.model.EnrollmentRequestStatus.REJECTED, com.example.model.EnrollmentRequestStatus.fromKey("rejected"))

        assertEquals("Approval Required", enContext.getString(com.example.model.EnrollmentMode.APPROVAL.labelRes))
        assertEquals("يتطلب موافقة", arContext.getString(com.example.model.EnrollmentMode.APPROVAL.labelRes))
        assertEquals("Request to Join", enContext.getString(R.string.cta_request_join))
        assertEquals("طلب الانضمام", arContext.getString(R.string.cta_request_join))
    }

    @Test
    fun `device security manager detects root, emulator, and debug vs release playback rules`() {
        val rooted = com.example.security.DeviceSecurityManager.evaluateEnvironment(
            tags = "release-keys",
            suPathsExist = true,
            suWhichFound = false,
            fingerprint = "google/panther/panther:15/AP2A",
            model = "Pixel 7",
            manufacturer = "Google",
            brand = "google",
            device = "panther",
            product = "panther",
            hardware = "panther",
            isDebugBuild = true
        )
        org.junit.Assert.assertTrue(rooted.isRooted)
        org.junit.Assert.assertTrue(rooted.shouldBlockPlayback)

        val debugEmulator = com.example.security.DeviceSecurityManager.evaluateEnvironment(
            tags = "dev-keys",
            suPathsExist = false,
            suWhichFound = false,
            fingerprint = "google/sdk_gphone64_x86_64/emu64xa:15",
            model = "sdk_gphone64_x86_64",
            manufacturer = "Google",
            brand = "google",
            device = "emu64xa",
            product = "sdk_gphone64_x86_64",
            hardware = "ranchu",
            isDebugBuild = true
        )
        org.junit.Assert.assertFalse(debugEmulator.isRooted)
        org.junit.Assert.assertTrue(debugEmulator.isEmulator)
        org.junit.Assert.assertFalse(debugEmulator.shouldBlockPlayback)

        val releaseEmulator = debugEmulator.copy(isDebugBuild = false)
        org.junit.Assert.assertTrue(releaseEmulator.shouldBlockPlayback)

        val cleanPhone = com.example.security.DeviceSecurityManager.evaluateEnvironment(
            tags = "release-keys",
            suPathsExist = false,
            suWhichFound = false,
            fingerprint = "google/oriole/oriole:14/UQ1A",
            model = "Pixel 6",
            manufacturer = "Google",
            brand = "google",
            device = "oriole",
            product = "oriole",
            hardware = "oriole",
            isDebugBuild = false
        )
        org.junit.Assert.assertFalse(cleanPhone.isRooted)
        org.junit.Assert.assertFalse(cleanPhone.isEmulator)
        org.junit.Assert.assertFalse(cleanPhone.shouldBlockPlayback)
    }

    @Test
    fun `device identity persists firestore-valid id and localized security strings load`() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val manager = com.example.security.DeviceSecurityManager(base)
        val firstId = manager.getOrCreateDeviceId()
        val secondId = manager.getOrCreateDeviceId()
        assertEquals(firstId, secondId)
        org.junit.Assert.assertTrue(Regex("^[a-zA-Z0-9_\\-]+$").matches(firstId))

        val deviceModel = com.example.model.UserDevice(
            userId = "u1",
            deviceId = firstId,
            deviceName = "Pixel 8",
            platform = "Android 15"
        )
        assertEquals(firstId, deviceModel.deviceId)

        val enContext = LanguageManager.localizedContext(base, AppLanguage.ENGLISH)
        val arContext = LanguageManager.localizedContext(base, AppLanguage.ARABIC)
        assertEquals("Offline cache encrypted (AES-256)", enContext.getString(R.string.security_aes_active))
        assertEquals("التخزين دون إنترنت مشفّر (AES-256)", arContext.getString(R.string.security_aes_active))
    }

    @Test
    fun `email auth validator and phase 5 localized strings work cleanly`() {
        org.junit.Assert.assertTrue(com.example.auth.EmailAuthValidator.isValidEmail("student@repeateck.com"))
        org.junit.Assert.assertFalse(com.example.auth.EmailAuthValidator.isValidEmail("not-an-email"))
        org.junit.Assert.assertFalse(com.example.auth.EmailAuthValidator.isValidEmail(""))
        org.junit.Assert.assertTrue(com.example.auth.EmailAuthValidator.isValidPassword("123456"))
        org.junit.Assert.assertFalse(com.example.auth.EmailAuthValidator.isValidPassword("12345"))

        val base = ApplicationProvider.getApplicationContext<Context>()
        val enContext = LanguageManager.localizedContext(base, AppLanguage.ENGLISH)
        val arContext = LanguageManager.localizedContext(base, AppLanguage.ARABIC)
        assertEquals("Sign In with Email", enContext.getString(R.string.action_sign_in_email))
        assertEquals("تسجيل الدخول بالبريد", arContext.getString(R.string.action_sign_in_email))
        assertEquals("Delete user", enContext.getString(R.string.action_delete_user))
        assertEquals("حذف المستخدم", arContext.getString(R.string.action_delete_user))
    }

    @Test
    fun `localizedContext preserves base context chain for findActivity()`() {
        val activityController = org.robolectric.Robolectric.buildActivity(MainActivity::class.java)
        val activity = activityController.get()
        val wrapped = LanguageManager.localizedContext(activity, AppLanguage.ARABIC)
        val unwrapped = wrapped.findActivity()
        assertEquals(activity, unwrapped)
    }

    @Test
    fun `legacy placeholder video URLs resolve to valid playable HTTPS streams and verification strings load`() {
        val resolvedLegacy = com.example.media.OfflineVideoManager.resolvePlayableVideoUrl(
            "https://cdn.repeateck.com/lessons/home-row-posture.mp4"
        )
        org.junit.Assert.assertTrue(resolvedLegacy.startsWith("https://storage.googleapis.com/"))

        val customUrl = "https://example.org/videos/typing.mp4"
        assertEquals(customUrl, com.example.media.OfflineVideoManager.resolvePlayableVideoUrl(customUrl))

        val base = ApplicationProvider.getApplicationContext<Context>()
        val enContext = LanguageManager.localizedContext(base, AppLanguage.ENGLISH)
        val arContext = LanguageManager.localizedContext(base, AppLanguage.ARABIC)
        assertEquals("Verify Your Email Address", enContext.getString(R.string.email_verify_title))
        assertEquals("تأكيد بريدك الإلكتروني", arContext.getString(R.string.email_verify_title))
    }
}
