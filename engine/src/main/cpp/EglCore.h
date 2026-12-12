#pragma once

#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <android/native_window.h>

#include <cstdint>

namespace ve {

/**
 * Owns the EGL display, context and window surface. All calls must happen on
 * the engine render thread, except construction/destruction.
 */
class EglCore {
public:
    EglCore() = default;
    ~EglCore();

    EglCore(const EglCore&) = delete;
    EglCore& operator=(const EglCore&) = delete;

    bool init();
    bool createWindowSurface(ANativeWindow* window);
    void destroySurface();
    bool makeCurrent();
    bool swapBuffers();
    bool setPresentationTime(int64_t nanoseconds);
    void setSwapInterval(int interval);
    void release();

    bool hasSurface() const { return surface_ != EGL_NO_SURFACE; }
    int width() const { return width_; }
    int height() const { return height_; }

private:
    EGLDisplay display_ = EGL_NO_DISPLAY;
    EGLContext context_ = EGL_NO_CONTEXT;
    EGLSurface surface_ = EGL_NO_SURFACE;
    EGLConfig config_ = nullptr;
    int width_ = 0;
    int height_ = 0;
};

}  // namespace ve
