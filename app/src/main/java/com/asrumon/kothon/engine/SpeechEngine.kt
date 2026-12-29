package com.asrumon.kothon.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** On-device streaming recognition backed by TinyASR. */
class SpeechEngine(private val context: Context) {

    companion object {
        private const val TAG = "SpeechEngine"
        private const val SAMPLE_RATE = 16_000
        private const val AUDIO_CHUNK_SAMPLES = 512
    }

    private val native = TinyAsrNative()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _partialResult = MutableStateFlow("")
    val partialResult: StateFlow<String> = _partialResult
    private val _committedResult = MutableStateFlow("")
    val committedResult: StateFlow<String> = _committedResult
    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording

    private var modelHandle = 0L
    private var loadedModelPath: String? = null
    private var recordingJob: Job? = null
    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var sessionId = 0
    @Volatile private var stopRequested = false
    private var activeLanguageCode = "bn"
    private var onTextChunkCommitted: ((String) -> Unit)? = null

    fun startRecording(
        language: String,
        onRecordingStarted: () -> Unit,
        onTextCommitted: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        cancelRecording()
        val activeSession = sessionId
        stopRequested = false
        _isRecording.value = true
        _partialResult.value = ""
        _committedResult.value = ""
        activeLanguageCode = language.lowercase()
        onTextChunkCommitted = onTextCommitted

        recordingJob = scope.launch {
            var nativeSession = 0L
            var sessionRecorder: AudioRecord? = null
            try {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    throw IllegalStateException("Microphone permission is required")
                }

                val modelName = findInstalledModel(language)
                    ?: throw IllegalStateException("Download the $language recognition model from Languages before dictating")
                val modelFile = File(File(context.filesDir, "models"), modelName)
                if (!modelFile.isFile || modelFile.length() == 0L) {
                    throw IllegalStateException("Download the $language recognition model from Languages before dictating")
                }

                if (activeSession != sessionId || stopRequested) return@launch

                val modelPath = modelFile.absolutePath + ":" + modelFile.lastModified()
                if (loadedModelPath != modelPath || modelHandle == 0L) {
                    val asrBytes = GZIPInputStream(modelFile.inputStream().buffered()).use { it.readBytes() }
                    // AAPT strips the .gz suffix and stores this asset decompressed in the APK.
                    val vadBytes = context.assets.open("silero_vad.onnx").use { it.readBytes() }
                    if (modelHandle != 0L) native.nativeFreeModel(modelHandle)
                    modelHandle = 0L
                    modelHandle = native.nativeLoad(asrBytes, vadBytes, Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
                    loadedModelPath = modelPath
                }
                nativeSession = native.nativeStartSession(modelHandle, language)
                if (nativeSession == 0L) throw IllegalStateException("TinyASR could not start the selected language model")

                val minBufferSize = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBufferSize <= 0) throw IllegalStateException("This device cannot record 16 kHz audio")
                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBufferSize, AUDIO_CHUNK_SAMPLES * 2 * 4)
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    recorder.release()
                    throw IllegalStateException("Could not open the microphone")
                }

                sessionRecorder = recorder
                audioRecord = recorder
                recorder.startRecording()
                withContext(Dispatchers.Main.immediate) {
                    if (activeSession == sessionId && !stopRequested) onRecordingStarted()
                }

                val shortBuffer = ShortArray(AUDIO_CHUNK_SAMPLES)
                val floatBuffer = FloatArray(AUDIO_CHUNK_SAMPLES)
                while (activeSession == sessionId && !stopRequested) {
                    val count = recorder.read(shortBuffer, 0, shortBuffer.size)
                    if (count < 0) {
                        if (stopRequested) break
                        throw IllegalStateException("Microphone read failed ($count)")
                    }
                    if (count == 0) continue
                    for (i in 0 until count) floatBuffer[i] = shortBuffer[i] / 32768.0f
                    val samples = if (count == floatBuffer.size) floatBuffer else floatBuffer.copyOf(count)
                    publishEvents(native.nativePush(nativeSession, samples))
                }

                publishEvents(native.nativeFinish(nativeSession))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "TinyASR recording failed", error)
                withContext(Dispatchers.Main.immediate) {
                    if (activeSession == sessionId) {
                        _isRecording.value = false
                        onError(error.message ?: "TinyASR could not start")
                    }
                }
            } finally {
                if (nativeSession != 0L) native.nativeFreeSession(nativeSession)
                sessionRecorder?.let { recorder ->
                    try { if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop() } catch (_: Exception) {}
                    recorder.release()
                    if (audioRecord === recorder) audioRecord = null
                }
                if (activeSession == sessionId && stopRequested) {
                    val finalText = _committedResult.value.trim()
                    withContext(Dispatchers.Main.immediate) {
                        _isRecording.value = false
                        stopCallback?.invoke(finalText)
                        stopCallback = null
                    }
                }
            }
        }
    }

    private fun findInstalledModel(language: String): String? {
        val requestedCode = language.lowercase()
        val catalog = context.assets.open("catalog.json").bufferedReader().use { org.json.JSONArray(it.readText()) }
        val modelsDir = File(context.filesDir, "models")
        for (index in 0 until catalog.length()) {
            val pack = catalog.getJSONObject(index)
            val languages = pack.getJSONArray("languages")
            val supportsLanguage = (0 until languages.length()).any { languageIndex ->
                languages.getJSONArray(languageIndex).getString(0).equals(requestedCode, ignoreCase = true)
            }
            val fileName = pack.getString("fileName")
            if (supportsLanguage && File(modelsDir, fileName).let { it.isFile && it.length() > 0 }) return fileName
        }
        return null
    }

    private var stopCallback: ((String) -> Unit)? = null

    private suspend fun publishEvents(json: String) {
        val events = JSONArray(json)
        val freshText = StringBuilder()
        var partial = ""
        for (index in 0 until events.length()) {
            val event = events.optJSONObject(index) ?: continue
            when (event.optString("type")) {
                "commit" -> {
                    val previous = _committedResult.value + freshText.toString()
                    val words = wordsToText(event.optJSONArray("words"), previous)
                    freshText.append(normalizeSentenceStops(words, previous))
                }
                "replace" -> {
                    val replacement = normalizeSentenceStops(wordsToText(event.optJSONArray("words"), ""), "")
                    _committedResult.value = ""
                    freshText.setLength(0)
                    freshText.append(replacement)
                }
                "partial" -> {
                    partial = wordsToText(event.optJSONArray("open"), "") + wordsToText(event.optJSONArray("tail"), "")
                }
            }
        }
        if (freshText.isNotEmpty()) {
            val chunk = freshText.toString()
            if (_committedResult.value != chunk || _committedResult.value.isBlank()) {
                _committedResult.value += chunk
            }
            withContext(Dispatchers.Main.immediate) { onTextChunkCommitted?.invoke(chunk.trim()) }
        }
        _partialResult.value = partial
    }

    private fun normalizeSentenceStops(text: String, previousText: String): String {
        if (activeLanguageCode != "bn" || text.isEmpty()) return text

        var normalized = Regex("।\\s*\\.(?=\\s|$)").replace(text, "।")
        normalized = Regex("([\\u0980-\\u09FF])\\s*\\.(?=\\s|$)").replace(normalized, "$1।")
        val first = normalized.indexOfFirst { !it.isWhitespace() }
        val previous = previousText.trimEnd().lastOrNull()
        if (first >= 0 && normalized[first] == '.' && previous == '।') {
            normalized = normalized.removeRange(first, first + 1)
            return normalized.trimEnd()
        }
        if (first >= 0 && normalized[first] == '.' && previous in '\u0980'..'\u09FF') {
            return normalized.substring(0, first).trimEnd() + "।" + normalized.substring(first + 1)
        }
        return normalized
    }

    private fun wordsToText(words: JSONArray?, previous: String): String {
        if (words == null) return ""
        val result = StringBuilder()
        var prior = previous
        for (index in 0 until words.length()) {
            val word = words.optJSONObject(index) ?: continue
            val text = word.optString("text")
            if (text.isEmpty()) continue
            if (!word.optBoolean("join", false) && prior.isNotEmpty() && !prior.last().isWhitespace() && !text.first().isWhitespace()) {
                result.append(' ')
            }
            result.append(text)
            prior += if (!word.optBoolean("join", false) && prior.isNotEmpty()) " $text" else text
        }
        return result.toString()
    }

    fun stopRecording(onFinalTextReady: (String) -> Unit) {
        if (!_isRecording.value) return
        stopRequested = true
        stopCallback = onFinalTextReady
        audioRecord?.let { recorder ->
            try { if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop() } catch (_: Exception) {}
        }
    }

    fun cancelRecording() {
        sessionId++
        stopRequested = true
        _isRecording.value = false
        stopCallback = null
        audioRecord?.let { recorder ->
            try { if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop() } catch (_: Exception) {}
        }
        recordingJob?.cancel()
        recordingJob = null
    }

    fun release() {
        val activeJob = recordingJob
        cancelRecording()
        scope.cancel()
        val handle = modelHandle
        modelHandle = 0L
        loadedModelPath = null
        if (handle != 0L) {
            if (activeJob == null) native.nativeFreeModel(handle)
            else activeJob.invokeOnCompletion { native.nativeFreeModel(handle) }
        }
    }
}
