package com.mathflow.app.ui.theme

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import android.view.ContextThemeWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.mathflow.app.engine.AppLanguage
import com.mathflow.app.MainActivity
import com.mathflow.app.engine.EngineLocale
import java.util.Locale

val LocalAppLanguage = compositionLocalOf { AppLanguage.EN }

object AppLocaleManager {
    fun resolveLocale(appLanguageSetting: String, baseConfig: Configuration): Locale {
        return when (appLanguageSetting.uppercase(Locale.ROOT)) {
            "RU" -> Locale.forLanguageTag("ru")
            "EN" -> Locale.ENGLISH
            else -> {
                val sysLocale = if (!baseConfig.locales.isEmpty) {
                    baseConfig.locales[0]
                } else {
                    Locale.getDefault()
                }
                if (sysLocale.language.equals("ru", ignoreCase = true)) {
                    Locale.forLanguageTag("ru")
                } else {
                    Locale.ENGLISH
                }
            }
        }
    }

    private fun findHostActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return current as? Activity
    }

    fun syncSystemApplicationLocales(context: Context, appLanguageSetting: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Only sync platform LocaleManager when running inside MainActivity (which handles
            // configChanges="locale|layoutDirection" without destroying the activity).
            val activity = findHostActivity(context) as? MainActivity ?: return
            runCatching {
                val lm = activity.getSystemService(LocaleManager::class.java) ?: return@runCatching
                val targetList = when (appLanguageSetting.uppercase(Locale.ROOT)) {
                    "RU" -> LocaleList.forLanguageTags("ru")
                    "EN" -> LocaleList.forLanguageTags("en")
                    else -> LocaleList.getEmptyLocaleList()
                }
                if (lm.applicationLocales != targetList) {
                    lm.applicationLocales = targetList
                }
            }
        }
    }
}

/**
 * Provides an immediately-updated localized [LocalContext], [LocalConfiguration], and [LocalAppLanguage]
 * on Android 26+ without needing Activity recreation, while keeping [EngineLocale.current] synchronized.
 */
@Composable
fun LocalizedAppContainer(
    appLanguageSetting: String,
    content: @Composable () -> Unit
) {
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val targetLocale = remember(appLanguageSetting, baseConfig) {
        AppLocaleManager.resolveLocale(appLanguageSetting, baseConfig)
    }
    val resolvedLang = remember(targetLocale) {
        if (targetLocale.language.equals("ru", ignoreCase = true)) AppLanguage.RU else AppLanguage.EN
    }
    // Keep pure-Kotlin engine locale synchronized before composing children
    EngineLocale.current = resolvedLang

    val localizedConfig = remember(baseConfig, targetLocale) {
        Configuration(baseConfig).apply {
            setLocale(targetLocale)
        }
    }
    val localizedContext = remember(baseContext, localizedConfig) {
        // Keep the Activity in the wrapper chain for sharing and platform locale changes.
        ContextThemeWrapper(baseContext, 0).apply {
            applyOverrideConfiguration(localizedConfig)
        }
    }

    SideEffect {
        EngineLocale.current = resolvedLang
    }

    CompositionLocalProvider(
        LocalAppLanguage provides resolvedLang,
        LocalConfiguration provides localizedConfig,
        LocalContext provides localizedContext,
        LocalResources provides localizedContext.resources,
        content = content
    )
}
