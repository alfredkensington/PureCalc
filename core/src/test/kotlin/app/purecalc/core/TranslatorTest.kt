package app.purecalc.core

import app.purecalc.core.engine.AlgebriteTranslator
import app.purecalc.core.engine.AngleMode
import app.purecalc.core.engine.Calculator
import app.purecalc.core.engine.CalcError
import app.purecalc.core.engine.Expr
import app.purecalc.core.engine.InputParser
import app.purecalc.core.engine.ParseException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

class TranslatorTest {

    private fun tr(keys: String, t: AlgebriteTranslator = AlgebriteTranslator()) =
        t.translate(InputParser.parse(Keys.row(keys)))

    @Test
    fun `decimals become exact rationals`() {
        assertEquals("((1/10)+(2/10))", tr(". 1 + . 2"))
        assertEquals("(125/10)", AlgebriteTranslator.decimalToRational("12.5"))
        assertEquals("((662607015/100000000)*10^(-34))", AlgebriteTranslator.decimalToRational("6.62607015e-34"))
        assertEquals("(-((299792458/1000)*10^(5)))", AlgebriteTranslator.decimalToRational("-299792.458e5"))
        assertEquals("0", AlgebriteTranslator.decimalToRational("000"))
    }

    @Test
    fun `precedence and implicit multiplication`() {
        assertEquals("(-((2)^(2)))", tr("− 2 ²"))
        assertEquals("(1+dot(2,pi))", tr("1 + 2 π"))
        assertEquals("dot(2,(3+4))", tr("2 ( 3 + 4 )"))
        assertEquals("dot(dot(2,3),4)", tr("2 × 3 × 4"))
    }

    @Test
    fun `a missing closing parenthesis at the end is implied`() {
        assertEquals("dot(2,(3+4))", tr("2 ( 3 + 4"))
    }

    @Test
    fun `degree mode converts trigonometric arguments and results`() {
        val deg = AlgebriteTranslator(AngleMode.DEGREES)
        assertEquals("sin((pi/180)*(30))", tr("sin 3 0", deg))
        assertEquals("(180/pi)*arcsin(((1)/(2)))", tr("asin 1 ÷ 2", deg))
        assertEquals("arcsin(((1)/(2)))", tr("asin 1 ÷ 2"))
    }

    @Test
    fun `positive modulo`() {
        assertEquals("mod((-(4)),3)", tr("− 4 mod 3"))
        assertEquals("mod(mod((-(4)),3)+(3),3)", tr("− 4 mod 3", AlgebriteTranslator(modAlwaysPositive = true)))
    }

    @Test
    fun `bound variables are not replaced by their stored values`() {
        val t = AlgebriteTranslator(userValue = { if (it == "usr_x") "5" else null })
        assertEquals("dot(2,(5))", tr("2 x", t))
        assertEquals("integral((x)^(2),x)", tr("∫ → → x ² → x", t))
        assertEquals("(sum(dot(k,(5)),k,1,3))", tr("Σ k → 1 → 3 → k x", t))
    }

    @Test
    fun `structures translate to the matching Algebrite functions`() {
        assertEquals("defint((x)^(2),x,0,1)", tr("∫ 0 → 1 → x ² → x"))
        assertEquals("d(sin(x),x)", tr("d/d x → sin x"))
        assertEquals("[[1,2],[3,4]]", tr("mat22 1 → 2 → 3 → 4"))
        assertEquals("transpose([[1,2],[3,4]])", tr("mat22 1 → 2 → 3 → 4 → ᵀ"))
        assertEquals("(8)^(1/(3))", tr("ⁿ√ 3 → 8"))
        assertEquals("float(log(8)/log(2))", tr("log 2 → 8"))
        assertEquals("choose(5,2)", tr("C 5 → 2"))
        assertEquals("(5)!", tr("5 !"))
        assertEquals("(product(k,k,1,5))", tr("Π k → 1 → 5 → k"))
        assertEquals("dd", tr("d"))
    }

    @Test
    fun `constants use CODATA values as exact rationals`() {
        assertEquals("((662607015/100000000)*10^(-34))", tr("var:planck_constant").removeSurrounding("(", ")"))
        assertEquals("(1/100)", tr("var:percent_var"))
    }

    @Test
    fun `assignment and unset parse at the top level only`() {
        assertIs<Expr.Assign>(InputParser.parse(Keys.row("a := 2")))
        assertIs<Expr.Unset>(InputParser.parse(Keys.row("unset a")))
        assertFailsWith<ParseException> { InputParser.parse(Keys.row("1 + unset a")) }
    }

    @Test
    fun `malformed input is rejected`() {
        for (keys in listOf("1 +", "÷", ". 1 . 2", "×", "∫ 0 → → x → → x", "Σ 1 → 1 → 2 → 3")) {
            assertFailsWith<ParseException>(keys) { InputParser.parse(Keys.row(keys)) }
        }
    }

    @Test
    fun `engine output errors are classified`() {
        assertEquals(CalcError.DIVISION_BY_ZERO, Calculator.classify("Stop: divide by zero"))
        assertEquals(CalcError.MATRIX_NOT_INVERTIBLE, Calculator.classify("Stop: inverse of singular matrix"))
        assertEquals(CalcError.MATRIX_PRODUCT_BAD_SIZE, Calculator.classify("Stop: inner: tensor dimension check"))
        assertEquals(CalcError.MOD_NON_INTEGER, Calculator.classify("Stop: mod function: integer arguments expected"))
        assertEquals(CalcError.FACTORIAL_NON_NATURAL, Calculator.classify("1.5!"))
        assertEquals(CalcError.DETERMINANT_NON_SQUARE, Calculator.classify("det([[1,2,3],[4,5,6]])"))
        assertEquals(CalcError.VALUE_OUT_OF_RANGE, Calculator.classify("Infinity"))
        assertNull(Calculator.classify("1/2*pi"))
    }
}
