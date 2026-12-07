package app.purecalc.core.editor

import app.purecalc.core.model.Ans
import app.purecalc.core.model.Atom
import app.purecalc.core.model.BigOp
import app.purecalc.core.model.Binomial
import app.purecalc.core.model.Fraction
import app.purecalc.core.model.Integral
import app.purecalc.core.model.Log
import app.purecalc.core.model.Matrix
import app.purecalc.core.model.NthRoot
import app.purecalc.core.model.Op
import app.purecalc.core.model.OpKind
import app.purecalc.core.model.Power
import app.purecalc.core.model.Row
import app.purecalc.core.model.Sym

/**
 * Cursor-based editing of a [Row] tree. All keyboard input goes through here, so the
 * same rules apply whichever keyboard section or gesture produced it.
 */
class Editor(root: Row = Row()) {

    var root: Row = root
        private set
    var cursorRow: Row = root
        private set
    var cursorIndex: Int = root.size
        private set

    /** Bumped on every change so views can cheaply detect that they need to redraw. */
    var revision: Long = 0
        private set

    val isEmpty: Boolean get() = root.isEmpty

    private data class Location(val parentRow: Row, val atomIndex: Int, val atom: Atom, val slotIndex: Int)

    fun setContent(row: Row) {
        root = row
        cursorRow = row
        cursorIndex = row.size
        changed()
    }

    fun clear() = setContent(Row())

    fun placeCursor(row: Row, index: Int) {
        if (row !== root && locate(row) == null) return
        cursorRow = row
        cursorIndex = index.coerceIn(0, row.size)
        changed()
    }

    // ---------------------------------------------------------------- insertion

    fun insertSym(text: String) = insertSimple(Sym(text))

    fun insertOp(kind: OpKind) = insertSimple(Op(kind))

    private fun insertSimple(atom: Atom) {
        cursorRow.atoms.add(cursorIndex, atom)
        cursorIndex++
        changed()
    }

    /**
     * Inserts a structured atom. With [enterSlot] the cursor moves into that slot
     * (in traversal order); otherwise it lands after the atom.
     */
    fun insertAtom(atom: Atom, enterSlot: Int? = 0) {
        cursorRow.atoms.add(cursorIndex, atom)
        if (enterSlot != null && atom.slots.isNotEmpty()) {
            val slot = atom.slots[enterSlot]
            cursorRow = slot
            cursorIndex = slot.size
        } else {
            cursorIndex++
        }
        changed()
    }

    /** "÷": takes the operand left of the cursor as numerator, like a handwritten fraction bar. */
    fun insertFraction() {
        val range = previousOperandRange()
        if (range.isEmpty()) {
            insertAtom(Fraction(), enterSlot = 0)
            return
        }
        val taken = cursorRow.atoms.subList(range.first, range.last + 1).toList()
        repeat(taken.size) { cursorRow.atoms.removeAt(range.first) }
        cursorIndex = range.first
        insertAtom(Fraction(Row(taken), Row()), enterSlot = 1)
    }

    /** A superscript. With a fixed [exponent] (², ⁻¹, ᵀ) the cursor stays on the base line. */
    fun insertPower(exponent: Row? = null) {
        if (exponent == null) insertAtom(Power(), enterSlot = 0) else insertAtom(Power(exponent), enterSlot = null)
    }

    /** Pastes a copy of [row] at the cursor. */
    fun insertRow(row: Row) {
        val copy = row.deepCopy()
        cursorRow.atoms.addAll(cursorIndex, copy.atoms)
        cursorIndex += copy.size
        changed()
    }

    fun insertAns() = insertSimple(Ans)

    /**
     * Atoms immediately left of the cursor that form one operand: everything back to
     * the nearest infix operator or unmatched "(" in the current row.
     */
    fun previousOperandRange(): IntRange {
        val atoms = cursorRow.atoms
        var i = cursorIndex - 1
        var depth = 0
        while (i >= 0) {
            val a = atoms[i]
            if (a is Sym && a.text == ")") depth++
            if (a is Sym && a.text == "(") {
                if (depth == 0) break
                depth--
            }
            if (depth == 0 && a is Op) break
            i--
        }
        return (i + 1) until cursorIndex
    }

    // ---------------------------------------------------------------- deletion

    fun backspace() {
        if (cursorIndex > 0) {
            val atom = cursorRow.atoms[cursorIndex - 1]
            val order = traversal(atom)
            if (order.isEmpty() || atom.slots.all { it.isEmpty }) {
                cursorRow.atoms.removeAt(cursorIndex - 1)
                cursorIndex--
            } else {
                val slot = atom.slots[order.last()]
                cursorRow = slot
                cursorIndex = slot.size
            }
            changed()
            return
        }
        val loc = locate(cursorRow) ?: return // at the very start of the input
        val atom = loc.atom
        val order = traversal(atom)
        val pos = order.indexOf(loc.slotIndex)
        when {
            atom.slots.all { it.isEmpty } -> {
                loc.parentRow.atoms.removeAt(loc.atomIndex)
                cursorRow = loc.parentRow
                cursorIndex = loc.atomIndex
            }
            pos > 0 -> {
                val prev = atom.slots[order[pos - 1]]
                cursorRow = prev
                cursorIndex = prev.size
            }
            atom.slots.size == 1 || atom.slots.count { !it.isEmpty } == 1 -> {
                // Unwrap: replace the structure with the content of its only non-empty slot.
                val content = atom.slots.first { !it.isEmpty }.atoms.toList()
                loc.parentRow.atoms.removeAt(loc.atomIndex)
                loc.parentRow.atoms.addAll(loc.atomIndex, content)
                cursorRow = loc.parentRow
                cursorIndex = loc.atomIndex
            }
            else -> {
                cursorRow = loc.parentRow
                cursorIndex = loc.atomIndex
            }
        }
        changed()
    }

    // ---------------------------------------------------------------- movement

    fun moveRight(): Boolean {
        if (cursorIndex < cursorRow.size) {
            val atom = cursorRow.atoms[cursorIndex]
            val order = traversal(atom)
            if (order.isNotEmpty()) {
                cursorRow = atom.slots[order.first()]
                cursorIndex = 0
            } else {
                cursorIndex++
            }
            changed()
            return true
        }
        val loc = locate(cursorRow) ?: return false
        val order = traversal(loc.atom)
        val pos = order.indexOf(loc.slotIndex)
        if (pos < order.size - 1) {
            cursorRow = loc.atom.slots[order[pos + 1]]
            cursorIndex = 0
        } else {
            cursorRow = loc.parentRow
            cursorIndex = loc.atomIndex + 1
        }
        changed()
        return true
    }

    fun moveLeft(): Boolean {
        if (cursorIndex > 0) {
            val atom = cursorRow.atoms[cursorIndex - 1]
            val order = traversal(atom)
            if (order.isNotEmpty()) {
                val slot = atom.slots[order.last()]
                cursorRow = slot
                cursorIndex = slot.size
            } else {
                cursorIndex--
            }
            changed()
            return true
        }
        val loc = locate(cursorRow) ?: return false
        val order = traversal(loc.atom)
        val pos = order.indexOf(loc.slotIndex)
        if (pos > 0) {
            val slot = loc.atom.slots[order[pos - 1]]
            cursorRow = slot
            cursorIndex = slot.size
        } else {
            cursorRow = loc.parentRow
            cursorIndex = loc.atomIndex
        }
        changed()
        return true
    }

    fun moveUp(): Boolean = moveVertically(up = true)
    fun moveDown(): Boolean = moveVertically(up = false)

    private fun moveVertically(up: Boolean): Boolean {
        // Entering a superscript from the base line: "up" next to an exponent goes into it.
        if (up) {
            val next = cursorRow.atoms.getOrNull(cursorIndex)
            val prev = cursorRow.atoms.getOrNull(cursorIndex - 1)
            val power = (next as? Power) ?: (prev as? Power)
            if (power != null) {
                cursorRow = power.exponent
                cursorIndex = power.exponent.size
                changed()
                return true
            }
        }
        var row = cursorRow
        while (true) {
            val loc = locate(row) ?: return false
            if (loc.atom is Power && !up) {
                cursorRow = loc.parentRow
                cursorIndex = loc.atomIndex + 1
                changed()
                return true
            }
            val target = verticalNeighbour(loc.atom, loc.slotIndex, up)
            if (target != null) {
                val slot = loc.atom.slots[target]
                cursorRow = slot
                cursorIndex = slot.size
                changed()
                return true
            }
            row = loc.parentRow
        }
    }

    // ---------------------------------------------------------------- structure helpers

    /** Slot indices in the order the cursor visits them moving right. */
    private fun traversal(atom: Atom): List<Int> = when (atom) {
        is BigOp -> listOf(0, 1, 2, 3)
        is Integral -> listOf(0, 1, 2, 3)
        else -> atom.slots.indices.toList()
    }

    private fun verticalNeighbour(atom: Atom, slot: Int, up: Boolean): Int? = when (atom) {
        is Fraction -> if (up) (if (slot == 1) 0 else null) else (if (slot == 0) 1 else null)
        is Binomial -> if (up) (if (slot == 1) 0 else null) else (if (slot == 0) 1 else null)
        is NthRoot -> if (up) (if (slot == 1) 0 else null) else (if (slot == 0) 1 else null)
        is Log -> if (up) (if (slot == 0) 1 else null) else (if (slot == 1) 0 else null)
        // BigOp slots: 0 index, 1 lower, 2 upper, 3 body
        is BigOp -> when {
            up && slot != 2 -> 2
            !up && slot == 2 -> 1
            !up && slot == 3 -> 1
            else -> null
        }
        // Integral slots: 0 lower, 1 upper, 2 body, 3 variable
        is Integral -> when {
            up && slot == 0 -> 1
            up && slot == 2 -> 1
            !up && slot == 1 -> 0
            !up && slot == 2 -> 0
            else -> null
        }
        is Matrix -> {
            val r = slot / atom.cols
            val c = slot % atom.cols
            val nr = if (up) r - 1 else r + 1
            if (nr in 0 until atom.rows) nr * atom.cols + c else null
        }
        else -> null
    }

    private fun locate(target: Row): Location? = findIn(root, target)

    private fun findIn(row: Row, target: Row): Location? {
        for ((i, atom) in row.atoms.withIndex()) {
            for ((s, slot) in atom.slots.withIndex()) {
                if (slot === target) return Location(row, i, atom, s)
                findIn(slot, target)?.let { return it }
            }
        }
        return null
    }

    /** True when the cursor is inside (or directly at) the given row. Used by renderers. */
    fun isCursorIn(row: Row): Boolean = cursorRow === row

    private fun changed() {
        revision++
    }

    companion object {
        /** True for keys that act on a left operand and so pick up ANS on empty input. */
        fun startsWithLeftOperand(kind: OpKind): Boolean = kind != OpKind.MINUS
    }
}
