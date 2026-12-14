#include "VideoSource.h"

#include <GLES2/gl2ext.h>
#include <android/log.h>
#include <media/NdkMediaFormat.h>
#include <unistd.h>

#include <algorithm>
#include <chrono>
#include <cstring>

#include "core/FrameSelectionPolicy.h"
#include "core/SeekPolicy.h"
#include "core/TextureRotation.h"

namespace ve {

namespace {
constexpr const char* kTag = "VideoEditSource";

int64_t nowUs() {
    return std::chrono::duration_cast<std::chrono::microseconds>(
               std::chrono::steady_clock::now().time_since_epoch())
        .count();
}

bool isVideoMime(const char* mime) {
    return mime != nullptr && std::strncmp(mime, "video/", 6) == 0;
}
}  // namespace

VideoSource::~VideoSource() {
    release();
}

void VideoSource::release() {
    if (codec_ != nullptr) {
        AMediaCodec_stop(codec_);
        AMediaCodec_delete(codec_);
        codec_ = nullptr;
    }
    if (extractor_ != nullptr) {
        AMediaExtractor_delete(extractor_);
        extractor_ = nullptr;
    }
    if (outputWindow_ != nullptr) {
        ANativeWindow_release(outputWindow_);
        outputWindow_ = nullptr;
    }
    if (surfaceTexture_ != nullptr) {
        if (attached_) {
            ASurfaceTexture_detachFromGLContext(surfaceTexture_);
            attached_ = false;
        }
        if (ownsSurfaceTexture_) {
            ASurfaceTexture_release(surfaceTexture_);
        }
        surfaceTexture_ = nullptr;
        ownsSurfaceTexture_ = true;
    }
    if (texture_ != 0) {
        glDeleteTextures(1, &texture_);
        texture_ = 0;
    }
    if (fd_ >= 0) {
        close(fd_);
        fd_ = -1;
    }
    hasFrame_ = false;
    textureUpdatePending_ = false;
    inputEos_ = false;
    outputEos_ = false;
    lastRenderedUs_ = -1;
    lastTargetUs_ = -1;
    textureTimestampNs_ = 0;
    rotation_ = 0;
    loggedFirstFrame_ = false;
}

bool VideoSource::open(
    int fd,
    int64_t offset,
    int64_t length,
    ASurfaceTexture* surfaceTexture,
    float requestedAspect,
    bool takeSurfaceTextureOwnership
) {
    release();
    ownsSurfaceTexture_ = takeSurfaceTextureOwnership;
    if (fd < 0 || surfaceTexture == nullptr) {
        if (fd >= 0) close(fd);
        if (surfaceTexture != nullptr && ownsSurfaceTexture_) {
            ASurfaceTexture_release(surfaceTexture);
        }
        return false;
    }

    fd_ = fd;
    surfaceTexture_ = surfaceTexture;
    displayAspect_ = requestedAspect;

    extractor_ = AMediaExtractor_new();
    if (extractor_ == nullptr) {
        release();
        return false;
    }
    if (AMediaExtractor_setDataSourceFd(extractor_, fd_, offset, length) != AMEDIA_OK) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "setDataSourceFd failed");
        release();
        return false;
    }

    AMediaFormat* videoFormat = nullptr;
    std::string mime;
    int32_t width = 0;
    int32_t height = 0;
    int32_t rotation = 0;
    const size_t trackCount = AMediaExtractor_getTrackCount(extractor_);
    for (size_t i = 0; i < trackCount; ++i) {
        AMediaFormat* format = AMediaExtractor_getTrackFormat(extractor_, i);
        if (format == nullptr) continue;
        const char* formatMime = nullptr;
        if (AMediaFormat_getString(format, AMEDIAFORMAT_KEY_MIME, &formatMime) &&
            isVideoMime(formatMime)) {
            AMediaExtractor_selectTrack(extractor_, i);
            videoFormat = format;
            mime = formatMime;
            AMediaFormat_getInt32(format, AMEDIAFORMAT_KEY_WIDTH, &width);
            AMediaFormat_getInt32(format, AMEDIAFORMAT_KEY_HEIGHT, &height);
            AMediaFormat_getInt32(format, AMEDIAFORMAT_KEY_ROTATION, &rotation);
            break;
        }
        AMediaFormat_delete(format);
    }
    if (videoFormat == nullptr) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "no video track");
        release();
        return false;
    }

    rotation_ = normalizedRotation(rotation);
    if (width > 0 && height > 0) {
        displayAspect_ = rotatedDisplayAspect(width, height, rotation_);
    }

    outputWindow_ = ASurfaceTexture_acquireANativeWindow(surfaceTexture_);
    if (outputWindow_ == nullptr) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "acquireANativeWindow failed");
        AMediaFormat_delete(videoFormat);
        release();
        return false;
    }

    codec_ = AMediaCodec_createDecoderByType(mime.c_str());
    if (codec_ == nullptr) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "decoder creation failed for %s", mime.c_str());
        AMediaFormat_delete(videoFormat);
        release();
        return false;
    }
    if (AMediaCodec_configure(codec_, videoFormat, outputWindow_, nullptr, 0) != AMEDIA_OK) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "decoder configure failed");
        AMediaFormat_delete(videoFormat);
        release();
        return false;
    }
    AMediaFormat_delete(videoFormat);

    if (AMediaCodec_start(codec_) != AMEDIA_OK) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "decoder start failed");
        release();
        return false;
    }

    glGenTextures(1, &texture_);
    if (texture_ == 0) {
        release();
        return false;
    }
    glBindTexture(GL_TEXTURE_EXTERNAL_OES, texture_);
    glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glBindTexture(GL_TEXTURE_EXTERNAL_OES, 0);

    // SurfaceTexture may have been created on the UI thread without a current
    // context; attach it to this render thread's context.
    ASurfaceTexture_detachFromGLContext(surfaceTexture_);
    if (ASurfaceTexture_attachToGLContext(surfaceTexture_, texture_) != 0) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "attachToGLContext failed");
        release();
        return false;
    }
    attached_ = true;

    if (!seekTo(0)) {
        release();
        return false;
    }
    __android_log_print(
        ANDROID_LOG_INFO,
        kTag,
        "decoder ready %s %dx%d rotation=%d",
        mime.c_str(),
        width,
        height,
        rotation);
    return true;
}

bool VideoSource::seekTo(int64_t us) {
    if (extractor_ == nullptr || codec_ == nullptr) return false;
    if (AMediaExtractor_seekTo(extractor_, us, AMEDIAEXTRACTOR_SEEK_PREVIOUS_SYNC) != AMEDIA_OK) {
        return false;
    }
    AMediaCodec_flush(codec_);
    inputEos_ = false;
    outputEos_ = false;
    lastRenderedUs_ = -1;
    return true;
}

bool VideoSource::feedInput() {
    if (codec_ == nullptr || extractor_ == nullptr || inputEos_) return false;

    const ssize_t index = AMediaCodec_dequeueInputBuffer(codec_, 0);
    if (index < 0) return false;

    size_t capacity = 0;
    uint8_t* buffer = AMediaCodec_getInputBuffer(codec_, static_cast<size_t>(index), &capacity);
    if (buffer == nullptr) {
        AMediaCodec_queueInputBuffer(codec_, static_cast<size_t>(index), 0, 0, 0, 0);
        return false;
    }

    const ssize_t sampleSize = AMediaExtractor_readSampleData(extractor_, buffer, capacity);
    if (sampleSize < 0) {
        AMediaCodec_queueInputBuffer(
            codec_,
            static_cast<size_t>(index),
            0,
            0,
            0,
            AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM);
        inputEos_ = true;
        return false;
    }

    const int64_t ptsUs = AMediaExtractor_getSampleTime(extractor_);
    if (ptsUs < 0) {
        AMediaCodec_queueInputBuffer(
            codec_,
            static_cast<size_t>(index),
            0,
            0,
            0,
            AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM);
        inputEos_ = true;
        return false;
    }
    AMediaCodec_queueInputBuffer(
        codec_,
        static_cast<size_t>(index),
        0,
        static_cast<size_t>(sampleSize),
        ptsUs,
        0);
    AMediaExtractor_advance(extractor_);
    return true;
}

bool VideoSource::renderFrameAt(int64_t targetUs) {
    if (codec_ == nullptr || surfaceTexture_ == nullptr) return false;
    if (hasFrame_ && targetUs == lastTargetUs_) return true;
    // Higher output fps than the source: the current texture is already the
    // frame at/after this target, so reuse it instead of waiting for the next
    // source frame. Only move forward; backward seeks still use the seek path.
    if (hasFrame_ && targetUs > lastTargetUs_ && targetUs <= lastRenderedUs_) {
        lastTargetUs_ = targetUs;
        return true;
    }

    const SeekDecision decision = decideSeek(targetUs, lastRenderedUs_);
    if (decision.seek && !seekTo(decision.prerollUs)) {
        return false;
    }

    FrameSelectionPolicy selection;
    ssize_t heldPrerollIndex = -1;
    const auto releaseHeldPreroll = [this, &heldPrerollIndex](bool render) {
        if (heldPrerollIndex < 0) return;
        AMediaCodec_releaseOutputBuffer(codec_, static_cast<size_t>(heldPrerollIndex), render);
        heldPrerollIndex = -1;
    };
    const auto presented = [this, targetUs](int64_t presentationTimeUs) {
        lastRenderedUs_ = presentationTimeUs;
        lastTargetUs_ = targetUs;
        textureUpdatePending_ = true;
        // The producer may publish the frame asynchronously. The render loop
        // polls updateTexture() only until this frame lands.
        return true;
    };

    const int64_t deadlineUs = nowUs() + 2'000'000;
    while (nowUs() < deadlineUs) {
        for (int i = 0; i < 8; ++i) {
            if (!feedInput()) break;
        }

        AMediaCodecBufferInfo info{};
        const ssize_t outIndex = AMediaCodec_dequeueOutputBuffer(codec_, &info, 10'000);
        if (outIndex == AMEDIACODEC_INFO_OUTPUT_FORMAT_CHANGED) {
            continue;
        }
        if (outIndex == AMEDIACODEC_INFO_OUTPUT_BUFFERS_CHANGED) {
            continue;
        }
        if (outIndex == AMEDIACODEC_INFO_TRY_AGAIN_LATER) {
            if (inputEos_ && outputEos_) break;
            continue;
        }
        if (outIndex < 0) continue;

        if ((info.flags & AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM) != 0) {
            outputEos_ = true;
            AMediaCodec_releaseOutputBuffer(codec_, static_cast<size_t>(outIndex), false);
            const OutputFrameDecision eos = selection.endOfStream();
            if (eos.action == OutputFrameAction::kPresentPreroll && heldPrerollIndex >= 0) {
                releaseHeldPreroll(true);
                return presented(eos.presentationTimeUs);
            }
            break;
        }
        if (info.size == 0) {
            AMediaCodec_releaseOutputBuffer(codec_, static_cast<size_t>(outIndex), false);
            continue;
        }

        const OutputFrameDecision frame =
            selection.decodedFrame(targetUs, info.presentationTimeUs);
        if (frame.releaseHeldPreroll) {
            releaseHeldPreroll(false);
        }
        switch (frame.action) {
            case OutputFrameAction::kHoldPreroll:
                heldPrerollIndex = outIndex;
                break;
            case OutputFrameAction::kPresentTarget:
                AMediaCodec_releaseOutputBuffer(codec_, static_cast<size_t>(outIndex), true);
                return presented(frame.presentationTimeUs);
            case OutputFrameAction::kDiscard:
                AMediaCodec_releaseOutputBuffer(codec_, static_cast<size_t>(outIndex), false);
                break;
            case OutputFrameAction::kNone:
            case OutputFrameAction::kPresentPreroll:
                AMediaCodec_releaseOutputBuffer(codec_, static_cast<size_t>(outIndex), false);
                break;
        }
    }

    const OutputFrameDecision finalFrame = selection.endOfStream();
    if (finalFrame.action == OutputFrameAction::kPresentPreroll && heldPrerollIndex >= 0) {
        releaseHeldPreroll(true);
        return presented(finalFrame.presentationTimeUs);
    }
    releaseHeldPreroll(false);
    return false;
}

bool VideoSource::updateTexture() {
    if (surfaceTexture_ == nullptr || !textureUpdatePending_) return false;
    if (ASurfaceTexture_updateTexImage(surfaceTexture_) != 0) return false;

    const int64_t timestampNs = ASurfaceTexture_getTimestamp(surfaceTexture_);
    if (hasFrame_ && timestampNs != 0 && timestampNs == textureTimestampNs_) {
        return false;
    }
    textureTimestampNs_ = timestampNs;
    ASurfaceTexture_getTransformMatrix(surfaceTexture_, transform_);
    applyTextureRotation(transform_, rotation_);
    hasFrame_ = true;
    textureUpdatePending_ = false;
    if (!loggedFirstFrame_) {
        loggedFirstFrame_ = true;
        __android_log_print(
            ANDROID_LOG_INFO,
            kTag,
            "first decoded frame at %lld us",
            static_cast<long long>(lastRenderedUs_));
    }
    return true;
}

}  // namespace ve
