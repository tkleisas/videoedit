#pragma once

#include <android/surface_texture.h>
#include <media/NdkMediaCodec.h>
#include <media/NdkMediaExtractor.h>

#include <GLES3/gl3.h>

#include <cstdint>
#include <string>

namespace ve {

/**
 * A single hardware video decoder writing into a SurfaceTexture-backed
 * external GL texture. Frame-accurate scrub: seek to the previous sync frame,
 * decode forward, and render the first frame at or after the requested time.
 *
 * Owned and used only by the engine render thread while its EGL context is
 * current. Takes ownership of the fd. SurfaceTexture ownership is explicit so
 * export clips can retain and reuse their texture across decoder activations.
 */
class VideoSource {
public:
    VideoSource() = default;
    ~VideoSource();

    VideoSource(const VideoSource&) = delete;
    VideoSource& operator=(const VideoSource&) = delete;

    bool open(
        int fd,
        int64_t offset,
        int64_t length,
        ASurfaceTexture* surfaceTexture,
        float requestedAspect,
        bool takeSurfaceTextureOwnership = true);

    /** Decode and present the frame covering (or following) targetUs. */
    bool renderFrameAt(int64_t targetUs);

    /** Pull a pending producer frame into the GL texture (render thread). */
    bool updateTexture();

    bool textureUpdatePending() const { return textureUpdatePending_; }

    GLuint texture() const { return texture_; }
    bool hasFrame() const { return hasFrame_; }
    float aspect() const { return displayAspect_ > 0.01f ? displayAspect_ : 16.f / 9.f; }
    const float* transform() const { return transform_; }

private:
    bool seekTo(int64_t us);
    bool feedInput();
    void release();

    int fd_ = -1;
    AMediaExtractor* extractor_ = nullptr;
    AMediaCodec* codec_ = nullptr;
    ANativeWindow* outputWindow_ = nullptr;
    ASurfaceTexture* surfaceTexture_ = nullptr;
    bool ownsSurfaceTexture_ = true;
    bool attached_ = false;
    GLuint texture_ = 0;
    bool hasFrame_ = false;
    bool textureUpdatePending_ = false;
    bool loggedFirstFrame_ = false;
    bool inputEos_ = false;
    bool outputEos_ = false;
    int64_t lastRenderedUs_ = -1;
    int64_t lastTargetUs_ = -1;
    int64_t textureTimestampNs_ = 0;
    int rotation_ = 0;
    float displayAspect_ = 0.f;
    float transform_[16] = {
        1.f, 0.f, 0.f, 0.f,
        0.f, 1.f, 0.f, 0.f,
        0.f, 0.f, 1.f, 0.f,
        0.f, 0.f, 0.f, 1.f,
    };
};

}  // namespace ve
