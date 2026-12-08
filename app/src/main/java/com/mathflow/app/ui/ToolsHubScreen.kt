package com.mathflow.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor

enum class QuickToolTemplate(val title: String, val badge: String) {
    SYSTEM("Система", "{ }"),
    MATRIX("Матрица", "[ ]"),
    DERIVATIVE("Производная", "d/dx"),
    INTEGRAL("Интеграл", "∫")
}

@Composable
fun ToolsHubScreen(
    variableCount: Int = 0,
    onOpenVariables: () -> Unit = {},
    onOpenScanner: () -> Unit = {},
    onOpenConverter: () -> Unit,
    onOpenFinance: () -> Unit,
    onOpenGeometry3D: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenAdvancedAnalysis: () -> Unit = {},
    onOpenTrigCircle: () -> Unit = {},
    onOpenGraph: () -> Unit,
    onSelectTemplate: (QuickToolTemplate) -> Unit,
    onOpenSettings: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.red < 0.5f && colorScheme.background.green < 0.5f
    val isAmoled = colorScheme.background == Color.Black
    val cardSurface = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.90f)
    }
    val cardBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Инструменты",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Графики, финансы, статистика и конвертер",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(painterResource(R.drawable.ic_settings), contentDescription = "Настройки")
            }
        }

        ToolsFeatureCard(
            title = "Сканер и рукописный ввод",
            subtitle = "100% офлайн CoMER · фото камерой или рисование формулы пальцем",
            badgeText = "OCR",
            iconRes = R.drawable.ic_camera_scan,
            surfaceColor = cardSurface,
            borderBrush = cardBorder,
            onClick = onOpenScanner
        )

        ToolsFeatureCard(
            title = "Тригонометрическая окружность",
            subtitle = "Живой круг · магнит к π/6, π/4, π/3, проекции sin/cos и отбор корней",
            badgeText = "sin",
            surfaceColor = cardSurface,
            borderBrush = cardBorder,
            onClick = onOpenTrigCircle
        )

        ToolsFeatureCard(
            title = "Конвертер единиц",
            subtitle = "25 категорий · кулинария, обувь, физ. величины",
            badgeText = "⇄",
            surfaceColor = cardSurface,
            borderBrush = cardBorder,
            onClick = onOpenConverter
        )

        ToolsFeatureCard(
            title = "Финансы и кредиты",
            subtitle = "Ипотека, кредит, вклад, скидка и НДС офлайн",
            badgeText = "₽",
            iconRes = R.drawable.ic_finance,
            surfaceColor = cardSurface,
            borderBrush = cardBorder,
            onClick = onOpenFinance
        )

        ToolsFeatureCard(
            title = "3D-геометрия",
            subtitle = "10 фигур · объём, площади и 3D-модель",
            badgeText = "3D",
            iconRes = R.drawable.ic_geometry_3d,
            surfaceColor = cardSurface,
            borderBrush = cardBorder,
            onClick = onOpenGeometry3D
        )

        ToolsFeatureCard(
            title = "Переменные",
            subtitle = if (variableCount > 0) "Сохранено: $variableCount · блокнот формул и цепей" else "Инженерный блокнот · U, R, Z и константы",
            badgeText = "x=",
            surfaceColor = cardSurface,
            borderBrush = cardBorder,
            onClick = onOpenVariables
        )

        ToolsFeatureCard(
            title = "Статистика и регрессия",
            subtitle = "Выборка, R², линейная/квадратичная/экспоненциальная модели",
            badgeText = "∑x",
            surfaceColor = cardSurface,
            borderBrush = cardBorder,
            onClick = onOpenStats
        )

        ToolsFeatureCard(
            title = "Высший анализ",
            subtitle = "Частные производные ∂f/∂x, градиент ∇f, ОДУ (RK4 / Эйлер) и ряд Тейлора",
            badgeText = "∇f",
            surfaceColor = cardSurface,
            borderBrush = cardBorder,
            onClick = onOpenAdvancedAnalysis
        )

        ToolsFeatureCard(
            title = "Графики функций и уравнений",
            subtitle = "Интерактивный Canvas: явные f(x), неявные, полярные и параметрические кривые",
            badgeText = "f(x)",
            surfaceColor = cardSurface,
            borderBrush = cardBorder,
            onClick = onOpenGraph
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Быстрые 2D-шаблоны",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurfaceVariant
            )
            val templateItems = QuickToolTemplate.entries
            templateItems.chunked(2).forEach { rowTemplates ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowTemplates.forEach { tpl ->
                        val chipSurface = remember(colorScheme, isDark) {
                            colorScheme.secondaryContainer.copy(alpha = if (isDark) 0.72f else 0.90f)
                                .compositeOver(colorScheme.background)
                        }
                        Surface(
                            onClick = { onSelectTemplate(tpl) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(18.dp),
                            color = chipSurface,
                            contentColor = colorScheme.onSecondaryContainer,
                            border = BorderStroke(
                                1.dp,
                                if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = colorScheme.primary.copy(alpha = 0.16f),
                                    contentColor = colorScheme.primary,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 34.dp)
                                        .height(30.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 5.dp)
                                    ) {
                                        Text(
                                            text = tpl.badge,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                Text(
                                    text = tpl.title,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontSize = 12.5.sp,
                                        lineHeight = 15.sp
                                    ),
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolsFeatureCard(
    title: String,
    subtitle: String,
    badgeText: String,
    @DrawableRes iconRes: Int? = null,
    surfaceColor: Color,
    borderBrush: androidx.compose.ui.graphics.Brush,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = surfaceColor,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.dp, borderBrush),
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.primaryContainer,
                contentColor = colorScheme.onPrimaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (iconRes != null) {
                        Icon(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
