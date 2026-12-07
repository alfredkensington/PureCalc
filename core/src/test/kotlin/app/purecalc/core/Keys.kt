package app.purecalc.core

import app.purecalc.core.editor.Editor
import app.purecalc.core.model.BigOp
import app.purecalc.core.model.BigOpKind
import app.purecalc.core.model.Binomial
import app.purecalc.core.model.Derivative
import app.purecalc.core.model.Func
import app.purecalc.core.model.FuncKind
import app.purecalc.core.model.Integral
import app.purecalc.core.model.Log
import app.purecalc.core.model.Matrix
import app.purecalc.core.model.NthRoot
import app.purecalc.core.model.OpKind
import app.purecalc.core.model.Row
import app.purecalc.core.model.Sqrt
import app.purecalc.core.model.VarRef

/**
 * Test helper that drives an [Editor] the way the keyboard does. Keys are separated by
 * spaces, e.g. `"1 2 ÷ 3 → + sin π"`. Arrows move the cursor; ⌫ is backspace.
 */
object Keys {
    private val funcs = FuncKind.entries.associateBy { it.display }
    private val userVars = setOf("a", "b", "c", "d", "k", "l", "m", "n", "x", "y", "z")

    fun press(editor: Editor, keys: String): Editor {
        for (k in keys.trim().split(Regex("\\s+"))) {
            when {
                k.isEmpty() -> {}
                k.all { it.isDigit() } -> k.forEach { editor.insertSym(it.toString()) }
                k in setOf(".", "(", ")", "π", "e", "i", "!", "T") -> editor.insertSym(k)
                k == "+" -> editor.insertOp(OpKind.PLUS)
                k == "−" || k == "-" -> editor.insertOp(OpKind.MINUS)
                k == "×" -> editor.insertOp(OpKind.TIMES)
                k == "mod" -> editor.insertOp(OpKind.MOD)
                k == ":=" -> editor.insertOp(OpKind.ASSIGN)
                k == "÷" -> editor.insertFraction()
                k == "^" -> editor.insertPower()
                k == "²" -> editor.insertPower(Row.of("2"))
                k == "⁻¹" -> editor.insertPower(Row.of(app.purecalc.core.model.Op(OpKind.MINUS), app.purecalc.core.model.Sym("1")))
                k == "ᵀ" -> editor.insertPower(Row.of("T"))
                k == "√" -> editor.insertAtom(Sqrt())
                k == "ⁿ√" -> editor.insertAtom(NthRoot())
                k == "log" -> editor.insertAtom(Log())
                k == "C" -> editor.insertAtom(Binomial())
                k == "Σ" -> editor.insertAtom(BigOp(BigOpKind.SUM))
                k == "Π" -> editor.insertAtom(BigOp(BigOpKind.PRODUCT))
                k == "∫" -> editor.insertAtom(Integral())
                k == "d/d" -> editor.insertAtom(Derivative())
                k.startsWith("mat") -> editor.insertAtom(Matrix(k[3].digitToInt(), k[4].digitToInt()))
                k == "ans" -> editor.insertAns()
                k == "→" -> editor.moveRight()
                k == "←" -> editor.moveLeft()
                k == "↑" -> editor.moveUp()
                k == "↓" -> editor.moveDown()
                k == "⌫" -> editor.backspace()
                k in funcs -> editor.insertAtom(Func(funcs.getValue(k)))
                k in userVars -> editor.insertAtom(VarRef("usr_$k"), enterSlot = null)
                k.startsWith("var:") -> editor.insertAtom(VarRef(k.removePrefix("var:")), enterSlot = null)
                else -> error("unknown key '$k'")
            }
        }
        return editor
    }

    fun row(keys: String): Row = press(Editor(), keys).root
}
