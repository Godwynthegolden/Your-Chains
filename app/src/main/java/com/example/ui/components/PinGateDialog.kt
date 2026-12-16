package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.PinModalRequest
import com.example.ui.theme.LocalCadenceColors
import com.example.ui.theme.TimerReadoutMedium
import kotlinx.coroutines.launch

@Composable
fun PinGateDialog(
    request: PinModalRequest,
    onVerifyPin: suspend (String) -> Boolean,
    onVerified: () -> Unit,
    onPinCreated: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val extended = LocalCadenceColors.current
    val haptic = LocalHapticFeedback.current

    var step by remember(request) { mutableIntStateOf(0) }
    var enteredDigits by remember(request) { mutableStateOf("") }
    var firstNewPin by remember(request) { mutableStateOf("") }
    var errorMessage by remember(request) { mutableStateOf<String?>(null) }

    val shakeOffset = remember { Animatable(0f) }

    fun triggerError(message: String) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        errorMessage = message
        enteredDigits = ""
        scope.launch {
            listOf(-18f, 18f, -13f, 13f, -6f, 0f).forEach { target ->
                shakeOffset.animateTo(target, animationSpec = tween(38))
            }
        }
    }

    val titleText = when (request) {
        is PinModalRequest.CreateInitialPin -> if (step == 0) {
            stringResource(R.string.pin_create_title)
        } else {
            stringResource(R.string.pin_confirm_title)
        }

        is PinModalRequest.VerifyToProceed -> stringResource(R.string.pin_verify_title)
        is PinModalRequest.ChangeExistingPin -> when (step) {
            0 -> "Enter Current PIN"
            1 -> "Choose New PIN"
            else -> stringResource(R.string.pin_confirm_title)
        }
    }

    val subtitleText = when (request) {
        is PinModalRequest.CreateInitialPin -> if (step == 0) {
            stringResource(R.string.pin_subtitle_create)
        } else {
            "Re-enter your 4-digit PIN to confirm."
        }

        is PinModalRequest.VerifyToProceed -> request.subtitle
        is PinModalRequest.ChangeExistingPin -> when (step) {
            0 -> "Verify your current Guardian PIN first."
            1 -> "Enter a new 4-digit PIN."
            else -> "Re-enter your new 4-digit PIN to confirm."
        }
    }

    fun handleDigit(digit: String) {
        if (enteredDigits.length >= 4) return
        errorMessage = null
        val next = enteredDigits + digit
        enteredDigits = next
        if (next.length == 4) {
            scope.launch {
                when (request) {
                    is PinModalRequest.VerifyToProceed -> {
                        if (onVerifyPin(next)) {
                            onVerified()
                        } else {
                            triggerError("Incorrect PIN. Try again.")
                        }
                    }

                    is PinModalRequest.CreateInitialPin -> {
                        if (step == 0) {
                            firstNewPin = next
                            enteredDigits = ""
                            step = 1
                        } else {
                            if (next == firstNewPin) {
                                onPinCreated(next, false)
                            } else {
                                firstNewPin = ""
                                step = 0
                                triggerError("PINs did not match. Start again.")
                            }
                        }
                    }

                    is PinModalRequest.ChangeExistingPin -> {
                        when (step) {
                            0 -> {
                                if (onVerifyPin(next)) {
                                    enteredDigits = ""
                                    step = 1
                                } else {
                                    triggerError("Incorrect current PIN.")
                                }
                            }

                            1 -> {
                                firstNewPin = next
                                enteredDigits = ""
                                step = 2
                            }

                            else -> {
                                if (next == firstNewPin) {
                                    onPinCreated(next, true)
                                } else {
                                    firstNewPin = ""
                                    step = 1
                                    triggerError("New PINs did not match. Try again.")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .border(0.75.dp, extended.cardBorder, RoundedCornerShape(28.dp)),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Guardian PIN",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                AnimatedContent(
                    targetState = titleText to subtitleText,
                    transitionSpec = {
                        (fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(200)) { it / 4 }) togetherWith
                            (fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 4 })
                    },
                    label = "pin_step_header"
                ) { (title, subtitle) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = extended.secondaryInk,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                Row(
                    modifier = Modifier.graphicsLayer { translationX = shakeOffset.value },
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    repeat(4) { index ->
                        val filled = index < enteredDigits.length
                        val dotScale by animateFloatAsState(
                            targetValue = if (filled) 1.18f else 1f,
                            animationSpec = spring(dampingRatio = 0.55f, stiffness = 540f),
                            label = "pin_dot_scale_$index"
                        )
                        val dotFill by animateColorAsState(
                            targetValue = if (filled) MaterialTheme.colorScheme.primary else extended.subtleTrack,
                            animationSpec = tween(160),
                            label = "pin_dot_fill_$index"
                        )
                        val dotBorder by animateColorAsState(
                            targetValue = if (filled) MaterialTheme.colorScheme.primary else extended.cardBorder,
                            animationSpec = tween(160),
                            label = "pin_dot_border_$index"
                        )
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer {
                                    scaleX = dotScale
                                    scaleY = dotScale
                                }
                                .clip(CircleShape)
                                .background(dotFill)
                                .border(
                                    width = 1.5.dp,
                                    color = dotBorder,
                                    shape = CircleShape
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = errorMessage ?: " ",
                    style = MaterialTheme.typography.labelMedium,
                    color = extended.locked,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(12.dp))

                val rows = remember {
                    listOf(
                        listOf("1", "2", "3"),
                        listOf("4", "5", "6"),
                        listOf("7", "8", "9"),
                        listOf("", "0", "DEL")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            row.forEach { key ->
                                when (key) {
                                    "" -> Spacer(modifier = Modifier.size(64.dp))
                                    "DEL" -> {
                                        Box(
                                            modifier = Modifier
                                                .size(64.dp)
                                                .clip(CircleShape)
                                                .tactileClickable(pressedScale = 0.88f) {
                                                    if (enteredDigits.isNotEmpty()) {
                                                        enteredDigits = enteredDigits.dropLast(1)
                                                    }
                                                }
                                                .testTag("pin_key_backspace"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                                contentDescription = "Delete digit",
                                                tint = extended.secondaryInk
                                            )
                                        }
                                    }

                                    else -> {
                                        Box(
                                            modifier = Modifier
                                                .size(64.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                                .tactileClickable(pressedScale = 0.88f) {
                                                    handleDigit(key)
                                                }
                                                .testTag("pin_key_$key"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = key,
                                                style = TimerReadoutMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("pin_cancel_button")
                ) {
                    Text(
                        text = if (request is PinModalRequest.CreateInitialPin) "Set Later" else "Cancel",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
