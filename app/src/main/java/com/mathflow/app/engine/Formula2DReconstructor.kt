package com.mathflow.app.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Распознанный OCR-элемент с его 2D-координатами на изображении. */
data class OcrTokenBox(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0.5f)
    val height: Float get() = (bottom - top).coerceAtLeast(0.5f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}

/**
 * 2D-реконструктор математических формул по координатам OCR-боксов.
 * Восстанавливает:
 * - степени и многосимвольные показатели (`x^2`, `e^(2x+1)`, `2^n`),
 * - вертикальные дроби с чертой и без черты (`(x+1)/(x-2)`, `y = (a+b)/2`),
 * - квадратные корни (`√(x+1)`),
 * - многострочные системы уравнений (`x + y = 5\nx - y = 1`).
 */
object Formula2DReconstructor {

    private val BAR_GLYPHS = setOf("-", "—", "–", "_", "―", "−", "=")

    fun reconstruct(rawBoxes: List<OcrTokenBox>): String {
        val cleaned = rawBoxes
            .map { it.copy(text = it.text.trim()) }
            .filter { it.text.isNotEmpty() && it.width > 0f && it.height > 0f }
        if (cleaned.isEmpty()) return ""

        // 1. Сначала сворачиваем дроби с явной дробной чертой в единые 2D-токены
        val afterExplicitFractions = collapseExplicitBarFractions(cleaned)

        // 2. Кластеризуем оставшиеся боксы в визуальные горизонтальные строки
        val visualLines = clusterIntoVisualLines(afterExplicitFractions)
        if (visualLines.isEmpty()) return ""

        // 3. Собираем текст каждой строки с учётом степеней/индексов и корней
        val lineEntries = visualLines.map { line ->
            LineSummary(
                text = reconstructInlineLine(line),
                left = line.minOf { it.left },
                top = line.minOf { it.top },
                right = line.maxOf { it.right },
                bottom = line.maxOf { it.bottom },
                medianHeight = medianOf(line.map { it.height })
            )
        }.filter { it.text.isNotBlank() }

        if (lineEntries.isEmpty()) return ""
        if (lineEntries.size == 1) return lineEntries.first().text

        // 4. Проверяем системы уравнений (несколько строк, в каждой есть '=')
        val eqCount = lineEntries.count { '=' in it.text }
        if (eqCount >= 2 && eqCount == lineEntries.size) {
            return lineEntries.joinToString("\n") { it.text }
        }

        // 5. Обнаруживаем неявные вертикальные дроби (если OCR не распознал тонкую горизонтальную черту)
        val merged = mutableListOf<String>()
        var i = 0
        while (i < lineEntries.size) {
            if (i + 1 < lineEntries.size && isStackedFractionPair(lineEntries[i], lineEntries[i + 1])) {
                val num = wrapIfCompound(lineEntries[i].text)
                val den = wrapIfCompound(lineEntries[i + 1].text)
                merged += "$num/$den"
                i += 2
            } else {
                merged += lineEntries[i].text
                i += 1
            }
        }
        return if (merged.size > 1 && merged.all { '=' in it }) {
            merged.joinToString("\n")
        } else {
            merged.joinToString(" ")
        }
    }

    private data class LineSummary(
        val text: String,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val medianHeight: Float
    ) {
        val width: Float get() = (right - left).coerceAtLeast(1f)
        val centerX: Float get() = (left + right) * 0.5f
    }

    private fun collapseExplicitBarFractions(boxes: List<OcrTokenBox>): List<OcrTokenBox> {
        val bars = boxes.filter { box ->
            box.text.all { ch -> ch.toString() in BAR_GLYPHS } &&
                box.text != "=" &&
                box.width >= box.height * 2.1f
        }.sortedByDescending { it.width }
        if (bars.isEmpty()) return boxes

        val consumed = HashSet<Int>()
        val result = mutableListOf<OcrTokenBox>()
        val indexed = boxes.withIndex().toList()

        for (bar in bars) {
            val barIdx = indexed.firstOrNull { it.value === bar }?.index ?: continue
            if (barIdx in consumed) continue
            val marginX = max(bar.height * 1.2f, bar.width * 0.14f)
            val maxVerticalReach = max(bar.width * 0.9f, bar.height * 9f)

            val above = indexed.filter { (idx, b) ->
                idx != barIdx && idx !in consumed &&
                    b.bottom <= bar.bottom + bar.height * 0.4f &&
                    b.centerY < bar.centerY &&
                    (bar.top - b.bottom) <= maxVerticalReach &&
                    b.centerX >= bar.left - marginX &&
                    b.centerX <= bar.right + marginX
            }
            val below = indexed.filter { (idx, b) ->
                idx != barIdx && idx !in consumed &&
                    b.top >= bar.top - bar.height * 0.4f &&
                    b.centerY > bar.centerY &&
                    (b.top - bar.bottom) <= maxVerticalReach &&
                    b.centerX >= bar.left - marginX &&
                    b.centerX <= bar.right + marginX
            }
            if (above.isEmpty() || below.isEmpty()) continue
            val numExpr = reconstructInlineLine(above.map { it.value })
            val denExpr = reconstructInlineLine(below.map { it.value })
            if (numExpr.isBlank() || denExpr.isBlank() || '=' in numExpr || '=' in denExpr) continue

            consumed += barIdx
            above.forEach { consumed += it.index }
            below.forEach { consumed += it.index }

            val allBoxes = listOf(bar) + above.map { it.value } + below.map { it.value }
            result += OcrTokenBox(
                text = "${wrapIfCompound(numExpr)}/${wrapIfCompound(denExpr)}",
                left = allBoxes.minOf { it.left },
                top = allBoxes.minOf { it.top },
                right = allBoxes.maxOf { it.right },
                bottom = allBoxes.maxOf { it.bottom }
            )
        }

        for ((idx, box) in indexed) {
            if (idx !in consumed) result += box
        }
        return result
    }

    private fun clusterIntoVisualLines(boxes: List<OcrTokenBox>): List<List<OcrTokenBox>> {
        val sortedByY = boxes.sortedWith(compareBy<OcrTokenBox> { it.centerY }.thenBy { it.left })
        val lines = mutableListOf<MutableList<OcrTokenBox>>()

        for (box in sortedByY) {
            var bestLine: MutableList<OcrTokenBox>? = null
            var bestScore = Float.NEGATIVE_INFINITY

            for (line in lines) {
                val lineTop = line.minOf { it.top }
                val lineBottom = line.maxOf { it.bottom }
                val lineHeight = (lineBottom - lineTop).coerceAtLeast(1f)
                val lineCenterY = (lineTop + lineBottom) * 0.5f

                // Вертикальное перекрытие
                val overlap = min(lineBottom, box.bottom) - max(lineTop, box.top)
                val minH = min(lineHeight, box.height).coerceAtLeast(1f)
                val overlapRatio = overlap / minH

                // Или это показатель степени / нижний индекс (например, log₅ 15), примыкающий справа к элементу строки
                val rightNeighbor = line.filter { it.left <= box.left + box.width * 0.3f }.maxByOrNull { it.right }
                    ?: line.maxByOrNull { it.right }
                val horizClose = rightNeighbor != null &&
                    box.left >= rightNeighbor.right - rightNeighbor.width * 0.25f &&
                    box.left - rightNeighbor.right <= max(rightNeighbor.height, box.height) * 1.15f
                val isAttachedSuperscript = horizClose && rightNeighbor != null &&
                    box.bottom <= rightNeighbor.bottom - rightNeighbor.height * 0.15f &&
                    box.bottom >= rightNeighbor.top - rightNeighbor.height * 0.45f &&
                    box.height <= rightNeighbor.height * 0.85f
                val isAttachedSubscript = horizClose && rightNeighbor != null &&
                    box.top >= rightNeighbor.top + rightNeighbor.height * 0.24f &&
                    box.centerY > rightNeighbor.centerY + rightNeighbor.height * 0.14f &&
                    box.bottom <= rightNeighbor.bottom + rightNeighbor.height * 0.65f &&
                    box.height <= rightNeighbor.height * 0.92f

                if (overlapRatio >= 0.35f || abs(box.centerY - lineCenterY) <= lineHeight * 0.42f ||
                    isAttachedSuperscript || isAttachedSubscript
                ) {
                    val score = if (isAttachedSuperscript || isAttachedSubscript) 1.5f
                    else overlapRatio - abs(box.centerY - lineCenterY) / (lineHeight * 2f)
                    if (score > bestScore) {
                        bestScore = score
                        bestLine = line
                    }
                }
            }
            if (bestLine != null) {
                bestLine += box
            } else {
                lines += mutableListOf(box)
            }
        }
        return lines.sortedBy { line -> line.minOf { it.centerY } }
    }

    internal fun reconstructInlineLine(lineBoxes: List<OcrTokenBox>): String {
        if (lineBoxes.isEmpty()) return ""
        val sorted = lineBoxes.sortedBy { it.left }
        val sb = StringBuilder()
        var i = 0
        var lastBaseBox: OcrTokenBox? = null

        while (i < sorted.size) {
            val cur = sorted[i]
            val prevBase = lastBaseBox

            // Обработка логарифма с нижним индексом основания: log₅ 15 -> log(5; 15)
            if (isLogToken(cur.text) && i + 2 < sorted.size && isSubscriptOf(cur, sorted[i + 1])) {
                val subTokens = mutableListOf(sorted[i + 1])
                var j = i + 2
                while (j < sorted.size && isSubscriptContinuation(cur, subTokens.last(), sorted[j])) {
                    subTokens += sorted[j]
                    j++
                }
                if (j < sorted.size) {
                    val baseText = subTokens.joinToString("") { it.text }.trim()
                    val argStart = sorted[j]
                    val argTokens = mutableListOf(argStart)
                    var k = j + 1
                    if (argStart.text.startsWith("(") && !argStart.text.endsWith(")")) {
                        var depth = argStart.text.count { it == '(' } - argStart.text.count { it == ')' }
                        while (k < sorted.size && depth > 0) {
                            val t = sorted[k]
                            depth += t.text.count { it == '(' } - t.text.count { it == ')' }
                            argTokens += t
                            k++
                        }
                    }
                    val argText = reconstructInlineLine(argTokens).removeSurrounding("(", ")")
                    if (baseText.isNotEmpty() && argText.isNotEmpty()) {
                        appendWithSpacing(sb, "log($baseText; $argText)", prevBase, cur)
                        lastBaseBox = argTokens.last()
                        i = k
                        continue
                    }
                }
            }

            // Проверяем, начинается ли здесь показатель степени (superscript)
            if (prevBase != null && isSuperscriptOf(prevBase, cur) && canTakeExponent(sb)) {
                val expTokens = mutableListOf(cur)
                var j = i + 1
                while (j < sorted.size && isSuperscriptContinuation(prevBase, expTokens.last(), sorted[j])) {
                    expTokens += sorted[j]
                    j++
                }
                val expText = expTokens.joinToString("") { it.text }.trim()
                if (expText.isNotEmpty()) {
                    sb.append('^')
                    if (expText.length == 1 && (expText[0].isLetterOrDigit())) {
                        sb.append(expText)
                    } else {
                        sb.append('(').append(expText).append(')')
                    }
                }
                i = j
                continue
            }

            // Обработка знака квадратного корня √ (или ошибочного V перед выражением)
            if (cur.text == "√" && i + 1 < sorted.size) {
                val next = sorted[i + 1]
                if (!next.text.startsWith("(")) {
                    // Собираем токены под общей крышей корня (если они лежат близко справа)
                    val radicand = mutableListOf(next)
                    var j = i + 2
                    while (j < sorted.size) {
                        val cand = sorted[j]
                        val prev = radicand.last()
                        val gap = cand.left - prev.right
                        if (cand.text == "=" || gap > cur.height * 0.9f) break
                        if (cand.top >= cur.top - cur.height * 0.25f && cand.bottom <= cur.bottom + cur.height * 0.25f &&
                            !isTopLevelAdditiveBreak(cand.text, gap, cur.height)
                        ) {
                            radicand += cand
                            j++
                        } else {
                            break
                        }
                    }
                    val inner = reconstructInlineLine(radicand)
                    appendWithSpacing(sb, "√($inner)", prevBase, cur)
                    lastBaseBox = radicand.last()
                    i = j
                    continue
                }
            }

            appendWithSpacing(sb, cur.text, prevBase, cur)
            lastBaseBox = cur
            i++
        }
        return sb.toString().trim()
    }

    private fun isTopLevelAdditiveBreak(text: String, gap: Float, rootHeight: Float): Boolean {
        return (text == "+" || text == "-" || text == "−") && gap > rootHeight * 0.35f
    }

    private fun isLogToken(text: String): Boolean {
        val low = text.lowercase()
        return low in setOf("log", "loq", "1og", "l0g", "lag")
    }

    private fun isSubscriptOf(base: OcrTokenBox, candidate: OcrTokenBox): Boolean {
        val gap = candidate.left - base.right
        if (gap < -base.width * 0.25f || gap > max(base.height, candidate.height) * 0.95f) return false
        if (candidate.text in setOf("=", "+", "-", "−", "×", "·", "/", ",", "(")) return false
        val loweredTop = candidate.top >= base.top + base.height * 0.24f
        val loweredCenter = candidate.centerY > base.centerY + base.height * 0.14f
        val smaller = candidate.height <= base.height * 0.92f
        return loweredTop && loweredCenter && smaller
    }

    private fun isSubscriptContinuation(base: OcrTokenBox, prevSub: OcrTokenBox, next: OcrTokenBox): Boolean {
        val gap = next.left - prevSub.right
        if (gap < -prevSub.width * 0.2f || gap > max(prevSub.height, next.height) * 0.55f) return false
        if (next.text in setOf("=", "+", "-", "−", "(", ")")) return false
        val sameSubBand = abs(next.centerY - prevSub.centerY) <= max(prevSub.height, next.height) * 0.45f
        val stillLowered = next.top >= base.top + base.height * 0.22f && next.centerY > base.centerY + base.height * 0.12f
        return sameSubBand && stillLowered
    }

    private fun isSuperscriptOf(base: OcrTokenBox, candidate: OcrTokenBox): Boolean {
        val gap = candidate.left - base.right
        if (gap < -base.width * 0.25f || gap > max(base.height, candidate.height) * 0.95f) return false
        if (candidate.text in setOf("=", "+", "-", "−", "×", "·", "/", ",")) return false
        val elevatedCenter = candidate.centerY < base.top + base.height * 0.44f
        val elevatedBottom = candidate.bottom < base.bottom - base.height * 0.22f
        val smallerOrHigher = candidate.height <= base.height * 0.85f || candidate.top < base.top - base.height * 0.15f
        return elevatedCenter && elevatedBottom && smallerOrHigher
    }

    private fun isSuperscriptContinuation(base: OcrTokenBox, prevExp: OcrTokenBox, next: OcrTokenBox): Boolean {
        val gap = next.left - prevExp.right
        if (gap < -prevExp.width * 0.2f || gap > max(prevExp.height, next.height) * 0.85f) return false
        if (next.text == "=") return false
        val sameBand = abs(next.centerY - prevExp.centerY) <= max(prevExp.height, next.height) * 0.55f
        val stillAboveBaseline = next.bottom < base.bottom - base.height * 0.20f
        return sameBand && stillAboveBaseline
    }

    private fun canTakeExponent(sb: StringBuilder): Boolean {
        if (sb.isEmpty()) return false
        val last = sb.last()
        return last.isLetterOrDigit() || last == ')' || last == 'π' || last == 'θ'
    }

    private fun appendWithSpacing(sb: StringBuilder, token: String, prev: OcrTokenBox?, cur: OcrTokenBox) {
        if (sb.isEmpty()) {
            sb.append(token)
            return
        }
        val lastChar = sb.last()
        val firstChar = token.first()
        val needsSpace = when {
            lastChar == ' ' || firstChar == ' ' -> false
            lastChar == '(' || firstChar == ')' || firstChar == '^' -> false
            firstChar == '=' || lastChar == '=' -> true
            firstChar == '+' || firstChar == '-' || firstChar == '−' || lastChar == '+' || lastChar == '-' || lastChar == '−' -> true
            prev != null && (cur.left - prev.right) > max(prev.height, cur.height) * 0.35f -> true
            else -> false
        }
        if (needsSpace) sb.append(' ')
        sb.append(token)
    }

    private fun isStackedFractionPair(top: LineSummary, bottom: LineSummary): Boolean {
        if ('=' in top.text || '=' in bottom.text) return false
        val overlapLeft = max(top.left, bottom.left)
        val overlapRight = min(top.right, bottom.right)
        val overlapW = (overlapRight - overlapLeft).coerceAtLeast(0f)
        val minW = min(top.width, bottom.width).coerceAtLeast(1f)
        if (overlapW / minW < 0.50f) return false

        val verticalGap = bottom.top - top.bottom
        val avgH = (top.medianHeight + bottom.medianHeight) * 0.5f
        if (verticalGap < -avgH * 0.15f || verticalGap > avgH * 1.05f) return false

        val centerDelta = abs(top.centerX - bottom.centerX)
        val maxW = max(top.width, bottom.width)
        return centerDelta <= maxW * 0.32f
    }

    private fun wrapIfCompound(expr: String): String {
        val t = expr.trim()
        if (t.isEmpty()) return t
        if (t.startsWith("(") && t.endsWith(")") && hasMatchingOuterParens(t)) return t
        val isSimpleAtom = t.all { it.isLetterOrDigit() || it == '.' || it == ',' }
        return if (isSimpleAtom) t else "($t)"
    }

    private fun hasMatchingOuterParens(s: String): Boolean {
        var depth = 0
        for (idx in s.indices) {
            when (s[idx]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0 && idx < s.lastIndex) return false
                }
            }
        }
        return depth == 0
    }

    private fun medianOf(values: List<Float>): Float {
        if (values.isEmpty()) return 1f
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }
}
