#include "core/FrameSelectionPolicy.h"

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

void expectAction(
    const ve::OutputFrameDecision& decision,
    ve::OutputFrameAction expected,
    const char* message
) {
    expect(decision.action == expected, message);
}

}  // namespace

int main() {
    using ve::OutputFrameAction;

    {
        ve::FrameSelectionPolicy policy;
        expectAction(policy.decodedFrame(1'000'000, 0),
                     OutputFrameAction::kHoldPreroll,
                     "long GOP starts with preroll, not a presented frame");
        expectAction(policy.decodedFrame(1'000'000, 500'000),
                     OutputFrameAction::kHoldPreroll,
                     "early preroll is retained as fallback");
        expectAction(policy.decodedFrame(1'000'000, 533'333),
                     OutputFrameAction::kHoldPreroll,
                     "decode continues through preroll");
        const auto target = policy.decodedFrame(1'000'000, 1'000'000);
        expectAction(target,
                     OutputFrameAction::kPresentTarget,
                     "exact target frame is presented");
        expect(target.releaseHeldPreroll, "presenting target releases the held preroll buffer");
        expect(target.presentationTimeUs == 1'000'000, "presented PTS is the requested boundary");
    }

    {
        ve::FrameSelectionPolicy policy;
        expectAction(policy.decodedFrame(1'000'000, 0),
                     OutputFrameAction::kHoldPreroll,
                     "a backward seek still discards preroll after decoder reset");
        expectAction(policy.decodedFrame(1'000'000, 1'016'667),
                     OutputFrameAction::kPresentTarget,
                     "first frame at or after target is selected");
    }

    {
        ve::FrameSelectionPolicy policy;
        expectAction(policy.decodedFrame(600'000, 0),
                     OutputFrameAction::kHoldPreroll,
                     "B-frame sequence starts with preroll");
        expectAction(policy.decodedFrame(600'000, 533'333),
                     OutputFrameAction::kHoldPreroll,
                     "later PTS becomes the fallback");
        const auto older = policy.decodedFrame(600'000, 500'000);
        expectAction(older,
                     OutputFrameAction::kDiscard,
                     "older out-of-order B-frame does not replace a newer fallback");
        expect(!older.releaseHeldPreroll, "discarding an older B-frame retains the fallback");
    }

    {
        ve::FrameSelectionPolicy policy;
        policy.decodedFrame(1'000'000, 966'667);
        const auto eos = policy.endOfStream();
        expectAction(eos,
                     OutputFrameAction::kPresentPreroll,
                     "EOS presents the closest preceding frame near the final frame");
        expect(eos.presentationTimeUs == 966'667, "EOS fallback preserves the decoded PTS");
    }

    {
        ve::FrameSelectionPolicy policy;
        expectAction(policy.endOfStream(),
                     OutputFrameAction::kNone,
                     "EOS without any decoded output has nothing to present");
    }

    if (failures == 0) {
        std::printf("frame_selection_test: OK\n");
        return 0;
    }
    std::printf("frame_selection_test: %d failure(s)\n", failures);
    return 1;
}
