#!/usr/bin/env bash
# Runs ./gradlew with the given arguments, retrying when Maven Central rate-limits the download
# of dependencies (HTTP 429). That happens when several workflows start at once (a push to two
# branches plus a manual build); it says nothing about the code, so the build waits and retries.
set -uo pipefail

LOG="${RUNNER_TEMP:-/tmp}/gradle-attempt.log"
status=1
for attempt in 1 2 3 4; do
  ./gradlew "$@" 2>&1 | tee "$LOG"
  status=${PIPESTATUS[0]}
  if [ "$status" -eq 0 ] || ! grep -q "status code 429" "$LOG"; then
    break
  fi
  wait_s=$((attempt * 30))
  echo "::warning::Maven Central rate-limited the build (HTTP 429); retrying in ${wait_s} s (attempt $attempt of 4)."
  sleep "$wait_s"
done
rm -f "$LOG"
exit "$status"
