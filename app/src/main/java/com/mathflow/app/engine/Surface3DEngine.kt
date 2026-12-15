package com.mathflow.app.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin 3D surface evaluation, discontinuity culling, Marching Squares contour extraction,
 * and zero-allocation projection/depth-sorting engine for `z = f(x, y)`.
 */
data class Surface3DGrid(
    val n: Int,
    val bound: Double,
    val xs: DoubleArray,
    val ys: DoubleArray,
    val zs: DoubleArray, // size n*n, Double.NaN where undefined
    val zMin: Double,    // robust display min (percentile clamped against poles)
    val zMax: Double,    // robust display max
    val rawMin: Double,
    val rawMax: Double,
    val jumpThreshold: Double,
    val detectedParams: List<String>,
    // Packed smooth domain-boundary rim triangles: 9 floats per tri (x0,y0,z0, x1,y1,z1, x2,y2,z2)
    val boundaryTris: FloatArray = FloatArray(0)
) {
    val zSpan: Double get() = (zMax - zMin).coerceAtLeast(1e-4)
    val boundaryTriCount: Int get() = boundaryTris.size / 9
}

/**
 * Reusable zero-allocation scratch buffers for 120 FPS interactive 3D surface rendering.
 */
class Surface3DRenderScratch(maxN: Int = 36) {
    val maxVerts: Int = maxN * maxN
    val maxQuads: Int = (maxN - 1) * (maxN - 1)

    val px = FloatArray(maxVerts)
    val py = FloatArray(maxVerts)
    val depth = FloatArray(maxVerts)
    val normZ = FloatArray(maxVerts)
    val valid = BooleanArray(maxVerts)

    // World-space normalized coordinates for Lambertian normal shading
    val wx = FloatArray(maxVerts)
    val wy = FloatArray(maxVerts)
    val wz = FloatArray(maxVerts)

    val quadPacked = IntArray(maxQuads)
    val quadDepth = FloatArray(maxQuads)
    val quadShade = FloatArray(maxQuads)
    val quadOrder = IntArray(maxQuads)

    // Marching Squares contour segments (x0, y0, z0, x1, y1, z1) in normalized world coords
    val contourBuf = FloatArray(maxQuads * 12)

    // Projected boundary rim triangles (up to maxQuads * 3)
    val maxBoundaryTris: Int = maxQuads * 2
    val triPx = FloatArray(maxBoundaryTris * 3)
    val triPy = FloatArray(maxBoundaryTris * 3)
    val triDepth = FloatArray(maxBoundaryTris)
    val triShade = FloatArray(maxBoundaryTris)
    val triNormZ = FloatArray(maxBoundaryTris)
    val triOrder = IntArray(maxBoundaryTris)

    // Cached projection key so dragging z-slice slider only recomputes contour segments
    var lastGridRef: Surface3DGrid? = null
    var lastYaw: Float = Float.NaN
    var lastPitch: Float = Float.NaN
    var lastZoom: Float = Float.NaN
    var lastW: Float = Float.NaN
    var lastH: Float = Float.NaN
    var cachedQuadCount: Int = 0
    var cachedTriCount: Int = 0
}

object Surface3DEngine {

    private val PREFIX_REGEX = Regex(
        """^\s*(?:[zf]\s*\(\s*x\s*[,;]\s*y\s*\)|z)\s*=\s*""",
        RegexOption.IGNORE_CASE
    )

    private val BUILTIN_IDENTIFIERS = setOf("x", "y", "pi", "π", "e")

    /**
     * Normalizes user-entered 3D formula: strips `z =` / `f(x, y) =`, converts commas/Unicode math
     * symbols via [SmartPasteNormalizer].
     */
    fun normalizeFormula(raw: String): String {
        val stripped = PREFIX_REGEX.replaceFirst(raw.trim(), "").trim()
        if (stripped.isEmpty()) return ""
        return SmartPasteNormalizer.normalize(stripped)
    }

    /** Detects free scalar parameters (like `a`, `b`, `c`) in a 3D surface AST. */
    fun detectFreeParameters(node: ExpressionNode): List<String> {
        val found = LinkedHashSet<String>()
        fun visit(cur: ExpressionNode) {
            when (cur) {
                is Constant -> {
                    val lower = cur.name.lowercase()
                    if (lower !in BUILTIN_IDENTIFIERS &&
                        lower.length == 1 &&
                        lower[0] in 'a'..'w' &&
                        lower != "i"
                    ) {
                        found += lower
                    }
                }
                is GroupExpression -> visit(cur.expression)
                is UnaryExpression -> visit(cur.operand)
                is PostfixExpression -> visit(cur.operand)
                is BinaryExpression -> {
                    visit(cur.left)
                    visit(cur.right)
                }
                is FunctionCall -> cur.arguments.forEach(::visit)
                is NumberLiteral -> Unit
            }
        }
        visit(node)
        return found.take(3)
    }

    /**
     * Parses and samples `z = f(x, y)` on `[-bound; bound]^2` with percentile z-range protection
     * against poles/asymptotes. Pure Kotlin — safe to run on `Dispatchers.Default` and in JVM tests.
     */
    fun sampleSurface(
        rawExpr: String,
        bound: Double,
        angleMode: AngleMode = AngleMode.RAD,
        gridSize: Int = 28,
        params: Map<String, Double> = emptyMap()
    ): Surface3DGrid {
        val clean = normalizeFormula(rawExpr)
        require(clean.isNotEmpty()) {
            EngineStrings.t("Введите функцию z = f(x, y)", "Enter a function z = f(x, y)")
        }
        val ast = ExpressionParser(clean).parse()
        val detectedParams = detectFreeParameters(ast)
        val mergedParams = if (detectedParams.isEmpty()) {
            params
        } else {
            val map = LinkedHashMap<String, Double>(params)
            for (p in detectedParams) {
                if (p !in map) map[p] = 1.0
            }
            map
        }

        val n = gridSize.coerceIn(10, 36)
        val xs = DoubleArray(n) { i -> -bound + (2.0 * bound) * i / (n - 1) }
        val ys = DoubleArray(n) { j -> -bound + (2.0 * bound) * j / (n - 1) }
        val zs = DoubleArray(n * n)
        val finiteValues = DoubleArray(n * n)
        var finiteCount = 0
        var rawMin = Double.POSITIVE_INFINITY
        var rawMax = Double.NEGATIVE_INFINITY
        val hardCap = bound * 40.0

        for (j in 0 until n) {
            val y = ys[j]
            val rowOff = j * n
            for (i in 0 until n) {
                val v = GraphEngine.evalImplicitFast(ast, xs[i], y, angleMode, params = mergedParams)
                if (v.isFinite() && abs(v) <= hardCap) {
                    zs[rowOff + i] = v
                    finiteValues[finiteCount++] = v
                    if (v < rawMin) rawMin = v
                    if (v > rawMax) rawMax = v
                } else {
                    zs[rowOff + i] = Double.NaN
                }
            }
        }

        if (finiteCount < 4) {
            error(
                EngineStrings.t(
                    "Функция не определена на выбранной области",
                    "Function is undefined on the selected domain"
                )
            )
        }

        // Compute robust percentile range (2%..98%) so poles like 1/(x^2+y^2) don't flatten the surface
        finiteValues.sort(0, finiteCount)
        val p02 = finiteValues[((finiteCount - 1) * 0.02).toInt().coerceIn(0, finiteCount - 1)]
        val p98 = finiteValues[((finiteCount - 1) * 0.98).toInt().coerceIn(0, finiteCount - 1)]
        val robustSpan = (p98 - p02).coerceAtLeast(1e-6)
        var zMin = if (rawMin < p02 - robustSpan * 1.5) p02 - robustSpan * 0.35 else rawMin
        var zMax = if (rawMax > p98 + robustSpan * 1.5) p98 + robustSpan * 0.35 else rawMax
        if (zMax - zMin < 1e-6) {
            zMin -= 1.0
            zMax += 1.0
        }

        // Reject extreme outlier spikes outside display window so quad culling cleanly opens poles
        val displaySpan = (zMax - zMin).coerceAtLeast(1e-4)
        val clampLo = zMin - displaySpan * 0.45
        val clampHi = zMax + displaySpan * 0.45
        for (idx in zs.indices) {
            val v = zs[idx]
            if (v.isFinite() && (v < clampLo || v > clampHi)) {
                zs[idx] = Double.NaN
            }
        }

        // Skip quads spanning vertical asymptote jumps (e.g. tan(x), 1/(x-y))
        val jumpThreshold = displaySpan * 0.68

        // Build smooth domain-boundary triangles for partially-valid cells (e.g. circular rim of sqrt(16 - x^2 - y^2))
        val boundaryTris = extractBoundaryTriangles(
            n = n,
            xs = xs,
            ys = ys,
            zs = zs,
            ast = ast,
            angleMode = angleMode,
            params = mergedParams,
            clampLo = clampLo,
            clampHi = clampHi,
            jumpThreshold = jumpThreshold
        )

        return Surface3DGrid(
            n = n,
            bound = bound,
            xs = xs,
            ys = ys,
            zs = zs,
            zMin = zMin,
            zMax = zMax,
            rawMin = rawMin,
            rawMax = rawMax,
            jumpThreshold = jumpThreshold,
            detectedParams = detectedParams,
            boundaryTris = boundaryTris
        )
    }

    private fun extractBoundaryTriangles(
        n: Int,
        xs: DoubleArray,
        ys: DoubleArray,
        zs: DoubleArray,
        ast: ExpressionNode,
        angleMode: AngleMode,
        params: Map<String, Double>,
        clampLo: Double,
        clampHi: Double,
        jumpThreshold: Double
    ): FloatArray {
        val out = ArrayList<Float>(512)
        val polyX = DoubleArray(8)
        val polyY = DoubleArray(8)
        val polyZ = DoubleArray(8)
        val cx = DoubleArray(4)
        val cy = DoubleArray(4)
        val cz = DoubleArray(4)
        val cv = BooleanArray(4)

        fun evalValid(x: Double, y: Double): Double {
            val v = GraphEngine.evalImplicitFast(ast, x, y, angleMode, params = params)
            return if (v.isFinite() && v in clampLo..clampHi) v else Double.NaN
        }

        fun bisectEdge(vx: Double, vy: Double, vz: Double, ix: Double, iy: Double): Triple<Double, Double, Double> {
            var gx = vx; var gy = vy; var gz = vz
            var bx = ix; var by = iy
            repeat(8) {
                val mx = (gx + bx) * 0.5
                val my = (gy + by) * 0.5
                val mv = evalValid(mx, my)
                if (mv.isFinite()) {
                    gx = mx; gy = my; gz = mv
                } else {
                    bx = mx; by = my
                }
            }
            return Triple(gx, gy, gz)
        }

        for (j in 0 until n - 1) {
            val r0 = j * n
            val r1 = (j + 1) * n
            for (i in 0 until n - 1) {
                val i00 = r0 + i
                val i10 = i00 + 1
                val i11 = r1 + i + 1
                val i01 = r1 + i
                cz[0] = zs[i00]; cz[1] = zs[i10]; cz[2] = zs[i11]; cz[3] = zs[i01]
                cv[0] = cz[0].isFinite(); cv[1] = cz[1].isFinite(); cv[2] = cz[2].isFinite(); cv[3] = cz[3].isFinite()
                val validCnt = (if (cv[0]) 1 else 0) + (if (cv[1]) 1 else 0) + (if (cv[2]) 1 else 0) + (if (cv[3]) 1 else 0)
                if (validCnt == 0 || validCnt == 4) continue

                cx[0] = xs[i]; cx[1] = xs[i + 1]; cx[2] = xs[i + 1]; cx[3] = xs[i]
                cy[0] = ys[j]; cy[1] = ys[j]; cy[2] = ys[j + 1]; cy[3] = ys[j + 1]

                var pCount = 0
                for (e in 0 until 4) {
                    val nxt = (e + 1) and 3
                    if (cv[e]) {
                        polyX[pCount] = cx[e]; polyY[pCount] = cy[e]; polyZ[pCount] = cz[e]; pCount++
                        if (!cv[nxt]) {
                            val (bx, by, bz) = bisectEdge(cx[e], cy[e], cz[e], cx[nxt], cy[nxt])
                            polyX[pCount] = bx; polyY[pCount] = by; polyZ[pCount] = bz; pCount++
                        }
                    } else if (cv[nxt]) {
                        val (bx, by, bz) = bisectEdge(cx[nxt], cy[nxt], cz[nxt], cx[e], cy[e])
                        polyX[pCount] = bx; polyY[pCount] = by; polyZ[pCount] = bz; pCount++
                    }
                }
                if (pCount < 3) continue
                var pMin = polyZ[0]
                var pMax = polyZ[0]
                for (k in 1 until pCount) {
                    if (polyZ[k] < pMin) pMin = polyZ[k]
                    if (polyZ[k] > pMax) pMax = polyZ[k]
                }
                if (pMax - pMin > jumpThreshold) continue

                for (t in 1 until pCount - 1) {
                    out += polyX[0].toFloat(); out += polyY[0].toFloat(); out += polyZ[0].toFloat()
                    out += polyX[t].toFloat(); out += polyY[t].toFloat(); out += polyZ[t].toFloat()
                    out += polyX[t + 1].toFloat(); out += polyY[t + 1].toFloat(); out += polyZ[t + 1].toFloat()
                }
            }
        }
        return FloatArray(out.size) { out[it] }
    }

    /**
     * Projects all grid vertices, computes Lambertian face lighting, culls discontinuous quads,
     * and back-to-front sorts valid quads into [scratch] with ZERO heap allocations.
     *
     * @return number of valid sorted quads in `scratch.quadOrder[0 until count]`.
     */
    fun projectAndSort(
        grid: Surface3DGrid,
        yawDeg: Float,
        pitchDeg: Float,
        zoomScale: Float,
        viewportW: Float,
        viewportH: Float,
        scratch: Surface3DRenderScratch
    ): Int {
        val n = grid.n
        val yawRad = yawDeg * (PI / 180.0)
        val pitchRad = pitchDeg * (PI / 180.0)
        val cosY = cos(yawRad).toFloat()
        val sinY = sin(yawRad).toFloat()
        val cosP = cos(pitchRad).toFloat()
        val sinP = sin(pitchRad).toFloat()

        val cx = viewportW * 0.5f
        val cy = viewportH * 0.53f
        val camDist = 5.4f
        val viewScale = min(viewportW, viewportH) * 0.34f * zoomScale
        val invBound = (1.0 / grid.bound).toFloat()
        val zSpan = grid.zSpan.toFloat()
        val zMid = ((grid.zMax + grid.zMin) * 0.5).toFloat()
        // Keep bounded surfaces (like hemispheres sqrt(16-x^2-y^2)) visually isotropic instead of stretching Z vertically
        val isotropicZScale = invBound * 1.05f
        val autoZScale = (1.15f / zSpan).coerceAtMost(0.75f)
        val zScale = if (zSpan >= grid.bound.toFloat() * 0.45f) min(autoZScale, isotropicZScale) else autoZScale

        val px = scratch.px
        val py = scratch.py
        val depth = scratch.depth
        val normZ = scratch.normZ
        val valid = scratch.valid
        val wx = scratch.wx
        val wy = scratch.wy
        val wz = scratch.wz

        for (j in 0 until n) {
            val ny = (grid.ys[j] * invBound).toFloat()
            val rowOff = j * n
            for (i in 0 until n) {
                val idx = rowOff + i
                val z = grid.zs[idx]
                if (!z.isFinite()) {
                    valid[idx] = false
                    depth[idx] = Float.NaN
                } else {
                    val nx = (grid.xs[i] * invBound).toFloat()
                    val nz = (z.toFloat() - zMid) * zScale
                    wx[idx] = nx
                    wy[idx] = ny
                    wz[idx] = nz

                    val x1 = nx * cosY + ny * sinY
                    val z1 = -nx * sinY + ny * cosY
                    val y2 = nz * cosP - z1 * sinP
                    val z2 = nz * sinP + z1 * cosP
                    val denom = (camDist - z2).coerceAtLeast(1.4f)
                    val k = viewScale * (camDist / denom)
                    px[idx] = cx + x1 * k
                    py[idx] = cy - y2 * k
                    depth[idx] = z2
                    normZ[idx] = ((z.toFloat() - grid.zMin.toFloat()) / zSpan).coerceIn(0f, 1f)
                    valid[idx] = true
                }
            }
        }

        // Normalized directional light vector (top-right-front)
        val lx = 0.42f
        val ly = -0.36f
        val lz = 0.83f
        val jumpLimit = grid.jumpThreshold

        val quadPacked = scratch.quadPacked
        val quadDepth = scratch.quadDepth
        val quadShade = scratch.quadShade
        val quadOrder = scratch.quadOrder
        var validCount = 0

        for (j in 0 until n - 1) {
            val r0 = j * n
            val r1 = (j + 1) * n
            for (i in 0 until n - 1) {
                val i00 = r0 + i
                val i10 = i00 + 1
                val i01 = r1 + i
                val i11 = i01 + 1
                if (!valid[i00] || !valid[i10] || !valid[i11] || !valid[i01]) continue

                // Cull discontinuous asymptote quads
                val z00 = grid.zs[i00]
                val z10 = grid.zs[i10]
                val z11 = grid.zs[i11]
                val z01 = grid.zs[i01]
                val qMin = min(min(z00, z10), min(z11, z01))
                val qMax = max(max(z00, z10), max(z11, z01))
                if (qMax - qMin > jumpLimit) continue

                // 3D face normal via cross product (p10 - p00) x (p01 - p00)
                val ux = wx[i10] - wx[i00]
                val uy = wy[i10] - wy[i00]
                val uz = wz[i10] - wz[i00]
                val vx = wx[i01] - wx[i00]
                val vy = wy[i01] - wy[i00]
                val vz = wz[i01] - wz[i00]
                val nrmX = uy * vz - uz * vy
                val nrmY = uz * vx - ux * vz
                val nrmZ = ux * vy - uy * vx
                val nLen = sqrt(nrmX * nrmX + nrmY * nrmY + nrmZ * nrmZ).coerceAtLeast(1e-5f)
                val dot = abs((nrmX * lx + nrmY * ly + nrmZ * lz) / nLen)
                // Ambient 0.52 + diffuse 0.48 -> vivid 3D relief without ever turning black
                val shade = (0.52f + 0.48f * dot).coerceIn(0.45f, 1.05f)

                quadPacked[validCount] = (j shl 8) or i
                quadDepth[validCount] = (depth[i00] + depth[i10] + depth[i11] + depth[i01]) * 0.25f
                quadShade[validCount] = shade
                quadOrder[validCount] = validCount
                validCount++
            }
        }

        if (validCount > 1) {
            quickSortIndices(quadOrder, quadDepth, 0, validCount - 1)
        }

        // Project and depth-sort smooth domain-boundary rim triangles into scratch
        val tris = grid.boundaryTris
        val totalTris = min(grid.boundaryTriCount, scratch.maxBoundaryTris)
        val triPx = scratch.triPx
        val triPy = scratch.triPy
        val triDepth = scratch.triDepth
        val triShade = scratch.triShade
        val triNormZ = scratch.triNormZ
        val triOrder = scratch.triOrder
        val zMinF = grid.zMin.toFloat()
        for (t in 0 until totalTris) {
            val b = t * 9
            val ax = tris[b] * invBound; val ay = tris[b + 1] * invBound; val az = (tris[b + 2] - zMid) * zScale
            val bx = tris[b + 3] * invBound; val by = tris[b + 4] * invBound; val bz = (tris[b + 5] - zMid) * zScale
            val cxw = tris[b + 6] * invBound; val cyw = tris[b + 7] * invBound; val czw = (tris[b + 8] - zMid) * zScale

            val ax1 = ax * cosY + ay * sinY; val az1 = -ax * sinY + ay * cosY; val ay2 = az * cosP - az1 * sinP; val az2 = az * sinP + az1 * cosP
            val ak = viewScale * (camDist / (camDist - az2).coerceAtLeast(1.4f))
            val bx1 = bx * cosY + by * sinY; val bz1 = -bx * sinY + by * cosY; val by2 = bz * cosP - bz1 * sinP; val bz2 = bz * sinP + bz1 * cosP
            val bk = viewScale * (camDist / (camDist - bz2).coerceAtLeast(1.4f))
            val cx1 = cxw * cosY + cyw * sinY; val cz1 = -cxw * sinY + cyw * cosY; val cy2 = czw * cosP - cz1 * sinP; val cz2 = czw * sinP + cz1 * cosP
            val ck = viewScale * (camDist / (camDist - cz2).coerceAtLeast(1.4f))

            val pBase = t * 3
            triPx[pBase] = cx + ax1 * ak; triPy[pBase] = cy - ay2 * ak
            triPx[pBase + 1] = cx + bx1 * bk; triPy[pBase + 1] = cy - by2 * bk
            triPx[pBase + 2] = cx + cx1 * ck; triPy[pBase + 2] = cy - cy2 * ck

            val ux = bx - ax; val uy = by - ay; val uz = bz - az
            val vx = cxw - ax; val vy = cyw - ay; val vz = czw - az
            val nrmX = uy * vz - uz * vy
            val nrmY = uz * vx - ux * vz
            val nrmZ = ux * vy - uy * vx
            val nLen = sqrt(nrmX * nrmX + nrmY * nrmY + nrmZ * nrmZ).coerceAtLeast(1e-5f)
            val dot = abs((nrmX * lx + nrmY * ly + nrmZ * lz) / nLen)
            triShade[t] = (0.52f + 0.48f * dot).coerceIn(0.45f, 1.05f)
            triDepth[t] = (az2 + bz2 + cz2) / 3f
            val avgRawZ = (tris[b + 2] + tris[b + 5] + tris[b + 8]) / 3f
            triNormZ[t] = ((avgRawZ - zMinF) / zSpan).coerceIn(0f, 1f)
            triOrder[t] = t
        }
        if (totalTris > 1) {
            quickSortIndices(triOrder, triDepth, 0, totalTris - 1)
        }

        scratch.lastGridRef = grid
        scratch.lastYaw = yawDeg
        scratch.lastPitch = pitchDeg
        scratch.lastZoom = zoomScale
        scratch.lastW = viewportW
        scratch.lastH = viewportH
        scratch.cachedQuadCount = validCount
        scratch.cachedTriCount = totalTris
        return validCount
    }

    /**
     * Extracts smooth horizontal level-slice segments (`z = zSlice`) across the mesh via
     * Marching Squares into `scratch.contourBuf` (6 floats per segment: x0, y0, z0, x1, y1, z1).
     *
     * @return number of segments written.
     */
    fun extractContourSegments(
        grid: Surface3DGrid,
        zSlice: Double,
        scratch: Surface3DRenderScratch
    ): Int {
        val n = grid.n
        val wx = scratch.wx
        val wy = scratch.wy
        val wz = scratch.wz
        val valid = scratch.valid
        val out = scratch.contourBuf
        val jumpLimit = grid.jumpThreshold
        var segCount = 0
        val maxSegs = out.size / 6

        // Temporary edge crossings (max 4 per quad)
        var ex0 = 0f; var ey0 = 0f; var ez0 = 0f
        var ex1 = 0f; var ey1 = 0f; var ez1 = 0f

        for (j in 0 until n - 1) {
            val r0 = j * n
            val r1 = (j + 1) * n
            for (i in 0 until n - 1) {
                if (segCount >= maxSegs) return segCount
                val i00 = r0 + i
                val i10 = i00 + 1
                val i01 = r1 + i
                val i11 = i01 + 1
                if (!valid[i00] || !valid[i10] || !valid[i11] || !valid[i01]) continue

                val z0 = grid.zs[i00]
                val z1 = grid.zs[i10]
                val z2 = grid.zs[i11]
                val z3 = grid.zs[i01]
                val qMin = min(min(z0, z1), min(z2, z3))
                val qMax = max(max(z0, z1), max(z2, z3))
                if (zSlice < qMin || zSlice > qMax || qMax - qMin > jumpLimit) continue

                var hits = 0
                fun checkEdge(a: Int, b: Int, za: Double, zb: Double) {
                    val da = za - zSlice
                    val db = zb - zSlice
                    if ((da <= 0.0 && db > 0.0) || (da >= 0.0 && db < 0.0)) {
                        val denom = zb - za
                        if (abs(denom) < 1e-12) return
                        val frac = ((zSlice - za) / denom).toFloat().coerceIn(0f, 1f)
                        val ix = wx[a] + (wx[b] - wx[a]) * frac
                        val iy = wy[a] + (wy[b] - wy[a]) * frac
                        val iz = wz[a] + (wz[b] - wz[a]) * frac
                        if (hits == 0) {
                            ex0 = ix; ey0 = iy; ez0 = iz
                        } else if (hits == 1) {
                            ex1 = ix; ey1 = iy; ez1 = iz
                        }
                        hits++
                    }
                }

                checkEdge(i00, i10, z0, z1)
                checkEdge(i10, i11, z1, z2)
                checkEdge(i11, i01, z2, z3)
                checkEdge(i01, i00, z3, z0)

                if (hits >= 2) {
                    val base = segCount * 6
                    out[base] = ex0
                    out[base + 1] = ey0
                    out[base + 2] = ez0
                    out[base + 3] = ex1
                    out[base + 4] = ey1
                    out[base + 5] = ez1
                    segCount++
                }
            }
        }
        return segCount
    }

    /** In-place iterative-friendly quicksort on primitive index arrays (0 heap allocations). */
    private fun quickSortIndices(order: IntArray, keys: FloatArray, lo: Int, hi: Int) {
        var left = lo
        var right = hi
        val pivot = keys[order[(lo + hi) ushr 1]]
        while (left <= right) {
            while (keys[order[left]] < pivot) left++
            while (keys[order[right]] > pivot) right--
            if (left <= right) {
                val tmp = order[left]
                order[left] = order[right]
                order[right] = tmp
                left++
                right--
            }
        }
        if (lo < right) quickSortIndices(order, keys, lo, right)
        if (left < hi) quickSortIndices(order, keys, left, hi)
    }
}
