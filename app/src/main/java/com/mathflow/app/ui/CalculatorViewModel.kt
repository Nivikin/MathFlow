package com.mathflow.app.ui

import androidx.compose.runtime.Immutable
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
import com.mathflow.app.engine.GraphEngine
import com.mathflow.app.engine.GroupExpression
import com.mathflow.app.engine.LocalMathEngine
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.MathResult
import com.mathflow.app.engine.MatrixExpressionEngine
import com.mathflow.app.engine.NumberFormatMode
import com.mathflow.app.engine.NumberTheoryHelper
import com.mathflow.app.engine.NumberLiteral
import com.mathflow.app.engine.NumericRequest
import com.mathflow.app.engine.RationalDisplay
import com.mathflow.app.engine.UnaryExpression
import com.mathflow.app.engine.UnaryOperator
import com.mathflow.app.engine.UserVariable
import com.mathflow.app.engine.UserVariableEvaluation
import com.mathflow.app.engine.UserVariableManager
import com.mathflow.app.engine.ValidatedPlan
import com.mathflow.app.engine.ValidationMode
import com.mathflow.app.engine.VectorEngine
import com.mathflow.app.engine.solutionSteps
import com.mathflow.app.input.MathFieldController
import com.mathflow.app.input.MathFieldDocument
import com.mathflow.app.input.MathFieldDocumentCodec
import com.mathflow.app.input.MathFieldSerializer
import com.mathflow.app.input.MathPlaceholder
import com.mathflow.app.input.MathSlotRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CalculatorKeyboardMode(val label: String) {
    BASIC("Основные"),
    ALGEBRA("Алгебра"),
    TRIGONOMETRY("Триг."),
    ANALYSIS("Анализ")
}

@Immutable
data class AlternativeChip(
    val label: String,
    val copyValue: String,
    val togglesFormat: Boolean = false,
    val preferDecimal: Boolean = false,
    val togglesEng: Boolean = false,
    val opensGraph: Boolean = false,
    val opensSteps: Boolean = false,
    val evaluateComplexRealRoot: Boolean = false,
    val targetVariable: String? = null,
    val saveVariable: UserVariable? = null
)

@Immutable
data class CalculationInputSnapshot(
    val expression: String,
    val encodedDocument: String,
    val hasPlaceholders: Boolean,
    val angleMode: String,
    val numberFormatMode: String = "NORM",
    val implicitMultHigherPrecedence: Boolean = false,
    val precision: Int,
    val decimalSeparator: Char,
    val keyboardMode: CalculatorKeyboardMode,
    val lastAnswer: String?,
    val targetVariable: String? = null,
    val userVariables: Map<String, UserVariable> = emptyMap(),
    val isScrubbing: Boolean = false,
    val suppressHistorySave: Boolean = false
)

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
    var numberFormatMode by mutableStateOf("NORM")
        private set
    var implicitMultHigherPrecedence by mutableStateOf(false)
        private set
    var memoryValue by mutableStateOf("")
        private set
    var precision by mutableIntStateOf(8)
        private set
    var decimalSeparator by mutableStateOf(',')
        private set
    var lastHistoryAnswer by mutableStateOf<String?>(null)
        private set

    var evaluated by mutableStateOf(emptyPreview())
        private set
    var alternativeChips by mutableStateOf<List<AlternativeChip>>(emptyList())
        private set
    var engDisplayRaw by mutableStateOf<String?>(null)
        private set
    var confirmedResult by mutableStateOf("")
        private set
    var confirmedSecondary by mutableStateOf("")
        private set
    var errorMessage by mutableStateOf("")
        private set
    var showDecimalPrimary by mutableStateOf(false)
        private set
    var showEngPrimary by mutableStateOf(false)
        private set
    var targetEquationVariable by mutableStateOf<String?>(null)
        private set
    var lastNumericAnswer by mutableStateOf<String?>(null)
        private set
    var userVariables by mutableStateOf<Map<String, UserVariable>>(emptyMap())
        private set
    var isScrubbing by mutableStateOf(false)
        private set
    var suppressHistorySave by mutableStateOf(false)
        private set

    private var scrubBeforeDocument: MathFieldDocument? = null
    private var pendingRecord: CalculationRecord? = null
    private var lastSavedRecord: CalculationRecord? = null
    private var lastBinaryRepeatTail: Pair<String, String>? = null
    var repeatEqualsEnabled by mutableStateOf(true)
        private set

    val effectiveLastAnswer: String?
        get() = lastNumericAnswer ?: lastHistoryAnswer

    fun updateEnvironment(
        settings: AppSettings,
        lastHistoryAnswer: String?,
        userVariables: Map<String, UserVariable> = emptyMap()
    ) {
        this.angleMode = settings.angleMode
        this.numberFormatMode = settings.numberFormatMode
        this.implicitMultHigherPrecedence = settings.implicitMultHigherPrecedence
        this.memoryValue = settings.memoryValue
        this.precision = settings.precision
        this.decimalSeparator = settings.decimalSeparatorChar
        this.repeatEqualsEnabled = settings.repeatEqualsEnabled
        this.lastHistoryAnswer = lastHistoryAnswer
        this.userVariables = userVariables
    }

    /** Current scalar Double value from the display result (for M+ / M-). */
    private fun currentScalarValueOrNull(): Double? {
        return when (val r = evaluated.result) {
            is MathResult.ExactScalar -> parseExactRatioAsDouble(r.value)
            is MathResult.ApproximateScalar -> r.value.takeIf { it.isFinite() }
            else -> confirmedResult.takeIf { it.isNotBlank() }?.let(::parseExactRatioAsDouble)
        }
    }

    fun memoryAdd(onPersist: (String) -> Unit): Boolean {
        val cur = currentScalarValueOrNull() ?: return false
        val prev = memoryValue.replace('−', '-').replace(',', '.').toDoubleOrNull() ?: 0.0
        val next = prev + cur
        if (!next.isFinite()) return false
        val formatted = if (kotlin.math.abs(next) < 1e-12) "" else com.mathflow.app.engine.NumericExpressionEngine.formatApproximation(next, 10)
        memoryValue = formatted
        onPersist(formatted)
        return true
    }

    fun memorySubtract(onPersist: (String) -> Unit): Boolean {
        val cur = currentScalarValueOrNull() ?: return false
        val prev = memoryValue.replace('−', '-').replace(',', '.').toDoubleOrNull() ?: 0.0
        val next = prev - cur
        if (!next.isFinite()) return false
        val formatted = if (kotlin.math.abs(next) < 1e-12) "" else com.mathflow.app.engine.NumericExpressionEngine.formatApproximation(next, 10)
        memoryValue = formatted
        onPersist(formatted)
        return true
    }

    fun memoryClear(onPersist: (String) -> Unit) {
        memoryValue = ""
        onPersist("")
    }

    fun memoryRecall(): Boolean {
        val raw = memoryValue.trim()
        if (raw.isEmpty()) return false
        val localized = MathDisplayFormatter.format(raw, decimalSeparator)
        applyInputAfterEquals(isBinaryOperator = false) { it.insertText(localized) }
        return true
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
        lastBinaryRepeatTail = null
        syncAfterMutation(fieldController.mutate { MathFieldDocument() })
    }

    fun setDemoHistorySuppression(suppress: Boolean) {
        suppressHistorySave = suppress
    }

    fun loadOnboardingDemo() {
        suppressHistorySave = true
        lastSavedRecord = null
        keyboardMode = CalculatorKeyboardMode.BASIC
        syncAfterMutation(fieldController.loadFromText(OnboardingDemo.DEMO_EXPRESSION))
    }

    fun clearOnboardingDemo() {
        suppressHistorySave = false
        lastSavedRecord = null
        keyboardMode = CalculatorKeyboardMode.BASIC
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

    fun beginNumberScrub() {
        if (!isScrubbing) {
            scrubBeforeDocument = document
            isScrubbing = true
        }
    }

    fun updateNumberScrub(
        path: List<MathSlotRef>,
        spanStart: Int,
        spanEndExclusive: Int,
        newRaw: String
    ): Pair<Int, Int>? {
        val replaced = document.replaceNumberSpanForScrub(path, spanStart, spanEndExclusive, newRaw) ?: return null
        val updatedDoc = fieldController.mutate(recordUndo = false) { replaced.document }
        syncAfterMutation(updatedDoc)
        return replaced.spanStart to replaced.spanEndExclusive
    }

    fun endNumberScrub(commitUndo: Boolean = true) {
        val before = scrubBeforeDocument
        scrubBeforeDocument = null
        isScrubbing = false
        if (commitUndo && before != null) {
            fieldController.pushUndoCheckpoint(before)
            canUndo = fieldController.canUndo
            canRedo = fieldController.canRedo
        }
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
        showEngPrimary = false
    }

    fun selectDecimalFormat(preferDecimal: Boolean) {
        showDecimalPrimary = preferDecimal
        showEngPrimary = false
    }

    fun selectEngFormat(enable: Boolean) {
        showEngPrimary = enable
    }

    fun applyComplexRealRoot() {
        val source = serializedExpression
        if (source.isBlank()) return
        val angle = if (angleMode == "RAD") AngleMode.RAD else AngleMode.DEG
        val res = LocalMathEngine.evaluateComplexExpression(
            expression = source,
            angleMode = angle,
            precision = precision,
            userVariables = userVariables,
            lastAnswer = effectiveLastAnswer
        ) ?: return
        val encodedNow = MathFieldDocumentCodec.encode(document)
        encodedDocument = encodedNow
        val record = res.toCalculationRecord(source, angleMode, precision, decimalSeparator, keyboardMode.name, encodedNow)
        val primary = record?.result ?: res.primaryDisplay().orEmpty()
        val secondary = record?.decimalResult ?: res.secondaryDisplay(decimalSeparator, precision).orEmpty()
        evaluated = EvaluatedPreview(
            validation = ExpressionValidation(ExpressionStatus.VALID_EXPRESSION),
            result = res,
            primary = primary,
            secondary = secondary,
            record = record
        )
        confirmedResult = primary
        confirmedSecondary = secondary
        errorMessage = ""
        pendingRecord = null
        justCalculated = true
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

    private data class ChipsInputSnapshot(
        val evaluated: EvaluatedPreview,
        val confirmedResult: String,
        val confirmedSecondary: String,
        val errorMessage: String,
        val showDecimalPrimary: Boolean,
        val showEngPrimary: Boolean,
        val serializedExpression: String,
        val decimalSeparator: Char,
        val userVariables: Map<String, UserVariable>,
        val angleMode: String,
        val precision: Int,
        val lastAnswer: String?
    )

    suspend fun observeAndAutoSave(
        @Suppress("UNUSED_PARAMETER") onSaveCalculation: (CalculationRecord) -> Unit = {}
    ) = coroutineScope {
        // Debounce expensive MathFieldDocumentCodec serialization off cursor moves & rapid typing
        launch {
            snapshotFlow { document }.collectLatest { doc ->
                delay(250L)
                val encoded = withContext(Dispatchers.Default) {
                    MathFieldDocumentCodec.encode(doc)
                }
                encodedDocument = encoded
            }
        }

        // Compute alternative chips (including prime factorization, variable eval, complex fallback) off Main Thread
        launch {
            snapshotFlow {
                ChipsInputSnapshot(
                    evaluated = evaluated,
                    confirmedResult = confirmedResult,
                    confirmedSecondary = confirmedSecondary,
                    errorMessage = errorMessage,
                    showDecimalPrimary = showDecimalPrimary,
                    showEngPrimary = showEngPrimary,
                    serializedExpression = serializedExpression,
                    decimalSeparator = decimalSeparator,
                    userVariables = userVariables,
                    angleMode = angleMode,
                    precision = precision,
                    lastAnswer = effectiveLastAnswer
                )
            }.collectLatest { snap ->
                val rawPrimary = snap.confirmedResult.ifBlank { snap.evaluated.primary }
                val rawSecondary = snap.confirmedSecondary.ifBlank { snap.evaluated.secondary }
                val hasResult = rawPrimary.isNotBlank() && snap.errorMessage.isBlank()
                val (eng, computedChips) = withContext(Dispatchers.Default) {
                    val engText = if (!hasResult) null else formatEngineeringForResult(snap.evaluated.result, snap.decimalSeparator)
                    val activeDisplayRaw = when {
                        hasResult && snap.showEngPrimary && !engText.isNullOrBlank() -> engText
                        hasResult && snap.showDecimalPrimary && rawSecondary.isNotBlank() -> rawSecondary
                        else -> rawPrimary
                    }
                    val list = if (!hasResult) {
                        buildErrorAlternativeChips(
                            serializedExpression = snap.serializedExpression,
                            validation = snap.evaluated.validation,
                            angleMode = snap.angleMode,
                            precision = snap.precision,
                            decimalSeparator = snap.decimalSeparator,
                            userVariables = snap.userVariables,
                            lastAnswer = snap.lastAnswer
                        )
                    } else {
                        buildAlternativeChips(
                            result = snap.evaluated.result,
                            rawPrimary = rawPrimary,
                            rawSecondary = rawSecondary,
                            serializedExpression = snap.serializedExpression,
                            decimalSeparator = snap.decimalSeparator,
                            activePrimaryDisplay = activeDisplayRaw,
                            userVariables = snap.userVariables,
                            angleMode = snap.angleMode,
                            precision = snap.precision,
                            lastAnswer = snap.lastAnswer,
                            showEngPrimary = snap.showEngPrimary
                        )
                    }
                    engText to list
                }
                engDisplayRaw = eng
                alternativeChips = computedChips
            }
        }

        snapshotFlow {
            CalculationInputSnapshot(
                expression = serializedExpression,
                encodedDocument = "",
                hasPlaceholders = hasPlaceholders,
                angleMode = angleMode,
                numberFormatMode = numberFormatMode,
                implicitMultHigherPrecedence = implicitMultHigherPrecedence,
                precision = precision,
                decimalSeparator = decimalSeparator,
                keyboardMode = keyboardMode,
                lastAnswer = effectiveLastAnswer,
                targetVariable = targetEquationVariable,
                userVariables = userVariables,
                isScrubbing = isScrubbing,
                suppressHistorySave = suppressHistorySave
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
            if (!LocalMathEngine.isWarmedUp) {
                withContext(Dispatchers.Default) {
                    LocalMathEngine.ensureWarmedUp()
                }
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
                    encodedDocument = null,
                    targetVariable = snap.targetVariable,
                    userVariables = snap.userVariables,
                    numberFormatMode = snap.numberFormatMode,
                    implicitMultHigherPrecedence = snap.implicitMultHigherPrecedence
                )
            }
            evaluated = outcome
            // Never auto-save intermediate typing/scrubbing/mode toggles into Room; only '=' commits history.
            pendingRecord = null
        }
    }

    suspend fun performCalculate(onSaveCalculation: (CalculationRecord) -> Unit) {
        if (justCalculated && repeatEqualsEnabled && keyboardMode != CalculatorKeyboardMode.ALGEBRA) {
            val tail = lastBinaryRepeatTail
            if (tail != null && effectiveLastAnswer != null) {
                val (opSym, rhsText) = tail
                val chained = fieldController.mutate {
                    MathFieldDocument().insertText("Ans").insertText(opSym).insertText(rhsText)
                }
                syncAfterMutation(chained)
                lastBinaryRepeatTail = tail
            }
        }
        var source = serializedExpression
        if (source.isBlank()) return
        if (hasPlaceholders) {
            errorMessage = "Заполните все поля выражения"
            return
        }
        val openBalance = ExpressionValidator.parenthesisBalance(source)
        if (openBalance > 0) {
            val closedDoc = fieldController.mutate { it.closeUnclosedParentheses() }
            if (closedDoc != document) {
                syncAfterMutation(closedDoc)
                source = serializedExpression
            } else {
                val fixedText = ExpressionValidator.autoCloseParentheses(source)
                if (fixedText != source) {
                    syncAfterMutation(fieldController.loadFromText(fixedText))
                    source = serializedExpression
                }
            }
        }
        val mode = keyboardMode
        val valMode = if (mode == CalculatorKeyboardMode.ALGEBRA) ValidationMode.ALGEBRA else ValidationMode.NUMERIC
        val currentAngle = angleMode
        val currentFormatMode = numberFormatMode
        val currentImplicitPrec = implicitMultHigherPrecedence
        val currentPrecision = precision
        val currentSep = decimalSeparator
        val ans = effectiveLastAnswer
        val encoded = withContext(Dispatchers.Default) { MathFieldDocumentCodec.encode(document) }
        encodedDocument = encoded
        val targetVar = targetEquationVariable
        val varsSnapshot = userVariables

        if (!LocalMathEngine.isWarmedUp) {
            withContext(Dispatchers.Default) {
                LocalMathEngine.ensureWarmedUp()
            }
        }
        val outcome = AsyncCalculationExecutor.run {
            validateAndEvaluate(
                expression = source,
                angleMode = currentAngle,
                precision = currentPrecision,
                decimalSeparator = currentSep,
                mode = mode,
                validationMode = valMode,
                lastAnswer = ans,
                encodedDocument = encoded,
                targetVariable = targetVar,
                userVariables = varsSnapshot,
                numberFormatMode = currentFormatMode,
                implicitMultHigherPrecedence = currentImplicitPrec
            )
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
            if (!outcome.validation.canEvaluate) {
                errorMessage = outcome.result?.userMessage() ?: "Проверьте выражение"
            }
            return
        }
        confirmedResult = record.result
        confirmedSecondary = record.decimalResult.orEmpty()
        errorMessage = ""
        pendingRecord = null
        justCalculated = true
        if (outcome.result is MathResult.ExactScalar) {
            lastNumericAnswer = outcome.result.value
            lastBinaryRepeatTail = extractTrailingBinaryOperation(source)
        } else if (outcome.result is MathResult.ApproximateScalar) {
            lastNumericAnswer = record.result
            lastBinaryRepeatTail = extractTrailingBinaryOperation(source)
        } else {
            lastBinaryRepeatTail = null
        }
        if (!suppressHistorySave && !isScrubbing) {
            onSaveCalculation(record)
            lastSavedRecord = record
        }
    }

    fun flushPendingRecord(@Suppress("UNUSED_PARAMETER") onSaveCalculation: (CalculationRecord) -> Unit) {
        pendingRecord = null
    }

    fun flushEncodedDocumentNow() {
        encodedDocument = MathFieldDocumentCodec.encode(document)
    }

    private fun syncCursorOnly(nextDoc: MathFieldDocument) {
        document = nextDoc
    }

    private fun syncAfterMutation(nextDoc: MathFieldDocument) {
        document = nextDoc
        val serialized = MathFieldSerializer.serialize(nextDoc)
        serializedExpression = serialized
        hasPlaceholders = nextDoc.hasPlaceholders()
        canUndo = fieldController.canUndo
        canRedo = fieldController.canRedo
        confirmedResult = ""
        confirmedSecondary = ""
        errorMessage = ""
        justCalculated = false
        targetEquationVariable = null
        showDecimalPrimary = prefersDecimalByDefault(nextDoc, serialized)
        showEngPrimary = false
        pendingRecord = null
    }

    private fun prefersDecimalByDefault(doc: MathFieldDocument, serialized: String): Boolean =
        ('%' in serialized || ('÷' in serialized && !CONTAINS_TRIG_REGEX.containsMatchIn(serialized))) &&
            !doc.containsFractionOrCalculus()

    companion object {
        private val CONTAINS_TRIG_REGEX = Regex("\\b(sin|cos|tan|cot|asin|acos|atan)\\b", RegexOption.IGNORE_CASE)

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
            activePrimaryDisplay: String = rawPrimary,
            userVariables: Map<String, UserVariable> = emptyMap(),
            angleMode: String = "DEG",
            precision: Int = 8,
            lastAnswer: String? = null,
            showEngPrimary: Boolean = false
        ): List<AlternativeChip> {
            val pctAllowedByExpr = '%' in serializedExpression
            val list = when (result) {
                is MathResult.ExactScalar -> {
                    val out = mutableListOf<AlternativeChip>()
                    val approxBd = RationalDisplay.toBigDecimalApprox(result.value)
                    val numericVal = parseExactRatioAsDouble(result.value)
                    val preferSciPrimary = RationalDisplay.shouldPreferScientificPrimary(result.value)
                    if (preferSciPrimary) {
                        val sciDisplay = RationalDisplay.scientificFor(result.value, decimalSeparator, precision)
                        if (sciDisplay != null) {
                            out += AlternativeChip(sciDisplay, sciDisplay.removePrefix("≈").trim(), togglesFormat = true, preferDecimal = false)
                        }
                        val exactFormatted = MathDisplayFormatter.format(result.value, decimalSeparator)
                        if (exactFormatted.length <= 42) {
                            out += AlternativeChip("Точно: $exactFormatted", exactFormatted, togglesFormat = true, preferDecimal = true)
                        } else {
                            out += AlternativeChip("Копировать точно (${result.value.length} симв.)", exactFormatted)
                        }
                    } else if ('/' in result.value) {
                        val formattedFrac = MathDisplayFormatter.format(result.value, decimalSeparator)
                        out += AlternativeChip(formattedFrac, formattedFrac, togglesFormat = true, preferDecimal = false)
                        RationalDisplay.mixedFractionFor(result.value)?.let { mixed ->
                            val cleanMixed = MathDisplayFormatter.format(mixed, decimalSeparator)
                            out += AlternativeChip(cleanMixed, cleanMixed)
                        }
                        if (rawSecondary.isNotBlank()) {
                            val formattedDec = MathDisplayFormatter.format(rawSecondary, decimalSeparator)
                            out += AlternativeChip(formattedDec, formattedDec, togglesFormat = true, preferDecimal = true)
                            if ('(' in rawSecondary) {
                                RationalDisplay.roundedDecimalFor(result.value, decimalSeparator)?.let { rounded ->
                                    val cleanRounded = MathDisplayFormatter.format(rounded, decimalSeparator)
                                    out += AlternativeChip(cleanRounded, cleanRounded)
                                }
                            }
                        }
                        if (pctAllowedByExpr || (numericVal != null && numericVal != 0.0 && kotlin.math.abs(numericVal) <= 2.0)) {
                            MathDisplayFormatter.formatPercentage(result.value, decimalSeparator)?.let { pct ->
                                out += AlternativeChip(pct, pct)
                            }
                        }
                    }
                    if (approxBd != null) {
                        MathDisplayFormatter.formatEngineeringSi(approxBd, decimalSeparator)?.let { eng ->
                            out += AlternativeChip(
                                label = if (showEngPrimary) "Обычн." else "ENG · $eng",
                                copyValue = eng,
                                togglesEng = true
                            )
                        }
                    }
                    // Smart integer chips: prime factorization + HEX / BIN for clean integer results
                    val rawInt = result.value.trim().replace('−', '-').toLongOrNull()
                    if (rawInt != null && kotlin.math.abs(rawInt) in 2L..1_000_000_000_000L) {
                        val factors = NumberTheoryHelper.primeFactorizationDisplay(rawInt)
                        if (factors != null) {
                            out += AlternativeChip("Множ.: $factors", factors)
                        } else if (rawInt > 1L && rawInt <= 1_000_000L && NumberTheoryHelper.isPrime(rawInt)) {
                            out += AlternativeChip("Простое число", rawInt.toString())
                        }
                        if (kotlin.math.abs(rawInt) in 10L..1_000_000_000L) {
                            val hex = NumberTheoryHelper.formatBase(rawInt, 16)
                            out += AlternativeChip("HEX $hex", hex)
                        }
                        if (rawInt in 2L..4095L) {
                            val bin = NumberTheoryHelper.formatBase(rawInt, 2)
                            out += AlternativeChip("BIN $bin", bin)
                        }
                    }
                    out
                }
                is MathResult.ApproximateScalar -> {
                    val out = mutableListOf<AlternativeChip>()
                    val exact = result.exactDisplay
                    if (exact != null) {
                        val cleanExact = MathDisplayFormatter.format(exact, decimalSeparator)
                        val rawApprox = MathDisplayFormatter.format(
                            if (result.isExactDecimal) result.formatted else "≈ ${result.formatted}",
                            decimalSeparator
                        )
                        if (rawApprox != cleanExact) {
                            out += AlternativeChip(cleanExact, cleanExact, togglesFormat = true, preferDecimal = false)
                            out += AlternativeChip(rawApprox, rawApprox.removePrefix("≈").trim(), togglesFormat = true, preferDecimal = true)
                        }
                    }
                    if (pctAllowedByExpr || (result.value != 0.0 && kotlin.math.abs(result.value) <= 2.0)) {
                        MathDisplayFormatter.formatPercentage(result.formatted, decimalSeparator)?.let { pct ->
                            out += AlternativeChip(pct, pct)
                        }
                    }
                    MathDisplayFormatter.formatEngineeringSi(result.value, decimalSeparator)?.let { eng ->
                        out += AlternativeChip(
                            label = if (showEngPrimary) "Обычн." else "ENG · $eng",
                            copyValue = eng,
                            togglesEng = true
                        )
                    }
                    if (angleMode == "DEG" && result.value.isFinite() && result.value != 0.0 && kotlin.math.abs(result.value) <= 36000.0 && result.value % 1.0 != 0.0) {
                        MathDisplayFormatter.formatDms(result.value, decimalSeparator)?.let { dms ->
                            out += AlternativeChip("DMS · $dms", dms)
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

            val stepsList = result?.solutionSteps().orEmpty()
            var insertIdx = 0
            UserVariableManager.parseAssignmentCandidate(serializedExpression)?.let { (varName, rhsText) ->
                val engineAngle = AngleMode.fromCode(angleMode)
                val varEval = UserVariableManager.evaluateDefinition(
                    name = varName,
                    expression = rhsText,
                    existingVariables = userVariables,
                    angleMode = engineAngle,
                    precision = precision,
                    lastAnswer = lastAnswer
                )
                if (varEval is UserVariableEvaluation.Valid) {
                    val existing = UserVariableManager.resolve(userVariables, varName)
                    if (existing?.expression != rhsText || existing.name != varName) {
                        val cleanVal = MathDisplayFormatter.format(varEval.displayValue, decimalSeparator)
                        list.add(
                            insertIdx++,
                            AlternativeChip(
                                label = "Запомнить $varName = $cleanVal",
                                copyValue = "",
                                saveVariable = UserVariable(
                                    name = varName,
                                    expression = rhsText,
                                    displayValue = varEval.displayValue,
                                    isComplex = varEval.isComplex
                                )
                            )
                        )
                    }
                }
            }
            if (stepsList.size >= 2) {
                list.add(insertIdx++, AlternativeChip("Ход решения (${stepsList.size})", "", opensSteps = true))
            }
            if (canShowGraphFor(serializedExpression, result)) {
                list.add(insertIdx, AlternativeChip("График", "", opensGraph = true))
            }
            val activeNorm = normalizeChipCompare(MathDisplayFormatter.format(activePrimaryDisplay, decimalSeparator))
            return list
                .distinctBy { normalizeChipCompare(it.label) }
                .filter { chip ->
                    chip.opensGraph || chip.opensSteps || chip.togglesEng || chip.saveVariable != null || normalizeChipCompare(chip.label) != activeNorm
                }
        }

        fun formatEngineeringForResult(result: MathResult?, decimalSeparator: Char): String? = when (result) {
            is MathResult.ExactScalar -> RationalDisplay.toBigDecimalApprox(result.value)?.let {
                MathDisplayFormatter.formatEngineeringSi(it, decimalSeparator)
            }
            is MathResult.ApproximateScalar -> MathDisplayFormatter.formatEngineeringSi(result.value, decimalSeparator)
            else -> null
        }

        fun buildErrorAlternativeChips(
            serializedExpression: String,
            validation: ExpressionValidation,
            angleMode: String,
            precision: Int,
            decimalSeparator: Char,
            userVariables: Map<String, UserVariable> = emptyMap(),
            lastAnswer: String? = null
        ): List<AlternativeChip> {
            if (validation.status != ExpressionStatus.DOMAIN_ERROR) return emptyList()
            val msg = validation.message.orEmpty()
            if (!msg.contains("вещественного корня", ignoreCase = true) &&
                !msg.contains("корень из отриц", ignoreCase = true)
            ) return emptyList()
            val angle = AngleMode.fromCode(angleMode)
            val res = LocalMathEngine.evaluateComplexExpression(
                expression = serializedExpression,
                angleMode = angle,
                precision = precision,
                userVariables = userVariables,
                lastAnswer = lastAnswer
            ) ?: return emptyList()
            val primaryRaw = res.primaryDisplay().orEmpty()
            if (primaryRaw.isBlank()) return emptyList()
            val formatted = MathDisplayFormatter.format(primaryRaw, decimalSeparator)
            return listOf(
                AlternativeChip(
                    label = "Посчитать с i → $formatted",
                    copyValue = formatted,
                    evaluateComplexRealRoot = true
                )
            )
        }

        private fun normalizeChipCompare(text: String): String =
            text.trim().removePrefix("≈").replace(" ", "")

        private fun parseExactRatioAsDouble(text: String): Double? {
            val parts = text.trim().replace('−', '-').split('/')
            return when (parts.size) {
                1 -> parts[0].replace(',', '.').toDoubleOrNull()
                2 -> {
                    val n = parts[0].trim().toDoubleOrNull() ?: return null
                    val d = parts[1].trim().toDoubleOrNull()?.takeIf { it != 0.0 } ?: return null
                    n / d
                }
                else -> null
            }
        }

        internal fun canShowGraphFor(serializedExpression: String, result: MathResult?): Boolean {
            if (serializedExpression.isBlank() || '\n' in serializedExpression) return false
            if (result is MathResult.LinearSystem || result is MathResult.ComplexResult || result is MathResult.Matrix || result is MathResult.Vector) return false
            if (result is MathResult.CalculusResult && result.operation != "diff") return false
            if (serializedExpression.any { it in setOf('<', '>', '≤', '≥') }) return false
            val imagRegex = Regex("(?<![a-zA-Z])i(?![a-zA-Z0-9])", RegexOption.IGNORE_CASE)
            if (imagRegex.containsMatchIn(serializedExpression)) return false
            if (result is MathResult.Equation && result.availableVariables.isNotEmpty()) {
                val allowed = setOf("x", "y", "r", "θ", "theta", "t")
                return result.availableVariables.all { it.lowercase() in allowed }
            }
            val graphVarToken = Regex("(?<![a-zA-Z])(x|theta|θ)(?![a-zA-Z0-9])", RegexOption.IGNORE_CASE)
            if (graphVarToken.containsMatchIn(serializedExpression)) return true
            if (';' in serializedExpression && GraphEngine.compile(serializedExpression) != null) return true
            return false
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
            targetVariable: String? = null,
            userVariables: Map<String, UserVariable> = emptyMap(),
            numberFormatMode: String = "NORM",
            implicitMultHigherPrecedence: Boolean = false
        ): EvaluatedPreview {
            val plan: ValidatedPlan = ExpressionValidator.validatePlan(
                source = expression,
                mode = validationMode,
                checkNumericDomain = false,
                hasAns = lastAnswer != null,
                userVariables = userVariables,
                implicitMultHigherPrecedence = implicitMultHigherPrecedence
            )
            if (!plan.validation.canEvaluate) {
                return EvaluatedPreview(plan.validation, null, "", "", null)
            }
            val result = evaluatePlan(
                expression = expression,
                angleMode = angleMode,
                precision = precision,
                mode = mode,
                plan = plan,
                lastAnswer = lastAnswer,
                targetVariable = targetVariable,
                userVariables = userVariables,
                numberFormatMode = numberFormatMode,
                implicitMultHigherPrecedence = implicitMultHigherPrecedence
            )
            val finalValidation = when (result) {
                is MathResult.Failure -> {
                    val isDomain = listOf(
                        "ноль", "не определ", "не существует", "определён только для чисел больше",
                        "нет вещественного корня", "вещественного корня", "корень из отриц",
                        "должен быть", "нет предыдущего результата", "не сходится"
                    ).any { result.message.contains(it, ignoreCase = true) }
                    plan.validation.copy(
                        status = if (isDomain) ExpressionStatus.DOMAIN_ERROR else ExpressionStatus.INVALID_SYNTAX,
                        message = result.message,
                        errorRange = result.sourceRange ?: plan.validation.errorRange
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
            targetVariable: String?,
            userVariables: Map<String, UserVariable>,
            numberFormatMode: String = "NORM",
            implicitMultHigherPrecedence: Boolean = false
        ): MathResult {
            val angle = AngleMode.fromCode(angleMode)
            val formatMode = NumberFormatMode.fromCode(numberFormatMode)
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
                    return LocalMathEngine.solveEquationImmediate(expression, targetVariable, angle)
                }
                val tree = plan.expressionTree
                if (tree != null) {
                    if (UserVariableManager.usesComplexSemantics(tree, userVariables) ||
                        MatrixExpressionEngine.usesMatrixSemantics(tree) ||
                        VectorEngine.usesVectorSemantics(tree) ||
                        !ExpressionValidator.containsFreeVariable(tree, userVariables)
                    ) {
                        return LocalMathEngine.evaluateTreeImmediate(
                            tree,
                            NumericRequest(expression, angle, precision, lastAnswer, userVariables, formatMode, implicitMultHigherPrecedence)
                        )
                    }
                    return LocalMathEngine.simplifyTreeImmediate(tree)
                }
                return LocalMathEngine.evaluateImmediate(
                    NumericRequest(expression, angle, precision, lastAnswer, userVariables, formatMode, implicitMultHigherPrecedence)
                )
            }
            val assignment = UserVariableManager.parseAssignmentCandidate(expression)
            if (assignment != null) {
                val (lhs, rhs) = assignment
                val scopedVars = userVariables.filterKeys { !it.equals(lhs, ignoreCase = true) }
                val rhsTree = plan.expressionTree
                return if (rhsTree != null) {
                    LocalMathEngine.evaluateTreeImmediate(
                        rhsTree,
                        NumericRequest(rhs, angle, precision, lastAnswer, scopedVars, formatMode, implicitMultHigherPrecedence)
                    )
                } else {
                    LocalMathEngine.evaluateImmediate(
                        NumericRequest(rhs, angle, precision, lastAnswer, scopedVars, formatMode, implicitMultHigherPrecedence)
                    )
                }
            }
            val tree = plan.expressionTree
            return if (tree != null) {
                LocalMathEngine.evaluateTreeImmediate(
                    tree,
                    NumericRequest(expression, angle, precision, lastAnswer, userVariables, formatMode, implicitMultHigherPrecedence)
                )
            } else {
                LocalMathEngine.evaluateImmediate(
                    NumericRequest(expression, angle, precision, lastAnswer, userVariables, formatMode, implicitMultHigherPrecedence)
                )
            }
        }

        private fun extractTrailingBinaryOperation(expression: String): Pair<String, String>? {
            val tree = runCatching { com.mathflow.app.engine.ExpressionParser(expression).parse() }.getOrNull() ?: return null
            val unwrapped = unwrapAstGroup(tree) as? BinaryExpression ?: return null
            val opSym = when (unwrapped.operator) {
                BinaryOperator.ADD -> "+"
                BinaryOperator.SUBTRACT -> "−"
                BinaryOperator.MULTIPLY -> "×"
                BinaryOperator.DIVIDE -> "÷"
                BinaryOperator.POWER -> "^"
            }
            val rightRange = unwrapped.right.sourceRange
            val rhsText = if (rightRange.start in 0..expression.length && rightRange.endExclusive in rightRange.start..expression.length) {
                expression.substring(rightRange.start, rightRange.endExclusive).trim()
            } else return null
            if (rhsText.isEmpty() || rhsText.contains("ans", ignoreCase = true)) return null
            return opSym to rhsText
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
    is MathResult.ExactScalar -> {
        val sciPrimary = if (RationalDisplay.shouldPreferScientificPrimary(value)) {
            RationalDisplay.scientificFor(value, decimalSeparator, precision)
        } else null
        if (sciPrimary != null) {
            CalculationRecord(
                expression,
                sciPrimary,
                if (value.length <= 42) value else null,
                angleMode,
                calculationType,
                encodedDocument
            )
        } else {
            CalculationRecord(
                expression,
                value,
                RationalDisplay.cleanDecimalFor(value, decimalSeparator, precision),
                angleMode,
                calculationType,
                encodedDocument
            )
        }
    }
    is MathResult.ApproximateScalar -> {
        val exact = exactDisplay
        if (exact != null) {
            val decText = MathDisplayFormatter.format(
                if (isExactDecimal) formatted else "≈ $formatted",
                decimalSeparator
            )
            val normExact = MathDisplayFormatter.format(exact, decimalSeparator)
            CalculationRecord(
                expression,
                exact,
                if (decText == normExact) null else decText,
                angleMode,
                calculationType,
                encodedDocument
            )
        } else {
            CalculationRecord(
                expression,
                formatApproximateScalarDisplay(this),
                null,
                angleMode,
                calculationType,
                encodedDocument
            )
        }
    }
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
    is MathResult.ApproximateScalar -> exactDisplay ?: formatApproximateScalarDisplay(this)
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
    is MathResult.ApproximateScalar -> exactDisplay?.let { exact ->
        val dec = if (isExactDecimal) formatted else "≈ $formatted"
        if (MathDisplayFormatter.format(dec, decimalSeparator) == MathDisplayFormatter.format(exact, decimalSeparator)) {
            null
        } else {
            MathDisplayFormatter.format(dec, decimalSeparator)
        }
    }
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

private fun formatApproximateScalarDisplay(approx: MathResult.ApproximateScalar): String {
    if (approx.formatted == "0") return "0"
    val parsed = approx.formatted.replace(',', '.').toBigDecimalOrNull()?.toDouble()
    val fracDigits = approx.formatted.substringAfter('.', "").length
    val isExactDecimal = parsed != null &&
        kotlin.math.abs(approx.value - parsed) <= 1e-13 &&
        fracDigits < approx.precision.coerceAtMost(8)
    return if (isExactDecimal) approx.formatted else "≈ ${approx.formatted}"
}

private fun MathResult.userMessage(): String = when (this) {
    is MathResult.Failure -> message
    is MathResult.Undefined -> reason
    is MathResult.Unsupported -> reason
    else -> "Не удалось вычислить выражение"
}
