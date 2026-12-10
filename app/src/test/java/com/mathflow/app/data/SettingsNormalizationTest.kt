package com.mathflow.app.data

import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsNormalizationTest {
    @Test fun normalizesKnownAndUnknownThemesAndAngles() {
        assertEquals("AMOLED", SettingsRepository.normalizeThemeMode("amoled"))
        assertEquals("SYSTEM", SettingsRepository.normalizeThemeMode("unknown"))
        assertEquals("SYSTEM", SettingsRepository.normalizeThemeMode(null))
        assertEquals("RAD", SettingsRepository.normalizeAngleMode("rad"))
        assertEquals("GRAD", SettingsRepository.normalizeAngleMode("grad"))
        assertEquals("DEG", SettingsRepository.normalizeAngleMode("turns"))
        assertEquals("DEG", SettingsRepository.normalizeAngleMode(null))
        assertEquals("VIOLET", SettingsRepository.normalizeAccent("violet"))
        assertEquals("BLUE", SettingsRepository.normalizeAccent("unknown"))
        assertEquals(4, SettingsRepository.normalizePrecision(4))
        assertEquals(8, SettingsRepository.normalizePrecision(99))
        assertEquals(".", SettingsRepository.normalizeDecimalSeparator("."))
        assertEquals(",", SettingsRepository.normalizeDecimalSeparator("x"))
        assertEquals("LARGE", SettingsRepository.normalizeKeypadHeight("large"))
        assertEquals("STANDARD", SettingsRepository.normalizeKeypadHeight("tiny"))
    }
}
