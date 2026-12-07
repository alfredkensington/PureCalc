package app.purecalc.core.engine

import app.purecalc.core.model.Atom
import app.purecalc.core.model.Fraction
import app.purecalc.core.model.Func
import app.purecalc.core.model.FuncKind
import app.purecalc.core.model.Matrix
import app.purecalc.core.model.NthRoot
import app.purecalc.core.model.Op
import app.purecalc.core.model.OpKind
import app.purecalc.core.model.Power
import app.purecalc.core.model.Row
import app.purecalc.core.model.Sqrt
import app.purecalc.core.model.Sym
import app.purecalc.core.model.VarRef
import app.purecalc.core.model.VariableCatalog
import java.math.BigDecimal
import java.math.MathContext

/**
 * Parses Algebrite's printed output (e.g. `-1/2*3^(1/2)`, `[[1,2],[3,4]]`) and lays it
 * out as a [Row] so results are drawn with real fractions, roots and matrices.
 */
object ResultParser {

    /** Significant digits shown for decimal (non-exact) results. */
    const val DECIMAL_DIGITS = 12

    fun toRow(algebrite: String, decimal: Boolean): Row {
        val tree = Parser(Lexer(algebrite).tokens()).parseAll()
        val out = mutableListOf<Atom>()
        // Floats are always rounded (log₂8 must not show as 2.9999999999999996); in decimal
        // mode integers are rounded too, so huge integers switch to scientific notation.
        emit(roundNumbers(tree, floatsOnly = !decimal), out)
        return Row(out)
    }

    // ---------------------------------------------------------------- tree

    private sealed class R {
        data class Num(val text: String) : R()
        data class Name(val name: String) : R()
        data class Add(val terms: List<R>) : R()
        data class Mul(val factors: List<R>) : R()
        data class Div(val num: R, val den: R) : R()
        data class Pow(val base: R, val exp: R) : R()
        data class Neg(val x: R) : R()
        data class Fact(val x: R) : R()
        data class Call(val name: String, val args: List<R>) : R()
        data class Tensor(val items: List<R>) : R()
    }

    // ---------------------------------------------------------------- lexer

    private data class Tok(val kind: Char, val text: String) // kind: 'n' number, 'a' name, else the punctuation itself

    private class Lexer(val s: String) {
        fun tokens(): List<Tok> {
            val out = mutableListOf<Tok>()
            var i = 0
            while (i < s.length) {
                val c = s[i]
                when {
                    c.isWhitespace() -> i++
                    c.isDigit() || (c == '.' && i + 1 < s.length && s[i + 1].isDigit()) -> {
                        val start = i
                        while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                        out += Tok('n', s.substring(start, i))
                    }
                    c.isLetter() || c == '_' -> {
                        val start = i
                        while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '_')) i++
                        out += Tok('a', s.substring(start, i))
                    }
                    c in "+-*/^!()[]," -> { out += Tok(c, c.toString()); i++ }
                    else -> throw ParseException("unexpected '$c' in result")
                }
            }
            return out
        }
    }

    // ---------------------------------------------------------------- parser

    private class Parser(val t: List<Tok>) {
        var p = 0
        fun peek() = t.getOrNull(p)
        fun accept(k: Char): Boolean = if (peek()?.kind == k) { p++; true } else false
        fun expect(k: Char) { if (!accept(k)) throw ParseException("expected $k in result") }

        fun parseAll(): R {
            val r = sum()
            if (p != t.size) throw ParseException("trailing tokens in result")
            return r
        }

        fun sum(): R {
            val terms = mutableListOf<R>()
            terms += if (accept('-')) R.Neg(product()) else { accept('+'); product() }
            while (true) {
                terms += when {
                    accept('+') -> product()
                    accept('-') -> R.Neg(product())
                    else -> break
                }
            }
            return terms.singleOrNull() ?: R.Add(terms)
        }

        fun product(): R {
            var acc = mutableListOf(power())
            while (true) {
                when {
                    accept('*') -> acc += power()
                    accept('/') -> {
                        // a*b/c  →  (a*b)/c, as Algebrite prints quotients after the factors they divide
                        val num = acc.singleOrNull() ?: R.Mul(acc)
                        acc = mutableListOf(R.Div(num, power()))
                    }
                    else -> return acc.singleOrNull() ?: R.Mul(acc)
                }
            }
        }

        fun power(): R {
            var base = postfix()
            if (accept('^')) {
                val exp = if (accept('-')) R.Neg(power()) else power()
                base = R.Pow(base, exp)
            }
            return base
        }

        fun postfix(): R {
            var x = atom()
            while (accept('!')) x = R.Fact(x)
            return x
        }

        fun atom(): R {
            val tok = peek() ?: throw ParseException("unexpected end of result")
            return when (tok.kind) {
                'n' -> { p++; R.Num(tok.text) }
                'a' -> {
                    p++
                    if (accept('(')) {
                        val args = mutableListOf<R>()
                        if (!accept(')')) {
                            do args += sum() while (accept(','))
                            expect(')')
                        }
                        R.Call(tok.text, args)
                    } else R.Name(tok.text)
                }
                '(' -> { p++; val inner = sum(); expect(')'); inner }
                '[' -> {
                    p++
                    val items = mutableListOf<R>()
                    do items += sum() while (accept(','))
                    expect(']')
                    R.Tensor(items)
                }
                '-' -> { p++; R.Neg(power()) }
                else -> throw ParseException("unexpected '${tok.text}' in result")
            }
        }
    }

    // ---------------------------------------------------------------- decimal rounding

    private fun roundNumbers(r: R, floatsOnly: Boolean): R {
        fun go(x: R): R = roundNumbers(x, floatsOnly)
        return when (r) {
            is R.Num -> if (floatsOnly && r.text.all { it.isDigit() }) r else formatDecimal(r.text)
            is R.Name -> r
            is R.Add -> R.Add(r.terms.map(::go))
            // Algebrite prints small/large floats as m*10^(k); keep that shape but round m.
            is R.Mul -> {
                // float() turns x^2 into 1.0*x^2; drop the unit factor once rounded.
                val fs = r.factors.map(::go).filterNot { it == R.Num("1") }
                when (fs.size) { 0 -> R.Num("1"); 1 -> fs[0]; else -> R.Mul(fs) }
            }
            is R.Div -> R.Div(go(r.num), go(r.den))
            // Exponents stay exact (10^(-13) must not become 10^(-13.0)).
            is R.Pow -> R.Pow(go(r.base), r.exp)
            is R.Neg -> R.Neg(go(r.x))
            is R.Fact -> R.Fact(go(r.x))
            is R.Call -> R.Call(r.name, r.args.map(::go))
            is R.Tensor -> R.Tensor(r.items.map(::go))
        }
    }

    /** Rounds to [DECIMAL_DIGITS] significant digits; very large or small values become m × 10^k. */
    private fun formatDecimal(text: String): R {
        val bd = text.toBigDecimalOrNull() ?: return R.Num(text)
        if (bd.signum() == 0) return R.Num("0")
        val rounded = bd.round(MathContext(DECIMAL_DIGITS)).stripTrailingZeros()
        val exponent = rounded.precision() - rounded.scale() - 1 // floor(log10(|x|))
        if (exponent in -6..14) return R.Num(rounded.toPlainString())
        val mantissa = rounded.movePointLeft(exponent).stripTrailingZeros().toPlainString()
        return R.Mul(listOf(R.Num(mantissa), R.Pow(R.Num("10"), if (exponent < 0) R.Neg(R.Num((-exponent).toString())) else R.Num(exponent.toString()))))
    }

    // ---------------------------------------------------------------- layout

    private fun emit(r: R, out: MutableList<Atom>) {
        when (r) {
            is R.Num -> r.text.forEach { out += Sym(it.toString()) }
            is R.Name -> out += name(r.name)
            is R.Add -> r.terms.forEachIndexed { i, term ->
                if (term is R.Neg) {
                    out += Op(OpKind.MINUS)
                    emitParenthesisedIf(term.x, term.x is R.Add, out)
                } else {
                    if (i > 0) out += Op(OpKind.PLUS)
                    emit(term, out)
                }
            }
            is R.Neg -> {
                out += Op(OpKind.MINUS)
                emitParenthesisedIf(r.x, r.x is R.Add, out)
            }
            is R.Mul -> emitProduct(r.factors, out)
            is R.Div -> out += Fraction(rowOf(r.num), rowOf(r.den))
            is R.Pow -> emitPower(r, out)
            is R.Fact -> {
                emitParenthesisedIf(r.x, !isAtomic(r.x), out)
                out += Sym("!")
            }
            is R.Call -> emitCall(r, out)
            is R.Tensor -> out += tensor(r)
        }
    }

    private fun emitProduct(factors: List<R>, out: MutableList<Atom>) {
        // A leading -1 factor reads better as a minus sign.
        var fs = factors
        if (fs.size > 1 && fs[0] == R.Num("-1")) {
            out += Op(OpKind.MINUS)
            fs = fs.drop(1)
        }
        fs.forEachIndexed { i, f ->
            val needsParens = f is R.Add || (f is R.Neg && i > 0)
            if (i > 0 && needsExplicitTimes(fs[i - 1], f)) out += Op(OpKind.TIMES)
            emitParenthesisedIf(f, needsParens, out)
        }
    }

    /** Implicit multiplication (2x, 2√3, ½x) unless two numbers would run together. */
    private fun needsExplicitTimes(left: R, right: R): Boolean {
        val rightStartsWithDigit = when (right) {
            is R.Num -> true
            is R.Pow -> right.base is R.Num && !isRoot(right)
            is R.Fact -> right.x is R.Num
            else -> false
        }
        val leftIsMatrix = left is R.Tensor || right is R.Tensor
        return rightStartsWithDigit || leftIsMatrix
    }

    private fun isRoot(p: R.Pow): Boolean = rootIndex(p.exp) != null

    /** For x^(1/n) returns n, so it can be drawn as a radical. */
    private fun rootIndex(exp: R): String? {
        if (exp !is R.Div) return null
        val num = exp.num as? R.Num ?: return null
        val den = exp.den as? R.Num ?: return null
        return if (num.text == "1" && den.text.all { it.isDigit() }) den.text else null
    }

    private fun emitPower(r: R.Pow, out: MutableList<Atom>) {
        val n = rootIndex(r.exp)
        when {
            n == "2" -> out += Sqrt(rowOf(r.base))
            n != null -> out += NthRoot(Row.of(n), rowOf(r.base))
            else -> {
                emitParenthesisedIf(r.base, !isAtomic(r.base), out)
                out += Power(rowOf(r.exp))
            }
        }
    }

    private fun emitCall(r: R.Call, out: MutableList<Atom>) {
        val arg = r.args.singleOrNull()
        val fn = FUNCS[r.name]
        when {
            r.name == "exp" && arg != null -> {
                out += Sym("e")
                out += Power(rowOf(arg))
            }
            r.name == "transpose" && arg != null -> {
                emitParenthesisedIf(arg, !isAtomic(arg), out)
                out += Power(Row.of("T"))
            }
            fn != null && arg != null -> out += Func(fn, rowOf(arg))
            else -> {
                r.name.forEach { out += Sym(it.toString()) }
                out += Sym("(")
                r.args.forEachIndexed { i, a ->
                    if (i > 0) out += Sym(",")
                    emit(a, out)
                }
                out += Sym(")")
            }
        }
    }

    private fun tensor(r: R.Tensor): Matrix {
        val nested = r.items.all { it is R.Tensor }
        return if (nested) {
            val rows = r.items.map { (it as R.Tensor).items }
            val cols = rows.first().size
            if (rows.any { it.size != cols }) throw ParseException("ragged matrix in result")
            Matrix(rows.size, cols, rows.flatten().map(::rowOf))
        } else {
            Matrix(1, r.items.size, r.items.map(::rowOf))
        }
    }

    private fun isAtomic(r: R): Boolean = when (r) {
        is R.Num -> !r.text.startsWith("-")
        is R.Name, is R.Call, is R.Tensor -> true
        else -> false
    }

    private fun emitParenthesisedIf(r: R, parens: Boolean, out: MutableList<Atom>) {
        if (parens) out += Sym("(")
        emit(r, out)
        if (parens) out += Sym(")")
    }

    private fun rowOf(r: R): Row = Row(mutableListOf<Atom>().also { emit(r, it) })

    private fun name(n: String): List<Atom> = when (n) {
        "pi" -> listOf(Sym("π"))
        "e" -> listOf(Sym("e"))
        "i" -> listOf(Sym("i"))
        "Infinity" -> listOf(Sym("∞"))
        else -> VariableCatalog.userVariableForCasSymbol(n)?.let { listOf(VarRef(it.id)) }
            ?: n.map { Sym(it.toString()) }
    }

    private val FUNCS = mapOf(
        "sin" to FuncKind.SIN, "cos" to FuncKind.COS, "tan" to FuncKind.TAN,
        "arcsin" to FuncKind.ASIN, "arccos" to FuncKind.ACOS, "arctan" to FuncKind.ATAN,
        "sinh" to FuncKind.SINH, "cosh" to FuncKind.COSH, "tanh" to FuncKind.TANH,
        "arcsinh" to FuncKind.ASINH, "arccosh" to FuncKind.ACOSH, "arctanh" to FuncKind.ATANH,
        "log" to FuncKind.LN, "abs" to FuncKind.ABS, "det" to FuncKind.DET,
    )

    private fun String.toBigDecimalOrNull(): BigDecimal? = try { BigDecimal(this) } catch (_: NumberFormatException) { null }
}
