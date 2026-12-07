package app.purecalc.core.model

/**
 * Compact, human-readable text form of a [Row], used to persist history and
 * variables. Example: `[ "1" "2" frac["3"]["4"] op:PLUS var:usr_x ]`.
 */
object Serializer {

    fun encode(row: Row): String = StringBuilder().also { appendRow(it, row) }.toString()

    fun decode(text: String): Row = Reader(text).run {
        val row = readRow()
        skipSpace()
        if (pos != text.length) fail("trailing characters")
        row
    }

    private fun appendRow(sb: StringBuilder, row: Row) {
        sb.append('[')
        for (atom in row.atoms) {
            sb.append(' ')
            appendAtom(sb, atom)
        }
        sb.append(" ]")
    }

    private fun appendAtom(sb: StringBuilder, atom: Atom) {
        when (atom) {
            is Sym -> {
                sb.append('"')
                for (c in atom.text) {
                    if (c == '"' || c == '\\') sb.append('\\')
                    sb.append(c)
                }
                sb.append('"')
            }
            is Op -> sb.append("op:").append(atom.kind.name)
            Ans -> sb.append("ans")
            is VarRef -> sb.append("var:").append(atom.id)
            is Func -> sb.append("fn:").append(atom.kind.name)
            is Fraction -> sb.append("frac")
            is Power -> sb.append("pow")
            is Sqrt -> sb.append("sqrt")
            is NthRoot -> sb.append("root")
            is Log -> sb.append("log")
            is Binomial -> sb.append("binom")
            is BigOp -> sb.append(if (atom.kind == BigOpKind.SUM) "sum" else "prod")
            is Integral -> sb.append("int")
            is Derivative -> sb.append("deriv")
            is Matrix -> sb.append("mat:").append(atom.rows).append('x').append(atom.cols)
        }
        for (slot in atom.slots) appendRow(sb, slot)
    }

    class FormatException(message: String) : IllegalArgumentException(message)

    private class Reader(val text: String) {
        var pos = 0

        fun fail(msg: String): Nothing = throw FormatException("$msg at $pos")

        fun skipSpace() {
            while (pos < text.length && text[pos] == ' ') pos++
        }

        fun readRow(): Row {
            skipSpace()
            if (pos >= text.length || text[pos] != '[') fail("expected '['")
            pos++
            val atoms = mutableListOf<Atom>()
            while (true) {
                skipSpace()
                if (pos >= text.length) fail("unterminated row")
                if (text[pos] == ']') {
                    pos++
                    return Row(atoms)
                }
                atoms += readAtom()
            }
        }

        fun readRows(n: Int): List<Row> = List(n) { readRow() }

        fun readWord(): String {
            val start = pos
            while (pos < text.length && (text[pos].isLetterOrDigit() || text[pos] == '_' || text[pos] == ':')) pos++
            if (start == pos) fail("expected a token")
            return text.substring(start, pos)
        }

        fun readAtom(): Atom {
            if (text[pos] == '"') {
                pos++
                val sb = StringBuilder()
                while (true) {
                    if (pos >= text.length) fail("unterminated string")
                    val c = text[pos++]
                    when (c) {
                        '\\' -> {
                            if (pos >= text.length) fail("bad escape")
                            sb.append(text[pos++])
                        }
                        '"' -> return Sym(sb.toString())
                        else -> sb.append(c)
                    }
                }
            }
            val word = readWord()
            return when {
                word.startsWith("op:") -> Op(enumValue<OpKind>(word.removePrefix("op:")))
                word == "ans" -> Ans
                word.startsWith("var:") -> VarRef(word.removePrefix("var:"))
                word.startsWith("fn:") -> Func(enumValue<FuncKind>(word.removePrefix("fn:")), readRow())
                word == "frac" -> readRows(2).let { Fraction(it[0], it[1]) }
                word == "pow" -> Power(readRow())
                word == "sqrt" -> Sqrt(readRow())
                word == "root" -> readRows(2).let { NthRoot(it[0], it[1]) }
                word == "log" -> readRows(2).let { Log(it[0], it[1]) }
                word == "binom" -> readRows(2).let { Binomial(it[0], it[1]) }
                word == "sum" || word == "prod" -> readRows(4).let {
                    BigOp(if (word == "sum") BigOpKind.SUM else BigOpKind.PRODUCT, it[0], it[1], it[2], it[3])
                }
                word == "int" -> readRows(4).let { Integral(it[0], it[1], it[2], it[3]) }
                word == "deriv" -> readRows(2).let { Derivative(it[0], it[1]) }
                word.startsWith("mat:") -> {
                    val dims = word.removePrefix("mat:").split('x')
                    if (dims.size != 2) fail("bad matrix size")
                    val r = dims[0].toIntOrNull() ?: fail("bad matrix rows")
                    val c = dims[1].toIntOrNull() ?: fail("bad matrix cols")
                    if (r !in 1..12 || c !in 1..12) fail("matrix too large")
                    Matrix(r, c, readRows(r * c))
                }
                else -> fail("unknown token '$word'")
            }
        }

        private inline fun <reified T : Enum<T>> enumValue(name: String): T =
            enumValues<T>().firstOrNull { it.name == name } ?: fail("unknown ${T::class.simpleName} '$name'")
    }
}
