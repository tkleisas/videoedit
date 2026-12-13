#pragma once

#include <cmath>
#include <cstdint>

namespace ve {

struct LayerTransform {
    float scale = 1.f;
    float rotationDegrees = 0.f;
    // Positive X right, positive Y down, normalized to canvas dimensions.
    float translateX = 0.f;
    float translateY = 0.f;
};

constexpr float kMinScale = 0.25f;
constexpr float kMaxScale = 4.f;

inline LayerTransform clampedLayerTransform(const LayerTransform& input) {
    LayerTransform output = input;
    if (output.scale < kMinScale) output.scale = kMinScale;
    if (output.scale > kMaxScale) output.scale = kMaxScale;
    if (output.translateX < -1.f) output.translateX = -1.f;
    if (output.translateX > 1.f) output.translateX = 1.f;
    if (output.translateY < -1.f) output.translateY = -1.f;
    if (output.translateY > 1.f) output.translateY = 1.f;
    if (output.rotationDegrees < -180.f) output.rotationDegrees = -180.f;
    if (output.rotationDegrees > 180.f) output.rotationDegrees = 180.f;
    return output;
}

/**
 * Builds a column-major NDC matrix for the video quad. The source is fitted
 * first, then transformed in aspect-correct space so rotation is not skewed by
 * the canvas aspect ratio.
 */
inline void buildLayerMatrix(const LayerTransform& input, float aspect, float out[16]) {
    const LayerTransform t = clampedLayerTransform(input);
    const float safeAspect = aspect > 0.01f ? aspect : 16.f / 9.f;
    const float radians = t.rotationDegrees * 3.14159265358979323846f / 180.f;
    const float c = std::cos(radians);
    const float s = std::sin(radians);
    const float tx = 2.f * t.translateX;
    const float ty = -2.f * t.translateY;

    // M = T_ndc * Ai * R * S * A, all column-major.
    // Positive degrees rotate clockwise in UI space (Y down).
    out[0] = c * t.scale;
    out[1] = -safeAspect * s * t.scale;
    out[2] = 0.f;
    out[3] = 0.f;

    out[4] = (s * t.scale) / safeAspect;
    out[5] = c * t.scale;
    out[6] = 0.f;
    out[7] = 0.f;

    out[8] = 0.f;
    out[9] = 0.f;
    out[10] = 1.f;
    out[11] = 0.f;

    out[12] = tx;
    out[13] = ty;
    out[14] = 0.f;
    out[15] = 1.f;
}

constexpr bool approximatelyEqual(float a, float b, float epsilon = 0.0001f) {
    return (a > b ? a - b : b - a) <= epsilon;
}

}  // namespace ve
