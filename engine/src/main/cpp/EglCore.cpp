#define EGL_EGLEXT_PROTOTYPES
#include "EglCore.h"

#include <android/log.h>

namespace ve {

namespace {
constexpr const char* kTag = "VideoEditEgl";

void logEglError(const char* where) {
    const EGLint error = eglGetError();
    __android_log_print(ANDROID_LOG_ERROR, kTag, "%s failed: 0x%x", where, error);
}
}  // namespace

EglCore::~EglCore() {
    release();
}

bool EglCore::init() {
    display_ = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (display_ == EGL_NO_DISPLAY) {
        logEglError("eglGetDisplay");
        return false;
    }
    if (eglInitialize(display_, nullptr, nullptr) != EGL_TRUE) {
        logEglError("eglInitialize");
        display_ = EGL_NO_DISPLAY;
        return false;
    }

    const EGLint configAttribs[] = {
        EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
        EGL_SURFACE_TYPE, EGL_WINDOW_BIT,
        EGL_RED_SIZE, 8,
        EGL_GREEN_SIZE, 8,
        EGL_BLUE_SIZE, 8,
        EGL_ALPHA_SIZE, 8,
        EGL_DEPTH_SIZE, 0,
        EGL_STENCIL_SIZE, 0,
        EGL_NONE,
    };
    EGLint numConfigs = 0;
    if (eglChooseConfig(display_, configAttribs, &config_, 1, &numConfigs) != EGL_TRUE ||
        numConfigs < 1) {
        logEglError("eglChooseConfig");
        release();
        return false;
    }

    const EGLint contextAttribs[] = {
        EGL_CONTEXT_CLIENT_VERSION, 3,
        EGL_NONE,
    };
    context_ = eglCreateContext(display_, config_, EGL_NO_CONTEXT, contextAttribs);
    if (context_ == EGL_NO_CONTEXT) {
        logEglError("eglCreateContext");
        release();
        return false;
    }
    return true;
}

bool EglCore::createWindowSurface(ANativeWindow* window) {
    if (display_ == EGL_NO_DISPLAY || context_ == EGL_NO_CONTEXT || window == nullptr) {
        return false;
    }
    destroySurface();

    EGLint nativeFormat = 0;
    eglGetConfigAttrib(display_, config_, EGL_NATIVE_VISUAL_ID, &nativeFormat);
    ANativeWindow_setBuffersGeometry(window, 0, 0, nativeFormat);

    surface_ = eglCreateWindowSurface(display_, config_, window, nullptr);
    if (surface_ == EGL_NO_SURFACE) {
        logEglError("eglCreateWindowSurface");
        return false;
    }
    if (!makeCurrent()) {
        destroySurface();
        return false;
    }
    eglQuerySurface(display_, surface_, EGL_WIDTH, &width_);
    eglQuerySurface(display_, surface_, EGL_HEIGHT, &height_);
    eglSwapInterval(display_, 1);
    return true;
}

void EglCore::destroySurface() {
    if (display_ != EGL_NO_DISPLAY) {
        eglMakeCurrent(display_, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        if (surface_ != EGL_NO_SURFACE) {
            eglDestroySurface(display_, surface_);
        }
    }
    surface_ = EGL_NO_SURFACE;
    width_ = 0;
    height_ = 0;
}

bool EglCore::makeCurrent() {
    if (display_ == EGL_NO_DISPLAY || surface_ == EGL_NO_SURFACE ||
        context_ == EGL_NO_CONTEXT) {
        return false;
    }
    if (eglMakeCurrent(display_, surface_, surface_, context_) != EGL_TRUE) {
        logEglError("eglMakeCurrent");
        return false;
    }
    return true;
}

bool EglCore::swapBuffers() {
    if (display_ == EGL_NO_DISPLAY || surface_ == EGL_NO_SURFACE) {
        return false;
    }
    if (eglSwapBuffers(display_, surface_) != EGL_TRUE) {
        logEglError("eglSwapBuffers");
        return false;
    }
    return true;
}

bool EglCore::setPresentationTime(int64_t nanoseconds) {
    if (display_ == EGL_NO_DISPLAY || surface_ == EGL_NO_SURFACE) {
        return false;
    }
    return eglPresentationTimeANDROID(display_, surface_, nanoseconds) == EGL_TRUE;
}

void EglCore::setSwapInterval(int interval) {
    if (display_ == EGL_NO_DISPLAY || surface_ == EGL_NO_SURFACE) return;
    eglSwapInterval(display_, interval);
}

void EglCore::release() {
    if (display_ != EGL_NO_DISPLAY) {
        destroySurface();
        if (context_ != EGL_NO_CONTEXT) {
            eglDestroyContext(display_, context_);
            context_ = EGL_NO_CONTEXT;
        }
        eglTerminate(display_);
        display_ = EGL_NO_DISPLAY;
    }
    config_ = nullptr;
}

}  // namespace ve
