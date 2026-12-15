package com.mathflow.app.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.mathFlowDataStore by preferencesDataStore(name = "mathflow_settings")

@Immutable
data class AppSettings(
    val themeMode: String = "SYSTEM",
    val appLanguage: String = "SYSTEM",
    val accentPalette: String = "BLUE",
    val dynamicColor: Boolean = false,
    val angleMode: String = "DEG",
    val numberFormatMode: String = "NORM",
    val precision: Int = 8,
    val decimalSeparator: String = ",",
    val hapticsEnabled: Boolean = true,
    val soundEnabled: Boolean = false,
    val groupingEnabled: Boolean = true,
    val repeatEqualsEnabled: Boolean = true,
    val implicitMultHigherPrecedence: Boolean = false,
    val memoryValue: String = "",
    val lastConverterCategory: String = "LENGTH",
    val keypadHeightMode: String = "STANDARD",
    val hasCompletedOnboarding: Boolean = false
) {
    val decimalSeparatorChar: Char get() = decimalSeparator.firstOrNull() ?: ','
}

class SettingsRepository(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme_mode")
    private val languageKey = stringPreferencesKey("app_language")
    private val accentKey = stringPreferencesKey("accent_palette")
    private val dynamicColorKey = booleanPreferencesKey("dynamic_color")
    private val angleKey = stringPreferencesKey("angle_mode")
    private val numberFormatKey = stringPreferencesKey("number_format_mode")
    private val precisionKey = intPreferencesKey("precision")
    private val decimalSepKey = stringPreferencesKey("decimal_separator")
    private val hapticsKey = booleanPreferencesKey("haptics_enabled")
    private val soundKey = booleanPreferencesKey("sound_enabled")
    private val groupingKey = booleanPreferencesKey("grouping_enabled")
    private val repeatEqualsKey = booleanPreferencesKey("repeat_equals_enabled")
    private val implicitMultPrecKey = booleanPreferencesKey("implicit_mult_higher_precedence")
    private val memoryValueKey = stringPreferencesKey("memory_register_m")
    private val converterCategoryKey = stringPreferencesKey("last_converter_category")
    private val keypadHeightKey = stringPreferencesKey("keypad_height_mode")
    private val onboardingCompletedKey = booleanPreferencesKey("has_completed_onboarding")
    private val liveSheetKey = stringPreferencesKey("live_sheet_lines_v1")

    val settings: Flow<AppSettings> = context.mathFlowDataStore.data.map { prefs ->
        val rawTheme = prefs[themeKey]
        val normalizedTheme = if (rawTheme.equals("VIOLET", ignoreCase = true)) "DARK" else normalizeThemeMode(rawTheme)
        val defaultAccent = if (rawTheme.equals("VIOLET", ignoreCase = true)) "VIOLET" else normalizeAccent(prefs[accentKey])
        AppSettings(
            themeMode = normalizedTheme,
            appLanguage = normalizeAppLanguage(prefs[languageKey]),
            accentPalette = defaultAccent,
            dynamicColor = prefs[dynamicColorKey] ?: false,
            angleMode = normalizeAngleMode(prefs[angleKey]),
            numberFormatMode = normalizeNumberFormatMode(prefs[numberFormatKey]),
            precision = normalizePrecision(prefs[precisionKey]),
            decimalSeparator = normalizeDecimalSeparator(prefs[decimalSepKey]),
            hapticsEnabled = prefs[hapticsKey] ?: true,
            soundEnabled = prefs[soundKey] ?: false,
            groupingEnabled = prefs[groupingKey] ?: true,
            repeatEqualsEnabled = prefs[repeatEqualsKey] ?: true,
            implicitMultHigherPrecedence = prefs[implicitMultPrecKey] ?: false,
            memoryValue = prefs[memoryValueKey] ?: "",
            lastConverterCategory = prefs[converterCategoryKey]?.takeIf { it.isNotBlank() } ?: "LENGTH",
            keypadHeightMode = normalizeKeypadHeight(prefs[keypadHeightKey]),
            hasCompletedOnboarding = prefs[onboardingCompletedKey] ?: false
        )
    }

    val themeMode: Flow<String> = settings.map { it.themeMode }
    val angleMode: Flow<String> = settings.map { it.angleMode }
    val liveSheetLines: Flow<List<String>?> = context.mathFlowDataStore.data.map { prefs ->
        prefs[liveSheetKey]?.split(LIVE_SHEET_SEPARATOR)?.takeIf { it.isNotEmpty() }
    }

    suspend fun setThemeMode(value: String) {
        val normalized = normalizeThemeMode(value)
        context.mathFlowDataStore.edit { it[themeKey] = normalized }
    }

    suspend fun setAppLanguage(value: String) {
        val normalized = normalizeAppLanguage(value)
        context.mathFlowDataStore.edit { it[languageKey] = normalized }
    }

    suspend fun setAccentPalette(value: String) {
        val normalized = normalizeAccent(value)
        context.mathFlowDataStore.edit { it[accentKey] = normalized }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.mathFlowDataStore.edit { it[dynamicColorKey] = enabled }
    }

    suspend fun setAngleMode(value: String) {
        val normalized = normalizeAngleMode(value)
        context.mathFlowDataStore.edit { it[angleKey] = normalized }
    }

    suspend fun setNumberFormatMode(value: String) {
        val normalized = normalizeNumberFormatMode(value)
        context.mathFlowDataStore.edit { it[numberFormatKey] = normalized }
    }

    suspend fun setImplicitMultHigherPrecedence(enabled: Boolean) {
        context.mathFlowDataStore.edit { it[implicitMultPrecKey] = enabled }
    }

    suspend fun setMemoryValue(value: String) {
        context.mathFlowDataStore.edit { it[memoryValueKey] = value.trim() }
    }

    suspend fun setPrecision(value: Int) {
        val normalized = normalizePrecision(value)
        context.mathFlowDataStore.edit { it[precisionKey] = normalized }
    }

    suspend fun setDecimalSeparator(value: String) {
        val normalized = normalizeDecimalSeparator(value)
        context.mathFlowDataStore.edit { it[decimalSepKey] = normalized }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.mathFlowDataStore.edit { it[hapticsKey] = enabled }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.mathFlowDataStore.edit { it[soundKey] = enabled }
    }

    suspend fun setGroupingEnabled(enabled: Boolean) {
        context.mathFlowDataStore.edit { it[groupingKey] = enabled }
    }

    suspend fun setRepeatEqualsEnabled(enabled: Boolean) {
        context.mathFlowDataStore.edit { it[repeatEqualsKey] = enabled }
    }

    suspend fun setLastConverterCategory(categoryName: String) {
        context.mathFlowDataStore.edit { it[converterCategoryKey] = categoryName }
    }

    suspend fun setKeypadHeightMode(value: String) {
        val normalized = normalizeKeypadHeight(value)
        context.mathFlowDataStore.edit { it[keypadHeightKey] = normalized }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.mathFlowDataStore.edit { it[onboardingCompletedKey] = completed }
    }

    suspend fun setLiveSheetLines(lines: List<String>) {
        val sanitized = lines.take(40)
        context.mathFlowDataStore.edit {
            it[liveSheetKey] = sanitized.joinToString(LIVE_SHEET_SEPARATOR)
        }
    }

    companion object {
        private const val LIVE_SHEET_SEPARATOR = "\u001E"
        private val ALLOWED_THEMES = setOf("SYSTEM", "LIGHT", "DARK", "AMOLED")
        private val ALLOWED_LANGUAGES = setOf("SYSTEM", "RU", "EN")
        private val ALLOWED_ACCENTS = setOf("BLUE", "VIOLET", "EMERALD", "ROSE", "GRAPHITE")
        private val ALLOWED_ANGLES = setOf("DEG", "RAD", "GRAD")
        private val ALLOWED_NUMBER_FORMATS = setOf("NORM", "FIX", "SCI", "ENG")
        private val ALLOWED_PRECISIONS = setOf(2, 4, 6, 8, 10, 12, 15)
        private val ALLOWED_SEPARATORS = setOf(",", ".")
        private val ALLOWED_KEYPAD_HEIGHTS = setOf("COMPACT", "STANDARD", "LARGE")

        fun normalizeThemeMode(raw: String?): String =
            raw?.uppercase()?.takeIf { it in ALLOWED_THEMES } ?: "SYSTEM"

        fun normalizeAppLanguage(raw: String?): String =
            raw?.uppercase()?.takeIf { it in ALLOWED_LANGUAGES } ?: "SYSTEM"

        fun normalizeAccent(raw: String?): String =
            raw?.uppercase()?.takeIf { it in ALLOWED_ACCENTS } ?: "BLUE"

        fun normalizeAngleMode(raw: String?): String =
            raw?.uppercase()?.takeIf { it in ALLOWED_ANGLES } ?: "DEG"

        fun normalizeNumberFormatMode(raw: String?): String =
            raw?.uppercase()?.takeIf { it in ALLOWED_NUMBER_FORMATS } ?: "NORM"

        fun normalizePrecision(raw: Int?): Int =
            raw?.takeIf { it in ALLOWED_PRECISIONS } ?: 8

        fun normalizeDecimalSeparator(raw: String?): String =
            raw?.takeIf { it in ALLOWED_SEPARATORS } ?: ","

        fun normalizeKeypadHeight(raw: String?): String =
            raw?.uppercase()?.takeIf { it in ALLOWED_KEYPAD_HEIGHTS } ?: "STANDARD"
    }
}
