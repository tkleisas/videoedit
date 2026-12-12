#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <jni.h>

#include "Engine.h"

namespace {
constexpr const char* kTag = "VideoEditJni";

ve::Engine* engineFrom(jlong handle) {
    return reinterpret_cast<ve::Engine*>(handle);
}
}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeCreate(JNIEnv*, jclass) {
    auto* engine = new ve::Engine();
    __android_log_print(ANDROID_LOG_INFO, kTag, "engine created");
    return reinterpret_cast<jlong>(engine);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeDestroy(JNIEnv*, jclass, jlong handle) {
    delete engineFrom(handle);
    __android_log_print(ANDROID_LOG_INFO, kTag, "engine destroyed");
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetSurface(
    JNIEnv* env,
    jclass,
    jlong handle,
    jobject surface
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine == nullptr) return;

    ANativeWindow* window = surface != nullptr
        ? ANativeWindow_fromSurface(env, surface)
        : nullptr;
    engine->setSurface(window);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetPlayheadMicros(
    JNIEnv*,
    jclass,
    jlong handle,
    jlong micros
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) engine->setPlayheadMicros(micros);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetDurationMicros(
    JNIEnv*,
    jclass,
    jlong handle,
    jlong micros
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) engine->setDurationMicros(micros);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetPlaying(
    JNIEnv*,
    jclass,
    jlong handle,
    jboolean playing
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) engine->setPlaying(playing == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetProjectAspect(
    JNIEnv*,
    jclass,
    jlong handle,
    jfloat aspect
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) engine->setProjectAspect(aspect);
}
