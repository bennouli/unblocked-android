#!/bin/sh
# Runs a command next to a local Worker of the web repo that starts empty, and stops the Worker after it.
#   scripts/worker.sh <web repo> <command...>
# The command finds the address in WORKER_URL and what the Worker writes, with the sign-in codes, in WORKER_LOG.
# The web repo needs `pnpm install` and `pnpm build` first. PORT is another port than 8787.
set -eu

web=$(cd "$1" && pwd)
shift
port=${PORT:-8787}

if curl -s -o /dev/null "http://127.0.0.1:$port"; then
  echo "Port $port is in use. Set PORT to one that is free." >&2
  exit 1
fi

logs=$(mktemp -d)
export WORKER_LOG="$logs/worker.log"
export WORKER_URL="http://127.0.0.1:$port"
(cd "$web" && exec sh scripts/e2e-server.sh "$port" "$WORKER_LOG") >"$logs/start.log" 2>&1 &
worker=$!
trap 'kill "$worker" 2>/dev/null || true; wait "$worker" 2>/dev/null || true; rm -rf "$logs"' EXIT
trap 'exit 1' INT TERM

tries=0
until curl -sf -o /dev/null "$WORKER_URL/api/v1/config"; do
  tries=$((tries + 1))
  if [ "$tries" -gt 60 ] || ! kill -0 "$worker" 2>/dev/null; then
    cat "$logs/start.log" >&2
    exit 1
  fi
  sleep 1
done

"$@"
