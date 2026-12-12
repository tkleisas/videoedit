#pragma once

#include <cstdint>

namespace ve {

struct ExportClipTiming {
    int64_t startUs = 0;
    int64_t sourceInUs = 0;
    int64_t sourceOutUs = 0;
    double speed = 1.0;
};

constexpr int64_t clipDurationUs(const ExportClipTiming& clip) {
    if (clip.speed <= 0.0) return 0;
    return static_cast<int64_t>(
        static_cast<double>(clip.sourceOutUs - clip.sourceInUs) / clip.speed);
}

constexpr bool clipActiveAt(const ExportClipTiming& clip, int64_t timeUs) {
    return timeUs >= clip.startUs && timeUs < clip.startUs + clipDurationUs(clip);
}

constexpr int64_t sourceUsAt(const ExportClipTiming& clip, int64_t timeUs) {
    const int64_t offset = timeUs - clip.startUs;
    const int64_t source = clip.sourceInUs +
        static_cast<int64_t>(static_cast<double>(offset) * clip.speed);
    return source < clip.sourceInUs ? clip.sourceInUs
        : (source >= clip.sourceOutUs ? clip.sourceOutUs - 1 : source);
}

}  // namespace ve
