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
    int64_t sourceDurationUs,
    double speed,
    ASurfaceTexture* surfaceTexture,
    float aspect,
    const LayerTransform& transform,
    bool overlay,
    int hdrKind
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
        clampedLayerTransform(transform),
        overlay,
        hdrKind,
        sourceDurationUs,
    });
    return true;
}

bool ExportSession::addTransition(
    int fromIndex,
    int toIndex,
    int64_t startUs,
    int64_t endUs,
    int kind
) {
    if (fromIndex < 0 || toIndex < 0 ||
        fromIndex >= static_cast<int>(clips_.size()) ||
        toIndex >= static_cast<int>(clips_.size()) ||
        endUs <= startUs) {
        return false;
    }
    transitions_.push_back(ExportTransition{fromIndex, toIndex, startUs, endUs, kind});
    return true;
}

bool ExportSession::activateClip(int index, bool secondLayer) {
    if (index < 0 || index >= static_cast<int>(clips_.size())) return false;
    std::unique_ptr<VideoSource>& source = secondLayer ? sourceB_ : sourceA_;
    int& active = secondLayer ? activeClipB_ : activeClipA_;
    if (active == index && source != nullptr) return true;

    source.reset();
    active = index;
    ExportClip& clip = clips_[static_cast<size_t>(index)];
    if (clip.fd < 0 || clip.surfaceTexture == nullptr) {
        active = -1;
        return false;
    }

    const int dupFd = dup(clip.fd);
    if (dupFd < 0) {
        active = -1;
        return false;
    }
    ASurfaceTexture* surfaceTexture = clip.surfaceTexture;
    clip.surfaceTexture = nullptr;

    auto next = std::make_unique<VideoSource>();
    if (!next->open(
            dupFd,
            clip.fdOffset,
            clip.fdLength,
            surfaceTexture,
            clip.aspect)) {
        source.reset();
        active = -1;
        return false;
    }
    source = std::move(next);
    return true;
}

void ExportSession::promoteSecondLayer() {
    if (sourceB_ == nullptr) return;
    sourceA_ = std::move(sourceB_);
    activeClipA_ = activeClipB_;
    activeClipB_ = -1;
}

bool ExportSession::renderSource(
    int index,
    int64_t timeUs,
    float opacity,
    CompositeLayer* out,
    bool allowHandles
) {
    std::unique_ptr<VideoSource>& source =
        index == activeClipA_ ? sourceA_ : sourceB_;
    if (source == nullptr) return false;
    const ExportClip& clip = clips_[static_cast<size_t>(index)];
    int64_t sourceUs = sourceUsAt(clip.timing, timeUs);
    if (allowHandles) {
        const int64_t offset = timeUs - clip.timing.startUs;
        const int64_t extended = clip.timing.sourceInUs +
            static_cast<int64_t>(static_cast<double>(offset) * clip.timing.speed);
        const int64_t end = std::max<int64_t>(clip.sourceDurationUs - 1, 0);
        sourceUs = std::min(std::max(extended, 0L), end);
    }
    if (source->renderFrameAt(sourceUs)) {
        for (int attempt = 0; attempt < kTexturePollAttempts; ++attempt) {
            if (source->updateTexture()) break;
            std::this_thread::sleep_for(kTexturePollInterval);
        }
    }
    if (!source->hasFrame()) return false;
    *out = CompositeLayer{
        source->texture(),
        source->transform(),
        source->aspect(),
        clip.transform,
        opacity,
        0,
        0.f,
        clip.hdrKind,
    };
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

    const ExportTransition* transition = nullptr;
    for (const auto& candidate : transitions_) {
        if (timeUs >= candidate.startUs && timeUs < candidate.endUs) {
            transition = &candidate;
            break;
        }
    }

    CompositeLayer layers[2];
    int layerCount = 0;
    const float playhead = static_cast<float>(timeUs) /
        static_cast<float>(durationUs_);

    if (transition != nullptr) {
        if (!inTransition_ ||
            activeClipA_ != transition->fromIndex ||
            activeClipB_ != transition->toIndex) {
            if (activeClipA_ != transition->fromIndex) {
                sourceA_.reset();
                activeClipA_ = -1;
            }
            if (!activateClip(transition->fromIndex, false)) {
                drawBlack();
                egl_.setPresentationTime(presentationTimeNs);
                egl_.swapBuffers();
                return true;
            }
            if (activeClipB_ != transition->toIndex) {
                sourceB_.reset();
                activeClipB_ = -1;
            }
            if (!activateClip(transition->toIndex, true)) {
                // Fall back to the outgoing clip alone.
                if (renderSource(
                        transition->fromIndex,
                        timeUs,
                        1.f,
                        &layers[layerCount],
                        true)) {
                    layerCount++;
                }
                inTransition_ = false;
            } else {
                inTransition_ = true;
            }
        }

        if (inTransition_) {
            const float progress = static_cast<float>(timeUs - transition->startUs) /
                static_cast<float>(transition->endUs - transition->startUs);
            float fromOpacity = 1.f;
            float toOpacity = progress;
            int effect = 0;
            // TransitionKind: CROSSFADE=0, DIP_TO_BLACK=1, DIP_TO_WHITE=2,
            // WIPE_LEFT=3, WIPE_RIGHT=4.
            if (transition->kind == 1 || transition->kind == 2) {
                if (progress < 0.5f) {
                    fromOpacity = 1.f - 2.f * progress;
                    toOpacity = 0.f;
                } else {
                    fromOpacity = 0.f;
                    toOpacity = 2.f * progress - 1.f;
                }
            } else if (transition->kind == 3 || transition->kind == 4 ||
                       transition->kind == 5 || transition->kind == 6) {
                fromOpacity = 1.f;
                toOpacity = 1.f;
                effect = transition->kind;
            }
            if (renderSource(
                    transition->fromIndex,
                    timeUs,
                    fromOpacity,
                    &layers[layerCount],
                    true)) {
                layerCount++;
            }
            if (renderSource(
                    transition->toIndex,
                    timeUs,
                    toOpacity,
                    &layers[layerCount],
                    true)) {
                layers[layerCount].effect = effect;
                layers[layerCount].effectProgress = progress;
                layerCount++;
            }
        }
    } else {
        if (inTransition_) {
            promoteSecondLayer();
            inTransition_ = false;
        }

        int baseActive = -1;
        int overlayActive = -1;
        for (int i = 0; i < static_cast<int>(clips_.size()); ++i) {
            const ExportClip& clip = clips_[static_cast<size_t>(i)];
            if (!clipActiveAt(clip.timing, timeUs)) continue;
            if (clip.overlay) {
                if (overlayActive < 0) overlayActive = i;
            } else if (baseActive < 0) {
                baseActive = i;
            }
        }

        if (baseActive >= 0) {
            if (baseActive != activeClipA_ || sourceA_ == nullptr) {
                sourceA_.reset();
                activeClipA_ = -1;
                activateClip(baseActive, false);
            }
        } else if (sourceA_ != nullptr) {
            sourceA_.reset();
            activeClipA_ = -1;
        }

        if (overlayActive >= 0) {
            if (overlayActive != activeClipB_ || sourceB_ == nullptr) {
                sourceB_.reset();
                activeClipB_ = -1;
                activateClip(overlayActive, true);
            }
        } else if (sourceB_ != nullptr) {
            sourceB_.reset();
            activeClipB_ = -1;
        }

        if (baseActive >= 0 &&
            renderSource(baseActive, timeUs, 1.f, &layers[layerCount])) {
            layerCount++;
        }
        if (overlayActive >= 0 &&
            renderSource(overlayActive, timeUs, 1.f, &layers[layerCount])) {
            layerCount++;
        }
    }

    if (layerCount > 0) {
        compositor_.renderLayers(
            width_,
            height_,
            playhead,
            projectAspect_,
            false,
            layers,
            layerCount,
            false,
            transition != nullptr && transition->kind == 2);
    } else {
        drawBlack();
    }

    if (hasSubtitle_) {
        compositor_.renderSubtitle(width_, height_, projectAspect_, subtitleTexture_);
    }

    egl_.setPresentationTime(presentationTimeNs);
    const bool swapped = egl_.swapBuffers();

    // MVP pacing: real-time. The encoder input surface is a BufferQueue and
    // can drop frames if we submit much faster than the hardware encoder can
    // consume. A backpressure-based renderer can remove this later.
    if (swapped && pacingEnabled_) {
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

bool ExportSession::setSubtitlePixels(const uint8_t* pixels, int width, int height) {
    if (!open_ || pixels == nullptr || width <= 0 || height <= 0) return false;
    if (!egl_.makeCurrent()) return false;

    if (subtitleTexture_ == 0) {
        glGenTextures(1, &subtitleTexture_);
        if (subtitleTexture_ == 0) return false;
    }
    glBindTexture(GL_TEXTURE_2D, subtitleTexture_);
    glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
    glTexImage2D(
        GL_TEXTURE_2D,
        0,
        GL_RGBA,
        width,
        height,
        0,
        GL_RGBA,
        GL_UNSIGNED_BYTE,
        pixels);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glBindTexture(GL_TEXTURE_2D, 0);
    hasSubtitle_ = true;
    return true;
}

void ExportSession::clearSubtitle() {
    hasSubtitle_ = false;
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
    sourceA_.reset();
    sourceB_.reset();
    activeClipA_ = -1;
    activeClipB_ = -1;
    inTransition_ = false;
    transitions_.clear();
    releaseClips();
    if (subtitleTexture_ != 0) {
        glDeleteTextures(1, &subtitleTexture_);
        subtitleTexture_ = 0;
    }
    hasSubtitle_ = false;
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
