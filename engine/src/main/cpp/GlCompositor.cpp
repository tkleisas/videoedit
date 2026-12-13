#include "GlCompositor.h"

#include <GLES2/gl2ext.h>
#include <android/log.h>

#include <cmath>
#include <cstring>
#include <string>

namespace ve {

namespace {
constexpr const char* kTag = "VideoEditGl";

constexpr const char* kVertexShader = R"GLSL(#version 300 es
uniform mat4 uVertexTransform;
out vec2 vUv;
void main() {
    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    vUv = p;
    gl_Position = uVertexTransform * vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
)GLSL";

constexpr const char* kPatternFragmentShader = R"GLSL(#version 300 es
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

    vec2 gridUv = uv * vec2(uAspect, 1.0) * vec2(12.0, 7.0);
    vec2 cell = abs(fract(gridUv) - 0.5);
    float grid = 1.0 - smoothstep(0.485, 0.500, max(cell.x, cell.y));
    color += vec3(0.030, 0.045, 0.055) * grid;

    float crossH = band(uv.y, 0.5, 0.0015) * step(0.482, uv.x) * step(uv.x, 0.518);
    float crossV = band(uv.x, 0.5, 0.0015) * step(0.482, uv.y) * step(uv.y, 0.518);
    color = mix(color, vec3(0.20, 0.28, 0.32), max(crossH, crossV));

    float insideX = step(0.05, uv.x) * step(uv.x, 0.95);
    float insideY = step(0.05, uv.y) * step(uv.y, 0.95);
    float safeBorder = (1.0 - insideX * insideY) * step(0.045, uv.x) *
                       step(uv.x, 0.955) * step(0.045, uv.y) * step(uv.y, 0.955);
    color = mix(color, vec3(0.28, 0.34, 0.38), safeBorder * 0.35);

    float playhead = band(uv.x, uPlayhead, 0.0012);
    vec3 accent = vec3(0.38, 0.93, 0.83);
    color = mix(color, accent, playhead * 0.95);

    float edge = max(max(step(uv.x, 0.002), step(0.998, uv.x)),
                     max(step(uv.y, 0.004), step(0.996, uv.y)));
    color = mix(color, vec3(0.14, 0.19, 0.23), edge);

    color *= mix(0.72, 1.0, uPlaying);
    outColor = vec4(color, 1.0);
}
)GLSL";

constexpr const char* kSubtitleFragmentShader = R"GLSL(#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uSubtitle;
out vec4 outColor;
void main() {
    // Canvas bitmaps have a top-left origin.
    outColor = texture(uSubtitle, vec2(vUv.x, 1.0 - vUv.y));
}
)GLSL";

constexpr const char* kVideoFragmentShader = R"GLSL(#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision mediump float;

in vec2 vUv;
uniform samplerExternalOES uTexture;
uniform mat4 uTransform;
uniform float uOpacity;
uniform int uEffect;
uniform float uEffectProgress;
uniform int uHdrKind;
out vec4 outColor;

vec3 pqToLinear(vec3 v) {
    const float m1 = 2610.0 / 16384.0;
    const float m2 = 2523.0 / 32.0;
    const float c1 = 3424.0 / 4096.0;
    const float c2 = 2413.0 / 128.0;
    const float c3 = 2392.0 / 128.0;
    vec3 p = pow(max(v, vec3(0.0)), vec3(1.0 / m2));
    vec3 numerator = max(p - c1, vec3(0.0));
    vec3 denominator = max(c2 - c3 * p, vec3(0.000001));
    return pow(numerator / denominator, vec3(1.0 / m1));
}

vec3 hlgToLinear(vec3 v) {
    const float a = 0.17883277;
    const float b = 0.28466892;
    const float c = 0.55991073;
    vec3 low = v * v / 3.0;
    vec3 high = (exp((v - c) / a) + b) / 12.0;
    return mix(low, high, step(vec3(0.5), v));
}

vec3 linearToSrgb(vec3 c) {
    vec3 safe = max(c, vec3(0.0));
    return mix(
        12.92 * safe,
        1.055 * pow(safe, vec3(1.0 / 2.4)) - 0.055,
        step(vec3(0.0031308), safe));
}

vec3 srgbToLinear(vec3 c) {
    vec3 safe = max(c, vec3(0.0));
    return mix(
        safe / 12.92,
        pow((safe + 0.055) / 1.055, vec3(2.4)),
        step(vec3(0.04045), safe));
}

vec3 bt2020To709(vec3 c) {
    const mat3 m = mat3(
        1.6605, -0.1246, -0.0182,
        -0.5876, 1.1329, -0.0083,
        -0.0728, -0.1006, 1.1187);
    return max(m * c, vec3(0.0));
}

vec3 toneMapHdr(vec3 encoded, int kind) {
    if (kind == 1) {
        // PQ: 1.0 is 10000 nits; 100-nit reference scales by 100.
        vec3 linear = bt2020To709(pqToLinear(encoded) * 100.0);
        return linearToSrgb(linear / (1.0 + linear));
    }
    if (kind == 2) {
        // HLG: scene-linear decode, OOTF gamma and 1000-nit reference.
        vec3 linear = bt2020To709(pow(hlgToLinear(encoded), vec3(1.2)) * 10.0);
        return linearToSrgb(linear / (1.0 + linear));
    }
    if (kind == 3) {
        return linearToSrgb(bt2020To709(srgbToLinear(encoded)));
    }
    return encoded;
}

void main() {
    vec2 uv = (uTransform * vec4(vUv, 0.0, 1.0)).xy;
    if (uEffect == 3 && uv.x > uEffectProgress) discard;
    if (uEffect == 4 && uv.x < 1.0 - uEffectProgress) discard;
    // Slides move the incoming layer across the canvas; the outgoing layer
    // stays underneath. Sampling outside the source is transparent.
    if (uEffect == 5) {
        uv.x -= 1.0 - uEffectProgress;
        if (uv.x > 1.0 || uv.x < 0.0) discard;
    }
    if (uEffect == 6) {
        uv.x += 1.0 - uEffectProgress;
        if (uv.x > 1.0 || uv.x < 0.0) discard;
    }
    vec3 rgb = texture(uTexture, uv).rgb;
    rgb = toneMapHdr(rgb, uHdrKind);
    outColor = vec4(rgb, uOpacity);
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

void fitViewport(
    int width,
    int height,
    float aspect,
    int& x,
    int& y,
    int& w,
    int& h
) {
    x = 0;
    y = 0;
    w = width;
    h = height;
    if (aspect <= 0.01f || width <= 0 || height <= 0) return;
    const float surfaceAspect = static_cast<float>(width) / static_cast<float>(height);
    if (surfaceAspect > aspect) {
        w = static_cast<int>(static_cast<float>(height) * aspect);
        x = (width - w) / 2;
    } else {
        h = static_cast<int>(static_cast<float>(width) / aspect);
        y = (height - h) / 2;
    }
}

bool hasExternalTextureSupport() {
    const char* extensions = reinterpret_cast<const char*>(glGetString(GL_EXTENSIONS));
    return extensions != nullptr &&
        (std::strstr(extensions, "GL_OES_EGL_image_external_essl3") != nullptr ||
         std::strstr(extensions, "GL_OES_EGL_image_external") != nullptr);
}

}  // namespace

GlCompositor::~GlCompositor() {
    release();
}

bool GlCompositor::init() {
    patternProgram_ = linkProgram(kVertexShader, kPatternFragmentShader);
    if (patternProgram_ == 0) return false;

    uPlayhead_ = glGetUniformLocation(patternProgram_, "uPlayhead");
    uAspect_ = glGetUniformLocation(patternProgram_, "uAspect");
    uPlaying_ = glGetUniformLocation(patternProgram_, "uPlaying");
    uPatternVertexTransform_ = glGetUniformLocation(patternProgram_, "uVertexTransform");

    if (hasExternalTextureSupport()) {
        videoProgram_ = linkProgram(kVertexShader, kVideoFragmentShader);
        if (videoProgram_ != 0) {
            uTexture_ = glGetUniformLocation(videoProgram_, "uTexture");
            uTransform_ = glGetUniformLocation(videoProgram_, "uTransform");
            uOpacity_ = glGetUniformLocation(videoProgram_, "uOpacity");
            uEffect_ = glGetUniformLocation(videoProgram_, "uEffect");
            uEffectProgress_ = glGetUniformLocation(videoProgram_, "uEffectProgress");
            uHdrKind_ = glGetUniformLocation(videoProgram_, "uHdrKind");
            uVideoVertexTransform_ = glGetUniformLocation(videoProgram_, "uVertexTransform");
        }
    }

    subtitleProgram_ = linkProgram(kVertexShader, kSubtitleFragmentShader);
    if (subtitleProgram_ != 0) {
        uSubtitleTexture_ = glGetUniformLocation(subtitleProgram_, "uSubtitle");
        uSubtitleVertexTransform_ = glGetUniformLocation(subtitleProgram_, "uVertexTransform");
    }

    glGenVertexArrays(1, &vao_);
    if (vao_ == 0) {
        release();
        return false;
    }
    return true;
}

void GlCompositor::release() {
    if (vao_ != 0) {
        glDeleteVertexArrays(1, &vao_);
        vao_ = 0;
    }
    if (videoProgram_ != 0) {
        glDeleteProgram(videoProgram_);
        videoProgram_ = 0;
    }
    if (subtitleProgram_ != 0) {
        glDeleteProgram(subtitleProgram_);
        subtitleProgram_ = 0;
    }
    if (patternProgram_ != 0) {
        glDeleteProgram(patternProgram_);
        patternProgram_ = 0;
    }
}

void GlCompositor::render(
    int width,
    int height,
    float playhead,
    float projectAspect,
    bool playing,
    GLuint videoTexture,
    const float* videoTransform,
    float videoAspect,
    bool hasVideo,
    const LayerTransform& layerTransform
) {
    CompositeLayer layer{
        videoTexture,
        videoTransform,
        videoAspect,
        layerTransform,
        1.f,
    };
    renderLayers(
        width,
        height,
        playhead,
        projectAspect,
        playing,
        hasVideo ? &layer : nullptr,
        hasVideo ? 1 : 0,
        true);
}

void GlCompositor::renderLayers(
    int width,
    int height,
    float playhead,
    float projectAspect,
    bool playing,
    const CompositeLayer* layers,
    int layerCount,
    bool showPattern,
    bool whiteBackground
) {
    if (patternProgram_ == 0 || width <= 0 || height <= 0) return;

    glDisable(GL_BLEND);
    glDisable(GL_DEPTH_TEST);
    if (whiteBackground) {
        glClearColor(1.0f, 1.0f, 1.0f, 1.0f);
    } else {
        glClearColor(0.0f, 0.0f, 0.0f, 1.0f);
    }
    glViewport(0, 0, width, height);
    glClear(GL_COLOR_BUFFER_BIT);

    int px = 0;
    int py = 0;
    int pw = width;
    int ph = height;
    fitViewport(width, height, projectAspect, px, py, pw, ph);

    if (layers != nullptr && layerCount > 0 && videoProgram_ != 0) {
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        for (int i = 0; i < layerCount; ++i) {
            const CompositeLayer& layer = layers[i];
            if (layer.texture == 0) continue;
            int vx = px;
            int vy = py;
            int vw = pw;
            int vh = ph;
            const float srcAspect = layer.sourceAspect > 0.01f
                ? layer.sourceAspect
                : projectAspect;
            const float viewAspect = static_cast<float>(pw) / static_cast<float>(ph);
            if (srcAspect > viewAspect) {
                vh = static_cast<int>(static_cast<float>(pw) / srcAspect);
                vy += (ph - vh) / 2;
            } else {
                vw = static_cast<int>(static_cast<float>(ph) * srcAspect);
                vx += (pw - vw) / 2;
            }

            glViewport(vx, vy, vw, vh);
            glUseProgram(videoProgram_);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_EXTERNAL_OES, layer.texture);
            glUniform1i(uTexture_, 0);
            glUniform1f(uOpacity_, std::fmin(std::fmax(layer.opacity, 0.0f), 1.0f));
            glUniform1i(uEffect_, layer.effect);
            glUniform1f(
                uEffectProgress_,
                std::fmin(std::fmax(layer.effectProgress, 0.0f), 1.0f));
            glUniform1i(uHdrKind_, layer.hdrKind);
            if (layer.textureTransform != nullptr) {
                glUniformMatrix4fv(uTransform_, 1, GL_FALSE, layer.textureTransform);
            }
            float layerMatrix[16]{};
            buildLayerMatrix(layer.transform, projectAspect, layerMatrix);
            glUniformMatrix4fv(uVideoVertexTransform_, 1, GL_FALSE, layerMatrix);
            glBindVertexArray(vao_);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            glBindVertexArray(0);
            glBindTexture(GL_TEXTURE_EXTERNAL_OES, 0);
        }
        glUseProgram(0);
        glDisable(GL_BLEND);
        return;
    }

    if (!showPattern) return;

    glViewport(px, py, pw, ph);
    glUseProgram(patternProgram_);
    const float identity[16] = {
        1.f, 0.f, 0.f, 0.f,
        0.f, 1.f, 0.f, 0.f,
        0.f, 0.f, 1.f, 0.f,
        0.f, 0.f, 0.f, 1.f,
    };
    glUniformMatrix4fv(uPatternVertexTransform_, 1, GL_FALSE, identity);
    glUniform1f(uPlayhead_, std::fmin(std::fmax(playhead, 0.0f), 1.0f));
    glUniform1f(uAspect_, projectAspect > 0.01f ? projectAspect : 16.0f / 9.0f);
    glUniform1f(uPlaying_, playing ? 1.0f : 0.0f);
    glBindVertexArray(vao_);
    glDrawArrays(GL_TRIANGLES, 0, 3);
    glBindVertexArray(0);
    glUseProgram(0);
}

void GlCompositor::renderSubtitle(
    int width,
    int height,
    float projectAspect,
    GLuint texture
) {
    if (subtitleProgram_ == 0 || texture == 0 || width <= 0 || height <= 0) return;

    int px = 0;
    int py = 0;
    int pw = width;
    int ph = height;
    fitViewport(width, height, projectAspect, px, py, pw, ph);

    glViewport(px, py, pw, ph);
    glEnable(GL_BLEND);
    // Canvas ARGB_8888 is premultiplied.
    glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
    glUseProgram(subtitleProgram_);
    const float identity[16] = {
        1.f, 0.f, 0.f, 0.f,
        0.f, 1.f, 0.f, 0.f,
        0.f, 0.f, 1.f, 0.f,
        0.f, 0.f, 0.f, 1.f,
    };
    glUniformMatrix4fv(uSubtitleVertexTransform_, 1, GL_FALSE, identity);
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, texture);
    glUniform1i(uSubtitleTexture_, 0);
    glBindVertexArray(vao_);
    glDrawArrays(GL_TRIANGLES, 0, 3);
    glBindVertexArray(0);
    glBindTexture(GL_TEXTURE_2D, 0);
    glUseProgram(0);
    glDisable(GL_BLEND);
}

}  // namespace ve
