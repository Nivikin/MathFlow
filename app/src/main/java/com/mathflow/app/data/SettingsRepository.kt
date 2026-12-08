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
    val accentPalette: String = "BLUE",
    val dynamicColor: Boolean = false,
    val angleMode: String = "DEG",
    val precision: Int = 8,
    val decimalSeparator: String = ",",
    val hapticsEnabled: Boolean = true,
    val keypadHeightMode: String = "STANDARD",
    val hasCompletedOnboarding: Boolean = false
) {
    val decimalSeparatorChar: Char get() = decimalSeparator.firstOrNull() ?: ','
}

class SettingsRepository(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme_mode")
    private val accentKey = stringPreferencesKey("accent_palette")
    private val dynamicColorKey = booleanPreferencesKey("dynamic_color")
    private val angleKey = stringPreferencesKey("angle_mode")
    private val precisionKey = intPreferencesKey("precision")
    private val decimalSepKey = stringPreferencesKey("decimal_separator")
    private val hapticsKey = booleanPreferencesKey("haptics_enabled")
    private val keypadHeightKey = stringPreferencesKey("keypad_height_mode")
    private val onboardingCompletedKey = booleanPreferencesKey("has_completed_onboarding")
    private val liveSheetKey = stringPreferencesKey("live_sheet_lines_v1")

    val settings: Flow<AppSettings> = context.mathFlowDataStore.data.map { prefs ->
        val rawTheme = prefs[themeKey]
        val normalizedTheme = if (rawTheme.equals("VIOLET", ignoreCase = true)) "DARK" else normalizeThemeMode(rawTheme)
        val defaultAccent = if (rawTheme.equals("VIOLET", ignoreCase = true)) "VIOLET" else normalizeAccent(prefs[accentKey])
        AppSettings(
            themeMode = normalizedTheme,
            accentPalette = defaultAccent,
            dynamicColor = prefs[dynamicColorKey] ?: false,
            angleMode = normalizeAngleMode(prefs[angleKey]),
            precision = normalizePrecision(prefs[precisionKey]),
            decimalSeparator = normalizeDecimalSeparator(prefs[decimalSepKey]),
            hapticsEnabled = prefs[hapticsKey] ?: true,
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
        private val ALLOWED_ACCENTS = setOf("BLUE", "VIOLET", "EMERALD", "ROSE", "GRAPHITE")
        private val ALLOWED_ANGLES = setOf("DEG", "RAD")
        private val ALLOWED_PRECISIONS = setOf(2, 4, 6, 8, 10)
        private val ALLOWED_SEPARATORS = setOf(",", ".")
        private val ALLOWED_KEYPAD_HEIGHTS = setOf("COMPACT", "STANDARD", "LARGE")

        fun normalizeThemeMode(raw: String?): String =
            raw?.uppercase()?.takeIf { it in ALLOWED_THEMES } ?: "SYSTEM"

        fun normalizeAccent(raw: String?): String =
            raw?.uppercase()?.takeIf { it in ALLOWED_ACCENTS } ?: "BLUE"

        fun normalizeAngleMode(raw: String?): String =
            raw?.uppercase()?.takeIf { it in ALLOWED_ANGLES } ?: "DEG"

        fun normalizePrecision(raw: Int?): Int =
            raw?.takeIf { it in ALLOWED_PRECISIONS } ?: 8

        fun normalizeDecimalSeparator(raw: String?): String =
            raw?.takeIf { it in ALLOWED_SEPARATORS } ?: ","

        fun normalizeKeypadHeight(raw: String?): String =
            raw?.uppercase()?.takeIf { it in ALLOWED_KEYPAD_HEIGHTS } ?: "STANDARD"
    }
}
