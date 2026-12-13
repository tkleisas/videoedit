#include "core/LayerTransform.h"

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
    if (!ve::approximatelyEqual(actual, expected)) {
        std::printf("FAIL: %s (expected %.4f, got %.4f)\n", message, expected, actual);
        ++failures;
    }
}

void mapPoint(const float matrix[16], float x, float y, float& outX, float& outY) {
    outX = matrix[0] * x + matrix[4] * y + matrix[12];
    outY = matrix[1] * x + matrix[5] * y + matrix[13];
}

}  // namespace

int main() {
    float matrix[16]{};

    ve::LayerTransform identity;
    ve::buildLayerMatrix(identity, 16.f / 9.f, matrix);
    expectNear(matrix[0], 1.f, "identity x scale");
    expectNear(matrix[5], 1.f, "identity y scale");
    expectNear(matrix[12], 0.f, "identity x translation");
    expectNear(matrix[13], 0.f, "identity y translation");

    ve::LayerTransform translated;
    translated.translateX = 0.25f;
    translated.translateY = 0.5f;
    ve::buildLayerMatrix(translated, 16.f / 9.f, matrix);
    expectNear(matrix[12], 0.5f, "translation x becomes NDC");
    expectNear(matrix[13], -1.f, "positive down Y becomes negative NDC");

    ve::LayerTransform scaled;
    scaled.scale = 2.f;
    ve::buildLayerMatrix(scaled, 16.f / 9.f, matrix);
    expectNear(matrix[0], 2.f, "scale x");
    expectNear(matrix[5], 2.f, "scale y");

    ve::LayerTransform rotated;
    rotated.rotationDegrees = 90.f;
    ve::buildLayerMatrix(rotated, 16.f / 9.f, matrix);
    float x = 0.f;
    float y = 0.f;
    mapPoint(matrix, 1.f, 0.f, x, y);
    // A point on the right edge rotates to the bottom edge in UI orientation.
    expectNear(x, 0.f, "90 degree x");
    expectNear(y, -16.f / 9.f, "90 degree y preserves aspect");

    ve::LayerTransform clamped;
    clamped.scale = 100.f;
    clamped.translateX = -5.f;
    clamped.translateY = 5.f;
    clamped.rotationDegrees = 999.f;
    const auto result = ve::clampedLayerTransform(clamped);
    expectNear(result.scale, ve::kMaxScale, "scale clamps");
    expectNear(result.translateX, -1.f, "x clamps");
    expectNear(result.translateY, 1.f, "y clamps");
    expectNear(result.rotationDegrees, 180.f, "rotation clamps");

    if (failures == 0) {
        std::printf("layer_transform_test: OK\n");
        return 0;
    }
    std::printf("layer_transform_test: %d failure(s)\n", failures);
    return 1;
}
