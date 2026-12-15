package com.mathflow.app.ui
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.CalculusEngine
import com.mathflow.app.engine.EngineStrings
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.NumericExpressionEngine
import com.mathflow.app.engine.OdeMethod
import com.mathflow.app.engine.OdePoint
import com.mathflow.app.engine.OdeSolver
import com.mathflow.app.engine.SolutionStep
import com.mathflow.app.ui.components.CopyFeedbackBanner
import com.mathflow.app.ui.components.DirectionalSlideSwitch
import com.mathflow.app.ui.components.LiquidHeaderActionPill
import com.mathflow.app.ui.components.LiquidScrollableTabRibbon
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.MathFlowChromeTokens
import com.mathflow.app.ui.components.MathFlowTopBar
import com.mathflow.app.ui.components.rememberCopyController
import com.mathflow.app.ui.theme.currentLiquidPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

private enum class AnalysisToolTab {
    PARTIAL_GRAD,
    ODE,
    TAYLOR;

    val label: String
        get() = when (this) {
            PARTIAL_GRAD -> EngineStrings.t("∂f/∂x и ∇f", "∂f/∂x & ∇f")
            ODE -> EngineStrings.t("ОДУ (RK4)", "ODE (RK4)")
            TAYLOR -> EngineStrings.t("Ряд Тейлора", "Taylor series")
        }
}

@Composable
fun AdvancedAnalysisScreen(
    angleMode: String,
    decimalSeparator: Char,
    onClose: () -> Unit,
    onOpenGraph: (String) -> Unit,
    onOpenSteps: (expression: String, result: String, steps: List<SolutionStep>) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val palette = currentLiquidPalette()
    val glassSurface = palette.cardSurface
    val glassBorder = palette.cardBorder
    val angle = if (angleMode == "RAD") AngleMode.RAD else AngleMode.DEG
    val copyController = rememberCopyController(stringResource(R.string.adv_copy_label))

    var selectedTab by remember { mutableStateOf(AnalysisToolTab.PARTIAL_GRAD) }

    fun copyText(text: String) = copyController.copy(text)

    // Tab 1: Partial derivative & Gradient
    var partialExpr by remember { mutableStateOf("x^2*y + sin(y*z)") }
    var partialVar by remember { mutableStateOf("x") }
    var gradVars by remember { mutableStateOf("x, y, z") }

    // Tab 2: ODE Solver (y' = f(x, y))
    var odeExpr by remember { mutableStateOf("y - x^2 + 1") }
    var odeX0 by remember { mutableStateOf("0") }
    var odeY0 by remember { mutableStateOf("0.5") }
    var odeX1 by remember { mutableStateOf("2") }
    var odeStep by remember { mutableStateOf("0.1") }
    var odeMethod by remember { mutableStateOf(OdeMethod.RK4) }

    // Tab 3: Taylor series
    var taylorExpr by remember { mutableStateOf("sin(x)") }
    var taylorCenter by remember { mutableStateOf("0") }
    var taylorOrder by remember { mutableIntStateOf(5) }

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                MathFlowTopBar(
                    title = stringResource(R.string.adv_title),
                    onBack = onClose
                )

                LiquidSegmentedSlider(
                    options = AnalysisToolTab.entries,
                    selected = selectedTab,
                    label = { it.label },
                    onSelect = { selectedTab = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    height = MathFlowChromeTokens.SegmentedHeight,
                    cornerRadius = MathFlowChromeTokens.SegmentedCornerRadius,
                    fontSize = 12.sp
                )

                DirectionalSlideSwitch(
                    targetState = selectedTab,
                    ordinalOf = { it.ordinal },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) { tab ->
                    when (tab) {
                        AnalysisToolTab.PARTIAL_GRAD -> {
                            val partialResult = remember(partialExpr, partialVar) {
                                runCatching { CalculusEngine.partialDiff(partialExpr, partialVar) }
                            }
                            val gradResult = remember(partialExpr, gradVars) {
                                val parsedVars = gradVars.split(',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }
                                runCatching { CalculusEngine.gradient(partialExpr, parsedVars) }
                            }
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                item(key = "partial_inputs") {
                                    val partialPresets = remember {
                                        listOf(
                                            "x^2*y + sin(y*z)",
                                            "x^3 - 3*x*y + y^2",
                                            "exp(x*y) + ln(z)"
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(MathFlowChromeTokens.CardRadius),
                                        color = glassSurface,
                                        border = BorderStroke(1.dp, glassBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            LiquidScrollableTabRibbon(
                                                options = partialPresets,
                                                selected = partialPresets.firstOrNull { it == partialExpr.trim() },
                                                label = { MathDisplayFormatter.format(it, decimalSeparator) },
                                                onSelect = { partialExpr = it },
                                                horizontalPadding = 0.dp,
                                                height = 34.dp,
                                                fontSize = 11.5.sp,
                                                allowReselect = true
                                            )
                                            OutlinedTextField(
                                                value = partialExpr,
                                                onValueChange = { partialExpr = it },
                                                label = { Text(stringResource(R.string.adv_func_xyz)) },
                                                singleLine = true,
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            QuickMathSymbolBar(
                                                tokens = listOf("x", "y", "z", "^", "*", "+", "-", "sin(", "cos(", "ln(", "exp(", "√(", "π", "e", "(", ")"),
                                                onInsert = { tok ->
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    partialExpr += tok
                                                }
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                OutlinedTextField(
                                                    value = partialVar,
                                                    onValueChange = { partialVar = it.take(3) },
                                                    label = { Text(stringResource(R.string.adv_var_partial), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(14.dp),
                                                    modifier = Modifier.weight(0.85f)
                                                )
                                                OutlinedTextField(
                                                    value = gradVars,
                                                    onValueChange = { gradVars = it },
                                                    label = { Text(stringResource(R.string.adv_vars_grad), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(14.dp),
                                                    modifier = Modifier.weight(1.35f)
                                                )
                                            }
                                        }
                                    }
                                }

                                item(key = "partial_card") {
                                    Surface(
                                        onClick = { partialResult.getOrNull()?.let { copyText(it.derivative) } },
                                        shape = RoundedCornerShape(20.dp),
                                        color = glassSurface,
                                        border = BorderStroke(1.dp, glassBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.adv_partial_derivative_label, partialVar.trim().ifEmpty { "x" }),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            val res = partialResult.getOrNull()
                                            if (res != null) {
                                                Text(
                                                    text = MathDisplayFormatter.format(res.derivative, decimalSeparator),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    OutlinedButton(
                                                        onClick = { onOpenSteps(res.expression, res.derivative, res.steps) },
                                                        shape = RoundedCornerShape(12.dp)
                                                    ) {
                                                        Text(stringResource(R.string.adv_solution_steps), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                    OutlinedButton(
                                                        onClick = { copyText(res.derivative) },
                                                        shape = RoundedCornerShape(12.dp)
                                                    ) {
                                                        Text(stringResource(R.string.adv_copy), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            } else {
                                                Text(
                                                    text = partialResult.exceptionOrNull()?.message ?: stringResource(R.string.adv_check_expression),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }

                                item(key = "grad_card") {
                                    Surface(
                                        onClick = { gradResult.getOrNull()?.let { copyText(it.formattedVector) } },
                                        shape = RoundedCornerShape(20.dp),
                                        color = glassSurface,
                                        border = BorderStroke(1.dp, glassBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.adv_gradient_label),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            val g = gradResult.getOrNull()
                                            if (g != null) {
                                                Text(
                                                    text = "∇f = ${MathDisplayFormatter.format(g.formattedVector, decimalSeparator)}",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                g.components.forEach { (v, comp) ->
                                                    Text(
                                                        text = "∂f/∂$v = ${MathDisplayFormatter.format(comp, decimalSeparator)}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                OutlinedButton(
                                                    onClick = { onOpenSteps(g.expression, g.formattedVector, g.steps) },
                                                    shape = RoundedCornerShape(12.dp)
                                                ) {
                                                    Text(stringResource(R.string.adv_show_grad_steps), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            } else {
                                                Text(
                                                    text = gradResult.exceptionOrNull()?.message ?: stringResource(R.string.adv_check_expression),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AnalysisToolTab.ODE -> {
                            val errX0 = stringResource(R.string.adv_err_x0)
                            val errY0 = stringResource(R.string.adv_err_y0)
                            val errX1 = stringResource(R.string.adv_err_x1)
                            val errStep = stringResource(R.string.adv_err_step)
                            val odeResult by produceState(
                                initialValue = runCatching {
                                    val x0Val = parseLocalizedDouble(odeX0) ?: error(errX0)
                                    val y0Val = parseLocalizedDouble(odeY0) ?: error(errY0)
                                    val x1Val = parseLocalizedDouble(odeX1) ?: error(errX1)
                                    val hVal = parseLocalizedDouble(odeStep) ?: error(errStep)
                                    OdeSolver.solve(odeExpr, y0Val, x0Val, x1Val, hVal, odeMethod, angle)
                                },
                                odeExpr, odeX0, odeY0, odeX1, odeStep, odeMethod, angle, errX0, errY0, errX1, errStep
                            ) {
                                delay(40L)
                                value = withContext(Dispatchers.Default) {
                                    runCatching {
                                        val x0Val = parseLocalizedDouble(odeX0) ?: error(errX0)
                                        val y0Val = parseLocalizedDouble(odeY0) ?: error(errY0)
                                        val x1Val = parseLocalizedDouble(odeX1) ?: error(errX1)
                                        val hVal = parseLocalizedDouble(odeStep) ?: error(errStep)
                                        OdeSolver.solve(odeExpr, y0Val, x0Val, x1Val, hVal, odeMethod, angle)
                                    }
                                }
                            }
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                item(key = "ode_inputs") {
                                    Surface(
                                        shape = RoundedCornerShape(MathFlowChromeTokens.CardRadius),
                                        color = glassSurface,
                                        border = BorderStroke(1.dp, glassBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            LiquidSegmentedSlider(
                                                options = OdeMethod.entries,
                                                selected = odeMethod,
                                                label = { it.label },
                                                onSelect = { odeMethod = it },
                                                height = MathFlowChromeTokens.SegmentedHeight,
                                                cornerRadius = MathFlowChromeTokens.SegmentedCornerRadius,
                                                fontSize = 12.sp
                                            )
                                            OutlinedTextField(
                                                value = odeExpr,
                                                onValueChange = { odeExpr = it },
                                                label = { Text("y' = f(x, y)") },
                                                singleLine = true,
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            QuickMathSymbolBar(
                                                tokens = listOf("x", "y", "^", "*", "+", "-", "/", "sin(", "cos(", "exp(", "ln(", "e", "(", ")"),
                                                onInsert = { tok ->
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    odeExpr += tok
                                                }
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedTextField(
                                                    value = odeX0,
                                                    onValueChange = { odeX0 = it },
                                                    label = { Text("x₀") },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.weight(1f)
                                                )
                                                OutlinedTextField(
                                                    value = odeY0,
                                                    onValueChange = { odeY0 = it },
                                                    label = { Text("y₀") },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedTextField(
                                                    value = odeX1,
                                                    onValueChange = { odeX1 = it },
                                                    label = { Text(stringResource(R.string.adv_final_x1), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.weight(1f)
                                                )
                                                OutlinedTextField(
                                                    value = odeStep,
                                                    onValueChange = { odeStep = it },
                                                    label = { Text(stringResource(R.string.adv_step_h), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }

                                val res = odeResult.getOrNull()
                                if (res == null) {
                                    item(key = "ode_error") {
                                        Text(
                                            text = odeResult.exceptionOrNull()?.message ?: stringResource(R.string.adv_check_ode_params),
                                            color = colorScheme.error,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(horizontal = 4.dp)
                                        )
                                    }
                                } else {
                                    item(key = "ode_plot") {
                                        val finalStr = NumericExpressionEngine.formatApproximation(res.finalY, 6)
                                            .replace('.', decimalSeparator)
                                            .replace('-', '−')
                                        Surface(
                                            onClick = { copyText(finalStr) },
                                            shape = RoundedCornerShape(MathFlowChromeTokens.CardRadius),
                                            color = glassSurface,
                                            border = BorderStroke(1.dp, glassBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(14.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "y(${NumericExpressionEngine.formatApproximation(res.x1, 3).replace('.', decimalSeparator)}) ≈ $finalStr",
                                                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                                        color = colorScheme.primary,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    LiquidHeaderActionPill(
                                                        text = stringResource(R.string.adv_steps),
                                                        height = 32.dp,
                                                        onClick = { onOpenSteps("y' = ${res.expression}", finalStr, res.steps) }
                                                    )
                                                }
                                                OdeCurveCanvas(
                                                    points = res.points,
                                                    lineColor = colorScheme.primary,
                                                    axisColor = colorScheme.outline.copy(alpha = 0.45f),
                                                    accessibilityLabel = stringResource(R.string.adv_ode_plot_cd, res.expression, res.method.label, finalStr),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(175.dp)
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(colorScheme.surface)
                                                )
                                            }
                                        }
                                    }

                                    item(key = "ode_table_header") {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("x", style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                                            Text(stringResource(R.string.adv_ode_points_count, res.points.size), style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                                        }
                                    }

                                    val sampled = sampleTablePoints(res.points, maxRows = 40)
                                    items(sampled, key = { "${it.x}_${it.y}" }) { pt ->
                                        val xs = NumericExpressionEngine.formatApproximation(pt.x, 4).replace('.', decimalSeparator).replace('-', '−')
                                        val ys = NumericExpressionEngine.formatApproximation(pt.y, 6).replace('.', decimalSeparator).replace('-', '−')
                                        Column {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(xs, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                                                Text(ys, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = colorScheme.primary, fontWeight = FontWeight.Medium)
                                            }
                                            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                                        }
                                    }
                                }
                            }
                        }

                        AnalysisToolTab.TAYLOR -> {
                            val errTaylorCenter = stringResource(R.string.adv_err_taylor_center)
                            val taylorResult by produceState(
                                initialValue = runCatching {
                                    val cVal = parseLocalizedDouble(taylorCenter) ?: error(errTaylorCenter)
                                    CalculusEngine.taylorSeries(taylorExpr, "x", cVal, taylorOrder)
                                },
                                taylorExpr, taylorCenter, taylorOrder, errTaylorCenter
                            ) {
                                delay(40L)
                                value = withContext(Dispatchers.Default) {
                                    runCatching {
                                        val cVal = parseLocalizedDouble(taylorCenter) ?: error(errTaylorCenter)
                                        CalculusEngine.taylorSeries(taylorExpr, "x", cVal, taylorOrder)
                                    }
                                }
                            }
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                item(key = "taylor_inputs") {
                                    Surface(
                                        shape = RoundedCornerShape(MathFlowChromeTokens.CardRadius),
                                        color = glassSurface,
                                        border = BorderStroke(1.dp, glassBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = taylorExpr,
                                                onValueChange = { taylorExpr = it },
                                                label = { Text(stringResource(R.string.adv_func_x)) },
                                                singleLine = true,
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            QuickMathSymbolBar(
                                                tokens = listOf("x", "^", "sin(", "cos(", "tan(", "exp(", "ln(", "√(", "π", "e", "(", ")"),
                                                onInsert = { tok ->
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    taylorExpr += tok
                                                }
                                            )
                                            OutlinedTextField(
                                                value = taylorCenter,
                                                onValueChange = { taylorCenter = it },
                                                label = { Text(stringResource(R.string.adv_taylor_center)) },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            Text(
                                                text = stringResource(R.string.adv_taylor_order),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colorScheme.onSurfaceVariant
                                            )
                                            LiquidSegmentedSlider(
                                                options = listOf(2, 3, 4, 5, 6),
                                                selected = taylorOrder,
                                                label = { "n = $it" },
                                                onSelect = { taylorOrder = it },
                                                height = MathFlowChromeTokens.SegmentedHeight,
                                                cornerRadius = MathFlowChromeTokens.SegmentedCornerRadius,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }

                                item(key = "taylor_result") {
                                    val tRes = taylorResult.getOrNull()
                                    Surface(
                                        onClick = { tRes?.let { copyText(it.polynomial) } },
                                        shape = RoundedCornerShape(MathFlowChromeTokens.CardRadius),
                                        color = glassSurface,
                                        border = BorderStroke(1.dp, glassBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (tRes != null) {
                                                Text(
                                                    text = stringResource(R.string.adv_taylor_poly_title, tRes.order),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = colorScheme.primary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = MathDisplayFormatter.format(tRes.polynomial, decimalSeparator),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Button(
                                                        onClick = { onOpenGraph("${tRes.expression}; ${tRes.polynomial}") },
                                                        shape = RoundedCornerShape(12.dp)
                                                    ) {
                                                        Text(stringResource(R.string.adv_compare_on_graph), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                    OutlinedButton(
                                                        onClick = { onOpenSteps(tRes.expression, tRes.polynomial, tRes.steps) },
                                                        shape = RoundedCornerShape(12.dp)
                                                    ) {
                                                        Text(stringResource(R.string.adv_steps), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            } else {
                                                Text(
                                                    text = taylorResult.exceptionOrNull()?.message ?: stringResource(R.string.adv_taylor_failed),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            CopyFeedbackBanner(
                controller = copyController,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)
            )
        }
    }
}

@Composable
private fun QuickMathSymbolBar(
    tokens: List<String>,
    onInsert: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        tokens.forEach { token ->
            val insertCd = stringResource(R.string.adv_insert_symbol_cd, token)
            Surface(
                onClick = { onInsert(token) },
                shape = RoundedCornerShape(10.dp),
                color = colorScheme.secondaryContainer.copy(alpha = 0.65f),
                contentColor = colorScheme.onSecondaryContainer,
                modifier = Modifier.semantics { contentDescription = insertCd }
            ) {
                Text(
                    text = token,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun OdeCurveCanvas(
    points: List<OdePoint>,
    lineColor: Color,
    axisColor: Color,
    accessibilityLabel: String,
    modifier: Modifier = Modifier
) {
    val path = remember { Path() }
    val density = LocalDensity.current
    val curveStroke = remember(density) {
        Stroke(width = with(density) { 2.6.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round)
    }
    Canvas(
        modifier = modifier.semantics { contentDescription = accessibilityLabel }
    ) {
        if (points.size < 2) return@Canvas
        val pad = 16.dp.toPx()
        val minX = points.minOf { it.x }
        val maxX = points.maxOf { it.x }
        val minY = points.minOf { it.y }
        val maxY = points.maxOf { it.y }
        val spanX = (maxX - minX).let { if (abs(it) < 1e-9) 1.0 else it }
        val spanY = (maxY - minY).let { if (abs(it) < 1e-9) 1.0 else it }
        val w = (size.width - pad * 2f).coerceAtLeast(1f)
        val h = (size.height - pad * 2f).coerceAtLeast(1f)

        fun toX(x: Double): Float = pad + ((x - minX) / spanX * w).toFloat()
        fun toY(y: Double): Float = size.height - pad - ((y - minY) / spanY * h).toFloat()

        if (0.0 in minY..maxY) {
            val y0 = toY(0.0)
            drawLine(axisColor, Offset(pad, y0), Offset(size.width - pad, y0), strokeWidth = 1.dp.toPx())
        }
        if (0.0 in minX..maxX) {
            val x0 = toX(0.0)
            drawLine(axisColor, Offset(x0, pad), Offset(x0, size.height - pad), strokeWidth = 1.dp.toPx())
        }

        path.reset()
        points.forEachIndexed { idx, pt ->
            val sx = toX(pt.x)
            val sy = toY(pt.y)
            if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = curveStroke
        )
        val first = points.first()
        val last = points.last()
        drawCircle(lineColor, radius = 4.dp.toPx(), center = Offset(toX(first.x), toY(first.y)))
        drawCircle(lineColor, radius = 4.5.dp.toPx(), center = Offset(toX(last.x), toY(last.y)))
    }
}

private fun parseLocalizedDouble(raw: String): Double? =
    raw.trim().replace(',', '.').replace('−', '-').toDoubleOrNull()

private fun sampleTablePoints(points: List<OdePoint>, maxRows: Int): List<OdePoint> {
    if (points.size <= maxRows) return points
    val step = (points.size - 1).toDouble() / (maxRows - 1).toDouble()
    return (0 until maxRows).map { i -> points[(i * step).toInt().coerceIn(0, points.lastIndex)] }.distinct()
}
