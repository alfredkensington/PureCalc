package app.purecalc.core

import app.purecalc.core.engine.ResultParser
import app.purecalc.core.model.Fraction
import app.purecalc.core.model.Matrix
import app.purecalc.core.model.PlainText
import app.purecalc.core.model.Sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ResultParserTest {

    private fun exact(s: String) = PlainText.of(ResultParser.toRow(s, decimal = false))
    private fun decimal(s: String) = PlainText.of(ResultParser.toRow(s, decimal = true))

    @Test
    fun `fractions, roots and powers get real structures`() {
        assertIs<Fraction>(ResultParser.toRow("1/2", false).atoms.single())
        assertIs<Sqrt>(ResultParser.toRow("3^(1/2)", false).atoms.single())
        assertEquals("−(1)/(2)√(3)", exact("-1/2*3^(1/2)"))
        assertEquals("root(3)(2)", exact("2^(1/3)"))
        assertEquals("e^(x)", exact("exp(x)"))
    }

    @Test
    fun `matrices become matrix atoms`() {
        val m = ResultParser.toRow("[[1,2],[3,4]]", false).atoms.single()
        assertIs<Matrix>(m)
        assertEquals(2, m.rows)
        assertEquals("[[1, 2], [3, 4]]", exact("[[1,2],[3,4]]"))
    }

    @Test
    fun `user variables map back to keyboard variables`() {
        assertEquals("2d", exact("2*dd"))
        assertEquals("πx", exact("pi*x"))
    }

    @Test
    fun `decimals round to twelve significant digits`() {
        assertEquals("0.333333333333", decimal("0.3333333333333333"))
        assertEquals("3", exact("2.9999999999999996"))
        assertEquals("6.62607015×10^(−34)", decimal("6.62607015*10^(-34)"))
        assertEquals("1.23456789012×10^(15)", decimal("1234567890123456"))
        assertEquals("1234567890123456", exact("1234567890123456"))
        assertEquals("x^(2)", decimal("1.0*x^2"))
    }
}
