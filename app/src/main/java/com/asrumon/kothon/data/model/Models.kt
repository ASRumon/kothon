package com.asrumon.kothon.data.model

data class CatalogItem(
    val fileName: String,
    val languages: List<SpeechLanguage>,
    val url: String
)

data class SpeechLanguage(val code: String, val name: String, val nativeName: String)

data class InstalledModel(
    val code: String,
    val fileName: String,
    val isInstalled: Boolean,
    val isDownloading: Boolean = false,
    val downloadProgress: Int = 0,
    val localPath: String? = null
)

enum class TypingMode {
    DIRECT_INSERT,
    CLIPBOARD
}

enum class RecordingState {
    IDLE,
    LOADING,
    RECORDING,
    FINISHING,
    ERROR
}

enum class AppTheme {
    SYSTEM,
    LIGHT,
    DARK
}
