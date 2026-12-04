package com.example.domain

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

enum class CalcOperator(val symbol: String) {
    ADD("+"),
    SUBTRACT("−"),
    MULTIPLY("×"),
    DIVIDE("÷"),
}

data class CalculatorState(
    val displayText: String = "0",
    val expressionText: String = "",
    val lastHistoryLine: String = "",
    val firstOperand: BigDecimal? = null,
    val pendingOperator: CalcOperator? = null,
    val isStartingNewNumber: Boolean = true,
    val isError: Boolean = false,
    val errorReasonDivZero: Boolean = false,
    /**
     * Tracks clean, un-operated integer digit entry (e.g., "1234") so pressing "="
     * can check whether the entered 4-digit sequence matches the secret Vault PIN.
     */
    val rawPinCandidate: String = "",
)

object CalculatorEngine {

    private const val MAX_INPUT_DIGITS = 14
    private val MATH_CONTEXT = MathContext(16, RoundingMode.HALF_UP)

    fun reset(): CalculatorState = CalculatorState()

    fun onDigit(state: CalculatorState, digit: Char): CalculatorState {
        if (!digit.isDigit()) return state
        val base = if (state.isError) CalculatorState() else state

        val nextRaw = if (base.isStartingNewNumber) {
            digit.toString()
        } else {
            val existingDigitsCount = base.displayText.count { it.isDigit() }
            if (existingDigitsCount >= MAX_INPUT_DIGITS) {
                return base
            }
            if (base.displayText == "0") digit.toString()
            else if (base.displayText == "-0") "-$digit"
            else base.displayText + digit
        }

        val nextPinCandidate = if (base.pendingOperator == null && base.firstOperand == null) {
            val candidate = if (base.isStartingNewNumber) digit.toString() else base.rawPinCandidate + digit
            if (candidate.length <= 8 && !nextRaw.contains('.') && !nextRaw.startsWith('-')) candidate else ""
        } else {
            ""
        }

        val nextExpression = if (base.pendingOperator != null && base.firstOperand != null) {
            "${formatNumber(base.firstOperand)} ${base.pendingOperator.symbol}"
        } else {
            ""
        }

        return base.copy(
            displayText = nextRaw,
            expressionText = nextExpression,
            isStartingNewNumber = false,
            isError = false,
            errorReasonDivZero = false,
            rawPinCandidate = nextPinCandidate,
        )
    }

    fun onDecimal(state: CalculatorState): CalculatorState {
        val base = if (state.isError) CalculatorState() else state
        if (base.isStartingNewNumber) {
            return base.copy(
                displayText = "0.",
                isStartingNewNumber = false,
                rawPinCandidate = "",
            )
        }
        if (base.displayText.contains('.')) return base
        return base.copy(
            displayText = base.displayText + ".",
            rawPinCandidate = "",
        )
    }

    fun onOperator(state: CalculatorState, operator: CalcOperator): CalculatorState {
        if (state.isError) return CalculatorState()
        val currentVal = parseBigDecimal(state.displayText) ?: BigDecimal.ZERO

        if (state.firstOperand != null && state.pendingOperator != null && !state.isStartingNewNumber) {
            val computed = evaluate(state.firstOperand, currentVal, state.pendingOperator)
                ?: return state.copy(
                    displayText = "Error",
                    expressionText = "${formatNumber(state.firstOperand)} ${state.pendingOperator.symbol} ${formatNumber(currentVal)}",
                    firstOperand = null,
                    pendingOperator = null,
                    isStartingNewNumber = true,
                    isError = true,
                    errorReasonDivZero = state.pendingOperator == CalcOperator.DIVIDE && currentVal.compareTo(BigDecimal.ZERO) == 0,
                    rawPinCandidate = "",
                )
            val formatted = formatNumber(computed)
            return state.copy(
                displayText = formatted,
                expressionText = "$formatted ${operator.symbol}",
                firstOperand = computed,
                pendingOperator = operator,
                isStartingNewNumber = true,
                rawPinCandidate = "",
            )
        }

        val operand = if (state.firstOperand != null && state.isStartingNewNumber) {
            state.firstOperand
        } else {
            currentVal
        }
        return state.copy(
            firstOperand = operand,
            pendingOperator = operator,
            expressionText = "${formatNumber(operand)} ${operator.symbol}",
            isStartingNewNumber = true,
            rawPinCandidate = "",
        )
    }

    fun onEquals(state: CalculatorState): CalculatorState {
        if (state.isError) return CalculatorState()
        val op = state.pendingOperator
        val first = state.firstOperand
        val second = parseBigDecimal(state.displayText) ?: BigDecimal.ZERO

        if (op == null || first == null) {
            val formatted = formatNumber(second)
            return state.copy(
                displayText = formatted,
                expressionText = "",
                isStartingNewNumber = true,
                rawPinCandidate = "",
            )
        }

        val expr = "${formatNumber(first)} ${op.symbol} ${formatNumber(second)} ="
        val computed = evaluate(first, second, op)
            ?: return state.copy(
                displayText = "Error",
                expressionText = expr,
                firstOperand = null,
                pendingOperator = null,
                isStartingNewNumber = true,
                isError = true,
                errorReasonDivZero = op == CalcOperator.DIVIDE && second.compareTo(BigDecimal.ZERO) == 0,
                rawPinCandidate = "",
            )

        val formatted = formatNumber(computed)
        return state.copy(
            displayText = formatted,
            expressionText = expr,
            lastHistoryLine = "$expr $formatted",
            firstOperand = null,
            pendingOperator = null,
            isStartingNewNumber = true,
            isError = false,
            errorReasonDivZero = false,
            rawPinCandidate = "",
        )
    }

    fun onClear(state: CalculatorState): CalculatorState {
        return CalculatorState(lastHistoryLine = state.lastHistoryLine)
    }

    fun onBackspace(state: CalculatorState): CalculatorState {
        if (state.isError) return CalculatorState()
        if (state.isStartingNewNumber) return state

        val updated = state.displayText.dropLast(1)
        val normalized = when {
            updated.isEmpty() || updated == "-" || updated == "-0" -> "0"
            else -> updated
        }
        val nextPin = if (state.rawPinCandidate.isNotEmpty()) state.rawPinCandidate.dropLast(1) else ""
        return state.copy(
            displayText = normalized,
            isStartingNewNumber = normalized == "0",
            rawPinCandidate = nextPin,
        )
    }

    fun onToggleSign(state: CalculatorState): CalculatorState {
        if (state.isError) return CalculatorState()
        val current = state.displayText
        if (current == "0" || current == "0.") return state
        val toggled = if (current.startsWith("-")) current.removePrefix("-") else "-$current"
        return state.copy(
            displayText = toggled,
            rawPinCandidate = "",
        )
    }

    fun onPercent(state: CalculatorState): CalculatorState {
        if (state.isError) return CalculatorState()
        val current = parseBigDecimal(state.displayText) ?: return state
        val hundred = BigDecimal(100)
        val result = if (state.firstOperand != null &&
            (state.pendingOperator == CalcOperator.ADD || state.pendingOperator == CalcOperator.SUBTRACT)
        ) {
            state.firstOperand.multiply(current, MATH_CONTEXT).divide(hundred, MATH_CONTEXT)
        } else {
            current.divide(hundred, MATH_CONTEXT)
        }
        return state.copy(
            displayText = formatNumber(result),
            isStartingNewNumber = false,
            rawPinCandidate = "",
        )
    }

    fun formatDisplayWithGrouping(raw: String): String {
        if (raw == "Error" || raw.contains('E', ignoreCase = true)) return raw
        val isNegative = raw.startsWith("-")
        val unsigned = if (isNegative) raw.removePrefix("-") else raw
        val parts = unsigned.split(".", limit = 2)
        val intPart = parts[0]
        val groupedInt = intPart.reversed().chunked(3).joinToString(",").reversed()
        val sign = if (isNegative) "−" else ""
        return if (parts.size == 2) "$sign$groupedInt.${parts[1]}" else "$sign$groupedInt"
    }

    private fun evaluate(a: BigDecimal, b: BigDecimal, op: CalcOperator): BigDecimal? {
        return runCatching {
            when (op) {
                CalcOperator.ADD -> a.add(b, MATH_CONTEXT)
                CalcOperator.SUBTRACT -> a.subtract(b, MATH_CONTEXT)
                CalcOperator.MULTIPLY -> a.multiply(b, MATH_CONTEXT)
                CalcOperator.DIVIDE -> {
                    if (b.compareTo(BigDecimal.ZERO) == 0) return null
                    a.divide(b, MATH_CONTEXT)
                }
            }
        }.getOrNull()
    }

    private fun parseBigDecimal(text: String): BigDecimal? = runCatching {
        BigDecimal(text.replace(",", "").replace("−", "-"))
    }.getOrNull()

    private fun formatNumber(value: BigDecimal): String {
        val stripped = if (value.compareTo(BigDecimal.ZERO) == 0) {
            BigDecimal.ZERO
        } else {
            value.stripTrailingZeros()
        }
        val absVal = stripped.abs()
        val useScientific = (absVal >= BigDecimal("1E12")) ||
            (absVal > BigDecimal.ZERO && absVal < BigDecimal("1E-6"))
        return if (useScientific) {
            val symbols = DecimalFormatSymbols(Locale.US)
            DecimalFormat("0.######E0", symbols).format(stripped)
        } else {
            stripped.toPlainString()
        }
    }
}
