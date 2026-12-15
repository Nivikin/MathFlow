package com.mathflow.app.input

import java.math.BigDecimal
import java.math.RoundingMode
data class ScrubReplacementResult(
    val document: MathFieldDocument,
    val spanStart: Int,
    val spanEndExclusive: Int,
    val formattedToken: String
)

/**
 * Adjusts a numeric literal by [deltaSteps] * [multiplier], strictly preserving the original number
 * of decimal places fixed at scrub start (integers remain integers, e.g. 60 -> 61 -> 75).
 * Formats decimals using [decimalSeparator] when provided, or preserves the token's separator.
 */
fun scrubNumericToken(
    raw: String,
    deltaSteps: Int,
    multiplier: Int = 1,
    decimalSeparator: Char? = null
): String {
    val effectiveDelta = deltaSteps.toLong() * multiplier.coerceAtLeast(1).toLong()
    if (effectiveDelta == 0L) return formatScrubTokenSeparator(raw, decimalSeparator)
    val sep = decimalSeparator ?: if (',' in raw) ',' else '.'
    val usesUnicodeMinus = '−' in raw || '-' in raw
    val norm = raw.trim().replace(',', '.').replace('−', '-')
    val parsed = norm.toBigDecimalOrNull() ?: return raw
    val pointIdx = norm.indexOf('.')
    val origFracDigits = if (pointIdx >= 0) (norm.length - pointIdx - 1).coerceAtMost(8) else 0
    val unitStep = BigDecimal.ONE.movePointLeft(origFracDigits)
    val next = parsed.add(unitStep.multiply(BigDecimal.valueOf(effectiveDelta)))
    var out = next.setScale(origFracDigits, RoundingMode.HALF_UP).toPlainString()
    if (origFracDigits > 0 && sep == ',') {
        out = out.replace('.', ',')
    }
    if (out.startsWith("-") && (usesUnicodeMinus || '-' in raw || raw.trim().startsWith('−') || !raw.startsWith('-'))) {
        out = "−" + out.substring(1)
    }
    return out
}

fun formatScrubTokenSeparator(raw: String, decimalSeparator: Char?): String {
    val sep = decimalSeparator ?: return raw
    return if (sep == ',') raw.replace('.', ',') else raw.replace(',', '.')
}

/**
 * Computes natural acceleration multiplier (1, 2, 5, 10) from finger speed (dp/sec)
 * and cumulative horizontal displacement (dp) so slow adjustments step by x1 while
 * confident sweeps cover +100 smoothly without adding extra decimal places.
 */
fun computeScrubAcceleration(absVelocityDpPerSec: Float, absTotalDisplacementDp: Float): Int = when {
    absVelocityDpPerSec >= 900f || absTotalDisplacementDp >= 140f -> 10
    absVelocityDpPerSec >= 480f || absTotalDisplacementDp >= 85f -> 5
    absVelocityDpPerSec >= 220f || absTotalDisplacementDp >= 45f -> 2
    else -> 1
}
