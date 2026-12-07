package app.purecalc.data

import android.content.Context
import app.purecalc.core.engine.CalcError
import app.purecalc.core.model.Row
import app.purecalc.core.model.Serializer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One finished calculation in the history list. */
data class HistoryEntry(
    val input: Row,
    val exact: String?,
    val decimal: String?,
    val error: CalcError?,
    /** Which form is on screen; null means "the user's default". */
    var showExact: Boolean? = null,
    /** Short note such as "a set", shown instead of a result for assignments. */
    val note: String? = null,
    val id: Long = nextId++,
) {
    companion object { private var nextId = 1L }
}

/** Persists the history as a small JSON file in the app's private storage. */
class HistoryStore(context: Context) {
    private val file = File(context.filesDir, "history.json")

    fun load(): MutableList<HistoryEntry> {
        if (!file.exists()) return mutableListOf()
        return try {
            val arr = JSONArray(file.readText())
            MutableList(arr.length()) { i -> fromJson(arr.getJSONObject(i)) }
        } catch (_: Exception) {
            // A damaged history must never stop the app from starting.
            mutableListOf()
        }
    }

    fun save(entries: List<HistoryEntry>) {
        val arr = JSONArray()
        entries.takeLast(MAX_ENTRIES).forEach { arr.put(toJson(it)) }
        val tmp = File(file.path + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file)
    }

    fun clear() { file.delete() }

    private fun toJson(e: HistoryEntry) = JSONObject().apply {
        put("in", Serializer.encode(e.input))
        e.exact?.let { put("exact", it) }
        e.decimal?.let { put("decimal", it) }
        e.error?.let { put("error", it.name) }
        e.showExact?.let { put("showExact", it) }
        e.note?.let { put("note", it) }
    }

    private fun fromJson(o: JSONObject): HistoryEntry {
        val input = try { Serializer.decode(o.getString("in")) } catch (_: IllegalArgumentException) { Row() }
        return HistoryEntry(
            input = input,
            exact = o.optString("exact").ifEmpty { null },
            decimal = o.optString("decimal").ifEmpty { null },
            error = o.optString("error").ifEmpty { null }?.let { n -> CalcError.entries.firstOrNull { it.name == n } },
            showExact = if (o.has("showExact")) o.getBoolean("showExact") else null,
            note = o.optString("note").ifEmpty { null },
        )
    }

    companion object { const val MAX_ENTRIES = 500 }
}

/** Stored values of user variables (exact Algebrite text), keyed by variable id. */
class VariableRepository(context: Context) {
    private val prefs = context.getSharedPreferences("variables", Context.MODE_PRIVATE)

    fun load(): Map<String, String> = prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

    fun save(values: Map<String, String>) {
        prefs.edit().clear().apply { values.forEach { (k, v) -> putString(k, v) } }.apply()
    }

    fun clear() = prefs.edit().clear().commit()
}
