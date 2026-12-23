package com.example.security

import android.content.Context
import android.os.Build
import com.example.BuildConfig
import java.io.File
import java.util.UUID

data class DeviceIdentity(
    val deviceId: String,
    val deviceName: String,
    val platform: String,
)

data class DeviceSecurityReport(
    val isRooted: Boolean,
    val isEmulator: Boolean,
    val rootIndicators: List<String> = emptyList(),
    val emulatorIndicators: List<String> = emptyList(),
    val isDebugBuild: Boolean = BuildConfig.DEBUG,
) {
    val shouldBlockPlayback: Boolean
        get() = isRooted || (!isDebugBuild && isEmulator)
}

/**
 * Provides an app-scoped pseudonymous device identifier (Play-policy safe — no IMEI/MAC/SSAID)
 * and evaluates runtime integrity signals (root binaries/test-keys and emulator environments).
 */
class DeviceSecurityManager(private val context: Context) {

    private val prefs by lazy {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getDeviceIdentity(): DeviceIdentity {
        val deviceId = getOrCreateDeviceId()
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        val model = Build.MODEL.orEmpty().trim()
        val rawName = if (manufacturer.isNotBlank() && !model.startsWith(manufacturer, ignoreCase = true)) {
            "$manufacturer $model"
        } else {
            model.ifBlank { manufacturer }
        }
        val deviceName = rawName.ifBlank { "Android Device" }.take(100)
        val platform = "Android ${Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT}".take(60)
        return DeviceIdentity(
            deviceId = deviceId,
            deviceName = deviceName,
            platform = platform,
        )
    }

    fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank() && ID_REGEX.matches(existing)) {
            return existing
        }
        val generated = "dev_" + UUID.randomUUID().toString().replace("-", "").take(24)
        prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
        return generated
    }

    fun inspectEnvironment(): DeviceSecurityReport {
        val suPathsExist = ROOT_BINARY_PATHS.any { path ->
            runCatching { File(path).exists() }.getOrDefault(false)
        }
        val suWhichFound = checkWhichSu()
        return evaluateEnvironment(
            tags = Build.TAGS.orEmpty(),
            suPathsExist = suPathsExist,
            suWhichFound = suWhichFound,
            fingerprint = Build.FINGERPRINT.orEmpty(),
            model = Build.MODEL.orEmpty(),
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            device = Build.DEVICE.orEmpty(),
            product = Build.PRODUCT.orEmpty(),
            hardware = Build.HARDWARE.orEmpty(),
            isDebugBuild = BuildConfig.DEBUG,
        )
    }

    private fun checkWhichSu(): Boolean {
        // Item 31: this used to exec `which su` and readText() with no
        // timeout, on the main thread (ViewModel construction during
        // composition). If that process ever stalled, the whole UI
        // froze. The su-path file checks above cover root detection
        // without spawning a process, so do not exec anything here.
        return false
    }

    companion object {
        private const val PREFS_NAME = "repeateck_device_identity"
        private const val KEY_DEVICE_ID = "app_device_id"
        private val ID_REGEX = Regex("^[a-zA-Z0-9_\\-]+$")

        private val ROOT_BINARY_PATHS = listOf(
            "/system/app/Superuser.apk",
            "/sbin/su",
            "/system/bin/su",
            "/system/xbin/su",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/system/sd/xbin/su",
            "/system/bin/failsafe/su",
            "/data/local/su",
            "/su/bin/su",
            "/sbin/magisk",
            "/system/bin/magisk",
        )

        internal fun evaluateEnvironment(
            tags: String,
            suPathsExist: Boolean,
            suWhichFound: Boolean,
            fingerprint: String,
            model: String,
            manufacturer: String,
            brand: String,
            device: String,
            product: String,
            hardware: String,
            isDebugBuild: Boolean,
        ): DeviceSecurityReport {
            val rootIndicators = buildList {
                if (tags.contains("test-keys", ignoreCase = true)) add("test-keys")
                if (suPathsExist) add("su_binary")
                if (suWhichFound) add("which_su")
            }
            val emulatorIndicators = buildList {
                val fpLower = fingerprint.lowercase()
                val modelLower = model.lowercase()
                val mfgLower = manufacturer.lowercase()
                val productLower = product.lowercase()
                val hwLower = hardware.lowercase()

                if (fpLower.startsWith("generic") ||
                    fpLower.startsWith("unknown") ||
                    fpLower.contains("emulator") ||
                    fpLower.contains("sdk_gphone")
                ) {
                    add("fingerprint")
                }
                if (modelLower.contains("google_sdk") ||
                    modelLower.contains("emulator") ||
                    modelLower.contains("android sdk built for") ||
                    modelLower.contains("sdk_gphone")
                ) {
                    add("model")
                }
                if (mfgLower.contains("genymotion") || mfgLower == "unknown") {
                    add("manufacturer")
                }
                if (brand.startsWith("generic", ignoreCase = true) &&
                    device.startsWith("generic", ignoreCase = true)
                ) {
                    add("generic_brand")
                }
                if (productLower in listOf("sdk", "sdk_x86", "vbox86p", "emulator", "simulator") ||
                    productLower.contains("sdk_gphone")
                ) {
                    add("product")
                }
                if (hwLower.contains("goldfish") ||
                    hwLower.contains("ranchu") ||
                    hwLower.contains("vbox86")
                ) {
                    add("hardware")
                }
            }

            return DeviceSecurityReport(
                isRooted = rootIndicators.isNotEmpty(),
                isEmulator = emulatorIndicators.isNotEmpty(),
                rootIndicators = rootIndicators,
                emulatorIndicators = emulatorIndicators,
                isDebugBuild = isDebugBuild,
            )
        }
    }
}
