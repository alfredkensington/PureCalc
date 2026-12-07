package app.purecalc.core.engine

import app.purecalc.core.model.BigOpKind
import app.purecalc.core.model.FuncKind

/** Abstract syntax of a parsed input row. Produced by [InputParser], consumed by [AlgebriteTranslator]. */
sealed class Expr {
    data class Num(val text: String) : Expr()
    data class Const(val name: String) : Expr() // "pi", "e" or "i"
    data class Var(val id: String) : Expr()
    data object Ans : Expr()
    data class Neg(val operand: Expr) : Expr()
    data class Bin(val op: BinOp, val left: Expr, val right: Expr) : Expr()
    data class Pow(val base: Expr, val exponent: Expr) : Expr()
    data class Transpose(val operand: Expr) : Expr()
    data class Factorial(val operand: Expr) : Expr()
    data class Call(val fn: FuncKind, val arg: Expr) : Expr()
    data class Root(val index: Expr?, val radicand: Expr) : Expr()
    data class LogBase(val base: Expr, val arg: Expr) : Expr()
    data class Choose(val n: Expr, val k: Expr) : Expr()
    data class Iterated(val kind: BigOpKind, val indexVar: String, val lower: Expr, val upper: Expr, val body: Expr) : Expr()
    data class Integral(val lower: Expr?, val upper: Expr?, val body: Expr, val variable: String) : Expr()
    data class Derivative(val variable: String, val body: Expr) : Expr()
    data class Matrix(val rows: Int, val cols: Int, val cells: List<Expr>) : Expr()
    data class Assign(val varId: String, val value: Expr) : Expr()
    data class Unset(val varId: String) : Expr()
}

enum class BinOp { ADD, SUB, MUL, DIV, MOD }
