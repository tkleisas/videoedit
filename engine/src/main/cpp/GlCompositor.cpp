#include "GlCompositor.h"

#include <android/log.h>

#include <cmath>
#include <string>

namespace ve {

namespace {
constexpr const char* kTag = "VideoEditGl";

constexpr const char* kVertexShader = R"GLSL(
#version 300 es
out vec2 vUv;
void main() {
    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    vUv = p;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
)GLSL";

constexpr const char* kFragmentShader = R"GLSL(
#version 300 es
precision mediump float;

in vec2 vUv;
uniform float uPlayhead;
uniform float uAspect;
uniform float uPlaying;
out vec4 outColor;

float band(float value, float center, float halfWidth) {
    return 1.0 - smoothstep(halfWidth, halfWidth * 2.0, abs(value - center));
}

void main() {
    vec2 uv = vUv;

    vec3 top = vec3(0.060, 0.082, 0.110);
    vec3 bottom = vec3(0.018, 0.026, 0.036);
    vec3 color = mix(top, bottom, uv.y);

    // Aspect-correct work grid.
    vec2 gridUv = uv * vec2(uAspect, 1.0) * vec2(12.0, 7.0);
    vec2 cell = abs(fract(gridUv) - 0.5);
    float grid = 1.0 - smoothstep(0.485, 0.500, max(cell.x, cell.y));
    color += vec3(0.030, 0.045, 0.055) * grid;

    // Center cross for lens alignment.
    float crossH = band(uv.y, 0.5, 0.0015) * step(0.482, uv.x) * step(uv.x, 0.518);
    float crossV = band(uv.x, 0.5, 0.0015) * step(0.482, uv.y) * step(uv.y, 0.518);
    color = mix(color, vec3(0.20, 0.28, 0.32), max(crossH, crossV));

    // Action-safe border.
    float insideX = step(0.05, uv.x) * step(uv.x, 0.95);
    float insideY = step(0.05, uv.y) * step(uv.y, 0.95);
    float safeBorder = (1.0 - insideX * insideY) * step(0.045, uv.x) *
                       step(uv.x, 0.955) * step(0.045, uv.y) * step(uv.y, 0.955);
    color = mix(color, vec3(0.28, 0.34, 0.38), safeBorder * 0.35);

    // Playhead. The UI keeps this in sync on every state change.
    float playhead = band(uv.x, uPlayhead, 0.0012);
    vec3 accent = vec3(0.38, 0.93, 0.83);
    color = mix(color, accent, playhead * 0.95);

    // Frame edge.
    float edge = max(max(step(uv.x, 0.002), step(0.998, uv.x)),
                     max(step(uv.y, 0.004), step(0.996, uv.y)));
    color = mix(color, vec3(0.14, 0.19, 0.23), edge);

    // A paused preview is slightly dimmer.
    color *= mix(0.72, 1.0, uPlaying);

    outColor = vec4(color, 1.0);
}
)GLSL";

GLuint compileShader(GLenum type, const char* source, const char* label) {
    const GLuint shader = glCreateShader(type);
    if (shader == 0) return 0;
    glShaderSource(shader, 1, &source, nullptr);
    glCompileShader(shader);

    GLint compiled = GL_FALSE;
    glGetShaderiv(shader, GL_COMPILE_STATUS, &compiled);
    if (compiled != GL_TRUE) {
        GLint length = 0;
        glGetShaderiv(shader, GL_INFO_LOG_LENGTH, &length);
        std::string log(static_cast<size_t>(length > 0 ? length : 1), '\0');
        glGetShaderInfoLog(shader, length, nullptr, log.data());
        __android_log_print(ANDROID_LOG_ERROR, kTag, "%s shader: %s", label, log.c_str());
        glDeleteShader(shader);
        return 0;
    }
    return shader;
}

GLuint linkProgram(const char* vertexSource, const char* fragmentSource) {
    const GLuint vertex = compileShader(GL_VERTEX_SHADER, vertexSource, "vertex");
    if (vertex == 0) return 0;
    const GLuint fragment = compileShader(GL_FRAGMENT_SHADER, fragmentSource, "fragment");
    if (fragment == 0) {
        glDeleteShader(vertex);
        return 0;
    }

    const GLuint program = glCreateProgram();
    glAttachShader(program, vertex);
    glAttachShader(program, fragment);
    glLinkProgram(program);
    glDeleteShader(vertex);
    glDeleteShader(fragment);

    GLint linked = GL_FALSE;
    glGetProgramiv(program, GL_LINK_STATUS, &linked);
    if (linked != GL_TRUE) {
        GLint length = 0;
        glGetProgramiv(program, GL_INFO_LOG_LENGTH, &length);
        std::string log(static_cast<size_t>(length > 0 ? length : 1), '\0');
        glGetProgramInfoLog(program, length, nullptr, log.data());
        __android_log_print(ANDROID_LOG_ERROR, kTag, "link: %s", log.c_str());
        glDeleteProgram(program);
        return 0;
    }
    return program;
}

}  // namespace

GlCompositor::~GlCompositor() {
    release();
}

bool GlCompositor::init() {
    program_ = linkProgram(kVertexShader, kFragmentShader);
    if (program_ == 0) return false;

    uPlayhead_ = glGetUniformLocation(program_, "uPlayhead");
    uAspect_ = glGetUniformLocation(program_, "uAspect");
    uPlaying_ = glGetUniformLocation(program_, "uPlaying");

    glGenVertexArrays(1, &vao_);
    if (vao_ == 0) {
        glDeleteProgram(program_);
        program_ = 0;
        return false;
    }
    return true;
}

void GlCompositor::release() {
    if (vao_ != 0) {
        glDeleteVertexArrays(1, &vao_);
        vao_ = 0;
    }
    if (program_ != 0) {
        glDeleteProgram(program_);
        program_ = 0;
    }
}

void GlCompositor::render(
    int width,
    int height,
    float playhead,
    float projectAspect,
    bool playing
) {
    if (program_ == 0 || width <= 0 || height <= 0) return;

    glDisable(GL_BLEND);
    glDisable(GL_DEPTH_TEST);
    glClearColor(0.0f, 0.0f, 0.0f, 1.0f);
    glViewport(0, 0, width, height);
    glClear(GL_COLOR_BUFFER_BIT);

    // Letterbox the project canvas inside the view.
    int vx = 0;
    int vy = 0;
    int vw = width;
    int vh = height;
    if (projectAspect > 0.01f) {
        const float surfaceAspect = static_cast<float>(width) / static_cast<float>(height);
        if (surfaceAspect > projectAspect) {
            vw = static_cast<int>(static_cast<float>(height) * projectAspect);
            vx = (width - vw) / 2;
        } else {
            vh = static_cast<int>(static_cast<float>(width) / projectAspect);
            vy = (height - vh) / 2;
        }
    }
    glViewport(vx, vy, vw, vh);

    glUseProgram(program_);
    glUniform1f(uPlayhead_, std::fmin(std::fmax(playhead, 0.0f), 1.0f));
    glUniform1f(uAspect_, projectAspect > 0.01f ? projectAspect : 16.0f / 9.0f);
    glUniform1f(uPlaying_, playing ? 1.0f : 0.0f);
    glBindVertexArray(vao_);
    glDrawArrays(GL_TRIANGLES, 0, 3);
    glBindVertexArray(0);
    glUseProgram(0);
}

}  // namespace ve
