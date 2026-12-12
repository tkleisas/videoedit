#include "core/Timebase.h"

#include <cstdint>
#include <cstdio>

namespace {

int failures = 0;

void expect(bool condition, const char* message) {
    if (!condition) {
        std::printf("FAIL: %s\n", message);
        ++failures;
    }
}

void expectEqual(int64_t actual, int64_t expected, const char* message) {
    if (actual != expected) {
        std::printf("FAIL: %s (expected %lld, got %lld)\n",
                    message,
                    static_cast<long long>(expected),
                    static_cast<long long>(actual));
        ++failures;
    }
}

}  // namespace

int main() {
    using ve::Rational;
    using ve::frameDurationUs;
    using ve::framesToUs;
    using ve::usToFrame;

    constexpr Rational fps30{30, 1};
    constexpr Rational fpsNtsc{30'000, 1'001};

    expect(fps30.valid(), "30 fps is valid");
    expect(!Rational{0, 1}.valid(), "zero numerator is invalid");
    expect(!Rational{30, 0}.valid(), "zero denominator is invalid");

    expectEqual(frameDurationUs(fps30), 33'334, "30 fps frame duration");
    expectEqual(frameDurationUs(fpsNtsc), 33'367, "29.97 frame duration");

    expectEqual(framesToUs(1, fps30), 33'334, "one frame at 30 fps");
    expectEqual(framesToUs(30, fps30), 1'000'000, "30 frames at 30 fps");
    expectEqual(framesToUs(30, fpsNtsc), 1'001'000, "30 frames at 29.97");
    expectEqual(usToFrame(1'000'000, fps30), 30, "one second at 30 fps");
    expectEqual(usToFrame(1'000'000, fpsNtsc), 29, "one second at 29.97");

    // Round trip at exact frame boundaries.
    for (int64_t frame = 0; frame < 10'000; frame += 97) {
        const int64_t us = framesToUs(frame, fpsNtsc);
        expectEqual(usToFrame(us, fpsNtsc), frame, "NTSC frame round trip");
    }

    if (failures == 0) {
        std::printf("timebase_test: OK\n");
        return 0;
    }
    std::printf("timebase_test: %d failure(s)\n", failures);
    return 1;
}
