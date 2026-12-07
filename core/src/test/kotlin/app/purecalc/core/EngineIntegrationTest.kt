package app.purecalc.core

import app.purecalc.core.engine.AngleMode
import app.purecalc.core.engine.CalcError
import app.purecalc.core.engine.CalcSettings
import app.purecalc.core.engine.Calculator
import app.purecalc.core.engine.CasEngine
import app.purecalc.core.engine.Evaluation
import app.purecalc.core.engine.ResultParser
import app.purecalc.core.engine.VariableStore
import app.purecalc.core.model.PlainText
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * End-to-end: key presses → parser → translator → the real, patched Algebrite asset
 * that ships in the app (run under Node.js) → result parser. Skipped when Node or the
 * built asset is unavailable (run `npm ci && node build-algebrite-asset.js` in engine-tests).
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EngineIntegrationTest {

    private lateinit var process: Process
    private lateinit var input: BufferedWriter
    private lateinit var output: BufferedReader
    private lateinit var calc: Calculator

    @BeforeAll
    fun start() {
        val root = File(System.getProperty("purecalc.repoRoot") ?: "..")
        val server = File(root, "engine-tests/algebrite-server.js")
        val asset = File(root, "app/src/main/assets/algebrite.js")
        assumeTrue(server.exists() && asset.exists(), "Algebrite asset not built")
        val node = runCatching { ProcessBuilder("node", "--version").start().waitFor() == 0 }.getOrDefault(false)
        assumeTrue(node, "node not installed")
        process = ProcessBuilder("node", server.path, asset.path).redirectErrorStream(true).start()
        input = process.outputStream.bufferedWriter()
        output = process.inputStream.bufferedReader()
        calc = Calculator(CasEngine { command ->
            input.write(jsonString(command))
            input.newLine()
            input.flush()
            parseJsonString(output.readLine() ?: error("engine exited"))
        })
    }

    @AfterAll
    fun stop() {
        if (::process.isInitialized) process.destroy()
    }

    private fun jsonString(s: String) = buildString {
        append('"')
        for (c in s) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            else -> append(c)
        }
        append('"')
    }

    private fun parseJsonString(s: String): String {
        require(s.startsWith('"') && s.endsWith('"')) { "unexpected engine output: $s" }
        val sb = StringBuilder()
        var i = 1
        while (i < s.length - 1) {
            val c = s[i]
            if (c == '\\') {
                i++
                when (s[i]) {
                    'n' -> sb.append('\n')
                    'u' -> { sb.append(s.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                    else -> sb.append(s[i])
                }
            } else sb.append(c)
            i++
        }
        return sb.toString()
    }

    private val vars = VariableStore()

    private fun eval(keys: String, settings: CalcSettings = CalcSettings(), ans: String? = null): Evaluation =
        calc.evaluate(Keys.row(keys), settings, ans, vars)

    private fun exact(e: Evaluation) = PlainText.of(ResultParser.toRow(e.exact!!, decimal = false))
    private fun decimal(e: Evaluation) = PlainText.of(ResultParser.toRow(e.decimal!!, decimal = true))

    private fun check(keys: String, expectedExact: String, expectedDecimal: String = expectedExact, settings: CalcSettings = CalcSettings()) {
        val e = eval(keys, settings)
        assertEquals(null, e.error, "error for '$keys'")
        assertEquals(expectedExact, exact(e), "exact for '$keys'")
        assertEquals(expectedDecimal, decimal(e), "decimal for '$keys'")
    }

    private fun checkError(keys: String, expected: CalcError, settings: CalcSettings = CalcSettings()) {
        assertEquals(expected, eval(keys, settings).error, "error for '$keys'")
    }

    @Test
    fun `basic arithmetic is exact`() {
        check(". 1 + . 2", "(3)/(10)", "0.3")
        check("1 ÷ 3 → + 1 ÷ 6", "(1)/(2)", "0.5")
        check("2 + 3 × 4", "14")
        check("− 2 ²", "−4")
        check("2 ( 3 + 4", "14")
    }

    @Test
    fun `radicals, constants and complex numbers`() {
        check("√ 8", "2√(2)", "2.82842712475")
        check("√ − 4", "2i")
        check("( 1 + i ) ^ 3", "2(−1+i)", "−2+2i")
        check("2 π", "2π", "6.28318530718")
        check("e ^ 2", "e^(2)", "7.38905609893")
        check("ⁿ√ 3 → 2 7", "3")
    }

    @Test
    fun `trigonometry in radians and degrees`() {
        check("sin π ÷ 6", "(1)/(2)", "0.5")
        val deg = CalcSettings(angleMode = AngleMode.DEGREES)
        check("sin 3 0", "(1)/(2)", "0.5", deg)
        check("asin 1 ÷ 2", "30", settings = deg)
        check("cos 6 0", "(1)/(2)", "0.5", deg)
        check("atan 1", "(1)/(4)π", "0.785398163397")
        check("sinh 1", "1.17520119364")
    }

    @Test
    fun `logarithms`() {
        check("ln e ^ 3", "3")
        check("log 2 → 8", "3")
        check("log 1 0 → 1 0 0 0", "3")
    }

    @Test
    fun `factorial, binomial and modulo`() {
        check("5 !", "120")
        check("C 5 → 2", "10")
        check("− 4 mod 3", "−1")
        check("− 4 mod 3", "2", settings = CalcSettings(modAlwaysPositive = true))
        checkError("1 . 5 !", CalcError.FACTORIAL_NON_NATURAL)
        checkError("7 ÷ 2 → mod 2", CalcError.MOD_NON_INTEGER)
    }

    @Test
    fun `sums, products, integrals and derivatives`() {
        check("Σ k → 1 → 1 0 → k ²", "385")
        check("Π k → 1 → 5 → k", "120")
        check("∫ 0 → 1 → x ² → x", "(1)/(3)", "0.333333333333")
        check("∫ → → x ² → x", "(1)/(3)x^(3)", "0.333333333333x^(3)")
        check("d/d x → x ² sin x", "x(2sin(x)+xcos(x))", "2xsin(x)+x^(2)cos(x)")
    }

    @Test
    fun `matrices`() {
        check("mat22 1 → 2 → 3 → 4 → × mat22 1 → 2 → 3 → 4", "[[7, 10], [15, 22]]")
        check("mat22 1 → 2 → 3 → 4 → ⁻¹", "[[−2, 1], [(3)/(2), −(1)/(2)]]", "[[−2, 1], [1.5, −0.5]]")
        check("det mat22 1 → 2 → 3 → 4", "−2")
        check("mat22 1 → 2 → 3 → 4 → ᵀ", "[[1, 3], [2, 4]]")
        check("2 mat22 1 → 2 → 3 → 4", "[[2, 4], [6, 8]]")
        check("Π k → 1 → 3 → mat22 1 → 1 → 0 → 1", "[[1, 3], [0, 1]]")
        checkError("mat22 1 → 2 → 2 → 4 → ⁻¹", CalcError.MATRIX_NOT_INVERTIBLE)
        checkError("mat12 1 → 2 → × mat12 1 → 2", CalcError.MATRIX_PRODUCT_BAD_SIZE)
    }

    @Test
    fun `errors`() {
        checkError("1 ÷ 0", CalcError.DIVISION_BY_ZERO)
        checkError("1 +", CalcError.INVALID_INPUT)
        checkError("1 0 ^ 4 0 0 → . 5", CalcError.VALUE_OUT_OF_RANGE)
        checkError("var:pi_var := 3", CalcError.ONLY_USER_VARIABLES_CAN_BE_SET)
    }

    @Test
    fun `variables can be set, used symbolically and unset`() {
        val local = VariableStore()
        fun ev(keys: String) = calc.evaluate(Keys.row(keys), CalcSettings(), null, local)
        assertEquals("2a", PlainText.of(ResultParser.toRow(ev("a + a").exact!!, false)))
        val set = ev("a := 3 ÷ 4")
        assertEquals("usr_a", set.changedVariable)
        assertEquals("(3)/(2)", PlainText.of(ResultParser.toRow(ev("2 a").exact!!, false)))
        ev("unset a")
        assertFalse(local.isSet("usr_a"))
        assertEquals("2a", PlainText.of(ResultParser.toRow(ev("2 a").exact!!, false)))
        assertEquals("2d", PlainText.of(ResultParser.toRow(ev("d + d").exact!!, false)))
    }

    @Test
    fun `ans substitutes the previous exact result`() {
        val e = eval("ans × 2", ans = "1/3")
        assertEquals("(2)/(3)", exact(e))
        checkError("ans + 1", CalcError.INVALID_INPUT)
    }

    @Test
    fun `physical constants`() {
        check("var:speed_of_light", "299792458")
        check("var:planck_constant", "(132521403)/(200000000000000000000000000000000000000000)", "6.62607015×10^(−34)")
        check("1 0 0 var:percent_var", "1")
    }

    @Test
    fun `exact and decimal forms are flagged as distinct only when they differ`() {
        assertTrue(eval("1 ÷ 3").hasDistinctForms)
        assertFalse(eval("2 + 2").hasDistinctForms)
    }

    @Test
    fun `large and small decimals use scientific notation`() {
        check("1 0 ^ 2 0 → ÷ 7", "(100000000000000000000)/(7)", "1.42857142857×10^(19)")
        check("1 ÷ 3 0 0 0 0 0 0 0", "(1)/(30000000)", "3.33333333333×10^(−8)")
    }
}
