package com.mathflow.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MathStructureDetectorTest {

    private fun newCanvas(w: Int, h: Int): IntArray = IntArray(w * h) { 255 }

    private fun fillRect(px: IntArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int, value: Int = 0) {
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                px[y * w + x] = value
            }
        }
    }

    @Test
    fun detectsTwoFractionsMinusAndTrailingEqualsFromPixels() {
        // Синтетическое изображение "5/12 - 1/12 =" (как на скриншоте 1 пользователя)
        val w = 320
        val h = 120
        val px = newCanvas(w, h)

        // Первая дробь: числитель '5' (x=42..58, y=18..42), черта (x=24..78, y=54..58), знаменатель '1' и '2'
        fillRect(px, w, 42, 18, 58, 42)
        fillRect(px, w, 24, 54, 78, 58)
        fillRect(px, w, 32, 68, 38, 96)
        fillRect(px, w, 46, 68, 64, 96)

        // Знак минус '-' между дробями (x=100..122, y=54..58)
        fillRect(px, w, 100, 54, 122, 58)

        // Вторая дробь: числитель '1' (x=166..172, y=18..44), черта (x=144..198, y=54..58), знаменатель '12'
        fillRect(px, w, 166, 18, 172, 44)
        fillRect(px, w, 144, 54, 198, 58)
        fillRect(px, w, 152, 68, 158, 96)
        fillRect(px, w, 166, 68, 184, 96)

        // Знак '=' справа (две полоски x=224..252, y=47..51 и y=60..64)
        fillRect(px, w, 224, 47, 252, 51)
        fillRect(px, w, 224, 60, 252, 64)

        val zones = MathStructureDetector.analyzeBinaryZones(GrayImage(w, h, px))
        assertEquals(4, zones.size, "Expected [Fraction, Minus, Fraction, Equals], got $zones")
        assertIs<MathHorizontalZone.Fraction>(zones[0])
        val minus = assertIs<MathHorizontalZone.Operator>(zones[1])
        assertEquals("-", minus.symbol)
        val secondFrac = assertIs<MathHorizontalZone.Fraction>(zones[2])
        val eq = assertIs<MathHorizontalZone.Operator>(zones[3])
        assertEquals("=", eq.symbol)

        // Проверяем, что топологический спасатель узнаёт узкую единицу '1' во втором числителе!
        val numPatch = ImagePreprocessor.extractSubImagePadded(GrayImage(w, h, px), secondFrac.numeratorRect)
        assertEquals("1", MathStructureDetector.classifyIsolatedSingleGlyph(numPatch))
    }

    @Test
    fun detectsTwoFractionsWithPlusOperatorBetweenThem() {
        // Синтетическое изображение "3/5 + 5/8" (как на видео пользователя 00:45)
        val w = 260
        val h = 120
        val px = newCanvas(w, h)

        // Левая дробь 3/5
        fillRect(px, w, 38, 16, 56, 44)
        fillRect(px, w, 22, 54, 74, 58)
        fillRect(px, w, 38, 68, 56, 98)

        // Крест '+' по центру (x=114..138, y=44..68)
        fillRect(px, w, 114, 54, 138, 58)
        fillRect(px, w, 124, 44, 128, 68)

        // Правая дробь 5/8
        fillRect(px, w, 184, 16, 202, 44)
        fillRect(px, w, 168, 54, 220, 58)
        fillRect(px, w, 184, 68, 202, 98)

        val zones = MathStructureDetector.analyzeBinaryZones(GrayImage(w, h, px))
        assertEquals(3, zones.size, "Expected [Fraction, Plus, Fraction], got $zones")
        assertIs<MathHorizontalZone.Fraction>(zones[0])
        val plus = assertIs<MathHorizontalZone.Operator>(zones[1])
        assertEquals("+", plus.symbol)
        assertIs<MathHorizontalZone.Fraction>(zones[2])
    }

    @Test
    fun topologicalClassifierRecognizesZeroOneAndEight() {
        // Цифра '0' (замкнутая рамка с 1 отверстием внутри)
        val w = 48
        val h = 64
        val zeroPx = newCanvas(w, h)
        fillRect(zeroPx, w, 14, 12, 34, 52, 0)
        fillRect(zeroPx, w, 19, 18, 29, 46, 255)
        assertEquals("0", MathStructureDetector.classifyIsolatedSingleGlyph(GrayImage(w, h, zeroPx)))

        // Цифра '8' (два внутренних отверстия сверху и снизу)
        val eightPx = newCanvas(w, h)
        fillRect(eightPx, w, 14, 10, 34, 54, 0)
        fillRect(eightPx, w, 19, 15, 29, 29, 255)
        fillRect(eightPx, w, 19, 35, 29, 49, 255)
        assertEquals("8", MathStructureDetector.classifyIsolatedSingleGlyph(GrayImage(w, h, eightPx)))
    }

    @Test
    fun descreenMonitorMoireSmoothsHighFrequencyPixelCheckerboard() {
        val w = 32
        val h = 32
        val raw = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if ((x + y) % 2 == 0) 190 else 250
        }
        val filtered = ImagePreprocessor.descreenMonitorMoire(GrayImage(w, h, raw))
        val spread = (filtered.pixels.max() - filtered.pixels.min())
        assertTrue(spread < 20, "Moiré checkerboard spread should drop from 60 to <20, got $spread")
    }
}
