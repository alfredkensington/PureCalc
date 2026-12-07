package app.purecalc.core.engine

import app.purecalc.core.model.Ans
import app.purecalc.core.model.Atom
import app.purecalc.core.model.BigOp
import app.purecalc.core.model.Binomial
import app.purecalc.core.model.Derivative
import app.purecalc.core.model.Fraction
import app.purecalc.core.model.Func
import app.purecalc.core.model.FuncKind
import app.purecalc.core.model.Integral
import app.purecalc.core.model.Log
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

class ParseException(message: String) : Exception(message)

/**
 * Recursive-descent parser from the 2D [Row] tree to [Expr].
 *
 * Precedence, lowest first: `:=`, `+ −`, `× mod` and implicit multiplication,
 * unary minus, postfix (exponent, `!`). So −2² = −4 and 2π = 2 × π.
 */
object InputParser {

    fun parse(row: Row): Expr {
        val p = RowParser(row.atoms)
        val e = p.parseStatement()
        if (!p.atEnd) throw ParseException("unexpected ${p.peek()}")
        return e
    }

    private fun parseSlot(row: Row, what: String): Expr {
        if (row.isEmpty) throw ParseException("empty $what")
        val p = RowParser(row.atoms)
        val e = p.parseAdditive()
        if (!p.atEnd) throw ParseException("unexpected ${p.peek()} in $what")
        return e
    }

    private fun parseOptionalSlot(row: Row, what: String): Expr? = if (row.isEmpty) null else parseSlot(row, what)

    /** A bound variable slot (sum index, integration variable) must hold exactly one user variable. */
    private fun boundVariable(row: Row, what: String): String {
        val atom = row.atoms.singleOrNull() as? VarRef ?: throw ParseException("$what must be a single variable")
        val def = VariableCatalog[atom.id] ?: throw ParseException("unknown variable")
        if (!def.isUser) throw ParseException("$what must be a user variable")
        return atom.id
    }

    private class RowParser(val atoms: List<Atom>) {
        var pos = 0
        val atEnd get() = pos >= atoms.size
        fun peek(): Atom? = atoms.getOrNull(pos)

        private fun isSym(a: Atom?, text: String) = a is Sym && a.text == text
        private fun isOp(a: Atom?, kind: OpKind) = a is Op && a.kind == kind

        fun parseStatement(): Expr {
            if (atEnd) throw ParseException("empty input")
            // "unset(x)" on its own clears a user variable.
            val only = atoms.singleOrNull()
            if (only is Func && only.kind == FuncKind.UNSET) {
                val id = (only.arg.atoms.singleOrNull() as? VarRef)?.id ?: throw ParseException("unset needs a variable")
                pos = 1
                return Expr.Unset(id)
            }
            val left = parseAdditive()
            if (isOp(peek(), OpKind.ASSIGN)) {
                pos++
                val target = left as? Expr.Var ?: throw ParseException("can only assign to a variable")
                val value = parseAdditive()
                return Expr.Assign(target.id, value)
            }
            return left
        }

        fun parseAdditive(): Expr {
            var left = parseMultiplicative()
            while (true) {
                val a = peek()
                left = when {
                    isOp(a, OpKind.PLUS) -> { pos++; Expr.Bin(BinOp.ADD, left, parseMultiplicative()) }
                    isOp(a, OpKind.MINUS) -> { pos++; Expr.Bin(BinOp.SUB, left, parseMultiplicative()) }
                    else -> return left
                }
            }
        }

        private fun parseMultiplicative(): Expr {
            var left = parseUnary()
            while (true) {
                val a = peek()
                left = when {
                    isOp(a, OpKind.TIMES) -> { pos++; Expr.Bin(BinOp.MUL, left, parseUnary()) }
                    isOp(a, OpKind.MOD) -> { pos++; Expr.Bin(BinOp.MOD, left, parseUnary()) }
                    a != null && startsPrimary(a) -> Expr.Bin(BinOp.MUL, left, parsePostfix())
                    else -> return left
                }
            }
        }

        private fun parseUnary(): Expr {
            val a = peek()
            return when {
                isOp(a, OpKind.MINUS) -> { pos++; Expr.Neg(parseUnary()) }
                isOp(a, OpKind.PLUS) -> { pos++; parseUnary() }
                else -> parsePostfix()
            }
        }

        private fun parsePostfix(): Expr {
            var e = parsePrimary()
            while (true) {
                val a = peek()
                e = when {
                    a is Power -> {
                        pos++
                        val exp = a.exponent
                        if (exp.atoms.singleOrNull().let { it is Sym && it.text == "T" }) Expr.Transpose(e)
                        else Expr.Pow(e, parseSlot(exp, "exponent"))
                    }
                    isSym(a, "!") -> { pos++; Expr.Factorial(e) }
                    else -> return e
                }
            }
        }

        private fun startsPrimary(a: Atom): Boolean = when (a) {
            is Sym -> a.isDigit || a.isPoint || a.text == "(" || a.text in CONSTANTS
            is Op, is Power -> false
            else -> true
        }

        private fun parsePrimary(): Expr {
            val a = peek() ?: throw ParseException("missing operand")
            return when (a) {
                is Sym -> when {
                    a.isDigit || a.isPoint -> parseNumber()
                    a.text == "(" -> {
                        pos++
                        val inner = parseAdditive()
                        // A missing ")" at the end of the input is closed automatically.
                        if (isSym(peek(), ")")) pos++ else if (!atEnd) throw ParseException("expected )")
                        inner
                    }
                    a.text in CONSTANTS -> { pos++; Expr.Const(CONSTANTS.getValue(a.text)) }
                    else -> throw ParseException("unexpected ${a.text}")
                }
                is VarRef -> {
                    pos++
                    if (VariableCatalog[a.id] == null) throw ParseException("unknown variable ${a.id}")
                    Expr.Var(a.id)
                }
                Ans -> { pos++; Expr.Ans }
                is Fraction -> { pos++; Expr.Bin(BinOp.DIV, parseSlot(a.numerator, "numerator"), parseSlot(a.denominator, "denominator")) }
                is Func -> {
                    pos++
                    if (a.kind == FuncKind.UNSET) throw ParseException("unset must stand alone")
                    Expr.Call(a.kind, parseSlot(a.arg, a.kind.display))
                }
                is Sqrt -> { pos++; Expr.Root(null, parseSlot(a.radicand, "radicand")) }
                is NthRoot -> { pos++; Expr.Root(parseSlot(a.index, "root index"), parseSlot(a.radicand, "radicand")) }
                is Log -> { pos++; Expr.LogBase(parseSlot(a.base, "log base"), parseSlot(a.arg, "log argument")) }
                is Binomial -> { pos++; Expr.Choose(parseSlot(a.n, "n"), parseSlot(a.k, "k")) }
                is BigOp -> {
                    pos++
                    Expr.Iterated(
                        a.kind,
                        boundVariable(a.index, "index"),
                        parseSlot(a.lower, "lower limit"),
                        parseSlot(a.upper, "upper limit"),
                        parseSlot(a.body, "body"),
                    )
                }
                is Integral -> {
                    pos++
                    val lower = parseOptionalSlot(a.lower, "lower bound")
                    val upper = parseOptionalSlot(a.upper, "upper bound")
                    if ((lower == null) != (upper == null)) throw ParseException("integral needs both bounds or neither")
                    Expr.Integral(lower, upper, parseSlot(a.body, "integrand"), boundVariable(a.variable, "integration variable"))
                }
                is Derivative -> { pos++; Expr.Derivative(boundVariable(a.variable, "variable"), parseSlot(a.body, "body")) }
                is Matrix -> {
                    pos++
                    Expr.Matrix(a.rows, a.cols, a.cells.map { parseSlot(it, "matrix entry") })
                }
                is Op, is Power -> throw ParseException("missing operand")
            }
        }

        private fun parseNumber(): Expr {
            val sb = StringBuilder()
            var points = 0
            while (true) {
                val a = peek()
                if (a is Sym && (a.isDigit || a.isPoint)) {
                    if (a.isPoint) points++
                    sb.append(a.text)
                    pos++
                } else break
            }
            if (points > 1) throw ParseException("number with two decimal points")
            if (sb.toString() == ".") throw ParseException("lone decimal point")
            return Expr.Num(sb.toString())
        }
    }

    private val CONSTANTS = mapOf("π" to "pi", "e" to "e", "i" to "i")
}
