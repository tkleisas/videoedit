#pragma once

#include <android/native_window.h>
#include <android/surface_texture.h>

#include <chrono>
#include <cstdint>
#include <memory>
#include <vector>

#include "EglCore.h"
#include "GlCompositor.h"
#include "VideoSource.h"
#include "core/ExportTimeline.h"

namespace ve {

/**
 * Offline renderer for a video-only MP4. Kotlin owns the MediaCodec encoder and
 * feeds presentation timestamps; this session owns its own EGL context and
 * renders into the encoder's input surface. All methods must run on one thread.
 */
class ExportSession {
public:
    ExportSession() = default;
    ~ExportSession();

    ExportSession(const ExportSession&) = delete;
    ExportSession& operator=(const ExportSession&) = delete;

    bool open(
        ANativeWindow* window,
        int width,
        int height,
        float projectAspect,
        int64_t durationUs);

    /** Takes ownership of fd and the persistent ASurfaceTexture reference. */
    bool addClip(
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
        int hdrKind);

    bool addTransition(
        int fromIndex,
        int toIndex,
        int64_t startUs,
        int64_t endUs,
        int kind);

    bool renderFrame(int64_t timeUs, int64_t presentationTimeNs);
    /** GIF/offscreen capture renders as fast as the decoder allows. */
    void setPacingEnabled(bool enabled) { pacingEnabled_ = enabled; }
    bool setSubtitlePixels(const uint8_t* pixels, int width, int height);
    void clearSubtitle();
    void close();

private:
    struct ExportClip {
        ExportClipTiming timing;
        int fd = -1;
        int64_t fdOffset = 0;
        int64_t fdLength = 0;
        ASurfaceTexture* surfaceTexture = nullptr;
        float aspect = 16.f / 9.f;
        LayerTransform transform;
        bool overlay = false;
        int hdrKind = 0;
        int64_t sourceDurationUs = 0;
    };

    struct ExportTransition {
        int fromIndex = -1;
        int toIndex = -1;
        int64_t startUs = 0;
        int64_t endUs = 0;
        int kind = 0;
    };

    bool activateClip(int index, bool secondLayer);
    void promoteSecondLayer();
    bool renderSource(
        int index,
        int64_t timeUs,
        float opacity,
        CompositeLayer* out,
        bool allowHandles = false);
    void drawBlack();
    void releaseClips();

    ANativeWindow* window_ = nullptr;
    EglCore egl_;
    GlCompositor compositor_;
    bool open_ = false;
    int width_ = 0;
    int height_ = 0;
    float projectAspect_ = 16.f / 9.f;
    int64_t durationUs_ = 1;
    std::vector<ExportClip> clips_;
    std::vector<ExportTransition> transitions_;
    std::unique_ptr<VideoSource> sourceA_;
    std::unique_ptr<VideoSource> sourceB_;
    int activeClipA_ = -1;
    int activeClipB_ = -1;
    bool inTransition_ = false;
    GLuint subtitleTexture_ = 0;
    bool hasSubtitle_ = false;
    bool paceStarted_ = false;
    bool pacingEnabled_ = true;
    std::chrono::steady_clock::time_point paceStart_{};
};

}  // namespace ve
