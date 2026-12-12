#include "Engine.h"

#include <android/log.h>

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
    } else {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "Could not create EGL window surface");
        ANativeWindow_release(next);
    }
}

void Engine::loop() {
    if (!egl_.init()) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "EGL init failed");
        return;
    }
    compositorReady_ = compositor_.init();
    if (!compositorReady_) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "Compositor init failed");
        egl_.release();
        return;
    }

    while (running_.load()) {
        applyPendingSurface();

        if (surfaceReady_ && egl_.makeCurrent()) {
            const int64_t duration = std::max<int64_t>(durationUs_.load(), 1);
            const float playhead = static_cast<float>(playheadUs_.load()) /
                                   static_cast<float>(duration);
            compositor_.render(
                egl_.width(),
                egl_.height(),
                playhead,
                projectAspect_.load(),
                playing_.load()
            );
            egl_.swapBuffers();
        }

        std::this_thread::sleep_for(kFrameInterval);
    }

    compositor_.release();
    egl_.release();
}

}  // namespace ve
