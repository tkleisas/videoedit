#include "core/ExportTimeline.h"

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
    using ve::ExportClipTiming;
    using ve::clipActiveAt;
    using ve::clipDurationUs;
    using ve::sourceUsAt;

    constexpr ExportClipTiming clip{2'000'000, 1'000'000, 5'000'000, 1.0};
    expectEqual(clipDurationUs(clip), 4'000'000, "duration");
    expect(!clipActiveAt(clip, 1'999'999), "before clip");
    expect(clipActiveAt(clip, 2'000'000), "at start");
    expect(clipActiveAt(clip, 5'999'999), "last microsecond");
    expect(!clipActiveAt(clip, 6'000'000), "at end");
    expectEqual(sourceUsAt(clip, 2'000'000), 1'000'000, "source at start");
    expectEqual(sourceUsAt(clip, 3'000'000), 2'000'000, "source at one second");
    expectEqual(sourceUsAt(clip, 5'999'999), 4'999'999, "source clamped");

    constexpr ExportClipTiming fast{0, 0, 8'000'000, 2.0};
    expectEqual(clipDurationUs(fast), 4'000'000, "speed duration");
    expectEqual(sourceUsAt(fast, 1'000'000), 2'000'000, "speed source mapping");

    if (failures == 0) {
        std::printf("export_timeline_test: OK\n");
        return 0;
    }
    std::printf("export_timeline_test: %d failure(s)\n", failures);
    return 1;
}
