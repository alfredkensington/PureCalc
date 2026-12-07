package app.purecalc.core.model

enum class VariableCategory { USER, UNIVERSAL, ELECTROMAGNETIC, CHEMICAL, MATHEMATICAL }

/**
 * A variable or constant that can be placed on the variables keyboard.
 *
 * @param symbol main glyph(s) drawn for the variable.
 * @param subscript optional subscript (e.g. the "0" of c₀).
 * @param superscript optional superscript (e.g. the "−" of e⁻).
 * @param value for constants: the value in decimal notation ("6.62607015e-34") or an
 *   exact Algebrite expression when [valueIsExpression] is set. Null for user variables.
 * @param casSymbol for user variables: the free symbol used when the variable is unset.
 */
data class VariableDef(
    val id: String,
    val category: VariableCategory,
    val symbol: String,
    val subscript: String? = null,
    val superscript: String? = null,
    val value: String? = null,
    val valueIsExpression: Boolean = false,
    val casSymbol: String? = null,
) {
    val isUser: Boolean get() = category == VariableCategory.USER
}

/** All variables and constants. Constant values are CODATA 2018 recommended values. */
object VariableCatalog {
    private val userLetters = listOf("a", "b", "c", "d", "k", "l", "m", "n", "x", "y", "z")

    val user: List<VariableDef> = userLetters.map {
        // Algebrite reserves 'd' for differentiation, so the free symbol gets a safe alias.
        VariableDef("usr_$it", VariableCategory.USER, it, casSymbol = if (it == "d") "dd" else it)
    }

    private fun c(id: String, cat: VariableCategory, sym: String, value: String, sub: String? = null, sup: String? = null) =
        VariableDef(id, cat, sym, sub, sup, value)

    val constants: List<VariableDef> = listOf(
        c("speed_of_light", VariableCategory.UNIVERSAL, "c", "299792458", sub = "0"),
        c("permeability_vacuum", VariableCategory.UNIVERSAL, "μ", "1.25663706212e-6", sub = "0"),
        c("permittivity_vacuum", VariableCategory.UNIVERSAL, "ε", "8.8541878128e-12", sub = "0"),
        c("gravitation_const", VariableCategory.UNIVERSAL, "G", "6.67430e-11"),
        c("planck_constant", VariableCategory.UNIVERSAL, "h", "6.62607015e-34"),
        c("electron_charge", VariableCategory.UNIVERSAL, "e", "1.602176634e-19", sup = "−"),
        c("fine_structure_const", VariableCategory.UNIVERSAL, "α", "7.2973525693e-3"),
        c("boltzmann_const", VariableCategory.UNIVERSAL, "k", "1.380649e-23", sub = "B"),
        c("gravitational_acceleration", VariableCategory.UNIVERSAL, "g", "9.80665"),

        c("impedance_vacuum", VariableCategory.ELECTROMAGNETIC, "Z", "376.730313668", sub = "0"),
        c("magnetic_flux_quantum", VariableCategory.ELECTROMAGNETIC, "Φ", "2.067833848e-15", sub = "0"),
        c("josephson_const", VariableCategory.ELECTROMAGNETIC, "K", "4.835978484e14", sub = "J"),
        c("von_klitzing_const", VariableCategory.ELECTROMAGNETIC, "R", "25812.80745", sub = "K"),
        c("conductance_quantum", VariableCategory.ELECTROMAGNETIC, "G", "7.748091729e-5", sub = "0"),
        c("stefan_boltzmann_const", VariableCategory.ELECTROMAGNETIC, "σ", "5.670374419e-8"),
        c("rydberg_const", VariableCategory.ELECTROMAGNETIC, "R", "10973731.568160", sub = "∞"),
        c("hartree_energy", VariableCategory.ELECTROMAGNETIC, "E", "4.3597447222071e-18", sub = "h"),
        c("bohr_magneton", VariableCategory.ELECTROMAGNETIC, "μ", "9.2740100783e-24", sub = "B"),
        c("electron_magnetic_moment", VariableCategory.ELECTROMAGNETIC, "μ", "-9.2847647043e-24", sub = "e"),

        c("avogadro_const", VariableCategory.CHEMICAL, "N", "6.02214076e23", sub = "A"),
        c("atomic_mass_const", VariableCategory.CHEMICAL, "u", "1.66053906660e-27"),
        c("faraday_const", VariableCategory.CHEMICAL, "F", "96485.33212"),
        c("molar_gas_constant", VariableCategory.CHEMICAL, "R", "8.314462618"),
        c("mass_electron", VariableCategory.CHEMICAL, "m", "9.1093837015e-31", sub = "e"),
        c("mass_proton", VariableCategory.CHEMICAL, "m", "1.67262192369e-27", sub = "p"),
        c("mass_neutron", VariableCategory.CHEMICAL, "m", "1.67492749804e-27", sub = "n"),

        VariableDef("percent_var", VariableCategory.MATHEMATICAL, "%", value = "1/100", valueIsExpression = true),
        VariableDef("pi_var", VariableCategory.MATHEMATICAL, "π", value = "pi", valueIsExpression = true),
        VariableDef("e_var", VariableCategory.MATHEMATICAL, "e", value = "e", valueIsExpression = true),
        c("euler_mascheroni_const", VariableCategory.MATHEMATICAL, "γ", "0.57721566490153286"),
    )

    val all: List<VariableDef> = user + constants
    private val byId = all.associateBy { it.id }
    private val userByCasSymbol = user.associateBy { it.casSymbol!! }

    operator fun get(id: String): VariableDef? = byId[id]

    /** Maps a free symbol in an engine result back to the user variable it stands for. */
    fun userVariableForCasSymbol(symbol: String): VariableDef? = userByCasSymbol[symbol]

    /** The 11 keys shown on the variables keyboard by default ("Everyday use"). */
    val defaultKeyboard: List<String> = listOf(
        "percent_var", "usr_a", "usr_b", "usr_c", "usr_k", "usr_l", "usr_m", "usr_n", "usr_x", "usr_y", "usr_z",
    )

    /** Keyboard chosen by the "Natural sciences" option of the first-run setup. */
    val naturalSciencesKeyboard: List<String> = listOf(
        "percent_var", "usr_x", "usr_y", "usr_n", "speed_of_light", "gravitation_const",
        "gravitational_acceleration", "planck_constant", "electron_charge", "permeability_vacuum", "avogadro_const",
    )

    const val KEYBOARD_SLOTS = 11
}
