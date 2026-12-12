#pragma once

#include <cstdint>

namespace ve {

enum class OutputFrameAction {
    kNone,
    kDiscard,
    kHoldPreroll,
    kPresentTarget,
    kPresentPreroll,
};

struct OutputFrameDecision {
    OutputFrameAction action = OutputFrameAction::kNone;
    bool releaseHeldPreroll = false;
    int64_t presentationTimeUs = -1;
};

/**
 * Selects decoder output by presentation timestamp. The closest frame before
 * the target remains available as an EOS fallback without being displayed over
 * the requested frame during normal decoding.
 */
class FrameSelectionPolicy {
public:
    constexpr OutputFrameDecision decodedFrame(int64_t targetUs, int64_t presentationTimeUs) {
        if (presentationTimeUs >= targetUs) {
            const OutputFrameDecision decision{
                OutputFrameAction::kPresentTarget,
                heldPrerollUs_ >= 0,
                presentationTimeUs,
            };
            heldPrerollUs_ = -1;
            return decision;
        }
        if (heldPrerollUs_ >= 0 && presentationTimeUs <= heldPrerollUs_) {
            return OutputFrameDecision{OutputFrameAction::kDiscard, false, presentationTimeUs};
        }

        const OutputFrameDecision decision{
            OutputFrameAction::kHoldPreroll,
            heldPrerollUs_ >= 0,
            presentationTimeUs,
        };
        heldPrerollUs_ = presentationTimeUs;
        return decision;
    }

    constexpr OutputFrameDecision endOfStream() {
        if (heldPrerollUs_ < 0) return OutputFrameDecision{};
        const OutputFrameDecision decision{
            OutputFrameAction::kPresentPreroll,
            false,
            heldPrerollUs_,
        };
        heldPrerollUs_ = -1;
        return decision;
    }

private:
    int64_t heldPrerollUs_ = -1;
};

}  // namespace ve
