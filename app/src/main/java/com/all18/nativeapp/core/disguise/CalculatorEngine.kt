package com.all18.nativeapp.core.disguise

import java.util.Locale
import kotlin.math.abs

/**
 * Small pure-Kotlin calculator engine used by the Calculator disguise screen.
 * Kept independent from Android so it can be unit-tested.
 */
class CalculatorEngine {
    var display: String = "0"
        private set
    private var accumulator: Double? = null
    private var pendingOp: String? = null
    private var resetOnNextDigit: Boolean = false

    /** Returns true when the user pressed 0 on the initial zero state (hidden entry gesture). */
    fun inputDigit(digit: Char): Boolean {
        if (digit !in '0'..'9') return false
        if (digit == '0' && display == "0" && accumulator == null && pendingOp == null && !resetOnNextDigit) {
            return true
        }
        display = when {
            resetOnNextDigit -> digit.toString()
            display == "0" -> digit.toString()
            else -> display + digit
        }
        resetOnNextDigit = false
        return false
    }

    fun inputDecimal() {
        if (resetOnNextDigit) {
            display = "0."
            resetOnNextDigit = false
        } else if (!display.contains('.')) {
            display += "."
        }
    }

    fun inputOperator(op: String) {
        val current = display.toDoubleOrNull() ?: 0.0
        if (accumulator != null && pendingOp != null && !resetOnNextDigit) {
            accumulator = apply(accumulator!!, current, pendingOp!!)
            display = format(accumulator!!)
        } else {
            accumulator = current
        }
        pendingOp = op
        resetOnNextDigit = true
    }

    fun equals() {
        val current = display.toDoubleOrNull() ?: 0.0
        val acc = accumulator
        val op = pendingOp
        if (acc != null && op != null) {
            val result = apply(acc, current, op)
            display = format(result)
            accumulator = null
            pendingOp = null
            resetOnNextDigit = true
        }
    }

    fun clear() {
        display = "0"
        accumulator = null
        pendingOp = null
        resetOnNextDigit = false
    }

    fun backspace() {
        if (resetOnNextDigit) {
            display = "0"
            resetOnNextDigit = false
            return
        }
        display = if (display.length <= 1) "0" else display.dropLast(1)
    }

    fun percent() {
        val current = display.toDoubleOrNull() ?: 0.0
        display = format(current / 100.0)
        resetOnNextDigit = true
    }

    private fun apply(a: Double, b: Double, op: String): Double = when (op) {
        "+" -> a + b
        "-" -> a - b
        "×" -> a * b
        "÷" -> if (b == 0.0) 0.0 else a / b
        else -> b
    }

    private fun format(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "0"
        if (abs(value - value.toLong().toDouble()) < 1e-9) {
            return value.toLong().toString()
        }
        val s = String.format(Locale.US, "%.8f", value).trimEnd('0').trimEnd('.')
        return s.ifEmpty { "0" }
    }
}
