package app.purecalc.core.engine

import app.purecalc.core.model.Row
import app.purecalc.core.model.VariableCatalog

/** Runs one Algebrite command and returns its printed result. Implemented by a WebView on Android. */
fun interface CasEngine {
    fun run(command: String): String
}

enum class CalcError {
    INVALID_INPUT,
    DIVISION_BY_ZERO,
    FACTORIAL_NON_NATURAL,
    VALUE_OUT_OF_RANGE,
    MATRIX_PRODUCT_BAD_SIZE,
    DETERMINANT_NON_SQUARE,
    MATRIX_NOT_INVERTIBLE,
    MOD_NON_INTEGER,
    ONLY_USER_VARIABLES_CAN_BE_SET,
    CANCELLED,
    UNKNOWN,
}

/** Values of the user variables (a, b, x, ...), held as exact Algebrite expressions. */
class VariableStore(initial: Map<String, String> = emptyMap()) {
    private val values = initial.toMutableMap()

    operator fun get(id: String): String? = values[id]
    fun set(id: String, exact: String) { values[id] = exact }
    fun unset(id: String) { values.remove(id) }
    fun snapshot(): Map<String, String> = values.toMap()
    fun isSet(id: String) = id in values
}

data class CalcSettings(
    val angleMode: AngleMode = AngleMode.RADIANS,
    val modAlwaysPositive: Boolean = false,
)

/**
 * Outcome of one calculation. Results are kept as Algebrite text: [exact] (symbolic,
 * fractions, radicals) and [decimal] (floating point); [hasDistinctForms] says whether
 * the exact/decimal toggle is worth showing.
 */
data class Evaluation(
    val exact: String? = null,
    val decimal: String? = null,
    val error: CalcError? = null,
    /** Set when the calculation assigned or unset this user variable. */
    val changedVariable: String? = null,
) {
    val isError get() = error != null
    val hasDistinctForms get() = !isError && exact != null && decimal != null && normalise(exact) != normalise(decimal)

    companion object {
        fun error(e: CalcError) = Evaluation(error = e)
        private fun normalise(s: String) = s.replace(" ", "").replace(Regex("""\.0+\b"""), "")
    }
}

class Calculator(private val cas: CasEngine) {

    fun evaluate(input: Row, settings: CalcSettings, ans: String?, variables: VariableStore): Evaluation {
        val expr = try {
            InputParser.parse(input)
        } catch (_: ParseException) {
            return Evaluation.error(CalcError.INVALID_INPUT)
        }
        val translator = AlgebriteTranslator(settings.angleMode, settings.modAlwaysPositive, ans) { variables[it] }

        return when (expr) {
            is Expr.Unset -> {
                val def = VariableCatalog[expr.varId]
                if (def == null || !def.isUser) return Evaluation.error(CalcError.ONLY_USER_VARIABLES_CAN_BE_SET)
                variables.unset(expr.varId)
                Evaluation(def.casSymbol, def.casSymbol, changedVariable = expr.varId)
            }
            is Expr.Assign -> {
                val def = VariableCatalog[expr.varId]
                if (def == null || !def.isUser) return Evaluation.error(CalcError.ONLY_USER_VARIABLES_CAN_BE_SET)
                val result = compute(translator, expr.value)
                if (result.error == null) variables.set(expr.varId, result.exact!!)
                result.copy(changedVariable = if (result.error == null) expr.varId else null)
            }
            else -> compute(translator, expr)
        }
    }

    private fun compute(translator: AlgebriteTranslator, expr: Expr): Evaluation {
        val command = try {
            translator.translate(expr)
        } catch (_: TranslationException) {
            return Evaluation.error(CalcError.INVALID_INPUT)
        }
        val exact = run("simplify($command)")
        classify(exact)?.let { return Evaluation.error(it) }

        var decimal = run("float($exact)")
        if (classify(decimal) != null) {
            // Some exact forms don't round-trip through float(); evaluate the input numerically instead.
            decimal = run("float($command)")
        }
        classify(decimal)?.let { err ->
            // A decimal failure only matters if there is no usable exact result either.
            return if (err == CalcError.VALUE_OUT_OF_RANGE) Evaluation.error(err) else Evaluation(exact, exact)
        }
        return Evaluation(exact, decimal)
    }

    private fun run(command: String): String = cas.run(PRELUDE + command).trim()

    companion object {
        /** Full-precision float printing, with exponents as *10^(n) so output parses back. */
        const val PRELUDE = "forceFixedPrintout=0\n"

        /** Maps Algebrite output that signals a failure to a user-facing error, or null if it's a real result. */
        fun classify(output: String): CalcError? {
            if (output.isBlank()) return CalcError.INVALID_INPUT
            val stop = output.substringAfter("Stop:", missingDelimiterValue = "").trim()
            if (output.contains("Stop:")) {
                return when {
                    "divide by zero" in stop -> CalcError.DIVISION_BY_ZERO
                    "singular" in stop -> CalcError.MATRIX_NOT_INVERTIBLE
                    "tensor dimension" in stop || "inner" in stop -> CalcError.MATRIX_PRODUCT_BAD_SIZE
                    "mod function" in stop -> CalcError.MOD_NON_INTEGER
                    "syntax error" in stop -> CalcError.INVALID_INPUT
                    else -> CalcError.UNKNOWN
                }
            }
            return when {
                "Infinity" in output || "NaN" in output -> CalcError.VALUE_OUT_OF_RANGE
                "!" in output -> CalcError.FACTORIAL_NON_NATURAL
                "det(" in output -> CalcError.DETERMINANT_NON_SQUARE
                "inv(" in output -> CalcError.MATRIX_NOT_INVERTIBLE
                "nil" in output || "?" in output -> CalcError.INVALID_INPUT
                else -> null
            }
        }
    }
}
