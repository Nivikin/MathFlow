package com.mathflow.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.mathflow.app.engine.EngineStrings
import kotlinx.coroutines.delay

/**
 * Shared clipboard & feedback banner controller replacing duplicated ClipboardManager
 * boilerplate across MathFlow studio screens.
 */
@Stable
class CopyFeedbackController(
    private val context: Context,
    private val haptic: HapticFeedback,
    private val clipLabel: String
) {
    var message by mutableStateOf(EngineStrings.t("Скопировано", "Copied"))
        private set
    var bannerNonce by mutableIntStateOf(0)
        private set

    fun copy(text: String, toastMessage: String = EngineStrings.t("Скопировано", "Copied")) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        copyToClipboard(context, clipLabel, clean)
        message = toastMessage
        bannerNonce += 1
    }

    internal fun dismiss() {
        bannerNonce = 0
    }

    companion object {
        fun copyToClipboard(context: Context, label: String, text: String) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        }
    }
}

@Composable
fun rememberCopyController(clipLabel: String = "MathFlow"): CopyFeedbackController {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val controller = remember(context, haptic, clipLabel) {
        CopyFeedbackController(context, haptic, clipLabel)
    }
    LaunchedEffect(controller.bannerNonce) {
        if (controller.bannerNonce > 0) {
            delay(1300L)
            controller.dismiss()
        }
    }
    return controller
}

@Composable
fun CopyFeedbackBanner(
    controller: CopyFeedbackController,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = controller.bannerNonce > 0,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = colorScheme.inverseSurface,
            contentColor = colorScheme.inverseOnSurface
        ) {
            Text(
                text = controller.message,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}
