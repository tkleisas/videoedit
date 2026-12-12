#!/usr/bin/env bash
# Source of truth: the nearest v* git tag. VERSION is the fallback for source
# archives without .git. Semver build metadata is derived from commit distance.
#
# Usage:
#   scripts/version.sh --full | --numeric | --code | --commit-count
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
fallback="$(tr -d '[:space:]' < "$root/VERSION" 2>/dev/null || true)"
[[ -n "$fallback" ]] || fallback="0.0.0"
fallback_base="$(printf '%s' "$fallback" | sed -E 's/^([0-9]+\.[0-9]+\.[0-9]+).*/\1/')"
[[ "$fallback_base" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || fallback_base="0.0.0"

base="$fallback_base"
full="$fallback"
commits=0

if [[ -n "${VIDEOEDIT_VERSION:-}" ]]; then
    full="${VIDEOEDIT_VERSION#v}"
    if [[ "$full" =~ ^([0-9]+\.[0-9]+\.[0-9]+)(.*)$ ]]; then
        base="${BASH_REMATCH[1]}"
        full="${BASH_REMATCH[1]}${BASH_REMATCH[2]}"
    else
        full="$fallback"
    fi
elif git -C "$root" rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    if exact=$(git -C "$root" describe --tags --match 'v[0-9]*' \
            --exact-match 2>/dev/null); then
        base="${exact#v}"
        full="$base"
    elif desc=$(git -C "$root" describe --tags --match 'v[0-9]*' \
            --long --dirty 2>/dev/null); then
        dirty=""
        clean="$desc"
        if [[ "$clean" == *-dirty ]]; then
            dirty=".dirty"
            clean="${clean%-dirty}"
        fi
        if [[ "$clean" =~ ^v([0-9]+\.[0-9]+\.[0-9]+)-([0-9]+)-g([0-9a-f]+)$ ]]; then
            base="${BASH_REMATCH[1]}"
            commits="${BASH_REMATCH[2]}"
            full="${base}+${commits}.g${BASH_REMATCH[3]}${dirty}"
        fi
    fi
fi

if [[ ! "$base" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    base="$fallback_base"
    full="$fallback"
    commits=0
fi

IFS=. read -r major minor patch <<< "$base"
code=$((10#$major * 10000000 + 10#$minor * 100000 + 10#$patch * 1000 + (commits > 999 ? 999 : commits)))

case "${1:---full}" in
    --full) printf '%s\n' "$full" ;;
    --numeric) printf '%s\n' "$base" ;;
    --code) printf '%s\n' "$code" ;;
    --commit-count) printf '%s\n' "$commits" ;;
    *)
        echo "usage: $0 [--full|--numeric|--code|--commit-count]" >&2
        exit 2
        ;;
esac
