#!/bin/sh
# Runs the tests in the emulator that is running, with a local Worker of the web repo:
#   scripts/e2e.sh ../unblocked
# The web repo needs `pnpm install` and `pnpm build` first. ANDROID_SERIAL picks the emulator if there are several.
set -eu
cd "$(dirname "$0")/.."

if [ -z "${WORKER_URL:-}" ]; then
  exec sh scripts/worker.sh "$1" sh scripts/e2e.sh "$1"
fi

adb=${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb
port=${WORKER_URL##*:}
log_port=$((port + 1))
# The tests read the sign-in codes from here, only this folder and only on this computer.
python3 -m http.server "$log_port" --bind 127.0.0.1 --directory "$(dirname "$WORKER_LOG")" >/dev/null 2>&1 &
logs=$!
trap 'kill "$logs" 2>/dev/null || true; "$adb" reverse --remove "tcp:$port" 2>/dev/null || true; "$adb" reverse --remove "tcp:$log_port" 2>/dev/null || true' EXIT

"$adb" reverse "tcp:$port" "tcp:$port"
"$adb" reverse "tcp:$log_port" "tcp:$log_port"
./gradlew connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.workerUrl="http://localhost:$port" \
  -Pandroid.testInstrumentationRunnerArguments.workerLogUrl="http://localhost:$log_port/$(basename "$WORKER_LOG")"
