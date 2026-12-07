package app.purecalc

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.robolectric.RuntimeEnvironment
import app.purecalc.core.model.Serializer
import app.purecalc.data.ColourMode
import app.purecalc.data.Prefs
import app.purecalc.keyboard.KeyboardView
import app.purecalc.keyboard.Section
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * Renders the main screens to PNG files under app/build/screenshots so the layout and
 * maths typesetting can be inspected without a device. The engine (a WebView) doesn't run
 * under Robolectric, so the history is seeded with results the engine produces.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val outDir = File(System.getProperty("purecalc.screenshots") ?: "build/screenshots").apply { mkdirs() }

    @Before
    fun seed() {
        Prefs(context).apply {
            resetAll()
            introDone = true
        }
        // Input rows are typed with the same key DSL as the core tests would use; results are
        // genuine Algebrite outputs (see EngineIntegrationTest).
        val entries = listOf(
            Triple("""[ "0" "." "1" op:PLUS "0" "." "2" ]""", "3/10", "0.3"),
            Triple("""[ sqrt[ "8" ] ]""", "2*2^(1/2)", "2.8284271247461903"),
            Triple("""[ frac[ "1" ][ "3" ] op:PLUS frac[ "1" ][ "6" ] ]""", "1/2", "0.5"),
            Triple("""[ sum[ var:usr_k ][ "1" ][ "1" "0" ][ var:usr_k pow[ "2" ] ] ]""", "385", "385.0"),
            Triple("""[ int[ "0" ][ "1" ][ var:usr_x pow[ "2" ] ][ var:usr_x ] ]""", "1/3", "0.3333333333333333"),
            Triple("""[ mat:2x2[ "1" ][ "2" ][ "3" ][ "4" ] pow[ op:MINUS "1" ] ]""", "[[-2,1],[3/2,-1/2]]", "[[-2.0,1.0],[1.5,-0.5]]"),
            Triple("""[ "1" "0" "0" "0" "0" "0" op:TIMES frac[ "1" ][ "7" ] ]""", "100000/7", "14285.714285714286"),
        )
        val arr = JSONArray()
        for ((input, exact, decimal) in entries) {
            Serializer.decode(input) // fail early if the fixture is malformed
            arr.put(JSONObject().put("in", input).put("exact", exact).put("decimal", decimal).put("showExact", true))
        }
        arr.put(JSONObject().put("in", """[ "1" frac[ "1" ][ "0" ] ]""").put("error", "DIVISION_BY_ZERO"))
        File(context.filesDir, "history.json").writeText(arr.toString())
    }

    private fun capture(activity: Activity, name: String) {
        ShadowLooper.idleMainLooper()
        val root: View = activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val f = File(outDir, "$name.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(f.length() > 0)
    }

    private fun calculator(): CalculatorActivity =
        Robolectric.buildActivity(CalculatorActivity::class.java).setup().get()

    @Test fun calculatorLight() = capture(calculator(), "calculator-light")

    @Test fun calculatorDark() {
        Prefs(context).colourMode = ColourMode.DARK
        capture(calculator(), "calculator-dark")
    }

    @Test fun calculatorDoubleKeyboard() {
        Prefs(context).keyboardLayout = app.purecalc.data.KeyboardLayoutMode.DOUBLE
        capture(calculator(), "calculator-double")
    }

    @Test fun keyboardSections() {
        val a = calculator()
        val kb = findKeyboard(a.window.decorView) ?: error("no keyboard")
        for (s in Section.entries) {
            a.runOnUiThread { kb.show(s) }
            ShadowLooper.idleMainLooper()
            capture(a, "keyboard-${s.name.lowercase()}")
        }
    }

    @Test fun typing() {
        val a = calculator()
        for (k in listOf("2", "sqrt", "3", "back", "back", "8")) a.onKey(k, false)
        a.onKey("plus", false)
        a.onKey("sum", false)
        capture(a, "calculator-typing")
    }

    @Test fun settings() = capture(Robolectric.buildActivity(SettingsActivity::class.java).setup().get(), "settings")
    @Test fun variables() = capture(Robolectric.buildActivity(VariablesActivity::class.java).setup().get(), "variables")
    @Test fun intro() {
        Prefs(context).introDone = false
        capture(Robolectric.buildActivity(IntroActivity::class.java).setup().get(), "intro")
    }

    private fun findKeyboard(v: View): KeyboardView? {
        if (v is KeyboardView) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) findKeyboard(v.getChildAt(i))?.let { return it }
        return null
    }
}
