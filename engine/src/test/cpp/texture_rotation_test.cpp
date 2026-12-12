#include "core/TextureRotation.h"

#include <cmath>
#include <cstdio>

namespace {

int failures = 0;

void expect(bool condition, const char* message) {
    if (!condition) {
        std::printf("FAIL: %s\n", message);
        ++failures;
    }
}

void expectNear(float actual, float expected, const char* message) {
    if (std::fabs(actual - expected) > 0.0001f) {
        std::printf("FAIL: %s (expected %.4f, got %.4f)\n", message, expected, actual);
        ++failures;
    }
}

void expectMappedUv(
    int rotation,
    float x,
    float y,
    float expectedX,
    float expectedY,
    const char* message
) {
    float transform[16] = {
        1.f, 0.f, 0.f, 0.f,
        0.f, 1.f, 0.f, 0.f,
        0.f, 0.f, 1.f, 0.f,
        0.f, 0.f, 0.f, 1.f,
    };
    ve::applyTextureRotation(transform, rotation);
    const float mappedX = transform[0] * x + transform[4] * y + transform[12];
    const float mappedY = transform[1] * x + transform[5] * y + transform[13];
    expectNear(mappedX, expectedX, message);
    expectNear(mappedY, expectedY, message);
}

}  // namespace

int main() {
    expect(ve::normalizedRotation(450) == 90, "rotation normalizes above one turn");
    expect(ve::normalizedRotation(-90) == 270, "negative rotation normalizes");
    expectNear(ve::rotatedDisplayAspect(1920, 1080, 0), 16.f / 9.f, "landscape aspect");
    expectNear(ve::rotatedDisplayAspect(1920, 1080, 90), 9.f / 16.f, "90 degree portrait aspect");
    expectNear(ve::rotatedDisplayAspect(1920, 1080, 270), 9.f / 16.f, "270 degree portrait aspect");
    expectNear(ve::rotatedDisplayAspect(1920, 1080, 180), 16.f / 9.f, "180 degree aspect");

    expectMappedUv(90, 0.f, 0.f, 1.f, 0.f, "90 degrees maps the first UV corner");
    expectMappedUv(90, 1.f, 1.f, 0.f, 1.f, "90 degrees maps the opposite UV corner");
    expectMappedUv(270, 0.f, 0.f, 0.f, 1.f, "270 degrees maps the first UV corner");
    expectMappedUv(270, 1.f, 1.f, 1.f, 0.f, "270 degrees maps the opposite UV corner");
    expectMappedUv(180, 0.f, 0.f, 1.f, 1.f, "180 degrees rotates around the texture center");
    expectMappedUv(0, 0.25f, 0.75f, 0.25f, 0.75f, "zero rotation preserves UVs");

    if (failures == 0) {
        std::printf("texture_rotation_test: OK\n");
        return 0;
    }
    std::printf("texture_rotation_test: %d failure(s)\n", failures);
    return 1;
}
