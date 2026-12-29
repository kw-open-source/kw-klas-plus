#!/usr/bin/env bash
set -euo pipefail
if [[ $# != 1 || "$1" != android ]]; then
    echo "Usage: $0 android" >&2
    exit 2
fi
cd "$(dirname "$0")/.."

if [[ "${E2E_LIVE_MEDIA:-false}" == true ]]; then
    exec npm test --prefix e2e -- --target "$1"
else
    exec npm test --prefix e2e -- --target "$1" --exclude-tag live-media
fi
