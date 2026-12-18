package com.mathflow.app.ui

import com.mathflow.app.ui.theme.currentLiquidPalette

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mathflow.app.R
import com.mathflow.app.engine.AngleMode
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.engine.UserVariable
import com.mathflow.app.engine.UserVariableEvaluation
import com.mathflow.app.engine.UserVariableManager
import com.mathflow.app.ui.components.LiquidHeaderActionPill
import com.mathflow.app.ui.components.MathFlowTopBar
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VariablesScreen(
    variables: Map<String, UserVariable>,
    angleMode: String,
    precision: Int,
    decimalSeparator: Char,
    lastAnswer: String?,
    onSaveVariable: (UserVariable) -> Unit,
    onDeleteVariable: (String) -> Unit,
    onClearAll: () -> Unit,
    onInsertVariable: (String) -> Unit,
    onClose: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val liquid = currentLiquidPalette()
    val isDark = liquid.isDark
    val isAmoled = liquid.isAmoled

    val glassSurface = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.90f)
    }
    val glassBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }

    var editorOpen by remember { mutableStateOf(variables.isEmpty()) }
    var nameInput by remember { mutableStateOf("") }
    var exprInput by remember { mutableStateOf("") }

    val engineAngle = AngleMode.fromCode(angleMode)
    val cleanName = nameInput.trim()
    val overrideSpec = remember(cleanName) {
        if (cleanName.isNotEmpty() && UserVariableManager.isValidVariableName(cleanName)) {
            UserVariableManager.overridesPhysicalConstant(cleanName)
        } else null
    }
    val evaluation = remember(nameInput, exprInput, variables, engineAngle, precision, lastAnswer) {
        if (nameInput.isBlank() && exprInput.isBlank()) {
            null
        } else {
            UserVariableManager.evaluateDefinition(
                name = nameInput,
                expression = exprInput,
                existingVariables = variables,
                angleMode = engineAngle,
                precision = precision,
                lastAnswer = lastAnswer
            )
        }
    }

    val sortedVariables = remember(variables) {
        variables.values.sortedBy { it.name.lowercase() }
    }

    fun openForEdit(v: UserVariable) {
        nameInput = v.name
        exprInput = v.expression
        editorOpen = true
    }

    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            MathFlowTopBar(
                title = stringResource(R.string.vars_title),
                onBack = onClose,
                actions = {
                    if (variables.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onClearAll()
                            },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_delete),
                                contentDescription = stringResource(R.string.vars_clear_all_cd),
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    LiquidHeaderActionPill(
                        text = if (editorOpen) stringResource(R.string.common_hide) else stringResource(R.string.vars_add_btn),
                        emphasized = !editorOpen,
                        onClick = {
                            if (!editorOpen) {
                                nameInput = ""
                                exprInput = ""
                            }
                            editorOpen = !editorOpen
                        }
                    )
                }
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "editor_panel") {
                    AnimatedVisibility(visible = editorOpen) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = glassSurface,
                            border = BorderStroke(1.dp, glassBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.vars_editor_heading),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier.weight(0.36f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.vars_name_label),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        OutlinedTextField(
                                            value = nameInput,
                                            onValueChange = { if (it.length <= 12) nameInput = it },
                                            placeholder = {
                                                Text(
                                                    text = "U, R1, Z",
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            singleLine = true,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(52.dp)
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(0.64f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.vars_value_label),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        OutlinedTextField(
                                            value = exprInput,
                                            onValueChange = { exprInput = it },
                                            placeholder = {
                                                Text(
                                                    text = stringResource(R.string.vars_value_placeholder),
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            singleLine = true,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(52.dp)
                                        )
                                    }
                                }

                                if (overrideSpec != null) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                                        contentColor = colorScheme.onTertiaryContainer
                                    ) {
                                        Text(
                                            text = stringResource(R.string.vars_override_const_hint, overrideSpec.symbol, overrideSpec.name),
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }

                                when (evaluation) {
                                    is UserVariableEvaluation.Valid -> {
                                        val formattedVal = MathDisplayFormatter.format(evaluation.displayValue, decimalSeparator)
                                        Text(
                                            text = "= $formattedVal",
                                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.SemiBold,
                                            color = colorScheme.primary
                                        )
                                    }
                                    is UserVariableEvaluation.Invalid -> {
                                        if (nameInput.isNotBlank() && exprInput.isNotBlank()) {
                                            Text(
                                                text = evaluation.message,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colorScheme.error
                                            )
                                        }
                                    }
                                    null -> Unit
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            val valid = evaluation as? UserVariableEvaluation.Valid ?: return@Button
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSaveVariable(
                                                UserVariable(
                                                    name = cleanName,
                                                    expression = exprInput.trim(),
                                                    displayValue = valid.displayValue,
                                                    isComplex = valid.isComplex
                                                )
                                            )
                                            nameInput = ""
                                            exprInput = ""
                                            editorOpen = false
                                        },
                                        enabled = evaluation is UserVariableEvaluation.Valid,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(stringResource(R.string.common_save), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (variables.isEmpty()) {
                                        OutlinedButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSaveVariable(UserVariable("U", "220", "220", isComplex = false))
                                                onSaveVariable(UserVariable("R", "44", "44", isComplex = false))
                                                onSaveVariable(UserVariable("Z", "3+4i", "3 + 4i", isComplex = true))
                                                editorOpen = false
                                            }
                                        ) {
                                            Text(stringResource(R.string.vars_example_btn), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (sortedVariables.isEmpty()) {
                    item(key = "empty_vars") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = glassSurface,
                            border = BorderStroke(1.dp, glassBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.vars_empty_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(R.string.vars_empty_body),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(sortedVariables, key = { it.name }) { variable ->
                        val formattedVal = remember(variable.displayValue, decimalSeparator) {
                            MathDisplayFormatter.format(variable.displayValue, decimalSeparator)
                        }
                        val formattedExpr = remember(variable.expression, decimalSeparator) {
                            MathDisplayFormatter.format(variable.expression, decimalSeparator)
                        }
                        val constOverride = remember(variable.name) {
                            UserVariableManager.overridesPhysicalConstant(variable.name)
                        }
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onInsertVariable(variable.name)
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = glassSurface,
                            border = BorderStroke(1.dp, glassBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = colorScheme.primaryContainer,
                                        contentColor = colorScheme.onPrimaryContainer
                                    ) {
                                        Text(
                                            text = variable.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = formattedVal,
                                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (formattedExpr.replace(" ", "") != formattedVal.replace(" ", "")) {
                                            Text(
                                                text = formattedExpr,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Surface(
                                        onClick = { openForEdit(variable) },
                                        shape = RoundedCornerShape(999.dp),
                                        color = colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = stringResource(R.string.vars_edit_short),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onDeleteVariable(variable.name)
                                        },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            painterResource(R.drawable.ic_delete),
                                            contentDescription = stringResource(R.string.vars_delete_cd, variable.name),
                                            tint = colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                if (constOverride != null || variable.isComplex) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (variable.isComplex) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = colorScheme.secondaryContainer,
                                                contentColor = colorScheme.onSecondaryContainer
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.vars_complex_badge),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        if (constOverride != null) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                                                contentColor = colorScheme.onTertiaryContainer
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.vars_override_badge, constOverride.symbol),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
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
        }
    }
}
