#include "Engine.h"

#include <android/log.h>
#include <unistd.h>

#include <algorithm>
#include <chrono>
#include <cmath>

namespace ve {

namespace {
constexpr const char* kTag = "VideoEditEngine";
constexpr auto kFrameInterval = std::chrono::milliseconds(16);
}  // namespace

Engine::Engine() {
    thread_ = std::thread([this] { loop(); });
}

Engine::~Engine() {
    running_.store(false);
    wakeRenderThread();
    if (thread_.joinable()) {
        thread_.join();
    }

    ANativeWindow* pending = nullptr;
    {
        std::lock_guard<std::mutex> lock(surfaceMutex_);
        pending = pendingWindow_;
        pendingWindow_ = nullptr;
        pendingChange_ = false;
    }
    if (pending != nullptr) {
        ANativeWindow_release(pending);
    }
    if (currentWindow_ != nullptr) {
        ANativeWindow_release(currentWindow_);
        currentWindow_ = nullptr;
    }

    {
        std::lock_guard<std::mutex> lock(videoMutex_);
        releasePendingVideoLocked();
    }
    {
        std::lock_guard<std::mutex> lock(videoMutexB_);
        releasePendingVideoBLocked();
    }
    // The render loop releases video sources with the EGL context current.
    videoSource_.reset();
    videoSourceB_.reset();
}

void Engine::setSurface(ANativeWindow* window) {
    {
        std::lock_guard<std::mutex> lock(surfaceMutex_);
        if (pendingWindow_ != nullptr) {
            ANativeWindow_release(pendingWindow_);
        }
        pendingWindow_ = window;
        pendingChange_ = true;
    }
    wakeRenderThread();
    __android_log_print(
        ANDROID_LOG_INFO,
        kTag,
        "surface request %s",
        window != nullptr ? "attach" : "detach");
}

void Engine::setVideoSource(
    int fd,
    int64_t offset,
    int64_t length,
    ASurfaceTexture* surfaceTexture,
    float aspect,
    int64_t sourceTimeUs
) {
    {
        std::lock_guard<std::mutex> lock(videoMutex_);
        releasePendingVideoLocked();

        if (fd < 0 || surfaceTexture == nullptr) {
            if (fd >= 0) close(fd);
            if (surfaceTexture != nullptr) ASurfaceTexture_release(surfaceTexture);
            pendingVideo_ = PendingVideo{};
            sourceRequests_.clearSource();
        } else {
            pendingVideo_ = PendingVideo{
                fd,
                offset,
                length,
                surfaceTexture,
                aspect,
                sourceTimeUs,
            };
            sourceRequests_.replaceSource();
        }
        sourceTimeUs_.store(sourceTimeUs);
    }
    wakeRenderThread();
}

void Engine::clearVideoSource() {
    {
        std::lock_guard<std::mutex> lock(videoMutex_);
        releasePendingVideoLocked();
        pendingVideo_ = PendingVideo{};
        sourceRequests_.clearSource();
    }
    wakeRenderThread();
}

void Engine::setSourceTimeMicros(int64_t micros) {
    sourceTimeUs_.store(micros);
    wakeRenderThread();
}

void Engine::setVideoTransform(
    float scale,
    float rotationDegrees,
    float translateX,
    float translateY
) {
    videoScale_.store(scale);
    videoRotation_.store(rotationDegrees);
    videoTranslateX_.store(translateX);
    videoTranslateY_.store(translateY);
    wakeRenderThread();
}

void Engine::setVideoOpacity(float opacity) {
    videoOpacity_.store(std::fmin(std::fmax(opacity, 0.f), 1.f));
    wakeRenderThread();
}

void Engine::setVideoSourceB(
    int fd,
    int64_t offset,
    int64_t length,
    ASurfaceTexture* surfaceTexture,
    float aspect,
    int64_t sourceTimeUs
) {
    {
        std::lock_guard<std::mutex> lock(videoMutexB_);
        releasePendingVideoBLocked();

        if (fd < 0 || surfaceTexture == nullptr) {
            if (fd >= 0) close(fd);
            if (surfaceTexture != nullptr) ASurfaceTexture_release(surfaceTexture);
            pendingVideoB_ = PendingVideo{};
            sourceRequestsB_.clearSource();
        } else {
            pendingVideoB_ = PendingVideo{
                fd,
                offset,
                length,
                surfaceTexture,
                aspect,
                sourceTimeUs,
            };
            sourceRequestsB_.replaceSource();
        }
        sourceTimeBUs_.store(sourceTimeUs);
    }
    wakeRenderThread();
}

void Engine::clearVideoSourceB() {
    {
        std::lock_guard<std::mutex> lock(videoMutexB_);
        releasePendingVideoBLocked();
        pendingVideoB_ = PendingVideo{};
        sourceRequestsB_.clearSource();
    }
    wakeRenderThread();
}

void Engine::setSourceTimeBMicros(int64_t micros) {
    sourceTimeBUs_.store(micros);
    wakeRenderThread();
}

void Engine::setVideoTransformB(
    float scale,
    float rotationDegrees,
    float translateX,
    float translateY
) {
    videoScaleB_.store(scale);
    videoRotationB_.store(rotationDegrees);
    videoTranslateXB_.store(translateX);
    videoTranslateYB_.store(translateY);
    wakeRenderThread();
}

void Engine::setVideoOpacityB(float opacity) {
    videoOpacityB_.store(std::fmin(std::fmax(opacity, 0.f), 1.f));
    wakeRenderThread();
}

void Engine::setVideoEffectB(int kind, float progress) {
    videoEffectB_.store(kind);
    videoEffectProgressB_.store(std::fmin(std::fmax(progress, 0.f), 1.f));
    wakeRenderThread();
}

void Engine::setVideoHdrKind(int kind) {
    videoHdrKindA_.store(kind);
    wakeRenderThread();
}

void Engine::setVideoHdrKindB(int kind) {
    videoHdrKindB_.store(kind);
    wakeRenderThread();
}

void Engine::setWhiteBackground(bool white) {
    whiteBackground_.store(white);
    wakeRenderThread();
}

void Engine::releasePendingVideoBLocked() {
    if (!pendingVideoB_.has_value()) return;
    PendingVideo& pending = *pendingVideoB_;
    if (pending.fd >= 0) {
        close(pending.fd);
        pending.fd = -1;
    }
    if (pending.surfaceTexture != nullptr) {
        ASurfaceTexture_release(pending.surfaceTexture);
        pending.surfaceTexture = nullptr;
    }
}

void Engine::releasePendingVideoLocked() {
    if (!pendingVideo_.has_value()) return;
    PendingVideo& pending = *pendingVideo_;
    if (pending.fd >= 0) {
        close(pending.fd);
        pending.fd = -1;
    }
    if (pending.surfaceTexture != nullptr) {
        ASurfaceTexture_release(pending.surfaceTexture);
        pending.surfaceTexture = nullptr;
    }
}

void Engine::setPlayheadMicros(int64_t micros) {
    playheadUs_.store(micros);
    wakeRenderThread();
}

void Engine::setDurationMicros(int64_t micros) {
    durationUs_.store(std::max<int64_t>(micros, 1));
    wakeRenderThread();
}

void Engine::setPlaying(bool playing) {
    playing_.store(playing);
    wakeRenderThread();
}

void Engine::setProjectAspect(float aspect) {
    if (aspect > 0.01f) {
        projectAspect_.store(aspect);
        wakeRenderThread();
    }
}

void Engine::wakeRenderThread() {
    wakeGeneration_.fetch_add(1);
    wakeCondition_.notify_all();
}

void Engine::applyPendingSurface() {
    ANativeWindow* next = nullptr;
    {
        std::lock_guard<std::mutex> lock(surfaceMutex_);
        if (!pendingChange_) return;
        next = pendingWindow_;
        pendingWindow_ = nullptr;
        pendingChange_ = false;
    }

    if (surfaceReady_) {
        egl_.destroySurface();
        surfaceReady_ = false;
    }
    if (currentWindow_ != nullptr) {
        ANativeWindow_release(currentWindow_);
        currentWindow_ = nullptr;
    }

    if (next == nullptr) return;

    if (egl_.createWindowSurface(next)) {
        surfaceReady_ = true;
        currentWindow_ = next;
        __android_log_print(
            ANDROID_LOG_INFO,
            kTag,
            "EGL surface %dx%d",
            egl_.width(),
            egl_.height());
    } else {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "Could not create EGL window surface");
        ANativeWindow_release(next);
    }
}

void Engine::applyPendingVideo() {
    std::optional<PendingVideo> pending;
    SourceRequestSnapshot request;
    {
        std::lock_guard<std::mutex> lock(videoMutex_);
        const auto next = sourceRequests_.pending();
        if (!next.has_value()) return;
        request = *next;
        pending = pendingVideo_;
        pendingVideo_.reset();
        sourceRequests_.markApplied(request.generation);
    }

    videoSource_.reset();
    lastRequestedSourceUs_ = -1;

    if (request.clear || !pending.has_value() || pending->fd < 0 ||
        pending->surfaceTexture == nullptr) {
        return;
    }

    auto source = std::make_unique<VideoSource>();
    if (!source->open(
            pending->fd,
            pending->offset,
            pending->length,
            pending->surfaceTexture,
            pending->aspect)) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "Video source open failed");
        return;
    }
    // sourceTimeUs_ already carries the newest request from the UI; do not
    // overwrite it with the (possibly older) time captured at open request.
    videoSource_ = std::move(source);
}

void Engine::applyPendingVideoB() {
    std::optional<PendingVideo> pending;
    SourceRequestSnapshot request;
    {
        std::lock_guard<std::mutex> lock(videoMutexB_);
        const auto next = sourceRequestsB_.pending();
        if (!next.has_value()) return;
        request = *next;
        pending = pendingVideoB_;
        pendingVideoB_.reset();
        sourceRequestsB_.markApplied(request.generation);
    }

    videoSourceB_.reset();
    lastRequestedSourceBUs_ = -1;

    if (request.clear || !pending.has_value() || pending->fd < 0 ||
        pending->surfaceTexture == nullptr) {
        return;
    }

    auto source = std::make_unique<VideoSource>();
    if (!source->open(
            pending->fd,
            pending->offset,
            pending->length,
            pending->surfaceTexture,
            pending->aspect)) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "Video source B open failed");
        return;
    }
    videoSourceB_ = std::move(source);
}

void Engine::loop() {
    if (!egl_.init()) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "EGL init failed");
        return;
    }

    while (running_.load()) {
        const uint64_t wakeGeneration = wakeGeneration_.load();
        applyPendingSurface();
        bool textureUpdatePending = false;

        if (surfaceReady_ && egl_.makeCurrent()) {
            if (!compositorReady_ && !compositorFailed_) {
                // GL objects need the newly created window surface current.
                compositorReady_ = compositor_.init();
                if (!compositorReady_) {
                    compositorFailed_ = true;
                    __android_log_print(ANDROID_LOG_ERROR, kTag, "Compositor init failed");
                } else {
                    __android_log_print(ANDROID_LOG_INFO, kTag, "Compositor ready");
                }
            }
            if (compositorReady_) {
                applyPendingVideo();
                applyPendingVideoB();
                if (videoSource_ != nullptr) {
                    const int64_t target = sourceTimeUs_.load();
                    if (target != lastRequestedSourceUs_) {
                        if (videoSource_->renderFrameAt(target)) {
                            lastRequestedSourceUs_ = target;
                        }
                    }
                    videoSource_->updateTexture();
                    textureUpdatePending = textureUpdatePending ||
                        videoSource_->textureUpdatePending();
                }
                if (videoSourceB_ != nullptr) {
                    const int64_t target = sourceTimeBUs_.load();
                    if (target != lastRequestedSourceBUs_) {
                        if (videoSourceB_->renderFrameAt(target)) {
                            lastRequestedSourceBUs_ = target;
                        }
                    }
                    videoSourceB_->updateTexture();
                    textureUpdatePending = textureUpdatePending ||
                        videoSourceB_->textureUpdatePending();
                }

                const int64_t duration = std::max<int64_t>(durationUs_.load(), 1);
                const float playhead = static_cast<float>(playheadUs_.load()) /
                                       static_cast<float>(duration);
                CompositeLayer layers[2];
                int layerCount = 0;
                if (videoSource_ != nullptr && videoSource_->hasFrame()) {
                    layers[layerCount++] = CompositeLayer{
                        videoSource_->texture(),
                        videoSource_->transform(),
                        videoSource_->aspect(),
                        LayerTransform{
                            videoScale_.load(),
                            videoRotation_.load(),
                            videoTranslateX_.load(),
                            videoTranslateY_.load(),
                        },
                        videoOpacity_.load(),
                        0,
                        0.f,
                        videoHdrKindA_.load(),
                    };
                }
                if (videoSourceB_ != nullptr && videoSourceB_->hasFrame()) {
                    layers[layerCount++] = CompositeLayer{
                        videoSourceB_->texture(),
                        videoSourceB_->transform(),
                        videoSourceB_->aspect(),
                        LayerTransform{
                            videoScaleB_.load(),
                            videoRotationB_.load(),
                            videoTranslateXB_.load(),
                            videoTranslateYB_.load(),
                        },
                        videoOpacityB_.load(),
                        videoEffectB_.load(),
                        videoEffectProgressB_.load(),
                        videoHdrKindB_.load(),
                    };
                }
                compositor_.renderLayers(
                    egl_.width(),
                    egl_.height(),
                    playhead,
                    projectAspect_.load(),
                    playing_.load(),
                    layers,
                    layerCount,
                    true,
                    whiteBackground_.load()
                );
                egl_.swapBuffers();
                if (!loggedFirstFrame_) {
                    loggedFirstFrame_ = true;
                    __android_log_print(ANDROID_LOG_INFO, kTag, "first preview frame swapped");
                }
            }
        }

        if (surfaceReady_ && (playing_.load() || textureUpdatePending)) {
            std::this_thread::sleep_for(kFrameInterval);
            continue;
        }

        std::unique_lock<std::mutex> lock(wakeMutex_);
        wakeCondition_.wait(lock, [this, wakeGeneration] {
            return !running_.load() || wakeGeneration_.load() != wakeGeneration;
        });
    }

    // Delete GL textures while the context is still current.
    if (surfaceReady_) {
        egl_.makeCurrent();
    }
    videoSource_.reset();
    videoSourceB_.reset();
    compositor_.release();
    egl_.release();
}

}  // namespace ve
