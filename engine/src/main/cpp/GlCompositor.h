#pragma once

#include <GLES3/gl3.h>

#include "core/LayerTransform.h"

namespace ve {

/**
 * Composites the current frame inside the project canvas. The test pattern is
 * shown until a decoded video texture is available; the video path uses the
 * SurfaceTexture transform and preserves source aspect by fitting the quad
 * inside the canvas.
 */
class GlCompositor {
public:
    GlCompositor() = default;
    ~GlCompositor();

    GlCompositor(const GlCompositor&) = delete;
    GlCompositor& operator=(const GlCompositor&) = delete;

    bool init();
    void release();
    void render(
        int width,
        int height,
        float playhead,
        float projectAspect,
        bool playing,
        GLuint videoTexture,
        const float* videoTransform,
        float videoAspect,
        bool hasVideo,
        const LayerTransform& layerTransform);

    /** Composite a full-canvas RGBA subtitle texture with alpha blending. */
    void renderSubtitle(int width, int height, float projectAspect, GLuint texture);

private:
    GLuint patternProgram_ = 0;
    GLuint videoProgram_ = 0;
    GLuint subtitleProgram_ = 0;
    GLuint vao_ = 0;
    GLint uPlayhead_ = -1;
    GLint uAspect_ = -1;
    GLint uPlaying_ = -1;
    GLint uTexture_ = -1;
    GLint uTransform_ = -1;
    GLint uSubtitleTexture_ = -1;
    GLint uPatternVertexTransform_ = -1;
    GLint uVideoVertexTransform_ = -1;
    GLint uSubtitleVertexTransform_ = -1;
};

}  // namespace ve
