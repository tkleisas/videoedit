#pragma once

#include <cstdint>
#include <optional>

namespace ve {

struct SourceRequestSnapshot {
    uint64_t generation = 0;
    bool clear = true;
};

/** UI-side source commands coalesce until the render thread applies them. */
class SourceRequestPolicy {
public:
    void replaceSource() {
        ++requestedGeneration_;
        requestedClear_ = false;
    }

    void clearSource() {
        ++requestedGeneration_;
        requestedClear_ = true;
    }

    std::optional<SourceRequestSnapshot> pending() const {
        if (requestedGeneration_ == appliedGeneration_) return std::nullopt;
        return SourceRequestSnapshot{requestedGeneration_, requestedClear_};
    }

    void markApplied(uint64_t generation) {
        appliedGeneration_ = generation;
    }

private:
    uint64_t requestedGeneration_ = 0;
    uint64_t appliedGeneration_ = 0;
    bool requestedClear_ = true;
};

}  // namespace ve
