#pragma once

#include <cstdint>

namespace ve {

/** Rational frame rate, e.g. 30000/1001 for 29.97 fps. */
struct Rational {
    int32_t num = 30;
    int32_t den = 1;

    constexpr bool valid() const { return num > 0 && den > 0; }
};

// Frame starts are rounded up to the next microsecond so they never land
// inside the previous frame.
constexpr int64_t frameDurationUs(Rational fps) {
    return (1'000'000LL * fps.den + fps.num - 1) / fps.num;
}

/** Exact rational conversion; avoids per-frame rounding drift. */
constexpr int64_t framesToUs(int64_t frames, Rational fps) {
    return (frames * 1'000'000LL * fps.den + fps.num - 1) / fps.num;
}

constexpr int64_t usToFrame(int64_t us, Rational fps) {
    return us * fps.num / (1'000'000LL * fps.den);
}

}  // namespace ve
