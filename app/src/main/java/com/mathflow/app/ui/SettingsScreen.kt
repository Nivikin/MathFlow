package com.mathflow.app.ui

import android.os.Build
import com.mathflow.app.BuildConfig
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.data.AppSettings
import com.mathflow.app.data.CrashReportManager
import com.mathflow.app.data.SettingsRepository
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.MathFlowTopBar
import com.mathflow.app.ui.components.LiquidTogglePill
import com.mathflow.app.ui.theme.AccentPalette
import com.mathflow.app.ui.theme.AppLocaleManager
import com.mathflow.app.ui.theme.resolveColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settingsRepository: SettingsRepository,
    settings: AppSettings,
    onBack: () -> Unit,
    onReplayOnboarding: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var crashReport by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        crashReport = withContext(Dispatchers.IO) {
            CrashReportManager.readPendingReport(context)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            MathFlowTopBar(
                title = stringResource(R.string.settings_title),
                onBack = onBack
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Language section (instant switch on Android 26+ + LocaleManager sync on API 33+)
            SettingsGroup(
                title = stringResource(R.string.settings_lang_group),
                description = stringResource(R.string.settings_lang_desc)
            ) {
                SegmentedPillRow(
                    options = listOf(
                        "SYSTEM" to stringResource(R.string.settings_lang_system),
                        "RU" to stringResource(R.string.settings_lang_ru),
                        "EN" to stringResource(R.string.settings_lang_en)
                    ),
                    selectedValue = settings.appLanguage,
                    onSelect = { langId ->
                        AppLocaleManager.syncSystemApplicationLocales(context, langId)
                        scope.launch { settingsRepository.setAppLanguage(langId) }
                    }
                )
            }

            // Section 1: Appearance & Themes (One UI 9 live mini-previews + Liquid slider)
            SettingsGroup(
                title = stringResource(R.string.settings_theme_group),
                description = stringResource(R.string.settings_theme_desc)
            ) {
                SegmentedPillRow(
                    options = listOf(
                        "SYSTEM" to stringResource(R.string.settings_theme_system),
                        "LIGHT" to stringResource(R.string.settings_theme_light),
                        "DARK" to stringResource(R.string.settings_theme_dark),
                        "AMOLED" to "AMOLED"
                    ),
                    selectedValue = settings.themeMode,
                    onSelect = { modeId -> scope.launch { settingsRepository.setThemeMode(modeId) } }
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "SYSTEM" to stringResource(R.string.settings_theme_system_tile),
                        "LIGHT" to stringResource(R.string.settings_theme_light),
                        "DARK" to stringResource(R.string.settings_theme_dark),
                        "AMOLED" to "AMOLED"
                    ).forEach { (modeId, label) ->
                        val previewColors = resolveColorScheme(
                            themeMode = modeId,
                            accentPalette = settings.accentPalette,
                            dynamicColor = settings.dynamicColor,
                            systemDark = systemDark,
                            context = context
                        )
                        ThemePreviewTile(
                            label = label,
                            selected = settings.themeMode == modeId,
                            bg = previewColors.background,
                            card = previewColors.surface,
                            accent = previewColors.primary,
                            keyBg = previewColors.surfaceVariant,
                            modifier = Modifier.weight(1f),
                            onClick = { scope.launch { settingsRepository.setThemeMode(modeId) } }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.settings_accent_color),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AccentPalette.entries.forEach { palette ->
                        val selected = !settings.dynamicColor && settings.accentPalette == palette.id
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    scope.launch {
                                        settingsRepository.setDynamicColor(false)
                                        settingsRepository.setAccentPalette(palette.id)
                                    }
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(palette.swatchColor)
                                    .then(
                                        if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                        else Modifier.border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), CircleShape)
                                    )
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = palette.label.substringAfter(' '),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_dynamic_color_title),
                    subtitle = if (dynamicSupported) stringResource(R.string.settings_dynamic_color_sub_ok) else stringResource(R.string.settings_dynamic_color_sub_old),
                    checked = settings.dynamicColor && dynamicSupported,
                    enabled = dynamicSupported,
                    onCheckedChange = { enabled ->
                        scope.launch { settingsRepository.setDynamicColor(enabled) }
                    }
                )
            }

            // Section 2: Calculations
            SettingsGroup(
                title = stringResource(R.string.settings_calc_group),
                description = stringResource(R.string.settings_calc_desc)
            ) {
                Text(
                    stringResource(R.string.settings_angle_unit),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                SegmentedPillRow(
                    options = listOf("DEG" to "DEG", "RAD" to "RAD", "GRAD" to "GRAD"),
                    selectedValue = settings.angleMode,
                    onSelect = { value -> scope.launch { settingsRepository.setAngleMode(value) } }
                )

                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.settings_number_format),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                SegmentedPillRow(
                    options = listOf("NORM" to "NORM", "FIX" to "FIX", "SCI" to "SCI", "ENG" to "ENG"),
                    selectedValue = settings.numberFormatMode,
                    onSelect = { value -> scope.launch { settingsRepository.setNumberFormatMode(value) } }
                )

                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.settings_precision),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                SegmentedPillRow(
                    options = listOf(2 to "2", 4 to "4", 6 to "6", 8 to "8", 10 to "10", 12 to "12", 15 to "15"),
                    selectedValue = settings.precision,
                    onSelect = { value -> scope.launch { settingsRepository.setPrecision(value) } }
                )

                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.settings_decimal_sep),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                SegmentedPillRow(
                    options = listOf(
                        "," to stringResource(R.string.settings_decimal_comma),
                        "." to stringResource(R.string.settings_decimal_dot)
                    ),
                    selectedValue = settings.decimalSeparator,
                    onSelect = { value -> scope.launch { settingsRepository.setDecimalSeparator(value) } }
                )

                Spacer(Modifier.height(10.dp))
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_grouping_title),
                    subtitle = stringResource(R.string.settings_grouping_sub),
                    checked = settings.groupingEnabled,
                    enabled = true,
                    onCheckedChange = { enabled ->
                        scope.launch { settingsRepository.setGroupingEnabled(enabled) }
                    }
                )
                Spacer(Modifier.height(6.dp))
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_repeat_eq_title),
                    subtitle = stringResource(R.string.settings_repeat_eq_sub),
                    checked = settings.repeatEqualsEnabled,
                    enabled = true,
                    onCheckedChange = { enabled ->
                        scope.launch { settingsRepository.setRepeatEqualsEnabled(enabled) }
                    }
                )
                Spacer(Modifier.height(6.dp))
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_implicit_mult_title),
                    subtitle = if (settings.implicitMultHigherPrecedence) stringResource(R.string.settings_implicit_mult_high) else stringResource(R.string.settings_implicit_mult_ltr),
                    checked = settings.implicitMultHigherPrecedence,
                    enabled = true,
                    onCheckedChange = { enabled ->
                        scope.launch { settingsRepository.setImplicitMultHigherPrecedence(enabled) }
                    }
                )
            }

            // Section 3: Keyboard & Ergonomics
            SettingsGroup(
                title = stringResource(R.string.settings_kb_group),
                description = stringResource(R.string.settings_kb_desc)
            ) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_haptics_title),
                    subtitle = stringResource(R.string.settings_haptics_sub),
                    checked = settings.hapticsEnabled,
                    enabled = true,
                    onCheckedChange = { enabled ->
                        scope.launch { settingsRepository.setHapticsEnabled(enabled) }
                    }
                )
                Spacer(Modifier.height(6.dp))
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_sound_title),
                    subtitle = stringResource(R.string.settings_sound_sub),
                    checked = settings.soundEnabled,
                    enabled = true,
                    onCheckedChange = { enabled ->
                        scope.launch { settingsRepository.setSoundEnabled(enabled) }
                    }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.settings_kb_height),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                SegmentedPillRow(
                    options = listOf(
                        "COMPACT" to stringResource(R.string.settings_kb_compact),
                        "STANDARD" to stringResource(R.string.settings_kb_standard),
                        "LARGE" to stringResource(R.string.settings_kb_large)
                    ),
                    selectedValue = settings.keypadHeightMode,
                    onSelect = { value -> scope.launch { settingsRepository.setKeypadHeightMode(value) } }
                )
            }

            SettingsGroup(
                title = stringResource(R.string.settings_about_group),
                description = stringResource(R.string.settings_about_desc)
            ) {
                Text(
                    stringResource(R.string.settings_about_offline_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onReplayOnboarding,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(stringResource(R.string.settings_replay_onboarding), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val savedCrash = crashReport
                if (savedCrash != null) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                stringResource(R.string.settings_crash_saved),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(CrashReportManager.buildShareIntent(savedCrash))
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.settings_crash_send), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                TextButton(
                                    onClick = {
                                        crashReport = null
                                        scope.launch(Dispatchers.IO) {
                                            CrashReportManager.clearPendingReport(context)
                                        }
                                    },
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Text(stringResource(R.string.common_delete), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    description: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun ThemePreviewTile(
    label: String,
    selected: Boolean,
    bg: Color,
    card: Color,
    accent: Color,
    keyBg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(2.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            shape = RoundedCornerShape(14.dp),
            color = bg,
            border = BorderStroke(
                width = if (selected) 2.2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            )
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(6.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(card)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(keyBg)
                    )
                    Box(
                        modifier = Modifier
                            .width(18.dp)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(accent)
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun <T> SegmentedPillRow(
    options: List<Pair<T, String>>,
    selectedValue: T,
    onSelect: (T) -> Unit
) {
    if (options.isEmpty()) return
    val current = options.firstOrNull { it.first == selectedValue } ?: options.first()
    LiquidSegmentedSlider(
        options = options,
        selected = current,
        label = { it.second },
        onSelect = { onSelect(it.first) },
        modifier = Modifier.fillMaxWidth(),
        height = 36.dp,
        cornerRadius = 14.dp,
        fontSize = 11.sp
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val onLabel = stringResource(R.string.common_on)
        val offLabel = stringResource(R.string.common_off)
        LiquidTogglePill(
            options = listOf(false, true),
            selected = checked,
            label = { if (it) onLabel else offLabel },
            onSelect = { target ->
                if (enabled && target != checked) {
                    onCheckedChange(target)
                }
            },
            height = 34.dp,
            fontSize = 11.5.sp,
            horizontalItemPadding = 8.dp,
            enabled = enabled,
            modifier = Modifier.width(118.dp)
        )
    }
}
