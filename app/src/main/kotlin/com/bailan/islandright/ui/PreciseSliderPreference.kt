package com.bailan.islandright.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
internal fun PreciseSliderPreference(
    value: Float,
    onValueChange: (Float) -> Unit,
    title: String,
    valueText: String,
    valueRange: ClosedFloatingPointRange<Float>,
    unit: String,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    var showDialog by remember { mutableStateOf(false) }
    var initialValue by remember { mutableFloatStateOf(value) }

    SliderPreference(
        value = value,
        onValueChange = onValueChange,
        title = title,
        valueText = valueText,
        valueRange = valueRange,
        enabled = enabled,
        onClick = {
            if (enabled) {
                onClick?.invoke()
                initialValue = value
                showDialog = true
            }
        },
    )

    if (showDialog) {
        PreciseValueDialog(
            title = title,
            unit = unit,
            initialValue = initialValue,
            range = valueRange,
            onDismiss = { showDialog = false },
            onConfirm = { newValue ->
                showDialog = false
                onValueChange(newValue.toFloat())
            },
        )
    }
}

@Composable
private fun PreciseValueDialog(
    title: String,
    unit: String,
    initialValue: Float,
    range: ClosedFloatingPointRange<Float>,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val dialogCardColor = if (dark) Color(0xFF2B2B2B) else scheme.surface
    val dialogFieldColor = if (dark) Color(0xFF464646) else scheme.surfaceVariant
    val minValue = range.start.roundToInt()
    val maxValue = range.endInclusive.roundToInt()
    var text by remember(title, initialValue) {
        mutableStateOf(initialValue.roundToInt().toString())
    }
    val parsed = text.trim().toIntOrNull()
    val valid = parsed != null && parsed in minValue..maxValue
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(16.dp)
    val cardShape = RoundedCornerShape(24.dp)

    val submit = {
        if (valid) {
            keyboard?.hide()
            onConfirm(parsed!!)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.32f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .imePadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .clip(cardShape)
                    .background(dialogCardColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                    Text(
                        text = title,
                        modifier = Modifier.fillMaxWidth(),
                        color = scheme.onSurface,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                    BasicTextField(
                        value = text,
                        onValueChange = { next ->
                            if (next.length <= 6 && next.matches(Regex("-?\\d*"))) {
                                text = next
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp)
                            .clip(shape)
                            .background(dialogFieldColor)
                            .border(
                                width = 2.dp,
                                color = if (valid) scheme.primary else Color.Red.copy(alpha = 0.8f),
                                shape = shape,
                            )
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .focusRequester(focusRequester),
                        textStyle = TextStyle(
                            color = scheme.onSurface,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (minValue < 0) KeyboardType.Text else KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        singleLine = true,
                        decorationBox = { innerTextField ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.weight(1f)) {
                                    innerTextField()
                                }
                                Text(
                                    text = unit,
                                    color = scheme.onSurfaceVariantSummary,
                                    fontSize = 14.sp,
                                )
                            }
                        },
                    )
                    if (!valid) {
                        Text(
                            text = "请输入 $minValue ~ $maxValue $unit",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            color = Color.Red.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(shape)
                                .background(dialogFieldColor)
                                .clickable(onClick = onDismiss)
                                .padding(vertical = 13.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "取消",
                                color = scheme.onSurface,
                                fontSize = 16.sp,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(shape)
                                .background(if (valid) scheme.primary else scheme.surfaceVariant)
                                .clickable(enabled = valid, onClick = submit)
                                .padding(vertical = 13.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "确定",
                                color = if (valid) scheme.onPrimary else scheme.disabledOnSurface,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        delay(120)
        focusRequester.requestFocus()
        keyboard?.show()
    }
}
