package app.purecalc.core

import app.purecalc.core.editor.Editor
import app.purecalc.core.model.PlainText
import app.purecalc.core.model.Row
import app.purecalc.core.model.Serializer
import app.purecalc.core.model.Sym
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class EditorTest {

    private fun typed(keys: String) = PlainText.of(Keys.row(keys))

    @Test
    fun `digits and operators go in order`() {
        assertEquals("12+3×4", typed("1 2 + 3 × 4"))
    }

    @Test
    fun `divide wraps the operand left of the cursor and moves to the denominator`() {
        val e = Keys.press(Editor(), "1 2 ÷ 3")
        assertEquals("(12)/(3)", PlainText.of(e.root))
        assertEquals(1, e.cursorIndex)
    }

    @Test
    fun `divide only takes back to the previous operator`() {
        assertEquals("1+(2π)/(3)", typed("1 + 2 π ÷ 3"))
    }

    @Test
    fun `divide takes a whole parenthesised group`() {
        assertEquals("2×((1+2))/(4)", typed("2 × ( 1 + 2 ) ÷ 4"))
    }

    @Test
    fun `divide with nothing before it starts in the numerator`() {
        assertEquals("(5)/()", typed("÷ 5"))
    }

    @Test
    fun `right arrow leaves a structure`() {
        assertEquals("(1)/(2)+3", typed("1 ÷ 2 → + 3"))
    }

    @Test
    fun `power puts the cursor in the exponent and squared does not`() {
        assertEquals("2^(10)+1", typed("2 ^ 1 0 → + 1"))
        assertEquals("3^(2)+1", typed("3 ² + 1"))
    }

    @Test
    fun `up and down move between numerator and denominator`() {
        assertEquals("(17)/(2)", typed("1 ÷ 2 ↑ 7"))
        assertEquals("(1)/(23)", typed("1 ÷ 2 ↑ ↓ 3"))
    }

    @Test
    fun `up from the base line enters an adjacent exponent`() {
        assertEquals("2^(34)", typed("2 ^ 3 → ↑ 4"))
    }

    @Test
    fun `backspace deletes simple atoms`() {
        assertEquals("12", typed("1 2 3 ⌫"))
    }

    @Test
    fun `backspace on a filled structure moves into it and then edits inside`() {
        assertEquals("√(1)", typed("√ 1 2 → ⌫ ⌫"))
    }

    @Test
    fun `backspace on an empty structure removes it`() {
        assertEquals("1", typed("1 √ ⌫"))
    }

    @Test
    fun `backspace at the start of a denominator goes back to the numerator`() {
        val e = Keys.press(Editor(), "1 ÷ 2 ⌫ ⌫ 5")
        assertEquals("(15)/()", PlainText.of(e.root))
    }

    @Test
    fun `backspace at the start of a single-slot structure unwraps it`() {
        assertEquals("1+5", typed("1 + √ 5 ← ⌫"))
    }

    @Test
    fun `left and right walk every slot of a sum`() {
        val e = Keys.press(Editor(), "Σ k → 1 → 1 0 → k ²")
        assertEquals("Σ[k=1..10](k^(2))", PlainText.of(e.root))
    }

    @Test
    fun `matrix cells are reachable with arrows`() {
        assertEquals("[[1, 2], [3, 4]]", typed("mat22 1 → 2 → 3 → 4"))
        assertEquals("[[1, 2], [3, 4]]", typed("mat22 1 → 2 ↓ 4 ← ← 3"))
    }

    @Test
    fun `clear empties the editor`() {
        val e = Keys.press(Editor(), "1 + 2")
        e.clear()
        assertTrue(e.isEmpty)
        assertSame(e.root, e.cursorRow)
    }

    @Test
    fun `cursor stays within bounds at the edges`() {
        assertEquals("21", typed("1 ← ← ← 2"))
        assertEquals("12", typed("1 → → → 2"))
    }

    @Test
    fun `serializer round-trips every structure`() {
        val keys = "1 . 5 + ( 2 ) ÷ 3 → × π ^ 2 → − √ 4 → + ⁿ√ 3 → 8 → + log 2 → 8 → + C 5 → 2 → + Σ k → 1 → 3 → k → " +
            "+ ∫ 0 → 1 → x ² → x → + d/d x → x ³ → + mat22 1 → 2 → 3 → 4 → ᵀ + sin x → + abs − 1 → + ans + a := 2 ! mod 3 + e i"
        val row = Keys.row(keys.replace("³", "^ 3 →"))
        val text = Serializer.encode(row)
        assertEquals(row, Serializer.decode(text))
        assertEquals(text, Serializer.encode(Serializer.decode(text)))
    }

    @Test
    fun `serializer escapes quotes`() {
        val row = Row(listOf(Sym("\""), Sym("\\")))
        assertEquals(row, Serializer.decode(Serializer.encode(row)))
    }
}
