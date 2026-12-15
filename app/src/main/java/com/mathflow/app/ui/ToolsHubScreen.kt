package com.mathflow.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.UnitConverter
import com.mathflow.app.ui.components.MathFlowChromeTokens
import com.mathflow.app.ui.theme.currentLiquidPalette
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
    val keywords: String = "",
    @param:DrawableRes val iconRes: Int? = null,
    val onClick: () -> Unit
)

private data class SpotlightFunctionItem(
    val insertText: String,
    val title: String,
    val description: String,
    val keywords: String
)

private val SPOTLIGHT_FUNCTIONS = listOf(
    SpotlightFunctionItem("gcd(", "gcd / НОД", "Наибольший общий делитель", "gcd нод делитель"),
    SpotlightFunctionItem("lcm(", "lcm / НОК", "Наименьшее общее кратное", "lcm нок кратное"),
    SpotlightFunctionItem("nCr(", "nCr", "Число сочетаний C(n, k)", "ncr сочетания комбинаторика"),
    SpotlightFunctionItem("nPr(", "nPr", "Число размещений A(n, k)", "npr размещения комбинаторика"),
    SpotlightFunctionItem("hypot(", "hypot", "Гипотенуза √(a² + b²)", "hypot гипотенуза пифагор"),
    SpotlightFunctionItem("log2(", "log₂", "Двоичный логарифм", "log2 логарифм двоичный"),
    SpotlightFunctionItem("diff(", "diff", "Символьная производная", "diff производная d/dx"),
    SpotlightFunctionItem("int(", "int", "Неопределённый интеграл", "int интеграл первообразная"),
    SpotlightFunctionItem("defint(", "defint", "Определённый интеграл", "defint площадь интеграл"),
    SpotlightFunctionItem("limit(", "limit", "Предел функции", "limit lim предел"),
    SpotlightFunctionItem("sum(", "sum", "Конечная сумма Σ", "sum сумма ряд"),
    SpotlightFunctionItem("prod(", "prod", "Конечное произведение Π", "prod произведение"),
    SpotlightFunctionItem("det(", "det", "Определитель матрицы", "det определитель матрица"),
    SpotlightFunctionItem("dot(", "dot", "Скалярное произведение векторов", "dot скалярное вектор"),
    SpotlightFunctionItem("cross(", "cross", "Векторное произведение", "cross векторное вектор"),
    SpotlightFunctionItem("mod(", "mod", "Остаток от деления", "mod остаток деление"),
    SpotlightFunctionItem("clamp(", "clamp", "Ограничение числа в диапазоне", "clamp диапазон мин макс"),
    SpotlightFunctionItem("lerp(", "lerp", "Линейная интерполяция", "lerp интерполяция")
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
    onInsertExpression: (String) -> Unit = {},
    onOpenSettings: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val liquid = currentLiquidPalette()
    val isDark = liquid.isDark
    val isAmoled = liquid.isAmoled
    val cardSurface = remember(colorScheme, isDark, isAmoled) {
        liquidGlassSurfaceColor(colorScheme, isDark, isAmoled, alpha = if (isDark) 0.78f else 0.90f)
    }
    val cardBorder = remember(isDark) { liquidGlassBorderBrush(isDark) }

    var searchQuery by rememberSaveable { mutableStateOf("") }

    val studioItems = listOf(
        HubTileItem("Живой лист", "Связанные строки и единицы", "≡", "лист блокнот soulver переменные скраббинг смета ом", onClick = onOpenLiveSheet),
        HubTileItem("Графики 2D", "Касательная, ∫ₐᵇ и слайдеры", "f(x)", "график функция desmos полярные параметрические интеграл", onClick = onOpenGraph),
        HubTileItem("3D-поверхности", "z = f(x, y), срезы и ∇f", "z(x,y)", "3d поверхность градиент срез плоскость", onClick = onOpenSurface3D),
        HubTileItem("Триг. круг", "Углы, sin / cos и корни", "sin", "тригонометрия окружность sin cos tan cot радианы", onClick = onOpenTrigCircle)
    )
    val mathItems = listOf(
        HubTileItem("Планиметрия", "Треугольники и матрицы 2×2", "△", "треугольник геометрия матрица 2x2 собственные определитель", onClick = onOpenGeometry2D),
        HubTileItem("3D-геометрия", "10 фигур с развёртками", "3D", "шар конус цилиндр куб пирамида призма объём площадь", iconRes = R.drawable.ic_geometry_3d, onClick = onOpenGeometry3D),
        HubTileItem("Высший анализ", "∂f/∂x, ∇f, ОДУ и Тейлор", "∇f", "частная производная градиент оду rk4 эйлер тейлор", onClick = onOpenAdvancedAnalysis),
        HubTileItem("Статистика", "Регрессия, t-тест, χ²", "∑x", "статистика регрессия гипотезы дисперсия p-value", onClick = onOpenStats)
    )
    val utilityItems = listOf(
        HubTileItem("Битовый", "Сетка битов, HEX / BIN", "0x", "биты hex bin oct uint int and or xor сдвиг программист", onClick = onOpenBitwise),
        HubTileItem(
            "Переменные",
            if (variableCount > 0) "Сохранено: $variableCount" else "Память формул и констант",
            "x=",
            "переменные память константы блокнот",
            onClick = onOpenVariables
        ),
        HubTileItem("Конвертер", "25 категорий величин", "⇄", "конвертер перевод единицы длина масса температура скорость", onClick = onOpenConverter),
        HubTileItem("Финансы", "Ипотека, кредит, вклад, НДС", "₽", "финансы ипотека кредит вклад проценты скидка ндс", iconRes = R.drawable.ic_finance, onClick = onOpenFinance)
    )

    val allStudios = listOf(
        HubTileItem("Сканер и рукописный ввод", "Камера или рисование пальцем", "OCR", "камера фото сканер рукописный рисовать comer latex", iconRes = R.drawable.ic_camera_scan, onClick = onOpenScanner)
    ) + studioItems + mathItems + utilityItems

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Студия MathFlow",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onOpenSettings, modifier = Modifier.size(44.dp)) {
                Icon(painterResource(R.drawable.ic_settings), contentDescription = "Настройки")
            }
        }

        // Spotlight quick search across studios, 25 converter categories, templates & functions
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    "Поиск: график, НДС, км, матрица, gcd…",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = "Очистить поиск")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp)
        )

        val q = searchQuery.trim().lowercase()
        if (q.isNotEmpty()) {
            val matchedStudios = allStudios.filter {
                q in it.title.lowercase() || q in it.subtitle.lowercase() || q in it.keywords.lowercase()
            }
            val matchedConverters = remember(q) { UnitConverter.filterCategories(q) }
            val matchedTemplates = QuickToolTemplate.entries.filter {
                q in it.title.lowercase() || q in it.badge.lowercase()
            }
            val matchedFunctions = SPOTLIGHT_FUNCTIONS.filter {
                q in it.title.lowercase() || q in it.description.lowercase() || q in it.keywords.lowercase()
            }

            if (matchedStudios.isEmpty() && matchedConverters.isEmpty() && matchedTemplates.isEmpty() && matchedFunctions.isEmpty()) {
                Text(
                    text = "Ничего не найдено по запросу «$searchQuery»",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp)
                )
            } else {
                if (matchedStudios.isNotEmpty()) {
                    HubSection(
                        title = "Студии и инструменты",
                        items = matchedStudios,
                        surfaceColor = cardSurface,
                        borderBrush = cardBorder
                    )
                }
                if (matchedConverters.isNotEmpty()) {
                    HubSection(
                        title = "Конвертер величин",
                        items = matchedConverters.take(6).map { cat ->
                            HubTileItem(
                                title = cat.title,
                                subtitle = "Открыть в конвертере",
                                badge = "⇄",
                                onClick = onOpenConverter
                            )
                        },
                        surfaceColor = cardSurface,
                        borderBrush = cardBorder
                    )
                }
                if (matchedTemplates.isNotEmpty() || matchedFunctions.isNotEmpty()) {
                    val quickInserts = matchedTemplates.map { tpl ->
                        HubTileItem(
                            title = tpl.title,
                            subtitle = "Вставить 2D-шаблон",
                            badge = tpl.badge,
                            onClick = { onSelectTemplate(tpl) }
                        )
                    } + matchedFunctions.take(6).map { fn ->
                        HubTileItem(
                            title = fn.title,
                            subtitle = fn.description,
                            badge = "f(x)",
                            onClick = { onInsertExpression(fn.insertText) }
                        )
                    }
                    HubSection(
                        title = "Вставить в калькулятор",
                        items = quickInserts,
                        surfaceColor = cardSurface,
                        borderBrush = cardBorder
                    )
                }
            }
        } else {
            // Hero card: Camera + Handwriting CoMER OCR
            HeroFeatureCard(
                title = "Сканер и рукописный ввод",
                subtitle = "Фото камерой или рисование формулы пальцем · 100% офлайн",
                iconRes = R.drawable.ic_camera_scan,
                surfaceColor = cardSurface,
                borderBrush = cardBorder,
                onClick = onOpenScanner
            )

            HubSection(
                title = "Интерактивные студии",
                items = studioItems,
                surfaceColor = cardSurface,
                borderBrush = cardBorder
            )

            HubSection(
                title = "Геометрия и высшая математика",
                items = mathItems,
                surfaceColor = cardSurface,
                borderBrush = cardBorder
            )

            HubSection(
                title = "Инженерия и повседневные",
                items = utilityItems,
                surfaceColor = cardSurface,
                borderBrush = cardBorder
            )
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
        shape = RoundedCornerShape(MathFlowChromeTokens.CardRadius),
        color = surfaceColor,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.2.dp, colorScheme.primary.copy(alpha = 0.42f)),
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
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
                    maxLines = 2,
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
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { item ->
                    Surface(
                        onClick = item.onClick,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        shape = RoundedCornerShape(MathFlowChromeTokens.CardRadius),
                        color = surfaceColor,
                        contentColor = colorScheme.onSurface,
                        border = BorderStroke(1.dp, borderBrush),
                        shadowElevation = 0.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.primaryContainer,
                                contentColor = colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 38.dp)
                                    .height(34.dp)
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
                                style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.labelSmall.copy(lineHeight = 15.sp),
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (pair.size == 1) {
                    Box(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
