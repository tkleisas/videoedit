#include <android/bitmap.h>
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <android/surface_texture.h>
#include <android/surface_texture_jni.h>
#include <jni.h>
#include <unistd.h>

#include "Engine.h"
#include "ExportSession.h"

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

extern "C" JNIEXPORT jlong JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeExportCreate(JNIEnv*, jclass) {
    return reinterpret_cast<jlong>(new ve::ExportSession());
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeExportDestroy(
    JNIEnv*,
    jclass,
    jlong handle
) {
    delete reinterpret_cast<ve::ExportSession*>(handle);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeExportOpen(
    JNIEnv* env,
    jclass,
    jlong handle,
    jobject surface,
    jint width,
    jint height,
    jfloat projectAspect,
    jlong durationUs
) {
    auto* session = reinterpret_cast<ve::ExportSession*>(handle);
    if (session == nullptr || surface == nullptr) return JNI_FALSE;

    ANativeWindow* window = ANativeWindow_fromSurface(env, surface);
    if (window == nullptr) return JNI_FALSE;

    // ExportSession::open takes ownership of the window reference on both
    // success and failure.
    return session->open(window, width, height, projectAspect, durationUs)
        ? JNI_TRUE
        : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeExportAddClip(
    JNIEnv* env,
    jclass,
    jlong handle,
    jint fd,
    jlong fdOffset,
    jlong fdLength,
    jlong timelineStartUs,
    jlong sourceInUs,
    jlong sourceOutUs,
    jlong sourceDurationUs,
    jdouble speed,
    jobject surfaceTexture,
    jfloat aspect,
    jfloat scale,
    jfloat rotationDegrees,
    jfloat translateX,
    jfloat translateY,
    jboolean overlay,
    jint hdrKind
) {
    auto* session = reinterpret_cast<ve::ExportSession*>(handle);
    ASurfaceTexture* nativeTexture = surfaceTexture != nullptr
        ? ASurfaceTexture_fromSurfaceTexture(env, surfaceTexture)
        : nullptr;

    if (session == nullptr) {
        if (fd >= 0) close(fd);
        if (nativeTexture != nullptr) ASurfaceTexture_release(nativeTexture);
        return JNI_FALSE;
    }

    const ve::LayerTransform transform{
        scale,
        rotationDegrees,
        translateX,
        translateY,
    };
    return session->addClip(
        fd,
        fdOffset,
        fdLength,
        timelineStartUs,
        sourceInUs,
        sourceOutUs,
        sourceDurationUs,
        speed,
        nativeTexture,
        aspect,
        transform,
        overlay == JNI_TRUE,
        hdrKind)
        ? JNI_TRUE
        : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeExportSetSubtitle(
    JNIEnv* env,
    jclass,
    jlong handle,
    jobject bitmap
) {
    auto* session = reinterpret_cast<ve::ExportSession*>(handle);
    if (session == nullptr || bitmap == nullptr) return JNI_FALSE;

    AndroidBitmapInfo info{};
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return JNI_FALSE;
    }
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) {
        return JNI_FALSE;
    }

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return JNI_FALSE;
    }
    const bool uploaded = session->setSubtitlePixels(
        static_cast<const uint8_t*>(pixels),
        static_cast<int>(info.width),
        static_cast<int>(info.height));
    AndroidBitmap_unlockPixels(env, bitmap);
    return uploaded ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeExportClearSubtitle(
    JNIEnv*,
    jclass,
    jlong handle
) {
    auto* session = reinterpret_cast<ve::ExportSession*>(handle);
    if (session != nullptr) session->clearSubtitle();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeExportAddTransition(
    JNIEnv*,
    jclass,
    jlong handle,
    jint fromIndex,
    jint toIndex,
    jlong startUs,
    jlong endUs,
    jint kind
) {
    auto* session = reinterpret_cast<ve::ExportSession*>(handle);
    if (session == nullptr) return JNI_FALSE;
    return session->addTransition(fromIndex, toIndex, startUs, endUs, kind)
        ? JNI_TRUE
        : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeExportRenderFrame(
    JNIEnv*,
    jclass,
    jlong handle,
    jlong timeUs,
    jlong presentationTimeNs
) {
    auto* session = reinterpret_cast<ve::ExportSession*>(handle);
    if (session == nullptr) return JNI_FALSE;
    return session->renderFrame(timeUs, presentationTimeNs) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeExportSetPacingEnabled(
    JNIEnv*,
    jclass,
    jlong handle,
    jboolean enabled
) {
    auto* session = reinterpret_cast<ve::ExportSession*>(handle);
    if (session != nullptr) session->setPacingEnabled(enabled == JNI_TRUE);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetVideoSource(
    JNIEnv* env,
    jclass,
    jlong handle,
    jint fd,
    jlong offset,
    jlong length,
    jobject surfaceTexture,
    jfloat aspect,
    jlong sourceTimeUs
) {
    ve::Engine* engine = engineFrom(handle);
    ASurfaceTexture* nativeTexture = surfaceTexture != nullptr
        ? ASurfaceTexture_fromSurfaceTexture(env, surfaceTexture)
        : nullptr;

    if (engine == nullptr) {
        if (fd >= 0) close(fd);
        if (nativeTexture != nullptr) ASurfaceTexture_release(nativeTexture);
        return JNI_FALSE;
    }

    engine->setVideoSource(
        fd,
        offset,
        length,
        nativeTexture,
        aspect,
        sourceTimeUs);
    return JNI_TRUE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetVideoSourceB(
    JNIEnv* env,
    jclass,
    jlong handle,
    jint fd,
    jlong offset,
    jlong length,
    jobject surfaceTexture,
    jfloat aspect,
    jlong sourceTimeUs
) {
    ve::Engine* engine = engineFrom(handle);
    ASurfaceTexture* nativeTexture = surfaceTexture != nullptr
        ? ASurfaceTexture_fromSurfaceTexture(env, surfaceTexture)
        : nullptr;

    if (engine == nullptr) {
        if (fd >= 0) close(fd);
        if (nativeTexture != nullptr) ASurfaceTexture_release(nativeTexture);
        return JNI_FALSE;
    }

    engine->setVideoSourceB(
        fd,
        offset,
        length,
        nativeTexture,
        aspect,
        sourceTimeUs);
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeClearVideoSourceB(
    JNIEnv*,
    jclass,
    jlong handle
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) engine->clearVideoSourceB();
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetSourceTimeBMicros(
    JNIEnv*,
    jclass,
    jlong handle,
    jlong micros
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) engine->setSourceTimeBMicros(micros);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetVideoTransformB(
    JNIEnv*,
    jclass,
    jlong handle,
    jfloat scale,
    jfloat rotationDegrees,
    jfloat translateX,
    jfloat translateY
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) {
        engine->setVideoTransformB(scale, rotationDegrees, translateX, translateY);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetVideoOpacity(
    JNIEnv*,
    jclass,
    jlong handle,
    jfloat opacity
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) engine->setVideoOpacity(opacity);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetVideoOpacityB(
    JNIEnv*,
    jclass,
    jlong handle,
    jfloat opacity
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) engine->setVideoOpacityB(opacity);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetVideoEffectB(
    JNIEnv*,
    jclass,
    jlong handle,
    jint kind,
    jfloat progress
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) engine->setVideoEffectB(kind, progress);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetVideoHdrKind(
    JNIEnv*,
    jclass,
    jlong handle,
    jint kind
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) engine->setVideoHdrKind(kind);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetVideoHdrKindB(
    JNIEnv*,
    jclass,
    jlong handle,
    jint kind
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) engine->setVideoHdrKindB(kind);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetWhiteBackground(
    JNIEnv*,
    jclass,
    jlong handle,
    jboolean white
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) engine->setWhiteBackground(white == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeClearVideoSource(
    JNIEnv*,
    jclass,
    jlong handle
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) engine->clearVideoSource();
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetSourceTimeMicros(
    JNIEnv*,
    jclass,
    jlong handle,
    jlong micros
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) engine->setSourceTimeMicros(micros);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tkleisas_videoedit_engine_NativeBridge_nativeSetVideoTransform(
    JNIEnv*,
    jclass,
    jlong handle,
    jfloat scale,
    jfloat rotationDegrees,
    jfloat translateX,
    jfloat translateY
) {
    ve::Engine* engine = engineFrom(handle);
    if (engine != nullptr) {
        engine->setVideoTransform(scale, rotationDegrees, translateX, translateY);
    }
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
