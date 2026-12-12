#pragma once

#include <cstdint>

namespace ve {

struct SeekDecision {
    bool seek = false;
    int64_t prerollUs = 0;
};

/**
 * Decode scheduling policy for scrubbing. Reuse the current decoder position
 * for small forward steps; seek backwards or for large jumps. Preroll starts a
 * little before the sync frame so the requested frame is decoded, not skipped.
 */
constexpr SeekDecision decideSeek(
    int64_t targetUs,
    int64_t lastRenderedUs,
    int64_t backwardToleranceUs = 1'000,
    int64_t forwardThresholdUs = 1'000'000,
    int64_t prerollUs = 500'000
) {
    if (lastRenderedUs < 0) {
        return SeekDecision{true, targetUs > prerollUs ? targetUs - prerollUs : 0};
    }
    if (targetUs < lastRenderedUs - backwardToleranceUs) {
        return SeekDecision{true, targetUs > prerollUs ? targetUs - prerollUs : 0};
    }
    if (targetUs > lastRenderedUs + forwardThresholdUs) {
        return SeekDecision{true, targetUs > prerollUs ? targetUs - prerollUs : 0};
    }
    return SeekDecision{false, 0};
}

}  // namespace ve
