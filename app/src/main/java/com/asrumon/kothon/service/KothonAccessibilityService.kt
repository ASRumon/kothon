package com.asrumon.kothon.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.asrumon.kothon.MainActivity
import com.asrumon.kothon.data.database.KothonDatabase
import com.asrumon.kothon.data.database.TranscriptionHistory
import com.asrumon.kothon.data.datastore.SettingsRepository
import com.asrumon.kothon.data.model.AppTheme
import com.asrumon.kothon.data.model.RecordingState
import com.asrumon.kothon.data.model.TypingMode
import com.asrumon.kothon.engine.SpeechEngine
import com.asrumon.kothon.ui.theme.KothonTheme
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first

class KothonAccessibilityService : AccessibilityService(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    companion object {
        private const val TAG = "KothonAccessibility"
        var instance: KothonAccessibilityService? = null
            private set
    }

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var savedBarXdp = 0
    private var savedBarYdp = 250
    private var barPositionLoaded = false
    private var serviceConnected = false
    @Volatile private var previewRequested = false

    private lateinit var settingsRepository: SettingsRepository
    private lateinit var textInserter: TextInserter
    private lateinit var speechEngine: SpeechEngine
    private lateinit var database: KothonDatabase

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val recordingState = MutableStateFlow<RecordingState>(RecordingState.IDLE)
    private val activeLanguage = MutableStateFlow<String>("bn")
    private val typingMode = MutableStateFlow<TypingMode>(TypingMode.DIRECT_INSERT)
    private val selectedLanguages = MutableStateFlow<List<String>>(listOf("bn", "en"))

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val lifecycleController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = lifecycleController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        instance = this
        lifecycleController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)

        settingsRepository = SettingsRepository(applicationContext)
        textInserter = TextInserter(applicationContext)
        speechEngine = SpeechEngine(applicationContext)
        database = KothonDatabase.getDatabase(applicationContext)

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        serviceScope.launch {
            combine(settingsRepository.selectedLanguagesFlow, settingsRepository.activeLanguageFlow) { languages, active ->
                languages to active
            }.collect { (languages, savedActiveLanguage) ->
                val orderedLanguages = settingsRepository.orderSelectedLanguages(languages)
                selectedLanguages.value = orderedLanguages
                val nextActiveLanguage = savedActiveLanguage.takeIf { it in orderedLanguages }
                    ?: orderedLanguages.firstOrNull().orEmpty()
                activeLanguage.value = nextActiveLanguage
                if (nextActiveLanguage.isNotEmpty() && nextActiveLanguage != savedActiveLanguage) {
                    settingsRepository.setActiveLanguage(nextActiveLanguage)
                }
            }
        }
        serviceScope.launch {
            settingsRepository.typingModeFlow.collect { typingMode.value = it }
        }
        serviceScope.launch {
            val (xDp, yDp) = settingsRepository.floatingBarPositionFlow.first()
            savedBarXdp = xDp
            savedBarYdp = yDp
            barPositionLoaded = true
            if (serviceConnected) showOverlayWindow()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceConnected = true
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        showOverlayWindow()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || previewRequested) return

        // The dedicated IME owns the keyboard area while selected; avoid drawing
        // the legacy floating bar on top of the voice keyboard.
        if (Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.contains("KothonInputMethodService") == true
        ) {
            hideOverlay()
            return
        }

        val sourceNode = event.source
        val rootNode = rootInActiveWindow
        val focusedNode = rootNode?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)

        val targetNode = focusedNode ?: sourceNode

        if (targetNode != null && isEditable(targetNode)) {
            if (checkIsPassword(targetNode)) {
                hideOverlay()
            } else {
                showOverlay()
            }
        } else if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {

            val currentInput = rootNode?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (currentInput == null || !isEditable(currentInput) || checkIsPassword(currentInput)) {
                hideOverlay()
            }
        }
    }

    private fun isEditable(node: AccessibilityNodeInfo): Boolean {
        if (node.isEditable) return true
        val className = node.className?.toString() ?: ""
        return className.contains("EditText", ignoreCase = true) ||
               className.contains("TextField", ignoreCase = true) ||
               className.contains("Input", ignoreCase = true)
    }

    private fun checkIsPassword(node: AccessibilityNodeInfo): Boolean {
        if (node.isPassword) return true
        val inputType = node.inputType
        val isPass = (inputType and InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0 ||
                     (inputType and InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) != 0 ||
                     (inputType and InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) != 0 ||
                     (inputType and InputType.TYPE_NUMBER_VARIATION_PASSWORD) != 0
        return isPass
    }

    fun showOverlay() {
        if (overlayView == null) {
            showOverlayWindow()
        }
        overlayView?.visibility = View.VISIBLE
    }

    fun showOverlayPreview() {
        previewRequested = true
        showOverlay()
    }

    fun hideOverlayPreview() {
        previewRequested = false
        hideOverlay()
    }

    fun hideOverlay() {
        if (recordingState.value == RecordingState.RECORDING) {
            recordingState.value = RecordingState.IDLE
            speechEngine.cancelRecording()
        }
        overlayView?.visibility = View.GONE
    }

    override fun onInterrupt() {}

    private fun showOverlayWindow() {
        if (overlayView != null || !barPositionLoaded) return

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            x = dpToPx(savedBarXdp)
            y = dpToPx(savedBarYdp)
        }

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@KothonAccessibilityService)
            setViewTreeViewModelStoreOwner(this@KothonAccessibilityService)
            setViewTreeSavedStateRegistryOwner(this@KothonAccessibilityService)

            setContent {
                FloatingBarContent()
            }
        }

        overlayView = composeView
        try {
            windowManager?.addView(overlayView, layoutParams)
        } catch (e: Exception) {
            Log.e(TAG, "Error adding overlay view", e)
        }
    }

    @Composable
    private fun FloatingBarContent() {
        val currentState by recordingState.collectAsState()
        val currentLang by activeLanguage.collectAsState()
        val currentMode by typingMode.collectAsState()
        val langList by selectedLanguages.collectAsState()

        val themeMode by settingsRepository.themeModeFlow.collectAsState(initial = AppTheme.SYSTEM)
        val dynamicColor by settingsRepository.dynamicColorFlow.collectAsState(initial = true)
        val isMinified by settingsRepository.minifiedModeFlow.collectAsState(initial = false)
        val opacity by settingsRepository.barOpacityFlow.collectAsState(initial = 0.95f)

        fun cycleLanguage() {
            if (langList.isNotEmpty()) {
                val currentIdx = langList.indexOf(currentLang)
                val nextIdx = if (currentIdx >= 0) (currentIdx + 1) % langList.size else 0
                val nextLang = langList[nextIdx]
                activeLanguage.value = nextLang
                serviceScope.launch {
                    settingsRepository.setActiveLanguage(nextLang)
                }
            }
        }

        KothonTheme(themeMode = themeMode, dynamicColor = dynamicColor) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = opacity),
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .padding(8.dp)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = {
                                layoutParams?.let { params ->
                                    val density = resources.displayMetrics.density
                                    savedBarXdp = (params.x / density).toInt()
                                    savedBarYdp = (params.y / density).toInt()
                                    serviceScope.launch {
                                        settingsRepository.setFloatingBarPosition(savedBarXdp, savedBarYdp)
                                    }
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                layoutParams?.let { params ->
                                    params.x += dragAmount.x.toInt()
                                    params.y -= dragAmount.y.toInt()
                                    windowManager?.updateViewLayout(overlayView, params)
                                }
                            }
                        )
                    }
            ) {
                if (isMinified) {
                    // Minified Mode Popup (Only microphone icon and language switcher + drag handle & expand toggle)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .height(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DragHandle,
                            contentDescription = "Drag",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )

                        IconButton(
                            onClick = { toggleRecording() },
                            enabled = langList.isNotEmpty(),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (currentState == RecordingState.RECORDING)
                                    MaterialTheme.colorScheme.error
                                else
                                    MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (currentState == RecordingState.RECORDING)
                                    Icons.Default.Stop
                                else
                                    Icons.Default.Mic,
                                contentDescription = "Microphone",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        FilterChip(
                            selected = true,
                            onClick = { cycleLanguage() },
                            label = { Text(currentLang.uppercase().ifBlank { "--" }, style = MaterialTheme.typography.labelSmall) }
                        )

                        IconButton(
                            onClick = {
                                serviceScope.launch { settingsRepository.setMinifiedMode(false) }
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInFull,
                                contentDescription = "Expand Floating Bar",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                } else {
                    // Full Mode Floating Bar
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DragHandle,
                            contentDescription = "Drag",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )

                        IconButton(
                            onClick = { toggleRecording() },
                            enabled = langList.isNotEmpty(),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (currentState == RecordingState.RECORDING)
                                    MaterialTheme.colorScheme.error
                                else
                                    MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(
                                imageVector = if (currentState == RecordingState.RECORDING)
                                    Icons.Default.Stop
                                else
                                    Icons.Default.Mic,
                                contentDescription = "Microphone",
                                tint = Color.White
                            )
                        }

                        when (currentState) {
                            RecordingState.RECORDING -> Text(
                                text = "Listening...",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                            RecordingState.LOADING -> Text(
                                text = "Loading TinyASR...",
                                style = MaterialTheme.typography.labelMedium
                            )
                            else -> {
                            FilterChip(
                                selected = true,
                                onClick = { cycleLanguage() },
                                label = { Text(currentLang.uppercase()) }
                            )
                            }
                        }

                        IconButton(
                            onClick = {
                                val newMode = if (currentMode == TypingMode.DIRECT_INSERT)
                                    TypingMode.CLIPBOARD
                                else
                                    TypingMode.DIRECT_INSERT

                                typingMode.value = newMode
                                serviceScope.launch {
                                    settingsRepository.setTypingMode(newMode)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (currentMode == TypingMode.DIRECT_INSERT)
                                    Icons.Default.Keyboard
                                else
                                    Icons.Default.ContentCopy,
                                contentDescription = "Mode",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        IconButton(
                            onClick = {
                                serviceScope.launch { settingsRepository.setMinifiedMode(true) }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloseFullscreen,
                                contentDescription = "Minify Floating Bar",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        IconButton(
                            onClick = {
                                val intent = Intent(this@KothonAccessibilityService, MainActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                }
                                startActivity(intent)
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Open Settings",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }

    private fun dpToPx(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toggleRecording() {
        when (recordingState.value) {
            RecordingState.RECORDING -> {
                recordingState.value = RecordingState.FINISHING
                speechEngine.stopRecording { finalText ->
                    recordingState.value = RecordingState.IDLE
                    if (finalText.isNotBlank()) {
                        serviceScope.launch(Dispatchers.IO) {
                            database.historyDao().insert(
                                TranscriptionHistory(
                                    text = finalText,
                                    languageCode = activeLanguage.value
                                )
                            )
                        }
                    }
                }
            }
            RecordingState.LOADING -> {
                speechEngine.cancelRecording()
                recordingState.value = RecordingState.IDLE
            }
            RecordingState.FINISHING -> Unit
            else -> {
                recordingState.value = RecordingState.LOADING
                speechEngine.startRecording(
                    language = activeLanguage.value,
                    onRecordingStarted = { recordingState.value = RecordingState.RECORDING },
                    onTextCommitted = { textChunk ->
                        if (textChunk.isNotBlank()) {
                            textInserter.insertText(this, textChunk, typingMode.value == TypingMode.DIRECT_INSERT)
                        }
                    },
                    onError = { message ->
                        recordingState.value = RecordingState.ERROR
                        Log.e(TAG, message)
                        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        speechEngine.release()
        overlayView?.let {
            try { windowManager?.removeView(it) } catch (e: Exception) {}
        }
        instance = null
    }
}
