#pragma once

#include <GLES3/gl3.h>

#include "core/LayerTransform.h"

namespace ve {

struct CompositeLayer {
    GLuint texture = 0;
    const float* textureTransform = nullptr;
    float sourceAspect = 16.f / 9.f;
    LayerTransform transform;
    float opacity = 1.f;
    // 0 none, 3 wipe-left, 4 wipe-right, 5 slide-left, 6 slide-right
    // (TransitionKind ordinals).
    int effect = 0;
    float effectProgress = 0.f;
    // HdrKind ordinals: 0 SDR, 1 PQ, 2 HLG, 3 BT2020.
    int hdrKind = 0;
};

/**
 * Composites the current frame inside the project canvas. The test pattern is
 * shown until a decoded video texture is available; the video path uses the
 * SurfaceTexture transform and preserves source aspect by fitting the quad
 * inside the canvas. Up to two layers are blended for transitions.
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

    /** Multi-layer path used by transitions. Layers are drawn bottom-to-top. */
    void renderLayers(
        int width,
        int height,
        float playhead,
        float projectAspect,
        bool playing,
        const CompositeLayer* layers,
        int layerCount,
        bool showPattern,
        bool whiteBackground = false);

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
    GLint uOpacity_ = -1;
    GLint uEffect_ = -1;
    GLint uEffectProgress_ = -1;
    GLint uHdrKind_ = -1;
    GLint uSubtitleTexture_ = -1;
    GLint uPatternVertexTransform_ = -1;
    GLint uVideoVertexTransform_ = -1;
    GLint uSubtitleVertexTransform_ = -1;
};

}  // namespace ve
