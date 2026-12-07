package app.purecalc.core.engine

import app.purecalc.core.model.BigOpKind
import app.purecalc.core.model.FuncKind
import app.purecalc.core.model.VariableCatalog

enum class AngleMode { RADIANS, DEGREES }

class TranslationException(message: String) : Exception(message)

/**
 * Turns [Expr] into an Algebrite command string.
 *
 * Decimal literals become exact rationals (0.1 → 1/10) so that 0.1 + 0.2 is exactly
 * 3/10; multiplication uses `dot` so matrices multiply as matrices.
 */
class AlgebriteTranslator(
    private val angleMode: AngleMode = AngleMode.RADIANS,
    private val modAlwaysPositive: Boolean = false,
    /** Exact Algebrite form of the previous result, or null if there is none. */
    private val ans: String? = null,
    /** Exact Algebrite form of a user variable's value, or null when the variable is unset. */
    private val userValue: (String) -> String? = { null },
) {

    fun translate(e: Expr): String = tr(e, emptySet())

    private fun tr(e: Expr, bound: Set<String>): String = when (e) {
        is Expr.Num -> decimalToRational(e.text)
        is Expr.Const -> e.name
        is Expr.Var -> variable(e.id, bound)
        Expr.Ans -> "(" + (ans ?: throw TranslationException("no previous result")) + ")"
        is Expr.Neg -> "(-(" + tr(e.operand, bound) + "))"
        is Expr.Bin -> {
            val l = tr(e.left, bound)
            val r = tr(e.right, bound)
            when (e.op) {
                BinOp.ADD -> "($l+$r)"
                BinOp.SUB -> "($l-$r)"
                BinOp.MUL -> "dot($l,$r)"
                BinOp.DIV -> "(($l)/($r))"
                BinOp.MOD -> if (modAlwaysPositive) "mod(mod($l,$r)+($r),$r)" else "mod($l,$r)"
            }
        }
        is Expr.Pow -> "(" + tr(e.base, bound) + ")^(" + tr(e.exponent, bound) + ")"
        is Expr.Transpose -> "transpose(" + tr(e.operand, bound) + ")"
        is Expr.Factorial -> "(" + tr(e.operand, bound) + ")!"
        is Expr.Call -> call(e.fn, tr(e.arg, bound))
        is Expr.Root ->
            if (e.index == null) "sqrt(" + tr(e.radicand, bound) + ")"
            else "(" + tr(e.radicand, bound) + ")^(1/(" + tr(e.index, bound) + "))"
        is Expr.LogBase -> "float(log(" + tr(e.arg, bound) + ")/log(" + tr(e.base, bound) + "))"
        is Expr.Choose -> "choose(" + tr(e.n, bound) + "," + tr(e.k, bound) + ")"
        is Expr.Iterated -> {
            val sym = symbolOf(e.indexVar)
            val inner = bound + sym
            val fn = if (e.kind == BigOpKind.SUM) "sum" else "product"
            "($fn(" + tr(e.body, inner) + ",$sym," + tr(e.lower, bound) + "," + tr(e.upper, bound) + "))"
        }
        is Expr.Integral -> {
            val sym = symbolOf(e.variable)
            val body = tr(e.body, bound + sym)
            if (e.lower == null || e.upper == null) "integral($body,$sym)"
            else "defint($body,$sym," + tr(e.lower, bound) + "," + tr(e.upper, bound) + ")"
        }
        is Expr.Derivative -> {
            val sym = symbolOf(e.variable)
            "d(" + tr(e.body, bound + sym) + ",$sym)"
        }
        is Expr.Matrix -> (0 until e.rows).joinToString(",", "[", "]") { r ->
            (0 until e.cols).joinToString(",", "[", "]") { c -> tr(e.cells[r * e.cols + c], bound) }
        }
        is Expr.Assign, is Expr.Unset -> throw TranslationException("assignment is only allowed at the top level")
    }

    private fun call(fn: FuncKind, a: String): String {
        val deg = angleMode == AngleMode.DEGREES
        return when (fn) {
            FuncKind.SIN, FuncKind.COS, FuncKind.TAN ->
                fn.display + "(" + (if (deg) "(pi/180)*($a)" else a) + ")"
            FuncKind.ASIN, FuncKind.ACOS, FuncKind.ATAN -> {
                val name = "arc" + fn.display.removePrefix("a")
                (if (deg) "(180/pi)*" else "") + "$name($a)"
            }
            // Algebrite keeps hyperbolic functions symbolic, so evaluate them numerically.
            FuncKind.SINH, FuncKind.COSH, FuncKind.TANH -> "float(${fn.display}($a))"
            FuncKind.ASINH, FuncKind.ACOSH, FuncKind.ATANH -> "float(arc${fn.display.removePrefix("a")}($a))"
            FuncKind.LN -> "log($a)"
            FuncKind.DET -> "det($a)"
            FuncKind.ABS -> "abs($a)"
            FuncKind.UNSET -> throw TranslationException("unset must stand alone")
        }
    }

    private fun symbolOf(varId: String): String =
        VariableCatalog[varId]?.casSymbol ?: throw TranslationException("not a user variable: $varId")

    private fun variable(id: String, bound: Set<String>): String {
        val def = VariableCatalog[id] ?: throw TranslationException("unknown variable $id")
        if (def.isUser) {
            val sym = def.casSymbol!!
            if (sym in bound) return sym
            return userValue(id)?.let { "($it)" } ?: sym
        }
        val v = def.value!!
        return if (def.valueIsExpression) "($v)" else "(" + decimalToRational(v) + ")"
    }

    companion object {
        private val DECIMAL = Regex("""^(-?)(\d*)(?:\.(\d*))?(?:[eE]([+-]?\d+))?$""")

        /** "12.5" → "(125/10)", "6.626e-34" → "((6626/1000)*10^(-34))", "42" → "42". */
        fun decimalToRational(text: String): String {
            val m = DECIMAL.matchEntire(text) ?: throw TranslationException("bad number $text")
            val (sign, intPart, fracPart, exp) = m.destructured
            val digits = (intPart + fracPart).trimStart('0').ifEmpty { "0" }
            var core = if (fracPart.isEmpty()) digits else "($digits/1${"0".repeat(fracPart.length)})"
            if (exp.isNotEmpty() && exp.toInt() != 0) core = "($core*10^(${exp.toInt()}))"
            return if (sign.isEmpty()) core else "(-$core)"
        }
    }
}
