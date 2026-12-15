package com.mathflow.app.engine

import java.util.Locale

/** Supported application languages for MathFlow (pure Kotlin, zero Android dependencies). */
enum class AppLanguage(val tag: String) {
    EN("en"),
    RU("ru")
}

/**
 * Pure-Kotlin active language holder for the math engine.
 * Defaults to [AppLanguage.RU] so standalone JVM tests remain backwards-compatible;
 * synchronized automatically with the user's selected locale in the Android UI layer.
 */
object EngineLocale {
    @Volatile
    var current: AppLanguage = AppLanguage.RU

    val isEnglish: Boolean
        get() = current == AppLanguage.EN

    fun resolveFromSetting(
        appLanguageSetting: String,
        systemLocale: Locale = Locale.getDefault()
    ): AppLanguage = when (appLanguageSetting.uppercase(Locale.ROOT)) {
        "RU" -> AppLanguage.RU
        "EN" -> AppLanguage.EN
        else -> if (systemLocale.language.equals("ru", ignoreCase = true)) AppLanguage.RU else AppLanguage.EN
    }

    inline fun <T> withLanguage(language: AppLanguage, block: () -> T): T {
        val previous = current
        current = language
        return try {
            block()
        } finally {
            current = previous
        }
    }
}

/**
 * Bilingual string lookup for all math-engine outputs (errors, validation hints, solution steps,
 * CODATA constant descriptions, unit converter labels, presets, and geometry/finance summaries).
 */
object EngineStrings {
    fun t(ru: String, en: String): String =
        if (EngineLocale.current == AppLanguage.EN) en else ru
}
