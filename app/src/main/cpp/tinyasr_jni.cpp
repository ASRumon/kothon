#include <jni.h>
#include <cstdint>
#include <vector>
#include "tinyasr.h"

namespace {
void throwIllegalState(JNIEnv *env, const char *message) {
    jclass exception = env->FindClass("java/lang/IllegalStateException");
    if (exception != nullptr) env->ThrowNew(exception, message);
}

std::vector<uint8_t> readBytes(JNIEnv *env, jbyteArray array) {
    const jsize length = env->GetArrayLength(array);
    std::vector<uint8_t> bytes(static_cast<size_t>(length));
    if (length > 0) {
        env->GetByteArrayRegion(array, 0, length, reinterpret_cast<jbyte *>(bytes.data()));
    }
    return bytes;
}

jstring copyString(JNIEnv *env, const char *value) {
    return env->NewStringUTF(value == nullptr ? "[]" : value);
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_asrumon_kothon_engine_TinyAsrNative_nativeLoad(
        JNIEnv *env, jobject, jbyteArray asrBytes, jbyteArray vadBytes, jint threadCount) {
    auto asr = readBytes(env, asrBytes);
    auto vad = readBytes(env, vadBytes);
    char error[512] = {};
    tinyasr_models *models = tinyasr_load(asr.data(), asr.size(), vad.data(), vad.size(), error, sizeof(error));
    if (models == nullptr) {
        throwIllegalState(env, error[0] == '\0' ? "TinyASR could not load the selected model" : error);
        return 0;
    }
    tinyasr_set_threads(models, static_cast<uint32_t>(threadCount > 0 ? threadCount : 1));
    return reinterpret_cast<jlong>(models);
}

extern "C" JNIEXPORT void JNICALL
Java_com_asrumon_kothon_engine_TinyAsrNative_nativeFreeModel(JNIEnv *, jobject, jlong handle) {
    tinyasr_free(reinterpret_cast<tinyasr_models *>(handle));
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_asrumon_kothon_engine_TinyAsrNative_nativeStartSession(
        JNIEnv *env, jobject, jlong modelHandle, jstring language) {
    const char *languageChars = env->GetStringUTFChars(language, nullptr);
    tinyasr_session *session = tinyasr_session_new(
            reinterpret_cast<tinyasr_models *>(modelHandle), languageChars, nullptr, nullptr, 1, 0);
    env->ReleaseStringUTFChars(language, languageChars);
    if (session == nullptr) {
        throwIllegalState(env, "TinyASR could not start the selected language model");
        return 0;
    }
    return reinterpret_cast<jlong>(session);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_asrumon_kothon_engine_TinyAsrNative_nativePush(
        JNIEnv *env, jobject, jlong sessionHandle, jfloatArray samples) {
    const jsize length = env->GetArrayLength(samples);
    jboolean copied = JNI_FALSE;
    jfloat *pcm = env->GetFloatArrayElements(samples, &copied);
    const char *events = tinyasr_session_push(reinterpret_cast<tinyasr_session *>(sessionHandle), pcm,
                                               static_cast<size_t>(length));
    jstring result = copyString(env, events);
    env->ReleaseFloatArrayElements(samples, pcm, JNI_ABORT);
    return result;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_asrumon_kothon_engine_TinyAsrNative_nativeFinish(
        JNIEnv *env, jobject, jlong sessionHandle) {
    return copyString(env, tinyasr_session_finish(reinterpret_cast<tinyasr_session *>(sessionHandle)));
}

extern "C" JNIEXPORT void JNICALL
Java_com_asrumon_kothon_engine_TinyAsrNative_nativeFreeSession(JNIEnv *, jobject, jlong handle) {
    tinyasr_session_free(reinterpret_cast<tinyasr_session *>(handle));
}
