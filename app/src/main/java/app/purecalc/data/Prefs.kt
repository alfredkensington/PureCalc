package app.purecalc.data

import android.content.Context
import android.content.SharedPreferences
import app.purecalc.core.engine.AngleMode
import app.purecalc.core.engine.CalcSettings
import app.purecalc.core.model.VariableCatalog

enum class NumberFormat(val key: String, val label: String, val group: String?, val point: String) {
    AUTO("auto", "", null, "."),
    SPACE_POINT("space_point", "123 456.789", " ", "."),
    COMMA_POINT("comma_point", "123,456.789", ",", "."),
    NONE_POINT("none_point", "123456.789", "", "."),
    SPACE_COMMA("space_comma", "123 456,789", " ", ","),
    POINT_COMMA("point_comma", "123.456,789", ".", ","),
    NONE_COMMA("none_comma", "123456,789", "", ",");
}

enum class KeyboardLayoutMode(val key: String) { AUTOMATIC("automatic"), DOUBLE("double"), SINGLE("single"), DRAGGABLE("draggable") }
enum class ColourMode(val key: String) { SYSTEM("system"), LIGHT("light"), DARK("dark"), BLACK("black") }
enum class KeyboardSize(val key: String, val scale: Float) { SMALL("small", 0.85f), DEFAULT("default", 1f), LARGE("large", 1.15f) }
enum class HapticMode(val key: String) { OFF("off"), LIMITED("limited"), EVERYWHERE("everywhere") }

/** Typed access to every user setting. All keys live in one SharedPreferences file. */
class Prefs(context: Context) {
    val raw: SharedPreferences = context.getSharedPreferences("purecalc", Context.MODE_PRIVATE)

    private inline fun <reified E : Enum<E>> enumPref(key: String, default: E, crossinline keyOf: (E) -> String): E {
        val stored = raw.getString(key, null) ?: return default
        return enumValues<E>().firstOrNull { keyOf(it) == stored } ?: default
    }

    var numberFormat: NumberFormat
        get() = enumPref("number_format", NumberFormat.AUTO) { it.key }
        set(v) = raw.edit().putString("number_format", v.key).apply()
    var modAlwaysPositive: Boolean
        get() = raw.getBoolean("mod_always_positive", false)
        set(v) = raw.edit().putBoolean("mod_always_positive", v).apply()
    var exactFirst: Boolean
        get() = raw.getBoolean("exact_first", false)
        set(v) = raw.edit().putBoolean("exact_first", v).apply()
    var autoAns: Boolean
        get() = raw.getBoolean("auto_ans", true)
        set(v) = raw.edit().putBoolean("auto_ans", v).apply()
    var returnToNumbers: Boolean
        get() = raw.getBoolean("return_to_numbers", false)
        set(v) = raw.edit().putBoolean("return_to_numbers", v).apply()
    var keyboardLayout: KeyboardLayoutMode
        get() = enumPref("keyboard_layout", KeyboardLayoutMode.AUTOMATIC) { it.key }
        set(v) = raw.edit().putString("keyboard_layout", v.key).apply()
    var colourMode: ColourMode
        get() = enumPref("colour_mode", ColourMode.SYSTEM) { it.key }
        set(v) = raw.edit().putString("colour_mode", v.key).apply()
    var accent: Int
        get() = raw.getInt("accent", Palette.ACCENTS[0])
        set(v) = raw.edit().putInt("accent", v).apply()
    var keyboardSize: KeyboardSize
        get() = enumPref("keyboard_size", KeyboardSize.DEFAULT) { it.key }
        set(v) = raw.edit().putString("keyboard_size", v.key).apply()
    var animations: Boolean
        get() = raw.getBoolean("animations", true)
        set(v) = raw.edit().putBoolean("animations", v).apply()
    var haptics: HapticMode
        get() = enumPref("haptics", HapticMode.LIMITED) { it.key }
        set(v) = raw.edit().putString("haptics", v.key).apply()
    var angleMode: AngleMode
        get() = if (raw.getString("angle_mode", "rad") == "deg") AngleMode.DEGREES else AngleMode.RADIANS
        set(v) = raw.edit().putString("angle_mode", if (v == AngleMode.DEGREES) "deg" else "rad").apply()

    /** Variable ids on the 11 variable-keyboard slots, in order. */
    var keyboardVariables: List<String>
        get() {
            val stored = raw.getString("keyboard_variables", null)?.split(',')?.filter { isKeyboardItem(it) }
            return if (stored != null && stored.size == VariableCatalog.KEYBOARD_SLOTS) stored else VariableCatalog.defaultKeyboard
        }
        set(v) = raw.edit().putString("keyboard_variables", v.joinToString(",")).apply()

    var introDone: Boolean
        get() = raw.getBoolean("intro_done", false)
        set(v) = raw.edit().putBoolean("intro_done", v).apply()
    var ansDialogShown: Boolean
        get() = raw.getBoolean("ans_dialog_shown", false)
        set(v) = raw.edit().putBoolean("ans_dialog_shown", v).apply()
    var swipeHintShown: Boolean
        get() = raw.getBoolean("swipe_hint_shown", false)
        set(v) = raw.edit().putBoolean("swipe_hint_shown", v).apply()
    var tapCount: Int
        get() = raw.getInt("cursor_tap_count", 0)
        set(v) = raw.edit().putInt("cursor_tap_count", v).apply()

    val calcSettings: CalcSettings get() = CalcSettings(angleMode, modAlwaysPositive)

    fun resetAll() = raw.edit().clear().commit()

    companion object {
        /** Pseudo-variables that can sit on the variables keyboard alongside real ones. */
        const val OP_ASSIGN = "op_assign"
        const val OP_UNSET = "op_unset"
        val OPERATIONS = listOf(OP_ASSIGN, OP_UNSET)

        fun isKeyboardItem(id: String) = id in OPERATIONS || VariableCatalog[id] != null
    }
}
