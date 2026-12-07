package app.purecalc.core.model

/**
 * One-line text form of a [Row], e.g. "2√(3) + (1)/(2)". Used for copying results,
 * accessibility descriptions and readable test assertions.
 */
object PlainText {

    fun of(row: Row): String = buildString { appendRow(this, row) }

    private fun group(sb: StringBuilder, row: Row) {
        sb.append('(')
        appendRow(sb, row)
        sb.append(')')
    }

    private fun appendRow(sb: StringBuilder, row: Row) {
        for (a in row.atoms) appendAtom(sb, a)
    }

    private fun appendAtom(sb: StringBuilder, a: Atom) {
        when (a) {
            is Sym -> sb.append(a.text)
            is Op -> sb.append(
                when (a.kind) {
                    OpKind.MOD -> " mod "
                    OpKind.ASSIGN -> " := "
                    else -> a.kind.display
                },
            )
            Ans -> sb.append("ANS")
            is VarRef -> {
                val def = VariableCatalog[a.id]
                if (def == null) sb.append('?') else {
                    sb.append(def.symbol)
                    def.subscript?.let { sb.append('_').append(it) }
                    def.superscript?.let { sb.append('^').append(it) }
                }
            }
            is Func -> if (a.kind == FuncKind.ABS) {
                sb.append('|'); appendRow(sb, a.arg); sb.append('|')
            } else {
                sb.append(a.kind.display); group(sb, a.arg)
            }
            is Fraction -> { group(sb, a.numerator); sb.append('/'); group(sb, a.denominator) }
            is Power -> { sb.append('^'); group(sb, a.exponent) }
            is Sqrt -> { sb.append('√'); group(sb, a.radicand) }
            is NthRoot -> { sb.append("root"); group(sb, a.index); group(sb, a.radicand) }
            is Log -> { sb.append("log_"); group(sb, a.base); group(sb, a.arg) }
            is Binomial -> { sb.append("C"); group(sb, a.n); group(sb, a.k) }
            is BigOp -> {
                sb.append(a.kind.symbol).append('[')
                appendRow(sb, a.index); sb.append('='); appendRow(sb, a.lower)
                sb.append("..")
                appendRow(sb, a.upper)
                sb.append(']')
                group(sb, a.body)
            }
            is Integral -> {
                sb.append('∫')
                if (!a.lower.isEmpty || !a.upper.isEmpty) {
                    sb.append('['); appendRow(sb, a.lower); sb.append(".."); appendRow(sb, a.upper); sb.append(']')
                }
                group(sb, a.body)
                sb.append(" d"); appendRow(sb, a.variable)
            }
            is Derivative -> { sb.append("d/d"); appendRow(sb, a.variable); group(sb, a.body) }
            is Matrix -> {
                sb.append('[')
                for (r in 0 until a.rows) {
                    if (r > 0) sb.append(", ")
                    sb.append('[')
                    for (c in 0 until a.cols) {
                        if (c > 0) sb.append(", ")
                        appendRow(sb, a.cell(r, c))
                    }
                    sb.append(']')
                }
                sb.append(']')
            }
        }
    }
}
