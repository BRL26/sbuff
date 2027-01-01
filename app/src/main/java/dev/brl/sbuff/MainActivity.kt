package dev.brl.sbuff

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {
    private val cBg = Color.parseColor("#0B0F14")
    private val cSurface = Color.parseColor("#121922")
    private val cSurfaceInput = Color.parseColor("#0A0F15")
    private val cAccent = Color.parseColor("#3DDC97")
    private val cMuted = Color.parseColor("#8B98A5")
    private val cHint = Color.parseColor("#5C6B7A")
    private val cStroke = Color.parseColor("#1F2A36")
    private val cLogText = Color.parseColor("#C9D6E2")
    private val cAmber = Color.parseColor("#FFC857")
    private val cGreenBg = Color.parseColor("#123325")
    private val cGreenStroke = Color.parseColor("#1F6B4A")
    private val cAmberBg = Color.parseColor("#2A2110")
    private val cAmberStroke = Color.parseColor("#6B5320")

    private lateinit var serverSwitch: Switch
    private lateinit var statusPill: TextView
    private lateinit var serverDetail: TextView
    private lateinit var signInBtn: Button
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var input: EditText
    private lateinit var agentsInput: EditText
    private lateinit var appendFeedback: TextView

    private var updatingUi = false
    private var lastLogKey = ""
    private var lastStatus: ServerCore.Status? = null
    private var lastSignedIn = false
    private var helpText = ""

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 250)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = cBg
        window.navigationBarColor = cBg
        helpText = Env.helpText(this)
        setContentView(buildRoot())
        if (ServerCore.snapshot().second.isEmpty()) {
            ServerCore.log("sbuff terminal ready. Type help to list the commands.")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        handler.post(ticker)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        super.onDestroy()
    }

    // ---------------------------------------------------------------- UI

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun rounded(fill: Int, radiusDp: Int, stroke: Int? = null, strokeDp: Int = 1): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.setColor(fill)
        d.cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) d.setStroke(dp(strokeDp), stroke)
        return d
    }

    private fun label(text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun card(topMarginDp: Int = 14): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(cSurface, 18, cStroke)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(topMarginDp) }
    }

    private fun buildRoot(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cBg)
            setPadding(dp(16), dp(16), dp(16), dp(12))
            fitsSystemWindows = true
        }

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(label("sbuff", 26f, Color.parseColor("#E6EDF3"), bold = true))
        titles.addView(label("Freebuff host on this phone", 12f, cMuted))
        statusPill = TextView(this).apply {
            text = "OFF"
            textSize = 11f
            setTextColor(cMuted)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.1f
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = rounded(cSurface, 20, cStroke)
        }
        header.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(statusPill)
        root.addView(header)

        // Server card
        val serverCard = card()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(label("Server", 16f, Color.parseColor("#E6EDF3"), bold = true))
        serverDetail = label("Off. Freebuff Desktop is not running.", 12f, cMuted)
        labels.addView(serverDetail)
        serverSwitch = Switch(this).apply {
            buttonTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(cAccent, Color.parseColor("#9AA7B4"))
            )
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(cGreenStroke, Color.parseColor("#26313D"))
            )
            scaleX = 1.12f
            scaleY = 1.12f
            setPadding(0, 0, 0, 0)
            setOnCheckedChangeListener { _, checked ->
                if (updatingUi) return@setOnCheckedChangeListener
                if (checked) startServer() else stopServer()
            }
        }
        row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(serverSwitch)
        serverCard.addView(row)
        signInBtn = Button(this).apply {
            text = "Open sign-in page"
            isAllCaps = false
            textSize = 12f
            setTextColor(cAccent)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(Color.parseColor("#15231C"), 12, cGreenStroke)
            stateListAnimator = null
            minWidth = 0
            minHeight = 0
            setPadding(dp(14), dp(9), dp(14), dp(9))
            visibility = View.GONE
            setOnClickListener {
                if (!ServerCore.openSignIn()) {
                    ServerCore.log("sbuff: no sign-in link yet. Wait for Freebuff Desktop to start, then try again.")
                }
            }
        }
        serverCard.addView(
            signInBtn,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        )
        root.addView(serverCard)

        // Terminal card
        val termCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cSurface, 18, cStroke)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { topMargin = dp(14) }
        }
        val termHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        termHead.addView(
            label("Terminal", 14f, Color.parseColor("#E6EDF3"), bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        termHead.addView(label("help · linux · android", 11f, cHint))
        termCard.addView(termHead)

        logScroll = ScrollView(this).apply {
            isFillViewport = true
            background = rounded(cSurfaceInput, 12)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { topMargin = dp(10) }
        }
        logView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextColor(cLogText)
            setTextIsSelectable(true)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setLineSpacing(0f, 1.15f)
            text = "sbuff terminal ready. Type help to list the commands."
        }
        logScroll.addView(logView)
        termCard.addView(logScroll)

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        input = EditText(this).apply {
            hint = "linux whoami"
            setHintTextColor(cHint)
            setTextColor(Color.parseColor("#E6EDF3"))
            textSize = 13f
            typeface = Typeface.MONOSPACE
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEND
            setSingleLine(true)
            background = rounded(cSurfaceInput, 12, cStroke)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    submitInput()
                    true
                } else {
                    false
                }
            }
        }
        inputRow.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val runBtn = Button(this).apply {
            text = "Run"
            isAllCaps = false
            textSize = 13f
            setTextColor(Color.parseColor("#062418"))
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(cAccent, 12)
            stateListAnimator = null
            minWidth = 0
            minHeight = 0
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setOnClickListener { submitInput() }
        }
        inputRow.addView(
            runBtn,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(8) }
        )
        termCard.addView(
            inputRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        )
        root.addView(termCard)

        // AGENTS.md card
        val agentsCard = card()
        agentsCard.addView(label("AGENTS.md", 14f, Color.parseColor("#E6EDF3"), bold = true))
        agentsCard.addView(label("Notes you add here go to the end of AGENTS.md. Freebuff reads it.", 11.5f, cMuted))
        agentsInput = EditText(this).apply {
            hint = "Example: Use pnpm. Run tests with npm test."
            setHintTextColor(cHint)
            setTextColor(Color.parseColor("#E6EDF3"))
            textSize = 13f
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            gravity = Gravity.TOP or Gravity.START
            minLines = 2
            maxLines = 4
            background = rounded(cSurfaceInput, 12, cStroke)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        agentsCard.addView(
            agentsInput,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        )
        val appendRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        appendFeedback = label("", 11f, cAccent)
        appendRow.addView(
            appendFeedback,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val appendBtn = Button(this).apply {
            text = "Append to AGENTS.md"
            isAllCaps = false
            textSize = 12f
            setTextColor(cAccent)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(Color.parseColor("#15231C"), 12, cGreenStroke)
            stateListAnimator = null
            minWidth = 0
            minHeight = 0
            setPadding(dp(14), dp(9), dp(14), dp(9))
            setOnClickListener { appendAgents() }
        }
        appendRow.addView(
            appendBtn,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(10) }
        )
        agentsCard.addView(
            appendRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        )
        root.addView(agentsCard)

        return root
    }

    // ---------------------------------------------------------------- state

    private fun refresh() {
        val snap = ServerCore.snapshot()
        val status = snap.first
        val signedIn = ServerCore.signedIn
        if (status != lastStatus || signedIn != lastSignedIn) {
            lastStatus = status
            lastSignedIn = signedIn
            updatingUi = true
            serverSwitch.isChecked = status != ServerCore.Status.OFF
            updatingUi = false
            when (status) {
                ServerCore.Status.OFF -> {
                    statusPill.text = "OFF"
                    statusPill.setTextColor(cMuted)
                    statusPill.background = rounded(cSurface, 20, cStroke)
                    serverDetail.text = "Off. Freebuff Desktop is not running."
                }
                ServerCore.Status.STARTING -> {
                    statusPill.text = "STARTING"
                    statusPill.setTextColor(cAmber)
                    statusPill.background = rounded(cAmberBg, 20, cAmberStroke)
                    serverDetail.text = if (ServerCore.signedIn) {
                        "Starting Freebuff Desktop..."
                    } else {
                        "Starting. First run installs Freebuff Desktop (about 1 GB)..."
                    }
                }
                ServerCore.Status.ON -> {
                    statusPill.text = "ON"
                    statusPill.setTextColor(cAccent)
                    statusPill.background = rounded(cGreenBg, 20, cGreenStroke)
                    serverDetail.text = if (signedIn) {
                        "On. Freebuff Desktop is signed in and running on this phone."
                    } else {
                        "On. Waiting for sign-in in the browser."
                    }
                }
                ServerCore.Status.STOPPING -> {
                    statusPill.text = "STOPPING"
                    statusPill.setTextColor(cAmber)
                    statusPill.background = rounded(cAmberBg, 20, cAmberStroke)
                    serverDetail.text = "Stopping..."
                }
            }
        }
        val showSignIn = status == ServerCore.Status.ON && !signedIn && !ServerCore.signInUrl.isNullOrEmpty()
        val signInVis = if (showSignIn) View.VISIBLE else View.GONE
        if (signInBtn.visibility != signInVis) signInBtn.visibility = signInVis
        val lines = snap.second
        val key = lines.size.toString() + ":" + lines.hashCode()
        if (key != lastLogKey) {
            lastLogKey = key
            logView.text = lines.joinToString("\n")
            logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun startServer() {
        startForegroundService(Intent(this, SbuffService::class.java).setAction(SbuffService.ACTION_START))
    }

    private fun stopServer() {
        startService(Intent(this, SbuffService::class.java).setAction(SbuffService.ACTION_STOP))
    }

    // ---------------------------------------------------------------- actions

    private fun submitInput() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        input.setText("")
        runCommand(text)
    }

    private fun runCommand(text: String) {
        val parts = ShellWords.split(text)
        if (parts.isEmpty()) return
        ServerCore.log("\$ " + text)
        when (parts[0]) {
            "help" -> ServerCore.log(helpText)
            "linux", "alpine" -> Thread({
                ServerCore.runLinuxFromApp(applicationContext, parts.drop(1))
            }, "sbuff-linux").start()
            "android" -> Thread({
                ServerCore.runAndroidFromApp(applicationContext, parts.drop(1))
            }, "sbuff-android").start()
            else -> {
                ServerCore.log("sbuff: unknown command. Type help. Use linux <command> for Ubuntu.")
            }
        }
    }

    private fun appendAgents() {
        val text = agentsInput.text.toString().trim()
        if (text.isEmpty()) {
            appendFeedback.text = "Type a note first."
            appendFeedback.setTextColor(Color.parseColor("#FF6B6B"))
            return
        }
        try {
            Env.appendAgents(this, text)
            agentsInput.setText("")
            appendFeedback.text = "Added to AGENTS.md"
            appendFeedback.setTextColor(cAccent)
            ServerCore.log("AGENTS.md: appended ${text.length} characters")
            hideKeyboard(agentsInput)
        } catch (e: Exception) {
            appendFeedback.text = "Could not write AGENTS.md: ${e.message}"
            appendFeedback.setTextColor(Color.parseColor("#FF6B6B"))
        }
    }

    private fun hideKeyboard(view: View) {
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(view.windowToken, 0)
        } catch (_: Exception) {
        }
    }
}
