package com.mathflow.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.mathflow.app.R
import com.mathflow.app.ui.theme.currentLiquidPalette

object MathFlowChromeTokens {
    val CardRadius: Dp = 22.dp
    val ScreenHorizontalPadding: Dp = 14.dp
    val CardInnerPadding: Dp = 14.dp
    val SegmentedHeight: Dp = 36.dp
    val SegmentedCornerRadius: Dp = 18.dp
    val HeaderActionHeight: Dp = 34.dp
}

/**
 * Unified top navigation bar shared across MathFlow tools & studio screens so back targets,
 * title typography, spacing, and trailing pills stay 100% consistent across the app.
 */
@Composable
fun MathFlowTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(start = 6.dp, end = 14.dp, top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_back),
                contentDescription = stringResource(R.string.common_back)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = actions
        )
    }
}

/**
 * Unified Liquid Glass pill button for top bars & card headers, visually matching
 * [LiquidTogglePill] and [LiquidScrollableTabRibbon].
 */
@Composable
fun LiquidHeaderActionPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    height: Dp = MathFlowChromeTokens.HeaderActionHeight
) {
    val colorScheme = MaterialTheme.colorScheme
    val palette = currentLiquidPalette()

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (emphasized) colorScheme.primaryContainer else palette.actionSurface,
        contentColor = if (emphasized) colorScheme.onPrimaryContainer else colorScheme.onSurface,
        border = if (emphasized) null else BorderStroke(1.dp, palette.cardBorder),
        modifier = modifier.defaultMinSize(minHeight = height)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Standard Liquid Glass container card with unified 22.dp radius, glass fill, and hairline border.
 */
@Composable
fun LiquidPanelCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = MathFlowChromeTokens.CardRadius,
    content: @Composable () -> Unit
) {
    val palette = currentLiquidPalette()

    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = palette.cardSurface,
        border = BorderStroke(1.dp, palette.cardBorder),
        modifier = modifier
    ) {
        content()
    }
}
