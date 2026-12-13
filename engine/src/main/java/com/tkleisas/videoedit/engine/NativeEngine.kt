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

    @JvmStatic external fun nativeSetSourceTimeMicros(handle: Long, micros: Long)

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
        speed: Double,
        surfaceTexture: SurfaceTexture,
        aspect: Float,
        scale: Float,
        rotationDegrees: Float,
        translateX: Float,
        translateY: Float,
    ): Boolean

    @JvmStatic external fun nativeExportRenderFrame(
        handle: Long,
        timeUs: Long,
        presentationTimeNs: Long,
    ): Boolean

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
        speed: Double,
        surfaceTexture: SurfaceTexture,
        aspect: Float,
        scale: Float,
        rotationDegrees: Float,
        translateX: Float,
        translateY: Float,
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
            speed,
            surfaceTexture,
            aspect,
            scale,
            rotationDegrees,
            translateX,
            translateY,
        )
    }

    fun renderFrame(timeUs: Long, presentationTimeNs: Long): Boolean {
        if (handle == 0L) return false
        return NativeBridge.nativeExportRenderFrame(handle, timeUs, presentationTimeNs)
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

    fun setSourceTimeMicros(micros: Long) = synchronized(lock) {
        if (handle != 0L) NativeBridge.nativeSetSourceTimeMicros(handle, micros)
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
        }
    }
}
