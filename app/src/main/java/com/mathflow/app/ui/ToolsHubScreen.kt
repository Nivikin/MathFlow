package com.mathflow.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.engine.EngineStrings
import com.mathflow.app.engine.UnitConverter
import com.mathflow.app.ui.components.MathFlowChromeTokens
import com.mathflow.app.ui.theme.currentLiquidPalette
import com.mathflow.app.ui.theme.liquidGlassBorderBrush
import com.mathflow.app.ui.theme.liquidGlassSurfaceColor

enum class QuickToolTemplate(
    private val titleRu: String,
    private val titleEn: String,
    val badge: String
) {
    SYSTEM("Система", "System", "{ }"),
    MATRIX("Матрица", "Matrix", "[ ]"),
    DERIVATIVE("Производная", "Derivative", "d/dx"),
    INTEGRAL("Интеграл", "Integral", "∫");

    val title: String get() = EngineStrings.t(titleRu, titleEn)
    internal val searchTerms: String get() = "$titleRu $titleEn $badge"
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
    val fixedTitle: String? = null,
    @param:StringRes val titleRes: Int? = null,
    @param:StringRes val descriptionRes: Int,
    val keywords: String
)

private val SPOTLIGHT_FUNCTIONS = listOf(
    SpotlightFunctionItem("gcd(", titleRes = R.string.hub_fn_gcd_title, descriptionRes = R.string.hub_fn_gcd_desc, keywords = "gcd нод делитель greatest common divisor"),
    SpotlightFunctionItem("lcm(", titleRes = R.string.hub_fn_lcm_title, descriptionRes = R.string.hub_fn_lcm_desc, keywords = "lcm нок кратное least common multiple"),
    SpotlightFunctionItem("nCr(", fixedTitle = "nCr", descriptionRes = R.string.hub_fn_ncr_desc, keywords = "ncr сочетания комбинаторика combinations combinatorics"),
    SpotlightFunctionItem("nPr(", fixedTitle = "nPr", descriptionRes = R.string.hub_fn_npr_desc, keywords = "npr размещения комбинаторика permutations combinatorics"),
    SpotlightFunctionItem("hypot(", fixedTitle = "hypot", descriptionRes = R.string.hub_fn_hypot_desc, keywords = "hypot гипотенуза пифагор hypotenuse pythagoras"),
    SpotlightFunctionItem("log2(", fixedTitle = "log₂", descriptionRes = R.string.hub_fn_log2_desc, keywords = "log2 логарифм двоичный binary logarithm"),
    SpotlightFunctionItem("diff(", fixedTitle = "diff", descriptionRes = R.string.hub_fn_diff_desc, keywords = "diff производная d/dx derivative symbolic"),
    SpotlightFunctionItem("int(", fixedTitle = "int", descriptionRes = R.string.hub_fn_int_desc, keywords = "int интеграл первообразная indefinite integral antiderivative"),
    SpotlightFunctionItem("defint(", fixedTitle = "defint", descriptionRes = R.string.hub_fn_defint_desc, keywords = "defint площадь интеграл definite integral area"),
    SpotlightFunctionItem("limit(", fixedTitle = "limit", descriptionRes = R.string.hub_fn_limit_desc, keywords = "limit lim предел"),
    SpotlightFunctionItem("sum(", fixedTitle = "sum", descriptionRes = R.string.hub_fn_sum_desc, keywords = "sum сумма ряд finite series sigma"),
    SpotlightFunctionItem("prod(", fixedTitle = "prod", descriptionRes = R.string.hub_fn_prod_desc, keywords = "prod произведение finite product"),
    SpotlightFunctionItem("det(", fixedTitle = "det", descriptionRes = R.string.hub_fn_det_desc, keywords = "det определитель матрица determinant matrix"),
    SpotlightFunctionItem("dot(", fixedTitle = "dot", descriptionRes = R.string.hub_fn_dot_desc, keywords = "dot скалярное вектор dot product vector"),
    SpotlightFunctionItem("cross(", fixedTitle = "cross", descriptionRes = R.string.hub_fn_cross_desc, keywords = "cross векторное вектор cross product vector"),
    SpotlightFunctionItem("mod(", fixedTitle = "mod", descriptionRes = R.string.hub_fn_mod_desc, keywords = "mod остаток деление remainder modulo"),
    SpotlightFunctionItem("clamp(", fixedTitle = "clamp", descriptionRes = R.string.hub_fn_clamp_desc, keywords = "clamp диапазон мин макс range min max"),
    SpotlightFunctionItem("lerp(", fixedTitle = "lerp", descriptionRes = R.string.hub_fn_lerp_desc, keywords = "lerp интерполяция linear interpolation")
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
        HubTileItem(
            stringResource(R.string.hub_tile_live_sheet_title),
            stringResource(R.string.hub_tile_live_sheet_subtitle),
            "≡",
            "лист блокнот soulver переменные скраббинг смета ом live sheet notebook variables scrubbing units estimate ohm",
            onClick = onOpenLiveSheet
        ),
        HubTileItem(
            stringResource(R.string.hub_tile_graph_title),
            stringResource(R.string.hub_tile_graph_subtitle),
            "f(x)",
            "график функция desmos полярные параметрические интеграл graph plot function polar parametric integral tangent slider",
            onClick = onOpenGraph
        ),
        HubTileItem(
            stringResource(R.string.hub_tile_surface3d_title),
            stringResource(R.string.hub_tile_surface3d_subtitle),
            "z(x,y)",
            "3d поверхность градиент срез плоскость surface gradient slice plane contour",
            onClick = onOpenSurface3D
        ),
        HubTileItem(
            stringResource(R.string.hub_tile_trig_title),
            stringResource(R.string.hub_tile_trig_subtitle),
            "sin",
            "тригонометрия окружность sin cos tan cot радианы trig trigonometry unit circle radians angles roots",
            onClick = onOpenTrigCircle
        )
    )
    val mathItems = listOf(
        HubTileItem(
            stringResource(R.string.hub_tile_geo2d_title),
            stringResource(R.string.hub_tile_geo2d_subtitle),
            "△",
            "треугольник геометрия матрица 2x2 собственные определитель triangle geometry planar matrix eigenvalues determinant",
            onClick = onOpenGeometry2D
        ),
        HubTileItem(
            stringResource(R.string.hub_tile_geo3d_title),
            stringResource(R.string.hub_tile_geo3d_subtitle),
            "3D",
            "шар конус цилиндр куб пирамида призма объём площадь sphere cone cylinder cube pyramid prism volume area net",
            iconRes = R.drawable.ic_geometry_3d,
            onClick = onOpenGeometry3D
        ),
        HubTileItem(
            stringResource(R.string.hub_tile_analysis_title),
            stringResource(R.string.hub_tile_analysis_subtitle),
            "∇f",
            "частная производная градиент оду rk4 эйлер тейлор partial derivative gradient ode euler taylor calculus analysis",
            onClick = onOpenAdvancedAnalysis
        ),
        HubTileItem(
            stringResource(R.string.hub_tile_stats_title),
            stringResource(R.string.hub_tile_stats_subtitle),
            "∑x",
            "статистика регрессия гипотезы дисперсия p-value statistics regression hypothesis variance distribution",
            onClick = onOpenStats
        )
    )
    val utilityItems = listOf(
        HubTileItem(
            stringResource(R.string.hub_tile_bitwise_title),
            stringResource(R.string.hub_tile_bitwise_subtitle),
            "0x",
            "биты hex bin oct uint int and or xor сдвиг программист bitwise bits shift programmer",
            onClick = onOpenBitwise
        ),
        HubTileItem(
            stringResource(R.string.hub_tile_vars_title),
            if (variableCount > 0) stringResource(R.string.hub_tile_vars_saved, variableCount) else stringResource(R.string.hub_tile_vars_subtitle),
            "x=",
            "переменные память константы блокнот variables memory constants formula",
            onClick = onOpenVariables
        ),
        HubTileItem(
            stringResource(R.string.hub_tile_converter_title),
            stringResource(R.string.hub_tile_converter_subtitle),
            "⇄",
            "конвертер перевод единицы длина масса температура скорость converter units length mass temperature speed",
            onClick = onOpenConverter
        ),
        HubTileItem(
            stringResource(R.string.hub_tile_finance_title),
            stringResource(R.string.hub_tile_finance_subtitle),
            "₽",
            "финансы ипотека кредит вклад проценты скидка ндс finance mortgage loan deposit interest discount vat tax",
            iconRes = R.drawable.ic_finance,
            onClick = onOpenFinance
        )
    )

    val allStudios = listOf(
        HubTileItem(
            stringResource(R.string.hub_hero_scanner_title),
            stringResource(R.string.hub_tile_scanner_subtitle),
            "OCR",
            "камера фото сканер рукописный рисовать comer latex camera photo scanner handwriting draw ocr",
            iconRes = R.drawable.ic_camera_scan,
            onClick = onOpenScanner
        )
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
                text = stringResource(R.string.hub_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onOpenSettings, modifier = Modifier.size(44.dp)) {
                Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.hub_cd_settings))
            }
        }

        // Spotlight quick search across studios, 25 converter categories, templates & functions
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    stringResource(R.string.hub_search_placeholder),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.hub_cd_clear_search))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp)
        )

        val q = searchQuery.trim().lowercase()
        if (q.isNotEmpty()) {
            val resolvedFunctions = SPOTLIGHT_FUNCTIONS.map { fn ->
                Triple(
                    fn,
                    fn.titleRes?.let { stringResource(it) } ?: fn.fixedTitle.orEmpty(),
                    stringResource(fn.descriptionRes)
                )
            }
            val matchedStudios = allStudios.filter {
                q in it.title.lowercase() || q in it.subtitle.lowercase() || q in it.keywords.lowercase()
            }
            val matchedConverters = remember(q) { UnitConverter.filterCategories(q) }
            val matchedTemplates = QuickToolTemplate.entries.filter {
                q in it.searchTerms.lowercase()
            }
            val matchedFunctions = resolvedFunctions.filter { (fn, title, desc) ->
                q in title.lowercase() || q in desc.lowercase() || q in fn.keywords.lowercase()
            }

            if (matchedStudios.isEmpty() && matchedConverters.isEmpty() && matchedTemplates.isEmpty() && matchedFunctions.isEmpty()) {
                Text(
                    text = stringResource(R.string.hub_search_empty, searchQuery),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp)
                )
            } else {
                if (matchedStudios.isNotEmpty()) {
                    HubSection(
                        title = stringResource(R.string.hub_section_studios_and_tools),
                        items = matchedStudios,
                        surfaceColor = cardSurface,
                        borderBrush = cardBorder
                    )
                }
                if (matchedConverters.isNotEmpty()) {
                    val openInConverterLabel = stringResource(R.string.hub_open_in_converter)
                    HubSection(
                        title = stringResource(R.string.hub_section_converter),
                        items = matchedConverters.take(6).map { cat ->
                            HubTileItem(
                                title = cat.title,
                                subtitle = openInConverterLabel,
                                badge = "⇄",
                                onClick = onOpenConverter
                            )
                        },
                        surfaceColor = cardSurface,
                        borderBrush = cardBorder
                    )
                }
                if (matchedTemplates.isNotEmpty() || matchedFunctions.isNotEmpty()) {
                    val insert2dTemplateLabel = stringResource(R.string.hub_insert_2d_template)
                    val quickInserts = matchedTemplates.map { tpl ->
                        HubTileItem(
                            title = tpl.title,
                            subtitle = insert2dTemplateLabel,
                            badge = tpl.badge,
                            onClick = { onSelectTemplate(tpl) }
                        )
                    } + matchedFunctions.take(6).map { (fn, title, desc) ->
                        HubTileItem(
                            title = title,
                            subtitle = desc,
                            badge = "f(x)",
                            onClick = { onInsertExpression(fn.insertText) }
                        )
                    }
                    HubSection(
                        title = stringResource(R.string.hub_section_insert_calc),
                        items = quickInserts,
                        surfaceColor = cardSurface,
                        borderBrush = cardBorder
                    )
                }
            }
        } else {
            // Hero card: Camera + Handwriting CoMER OCR
            HeroFeatureCard(
                title = stringResource(R.string.hub_hero_scanner_title),
                subtitle = stringResource(R.string.hub_hero_scanner_subtitle),
                iconRes = R.drawable.ic_camera_scan,
                surfaceColor = cardSurface,
                borderBrush = cardBorder,
                onClick = onOpenScanner
            )

            HubSection(
                title = stringResource(R.string.hub_section_interactive),
                items = studioItems,
                surfaceColor = cardSurface,
                borderBrush = cardBorder
            )

            HubSection(
                title = stringResource(R.string.hub_section_geometry_math),
                items = mathItems,
                surfaceColor = cardSurface,
                borderBrush = cardBorder
            )

            HubSection(
                title = stringResource(R.string.hub_section_engineering),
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
