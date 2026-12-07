package app.purecalc

import android.content.ClipData
import android.content.ClipDescription
import android.os.Bundle
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.purecalc.core.engine.ResultParser
import app.purecalc.core.model.PlainText
import app.purecalc.core.model.Row
import app.purecalc.core.model.VarRef
import app.purecalc.core.model.VariableCatalog
import app.purecalc.core.model.VariableCategory
import app.purecalc.core.model.VariableDef
import app.purecalc.data.ConstantInfo
import app.purecalc.data.Prefs
import app.purecalc.data.VariableRepository
import app.purecalc.ui.Fonts
import app.purecalc.ui.MathStyle
import app.purecalc.ui.MathView
import app.purecalc.ui.dialogBuilder
import app.purecalc.ui.dp
import app.purecalc.ui.dpi
import app.purecalc.ui.roundRect
import app.purecalc.ui.tintButtons

/**
 * Lists every variable and constant by category. Long-press and drag one onto a keyboard
 * slot at the top to place it there, or tap it for details, its value and "Add to keyboard".
 */
class VariablesActivity : BaseActivity() {

    private lateinit var style: MathStyle
    private lateinit var repo: VariableRepository
    private lateinit var slotsGrid: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        style = MathStyle(this, palette, prefs)
        repo = VariableRepository(this)
        build()
    }

    private fun build() {
        page(getString(R.string.variables_title))
        paragraph(getString(R.string.var_hint))

        sectionHeader(getString(R.string.var_keyboard_slots))
        slotsGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundRect(palette.keyboardBackground, dp(12f))
            setPadding(dpi(4f), dpi(4f), dpi(4f), dpi(4f))
        }
        content.addView(slotsGrid)
        renderSlots()

        val values = repo.load()
        val categories = listOf(
            VariableCategory.USER to R.string.var_cat_user,
            VariableCategory.UNIVERSAL to R.string.var_cat_universal,
            VariableCategory.ELECTROMAGNETIC to R.string.var_cat_electromagnetic,
            VariableCategory.CHEMICAL to R.string.var_cat_chemical,
            VariableCategory.MATHEMATICAL to R.string.var_cat_mathematical,
        )
        for ((cat, title) in categories) {
            sectionHeader(getString(title))
            val g = group()
            for (def in VariableCatalog.all.filter { it.category == cat }) {
                val summary = if (def.isUser) values[def.id]?.let { valueText(it) } ?: getString(R.string.var_not_set) else describe(def)
                val r = row(g, nameOf(def), summary, symbolView(def.id)) { details(def) }
                makeDraggable(r, def.id)
            }
        }
        sectionHeader(getString(R.string.var_cat_operations))
        val g = group()
        for ((id, title) in listOf(Prefs.OP_ASSIGN to R.string.op_assign, Prefs.OP_UNSET to R.string.op_unset)) {
            val r = row(g, getString(title), null, label(if (id == Prefs.OP_ASSIGN) ":=" else "unset", 18f, palette.text, Fonts.medium(this))) { chooseSlot(id) }
            makeDraggable(r, id)
        }
    }

    private fun nameOf(def: VariableDef): String =
        if (def.isUser) getString(R.string.var_user, def.symbol) else ConstantInfo.names[def.id]?.let(::getString) ?: def.id

    private fun describe(def: VariableDef): String {
        val v = def.value ?: return ""
        val shown = if (def.valueIsExpression) when (v) { "pi" -> "3.14159265359"; "e" -> "2.71828182846"; else -> v } else v.replace("e", " × 10^").replace("^-", "^−")
        return listOfNotNull(shown, ConstantInfo.units[def.id]).joinToString(" ")
    }

    private fun valueText(exact: String): String = try {
        PlainText.of(ResultParser.toRow(exact, decimal = false))
    } catch (_: Exception) { exact }

    private fun symbolView(id: String): View {
        val mv = MathView(this, style, dp(22f), editing = false)
        mv.setRow(Row(listOf(VarRef(id))))
        return mv
    }

    private fun renderSlots() {
        slotsGrid.removeAllViews()
        val ids = prefs.keyboardVariables
        for (chunk in ids.withIndex().chunked(4)) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for ((index, id) in chunk) {
                val cell = FrameLayout(this).apply {
                    background = roundRect(palette.key, dp(8f))
                    minimumHeight = dpi(48f)
                    val face: View = if (id in Prefs.OPERATIONS) label(if (id == Prefs.OP_ASSIGN) ":=" else "unset", 17f, palette.text, Fonts.medium(this@VariablesActivity)) else symbolView(id)
                    addView(face, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
                    setOnDragListener { v, e -> onDragSlot(v, e, index) }
                }
                r.addView(cell, LinearLayout.LayoutParams(0, dpi(52f), 1f).apply { setMargins(dpi(3f), dpi(3f), dpi(3f), dpi(3f)) })
            }
            if (chunk.size < 4) r.addView(View(this), LinearLayout.LayoutParams(0, dpi(52f), (4 - chunk.size).toFloat()))
            slotsGrid.addView(r)
        }
    }

    private fun makeDraggable(v: View, id: String) {
        v.setOnLongClickListener {
            val data = ClipData(ClipDescription(id, arrayOf(ClipDescription.MIMETYPE_TEXT_PLAIN)), ClipData.Item(id))
            it.startDragAndDrop(data, View.DragShadowBuilder(it), id, 0)
            true
        }
    }

    private fun onDragSlot(v: View, e: DragEvent, index: Int): Boolean {
        when (e.action) {
            DragEvent.ACTION_DRAG_STARTED -> return e.clipDescription?.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) == true
            DragEvent.ACTION_DRAG_ENTERED -> v.background = roundRect(palette.key, dp(8f), palette.accent, dpi(2f))
            DragEvent.ACTION_DRAG_EXITED, DragEvent.ACTION_DRAG_ENDED -> v.background = roundRect(palette.key, dp(8f))
            DragEvent.ACTION_DROP -> {
                val id = (e.localState as? String) ?: e.clipData?.getItemAt(0)?.text?.toString() ?: return false
                place(id, index)
            }
        }
        return true
    }

    private fun place(id: String, index: Int) {
        val ids = prefs.keyboardVariables.toMutableList()
        val existing = ids.indexOf(id)
        if (existing >= 0) ids[existing] = ids[index] // swap rather than duplicate
        ids[index] = id
        prefs.keyboardVariables = ids
        renderSlots()
    }

    private fun chooseSlot(id: String) {
        val labels = prefs.keyboardVariables.mapIndexed { i, s ->
            val name = when (s) { Prefs.OP_ASSIGN -> ":="; Prefs.OP_UNSET -> "unset"; else -> VariableCatalog[s]?.let(::nameOf) ?: s }
            "${i + 1}.  $name"
        }.toTypedArray()
        dialogBuilder(this, palette)
            .setTitle(R.string.var_choose_slot)
            .setItems(labels) { _, which -> place(id, which) }
            .setNegativeButton(R.string.cancel, null)
            .create().tintButtons(palette).show()
    }

    private fun details(def: VariableDef) {
        val values = repo.load()
        val message = when {
            def.isUser -> values[def.id]?.let { getString(R.string.var_value) + ": " + valueText(it) } ?: (getString(R.string.var_not_set) + ". " + getString(R.string.var_set_hint))
            else -> describe(def)
        }
        val b = dialogBuilder(this, palette)
            .setTitle(nameOf(def))
            .setMessage(message)
            .setPositiveButton(R.string.var_add_to_keyboard) { _, _ -> chooseSlot(def.id) }
            .setNegativeButton(R.string.cancel, null)
        if (def.isUser && values.containsKey(def.id)) {
            b.setNeutralButton(R.string.var_unset) { _, _ ->
                repo.save(values - def.id)
                recreate()
            }
        }
        b.create().tintButtons(palette).show()
    }
}
