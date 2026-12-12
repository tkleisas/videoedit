#include "ExportSession.h"

#include <GLES3/gl3.h>
#include <android/log.h>
#include <unistd.h>

#include <algorithm>
#include <chrono>
#include <thread>

namespace ve {

namespace {
constexpr const char* kTag = "VideoEditExport";
constexpr int kTexturePollAttempts = 50;
constexpr auto kTexturePollInterval = std::chrono::milliseconds(2);
}  // namespace

ExportSession::~ExportSession() {
    close();
}

bool ExportSession::open(
    ANativeWindow* window,
    int width,
    int height,
    float projectAspect,
    int64_t durationUs
) {
    close();
    if (window == nullptr || width <= 0 || height <= 0) return false;

    window_ = window;
    width_ = width;
    height_ = height;
    projectAspect_ = projectAspect > 0.01f ? projectAspect : 16.f / 9.f;
    durationUs_ = std::max<int64_t>(durationUs, 1);

    if (!egl_.init()) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "EGL init failed");
        close();
        return false;
    }
    if (!egl_.createWindowSurface(window_)) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "EGL surface failed");
        close();
        return false;
    }
    egl_.setSwapInterval(0);
    if (!compositor_.init()) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "compositor init failed");
        close();
        return false;
    }
    open_ = true;
    __android_log_print(ANDROID_LOG_INFO, kTag, "export surface %dx%d", width, height);
    return true;
}

bool ExportSession::addClip(
    int fd,
    int64_t fdOffset,
    int64_t fdLength,
    int64_t timelineStartUs,
    int64_t sourceInUs,
    int64_t sourceOutUs,
    double speed,
    ASurfaceTexture* surfaceTexture,
    float aspect
) {
    if (fd < 0 || sourceOutUs <= sourceInUs || speed <= 0.0) {
        if (fd >= 0) ::close(fd);
        if (surfaceTexture != nullptr) ASurfaceTexture_release(surfaceTexture);
        return false;
    }
    clips_.push_back(ExportClip{
        ExportClipTiming{timelineStartUs, sourceInUs, sourceOutUs, speed},
        fd,
        fdOffset,
        fdLength,
        surfaceTexture,
        aspect > 0.01f ? aspect : 16.f / 9.f,
    });
    return true;
}

bool ExportSession::activateClip(int index) {
    if (index < 0 || index >= static_cast<int>(clips_.size())) return false;
    if (activeClip_ == index && source_ != nullptr) return true;

    source_.reset();
    activeClip_ = index;
    ExportClip& clip = clips_[static_cast<size_t>(index)];
    if (clip.fd < 0 || clip.surfaceTexture == nullptr) {
        activeClip_ = -1;
        return false;
    }

    const int dupFd = dup(clip.fd);
    if (dupFd < 0) {
        activeClip_ = -1;
        return false;
    }
    ASurfaceTexture* surfaceTexture = clip.surfaceTexture;
    clip.surfaceTexture = nullptr;

    auto source = std::make_unique<VideoSource>();
    if (!source->open(
            dupFd,
            clip.fdOffset,
            clip.fdLength,
            surfaceTexture,
            clip.aspect)) {
        source_.reset();
        activeClip_ = -1;
        return false;
    }
    source_ = std::move(source);
    return true;
}

void ExportSession::drawBlack() {
    if (!open_) return;
    glViewport(0, 0, width_, height_);
    glClearColor(0.f, 0.f, 0.f, 1.f);
    glClear(GL_COLOR_BUFFER_BIT);
}

bool ExportSession::renderFrame(int64_t timeUs, int64_t presentationTimeNs) {
    if (!open_ || !egl_.makeCurrent()) return false;

    int active = -1;
    for (int i = 0; i < static_cast<int>(clips_.size()); ++i) {
        if (clipActiveAt(clips_[static_cast<size_t>(i)].timing, timeUs)) {
            active = i;
            break;
        }
    }

    if (active < 0) {
        if (source_ != nullptr) {
            source_.reset();
            activeClip_ = -1;
        }
        drawBlack();
    } else {
        if (active != activeClip_) {
            if (!activateClip(active)) {
                drawBlack();
                egl_.setPresentationTime(presentationTimeNs);
                return egl_.swapBuffers();
            }
        }

        bool rendered = false;
        if (source_ != nullptr) {
            const ExportClip& clip = clips_[static_cast<size_t>(active)];
            const int64_t sourceUs = sourceUsAt(clip.timing, timeUs);
            if (source_->renderFrameAt(sourceUs)) {
                for (int attempt = 0; attempt < kTexturePollAttempts; ++attempt) {
                    if (source_->updateTexture()) {
                        rendered = source_->hasFrame();
                        break;
                    }
                    std::this_thread::sleep_for(kTexturePollInterval);
                }
            }
            if (rendered) {
                const float playhead = static_cast<float>(timeUs) /
                    static_cast<float>(durationUs_);
                compositor_.render(
                    width_,
                    height_,
                    playhead,
                    projectAspect_,
                    false,
                    source_->texture(),
                    source_->transform(),
                    source_->aspect(),
                    true);
            }
        }
        if (!rendered) {
            drawBlack();
        }
    }

    egl_.setPresentationTime(presentationTimeNs);
    const bool swapped = egl_.swapBuffers();

    // MVP pacing: real-time. The encoder input surface is a BufferQueue and
    // can drop frames if we submit much faster than the hardware encoder can
    // consume. A backpressure-based renderer can remove this later.
    if (swapped) {
        const auto now = std::chrono::steady_clock::now();
        if (!paceStarted_) {
            paceStarted_ = true;
            paceStart_ = now;
        }
        const auto target = paceStart_ + std::chrono::microseconds(presentationTimeNs / 1'000);
        if (target > now) {
            std::this_thread::sleep_until(target);
        }
    }
    return swapped;
}

void ExportSession::releaseClips() {
    for (ExportClip& clip : clips_) {
        if (clip.surfaceTexture != nullptr) {
            ASurfaceTexture_release(clip.surfaceTexture);
            clip.surfaceTexture = nullptr;
        }
        if (clip.fd >= 0) {
            ::close(clip.fd);
            clip.fd = -1;
        }
    }
    clips_.clear();
}

void ExportSession::close() {
    if (open_) {
        egl_.makeCurrent();
    }
    source_.reset();
    activeClip_ = -1;
    releaseClips();
    compositor_.release();
    egl_.release();
    if (window_ != nullptr) {
        ANativeWindow_release(window_);
        window_ = nullptr;
    }
    open_ = false;
    paceStarted_ = false;
}

}  // namespace ve
