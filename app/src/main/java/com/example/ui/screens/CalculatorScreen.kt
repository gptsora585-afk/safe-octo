package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.CalcOperator
import com.example.domain.CalculatorEngine
import com.example.domain.CalculatorState
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun CalculatorScreen(
    state: CalculatorState,
    snackbarHostState: SnackbarHostState,
    onDigit: (Char) -> Unit,
    onDecimal: () -> Unit,
    onOperator: (CalcOperator) -> Unit,
    onClear: () -> Unit,
    onBackspace: () -> Unit,
    onToggleSign: () -> Unit,
    onPercent: () -> Unit,
    onEquals: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val backgroundBrush = Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.background,
            MaterialTheme.colorScheme.surface,
        ),
    )

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush),
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val isCompactHeight = maxHeight < 640.dp
            val keySpacing = if (isCompactHeight) 10.dp else 12.dp
            val buttonHeight = ((maxHeight * 0.56f - keySpacing * 4) / 5f).coerceIn(56.dp, 84.dp)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.Bottom,
            ) {
                // Display readout area
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.End,
                ) {
                    if (state.lastHistoryLine.isNotBlank()) {
                        Text(
                            text = state.lastHistoryLine,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("calc_history_text"),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    Text(
                        text = state.expressionText.ifBlank { " " },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 20.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("calc_expression_text"),
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    val formattedDisplay = if (state.isError) {
                        if (state.errorReasonDivZero) {
                            stringResource(R.string.calc_error_div_zero)
                        } else {
                            stringResource(R.string.calc_error_generic)
                        }
                    } else {
                        CalculatorEngine.formatDisplayWithGrouping(state.displayText)
                    }

                    val displayFontSize = when {
                        state.isError -> 28.sp
                        formattedDisplay.length <= 7 -> 62.sp
                        formattedDisplay.length <= 10 -> 48.sp
                        formattedDisplay.length <= 13 -> 38.sp
                        else -> 30.sp
                    }

                    Text(
                        text = formattedDisplay,
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = displayFontSize,
                            lineHeight = displayFontSize * 1.12f,
                            fontWeight = FontWeight.Light,
                        ),
                        color = if (state.isError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onBackground
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("calc_display_text"),
                    )
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    thickness = 1.dp,
                    modifier = Modifier.padding(bottom = 16.dp),
                )

                val clearLabel = if (state.displayText == "0" && state.pendingOperator == null) "AC" else "C"

                // Row 1: AC/C, ±, %, ÷
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(keySpacing),
                ) {
                    CalcKeyButton(
                        label = clearLabel,
                        contentDescriptionText = stringResource(R.string.cd_clear),
                        style = CalcKeyStyle.UTILITY,
                        height = buttonHeight,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("calc_key_clear"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onClear()
                        },
                    )
                    CalcKeyButton(
                        label = "±",
                        contentDescriptionText = stringResource(R.string.cd_toggle_sign),
                        style = CalcKeyStyle.UTILITY,
                        height = buttonHeight,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("calc_key_sign"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleSign()
                        },
                    )
                    CalcKeyButton(
                        label = "%",
                        contentDescriptionText = stringResource(R.string.cd_percent),
                        style = CalcKeyStyle.UTILITY,
                        height = buttonHeight,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("calc_key_percent"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPercent()
                        },
                    )
                    CalcKeyButton(
                        label = "÷",
                        contentDescriptionText = stringResource(R.string.cd_divide),
                        style = if (state.pendingOperator == CalcOperator.DIVIDE && state.isStartingNewNumber) {
                            CalcKeyStyle.OPERATOR_ACTIVE
                        } else {
                            CalcKeyStyle.OPERATOR
                        },
                        height = buttonHeight,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("calc_key_divide"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOperator(CalcOperator.DIVIDE)
                        },
                    )
                }

                Spacer(modifier = Modifier.height(keySpacing))

                // Row 2: 7, 8, 9, ×
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(keySpacing),
                ) {
                    listOf('7', '8', '9').forEach { d ->
                        CalcKeyButton(
                            label = d.toString(),
                            contentDescriptionText = d.toString(),
                            style = CalcKeyStyle.DIGIT,
                            height = buttonHeight,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("calc_key_$d"),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDigit(d)
                            },
                        )
                    }
                    CalcKeyButton(
                        label = "×",
                        contentDescriptionText = stringResource(R.string.cd_multiply),
                        style = if (state.pendingOperator == CalcOperator.MULTIPLY && state.isStartingNewNumber) {
                            CalcKeyStyle.OPERATOR_ACTIVE
                        } else {
                            CalcKeyStyle.OPERATOR
                        },
                        height = buttonHeight,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("calc_key_multiply"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOperator(CalcOperator.MULTIPLY)
                        },
                    )
                }

                Spacer(modifier = Modifier.height(keySpacing))

                // Row 3: 4, 5, 6, −
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(keySpacing),
                ) {
                    listOf('4', '5', '6').forEach { d ->
                        CalcKeyButton(
                            label = d.toString(),
                            contentDescriptionText = d.toString(),
                            style = CalcKeyStyle.DIGIT,
                            height = buttonHeight,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("calc_key_$d"),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDigit(d)
                            },
                        )
                    }
                    CalcKeyButton(
                        label = "−",
                        contentDescriptionText = stringResource(R.string.cd_subtract),
                        style = if (state.pendingOperator == CalcOperator.SUBTRACT && state.isStartingNewNumber) {
                            CalcKeyStyle.OPERATOR_ACTIVE
                        } else {
                            CalcKeyStyle.OPERATOR
                        },
                        height = buttonHeight,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("calc_key_subtract"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOperator(CalcOperator.SUBTRACT)
                        },
                    )
                }

                Spacer(modifier = Modifier.height(keySpacing))

                // Row 4: 1, 2, 3, +
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(keySpacing),
                ) {
                    listOf('1', '2', '3').forEach { d ->
                        CalcKeyButton(
                            label = d.toString(),
                            contentDescriptionText = d.toString(),
                            style = CalcKeyStyle.DIGIT,
                            height = buttonHeight,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("calc_key_$d"),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDigit(d)
                            },
                        )
                    }
                    CalcKeyButton(
                        label = "+",
                        contentDescriptionText = stringResource(R.string.cd_add),
                        style = if (state.pendingOperator == CalcOperator.ADD && state.isStartingNewNumber) {
                            CalcKeyStyle.OPERATOR_ACTIVE
                        } else {
                            CalcKeyStyle.OPERATOR
                        },
                        height = buttonHeight,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("calc_key_add"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOperator(CalcOperator.ADD)
                        },
                    )
                }

                Spacer(modifier = Modifier.height(keySpacing))

                // Row 5: 0, ., ⌫, =
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(keySpacing),
                ) {
                    CalcKeyButton(
                        label = "0",
                        contentDescriptionText = "0",
                        style = CalcKeyStyle.DIGIT,
                        height = buttonHeight,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("calc_key_0"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDigit('0')
                        },
                    )
                    CalcKeyButton(
                        label = ".",
                        contentDescriptionText = stringResource(R.string.cd_decimal),
                        style = CalcKeyStyle.DIGIT,
                        height = buttonHeight,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("calc_key_decimal"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDecimal()
                        },
                    )
                    CalcBackspaceKey(
                        height = buttonHeight,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("calc_key_backspace"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onBackspace()
                        },
                    )
                    CalcKeyButton(
                        label = "=",
                        contentDescriptionText = stringResource(R.string.cd_equals),
                        style = CalcKeyStyle.EQUALS,
                        height = buttonHeight,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("calc_key_equals"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onEquals()
                        },
                    )
                }
            }
        }
    }
}

private enum class CalcKeyStyle {
    DIGIT,
    UTILITY,
    OPERATOR,
    OPERATOR_ACTIVE,
    EQUALS,
}

@Composable
private fun CalcKeyButton(
    label: String,
    contentDescriptionText: String,
    style: CalcKeyStyle,
    height: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(stiffness = 650f),
        label = "calc_key_scale",
    )

    val containerColor = when (style) {
        CalcKeyStyle.DIGIT -> MaterialTheme.colorScheme.surfaceContainer
        CalcKeyStyle.UTILITY -> MaterialTheme.colorScheme.surfaceContainerHigh
        CalcKeyStyle.OPERATOR -> MaterialTheme.colorScheme.primaryContainer
        CalcKeyStyle.OPERATOR_ACTIVE -> MaterialTheme.colorScheme.primary
        CalcKeyStyle.EQUALS -> MaterialTheme.colorScheme.primary
    }

    val contentColor = when (style) {
        CalcKeyStyle.DIGIT -> MaterialTheme.colorScheme.onSurface
        CalcKeyStyle.UTILITY -> MaterialTheme.colorScheme.onSurfaceVariant
        CalcKeyStyle.OPERATOR -> MaterialTheme.colorScheme.onPrimaryContainer
        CalcKeyStyle.OPERATOR_ACTIVE -> MaterialTheme.colorScheme.onPrimary
        CalcKeyStyle.EQUALS -> MaterialTheme.colorScheme.onPrimary
    }

    val borderColor = when (style) {
        CalcKeyStyle.EQUALS, CalcKeyStyle.OPERATOR_ACTIVE -> Color.Transparent
        CalcKeyStyle.OPERATOR -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    val shape = RoundedCornerShape(22.dp)

    Surface(
        modifier = modifier
            .height(height)
            .scale(scale)
            .clip(shape)
            .semantics { contentDescription = contentDescriptionText }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick,
            ),
        shape = shape,
        color = containerColor,
        border = if (borderColor != Color.Transparent) BorderStroke(1.dp, borderColor) else null,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = if (style == CalcKeyStyle.DIGIT) JetBrainsMonoFontFamily else MaterialTheme.typography.headlineMedium.fontFamily,
                    fontSize = when (style) {
                        CalcKeyStyle.UTILITY -> 21.sp
                        CalcKeyStyle.OPERATOR, CalcKeyStyle.OPERATOR_ACTIVE, CalcKeyStyle.EQUALS -> 30.sp
                        CalcKeyStyle.DIGIT -> 26.sp
                    },
                    fontWeight = if (style == CalcKeyStyle.EQUALS) FontWeight.Bold else FontWeight.Medium,
                ),
                color = contentColor,
            )
        }
    }
}

@Composable
private fun CalcBackspaceKey(
    height: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(stiffness = 650f),
        label = "calc_backspace_scale",
    )
    val shape = RoundedCornerShape(22.dp)
    Surface(
        modifier = modifier
            .height(height)
            .scale(scale)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick,
            ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.Backspace,
                contentDescription = stringResource(R.string.cd_backspace),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}
