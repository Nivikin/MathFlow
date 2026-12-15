package com.mathflow.app.engine

enum class ScannedMathKind {
    EXPRESSION,
    EQUATION,
    LINEAR_SYSTEM,
    INVALID
}

data class ScannedParseResult(
    val rawInput: String,
    val cleanedExpression: String,
    val kind: ScannedMathKind,
    val isValid: Boolean,
    val isGraphable: Boolean,
    val errorMessage: String? = null
)

/**
 * Интеллектуальный нормализатор и валидатор распознанных с камеры формул.
 * Исправляет типичные артефакты OCR (кириллические двойники, O/0, l/1, знаки операций,
 * пробелы в функциях, нумерацию задач вроде "1) x^2 - 5x + 6 = 0") и проверяет результат
 * через реальные движки MathFlow (ExpressionParser / EquationParser / LinearSystemSolver).
 */
object ScannedExpressionParser {

    private val KNOWN_FUNCTIONS = setOf(
        "sin", "cos", "tan", "tg", "cot", "ctg", "sec", "csc",
        "asin", "acos", "atan", "arcsin", "arccos", "arctan",
        "sinh", "cosh", "tanh", "coth", "sech", "csch",
        "ln", "log", "lg", "exp", "sqrt", "cbrt", "abs", "diff", "int", "lim", "pi"
    )

    private val SUPERSCRIPT_MAP = mapOf(
        '⁰' to '0', '¹' to '1', '²' to '2', '³' to '3', '⁴' to '4',
        '⁵' to '5', '⁶' to '6', '⁷' to '7', '⁸' to '8', '⁹' to '9',
        '⁺' to '+', '⁻' to '-'
    )

    private val SUBSCRIPT_MAP = mapOf(
        '₀' to '0', '₁' to '1', '₂' to '2', '₃' to '3', '₄' to '4',
        '₅' to '5', '₆' to '6', '₇' to '7', '₈' to '8', '₉' to '9'
    )

    private val CYRILLIC_TO_LATIN_MATH = mapOf(
        'х' to 'x', 'Х' to 'x',
        'у' to 'y', 'У' to 'y',
        'а' to 'a', 'А' to 'a',
        'в' to 'b', 'В' to 'b',
        'с' to 'c', 'С' to 'c',
        'е' to 'e', 'Е' to 'e',
        'к' to 'k', 'К' to 'k',
        'м' to 'm', 'М' to 'm',
        'н' to 'h', 'Н' to 'h',
        'р' to 'p', 'Р' to 'p',
        'т' to 't', 'Т' to 't',
        'о' to '0', 'О' to '0'
    )

    private val LEADING_PROMPT_REGEX = Regex(
        """^\s*(?:(?:решите|найти|найдите|вычислите|упростите|постройте|график|задача|пример|ответ|solve|find|evaluate|simplify)\s*:?\s*|(?:№\s*)?\d{1,3}\s*[.)]\s*|[а-яa-z]\)\s*)""",
        RegexOption.IGNORE_CASE
    )

    fun normalizeOcrText(raw: String): String {
        if (raw.isBlank()) return ""
        val lines = raw.replace("\r\n", "\n").replace('\r', '\n')
            .split('\n')
            .map { normalizeSingleLine(it) }
            .filter { it.isNotBlank() }
        return lines.joinToString("\n")
    }

    private fun normalizeSingleLine(line: String): String {
        var s = line.trim()
        if (s.isEmpty()) return ""

        // Снимаем нумерацию задач из учебника ("1) ...", "№5. ...", "Решите: ...")
        repeat(2) {
            val stripped = LEADING_PROMPT_REGEX.replaceFirst(s, "")
            if (stripped != s) s = stripped.trim()
        }

        // Убираем скобки-оформление системы уравнений в начале строки ("{ x + y = 5")
        s = s.trimStart('{', '}', '[', ']', '|', '•', '·', ' ')

        // Юникодные дроби и спецсимволы
        s = s.replace("½", "(1/2)")
            .replace("⅓", "(1/3)")
            .replace("⅔", "(2/3)")
            .replace("¼", "(1/4)")
            .replace("¾", "(3/4)")
            .replace("×", "*")
            .replace("⋅", "*")
            .replace("·", "*")
            .replace("•", "*")
            .replace("∗", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace("–", "-")
            .replace("—", "-")
            .replace("―", "-")
            .replace("==", "=")
            .replace("≈", "=")
            .replace("≤", "<=")
            .replace("≥", ">=")
            .replace("√", "sqrt")

        // Разворачиваем юникодные надстрочные ²³ -> ^2, ^3 и подстрочные ₅ -> _5
        s = expandUnicodeSuperscripts(s)
        s = expandUnicodeSubscripts(s)

        // Заменяем кириллические двойники, если строка выглядит математической (а не сплошной русский текст)
        if (!looksLikeNonMathProse(s)) {
            val sb = StringBuilder(s.length)
            for (ch in s) {
                sb.append(CYRILLIC_TO_LATIN_MATH[ch] ?: ch)
            }
            s = sb.toString()
        }

        // Запятая внутри числа -> точка (3,14 -> 3.14)
        s = Regex("""(\d),(\d)""").replace(s, "$1.$2")

        // Исправляем типичные OCR-путаницы O/0 и l/I/1 рядом с цифрами
        s = Regex("""(\d)[Oo]""").replace(s, "$1" + "0")
        s = Regex("""[Oo](\d)""").replace(s, "0$1")
        s = Regex("""(\d)[lI|]""").replace(s, "$1" + "1")
        s = Regex("""[lI|](\d)""").replace(s, "1$1")
        s = Regex("""(?<=[\s+\-*/=(^])[Oo](?=\s*[.)+\-*/=]|$)""").replace(s, "0")

        // V(x) -> sqrt(x)
        s = Regex("""(?<![a-zA-Z])V\(""").replace(s, "sqrt(")

        // Нормализуем русские/альтернативные названия функций и частые OCR-опечатки рукописного log
        s = Regex("""\b(?:loq|1og|l0g)\b""", RegexOption.IGNORE_CASE).replace(s, "log")
        s = Regex("""\btg\b""", RegexOption.IGNORE_CASE).replace(s, "tan")
        s = Regex("""\bctg\b""", RegexOption.IGNORE_CASE).replace(s, "cot")
        s = Regex("""\blg\b""", RegexOption.IGNORE_CASE).replace(s, "log")
        s = Regex("""\barcsin\b""", RegexOption.IGNORE_CASE).replace(s, "asin")
        s = Regex("""\barccos\b""", RegexOption.IGNORE_CASE).replace(s, "acos")
        s = Regex("""\barctan\b""", RegexOption.IGNORE_CASE).replace(s, "atan")

        // Логарифмы с основанием: log_5(15), log_5 15, log5 15, log 5 15 -> log(5; 15)
        s = Regex("""\blog\s*_\s*([a-zA-Z0-9]+)\s*\(([^()]+)\)""", RegexOption.IGNORE_CASE)
            .replace(s) { m -> "log(${m.groupValues[1]}; ${m.groupValues[2]})" }
        s = Regex("""\blog\s*_\s*([a-zA-Z0-9]+)\s+([a-zA-Z0-9πθ]+(?:\^[a-zA-Z0-9]+)?)""", RegexOption.IGNORE_CASE)
            .replace(s) { m -> "log(${m.groupValues[1]}; ${m.groupValues[2]})" }
        s = Regex("""\blog([0-9]+)\s*\(([^()]+)\)""", RegexOption.IGNORE_CASE)
            .replace(s) { m -> if (m.groupValues[1] == "10") "log10(${m.groupValues[2]})" else "log(${m.groupValues[1]}; ${m.groupValues[2]})" }
        s = Regex("""\blog([0-9]+)\s+([a-zA-Z0-9πθ]+(?:\^[a-zA-Z0-9]+)?)""", RegexOption.IGNORE_CASE)
            .replace(s) { m -> "log(${m.groupValues[1]}; ${m.groupValues[2]})" }
        s = Regex("""\blog\s+([0-9]+)\s+([a-zA-Z0-9πθ]+(?:\^[a-zA-Z0-9]+)?)""", RegexOption.IGNORE_CASE)
            .replace(s) { m -> "log(${m.groupValues[1]}; ${m.groupValues[2]})" }

        // sin^2(x) -> sin(x)^2 (гарантированно парсится ядром MathFlow)
        s = Regex("""\b(sin|cos|tan|cot|sec|csc|sinh|cosh|tanh)\s*\^\s*(\d+)\s*\(([^()]+)\)""", RegexOption.IGNORE_CASE)
            .replace(s) { m -> "${m.groupValues[1].lowercase()}(${m.groupValues[3]})^${m.groupValues[2]}" }

        // sin x -> sin(x), cos 2x -> cos(2x), sqrt x -> sqrt(x), ln 5 -> ln(5)
        s = Regex("""\b(sin|cos|tan|cot|sec|csc|asin|acos|atan|sinh|cosh|tanh|ln|log|exp|sqrt|cbrt|abs)\s+([a-zA-Z0-9πθ]+(?:\^[a-zA-Z0-9]+)?)""", RegexOption.IGNORE_CASE)
            .replace(s) { m -> "${m.groupValues[1].lowercase()}(${m.groupValues[2]})" }

        // sqrt5 или sqrtx -> sqrt(5), sqrt(x)
        s = Regex("""\bsqrt([a-zA-Z0-9πθ]+)""").replace(s) { m -> "sqrt(${m.groupValues[1]})" }

        // Приводим имена функций к нижнему регистру ("Sin(x)" -> "sin(x)")
        s = Regex("""\b([A-Za-z]{2,6})(?=\()""").replace(s) { m ->
            val low = m.groupValues[1].lowercase()
            if (low in KNOWN_FUNCTIONS) low else m.groupValues[1]
        }

        // Убираем хвостовой мусор из учебников ("2 + 2 = ?", "x^2 - 4 = 0.", "3x + 1 =")
        s = s.trim()
        s = s.trimEnd('?', '.', ',', ';', ' ')
        if (s.endsWith("=")) {
            s = s.dropLast(1).trim()
        }

        // Балансируем случайно незакрытые скобки
        val opens = s.count { it == '(' }
        val closes = s.count { it == ')' }
        if (opens > closes && opens - closes <= 3) {
            s += ")".repeat(opens - closes)
        }

        // Убираем лишние пробелы
        s = Regex("""\s+""").replace(s, " ").trim()
        return s
    }

    fun parseAndValidate(raw: String): ScannedParseResult {
        val cleaned = normalizeOcrText(raw)
        if (cleaned.isBlank()) {
            return ScannedParseResult(
                raw,
                "",
                ScannedMathKind.INVALID,
                isValid = false,
                isGraphable = false,
                errorMessage = EngineStrings.t("Формула не найдена", "No formula found")
            )
        }
        if (containsUnrecognizedProseWord(cleaned)) {
            return ScannedParseResult(
                raw,
                cleaned,
                ScannedMathKind.INVALID,
                isValid = false,
                isGraphable = false,
                errorMessage = EngineStrings.t(
                    ru = "Распознан обычный текст вместо математического выражения",
                    en = "Recognized plain text instead of a mathematical expression"
                )
            )
        }
        // Защита от склеивания разрозненных цифр через неявное умножение (например, "5 12 12" -> 5*12*12)
        if (Regex("""\d\s+\d""").containsMatchIn(cleaned)) {
            return ScannedParseResult(
                raw,
                cleaned,
                ScannedMathKind.INVALID,
                isValid = false,
                isGraphable = false,
                errorMessage = EngineStrings.t(
                    ru = "Пропущен знак операции между числами — проверьте формулу",
                    en = "Missing operator between numbers — please check the formula"
                )
            )
        }

        // 1. Система уравнений (2+ строк с '=')
        val lines = cleaned.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size >= 2 && lines.all { '=' in it }) {
            val allEquationsParse = lines.all { runCatching { EquationParser.parse(it) }.isSuccess }
            if (allEquationsParse) {
                return ScannedParseResult(
                    rawInput = raw,
                    cleanedExpression = lines.joinToString("\n"),
                    kind = ScannedMathKind.LINEAR_SYSTEM,
                    isValid = true,
                    isGraphable = false
                )
            }
        }

        // 2. Уравнение или графическая кривая с '='
        val singleLine = lines.joinToString(" ")
        if ('=' in singleLine) {
            val eqOk = runCatching { EquationParser.parse(singleLine) }.isSuccess
            val graphSpec = GraphEngine.compile(singleLine)
            if (eqOk || graphSpec != null) {
                return ScannedParseResult(
                    rawInput = raw,
                    cleanedExpression = singleLine,
                    kind = ScannedMathKind.EQUATION,
                    isValid = true,
                    isGraphable = graphSpec != null
                )
            }
        }

        // 3. Обычное / алгебраическое выражение
        val exprOk = runCatching { ExpressionParser(singleLine).parse() }.isSuccess
        if (exprOk) {
            val hasGraphVar = Regex("""(?<![a-zA-Z])(x|θ|theta)(?![a-zA-Z0-9])""", RegexOption.IGNORE_CASE)
                .containsMatchIn(singleLine)
            val graphable = hasGraphVar && GraphEngine.compile(singleLine) != null
            return ScannedParseResult(
                rawInput = raw,
                cleanedExpression = singleLine,
                kind = ScannedMathKind.EXPRESSION,
                isValid = true,
                isGraphable = graphable
            )
        }

        return ScannedParseResult(
            rawInput = raw,
            cleanedExpression = singleLine,
            kind = ScannedMathKind.INVALID,
            isValid = false,
            isGraphable = false,
            errorMessage = EngineStrings.t(
                ru = "Проверьте и поправьте распознанную формулу вручную",
                en = "Please review and edit the recognized formula manually"
            )
        )
    }

    private fun expandUnicodeSuperscripts(input: String): String {
        val sb = StringBuilder(input.length + 4)
        var i = 0
        while (i < input.length) {
            if (input[i] in SUPERSCRIPT_MAP) {
                val exp = StringBuilder()
                while (i < input.length && input[i] in SUPERSCRIPT_MAP) {
                    exp.append(SUPERSCRIPT_MAP[input[i]])
                    i++
                }
                sb.append('^')
                if (exp.length == 1) sb.append(exp) else sb.append('(').append(exp).append(')')
            } else {
                sb.append(input[i])
                i++
            }
        }
        return sb.toString()
    }

    private fun expandUnicodeSubscripts(input: String): String {
        val sb = StringBuilder(input.length + 4)
        var i = 0
        while (i < input.length) {
            if (input[i] in SUBSCRIPT_MAP) {
                sb.append('_')
                while (i < input.length && input[i] in SUBSCRIPT_MAP) {
                    sb.append(SUBSCRIPT_MAP[input[i]])
                    i++
                }
            } else {
                sb.append(input[i])
                i++
            }
        }
        return sb.toString()
    }

    private fun looksLikeNonMathProse(s: String): Boolean {
        val cyrillicWords = Regex("""[а-яА-ЯёЁ]{4,}""").findAll(s).count()
        val hasDigitsOrOps = s.any { it.isDigit() || it in setOf('=', '+', '-', '*', '/', '^', '√') }
        return cyrillicWords >= 2 && !hasDigitsOrOps
    }

    private fun containsUnrecognizedProseWord(s: String): Boolean {
        val words = Regex("""[a-zA-Zа-яА-ЯёЁ]{4,}""").findAll(s).map { it.value.lowercase() }.toList()
        return words.any { it !in KNOWN_FUNCTIONS && it != "theta" }
    }
}
