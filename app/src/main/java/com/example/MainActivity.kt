package com.example

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.i18n.LanguageManager
import com.example.ui.RepeateckAppRoot
import com.example.ui.theme.RepeateckTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        LanguageManager.init(newBase)
        super.attachBaseContext(LanguageManager.localizedContext(newBase))
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        LanguageManager.notifySystemConfigurationChanged()
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val baseContext = LocalContext.current
            val selectedLanguage by LanguageManager.selectedLanguage.collectAsStateWithLifecycle()
            val systemLocaleVersion by LanguageManager.systemLocaleVersion.collectAsStateWithLifecycle()

            val effectiveLocale = remember(selectedLanguage, systemLocaleVersion) {
                LanguageManager.resolveEffectiveLocale(selectedLanguage)
            }
            val localizedContext = remember(baseContext, selectedLanguage, systemLocaleVersion) {
                LanguageManager.localizedContext(baseContext, selectedLanguage)
            }
            val isArabic = effectiveLocale.language == "ar"
            val layoutDirection = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
            val windowSizeClass = calculateWindowSizeClass(this)

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration,
                LocalLayoutDirection provides layoutDirection,
                LocalActivityResultRegistryOwner provides this@MainActivity,
                LocalOnBackPressedDispatcherOwner provides this@MainActivity,
                LocalLifecycleOwner provides this@MainActivity,
            ) {
                RepeateckTheme(isArabic = isArabic) {
                    RepeateckAppRoot(windowSizeClass = windowSizeClass)
                }
            }
        }
    }
}
