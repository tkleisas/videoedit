#pragma once

#include <android/native_window.h>
#include <android/surface_texture.h>

#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <memory>
#include <mutex>
#include <optional>
#include <thread>

#include "EglCore.h"
#include "GlCompositor.h"
#include "VideoSource.h"
#include "core/SourceRequestPolicy.h"

namespace ve {

/**
 * Preview engine. Owns the render thread, the EGL context and the current
 * window. Transport state is pushed from JNI as atomics; the render thread
 * never blocks the UI thread.
 */
class Engine {
public:
    Engine();
    ~Engine();

    Engine(const Engine&) = delete;
    Engine& operator=(const Engine&) = delete;

    /** Takes ownership of a new window reference (may be null to detach). */
    void setSurface(ANativeWindow* window);

    /**
     * Takes ownership of fd and the ASurfaceTexture reference. Passing a null
     * surface texture or negative fd clears the source.
     */
    void setVideoSource(
        int fd,
        int64_t offset,
        int64_t length,
        ASurfaceTexture* surfaceTexture,
        float aspect,
        int64_t sourceTimeUs);

    void clearVideoSource();
    void setSourceTimeMicros(int64_t micros);
    void setVideoTransform(float scale, float rotationDegrees, float translateX, float translateY);
    void setVideoOpacity(float opacity);

    /** Second compositing layer used for transitions. Opens/closes safely. */
    void setVideoSourceB(
        int fd,
        int64_t offset,
        int64_t length,
        ASurfaceTexture* surfaceTexture,
        float aspect,
        int64_t sourceTimeUs);
    void clearVideoSourceB();
    void setSourceTimeBMicros(int64_t micros);
    void setVideoTransformB(float scale, float rotationDegrees, float translateX, float translateY);
    void setVideoOpacityB(float opacity);
    void setVideoEffectB(int kind, float progress);
    void setVideoHdrKind(int kind);
    void setVideoHdrKindB(int kind);
    void setWhiteBackground(bool white);

    void setPlayheadMicros(int64_t micros);
    void setDurationMicros(int64_t micros);
    void setPlaying(bool playing);
    void setProjectAspect(float aspect);

private:
    void loop();
    void wakeRenderThread();
    void applyPendingSurface();
    void applyPendingVideo();
    void releasePendingVideoLocked();
    void applyPendingVideoB();
    void releasePendingVideoBLocked();

    struct PendingVideo {
        int fd = -1;
        int64_t offset = 0;
        int64_t length = 0;
        ASurfaceTexture* surfaceTexture = nullptr;
        float aspect = 0.f;
        int64_t sourceTimeUs = 0;
    };

    std::thread thread_;
    std::atomic<bool> running_{true};
    std::atomic<uint64_t> wakeGeneration_{0};
    std::mutex wakeMutex_;
    std::condition_variable wakeCondition_;

    std::atomic<int64_t> playheadUs_{0};
    std::atomic<int64_t> durationUs_{1};
    std::atomic<bool> playing_{false};
    std::atomic<float> projectAspect_{16.0f / 9.0f};

    std::mutex surfaceMutex_;
    ANativeWindow* pendingWindow_ = nullptr;
    bool pendingChange_ = false;

    EglCore egl_;
    GlCompositor compositor_;
    bool compositorReady_ = false;
    bool compositorFailed_ = false;
    bool surfaceReady_ = false;
    bool loggedFirstFrame_ = false;
    ANativeWindow* currentWindow_ = nullptr;

    std::mutex videoMutex_;
    std::optional<PendingVideo> pendingVideo_;
    SourceRequestPolicy sourceRequests_;
    std::unique_ptr<VideoSource> videoSource_;
    std::atomic<int64_t> sourceTimeUs_{0};
    std::atomic<float> videoScale_{1.f};
    std::atomic<float> videoRotation_{0.f};
    std::atomic<float> videoTranslateX_{0.f};
    std::atomic<float> videoTranslateY_{0.f};
    std::atomic<float> videoOpacity_{1.f};
    int64_t lastRequestedSourceUs_ = -1;

    std::mutex videoMutexB_;
    std::optional<PendingVideo> pendingVideoB_;
    SourceRequestPolicy sourceRequestsB_;
    std::unique_ptr<VideoSource> videoSourceB_;
    std::atomic<int64_t> sourceTimeBUs_{0};
    std::atomic<float> videoScaleB_{1.f};
    std::atomic<float> videoRotationB_{0.f};
    std::atomic<float> videoTranslateXB_{0.f};
    std::atomic<float> videoTranslateYB_{0.f};
    std::atomic<float> videoOpacityB_{1.f};
    std::atomic<int> videoEffectB_{0};
    std::atomic<float> videoEffectProgressB_{0.f};
    std::atomic<int> videoHdrKindA_{0};
    std::atomic<int> videoHdrKindB_{0};
    std::atomic<bool> whiteBackground_{false};
    int64_t lastRequestedSourceBUs_ = -1;
};

}  // namespace ve
