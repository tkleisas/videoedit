package com.tkleisas.videoedit.engine

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.os.ParcelFileDescriptor
import android.view.Surface

/**
 * JNI surface of the native engine. The native side owns the EGL context and
 * render thread; callers only attach a surface and push transport state.
 */
internal object NativeBridge {

    init {
        System.loadLibrary("videoedit_engine")
    }

    @JvmStatic external fun nativeCreate(): Long

    @JvmStatic external fun nativeDestroy(handle: Long)

    @JvmStatic external fun nativeSetSurface(handle: Long, surface: Surface?)

    @JvmStatic external fun nativeSetVideoSource(
        handle: Long,
        fd: Int,
        offset: Long,
        length: Long,
        surfaceTexture: SurfaceTexture?,
        aspect: Float,
        sourceTimeUs: Long,
    ): Boolean

    @JvmStatic external fun nativeClearVideoSource(handle: Long)

    @JvmStatic external fun nativeSetVideoSourceB(
        handle: Long,
        fd: Int,
        offset: Long,
        length: Long,
        surfaceTexture: SurfaceTexture?,
        aspect: Float,
        sourceTimeUs: Long,
    ): Boolean

    @JvmStatic external fun nativeClearVideoSourceB(handle: Long)

    @JvmStatic external fun nativeSetSourceTimeMicros(handle: Long, micros: Long)

    @JvmStatic external fun nativeSetSourceTimeBMicros(handle: Long, micros: Long)

    @JvmStatic external fun nativeSetVideoTransformB(
        handle: Long,
        scale: Float,
        rotationDegrees: Float,
        translateX: Float,
        translateY: Float,
    )

    @JvmStatic external fun nativeSetVideoOpacity(handle: Long, opacity: Float)

    @JvmStatic external fun nativeSetVideoOpacityB(handle: Long, opacity: Float)

    @JvmStatic external fun nativeSetVideoEffectB(handle: Long, kind: Int, progress: Float)

    @JvmStatic external fun nativeSetVideoHdrKind(handle: Long, kind: Int)

    @JvmStatic external fun nativeSetVideoHdrKindB(handle: Long, kind: Int)

    @JvmStatic external fun nativeSetWhiteBackground(handle: Long, white: Boolean)

    @JvmStatic external fun nativeSetVideoTransform(
        handle: Long,
        scale: Float,
        rotationDegrees: Float,
        translateX: Float,
        translateY: Float,
    )

    @JvmStatic external fun nativeSetPlayheadMicros(handle: Long, micros: Long)

    @JvmStatic external fun nativeSetDurationMicros(handle: Long, micros: Long)

    @JvmStatic external fun nativeSetPlaying(handle: Long, playing: Boolean)

    @JvmStatic external fun nativeSetProjectAspect(handle: Long, aspect: Float)

    @JvmStatic external fun nativeExportCreate(): Long

    @JvmStatic external fun nativeExportDestroy(handle: Long)

    @JvmStatic external fun nativeExportOpen(
        handle: Long,
        surface: Surface,
        width: Int,
        height: Int,
        projectAspect: Float,
        durationUs: Long,
    ): Boolean

    @JvmStatic external fun nativeExportAddClip(
        handle: Long,
        fd: Int,
        fdOffset: Long,
        fdLength: Long,
        timelineStartUs: Long,
        sourceInUs: Long,
        sourceOutUs: Long,
        sourceDurationUs: Long,
        speed: Double,
        surfaceTexture: SurfaceTexture,
        aspect: Float,
        scale: Float,
        rotationDegrees: Float,
        translateX: Float,
        translateY: Float,
        overlay: Boolean,
        hdrKind: Int,
    ): Boolean

    @JvmStatic external fun nativeExportAddTransition(
        handle: Long,
        fromIndex: Int,
        toIndex: Int,
        startUs: Long,
        endUs: Long,
        kind: Int,
    ): Boolean

    @JvmStatic external fun nativeExportRenderFrame(
        handle: Long,
        timeUs: Long,
        presentationTimeNs: Long,
    ): Boolean

    @JvmStatic external fun nativeExportSetPacingEnabled(handle: Long, enabled: Boolean)

    @JvmStatic external fun nativeExportSetSubtitle(handle: Long, bitmap: Bitmap): Boolean

    @JvmStatic external fun nativeExportClearSubtitle(handle: Long)
}

/**
 * Offline renderer handle. Keep every call on the same thread; it owns an EGL
 * context bound to that thread.
 */
class ExportEngine : AutoCloseable {

    private var handle: Long = NativeBridge.nativeExportCreate()

    fun open(
        surface: Surface,
        width: Int,
        height: Int,
        projectAspect: Float,
        durationUs: Long,
    ): Boolean {
        if (handle == 0L) return false
        return NativeBridge.nativeExportOpen(
            handle,
            surface,
            width,
            height,
            projectAspect,
            durationUs,
        )
    }

    fun addClip(
        fd: Int,
        fdOffset: Long,
        fdLength: Long,
        timelineStartUs: Long,
        sourceInUs: Long,
        sourceOutUs: Long,
        sourceDurationUs: Long,
        speed: Double,
        surfaceTexture: SurfaceTexture,
        aspect: Float,
        scale: Float,
        rotationDegrees: Float,
        translateX: Float,
        translateY: Float,
        overlay: Boolean = false,
        hdrKind: Int = 0,
    ): Boolean {
        if (handle == 0L) return false
        return NativeBridge.nativeExportAddClip(
            handle,
            fd,
            fdOffset,
            fdLength,
            timelineStartUs,
            sourceInUs,
            sourceOutUs,
            sourceDurationUs,
            speed,
            surfaceTexture,
            aspect,
            scale,
            rotationDegrees,
            translateX,
            translateY,
            overlay,
            hdrKind,
        )
    }

    fun addTransition(
        fromIndex: Int,
        toIndex: Int,
        startUs: Long,
        endUs: Long,
        kind: Int,
    ): Boolean {
        if (handle == 0L) return false
        return NativeBridge.nativeExportAddTransition(
            handle,
            fromIndex,
            toIndex,
            startUs,
            endUs,
            kind,
        )
    }

    fun renderFrame(timeUs: Long, presentationTimeNs: Long): Boolean {
        if (handle == 0L) return false
        return NativeBridge.nativeExportRenderFrame(handle, timeUs, presentationTimeNs)
    }

    fun setPacingEnabled(enabled: Boolean) {
        if (handle != 0L) NativeBridge.nativeExportSetPacingEnabled(handle, enabled)
    }

    fun setSubtitle(bitmap: Bitmap): Boolean {
        if (handle == 0L) return false
        return NativeBridge.nativeExportSetSubtitle(handle, bitmap)
    }

    fun clearSubtitle() {
        if (handle != 0L) NativeBridge.nativeExportClearSubtitle(handle)
    }

    override fun close() {
        if (handle != 0L) {
            NativeBridge.nativeExportDestroy(handle)
            handle = 0L
        }
    }
}

/**
 * A preview renderer bound to an Android [Surface]. Safe to call from the main
 * thread; the native engine marshals work onto its own render thread.
 */
class PreviewEngine {

    private val lock = Any()
    private var handle: Long = NativeBridge.nativeCreate()
    private val surfaceTexture = SurfaceTexture(false)
    private val surfaceTextureB = SurfaceTexture(false)

    fun attach(surface: Surface?) = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeSetSurface(handle, surface)
    }

    /**
     * Transfers ownership of [fd] to the engine. Returns false if the engine is
     * gone; the fd is closed before returning.
     */
    fun setVideoSource(
        fd: Int,
        offset: Long,
        length: Long,
        aspect: Float,
        sourceTimeUs: Long,
    ): Boolean = synchronized(lock) {
        if (handle == 0L) {
            runCatching { ParcelFileDescriptor.adoptFd(fd).close() }
            return false
        }
        NativeBridge.nativeSetVideoSource(
            handle = handle,
            fd = fd,
            offset = offset,
            length = length,
            surfaceTexture = surfaceTexture,
            aspect = aspect,
            sourceTimeUs = sourceTimeUs,
        )
    }

    fun clearVideoSource() = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeClearVideoSource(handle)
    }

    fun setVideoSourceB(
        fd: Int,
        offset: Long,
        length: Long,
        aspect: Float,
        sourceTimeUs: Long,
    ): Boolean = synchronized(lock) {
        if (handle == 0L) {
            runCatching { ParcelFileDescriptor.adoptFd(fd).close() }
            return false
        }
        NativeBridge.nativeSetVideoSourceB(
            handle,
            fd,
            offset,
            length,
            surfaceTextureB,
            aspect,
            sourceTimeUs,
        )
    }

    fun clearVideoSourceB() = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeClearVideoSourceB(handle)
    }

    fun setSourceTimeMicros(micros: Long) = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeSetSourceTimeMicros(handle, micros)
    }

    fun setSourceTimeBMicros(micros: Long) = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeSetSourceTimeBMicros(handle, micros)
    }

    fun setVideoTransformB(
        scale: Float,
        rotationDegrees: Float,
        translateX: Float,
        translateY: Float,
    ) = synchronized(lock) {
        if (handle != 0L) {
            NativeBridge.nativeSetVideoTransformB(
                handle,
                scale,
                rotationDegrees,
                translateX,
                translateY,
            )
        }
    }

    fun setVideoOpacity(opacity: Float) = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeSetVideoOpacity(handle, opacity)
    }

    fun setVideoOpacityB(opacity: Float) = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeSetVideoOpacityB(handle, opacity)
    }

    fun setVideoEffectB(kind: Int, progress: Float) = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeSetVideoEffectB(handle, kind, progress)
    }

    fun setVideoHdrKind(kind: Int) = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeSetVideoHdrKind(handle, kind)
    }

    fun setVideoHdrKindB(kind: Int) = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeSetVideoHdrKindB(handle, kind)
    }

    fun setWhiteBackground(white: Boolean) = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeSetWhiteBackground(handle, white)
    }

    fun setVideoTransform(
        scale: Float,
        rotationDegrees: Float,
        translateX: Float,
        translateY: Float,
    ) = synchronized(lock) {
        if (handle != 0L) {
            NativeBridge.nativeSetVideoTransform(
                handle,
                scale,
                rotationDegrees,
                translateX,
                translateY,
            )
        }
    }

    fun setPlayheadMicros(micros: Long) = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeSetPlayheadMicros(handle, micros)
    }

    fun setDurationMicros(micros: Long) = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeSetDurationMicros(handle, micros)
    }

    fun setPlaying(playing: Boolean) = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeSetPlaying(handle, playing)
    }

    fun setProjectAspect(aspect: Float) = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeSetProjectAspect(handle, aspect)
    }

    fun release() = synchronized(lock) {
        if (handle != 0L) {
            NativeBridge.nativeDestroy(handle)
            handle = 0L
            surfaceTexture.release()
            surfaceTextureB.release()
        }
    }
}
