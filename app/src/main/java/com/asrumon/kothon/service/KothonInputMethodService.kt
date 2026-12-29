package com.asrumon.kothon.service

import android.inputmethodservice.InputMethodService
import android.content.ClipboardManager
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.asrumon.kothon.R
import com.asrumon.kothon.data.datastore.SettingsRepository
import com.asrumon.kothon.data.model.AppTheme
import com.asrumon.kothon.engine.SpeechEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.json.JSONArray

/** Optional voice-first input method with the editing keys used most during dictation. */
class KothonInputMethodService : InputMethodService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val repeatHandler = Handler(Looper.getMainLooper())
    private lateinit var settings: SettingsRepository
    private lateinit var speechEngine: SpeechEngine
    private var languageCodes = listOf("bn", "en")
    private var activeLanguage = "bn"
    private var recording = false
    private var privateField = false

    private var micButton: ImageButton? = null
    private var enterButton: ImageButton? = null
    private var languageButton: TextView? = null
    private var statusText: TextView? = null
    private var clipboardPanel: LinearLayout? = null
    private var clipboardOpen = false
    private var themeMode = AppTheme.SYSTEM
    private var dynamicColors = true
    private var hasCreatedInputView = false
    private var micPressDown = false
    private var micHoldStarted = false
    private var micLongPressHandled = false
    private val micHoldRunnable = Runnable {
        if (micPressDown && !privateField && !recording) {
            micLongPressHandled = true
            startRecording()
            micHoldStarted = recording
        }
    }

    override fun onCreate() {
        super.onCreate()
        settings = SettingsRepository(applicationContext)
        speechEngine = SpeechEngine(applicationContext)
        serviceScope.launch {
            combine(settings.selectedLanguagesFlow, settings.activeLanguageFlow) { languages, active ->
                languages to active
            }.collect { (languages, savedActiveLanguage) ->
                languageCodes = settings.orderSelectedLanguages(languages)
                val nextActiveLanguage = savedActiveLanguage.takeIf { it in languageCodes }
                    ?: languageCodes.firstOrNull().orEmpty()
                activeLanguage = nextActiveLanguage
                if (nextActiveLanguage.isNotEmpty() && nextActiveLanguage != savedActiveLanguage) {
                    settings.setActiveLanguage(nextActiveLanguage)
                }
                updateLanguageButton()
            }
        }
        serviceScope.launch {
            combine(settings.themeModeFlow, settings.dynamicColorFlow) { mode, dynamic -> mode to dynamic }
                .collect { (mode, dynamic) ->
                    val changed = themeMode != mode || dynamicColors != dynamic
                    themeMode = mode
                    dynamicColors = dynamic
                    if (changed && hasCreatedInputView) {
                        setInputView(onCreateInputView())
                    }
                }
        }
    }

    override fun onCreateInputView(): View {
        hasCreatedInputView = true
        val horizontalPadding = if (isCompactWidth()) 8 else 12
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(horizontalPadding), dp(10), dp(horizontalPadding), dp(8))
            setBackgroundColor(color(R.color.keyboard_surface))
        }

        // IME windows can draw beneath Android's own keyboard-switch/collapse row.
        // Some IME windows report no navigation inset, so retain a fixed minimum
        // reserve for the system's keyboard-switch and collapse controls as well.
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bottomInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val systemControlsReserve = maxOf(bottomInset, dp(56))
            view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, dp(8) + systemControlsReserve)
            insets
        }

            root.addView(buildVoiceToolbar(), rowParams())
        clipboardPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = pill(color(R.color.keyboard_key_surface), dp(16))
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        root.addView(clipboardPanel, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(8)
        })
        root.addView(buildEditingRow(), rowParams(top = 8))
        root.addView(buildPunctuationRow(), rowParams(top = 8))
        ViewCompat.requestApplyInsets(root)
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        privateField = info?.inputType?.let(::isPasswordInput) == true
        micButton?.isEnabled = !privateField && languageCodes.isNotEmpty()
        updateEnterButton(info)
        statusText?.text = if (privateField) getString(R.string.voice_keyboard_private_field)
        else getString(R.string.voice_keyboard_hint)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        if (recording) {
            speechEngine.cancelRecording()
            recording = false
            updateRecordingUi()
        }
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        repeatHandler.removeCallbacksAndMessages(null)
        speechEngine.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun buildVoiceToolbar(): View {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }
        statusText = TextView(this).apply {
            text = getString(R.string.voice_keyboard_hint)
            textSize = 13f
            setTextColor(color(R.color.keyboard_on_surface_variant))
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 2
            setPadding(dp(4), 0, dp(8), 0)
        }
        row.addView(statusText, LinearLayout.LayoutParams(0, dp(52), 1f))

        languageButton = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 14f
            setTextColor(color(R.color.keyboard_primary))
            background = pill(color(R.color.keyboard_language_surface), dp(20))
            setPadding(dp(14), 0, dp(14), 0)
            setOnClickListener { cycleLanguage() }
            setOnLongClickListener {
                showLanguageMenu(this)
                true
            }
            contentDescription = getString(R.string.voice_keyboard_change_language)
        }
        row.addView(languageButton, LinearLayout.LayoutParams(dp(62), dp(46)))

        micButton = ImageButton(this).apply {
            contentDescription = getString(R.string.voice_keyboard_mic)
            setImageResource(R.drawable.ic_mic_24)
            setColorFilter(color(R.color.keyboard_on_primary))
            background = pill(color(R.color.keyboard_primary), dp(28))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setOnTouchListener { view, event -> handleMicTouch(view, event) }
        }
        row.addView(micButton, LinearLayout.LayoutParams(dp(54), dp(50)).apply {
            marginStart = dp(8)
        })
        updateLanguageButton()
        return row
    }

    private fun buildEditingRow(): View = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        orientation = LinearLayout.HORIZONTAL
        addView(repeatingIconKey(R.drawable.ic_arrow_left_24, R.string.voice_keyboard_cursor_left) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT)
        }, keyParams())
        addView(repeatingIconKey(R.drawable.ic_arrow_right_24, R.string.voice_keyboard_cursor_right) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT)
        }, keyParams())
        addView(iconKey(R.drawable.ic_cut_24, R.string.voice_keyboard_cut) {
            currentInputConnection?.performContextMenuAction(android.R.id.cut)
        }, keyParams())
        addView(iconKey(R.drawable.ic_copy_24, R.string.voice_keyboard_copy) {
            currentInputConnection?.performContextMenuAction(android.R.id.copy)
        }, keyParams())
        addView(iconKey(R.drawable.ic_paste_24, R.string.voice_keyboard_paste) {
            currentInputConnection?.performContextMenuAction(android.R.id.paste)
        }, keyParams())
        addView(iconKey(R.drawable.ic_clipboard_24, R.string.voice_keyboard_clipboard) {
            toggleClipboardPanel()
        }, keyParams())
    }

    private fun buildPunctuationRow(): View = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        orientation = LinearLayout.HORIZONTAL
        addView(punctuationKey(",", R.string.voice_keyboard_comma, listOf(";", ":", "'", "\""), ", "), keyParams())
        addView(punctuationKey(".", R.string.voice_keyboard_period, listOf("?", "!", ":", ";", "…"), ". "), keyParams())
        addView(spaceKey(), spaceKeyParams())
        addView(enterKey(), keyParams())
        addView(backspaceKey(), keyParams())
    }

    private fun enterKey(): View = iconKey(
        R.drawable.ic_enter_24,
        R.string.voice_keyboard_enter
    ) { pressEnter() }.also { enterButton = it as ImageButton }

    private fun pressEnter() {
        val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
            ?: EditorInfo.IME_ACTION_UNSPECIFIED
        if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            if (currentInputConnection?.performEditorAction(action) == true) return
        }
        sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    private fun updateEnterButton(info: EditorInfo?) {
        val action = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_UNSPECIFIED
        val label = info?.actionLabel?.toString()?.takeIf { it.isNotBlank() } ?: when (action) {
            EditorInfo.IME_ACTION_GO -> getString(R.string.voice_keyboard_go)
            EditorInfo.IME_ACTION_SEARCH -> getString(R.string.voice_keyboard_search)
            EditorInfo.IME_ACTION_SEND -> getString(R.string.voice_keyboard_send)
            EditorInfo.IME_ACTION_NEXT -> getString(R.string.voice_keyboard_next)
            EditorInfo.IME_ACTION_DONE -> getString(R.string.voice_keyboard_done)
            else -> getString(R.string.voice_keyboard_enter)
        }
        enterButton?.contentDescription = label
    }

    private fun backspaceKey(): View = iconKey(
        R.drawable.ic_backspace_24,
        R.string.voice_keyboard_backspace
    ) { deleteCharacter() }.apply {
        var startX = 0f
        var lastDeleteX = 0f
        var pressed = false
        var gestureMoved = false
        var didRepeat = false
        var repeatInterval = 100L
        var tracker: VelocityTracker? = null
        lateinit var repeatDelete: Runnable
        repeatDelete = object : Runnable {
            override fun run() {
                if (!pressed || gestureMoved) return
                didRepeat = true
                deleteCharacter()
                repeatInterval = (repeatInterval - 10L).coerceAtLeast(35L)
                repeatHandler.postDelayed(this, repeatInterval)
            }
        }

        setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    lastDeleteX = event.rawX
                    pressed = true
                    gestureMoved = false
                    didRepeat = false
                    repeatInterval = 100L
                    tracker?.recycle()
                    tracker = VelocityTracker.obtain().also { it.addMovement(event) }
                    view.parent?.requestDisallowInterceptTouchEvent(true)
                    repeatHandler.postDelayed(repeatDelete, 360L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    tracker?.addMovement(event)
                    tracker?.computeCurrentVelocity(1000)
                    val delta = event.rawX - lastDeleteX
                    val swipeDistance = kotlin.math.abs(event.rawX - startX)
                    if (swipeDistance >= dp(14)) {
                        gestureMoved = true
                        repeatHandler.removeCallbacks(repeatDelete)
                    }
                    if (delta < 0f) {
                        val speed = kotlin.math.abs(tracker?.xVelocity ?: 0f)
                        val deleteWord = speed >= dp(900).toFloat()
                        val step = dp(if (deleteWord) 42 else 18).toFloat()
                        val deletions = (kotlin.math.abs(delta) / step).toInt().coerceAtMost(12)
                        repeat(deletions) {
                            if (deleteWord) deletePreviousWord() else deleteCharacter()
                        }
                        if (deletions > 0) {
                            lastDeleteX -= step * deletions
                            gestureMoved = true
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    tracker?.addMovement(event)
                    tracker?.computeCurrentVelocity(1000)
                    pressed = false
                    repeatHandler.removeCallbacks(repeatDelete)
                    val delta = event.rawX - lastDeleteX
                    if (gestureMoved && delta < -dp(18)) {
                        val deleteWord = kotlin.math.abs(tracker?.xVelocity ?: 0f) >= dp(900).toFloat()
                        val step = dp(if (deleteWord) 42 else 18).toFloat()
                        val deletions = (kotlin.math.abs(delta) / step).toInt().coerceAtMost(12)
                        repeat(deletions) {
                            if (deleteWord) deletePreviousWord() else deleteCharacter()
                        }
                        if (deletions > 0) gestureMoved = true
                    }
                    if (!gestureMoved && !didRepeat) deleteCharacter()
                    tracker?.recycle()
                    tracker = null
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    pressed = false
                    repeatHandler.removeCallbacks(repeatDelete)
                    tracker?.recycle()
                    tracker = null
                    true
                }
                else -> true
            }
        }
    }

    private fun spaceKey(): View = textKey("Space ↔", R.string.voice_keyboard_space) {
        commitText(" ")
    }.apply {
        var lastCursorX = 0f
        var didSwipe = false
        fun moveCursorTo(rawX: Float) {
            val step = dp(18).toFloat()
            val distance = rawX - lastCursorX
            val moves = (kotlin.math.abs(distance) / step).toInt()
            if (moves > 0) {
                val processedMoves = moves.coerceAtMost(20)
                val direction = if (distance < 0f) -1f else 1f
                val keyCode = if (direction < 0f) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
                repeat(processedMoves) { sendDownUpKeyEvents(keyCode) }
                lastCursorX += direction * step * processedMoves
                didSwipe = true
            }
        }
        setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastCursorX = event.rawX
                    didSwipe = false
                    view.parent?.requestDisallowInterceptTouchEvent(true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    moveCursorTo(event.rawX)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    moveCursorTo(event.rawX)
                    if (!didSwipe) {
                        commitText(" ")
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }
    }

    private fun iconKey(icon: Int, description: Int, action: () -> Unit): View = ImageButton(this).apply {
        minimumWidth = 0
        minimumHeight = 0
        contentDescription = getString(description)
        setImageResource(icon)
        setColorFilter(color(R.color.keyboard_on_surface))
        background = pill(color(R.color.keyboard_key_surface), dp(14))
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        val iconPadding = if (isCompactWidth()) 4 else 8
        setPadding(dp(iconPadding), dp(iconPadding), dp(iconPadding), dp(iconPadding))
        setOnClickListener { action() }
    }

    private fun repeatingIconKey(icon: Int, description: Int, action: () -> Unit): View =
        iconKey(icon, description, action).apply {
            var pressed = false
            var repeated = false
            var interval = 105L
            lateinit var repeatAction: Runnable
            repeatAction = object : Runnable {
                override fun run() {
                    if (!pressed) return
                    repeated = true
                    action()
                    interval = (interval - 10L).coerceAtLeast(40L)
                    repeatHandler.postDelayed(this, interval)
                }
            }
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        pressed = true
                        repeated = false
                        interval = 105L
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                        repeatHandler.postDelayed(repeatAction, 360L)
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        pressed = false
                        repeatHandler.removeCallbacks(repeatAction)
                        if (!repeated) action()
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        pressed = false
                        repeatHandler.removeCallbacks(repeatAction)
                        true
                    }
                    else -> true
                }
            }
        }

    private fun punctuationKey(
        label: String,
        description: Int,
        alternatives: List<String>,
        tapText: String
    ): View = textKey(label, description) { commitText(tapText) }.apply {
        setOnLongClickListener { anchor ->
            val menu = PopupMenu(this@KothonInputMethodService, anchor)
            alternatives.forEachIndexed { index, symbol -> menu.menu.add(0, index, index, symbol) }
            menu.setOnMenuItemClickListener { item ->
                commitText("${alternatives[item.itemId]} ")
                true
            }
            menu.show()
            true
        }
    }

    private fun showLanguageMenu(anchor: View) {
        if (languageCodes.isEmpty()) return
        val menu = PopupMenu(this, anchor)
        languageCodes.forEachIndexed { index, code -> menu.menu.add(0, index, index, code.uppercase()) }
        menu.setOnMenuItemClickListener { item ->
            selectLanguage(languageCodes[item.itemId])
            true
        }
        menu.show()
    }

    private fun handleMicTouch(view: View, event: MotionEvent): Boolean {
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                micPressDown = true
                micHoldStarted = false
                micLongPressHandled = false
                repeatHandler.removeCallbacks(micHoldRunnable)
                repeatHandler.postDelayed(micHoldRunnable, 420L)
                view.parent?.requestDisallowInterceptTouchEvent(true)
                true
            }
            MotionEvent.ACTION_UP -> {
                micPressDown = false
                repeatHandler.removeCallbacks(micHoldRunnable)
                when {
                    micHoldStarted -> stopRecording()
                    !micLongPressHandled -> toggleRecording()
                }
                micHoldStarted = false
                true
            }
            MotionEvent.ACTION_CANCEL -> {
                micPressDown = false
                repeatHandler.removeCallbacks(micHoldRunnable)
                if (micHoldStarted) stopRecording()
                micHoldStarted = false
                true
            }
            else -> true
        }
    }

    private fun textKey(label: String, description: Int, action: () -> Unit): TextView = TextView(this).apply {
        minimumWidth = 0
        minimumHeight = 0
        text = label
        contentDescription = getString(description)
        gravity = Gravity.CENTER
        textSize = if (label.startsWith("Space")) 14f else 20f
        setTextColor(color(R.color.keyboard_on_surface))
        background = pill(color(R.color.keyboard_key_surface), dp(14))
        setOnClickListener { action() }
    }

    private fun toggleRecording() {
        if (privateField) return
        if (recording) stopRecording() else startRecording()
    }

    private fun startRecording() {
        if (privateField || recording) return
        recording = true
        updateRecordingUi()
        speechEngine.startRecording(
            language = activeLanguage,
            onRecordingStarted = {
                recording = true
                statusText?.text = getString(R.string.voice_keyboard_listening)
                updateRecordingUi()
            },
            onTextCommitted = { text ->
                val connection = currentInputConnection
                if (connection == null) {
                    statusText?.text = getString(R.string.voice_keyboard_no_editor)
                } else {
                    connection.commitText(text, 1)
                }
            },
            onError = { message ->
                recording = false
                updateRecordingUi()
                statusText?.text = message
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        )
    }

    private fun stopRecording() {
        if (!recording) return
        statusText?.text = getString(R.string.voice_keyboard_finishing)
        speechEngine.stopRecording {
            recording = false
            updateRecordingUi()
        }
    }

    private fun cycleLanguage() {
        if (languageCodes.isEmpty()) return
        val current = languageCodes.indexOf(activeLanguage)
        selectLanguage(languageCodes[(current + 1).mod(languageCodes.size)])
    }

    private fun selectLanguage(language: String) {
        activeLanguage = language
        serviceScope.launch { settings.setActiveLanguage(activeLanguage) }
        updateLanguageButton()
        if (recording) statusText?.text = getString(R.string.voice_keyboard_language_next, activeLanguage.uppercase())
    }

    private fun updateLanguageButton() {
        languageButton?.text = activeLanguage.uppercase().ifBlank { "--" }
        languageButton?.isEnabled = languageCodes.isNotEmpty()
        micButton?.isEnabled = !privateField && languageCodes.isNotEmpty()
        if (!recording && !privateField && languageCodes.isEmpty()) {
            statusText?.text = "Select a downloaded language in Kothon"
        }
    }

    private fun updateRecordingUi() {
        micButton?.setImageResource(if (recording) R.drawable.ic_stop_24 else R.drawable.ic_mic_24)
        micButton?.contentDescription = getString(
            if (recording) R.string.voice_keyboard_stop else R.string.voice_keyboard_mic
        )
        micButton?.isEnabled = !privateField && languageCodes.isNotEmpty()
        if (!recording && !privateField) statusText?.text = getString(R.string.voice_keyboard_hint)
    }

    private fun commitText(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun deleteCharacter() {
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    private fun deletePreviousWord() {
        val connection = currentInputConnection ?: return
        val before = connection.getTextBeforeCursor(256, 0)?.toString().orEmpty()
        if (before.isEmpty()) return
        var start = before.length
        while (start > 0) {
            val codePoint = before.codePointBefore(start)
            if (!Character.isWhitespace(codePoint)) break
            start -= Character.charCount(codePoint)
        }
        while (start > 0) {
            val codePoint = before.codePointBefore(start)
            if (Character.isWhitespace(codePoint)) break
            start -= Character.charCount(codePoint)
        }
        val codePoints = before.codePointCount(start, before.length)
        if (codePoints > 0) connection.deleteSurroundingTextInCodePoints(codePoints, 0)
    }

    private fun toggleClipboardPanel() {
        clipboardOpen = !clipboardOpen
        clipboardPanel?.visibility = if (clipboardOpen) View.VISIBLE else View.GONE
        if (clipboardOpen) renderClipboardPanel()
    }

    private fun renderClipboardPanel() {
        val panel = clipboardPanel ?: return
        panel.removeAllViews()
        val clipboardText = readClipboardText()
        val pinned = readPinnedClips()

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heading.addView(TextView(this).apply {
            text = getString(R.string.voice_keyboard_clipboard)
            textSize = 14f
            setTextColor(color(R.color.keyboard_on_surface))
        }, LinearLayout.LayoutParams(0, dp(36), 1f))
        heading.addView(textKey("Done", R.string.voice_keyboard_close_clipboard) {
            clipboardOpen = false
            panel.visibility = View.GONE
        }.apply {
            textSize = 12f
            setTextColor(color(R.color.keyboard_primary))
            background = null
        }, LinearLayout.LayoutParams(dp(54), dp(36)))
        panel.addView(heading)

        val latest = clipboardText?.takeIf { it.isNotBlank() }
        if (latest != null) {
            val currentRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val preview = TextView(this).apply {
                text = latest
                textSize = 13f
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(color(R.color.keyboard_on_surface_variant))
                setOnClickListener { commitText(latest) }
            }
            currentRow.addView(preview, LinearLayout.LayoutParams(0, dp(44), 1f))
            currentRow.addView(textKey(
                if (latest in pinned) "★" else "☆",
                R.string.voice_keyboard_pin_clipboard
            ) {
                togglePinnedClip(latest)
                renderClipboardPanel()
            }.apply {
                textSize = 22f
                setTextColor(color(R.color.keyboard_primary))
                background = null
            }, LinearLayout.LayoutParams(dp(48), dp(44)))
            panel.addView(currentRow)
        } else {
            panel.addView(TextView(this).apply {
                text = getString(R.string.voice_keyboard_clipboard_empty)
                textSize = 13f
                setTextColor(color(R.color.keyboard_on_surface_variant))
                gravity = Gravity.CENTER_VERTICAL
            }, LinearLayout.LayoutParams(-1, dp(40)))
        }

        if (pinned.isNotEmpty()) {
            panel.addView(TextView(this).apply {
                text = getString(R.string.voice_keyboard_pinned)
                textSize = 12f
                setTextColor(color(R.color.keyboard_on_surface_variant))
                setPadding(0, dp(4), 0, dp(4))
            })
            val pinnedList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            pinned.forEach { clip ->
                pinnedList.addView(TextView(this).apply {
                    text = clip
                    textSize = 13f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(color(R.color.keyboard_on_surface))
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), 0, dp(8), 0)
                    background = pill(color(R.color.keyboard_surface), dp(10))
                    setOnClickListener { commitText(clip) }
                    setOnLongClickListener {
                        togglePinnedClip(clip)
                        renderClipboardPanel()
                        true
                    }
                }, LinearLayout.LayoutParams(-1, dp(36)).apply { topMargin = dp(3) })
            }
            panel.addView(ScrollView(this).apply { addView(pinnedList) },
                LinearLayout.LayoutParams(-1, dp(minOf(pinned.size * 39, 117))))
        }
    }

    private fun readClipboardText(): String? {
        return try {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            val clip = clipboard.primaryClip
            if (clip == null || clip.itemCount == 0) null
            else clip.getItemAt(0).coerceToText(this)?.toString()
        } catch (_: SecurityException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun readPinnedClips(): List<String> {
        val json = getSharedPreferences("voice_keyboard", MODE_PRIVATE).getString("pinned_clips", "[]")
            ?: "[]"
        return try {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun togglePinnedClip(clip: String) {
        val pinned = readPinnedClips().toMutableList()
        if (clip in pinned) pinned.remove(clip) else pinned.add(0, clip.take(2000))
        val array = JSONArray()
        pinned.take(20).forEach(array::put)
        getSharedPreferences("voice_keyboard", MODE_PRIVATE).edit()
            .putString("pinned_clips", array.toString())
            .apply()
    }

    private fun isPasswordInput(inputType: Int): Boolean {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    private fun rowParams(top: Int = 0) = LinearLayout.LayoutParams(
        -1,
        dp(if (resources.configuration.screenHeightDp < 700) 48 else 52)
    ).apply {
        topMargin = dp(top)
    }

    private fun keyParams() = LinearLayout.LayoutParams(
        0,
        dp(if (isCompactWidth()) 44 else 48),
        1f
    ).apply {
        marginStart = dp(if (isCompactWidth()) 1 else 2)
        marginEnd = dp(if (isCompactWidth()) 1 else 2)
    }

    private fun spaceKeyParams() = LinearLayout.LayoutParams(
        0,
        dp(if (isCompactWidth()) 44 else 48),
        2.2f
    ).apply {
        marginStart = dp(if (isCompactWidth()) 1 else 2)
        marginEnd = dp(if (isCompactWidth()) 1 else 2)
    }

    private fun pill(backgroundColor: Int, radius: Int) = android.graphics.drawable.GradientDrawable().apply {
        setColor(backgroundColor)
        cornerRadius = radius.toFloat()
    }

    private fun color(resource: Int): Int {
        val dark = when (themeMode) {
            AppTheme.SYSTEM -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            AppTheme.LIGHT -> false
            AppTheme.DARK -> true
        }

        val fallback = when (resource) {
            R.color.keyboard_surface -> if (dark) 0xFF101412.toInt() else 0xFFF6FAF7.toInt()
            R.color.keyboard_on_surface -> if (dark) 0xFFE1E3DF.toInt() else 0xFF191C1A.toInt()
            R.color.keyboard_on_surface_variant -> if (dark) 0xFFBDC9C1.toInt() else 0xFF4C5B52.toInt()
            R.color.keyboard_primary -> if (dark) 0xFF6EDB9D.toInt() else 0xFF048852.toInt()
            R.color.keyboard_on_primary -> if (dark) 0xFF00381F.toInt() else 0xFFFFFFFF.toInt()
            R.color.keyboard_key_surface -> if (dark) 0xFF1B211E.toInt() else 0xFFFFFFFF.toInt()
            R.color.keyboard_language_surface -> if (dark) 0xFF005230.toInt() else 0xFFD1E8DD.toInt()
            else -> ContextCompat.getColor(this, resource)
        }
        if (!dynamicColors || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return fallback

        val paletteName = when (resource) {
            R.color.keyboard_surface -> if (dark) "system_neutral1_900" else "system_neutral1_10"
            R.color.keyboard_on_surface -> if (dark) "system_neutral1_100" else "system_neutral1_900"
            R.color.keyboard_on_surface_variant -> if (dark) "system_neutral2_200" else "system_neutral2_700"
            R.color.keyboard_primary -> if (dark) "system_accent1_200" else "system_accent1_600"
            R.color.keyboard_on_primary -> if (dark) "system_accent1_900" else "system_accent1_0"
            R.color.keyboard_key_surface -> if (dark) "system_neutral1_800" else "system_neutral1_0"
            R.color.keyboard_language_surface -> if (dark) "system_accent1_800" else "system_accent1_100"
            else -> return fallback
        }
        val colorId = resources.getIdentifier(paletteName, "color", "android")
        return if (colorId == 0) fallback else runCatching { getColor(colorId) }.getOrDefault(fallback)
    }

    private fun isCompactWidth(): Boolean = resources.configuration.screenWidthDp < 360

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
