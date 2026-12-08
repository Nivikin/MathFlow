package com.mathflow.app.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class IntRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(1)
    val height: Int get() = (bottom - top).coerceAtLeast(1)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
    val area: Int get() = width * height

    fun union(other: IntRect): IntRect = IntRect(
        left = min(left, other.left),
        top = min(top, other.top),
        right = max(right, other.right),
        bottom = max(bottom, other.bottom)
    )
}

data class InkComponent(
    val id: Int,
    val rect: IntRect,
    val pixelCount: Int
)

sealed interface MathHorizontalZone {
    val rect: IntRect

    data class Fraction(
        val numeratorRect: IntRect,
        val denominatorRect: IntRect,
        val barRect: IntRect,
        override val rect: IntRect
    ) : MathHorizontalZone

    data class Operator(
        val symbol: String,
        override val rect: IntRect
    ) : MathHorizontalZone

    data class InlineSpan(
        override val rect: IntRect
    ) : MathHorizontalZone
}

/**
 * Структурный 2D-детектор математических элементов (чистый Kotlin, O(W*H)).
 * Напрямую по связным компонентам пикселей находит:
 * - горизонтальные дробные черты вместе с их числителями и знаменателями (которые текстовый OCR выбрасывает),
 * - межкадровые знаки операций (`-`, `+`, `=`, `·`),
 * - топологию одиночных цифр (`1`, `0`, `8`), если текстовый OCR пропустил узкий символ в числителе/знаменателе.
 */
object MathStructureDetector {

    fun extractComponents(binary: GrayImage): List<InkComponent> {
        val w = binary.width
        val h = binary.height
        val visited = BooleanArray(w * h)
        val queueX = IntArray(w * h)
        val queueY = IntArray(w * h)
        val minPixels = max(5, (w * h) / 14_000)
        val components = ArrayList<InkComponent>()
        var nextId = 0

        for (sy in 0 until h) {
            val rowOff = sy * w
            for (sx in 0 until w) {
                val startIdx = rowOff + sx
                if (visited[startIdx] || binary.pixels[startIdx] >= 128) continue

                var head = 0
                var tail = 0
                queueX[tail] = sx
                queueY[tail] = sy
                tail++
                visited[startIdx] = true

                var minX = sx
                var maxX = sx
                var minY = sy
                var maxY = sy

                while (head < tail) {
                    val cx = queueX[head]
                    val cy = queueY[head]
                    head++

                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    val y0 = max(0, cy - 1)
                    val y1 = min(h - 1, cy + 1)
                    val x0 = max(0, cx - 1)
                    val x1 = min(w - 1, cx + 1)
                    for (ny in y0..y1) {
                        val nRow = ny * w
                        for (nx in x0..x1) {
                            val nIdx = nRow + nx
                            if (!visited[nIdx] && binary.pixels[nIdx] < 128) {
                                visited[nIdx] = true
                                queueX[tail] = nx
                                queueY[tail] = ny
                                tail++
                            }
                        }
                    }
                }

                val count = tail
                val bw = maxX - minX + 1
                val bh = maxY - minY + 1
                // Отсеиваем мусор на краях кадра и одиночные точки шума матрицы
                val touchesFrameBorder = (minX == 0 && bw > w * 0.75) || (minY == 0 && bh > h * 0.75)
                if (count >= minPixels && !touchesFrameBorder && bw < w * 0.96 && bh < h * 0.96) {
                    components += InkComponent(
                        id = nextId++,
                        rect = IntRect(minX, minY, maxX + 1, maxY + 1),
                        pixelCount = count
                    )
                }
            }
        }
        return components
    }

    /**
     * Разбивает изображение формулы слева направо на структурные зоны:
     * дроби [MathHorizontalZone.Fraction], знаки операций [MathHorizontalZone.Operator] и линейные участки.
     */
    fun analyzeZones(gray: GrayImage): List<MathHorizontalZone> {
        val binary = ImagePreprocessor.adaptiveBinarize(
            gray,
            windowRadius = max(8, min(gray.width, gray.height) / 10),
            k = 0.13
        )
        return analyzeBinaryZones(binary)
    }

    fun analyzeBinaryZones(binary: GrayImage): List<MathHorizontalZone> {
        val comps = extractComponents(binary)
        if (comps.size < 3) return emptyList()

        val nonBars = comps.filter { it.rect.width < it.rect.height * 2.2 }
        val medianCharH = if (nonBars.isNotEmpty()) {
            val heights = nonBars.map { it.rect.height }.sorted()
            heights[heights.size / 2].toFloat().coerceAtLeast(8f)
        } else {
            (binary.height * 0.22f).coerceAtLeast(8f)
        }

        val consumed = HashSet<Int>()
        val zones = ArrayList<MathHorizontalZone>()

        // 1. Ищем дробные черты (широкая горизонтальная полоса с компонентами сверху И снизу)
        val barCandidates = comps.filter { c ->
            val r = c.rect
            val aspect = r.width.toFloat() / r.height.toFloat()
            val fill = c.pixelCount.toFloat() / r.area.toFloat()
            aspect >= 2.1f &&
                r.width >= max(14f, medianCharH * 0.65f) &&
                r.height <= max(20f, medianCharH * 0.85f) &&
                (fill >= 0.24f || r.height <= 6)
        }.sortedByDescending { it.rect.width }

        for (bar in barCandidates) {
            if (bar.id in consumed) continue
            val bRect = bar.rect
            val marginX = max(6, (bRect.width * 0.16f).toInt())
            val maxReachY = max((bRect.width * 1.45f).toInt(), (medianCharH * 2.8f).toInt())

            val above = comps.filter { c ->
                c.id != bar.id && c.id !in consumed &&
                    c.rect.centerY < bRect.centerY &&
                    c.rect.bottom <= bRect.bottom + max(3, bRect.height / 2) &&
                    (bRect.top - c.rect.bottom) <= maxReachY &&
                    horizontalOverlap(c.rect, bRect.left - marginX, bRect.right + marginX) > 0
            }
            val below = comps.filter { c ->
                c.id != bar.id && c.id !in consumed &&
                    c.rect.centerY > bRect.centerY &&
                    c.rect.top >= bRect.top - max(3, bRect.height / 2) &&
                    (c.rect.top - bRect.bottom) <= maxReachY &&
                    horizontalOverlap(c.rect, bRect.left - marginX, bRect.right + marginX) > 0
            }

            if (above.isEmpty() || below.isEmpty()) continue

            // Исключаем случай знака '=' (когда сверху или снизу только вторая такая же тонкая полоска без цифр)
            val aboveMaxH = above.maxOf { it.rect.height }
            val belowMaxH = below.maxOf { it.rect.height }
            if (above.size == 1 && aboveMaxH <= bRect.height * 1.5f &&
                above[0].rect.width >= above[0].rect.height * 2.2f
            ) continue
            if (below.size == 1 && belowMaxH <= bRect.height * 1.5f &&
                below[0].rect.width >= below[0].rect.height * 2.2f
            ) continue

            consumed += bar.id
            above.forEach { consumed += it.id }
            below.forEach { consumed += it.id }

            val numRect = above.map { it.rect }.reduce(IntRect::union)
            val denRect = below.map { it.rect }.reduce(IntRect::union)
            val totalRect = bRect.union(numRect).union(denRect)
            zones += MathHorizontalZone.Fraction(
                numeratorRect = numRect,
                denominatorRect = denRect,
                barRect = bRect,
                rect = totalRect
            )
        }

        if (zones.isEmpty()) return emptyList()

        // 2. Среди оставшихся компонентов ищем знаки '=', '-', '+', '·' между дробями/выражениями
        val remaining = comps.filter { it.id !in consumed }.sortedBy { it.rect.left }
        val remConsumed = HashSet<Int>()

        // Ищем пары параллельных горизонтальных полосок -> '='
        val shortBars = remaining.filter { c ->
            c.rect.width >= c.rect.height * 1.8f && c.rect.height <= max(18f, medianCharH * 0.65f)
        }
        for (i in shortBars.indices) {
            val b1 = shortBars[i]
            if (b1.id in remConsumed) continue
            for (j in i + 1 until shortBars.size) {
                val b2 = shortBars[j]
                if (b2.id in remConsumed) continue
                val overlap = horizontalOverlap(b1.rect, b2.rect.left, b2.rect.right)
                val minW = min(b1.rect.width, b2.rect.width).coerceAtLeast(1)
                val maxW = max(b1.rect.width, b2.rect.width).coerceAtLeast(1)
                val vGap = abs(b1.rect.centerY - b2.rect.centerY)
                if (overlap.toFloat() / minW >= 0.55f &&
                    minW.toFloat() / maxW >= 0.55f &&
                    vGap <= max(medianCharH * 0.85f, max(b1.rect.height, b2.rect.height) * 4.5f)
                ) {
                    remConsumed += b1.id
                    remConsumed += b2.id
                    zones += MathHorizontalZone.Operator("=", b1.rect.union(b2.rect))
                    break
                }
            }
        }

        // Ищем одиночные '-', '+', '·'
        val globalTop = comps.minOf { it.rect.top }
        val globalBot = comps.maxOf { it.rect.bottom }
        val globalMidY = (globalTop + globalBot) * 0.5f
        val globalSpanY = (globalBot - globalTop).coerceAtLeast(1)

        for (c in remaining) {
            if (c.id in remConsumed) continue
            val r = c.rect
            val nearMidline = abs(r.centerY - globalMidY) <= globalSpanY * 0.32f
            val isolatedVertically = remaining.none { other ->
                other.id != c.id && other.id !in remConsumed &&
                    horizontalOverlap(other.rect, r.left, r.right) > min(r.width, other.rect.width) * 0.35f
            }
            if (!nearMidline || !isolatedVertically) continue

            val aspect = r.width.toFloat() / r.height.toFloat()
            when {
                // Одиночный горизонтальный минус
                aspect >= 1.85f && r.width >= max(7f, medianCharH * 0.22f) && r.height <= max(16f, medianCharH * 0.5f) -> {
                    remConsumed += c.id
                    zones += MathHorizontalZone.Operator("-", r)
                }
                // Крестообразный плюс '+'
                aspect in 0.55f..1.75f && r.width >= max(10f, medianCharH * 0.35f) && isPlusTopology(binary, r) -> {
                    remConsumed += c.id
                    zones += MathHorizontalZone.Operator("+", r)
                }
                // Центральная точка умножения '·'
                r.width <= medianCharH * 0.40f && r.height <= medianCharH * 0.40f &&
                    c.pixelCount.toFloat() / r.area.toFloat() >= 0.42f -> {
                    remConsumed += c.id
                    zones += MathHorizontalZone.Operator("*", r)
                }
            }
        }

        // 3. Группируем оставшиеся линейные компоненты по горизонтали (между дробями и операторами)
        val leftover = remaining.filter { it.id !in remConsumed }.sortedBy { it.rect.left }
        if (leftover.isNotEmpty()) {
            val occupiedZones = zones.sortedBy { it.rect.left }
            var currentGroup = ArrayList<InkComponent>()
            for (comp in leftover) {
                if (currentGroup.isEmpty()) {
                    currentGroup += comp
                } else {
                    val prevRight = currentGroup.maxOf { it.rect.right }
                    val separatedByZone = occupiedZones.any { z ->
                        z.rect.centerX > prevRight && z.rect.centerX < comp.rect.left
                    }
                    val hugeGap = (comp.rect.left - prevRight) > medianCharH * 1.8f
                    if (separatedByZone || hugeGap) {
                        zones += MathHorizontalZone.InlineSpan(currentGroup.map { it.rect }.reduce(IntRect::union))
                        currentGroup = ArrayList()
                    }
                    currentGroup += comp
                }
            }
            if (currentGroup.isNotEmpty()) {
                zones += MathHorizontalZone.InlineSpan(currentGroup.map { it.rect }.reduce(IntRect::union))
            }
        }

        return zones.sortedBy { it.rect.left }
    }

    /**
     * Запасной топологический распознаватель одиночного символа (спасает узкую цифру '1', '0', '8', '+', '-'),
     * когда текстовый OCR возвращает пустую строку на маленьком изолированном числителе или знаменателе.
     */
    fun classifyIsolatedSingleGlyph(patch: GrayImage): String? {
        val bin = ImagePreprocessor.adaptiveBinarize(
            patch,
            windowRadius = max(6, min(patch.width, patch.height) / 6),
            k = 0.13
        )
        val comps = extractComponents(bin)
        if (comps.isEmpty()) return null
        if (comps.size == 1) {
            val c = comps[0]
            val r = c.rect
            val hOverW = r.height.toFloat() / r.width.toFloat()
            val wOverH = r.width.toFloat() / r.height.toFloat()
            if (wOverH >= 2.2f) return "-"
            if (wOverH in 0.6f..1.65f && isPlusTopology(bin, r)) return "+"

            // Высокий узкий вертикальный штрих (в т.ч. с носиком слева сверху у '1')
            if (hOverW >= 2.05f) {
                val holes = countInteriorHoles(bin, r)
                if (holes == 0) return "1"
            }

            val holes = countInteriorHoles(bin, r)
            if (holes == 2 && hOverW in 1.15f..2.6f) return "8"
            if (holes == 1 && hOverW in 1.1f..2.3f) {
                // Проверяем, что центр пустой (как у '0'), а не как у '6'/'9'/'4'
                val cx = ((r.left + r.right) / 2).coerceIn(0, bin.width - 1)
                val cy = ((r.top + r.bottom) / 2).coerceIn(0, bin.height - 1)
                if (bin.get(cx, cy) >= 128) return "0"
            }
        }
        return null
    }

    /** Проверяет топологию креста '+': высокая плотность вдоль центральных осей и пустые 4 угла. */
    private fun isPlusTopology(bin: GrayImage, r: IntRect): Boolean {
        if (r.width < 5 || r.height < 5) return false
        val midX0 = r.left + (r.width * 0.36f).toInt()
        val midX1 = (r.left + (r.width * 0.64f).toInt()).coerceAtLeast(midX0 + 1)
        val midY0 = r.top + (r.height * 0.36f).toInt()
        val midY1 = (r.top + (r.height * 0.64f).toInt()).coerceAtLeast(midY0 + 1)

        val vertBarDensity = boxInkDensity(bin, midX0, r.top, midX1, r.bottom)
        val horizBarDensity = boxInkDensity(bin, r.left, midY0, r.right, midY1)
        if (vertBarDensity < 0.42f || horizBarDensity < 0.42f) return false

        val cw = (r.width * 0.28f).toInt().coerceAtLeast(1)
        val ch = (r.height * 0.28f).toInt().coerceAtLeast(1)
        val tl = boxInkDensity(bin, r.left, r.top, r.left + cw, r.top + ch)
        val tr = boxInkDensity(bin, r.right - cw, r.top, r.right, r.top + ch)
        val bl = boxInkDensity(bin, r.left, r.bottom - ch, r.left + cw, r.bottom)
        val br = boxInkDensity(bin, r.right - cw, r.bottom - ch, r.right, r.bottom)
        return tl < 0.25f && tr < 0.25f && bl < 0.25f && br < 0.25f
    }

    private fun boxInkDensity(bin: GrayImage, x0: Int, y0: Int, x1: Int, y1: Int): Float {
        val sx = x0.coerceIn(0, bin.width - 1)
        val ex = x1.coerceIn(sx + 1, bin.width)
        val sy = y0.coerceIn(0, bin.height - 1)
        val ey = y1.coerceIn(sy + 1, bin.height)
        var ink = 0
        var total = 0
        for (y in sy until ey) {
            for (x in sx until ex) {
                if (bin.get(x, y) < 128) ink++
                total++
            }
        }
        return if (total > 0) ink.toFloat() / total.toFloat() else 0f
    }

    /** Подсчёт замкнутых внутренних белых петель внутри bounding-box символа ('0' -> 1, '8' -> 2, '1' -> 0). */
    private fun countInteriorHoles(bin: GrayImage, r: IntRect): Int {
        val pad = 1
        val pw = r.width + pad * 2
        val ph = r.height + pad * 2
        val grid = BooleanArray(pw * ph) // true = чернила
        for (y in 0 until r.height) {
            for (x in 0 until r.width) {
                if (bin.get(r.left + x, r.top + y) < 128) {
                    grid[(y + pad) * pw + (x + pad)] = true
                }
            }
        }
        val visited = BooleanArray(pw * ph)
        val q = IntArray(pw * ph)
        var whiteRegions = 0
        val minHolePixels = max(3, (r.area * 0.025f).toInt())

        for (sy in 0 until ph) {
            for (sx in 0 until pw) {
                val idx = sy * pw + sx
                if (grid[idx] || visited[idx]) continue
                var head = 0
                var tail = 0
                var touchesBorder = false
                q[tail++] = idx
                visited[idx] = true
                while (head < tail) {
                    val cur = q[head++]
                    val cx = cur % pw
                    val cy = cur / pw
                    if (cx == 0 || cy == 0 || cx == pw - 1 || cy == ph - 1) touchesBorder = true
                    if (cx > 0) {
                        val n = cur - 1
                        if (!grid[n] && !visited[n]) { visited[n] = true; q[tail++] = n }
                    }
                    if (cx + 1 < pw) {
                        val n = cur + 1
                        if (!grid[n] && !visited[n]) { visited[n] = true; q[tail++] = n }
                    }
                    if (cy > 0) {
                        val n = cur - pw
                        if (!grid[n] && !visited[n]) { visited[n] = true; q[tail++] = n }
                    }
                    if (cy + 1 < ph) {
                        val n = cur + pw
                        if (!grid[n] && !visited[n]) { visited[n] = true; q[tail++] = n }
                    }
                }
                if (!touchesBorder && tail >= minHolePixels) {
                    whiteRegions++
                }
            }
        }
        return whiteRegions
    }

    private fun horizontalOverlap(rect: IntRect, left: Int, right: Int): Int =
        (min(rect.right, right) - max(rect.left, left)).coerceAtLeast(0)
}
