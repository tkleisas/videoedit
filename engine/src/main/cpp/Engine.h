#pragma once

#include <android/native_window.h>

#include <atomic>
#include <cstdint>
#include <mutex>
#include <thread>

#include "EglCore.h"
#include "GlCompositor.h"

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
    void setPlayheadMicros(int64_t micros);
    void setDurationMicros(int64_t micros);
    void setPlaying(bool playing);
    void setProjectAspect(float aspect);

private:
    void loop();
    void applyPendingSurface();

    std::thread thread_;
    std::atomic<bool> running_{true};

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
    bool surfaceReady_ = false;
    ANativeWindow* currentWindow_ = nullptr;
};

}  // namespace ve
