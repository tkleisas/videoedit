#pragma once

#include <cstdint>

namespace ve {

constexpr int normalizedRotation(int rotation) {
    const int normalized = rotation % 360;
    return normalized < 0 ? normalized + 360 : normalized;
}

constexpr float rotatedDisplayAspect(int width, int height, int rotation) {
    if (width <= 0 || height <= 0) return 0.f;
    return normalizedRotation(rotation) % 180 == 90
        ? static_cast<float>(height) / static_cast<float>(width)
        : static_cast<float>(width) / static_cast<float>(height);
}

/** Premultiplies a column-major SurfaceTexture transform by centered rotation. */
inline void applyTextureRotation(float* transform, int rotation) {
    const int normalized = normalizedRotation(rotation);
    if (normalized == 0) return;

    float cosine = 0.f;
    float sine = 0.f;
    switch (normalized) {
        case 90:
            sine = 1.f;
            break;
        case 180:
            cosine = -1.f;
            break;
        case 270:
            sine = -1.f;
            break;
        default:
            return;
    }

    const float rotationTransform[16] = {
        cosine, sine, 0.f, 0.f,
        -sine, cosine, 0.f, 0.f,
        0.f, 0.f, 1.f, 0.f,
        0.5f - 0.5f * cosine + 0.5f * sine,
        0.5f - 0.5f * sine - 0.5f * cosine,
        0.f,
        1.f,
    };
    float combined[16]{};
    for (int column = 0; column < 4; ++column) {
        for (int row = 0; row < 4; ++row) {
            for (int i = 0; i < 4; ++i) {
                combined[column * 4 + row] +=
                    transform[i * 4 + row] * rotationTransform[column * 4 + i];
            }
        }
    }
    for (int i = 0; i < 16; ++i) {
        transform[i] = combined[i];
    }
}

}  // namespace ve
