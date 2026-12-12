#include "Engine.h"

#include <android/log.h>
#include <unistd.h>

#include <algorithm>
#include <chrono>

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
    // The render loop releases videoSource_ with the EGL context current.
    videoSource_.reset();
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
    std::lock_guard<std::mutex> lock(videoMutex_);
    releasePendingVideoLocked();

    if (fd < 0 || surfaceTexture == nullptr) {
        if (fd >= 0) close(fd);
        if (surfaceTexture != nullptr) ASurfaceTexture_release(surfaceTexture);
        pendingVideo_ = PendingVideo{};
        sourceTimeUs_.store(sourceTimeUs);
        return;
    }

    pendingVideo_ = PendingVideo{
        fd,
        offset,
        length,
        surfaceTexture,
        aspect,
        sourceTimeUs,
    };
    sourceTimeUs_.store(sourceTimeUs);
}

void Engine::clearVideoSource() {
    std::lock_guard<std::mutex> lock(videoMutex_);
    releasePendingVideoLocked();
    pendingVideo_ = PendingVideo{};
}

void Engine::setSourceTimeMicros(int64_t micros) {
    sourceTimeUs_.store(micros);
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
}

void Engine::setDurationMicros(int64_t micros) {
    durationUs_.store(std::max<int64_t>(micros, 1));
}

void Engine::setPlaying(bool playing) {
    playing_.store(playing);
}

void Engine::setProjectAspect(float aspect) {
    if (aspect > 0.01f) {
        projectAspect_.store(aspect);
    }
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
    {
        std::lock_guard<std::mutex> lock(videoMutex_);
        if (!pendingVideo_.has_value()) return;
        pending = pendingVideo_;
        pendingVideo_.reset();
    }

    videoSource_.reset();
    lastRequestedSourceUs_ = -1;

    if (!pending.has_value() || pending->fd < 0 || pending->surfaceTexture == nullptr) {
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

void Engine::loop() {
    if (!egl_.init()) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "EGL init failed");
        return;
    }

    while (running_.load()) {
        applyPendingSurface();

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
            if (!compositorReady_) {
                std::this_thread::sleep_for(kFrameInterval);
                continue;
            }

            applyPendingVideo();
            if (videoSource_ != nullptr) {
                const int64_t target = sourceTimeUs_.load();
                if (target != lastRequestedSourceUs_) {
                    videoSource_->renderFrameAt(target);
                    lastRequestedSourceUs_ = target;
                }
                videoSource_->updateTexture();
            }

            const int64_t duration = std::max<int64_t>(durationUs_.load(), 1);
            const float playhead = static_cast<float>(playheadUs_.load()) /
                                   static_cast<float>(duration);
            const bool hasVideo = videoSource_ != nullptr && videoSource_->hasFrame();
            compositor_.render(
                egl_.width(),
                egl_.height(),
                playhead,
                projectAspect_.load(),
                playing_.load(),
                hasVideo ? videoSource_->texture() : 0,
                hasVideo ? videoSource_->transform() : nullptr,
                videoSource_ != nullptr ? videoSource_->aspect() : 0.f,
                hasVideo
            );
            egl_.swapBuffers();
            if (!loggedFirstFrame_) {
                loggedFirstFrame_ = true;
                __android_log_print(ANDROID_LOG_INFO, kTag, "first preview frame swapped");
            }
        }

        std::this_thread::sleep_for(kFrameInterval);
    }

    // Delete GL textures while the context is still current.
    if (surfaceReady_) {
        egl_.makeCurrent();
    }
    videoSource_.reset();
    compositor_.release();
    egl_.release();
}

}  // namespace ve
