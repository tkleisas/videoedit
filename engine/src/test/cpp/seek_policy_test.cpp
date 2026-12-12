#include "core/SeekPolicy.h"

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
    using ve::decideSeek;

    auto first = decideSeek(1'000'000, -1);
    expect(first.seek, "first render seeks");
    expectEqual(first.prerollUs, 500'000, "first render prerolls");

    auto smallForward = decideSeek(1'016'000, 1'000'000);
    expect(!smallForward.seek, "small forward step reuses decoder");

    auto backward = decideSeek(900'000, 1'000'000);
    expect(backward.seek, "backward step seeks");
    expectEqual(backward.prerollUs, 400'000, "backward preroll");

    auto largeForward = decideSeek(4'000'000, 1'000'000);
    expect(largeForward.seek, "large forward jump seeks");
    expectEqual(largeForward.prerollUs, 3'500'000, "large forward preroll");

    auto nearStart = decideSeek(100'000, -1);
    expectEqual(nearStart.prerollUs, 0, "preroll clamps at zero");

    auto toleranceEdge = decideSeek(999'500, 1'000'000);
    expect(!toleranceEdge.seek, "within backward tolerance reuses decoder");

    if (failures == 0) {
        std::printf("seek_policy_test: OK\n");
        return 0;
    }
    std::printf("seek_policy_test: %d failure(s)\n", failures);
    return 1;
}
