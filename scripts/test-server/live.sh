#!/usr/bin/env bash
# Usage: live.sh <image-tag>; NETWORK=host where Docker has no bridge network.
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"
TAG="${1:?usage: live.sh <image-tag>}"

speakers=()
finish() {
  for pid in "${speakers[@]}"; do kill "$pid" 2>/dev/null || true; done
  "$HERE/stop.sh" "$TAG" || true
}
trap finish EXIT

URL=$("$HERE/start.sh" "$TAG")
TOKEN=$(python3 "$HERE/setup.py" --url "$URL")
if [[ -n "${GITHUB_ACTIONS:-}" ]]; then
  echo "::add-mask::$TOKEN"
fi
export MA_URL="$URL" MA_TOKEN="$TOKEN"

logs="$ROOT/build/test-server"
mkdir -p "$logs"
for name in Kitchen "Living Room" Bathroom; do
  python3 "$HERE/fake_player.py" --name "$name" > "$logs/$name.log" 2>&1 &
  speakers+=($!)
done

cd "$ROOT"
./gradlew :api:test --tests '*.Live*' --rerun
./gradlew :playback:testDebugUnitTest --tests '*.Live*' --rerun
./gradlew :app:testDebugUnitTest --tests '*.Live*' --rerun
