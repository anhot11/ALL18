package com.all18.nativeapp.core.disguise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorEngineTest {

    @Test
    fun zeroOnInitialStateTriggersHiddenEntry() {
        val engine = CalculatorEngine()
        assertTrue(engine.inputDigit('0'))
        assertEquals("0", engine.display)
    }

    @Test
    fun zeroAfterTypingIsNormalDigit() {
        val engine = CalculatorEngine()
        assertFalse(engine.inputDigit('5'))
        assertFalse(engine.inputDigit('0'))
        assertEquals("50", engine.display)
    }

    @Test
    fun basicOperations() {
        val engine = CalculatorEngine()
        engine.inputDigit('1')
        engine.inputDigit('2')
        engine.inputOperator("+")
        engine.inputDigit('8')
        engine.equals()
        assertEquals("20", engine.display)

        engine.clear()
        engine.inputDigit('9')
        engine.inputOperator("×")
        engine.inputDigit('6')
        engine.equals()
        assertEquals("54", engine.display)

        engine.clear()
        engine.inputDigit('8')
        engine.inputOperator("÷")
        engine.inputDigit('2')
        engine.equals()
        assertEquals("4", engine.display)
    }

    @Test
    fun decimalAndPercentAndBackspace() {
        val engine = CalculatorEngine()
        engine.inputDigit('1')
        engine.inputDecimal()
        engine.inputDigit('5')
        assertEquals("1.5", engine.display)
        engine.percent()
        assertEquals("0.015", engine.display)
        engine.backspace()
        assertEquals("0.01", engine.display)
    }

    @Test
    fun divideByZeroReturnsZero() {
        val engine = CalculatorEngine()
        engine.inputDigit('5')
        engine.inputOperator("÷")
        engine.inputDigit('0')
        engine.equals()
        assertEquals("0", engine.display)
    }

    @Test
    fun disguiseModeParsing() {
        assertEquals(DisguiseMode.CALCULATOR, DisguiseMode.fromKey("calculator"))
        assertEquals(DisguiseMode.NOTE, DisguiseMode.fromKey("NOTE"))
        assertEquals(DisguiseMode.NORMAL, DisguiseMode.fromKey("unknown"))
        assertEquals(DisguiseMode.NORMAL, DisguiseMode.fromKey(null))
    }
}
