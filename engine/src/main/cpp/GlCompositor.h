#pragma once

#include <GLES3/gl3.h>

namespace ve {

/**
 * Placeholder compositor. It currently renders the project canvas, safe area
 * grid and playhead. The video decode/texture path plugs in here next: one
 * external OES texture per active clip, composited in track order.
 */
class GlCompositor {
public:
    GlCompositor() = default;
    ~GlCompositor();

    GlCompositor(const GlCompositor&) = delete;
    GlCompositor& operator=(const GlCompositor&) = delete;

    bool init();
    void release();
    void render(int width, int height, float playhead, float projectAspect, bool playing);

private:
    GLuint program_ = 0;
    GLuint vao_ = 0;
    GLint uPlayhead_ = -1;
    GLint uAspect_ = -1;
    GLint uPlaying_ = -1;
};

}  // namespace ve
