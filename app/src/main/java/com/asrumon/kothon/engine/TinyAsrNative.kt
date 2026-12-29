package com.asrumon.kothon.engine

internal class TinyAsrNative {
    companion object {
        init {
            System.loadLibrary("kothon_tinyasr")
        }
    }

    external fun nativeLoad(asrModel: ByteArray, vadModel: ByteArray, threadCount: Int): Long
    external fun nativeFreeModel(modelHandle: Long)
    external fun nativeStartSession(modelHandle: Long, language: String): Long
    external fun nativePush(sessionHandle: Long, samples: FloatArray): String
    external fun nativeFinish(sessionHandle: Long): String
    external fun nativeFreeSession(sessionHandle: Long)
}
