package com.mathflow.app.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.mathflow.app.data.AppSettings
import com.mathflow.app.data.CalculationRecord
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.AsyncCalculationExecutor
import com.mathflow.app.engine.BinaryExpression
import com.mathflow.app.engine.BinaryOperator
import com.mathflow.app.engine.ComplexExpressionEngine
import com.mathflow.app.engine.Constant
import com.mathflow.app.engine.EvaluatedPreview
import com.mathflow.app.engine.ExpressionNode
import com.mathflow.app.engine.ExpressionStatus
import com.mathflow.app.engine.ExpressionValidation
import com.mathflow.app.engine.ExpressionValidator
import com.mathflow.app.engine.FunctionRegistry
import com.mathflow.app.engine.FunctionSpec
import com.mathflow.app.engine.GroupExpression
import com.mathflow.app.engine.LocalMathEngine
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.MathResult
import com.mathflow.app.engine.MatrixExpressionEngine
import com.mathflow.app.engine.NumberLiteral
import com.mathflow.app.engine.NumericRequest
import com.mathflow.app.engine.RationalDisplay
import com.mathflow.app.engine.UnaryExpression
import com.mathflow.app.engine.UnaryOperator
import com.mathflow.app.engine.ValidatedPlan
import com.mathflow.app.engine.ValidationMode
import com.mathflow.app.engine.VectorEngine
import com.mathflow.app.input.MathFieldController
import com.mathflow.app.input.MathFieldDocument
import com.mathflow.app.input.MathFieldDocumentCodec
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.input.MathPlaceholder
import com.mathflow.app.input.MathSlotRef
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

enum class CalculatorKeyboardMode(val label: String) {
    BASIC("Основные"),
    ALGEBRA("Алгебра"),
    TRIGONOMETRY("Триг."),
    ANALYSIS("Анализ")
}

data class AlternativeChip(
    val label: String,
    val copyValue: String,
    val togglesFormat: Boolean = false,
    val preferDecimal: Boolean = false,
    val opensGraph: Boolean = false,
    val targetVariable: String? = null
)

data class CalculationInputSnapshot(
    val expression: String,
    val encodedDocument: String,
    val hasPlaceholders: Boolean,
    val angleMode: String,
    val precision: Int,
    val decimalSeparator: Char,
    val keyboardMode: CalculatorKeyboardMode,
    val lastAnswer: String?,
    val targetVariable: String? = null
)

private const val AUTO_SAVE_DELAY_MS = 800L

@Stable
class CalculatorViewModel(initialEncodedDocument: String = "") {
    private val fieldController = MathFieldController(
        initialEncodedDocument.takeIf { it.isNotEmpty() }
            ?.let(MathFieldDocumentCodec::decode)
            ?: MathFieldDocument()
    )

    var document by mutableStateOf(fieldController.document)
        private set
    var serializedExpression by mutableStateOf(MathFieldSerializer.serialize(fieldController.document))
        private set
    var encodedDocument by mutableStateOf(MathFieldDocumentCodec.encode(fieldController.document))
        private set
    var hasPlaceholders by mutableStateOf(fieldController.document.hasPlaceholders())
        private set
    var canUndo by mutableStateOf(fieldController.canUndo)
        private set
    var canRedo by mutableStateOf(fieldController.canRedo)
        private set
    var justCalculated by mutableStateOf(false)
        private set

    var keyboardMode by mutableStateOf(CalculatorKeyboardMode.BASIC)
        private set
    var angleMode by mutableStateOf("DEG")
        private set
    var precision by mutableIntStateOf(8)
        private set
    var decimalSeparator by mutableStateOf(',')
        private set
    var lastHistoryAnswer by mutableStateOf<String?>(null)
        private set

    var evaluated by mutableStateOf(emptyPreview())
        private set
    var confirmedResult by mutableStateOf("")
        private set
    var confirmedSecondary by mutableStateOf("")
        private set
    var errorMessage by mutableStateOf("")
        private set
    var showDecimalPrimary by mutableStateOf(false)
        private set
    var targetEquationVariable by mutableStateOf<String?>(null)
        private set
    var lastNumericAnswer by mutableStateOf<String?>(null)
        private set

    private var pendingRecord: CalculationRecord? = null
    private var lastSavedRecord: CalculationRecord? = null

    val effectiveLastAnswer: String?
        get() = lastNumericAnswer ?: lastHistoryAnswer

    fun updateEnvironment(settings: AppSettings, lastHistoryAnswer: String?) {
        this.angleMode = settings.angleMode
        this.precision = settings.precision
        this.decimalSeparator = settings.decimalSeparatorChar
        this.lastHistoryAnswer = lastHistoryAnswer
    }

    fun moveCursor(path: List<MathSlotRef>, offset: Int) {
        syncCursorOnly(fieldController.moveTo(path, offset))
    }

    fun moveLeft() {
        syncCursorOnly(fieldController.moveLeft())
    }

    fun moveRight() {
        syncCursorOnly(fieldController.moveRight())
    }

    fun clearAll() {
        lastSavedRecord = null
        syncAfterMutation(fieldController.mutate { MathFieldDocument() })
    }

    fun undo() {
        syncAfterMutation(fieldController.undo())
    }

    fun redo() {
        syncAfterMutation(fieldController.redo())
    }

    fun mutate(transform: (MathFieldDocument) -> MathFieldDocument) {
        syncAfterMutation(fieldController.mutate(transform = transform))
    }

    fun applyInputAfterEquals(isBinaryOperator: Boolean, transform: (MathFieldDocument) -> MathFieldDocument) {
        if (justCalculated) {
            justCalculated = false
            if (isBinaryOperator && effectiveLastAnswer != null) {
                mutate { _ -> transform(MathFieldDocument().insertText("Ans")) }
                return
            }
            if (!isBinaryOperator) {
                mutate { _ -> transform(MathFieldDocument()) }
                return
            }
        }
        mutate(transform)
    }

    fun applyBinaryOperatorInput(transform: (MathFieldDocument) -> MathFieldDocument) {
        if (justCalculated) {
            justCalculated = false
            if (effectiveLastAnswer != null) {
                mutate { _ -> transform(MathFieldDocument().insertText("Ans")) }
            }
            return
        }
        if (document.root.children.none { it !is MathPlaceholder }) {
            if (effectiveLastAnswer != null) {
                mutate { _ -> transform(MathFieldDocument().insertText("Ans")) }
            }
            return
        }
        val activeEmpty = document.currentSequence().children.none { it !is MathPlaceholder }
        if (activeEmpty && document.cursor.offset == 0) {
            return
        }
        mutate(transform)
    }

    fun selectMode(mode: CalculatorKeyboardMode) {
        keyboardMode = mode
        confirmedResult = ""
        confirmedSecondary = ""
        errorMessage = ""
        justCalculated = false
        showDecimalPrimary = prefersDecimalByDefault(document, serializedExpression)
    }

    fun selectDecimalFormat(preferDecimal: Boolean) {
        showDecimalPrimary = preferDecimal
    }

    fun selectTargetVariable(variable: String) {
        targetEquationVariable = variable
        confirmedResult = ""
        confirmedSecondary = ""
        errorMessage = ""
    }

    fun restoreFromHistory(restored: RestoredCalculation) {
        keyboardMode = if (restored.calculationType == CalculatorKeyboardMode.ALGEBRA.name) {
            CalculatorKeyboardMode.ALGEBRA
        } else {
            CalculatorKeyboardMode.BASIC
        }
        val restoredDoc = restored.encodedDocument?.let(MathFieldDocumentCodec::decode)
            ?: MathFieldSerializer.fromTextOrPlain(restored.expression)
        lastSavedRecord = null
        targetEquationVariable = null
        syncAfterMutation(fieldController.mutate { restoredDoc })
    }

    suspend fun observeAndAutoSave(onSaveCalculation: (CalculationRecord) -> Unit) {
        snapshotFlow {
            CalculationInputSnapshot(
                expression = serializedExpression,
                encodedDocument = encodedDocument,
                hasPlaceholders = hasPlaceholders,
                angleMode = angleMode,
                precision = precision,
                decimalSeparator = decimalSeparator,
                keyboardMode = keyboardMode,
                lastAnswer = effectiveLastAnswer,
                targetVariable = targetEquationVariable
            )
        }.collectLatest { snap ->
            if (snap.expression.isBlank()) {
                evaluated = emptyPreview()
                pendingRecord = null
                return@collectLatest
            }
            if (snap.hasPlaceholders) {
                evaluated = EvaluatedPreview(
                    validation = ExpressionValidation(ExpressionStatus.INCOMPLETE, "Продолжите ввод"),
                    result = null,
                    primary = "",
                    secondary = "",
                    record = null
                )
                pendingRecord = null
                return@collectLatest
            }
            val valMode = if (snap.keyboardMode == CalculatorKeyboardMode.ALGEBRA) {
                ValidationMode.ALGEBRA
            } else {
                ValidationMode.NUMERIC
            }
            val outcome = AsyncCalculationExecutor.run {
                validateAndEvaluate(
                    expression = snap.expression,
                    angleMode = snap.angleMode,
                    precision = snap.precision,
                    decimalSeparator = snap.decimalSeparator,
                    mode = snap.keyboardMode,
                    validationMode = valMode,
                    lastAnswer = snap.lastAnswer,
                    encodedDocument = snap.encodedDocument,
                    targetVariable = snap.targetVariable
                )
            }
            evaluated = outcome

            val record = outcome.record
            if (outcome.validation.canEvaluate && record != null && record != lastSavedRecord) {
                pendingRecord = record
                delay(AUTO_SAVE_DELAY_MS)
                onSaveCalculation(record)
                lastSavedRecord = record
                if (outcome.result is MathResult.ExactScalar || outcome.result is MathResult.ApproximateScalar) {
                    lastNumericAnswer = record.result
                }
                pendingRecord = null
            } else {
                pendingRecord = null
            }
        }
    }

    suspend fun performCalculate(onSaveCalculation: (CalculationRecord) -> Unit) {
        val source = serializedExpression
        if (source.isBlank()) return
        if (hasPlaceholders) {
            errorMessage = "Заполните все поля выражения"
            return
        }
        val mode = keyboardMode
        val valMode = if (mode == CalculatorKeyboardMode.ALGEBRA) ValidationMode.ALGEBRA else ValidationMode.NUMERIC
        val currentAngle = angleMode
        val currentPrecision = precision
        val currentSep = decimalSeparator
        val ans = effectiveLastAnswer
        val encoded = encodedDocument
        val targetVar = targetEquationVariable

        val outcome = AsyncCalculationExecutor.run {
            validateAndEvaluate(source, currentAngle, currentPrecision, currentSep, mode, valMode, ans, encoded, targetVar)
        }
        evaluated = outcome
        if (!outcome.validation.canEvaluate) {
            errorMessage = outcome.validation.message ?: when (outcome.validation.status) {
                ExpressionStatus.INCOMPLETE -> "Продолжите ввод"
                else -> "Проверьте выражение"
            }
            return
        }
        val record = outcome.record
        if (record == null) {
            errorMessage = outcome.result?.userMessage() ?: "Проверьте выражение"
            return
        }
        confirmedResult = record.result
        confirmedSecondary = record.decimalResult.orEmpty()
        errorMessage = ""
        pendingRecord = null
        justCalculated = true
        if (outcome.result is MathResult.ExactScalar || outcome.result is MathResult.ApproximateScalar) {
            lastNumericAnswer = record.result
        }
        if (record != lastSavedRecord) {
            onSaveCalculation(record)
            lastSavedRecord = record
        }
    }

    fun flushPendingRecord(onSaveCalculation: (CalculationRecord) -> Unit) {
        val pending = pendingRecord
        if (pending != null && pending != lastSavedRecord) {
            onSaveCalculation(pending)
            lastSavedRecord = pending
            pendingRecord = null
        }
    }

    private fun syncCursorOnly(nextDoc: MathFieldDocument) {
        document = nextDoc
        encodedDocument = MathFieldDocumentCodec.encode(nextDoc)
    }

    private fun syncAfterMutation(nextDoc: MathFieldDocument) {
        document = nextDoc
        val serialized = MathFieldSerializer.serialize(nextDoc)
        serializedExpression = serialized
        encodedDocument = MathFieldDocumentCodec.encode(nextDoc)
        hasPlaceholders = nextDoc.hasPlaceholders()
        canUndo = fieldController.canUndo
        canRedo = fieldController.canRedo
        confirmedResult = ""
        confirmedSecondary = ""
        errorMessage = ""
        justCalculated = false
        targetEquationVariable = null
        showDecimalPrimary = prefersDecimalByDefault(nextDoc, serialized)
        pendingRecord = null
    }

    private fun prefersDecimalByDefault(doc: MathFieldDocument, serialized: String): Boolean =
        ('÷' in serialized || '%' in serialized) && !doc.containsFractionOrCalculus()

    companion object {
        fun secondaryFunctionFor(name: String): String? = when (name) {
            "sin" -> "asin"
            "cos" -> "acos"
            "tan" -> "atan"
            "sqrt" -> "cbrt"
            "log" -> "log_base"
            else -> null
        }

        fun secondaryFunctionHint(name: String): String? = when (name) {
            "sin" -> "sin⁻¹"
            "cos" -> "cos⁻¹"
            "tan" -> "tan⁻¹"
            "sqrt" -> "∛"
            "log" -> "logₐ"
            else -> null
        }

        fun buildAlternativeChips(
            result: MathResult?,
            rawPrimary: String,
            rawSecondary: String,
            serializedExpression: String = "",
            decimalSeparator: Char = ',',
            activePrimaryDisplay: String = rawPrimary
        ): List<AlternativeChip> {
            val pctAllowedByExpr = '%' in serializedExpression
            val list = when (result) {
                is MathResult.ExactScalar -> {
                    val out = mutableListOf<AlternativeChip>()
                    if ('/' in result.value) {
                        val formattedFrac = MathDisplayFormatter.format(result.value, decimalSeparator)
                        out += AlternativeChip(formattedFrac, formattedFrac, togglesFormat = true, preferDecimal = false)
                        RationalDisplay.mixedFractionFor(result.value)?.let { mixed ->
                            val cleanMixed = MathDisplayFormatter.format(mixed, decimalSeparator)
                            out += AlternativeChip(cleanMixed, cleanMixed)
                        }
                        if (rawSecondary.isNotBlank()) {
                            val formattedDec = MathDisplayFormatter.format(rawSecondary, decimalSeparator)
                            out += AlternativeChip(formattedDec, formattedDec, togglesFormat = true, preferDecimal = true)
                        }
                        val numericVal = rawSecondary.replace(',', '.').toDoubleOrNull()
                        if (pctAllowedByExpr || (numericVal != null && numericVal != 0.0 && kotlin.math.abs(numericVal) <= 2.0)) {
                            MathDisplayFormatter.formatPercentage(result.value, decimalSeparator)?.let { pct ->
                                out += AlternativeChip(pct, pct)
                            }
                        }
                    }
                    out
                }
                is MathResult.ApproximateScalar -> {
                    val out = mutableListOf<AlternativeChip>()
                    if (pctAllowedByExpr || (result.value != 0.0 && kotlin.math.abs(result.value) <= 2.0)) {
                        MathDisplayFormatter.formatPercentage(result.formatted, decimalSeparator)?.let { pct ->
                            out += AlternativeChip(pct, pct)
                        }
                    }
                    out
                }
                is MathResult.Equation -> {
                    val out = mutableListOf<AlternativeChip>()
                    result.alternateVariableSolutions.forEach { (altVar, altSummary) ->
                        val formattedAlt = MathDisplayFormatter.format(altSummary, decimalSeparator)
                        out += AlternativeChip(
                            label = "Для $altVar: $formattedAlt",
                            copyValue = formattedAlt,
                            targetVariable = altVar
                        )
                    }
                    result.roots.filter { it.exactValue == null && it.approximateValue != null }.forEach { root ->
                        val approx = com.mathflow.app.engine.NumericExpressionEngine.formatApproximation(root.approximateValue!!, 4)
                        val formatted = "≈ ${MathDisplayFormatter.format(approx, decimalSeparator)}"
                        out += AlternativeChip(formatted, MathDisplayFormatter.format(approx, decimalSeparator))
                    }
                    result.domainRestrictions.forEach { odz ->
                        val fOdz = MathDisplayFormatter.format(odz, decimalSeparator)
                        out += AlternativeChip(fOdz, fOdz)
                    }
                    result.normalizedEquation?.let {
                        val clean = MathDisplayFormatter.format(it, decimalSeparator)
                        out += AlternativeChip("Норм.: $clean", clean)
                    }
                    result.factorizedForm?.let {
                        val clean = MathDisplayFormatter.format(it, decimalSeparator)
                        out += AlternativeChip("Множ.: $clean", clean)
                    }
                    result.discriminant?.let {
                        val clean = MathDisplayFormatter.format(it, decimalSeparator)
                        out += AlternativeChip("D = $clean", clean)
                    }
                    out
                }
                is MathResult.Inequality -> {
                    val out = mutableListOf<AlternativeChip>()
                    val fForm = MathDisplayFormatter.format(result.inequalityForm, decimalSeparator)
                    out += AlternativeChip(fForm, fForm)
                    result.domainRestrictions.forEach { odz ->
                        val fOdz = MathDisplayFormatter.format(odz, decimalSeparator)
                        out += AlternativeChip(fOdz, fOdz)
                    }
                    result.normalizedExpression?.let {
                        val clean = MathDisplayFormatter.format(it, decimalSeparator)
                        out += AlternativeChip("Норм.: $clean", clean)
                    }
                    out
                }
                is MathResult.LinearSystem -> {
                    val out = mutableListOf<AlternativeChip>()
                    result.parametricHint?.let { hint ->
                        val clean = MathDisplayFormatter.format(hint, decimalSeparator)
                        out += AlternativeChip(clean, clean)
                    }
                    out
                }
                is MathResult.CalculusResult -> {
                    val out = mutableListOf<AlternativeChip>()
                    val clean = MathDisplayFormatter.format(result.display, decimalSeparator)
                    out += AlternativeChip(clean, clean)
                    result.approximateValue?.let { approx ->
                        val cleanApprox = MathDisplayFormatter.format(approx, decimalSeparator)
                        out += AlternativeChip("≈ $cleanApprox", cleanApprox)
                    }
                    out
                }
                is MathResult.ComplexResult -> {
                    val alg = MathDisplayFormatter.format(result.algebraic, decimalSeparator)
                    val mod = MathDisplayFormatter.format(result.modulus, decimalSeparator)
                    val pol = MathDisplayFormatter.format(result.polar, decimalSeparator)
                    val conj = MathDisplayFormatter.format(result.conjugate, decimalSeparator)
                    val expForm = result.exponential.takeIf { it.isNotBlank() }?.let { MathDisplayFormatter.format(it, decimalSeparator) }
                    val out = mutableListOf<AlternativeChip>()
                    if (result.preferPolarPrimary) {
                        out += AlternativeChip("|z| = $mod", mod)
                        out += AlternativeChip("z̄ = $conj", conj)
                        if (expForm != null) out += AlternativeChip(expForm, expForm)
                    } else {
                        out += AlternativeChip(alg, alg, togglesFormat = true, preferDecimal = false)
                        out += AlternativeChip(pol, pol, togglesFormat = true, preferDecimal = true)
                        out += AlternativeChip("|z| = $mod", mod)
                        out += AlternativeChip("z̄ = $conj", conj)
                        if (expForm != null) out += AlternativeChip(expForm, expForm)
                    }
                    out
                }
                is MathResult.Expression -> {
                    val clean = MathDisplayFormatter.format(result.display, decimalSeparator)
                    mutableListOf(AlternativeChip(clean, clean))
                }
                is MathResult.Matrix -> {
                    val out = mutableListOf<AlternativeChip>()
                    val exactText = result.rows.formatMatrixText(decimalSeparator)
                    val decText = result.decimalRows?.formatMatrixText(decimalSeparator)
                    if (decText != null && decText != exactText) {
                        out += AlternativeChip("Дроби", exactText, togglesFormat = true, preferDecimal = false)
                        out += AlternativeChip("Десятичные", decText, togglesFormat = true, preferDecimal = true)
                    }
                    result.determinant?.let { d ->
                        val clean = MathDisplayFormatter.format(d, decimalSeparator)
                        out += AlternativeChip("det = $clean", clean)
                    }
                    result.rank?.let { r ->
                        out += AlternativeChip("rank = $r", r.toString())
                    }
                    result.trace?.let { tr ->
                        val clean = MathDisplayFormatter.format(tr, decimalSeparator)
                        out += AlternativeChip("trace = $clean", clean)
                    }
                    out
                }
                is MathResult.Vector -> {
                    val out = mutableListOf<AlternativeChip>()
                    val exactVec = "(${result.components.joinToString("; ") { MathDisplayFormatter.format(it, decimalSeparator) }})"
                    val decVec = "(${result.decimalComponents.joinToString("; ") { MathDisplayFormatter.format(it, decimalSeparator) }})"
                    if (decVec != exactVec) {
                        out += AlternativeChip("Дроби", exactVec, togglesFormat = true, preferDecimal = false)
                        out += AlternativeChip("Десятичные", decVec, togglesFormat = true, preferDecimal = true)
                    }
                    result.norm?.let { n ->
                        val cleanN = MathDisplayFormatter.format(n, decimalSeparator)
                        out += AlternativeChip("|v| = $cleanN", cleanN)
                    }
                    result.normDecimal?.takeIf { it != result.norm }?.let { nd ->
                        val cleanNd = MathDisplayFormatter.format(nd, decimalSeparator)
                        out += AlternativeChip("≈ $cleanNd", cleanNd)
                    }
                    out
                }
                else -> mutableListOf()
            }.toMutableList()

            if (canShowGraphFor(serializedExpression, result)) {
                list.add(0, AlternativeChip("График", "", opensGraph = true))
            }
            val activeNorm = normalizeChipCompare(MathDisplayFormatter.format(activePrimaryDisplay, decimalSeparator))
            return list
                .distinctBy { normalizeChipCompare(it.label) }
                .filter { chip ->
                    chip.opensGraph || normalizeChipCompare(chip.label) != activeNorm
                }
        }

        private fun normalizeChipCompare(text: String): String =
            text.trim().removePrefix("≈").replace(" ", "")

        private fun canShowGraphFor(serializedExpression: String, result: MathResult?): Boolean {
            if (serializedExpression.isBlank() || '\n' in serializedExpression) return false
            if (result is MathResult.LinearSystem || result is MathResult.ComplexResult || result is MathResult.Matrix || result is MathResult.Vector) return false
            if (result is MathResult.CalculusResult && result.operation != "diff") return false
            if (serializedExpression.any { it in setOf('<', '>', '≤', '≥') }) return false
            val imagRegex = Regex("(?<![a-zA-Z])i(?![a-zA-Z0-9])", RegexOption.IGNORE_CASE)
            if (imagRegex.containsMatchIn(serializedExpression)) return false
            if (result is MathResult.Equation && result.availableVariables.isNotEmpty()) {
                return result.availableVariables.all { it == "x" || it == "y" }
            }
            val xToken = Regex("(?<![a-zA-Z])x(?![a-zA-Z0-9])", RegexOption.IGNORE_CASE)
            return xToken.containsMatchIn(serializedExpression)
        }

        fun validateAndEvaluate(
            expression: String,
            angleMode: String,
            precision: Int = 8,
            decimalSeparator: Char = ',',
            mode: CalculatorKeyboardMode,
            validationMode: ValidationMode,
            lastAnswer: String? = null,
            encodedDocument: String? = null,
            targetVariable: String? = null
        ): EvaluatedPreview {
            val plan: ValidatedPlan = ExpressionValidator.validatePlan(
                source = expression,
                mode = validationMode,
                checkNumericDomain = false,
                hasAns = lastAnswer != null
            )
            if (!plan.validation.canEvaluate) {
                return EvaluatedPreview(plan.validation, null, "", "", null)
            }
            val result = evaluatePlan(expression, angleMode, precision, mode, plan, lastAnswer, targetVariable)
            val finalValidation = when (result) {
                is MathResult.Failure -> {
                    val isDomain = listOf("ноль", "не определ", "корень из отриц", "должен быть", "нет предыдущего результата", "не сходится")
                        .any { result.message.contains(it, ignoreCase = true) }
                    plan.validation.copy(
                        status = if (isDomain) ExpressionStatus.DOMAIN_ERROR else ExpressionStatus.INVALID_SYNTAX,
                        message = result.message
                    )
                }
                is MathResult.Undefined -> plan.validation.copy(status = ExpressionStatus.DOMAIN_ERROR, message = result.reason)
                is MathResult.Unsupported -> plan.validation.copy(status = ExpressionStatus.UNSUPPORTED, message = result.reason)
                else -> plan.validation
            }
            val echoSuppressed = finalValidation.canEvaluate && isTrivialSingleInputEcho(plan.expressionTree, result, expression)
            val record = if (finalValidation.canEvaluate && !echoSuppressed) {
                result.toCalculationRecord(expression, angleMode, precision, decimalSeparator, mode.name, encodedDocument)
            } else null
            val primary = if (echoSuppressed) "" else (record?.result ?: result.primaryDisplay().orEmpty())
            val secondary = if (echoSuppressed) "" else (record?.decimalResult ?: result.secondaryDisplay(decimalSeparator, precision).orEmpty())
            return EvaluatedPreview(
                validation = finalValidation,
                result = if (echoSuppressed) null else result,
                primary = primary,
                secondary = secondary,
                record = record
            )
        }

        private fun unwrapAstGroup(node: ExpressionNode): ExpressionNode =
            if (node is GroupExpression) unwrapAstGroup(node.expression) else node

        private fun isTrivialSingleInputEcho(
            tree: ExpressionNode?,
            result: MathResult,
            serializedExpression: String
        ): Boolean {
            if (tree == null) return false
            val unwrapped = unwrapAstGroup(tree)
            if (unwrapped is NumberLiteral) return true
            if (unwrapped is UnaryExpression &&
                (unwrapped.operator == UnaryOperator.MINUS || unwrapped.operator == UnaryOperator.PLUS) &&
                unwrapAstGroup(unwrapped.operand) is NumberLiteral
            ) return true
            if (unwrapped is Constant ||
                (unwrapped is UnaryExpression &&
                    (unwrapped.operator == UnaryOperator.MINUS || unwrapped.operator == UnaryOperator.PLUS) &&
                    unwrapAstGroup(unwrapped.operand) is Constant)
            ) {
                if (result is MathResult.Expression) return true
            }
            if (result is MathResult.Expression) {
                val normInput = MathDisplayFormatter.format(serializedExpression, '.')
                    .replace(" ", "")
                    .replace("*", "")
                val normOutput = MathDisplayFormatter.format(result.display, '.')
                    .replace(" ", "")
                    .replace("*", "")
                if (normInput.equals(normOutput, ignoreCase = true) && hasOnlySingleVariableOrMonomial(unwrapped)) {
                    return true
                }
            }
            return false
        }

        private fun hasOnlySingleVariableOrMonomial(node: ExpressionNode): Boolean = when (node) {
            is NumberLiteral, is Constant -> true
            is UnaryExpression -> node.operator != UnaryOperator.SQUARE_ROOT && hasOnlySingleVariableOrMonomial(node.operand)
            is BinaryExpression -> node.operator in setOf(BinaryOperator.MULTIPLY, BinaryOperator.POWER) &&
                hasOnlySingleVariableOrMonomial(node.left) && hasOnlySingleVariableOrMonomial(node.right)
            is GroupExpression -> hasOnlySingleVariableOrMonomial(node.expression)
            else -> false
        }

        private fun evaluatePlan(
            expression: String,
            angleMode: String,
            precision: Int,
            mode: CalculatorKeyboardMode,
            plan: ValidatedPlan,
            lastAnswer: String?,
            targetVariable: String?
        ): MathResult {
            val angle = if (angleMode == "RAD") AngleMode.RAD else AngleMode.DEG
            if (mode == CalculatorKeyboardMode.ALGEBRA) {
                if ('\n' in expression) {
                    return LocalMathEngine.solveSystemImmediate(expression)
                }
                if (expression.any { it in setOf('<', '>', '≤', '≥') }) {
                    return LocalMathEngine.solveInequalityImmediate(expression)
                }
                val left = plan.leftPolynomial
                val right = plan.rightPolynomial
                if (left != null && right != null) {
                    return LocalMathEngine.solveParsedImmediate(expression, left, right, targetVariable)
                }
                if ('=' in expression) {
                    return LocalMathEngine.solveEquationImmediate(expression, targetVariable)
                }
                val tree = plan.expressionTree
                if (tree != null) {
                    if (ComplexExpressionEngine.usesComplexSemantics(tree) ||
                        MatrixExpressionEngine.usesMatrixSemantics(tree) ||
                        VectorEngine.usesVectorSemantics(tree) ||
                        !ExpressionValidator.containsFreeVariable(tree)
                    ) {
                        return LocalMathEngine.evaluateTreeImmediate(tree, NumericRequest(expression, angle, precision, lastAnswer))
                    }
                    return LocalMathEngine.simplifyTreeImmediate(tree)
                }
                return LocalMathEngine.evaluateImmediate(NumericRequest(expression, angle, precision, lastAnswer))
            }
            val tree = plan.expressionTree
            return if (tree != null) {
                LocalMathEngine.evaluateTreeImmediate(tree, NumericRequest(expression, angle, precision, lastAnswer))
            } else {
                LocalMathEngine.evaluateImmediate(NumericRequest(expression, angle, precision, lastAnswer))
            }
        }

        private fun emptyPreview() = EvaluatedPreview(
            validation = ExpressionValidation(ExpressionStatus.EMPTY),
            result = null,
            primary = "",
            secondary = "",
            record = null
        )
    }
}

private fun MathResult.toCalculationRecord(
    expression: String,
    angleMode: String,
    precision: Int,
    decimalSeparator: Char,
    calculationType: String,
    encodedDocument: String?
): CalculationRecord? = when (this) {
    is MathResult.ExactScalar -> CalculationRecord(
        expression,
        value,
        RationalDisplay.cleanDecimalFor(value, decimalSeparator, precision),
        angleMode,
        calculationType,
        encodedDocument
    )
    is MathResult.ApproximateScalar -> CalculationRecord(expression, formatted, null, angleMode, calculationType, encodedDocument)
    is MathResult.Expression -> CalculationRecord(expression, display, null, angleMode, calculationType, encodedDocument)
    is MathResult.Equation -> {
        val details = listOfNotNull(
            normalizedEquation?.let { "Нормальная форма: $it" },
            discriminant?.let { "D = $it" },
            factorizedForm?.let { "Факторизация: $it" }
        ).plus(domainRestrictions).joinToString(" · ").ifBlank { null }
        CalculationRecord(expression, summary, details, angleMode, calculationType, encodedDocument)
    }
    is MathResult.Inequality -> CalculationRecord(
        expression,
        summary,
        listOf(inequalityForm).plus(domainRestrictions).joinToString(" · "),
        angleMode,
        calculationType,
        encodedDocument
    )
    is MathResult.LinearSystem -> CalculationRecord(
        expression,
        summary,
        parametricHint ?: "Система ${equationCount} ур.",
        angleMode,
        "ALGEBRA",
        encodedDocument
    )
    is MathResult.CalculusResult -> CalculationRecord(
        expression,
        display,
        approximateValue,
        angleMode,
        calculationType,
        encodedDocument
    )
    is MathResult.ComplexResult -> CalculationRecord(
        expression,
        if (preferPolarPrimary) polar else algebraic,
        if (preferPolarPrimary) algebraic else polar,
        angleMode,
        calculationType,
        encodedDocument
    )
    is MathResult.Matrix -> CalculationRecord(
        expression,
        rows.formatMatrixText(decimalSeparator),
        listOfNotNull(
            determinant?.let { "det = ${MathDisplayFormatter.format(it, decimalSeparator)}" },
            rank?.let { "rank = $it" },
            trace?.let { "trace = ${MathDisplayFormatter.format(it, decimalSeparator)}" }
        ).joinToString(" · ").ifBlank { null },
        angleMode,
        calculationType,
        encodedDocument
    )
    is MathResult.Vector -> CalculationRecord(
        expression,
        "(${components.joinToString("; ")})",
        norm?.let { "|v| = $it" },
        angleMode,
        calculationType,
        encodedDocument
    )
    else -> null
}

private fun List<List<String>>.formatMatrixText(decimalSeparator: Char): String =
    "[${joinToString("; ") { row -> "[${row.joinToString("; ") { MathDisplayFormatter.format(it, decimalSeparator) }}]" }}]"

private fun MathResult.primaryDisplay(): String? = when (this) {
    is MathResult.ExactScalar -> value
    is MathResult.ApproximateScalar -> formatted
    is MathResult.Expression -> display
    is MathResult.Equation -> summary
    is MathResult.Inequality -> summary
    is MathResult.LinearSystem -> summary
    is MathResult.CalculusResult -> display
    is MathResult.ComplexResult -> if (preferPolarPrimary) polar else algebraic
    is MathResult.Matrix -> rows.formatMatrixText(',')
    is MathResult.Vector -> "(${components.joinToString("; ")})"
    else -> null
}

private fun MathResult.secondaryDisplay(decimalSeparator: Char, precision: Int): String? = when (this) {
    is MathResult.ExactScalar -> RationalDisplay.cleanDecimalFor(value, decimalSeparator, precision)
    is MathResult.Equation -> listOfNotNull(
        normalizedEquation?.let { "Нормальная форма: $it" },
        discriminant?.let { "D = $it" },
        factorizedForm?.let { "Факторизация: $it" }
    ).plus(domainRestrictions).joinToString(" · ").ifBlank { null }
    is MathResult.Inequality -> listOf(inequalityForm).plus(domainRestrictions).joinToString(" · ")
    is MathResult.LinearSystem -> parametricHint
    is MathResult.CalculusResult -> approximateValue
    is MathResult.ComplexResult -> if (preferPolarPrimary) algebraic else polar
    is MathResult.Matrix -> decimalRows?.formatMatrixText(decimalSeparator)
    is MathResult.Vector -> "(${decimalComponents.joinToString("; ") { MathDisplayFormatter.format(it, decimalSeparator) }})"
    else -> null
}

private fun MathResult.userMessage(): String = when (this) {
    is MathResult.Failure -> message
    is MathResult.Undefined -> reason
    is MathResult.Unsupported -> reason
    else -> "Не удалось вычислить выражение"
}
