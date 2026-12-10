package com.mathflow.app.engine

/**
 * Normalizes messy human-copied clipboard snippets into clean MathFlow expressions:
 * - `"25% от 4800"` -> `"4800*25%"`
 * - `"15% of 200"` -> `"200*15%"`
 * - unicode fractions (`½`, `¼`, `¾`, `⅓`, `⅔`) -> `(1/2)` etc.
 * - unicode math operators (`×`, `÷`, `−`, `–`, `·`), superscripts (`²`, `³`), spaces & currency symbols.
 */
object SmartPasteNormalizer {

    private val PERCENT_OF_REGEX = Regex(
        """(?i)^\s*([0-9]+(?:[.,][0-9]+)?)\s*%\s+(?:от|of)\s+(.+?)\s*$"""
    )
    private val UNICODE_FRACTIONS = mapOf(
        '½' to "(1/2)",
        '⅓' to "(1/3)",
        '⅔' to "(2/3)",
        '¼' to "(1/4)",
        '¾' to "(3/4)",
        '⅕' to "(1/5)",
        '⅖' to "(2/5)",
        '⅗' to "(3/5)",
        '⅘' to "(4/5)",
        '⅙' to "(1/6)",
        '⅚' to "(5/6)",
        '⅛' to "(1/8)",
        '⅜' to "(3/8)",
        '⅝' to "(5/8)",
        '⅞' to "(7/8)"
    )

    fun normalize(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""
        // Strip leading/trailing '=' or common currency signs pasted from invoices/chats
        s = s.removeSuffix("=").trim()
            .replace("\u202F", "")
            .replace("\u00A0", " ")
            .replace("₽", "")
            .replace("$", "")
            .replace("€", "")
            .trim()

        // "25% от 4800" / "15% of 200"
        PERCENT_OF_REGEX.matchEntire(s)?.let { m ->
            val pct = m.groupValues[1].replace(',', '.')
            val base = normalize(m.groupValues[2])
            if (base.isNotBlank()) return "($base)*$pct%"
        }

        val sb = StringBuilder(s.length + 8)
        for (ch in s) {
            val frac = UNICODE_FRACTIONS[ch]
            if (frac != null) {
                sb.append(frac)
            } else {
                sb.append(
                    when (ch) {
                        '×', '·', '•' -> '*'
                        '÷', ':' -> '/'
                        '−', '–', '—' -> '-'
                        '²' -> "^2"
                        '³' -> "^3"
                        '⁴' -> "^4"
                        '⁵' -> "^5"
                        else -> ch
                    }
                )
            }
        }
        return sb.toString()
            .replace(Regex("""(?<=\d)\s+(?=\d{3}(?:\D|$))"""), "") // remove thousands spaces "1 000 000" -> "1000000"
            .trim()
    }
}
