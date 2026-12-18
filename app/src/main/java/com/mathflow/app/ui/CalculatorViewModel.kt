package com.mathflow.app.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.mathflow.app.data.AppSettings
import com.mathflow.app.data.CalculationRecord
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.AppLanguage
import com.mathflow.app.engine.EngineLocale
import com.mathflow.app.engine.EngineStrings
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class CalculatorKeyboardMode(private val labelRu: String, private val labelEn: String) {
    BASIC("Основные", "Basic"),
    ALGEBRA("Алгебра", "Algebra"),
    TRIGONOMETRY("Триг.", "Trig"),
    ANALYSIS("Анализ", "Analysis");

    val label: String
        get() = EngineStrings.t(labelRu, labelEn)
}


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
    private var encodedSource = fieldController.document
    var encodedDocument = MathFieldDocumentCodec.encode(encodedSource)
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
    private val confirmations = Mutex()
    private var inputRevision = 0L
    private var expressionVersion by mutableLongStateOf(0L)
    // Keep the operand used by an already confirmed "Ans+..." when reformatting it.
    private var confirmedOperand by mutableStateOf<String?>(null)
    private val previewOperand: String?
        get() = if (justCalculated) confirmedOperand else effectiveLastAnswer
    var repeatEqualsEnabled by mutableStateOf(true)
        private set
    var appLanguage by mutableStateOf(EngineLocale.current)
        private set

    val effectiveLastAnswer: String?
        get() = lastNumericAnswer ?: lastHistoryAnswer

    fun updateEnvironment(
        settings: AppSettings,
        lastHistoryAnswer: String?,
        userVariables: Map<String, UserVariable> = emptyMap(),
        appLanguage: AppLanguage = EngineLocale.current
    ) {
        if (angleMode != settings.angleMode || numberFormatMode != settings.numberFormatMode ||
            precision != settings.precision || decimalSeparator != settings.decimalSeparatorChar ||
            implicitMultHigherPrecedence != settings.implicitMultHigherPrecedence ||
            this.userVariables != userVariables || this.appLanguage != appLanguage
        ) {
            inputRevision++
            confirmedResult = ""
            confirmedSecondary = ""
            errorMessage = ""
            evaluated = emptyPreview()
        }
        this.angleMode = settings.angleMode
        this.numberFormatMode = settings.numberFormatMode
        this.implicitMultHigherPrecedence = settings.implicitMultHigherPrecedence
        this.memoryValue = settings.memoryValue
        this.precision = settings.precision
        this.decimalSeparator = settings.decimalSeparatorChar
        this.repeatEqualsEnabled = settings.repeatEqualsEnabled
        this.lastHistoryAnswer = lastHistoryAnswer
        this.userVariables = userVariables
        this.appLanguage = appLanguage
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
        inputRevision++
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
        val encodedNow = snapshotDocument()
        val record = res.toCalculationRecord(source, angleMode, precision, decimalSeparator, keyboardMode.name, encodedNow)
        val primary = record?.result ?: res.primaryDisplay().orEmpty()
        val secondary = record?.decimalResult ?: res.secondaryDisplay(decimalSeparator, precision).orEmpty()
        evaluatedInput = null
        evaluated = EvaluatedPreview(
            validation = ExpressionValidation(ExpressionStatus.VALID_EXPRESSION),
            result = res,
            primary = primary,
            secondary = secondary,
            record = record
        )
        inputRevision++
        confirmedOperand = effectiveLastAnswer
        confirmedResult = primary
        confirmedSecondary = secondary
        errorMessage = ""
        pendingRecord = null
        justCalculated = true
    }

    fun selectTargetVariable(variable: String) {
        inputRevision++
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
        val lastAnswer: String?,
        val appLanguage: AppLanguage
    )

    suspend fun observeAndAutoSave(
        @Suppress("UNUSED_PARAMETER") onSaveCalculation: (CalculationRecord) -> Unit = {}
    ) = coroutineScope {
        // Debounce expensive MathFieldDocumentCodec serialization off cursor moves & rapid typing
        launch {
            snapshotFlow { document }.collectLatest { doc ->
                if (encodedSource === doc) return@collectLatest
                delay(250L)
                if (encodedSource === doc) return@collectLatest
                val encoded = withContext(Dispatchers.Default) {
                    MathFieldDocumentCodec.encode(doc)
                }
                if (doc === document) cacheDocument(doc, encoded)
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
                    lastAnswer = previewOperand,
                    appLanguage = appLanguage
                )
            }.collectLatest { snap ->
                val rawPrimary = snap.confirmedResult.ifBlank { snap.evaluated.primary }
                val rawSecondary = snap.confirmedSecondary.ifBlank { snap.evaluated.secondary }
                val hasResult = rawPrimary.isNotBlank() && snap.errorMessage.isBlank()
                if (!hasResult && snap.evaluated.validation.status != ExpressionStatus.DOMAIN_ERROR) {
                    engDisplayRaw = null
                    alternativeChips = emptyList()
                    return@collectLatest
                }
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
                if (snap.serializedExpression != serializedExpression || snap.evaluated != evaluated) {
                    return@collectLatest
                }
                engDisplayRaw = eng
                alternativeChips = computedChips
            }
        }

        snapshotFlow { calculationInput() }.collectLatest { snap ->
            if (snap == evaluatedInput && evaluated.record != null) return@collectLatest
            if (snap.expression.isBlank()) {
                evaluated = emptyPreview()
                pendingRecord = null
                return@collectLatest
            }
            if (snap.hasPlaceholders) {
                evaluated = EvaluatedPreview(
                    validation = ExpressionValidation(ExpressionStatus.INCOMPLETE, EngineStrings.t("Продолжите ввод", "Continue typing")),
                    result = null,
                    primary = "",
                    secondary = "",
                    record = null
                )
                pendingRecord = null
                return@collectLatest
            }
            val outcome = evaluateInput(snap)
            if (snap != calculationInput() || confirmedResult.isNotBlank()) return@collectLatest
            evaluatedInput = snap
            evaluated = outcome
            // Never auto-save intermediate typing/scrubbing/mode toggles into Room; only '=' commits history.
            pendingRecord = null
        }
    }

    private var evaluatedInput: CalculationInputSnapshot? = null

    private fun calculationInput() = CalculationInputSnapshot(
        expression = serializedExpression,
        expressionVersion = expressionVersion,
        hasPlaceholders = hasPlaceholders,
        angleMode = angleMode,
        numberFormatMode = numberFormatMode,
        implicitMultHigherPrecedence = implicitMultHigherPrecedence,
        precision = precision,
        decimalSeparator = decimalSeparator,
        keyboardMode = keyboardMode,
        lastAnswer = previewOperand,
        targetVariable = targetEquationVariable,
        userVariables = userVariables,
        isScrubbing = isScrubbing,
        suppressHistorySave = suppressHistorySave,
        appLanguage = appLanguage
    )

    private suspend fun evaluateInput(snap: CalculationInputSnapshot): EvaluatedPreview {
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
        return AsyncCalculationExecutor.run {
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
    }

    suspend fun performCalculate(onSaveCalculation: (CalculationRecord) -> Unit) {
        val requestedRevision = inputRevision
        confirmations.withLock {
            if (requestedRevision == inputRevision) confirmCurrentInput(onSaveCalculation)
        }
    }

    private suspend fun confirmCurrentInput(onSaveCalculation: (CalculationRecord) -> Unit) {
        if (justCalculated && repeatEqualsEnabled && keyboardMode != CalculatorKeyboardMode.ALGEBRA) {
            val tail = lastBinaryRepeatTail
            if (tail != null && effectiveLastAnswer != null) {
                val (opSym, rhsText) = tail
                val chained = fieldController.mutate {
                    MathFieldDocument().insertText("Ans").insertText(opSym).insertText(rhsText)
                }
                syncAfterMutation(chained, externalEdit = false)
                lastBinaryRepeatTail = tail
            }
        }
        var source = serializedExpression
        if (source.isBlank()) return
        if (hasPlaceholders) {
            errorMessage = EngineStrings.t("Заполните все поля выражения", "Fill in all expression fields")
            return
        }
        val openBalance = ExpressionValidator.parenthesisBalance(source)
        if (openBalance > 0) {
            val closedDoc = fieldController.mutate { it.closeUnclosedParentheses() }
            if (closedDoc != document) {
                syncAfterMutation(closedDoc, externalEdit = false)
                source = serializedExpression
            } else {
                val fixedText = ExpressionValidator.autoCloseParentheses(source)
                if (fixedText != source) {
                    syncAfterMutation(fieldController.loadFromText(fixedText), externalEdit = false)
                    source = serializedExpression
                }
            }
        }
        val revision = inputRevision
        val sourceDocument = document
        val input = calculationInput()
        val encoded = if (encodedSource === sourceDocument) encodedDocument else {
            withContext(Dispatchers.Default) { MathFieldDocumentCodec.encode(sourceDocument) }
        }
        if (revision != inputRevision || input != calculationInput()) return
        // The preview has no document payload. Attach the current cursor and structure
        // only on confirmation, even when the numeric result can be reused.
        val preview = if (input == evaluatedInput && evaluated.record != null) evaluated else evaluateInput(input)
        if (revision != inputRevision || input != calculationInput()) return
        val outcome = preview.copy(record = preview.record?.copy(encodedDocument = encoded))
        evaluatedInput = input
        if (sourceDocument === document) cacheDocument(sourceDocument, encoded)
        evaluated = outcome
        if (!outcome.validation.canEvaluate) {
            errorMessage = outcome.validation.message ?: when (outcome.validation.status) {
                ExpressionStatus.INCOMPLETE -> EngineStrings.t("Продолжите ввод", "Continue typing")
                else -> EngineStrings.t("Проверьте выражение", "Check the expression")
            }
            return
        }
        val record = outcome.record
        if (record == null) {
            if (!outcome.validation.canEvaluate) {
                errorMessage = outcome.result?.userMessage() ?: EngineStrings.t("Проверьте выражение", "Check the expression")
            }
            return
        }
        confirmedResult = record.result
        confirmedSecondary = record.decimalResult.orEmpty()
        errorMessage = ""
        pendingRecord = null
        confirmedOperand = input.lastAnswer
        justCalculated = true
        if (record.scalarAnswer != null) {
            lastNumericAnswer = record.scalarAnswer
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
        snapshotDocument()
    }

    private fun cacheDocument(source: MathFieldDocument, encoded: String) {
        encodedSource = source
        encodedDocument = encoded
    }

    internal fun snapshotDocument(): String {
        val current = document
        if (current !== encodedSource) cacheDocument(current, MathFieldDocumentCodec.encode(current))
        return encodedDocument
    }

    private fun syncCursorOnly(nextDoc: MathFieldDocument) {
        document = nextDoc
    }

    private fun syncAfterMutation(nextDoc: MathFieldDocument, externalEdit: Boolean = true) {
        if (externalEdit) inputRevision++
        document = nextDoc
        val serialized = MathFieldSerializer.serialize(nextDoc)
        if (serialized != serializedExpression) {
            expressionVersion++
            evaluatedInput = null
            evaluated = emptyPreview()
            alternativeChips = emptyList()
            engDisplayRaw = null
        }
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

        fun secondaryFunctionFor(name: String): String? =
            AlternativeChipBuilder.secondaryFunctionFor(name)

        fun secondaryFunctionHint(name: String): String? =
            AlternativeChipBuilder.secondaryFunctionHint(name)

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
        ): List<AlternativeChip> = AlternativeChipBuilder.buildAlternativeChips(
            result = result,
            rawPrimary = rawPrimary,
            rawSecondary = rawSecondary,
            serializedExpression = serializedExpression,
            decimalSeparator = decimalSeparator,
            activePrimaryDisplay = activePrimaryDisplay,
            userVariables = userVariables,
            angleMode = angleMode,
            precision = precision,
            lastAnswer = lastAnswer,
            showEngPrimary = showEngPrimary
        )

        fun formatEngineeringForResult(result: MathResult?, decimalSeparator: Char): String? =
            AlternativeChipBuilder.formatEngineeringForResult(result, decimalSeparator)

        fun buildErrorAlternativeChips(
            serializedExpression: String,
            validation: ExpressionValidation,
            angleMode: String,
            precision: Int,
            decimalSeparator: Char,
            userVariables: Map<String, UserVariable> = emptyMap(),
            lastAnswer: String? = null
        ): List<AlternativeChip> = AlternativeChipBuilder.buildErrorAlternativeChips(
            serializedExpression = serializedExpression,
            validation = validation,
            angleMode = angleMode,
            precision = precision,
            decimalSeparator = decimalSeparator,
            userVariables = userVariables,
            lastAnswer = lastAnswer
        )

        internal fun parseExactRatioAsDouble(text: String): Double? =
            AlternativeChipBuilder.parseExactRatioAsDouble(text)

        internal fun canShowGraphFor(serializedExpression: String, result: MathResult?): Boolean =
            AlternativeChipBuilder.canShowGraphFor(serializedExpression, result)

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
        ): EvaluatedPreview = CalculatorEvaluationPipeline.validateAndEvaluate(
            expression = expression,
            angleMode = angleMode,
            precision = precision,
            decimalSeparator = decimalSeparator,
            mode = mode,
            validationMode = validationMode,
            lastAnswer = lastAnswer,
            encodedDocument = encodedDocument,
            targetVariable = targetVariable,
            userVariables = userVariables,
            numberFormatMode = numberFormatMode,
            implicitMultHigherPrecedence = implicitMultHigherPrecedence
        )

        internal fun extractTrailingBinaryOperation(expression: String): Pair<String, String>? =
            CalculatorEvaluationPipeline.extractTrailingBinaryOperation(expression)

        internal fun emptyPreview(): EvaluatedPreview =
            CalculatorEvaluationPipeline.emptyPreview()
    }
}
