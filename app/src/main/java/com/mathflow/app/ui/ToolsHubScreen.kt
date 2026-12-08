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
import androidx.compose.ui.graphics.Brush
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

private data class HubTileItem(
    val title: String,
    val subtitle: String,
    val badge: String,
    @param:DrawableRes val iconRes: Int? = null,
    val onClick: () -> Unit
)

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
    onOpenLiveSheet: () -> Unit = {},
    onOpenSurface3D: () -> Unit = {},
    onOpenBitwise: () -> Unit = {},
    onOpenGeometry2D: () -> Unit = {},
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
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Студия MathFlow",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Интерактивные графики, 3D, живой лист и сканер офлайн",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(painterResource(R.drawable.ic_settings), contentDescription = "Настройки")
            }
        }

        // Hero card: Camera + Handwriting CoMER OCR
        HeroFeatureCard(
            title = "Сканер и рукописный ввод",
            subtitle = "CoMER офлайн · фото камерой с кропом или рисование формулы пальцем",
            iconRes = R.drawable.ic_camera_scan,
            surfaceColor = cardSurface,
            borderBrush = cardBorder,
            onClick = onOpenScanner
        )

        HubSection(
            title = "Интерактивные студии",
            items = listOf(
                HubTileItem("Живой лист", "Связанные строки + скраббинг", "≡", onClick = onOpenLiveSheet),
                HubTileItem("Графики 2D", "Desmos, касательная, ∫ₐᵇ", "f(x)", onClick = onOpenGraph),
                HubTileItem("3D-поверхности", "Полотно z = f(x, y)", "z(x,y)", onClick = onOpenSurface3D),
                HubTileItem("Триг. круг", "Магнит углов, sin/cos, корни", "sin", onClick = onOpenTrigCircle)
            ),
            surfaceColor = cardSurface,
            borderBrush = cardBorder
        )

        HubSection(
            title = "Геометрия и высшая математика",
            items = listOf(
                HubTileItem("Планиметрия / 2×2", "Треугольники + морфинг матриц", "△", onClick = onOpenGeometry2D),
                HubTileItem("3D-геометрия", "10 фигур + развёртки", "3D", iconRes = R.drawable.ic_geometry_3d, onClick = onOpenGeometry3D),
                HubTileItem("Высший анализ", "∂f/∂x, ∇f, ОДУ RK4, Тейлор", "∇f", onClick = onOpenAdvancedAnalysis),
                HubTileItem("Статистика", "Регрессия, t-тест, χ², p-value", "∑x", onClick = onOpenStats)
            ),
            surfaceColor = cardSurface,
            borderBrush = cardBorder
        )

        HubSection(
            title = "Инженерия и повседневные",
            items = listOf(
                HubTileItem("Битовый (HEX/BIN)", "Кликабельные биты, AND/XOR", "0x", onClick = onOpenBitwise),
                HubTileItem(
                    "Переменные",
                    if (variableCount > 0) "Сохранено: $variableCount · блокнот" else "Блокнот U, R, Z и констант",
                    "x=",
                    onClick = onOpenVariables
                ),
                HubTileItem("Конвертер", "25 категорий величин", "⇄", onClick = onOpenConverter),
                HubTileItem("Финансы", "Ипотека, кредит, вклад, НДС", "₽", iconRes = R.drawable.ic_finance, onClick = onOpenFinance)
            ),
            surfaceColor = cardSurface,
            borderBrush = cardBorder
        )

        // Quick 2D templates directly into calculator
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Быстрые 2D-шаблоны в калькулятор",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurfaceVariant
            )
            QuickToolTemplate.entries.chunked(2).forEach { rowTemplates ->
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
                                    .padding(horizontal = 10.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = colorScheme.primary.copy(alpha = 0.16f),
                                    contentColor = colorScheme.primary,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 34.dp)
                                        .height(28.dp)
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
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp),
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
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
private fun HeroFeatureCard(
    title: String,
    subtitle: String,
    @DrawableRes iconRes: Int,
    surfaceColor: Color,
    borderBrush: Brush,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = surfaceColor,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.2.dp, colorScheme.primary.copy(alpha = 0.42f)),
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
                shape = RoundedCornerShape(16.dp),
                color = colorScheme.primary,
                contentColor = colorScheme.onPrimary,
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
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
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HubSection(
    title: String,
    items: List<HubTileItem>,
    surfaceColor: Color,
    borderBrush: Brush
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onSurfaceVariant
        )
        items.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { item ->
                    Surface(
                        onClick = item.onClick,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(20.dp),
                        color = surfaceColor,
                        contentColor = colorScheme.onSurface,
                        border = BorderStroke(1.dp, borderBrush),
                        shadowElevation = 0.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.primaryContainer,
                                contentColor = colorScheme.onPrimaryContainer,
                                modifier = Modifier.defaultMinSize(minWidth = 38.dp).height(34.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                ) {
                                    if (item.iconRes != null) {
                                        Icon(
                                            painter = painterResource(item.iconRes),
                                            contentDescription = null,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    } else {
                                        Text(
                                            text = item.badge,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp),
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
