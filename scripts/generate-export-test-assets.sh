#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
output="$root/app/src/androidTest/assets"
mkdir -p "$output"

for color in red green blue; do
    ffmpeg -hide_banner -loglevel error -y \
        -f lavfi -i "color=c=${color}:s=128x128:r=10:d=2" \
        -c:v libx264 -preset veryfast -pix_fmt yuv420p -g 10 \
        -an "$output/${color}.mp4"
done
