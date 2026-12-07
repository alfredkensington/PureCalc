package app.purecalc

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.TextView
import app.purecalc.core.editor.Editor
import app.purecalc.core.engine.AngleMode
import app.purecalc.core.engine.CalcError
import app.purecalc.core.engine.Calculator
import app.purecalc.core.engine.Evaluation
import app.purecalc.core.engine.VariableStore
import app.purecalc.core.model.Ans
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
import app.purecalc.core.model.Op
import app.purecalc.core.model.OpKind
import app.purecalc.core.model.PlainText
import app.purecalc.core.model.Row
import app.purecalc.core.model.Sqrt
import app.purecalc.core.model.Sym
import app.purecalc.core.model.VarRef
import app.purecalc.core.model.VariableCatalog
import app.purecalc.data.HistoryEntry
import app.purecalc.data.HistoryStore
import app.purecalc.data.KeyboardLayoutMode
import app.purecalc.data.Palette
import app.purecalc.data.Prefs
import app.purecalc.data.VariableRepository
import app.purecalc.engine.AlgebriteEngine
import app.purecalc.engine.CalculationCancelledException
import app.purecalc.keyboard.IconView
import app.purecalc.keyboard.KeyboardListener
import app.purecalc.keyboard.KeyboardView
import app.purecalc.keyboard.Section
import app.purecalc.ui.Fonts
import app.purecalc.ui.HistoryActions
import app.purecalc.ui.HistoryItemView
import app.purecalc.ui.MathStyle
import app.purecalc.ui.MathView
import app.purecalc.ui.Snack
import app.purecalc.ui.applyWindowColours
import app.purecalc.ui.dialogBuilder
import app.purecalc.ui.dp
import app.purecalc.ui.dpi
import app.purecalc.ui.themeFor
import app.purecalc.ui.tintButtons
import java.util.concurrent.Executors

class CalculatorActivity : Activity(), KeyboardListener, HistoryActions {

    private lateinit var prefs: Prefs
    private lateinit var palette: Palette
    private lateinit var style: MathStyle
    private lateinit var historyStore: HistoryStore
    private lateinit var variableRepo: VariableRepository
    private lateinit var engine: AlgebriteEngine
    private lateinit var calculator: Calculator
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private val editor = Editor()
    private var history = mutableListOf<HistoryEntry>()
    private var variables = VariableStore()
    private var busy = false
    private var settingsStamp = ""

    private lateinit var root: FrameLayout
    private lateinit var list: ListView
    private lateinit var adapter: HistoryAdapter
    private lateinit var inputView: MathView
    private lateinit var inputScroll: HorizontalScrollView
    private lateinit var progress: View
    private lateinit var mainKeyboard: KeyboardView
    private var auxKeyboard: KeyboardView? = null
    private lateinit var snack: Snack
    private lateinit var keyboardArea: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        palette = Palette.of(this, prefs)
        themeFor(palette)
        super.onCreate(savedInstanceState)

        if (PureCalcApp.pendingCrash(this) != null) {
            startActivity(Intent(this, CrashActivity::class.java))
            finish()
            return
        }
        if (!prefs.introDone) {
            startActivity(Intent(this, IntroActivity::class.java))
            finish()
            return
        }

        applyWindowColours(palette)
        style = MathStyle(this, palette, prefs)
        historyStore = HistoryStore(this)
        variableRepo = VariableRepository(this)
        history = historyStore.load()
        variables = VariableStore(variableRepo.load())
        engine = AlgebriteEngine(this)
        calculator = Calculator(engine)
        settingsStamp = stamp()

        savedInstanceState?.getString(STATE_INPUT)?.let {
            runCatching { app.purecalc.core.model.Serializer.decode(it) }.getOrNull()?.let(editor::setContent)
        }
        buildUi()
    }

    /** The settings that need a rebuilt screen when they change. */
    private fun stamp() = listOf(prefs.colourMode, prefs.accent, prefs.keyboardSize, prefs.keyboardLayout, prefs.numberFormat).joinToString()

    override fun onResume() {
        super.onResume()
        if (!::calculator.isInitialized) return
        if (stamp() != settingsStamp) { recreate(); return }
        variables = VariableStore(variableRepo.load())
        mainKeyboard.refresh()
        auxKeyboard?.refresh()
        adapter.notifyDataSetChanged()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::calculator.isInitialized) outState.putString(STATE_INPUT, app.purecalc.core.model.Serializer.encode(editor.root))
    }

    override fun onDestroy() {
        if (::engine.isInitialized) engine.destroy()
        worker.shutdownNow()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!::calculator.isInitialized) return
        // The keyboard arrangement depends on the screen shape; rebuild in place (keeps the engine warm).
        buildUi()
    }

    // ------------------------------------------------------------------ layout

    @SuppressLint("ClickableViewAccessibility")
    private fun buildUi() {
        root = FrameLayout(this)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        snack = Snack(root, palette) { keyboardArea.height }

        adapter = HistoryAdapter(dp(26f))
        list = ListView(this).apply {
            divider = null
            dividerHeight = 0
            isStackFromBottom = true
            transcriptMode = AbsListView.TRANSCRIPT_MODE_NORMAL
            selector = android.graphics.drawable.ColorDrawable(0)
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            this.adapter = this@CalculatorActivity.adapter
        }
        val listHost = FrameLayout(this)
        listHost.addView(list, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val empty = TextView(this).apply {
            text = getString(R.string.empty_history_hint)
            setTextColor(palette.textSecondary)
            textSize = 15f
            typeface = Fonts.regular(this@CalculatorActivity)
            gravity = Gravity.CENTER
        }
        listHost.addView(empty, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        list.emptyView = empty
        column.addView(listHost, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Input line.
        val inputCard = FrameLayout(this).apply { setBackgroundColor(palette.surface) }
        inputView = MathView(this, style, dp(30f), editing = true).apply {
            editor = this@CalculatorActivity.editor
            minContentHeight = dp(30f)
            setPadding(dpi(20f), dpi(14f), dpi(28f), dpi(14f))
            onCursorPlaced = { afterEdit(scroll = true); maybeSwipeHint() }
        }
        inputScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(inputView)
        }
        inputCard.addView(inputScroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        progress = View(this).apply {
            setBackgroundColor(palette.accent)
            visibility = View.INVISIBLE
        }
        inputCard.addView(progress, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(2f), Gravity.TOP))
        column.addView(inputCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        keyboardArea = LinearLayout(this)
        buildKeyboards()
        column.addView(keyboardArea, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Keep content clear of the status and navigation bars (edge-to-edge on Android 15).
        root.setOnApplyWindowInsetsListener { v, insets ->
            val (top, bottom) = if (Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                i.top to i.bottom
            } else @Suppress("DEPRECATION") (insets.systemWindowInsetTop to insets.systemWindowInsetBottom)
            column.setPadding(0, top, 0, 0)
            keyboardArea.setPadding(0, 0, 0, bottom)
            keyboardArea.setBackgroundColor(palette.keyboardBackground)
            v.onApplyWindowInsets(insets)
            insets
        }
        setContentView(root)
        afterEdit(scroll = true)
        list.post { list.setSelection(adapter.count - 1) }
    }

    private fun wantsDouble(): Boolean {
        val cfg = resources.configuration
        return when (prefs.keyboardLayout) {
            KeyboardLayoutMode.DOUBLE -> true
            KeyboardLayoutMode.SINGLE, KeyboardLayoutMode.DRAGGABLE -> false
            // Two keyboards only where they leave room for the history: tall tablets, or wide landscape.
            KeyboardLayoutMode.AUTOMATIC -> cfg.screenHeightDp >= 1000 || (cfg.orientation == Configuration.ORIENTATION_LANDSCAPE && cfg.screenWidthDp >= 900)
        }
    }

    private fun buildKeyboards() {
        keyboardArea.removeAllViews()
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        mainKeyboard = KeyboardView(this, palette, prefs, style, this, Section.NUMBERS)
        auxKeyboard = null
        when {
            wantsDouble() -> {
                val aux = KeyboardView(this, palette, prefs, style, this, Section.OPERATORS)
                auxKeyboard = aux
                keyboardArea.orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                val lp = { if (landscape) LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) else LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) }
                keyboardArea.addView(aux, lp())
                keyboardArea.addView(mainKeyboard, lp())
            }
            prefs.keyboardLayout == KeyboardLayoutMode.DRAGGABLE -> buildDraggable()
            else -> {
                keyboardArea.orientation = LinearLayout.VERTICAL
                keyboardArea.addView(mainKeyboard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        }
    }

    /** Single keyboard with a handle: drag it up to reveal a second keyboard above it. */
    @SuppressLint("ClickableViewAccessibility")
    private fun buildDraggable() {
        keyboardArea.orientation = LinearLayout.VERTICAL
        val aux = KeyboardView(this, palette, prefs, style, this, Section.OPERATORS)
        auxKeyboard = aux
        val clip = FrameLayout(this).apply { clipChildren = true }
        clip.addView(aux, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        val handle = FrameLayout(this).apply {
            setBackgroundColor(palette.keyboardBackground)
            addView(IconView(this@CalculatorActivity, IconView.Icon.DRAG, palette.textSecondary), FrameLayout.LayoutParams(dpi(36f), dpi(20f), Gravity.CENTER))
            contentDescription = "Keyboard handle"
        }
        keyboardArea.addView(handle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(22f)))
        keyboardArea.addView(clip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
        keyboardArea.addView(mainKeyboard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        aux.measure(View.MeasureSpec.makeMeasureSpec(resources.displayMetrics.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        val full = aux.measuredHeight
        var startY = 0f
        var startH = 0
        fun setH(h: Int) { clip.layoutParams = (clip.layoutParams as LinearLayout.LayoutParams).apply { height = h.coerceIn(0, full) }; clip.requestLayout() }
        handle.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startY = ev.rawY; startH = clip.height }
                MotionEvent.ACTION_MOVE -> setH((startH + (startY - ev.rawY)).toInt())
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val moved = kotlin.math.abs(ev.rawY - startY) > dp(8f)
                    val target = if (!moved) (if (clip.height > 0) 0 else full) else if (clip.height > full / 2) full else 0
                    ValueAnimator.ofInt(clip.height, target).apply {
                        duration = if (prefs.animations) 180 else 0
                        addUpdateListener { setH(it.animatedValue as Int) }
                        start()
                    }
                }
            }
            true
        }
    }

    // ------------------------------------------------------------------ editing

    private fun afterEdit(scroll: Boolean = true) {
        inputView.contentChanged()
        if (scroll) inputScroll.post {
            val x = inputView.cursorX() ?: return@post
            val margin = dpi(40f)
            val sx = inputScroll.scrollX
            val w = inputScroll.width
            if (x < sx + margin) inputScroll.smoothScrollTo((x - margin).toInt().coerceAtLeast(0), 0)
            else if (x > sx + w - margin) inputScroll.smoothScrollTo((x - w + margin).toInt(), 0)
        }
    }

    /** After a few taps to move the cursor, point out that swiping the keyboard does it too. */
    private fun maybeSwipeHint() {
        if (prefs.swipeHintShown) return
        prefs.tapCount = prefs.tapCount + 1
        if (prefs.tapCount < 3) return
        prefs.swipeHintShown = true
        dialogBuilder(this, palette)
            .setTitle(R.string.swipe_hint_title)
            .setMessage(R.string.swipe_hint_text)
            .setPositiveButton(R.string.ok, null)
            .create().tintButtons(palette).show()
    }

    private val ans: String?
        get() = history.lastOrNull { it.error == null && it.exact != null && it.note != NOTE_UNSET }?.exact

    /** Keys that start with a left operand get ANS automatically on an empty input. */
    private fun maybeAutoAns(id: String) {
        if (id !in LEFT_OPERAND_KEYS || !editor.isEmpty || !prefs.autoAns || ans == null) return
        editor.insertAns()
        if (!prefs.ansDialogShown) {
            prefs.ansDialogShown = true
            dialogBuilder(this, palette)
                .setTitle(R.string.ans_dialog_title)
                .setMessage(R.string.ans_dialog_text)
                .setPositiveButton(R.string.keep_it, null)
                .setNegativeButton(R.string.turn_off) { _, _ -> prefs.autoAns = false }
                .create().tintButtons(palette).show()
        }
    }

    override fun onKey(id: String, withAns: Boolean) {
        if (busy && id != "cancel") return
        val e = editor
        if (withAns && (id in LEFT_OPERAND_KEYS || id == "minus")) e.insertAns() else maybeAutoAns(id)
        // Structures whose main slot takes ANS on a long press: (atom, slot that receives ANS).
        fun structure(atom: app.purecalc.core.model.Atom, ansSlot: Int) {
            if (withAns) { e.insertAtom(atom, ansSlot); e.insertAns() } else e.insertAtom(atom)
        }
        when (id) {
            in DIGITS, ".", "(", ")" -> e.insertSym(id)
            "pi" -> e.insertSym("π")
            "e", "i" -> e.insertSym(id)
            "ans" -> e.insertAns()
            "sq" -> e.insertPower(Row.of("2"))
            "pow" -> e.insertPower()
            "sqrt" -> structure(Sqrt(), 0)
            "root" -> structure(NthRoot(), 1)
            "ln" -> structure(Func(FuncKind.LN), 0)
            "log" -> structure(Log(), 1)
            "pow10" -> { e.insertSym("1"); e.insertSym("0"); e.insertPower(); if (withAns) e.insertAns() }
            in TRIG -> structure(Func(FuncKind.entries.first { it.display == id }), 0)
            "sum" -> structure(BigOp(BigOpKind.SUM), 3)
            "prod" -> structure(BigOp(BigOpKind.PRODUCT), 3)
            "binom" -> structure(Binomial(), 0)
            "fact" -> e.insertSym("!")
            "int" -> structure(Integral(), 2)
            "deriv" -> structure(Derivative(), 1)
            "mod" -> e.insertOp(OpKind.MOD)
            "mat" -> if (withAns) { pickMatrixSize(); return } else e.insertAtom(Matrix(2, 2))
            "inv" -> e.insertPower(Row(listOf(Op(OpKind.MINUS), Sym("1"))))
            "transpose" -> e.insertPower(Row.of("T"))
            "det" -> structure(Func(FuncKind.DET), 0)
            "div" -> e.insertFraction()
            "mul" -> e.insertOp(OpKind.TIMES)
            "plus" -> e.insertOp(OpKind.PLUS)
            "minus" -> e.insertOp(OpKind.MINUS)
            "assign" -> e.insertOp(OpKind.ASSIGN)
            "unset" -> e.insertAtom(Func(FuncKind.UNSET))
            "back" -> if (withAns) clearInput() else e.backspace()
            "enter" -> { evaluate(); return }
            "cancel" -> { engine.cancel(); return }
            "varmore" -> { startActivity(Intent(this, VariablesActivity::class.java)); return }
            "settings" -> { startActivity(Intent(this, SettingsActivity::class.java)); return }
            "about" -> { startActivity(Intent(this, AboutActivity::class.java)); return }
            "report" -> { reportProblem(); return }
            "clear_history" -> { clearHistory(); return }
            else -> if (id.startsWith("var:")) e.insertAtom(VarRef(id.removePrefix("var:")), enterSlot = null) else return
        }
        afterEdit()
    }

    private fun clearInput() {
        if (editor.isEmpty) return
        val before = editor.root.deepCopy()
        editor.clear()
        afterEdit()
        snack.show(getString(R.string.input_cleared), getString(R.string.undo)) {
            editor.setContent(before)
            afterEdit()
        }
    }

    private fun pickMatrixSize() {
        val sizes = (1..4).flatMap { r -> (1..4).map { c -> r to c } }.filter { it.first * it.second > 1 }
        val labels = sizes.map { "${it.first} × ${it.second}" }.toTypedArray()
        dialogBuilder(this, palette)
            .setItems(labels) { _, which ->
                val (r, c) = sizes[which]
                editor.insertAtom(Matrix(r, c))
                afterEdit()
            }
            .create().tintButtons(palette).show()
    }

    override fun onCursorMove(direction: KeyboardListener.Direction) {
        when (direction) {
            KeyboardListener.Direction.LEFT -> editor.moveLeft()
            KeyboardListener.Direction.RIGHT -> editor.moveRight()
            KeyboardListener.Direction.UP -> editor.moveUp()
            KeyboardListener.Direction.DOWN -> editor.moveDown()
        }
        afterEdit()
    }

    override fun onAngleModeChanged(mode: AngleMode) {
        mainKeyboard.refresh()
        auxKeyboard?.refresh()
    }

    // ------------------------------------------------------------------ evaluation

    private fun evaluate() {
        if (editor.isEmpty || busy) return
        val input = editor.root.deepCopy()
        val settings = prefs.calcSettings
        val ansValue = ans
        val vars = VariableStore(variables.snapshot())
        busy = true
        val showBusy = Runnable { setBusyUi(true) }
        main.postDelayed(showBusy, 200)
        worker.execute {
            val result = try {
                calculator.evaluate(input, settings, ansValue, vars)
            } catch (_: CalculationCancelledException) {
                Evaluation.error(CalcError.CANCELLED)
            } catch (_: Exception) {
                Evaluation.error(CalcError.UNKNOWN)
            }
            main.post {
                if (isDestroyed) return@post
                main.removeCallbacks(showBusy)
                setBusyUi(false)
                busy = false
                finish(input, result, vars)
            }
        }
    }

    private fun setBusyUi(on: Boolean) {
        mainKeyboard.setBusy(on)
        auxKeyboard?.setBusy(on)
        progress.visibility = if (on) View.VISIBLE else View.INVISIBLE
        if (on && prefs.animations) {
            progress.alpha = 1f
            progress.animate().alpha(0.25f).setDuration(600).withEndAction { if (busy) setBusyUi(true) }.start()
        }
    }

    private fun finish(input: Row, r: Evaluation, vars: VariableStore) {
        if (r.error == CalcError.CANCELLED) {
            snack.show(getString(R.string.error_cancelled))
            return
        }
        var note: String? = null
        r.changedVariable?.let { id ->
            variables = vars
            variableRepo.save(vars.snapshot())
            if (!vars.isSet(id)) note = NOTE_UNSET
            val name = VariableCatalog[id]?.symbol ?: id
            snack.show(getString(if (vars.isSet(id)) R.string.variable_set else R.string.variable_unset, name))
        }
        history.add(HistoryEntry(input, r.exact, r.decimal, r.error, note = note))
        while (history.size > HistoryStore.MAX_ENTRIES) history.removeAt(0)
        saveHistory()
        adapter.notifyDataSetChanged()
        list.post { list.smoothScrollToPosition(adapter.count - 1) }
        editor.clear()
        afterEdit()
    }

    private fun saveHistory() {
        val snapshot = history.toList()
        if (worker.isShutdown) historyStore.save(snapshot) else worker.execute { historyStore.save(snapshot) }
    }

    // ------------------------------------------------------------------ history actions

    override fun pasteInput(entry: HistoryEntry) {
        editor.insertRow(entry.input)
        afterEdit()
    }

    override fun pasteResult(entry: HistoryEntry, row: Row) {
        // Paste the exact form so no precision is lost; wrap sums in brackets to keep their meaning.
        val exact = entry.exact?.let { HistoryItemView.toRow(it, decimal = false) } ?: row
        val needsBrackets = exact.atoms.any { it is Op } && !editor.isEmpty
        if (needsBrackets) {
            editor.insertSym("(")
            editor.insertRow(exact)
            editor.insertSym(")")
        } else editor.insertRow(exact)
        afterEdit()
    }

    override fun toggleForm(entry: HistoryEntry) {
        entry.showExact = !(entry.showExact ?: prefs.exactFirst)
        adapter.notifyDataSetChanged()
        saveHistory()
    }

    override fun swipedAway(entry: HistoryEntry) = removeEntry(entry)

    private fun removeEntry(entry: HistoryEntry) {
        val index = history.indexOf(entry)
        if (index < 0) return
        history.removeAt(index)
        adapter.notifyDataSetChanged()
        saveHistory()
        snack.show(getString(R.string.removed_from_history), getString(R.string.undo)) {
            history.add(index.coerceAtMost(history.size), entry)
            adapter.notifyDataSetChanged()
            saveHistory()
        }
    }

    override fun showMenu(entry: HistoryEntry, anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add(0, 1, 0, R.string.paste_to_input)
            if (entry.error == null && entry.exact != null) menu.add(0, 2, 1, R.string.copy_result)
            menu.add(0, 3, 2, R.string.delete)
            menu.add(0, 4, 3, R.string.clear_history)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    1 -> pasteInput(entry)
                    2 -> copyResult(entry)
                    3 -> removeEntry(entry)
                    4 -> clearHistory()
                }
                true
            }
            show()
        }
    }

    private fun copyResult(entry: HistoryEntry) {
        val showExact = entry.showExact ?: prefs.exactFirst
        val text = if (showExact || !Evaluation(entry.exact, entry.decimal).hasDistinctForms) entry.exact else entry.decimal
        val row = HistoryItemView.toRow(text ?: return, decimal = !showExact)
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("PureCalc", PlainText.of(row)))
        if (Build.VERSION.SDK_INT < 33) snack.show(getString(R.string.copied))
    }

    private fun clearHistory() {
        if (history.isEmpty()) return
        val old = history.toList()
        history.clear()
        adapter.notifyDataSetChanged()
        saveHistory()
        snack.show(getString(R.string.history_cleared), getString(R.string.undo)) {
            history.addAll(0, old)
            adapter.notifyDataSetChanged()
            saveHistory()
        }
    }

    private fun reportProblem() {
        val info = packageManager.getPackageInfo(packageName, 0)
        val recent = history.takeLast(5).joinToString("\n") { e ->
            val result = e.error?.name ?: e.exact ?: ""
            "${PlainText.of(e.input)}  =  $result"
        }
        val body = buildString {
            appendLine("PureCalc ${info.versionName}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine()
            appendLine("What happened:")
            appendLine()
            if (recent.isNotEmpty()) { appendLine("Recent calculations:"); appendLine(recent) }
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "PureCalc problem report")
            putExtra(Intent.EXTRA_TEXT, body)
        }
        startActivity(Intent.createChooser(send, getString(R.string.report_problem)))
    }

    // ------------------------------------------------------------------ adapter

    private inner class HistoryAdapter(private val textSize: Float) : BaseAdapter() {
        override fun getCount() = history.size
        override fun getItem(position: Int) = history[position]
        override fun getItemId(position: Int) = history[position].id
        override fun hasStableIds() = true
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val v = convertView as? HistoryItemView
                ?: HistoryItemView(this@CalculatorActivity, palette, style, textSize, this@CalculatorActivity)
            v.bind(history[position], prefs.exactFirst)
            return v
        }
    }

    companion object {
        private const val STATE_INPUT = "input"
        private const val NOTE_UNSET = "unset"
        private val DIGITS = (0..9).map { it.toString() }.toSet()
        private val TRIG = setOf("sin", "asin", "sinh", "asinh", "cos", "acos", "cosh", "acosh", "tan", "atan", "tanh", "atanh")
        /** Keys whose operation needs something on their left. */
        private val LEFT_OPERAND_KEYS = setOf("div", "mul", "plus", "sq", "pow", "fact", "inv", "transpose", "mod")
    }
}
