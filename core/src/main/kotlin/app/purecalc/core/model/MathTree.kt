package app.purecalc.core.model

/**
 * The editable, two-dimensional representation of a calculation.
 *
 * A [Row] is a horizontal run of [Atom]s. Simple atoms are single tokens (digits,
 * operators, constants); structured atoms (fractions, roots, sums, matrices...) own
 * one or more child rows called slots. The cursor always sits between two atoms of
 * some row, which keeps editing rules simple and predictable.
 */
class Row(atoms: List<Atom> = emptyList()) {
    val atoms: MutableList<Atom> = atoms.toMutableList()

    val isEmpty: Boolean get() = atoms.isEmpty()
    val size: Int get() = atoms.size

    fun deepCopy(): Row = Row(atoms.map { it.deepCopy() })

    override fun equals(other: Any?): Boolean = other is Row && other.atoms == atoms
    override fun hashCode(): Int = atoms.hashCode()
    override fun toString(): String = Serializer.encode(this)

    companion object {
        /** Convenience builder: digits, '.', and the plain-symbol characters become [Sym] atoms. */
        fun of(text: String): Row = Row(text.map { Sym(it.toString()) })
        fun of(vararg atoms: Atom): Row = Row(atoms.toList())
    }
}

sealed class Atom {
    /** Child rows, in a fixed, structure-specific order. Empty for simple atoms. */
    open val slots: List<Row> get() = emptyList()
    abstract fun deepCopy(): Atom
}

/** A single-glyph token: a digit, '.', a constant (π, e, i), '(', ')', '!' or ','. */
data class Sym(val text: String) : Atom() {
    override fun deepCopy() = this
    val isDigit: Boolean get() = text.length == 1 && text[0] in '0'..'9'
    val isPoint: Boolean get() = text == "."
}

enum class OpKind(val display: String) {
    PLUS("+"), MINUS("−"), TIMES("×"), MOD("mod"), ASSIGN(":=");
}

/** An infix operator token. */
data class Op(val kind: OpKind) : Atom() {
    override fun deepCopy() = this
}

/** Placeholder for the previous result ("ANS"). */
data object Ans : Atom() {
    override fun deepCopy() = this
}

/** A reference to a user variable or a constant from [VariableCatalog]. */
data class VarRef(val id: String) : Atom() {
    override fun deepCopy() = this
}

/** Single-argument named functions, drawn as "name(arg)" (abs is drawn as |arg|). */
enum class FuncKind(val display: String) {
    SIN("sin"), COS("cos"), TAN("tan"),
    ASIN("asin"), ACOS("acos"), ATAN("atan"),
    SINH("sinh"), COSH("cosh"), TANH("tanh"),
    ASINH("asinh"), ACOSH("acosh"), ATANH("atanh"),
    LN("ln"), DET("det"), ABS("abs"), UNSET("unset");
}

class Func(val kind: FuncKind, val arg: Row = Row()) : Atom() {
    override val slots get() = listOf(arg)
    override fun deepCopy() = Func(kind, arg.deepCopy())
    override fun equals(other: Any?) = other is Func && other.kind == kind && other.arg == arg
    override fun hashCode() = kind.hashCode() * 31 + arg.hashCode()
}

class Fraction(val numerator: Row = Row(), val denominator: Row = Row()) : Atom() {
    override val slots get() = listOf(numerator, denominator)
    override fun deepCopy() = Fraction(numerator.deepCopy(), denominator.deepCopy())
    override fun equals(other: Any?) = other is Fraction && other.numerator == numerator && other.denominator == denominator
    override fun hashCode() = numerator.hashCode() * 31 + denominator.hashCode()
}

/** A superscript exponent applied to whatever precedes it. An exponent of just "T" means transpose. */
class Power(val exponent: Row = Row()) : Atom() {
    override val slots get() = listOf(exponent)
    override fun deepCopy() = Power(exponent.deepCopy())
    override fun equals(other: Any?) = other is Power && other.exponent == exponent
    override fun hashCode() = exponent.hashCode()
}

class Sqrt(val radicand: Row = Row()) : Atom() {
    override val slots get() = listOf(radicand)
    override fun deepCopy() = Sqrt(radicand.deepCopy())
    override fun equals(other: Any?) = other is Sqrt && other.radicand == radicand
    override fun hashCode() = radicand.hashCode()
}

class NthRoot(val index: Row = Row(), val radicand: Row = Row()) : Atom() {
    override val slots get() = listOf(index, radicand)
    override fun deepCopy() = NthRoot(index.deepCopy(), radicand.deepCopy())
    override fun equals(other: Any?) = other is NthRoot && other.index == index && other.radicand == radicand
    override fun hashCode() = index.hashCode() * 31 + radicand.hashCode()
}

/** log with an explicit base: log_base(arg). */
class Log(val base: Row = Row(), val arg: Row = Row()) : Atom() {
    override val slots get() = listOf(base, arg)
    override fun deepCopy() = Log(base.deepCopy(), arg.deepCopy())
    override fun equals(other: Any?) = other is Log && other.base == base && other.arg == arg
    override fun hashCode() = base.hashCode() * 31 + arg.hashCode()
}

class Binomial(val n: Row = Row(), val k: Row = Row()) : Atom() {
    override val slots get() = listOf(n, k)
    override fun deepCopy() = Binomial(n.deepCopy(), k.deepCopy())
    override fun equals(other: Any?) = other is Binomial && other.n == n && other.k == k
    override fun hashCode() = n.hashCode() * 31 + k.hashCode()
}

enum class BigOpKind(val symbol: String) { SUM("Σ"), PRODUCT("Π") }

/** Iterated sum or product: Σ_{index=lower}^{upper} body. */
class BigOp(
    val kind: BigOpKind,
    val index: Row = Row(),
    val lower: Row = Row(),
    val upper: Row = Row(),
    val body: Row = Row(),
) : Atom() {
    override val slots get() = listOf(index, lower, upper, body)
    override fun deepCopy() = BigOp(kind, index.deepCopy(), lower.deepCopy(), upper.deepCopy(), body.deepCopy())
    override fun equals(other: Any?) = other is BigOp && other.kind == kind && other.slots == slots
    override fun hashCode() = kind.hashCode() * 31 + slots.hashCode()
}

/** ∫_{lower}^{upper} body d(variable); indefinite when both bounds are empty. */
class Integral(
    val lower: Row = Row(),
    val upper: Row = Row(),
    val body: Row = Row(),
    val variable: Row = Row(),
) : Atom() {
    override val slots get() = listOf(lower, upper, body, variable)
    override fun deepCopy() = Integral(lower.deepCopy(), upper.deepCopy(), body.deepCopy(), variable.deepCopy())
    override fun equals(other: Any?) = other is Integral && other.slots == slots
    override fun hashCode() = slots.hashCode()
}

/** d/d(variable) body. */
class Derivative(val variable: Row = Row(), val body: Row = Row()) : Atom() {
    override val slots get() = listOf(variable, body)
    override fun deepCopy() = Derivative(variable.deepCopy(), body.deepCopy())
    override fun equals(other: Any?) = other is Derivative && other.variable == variable && other.body == body
    override fun hashCode() = variable.hashCode() * 31 + body.hashCode()
}

/** A rows x cols matrix; [cells] are stored row-major. */
class Matrix(val rows: Int, val cols: Int, cells: List<Row> = List(rows * cols) { Row() }) : Atom() {
    val cells: List<Row> = cells.toList()

    init {
        require(rows >= 1 && cols >= 1 && this.cells.size == rows * cols) { "bad matrix shape" }
    }

    fun cell(r: Int, c: Int): Row = cells[r * cols + c]
    override val slots get() = cells
    override fun deepCopy() = Matrix(rows, cols, cells.map { it.deepCopy() })
    override fun equals(other: Any?) = other is Matrix && other.rows == rows && other.cols == cols && other.cells == cells
    override fun hashCode() = (rows * 31 + cols) * 31 + cells.hashCode()
}
