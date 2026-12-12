#include "core/SourceRequestPolicy.h"

#include <cstdio>

namespace {

int failures = 0;

void expect(bool condition, const char* message) {
    if (!condition) {
        std::printf("FAIL: %s\n", message);
        ++failures;
    }
}

}  // namespace

int main() {
    ve::SourceRequestPolicy policy;
    expect(!policy.pending().has_value(), "initial state has no source work");

    policy.replaceSource();
    auto open = policy.pending();
    expect(open.has_value() && !open->clear, "open publishes a replace request");
    policy.markApplied(open->generation);
    expect(!policy.pending().has_value(), "applied open does not repeat");

    policy.clearSource();
    auto clear = policy.pending();
    expect(clear.has_value() && clear->clear, "clear is render-thread work even without pending media");
    policy.markApplied(clear->generation);
    expect(!policy.pending().has_value(), "applied clear does not repeat");

    policy.replaceSource();
    auto reopen = policy.pending();
    expect(reopen.has_value() && !reopen->clear, "reopen after clear publishes replacement media");
    expect(reopen->generation > clear->generation, "reopen has a newer generation");

    policy.clearSource();
    policy.replaceSource();
    auto coalesced = policy.pending();
    expect(coalesced.has_value() && !coalesced->clear, "latest request wins when work is coalesced");
    policy.markApplied(reopen->generation);
    expect(policy.pending().has_value(), "stale completion cannot mark the newest request applied");
    policy.markApplied(coalesced->generation);
    expect(!policy.pending().has_value(), "latest generation completes normally");

    if (failures == 0) {
        std::printf("source_request_test: OK\n");
        return 0;
    }
    std::printf("source_request_test: %d failure(s)\n", failures);
    return 1;
}
