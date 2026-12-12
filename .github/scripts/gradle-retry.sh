#!/usr/bin/env bash
# Runs ./gradlew with the given arguments, retrying when downloading dependencies or plugins fails
# for network reasons: Maven Central rate limits (HTTP 429), server errors, timeouts, or a plugin
# "not found" because its download failed. That happens when several workflows start at once (a
# push to two branches plus a manual build); it says nothing about the code, so the build waits
# and retries. Compile errors and failing tests are not retried.
set -uo pipefail

LOG="${RUNNER_TEMP:-/tmp}/gradle-attempt.log"
NETWORK_FAILURE='status code (429|5[0-9][0-9])|Could not (GET|HEAD|download) |could not resolve plugin artifact|Read timed out|Connect timed out|Connection reset|Remote host terminated'
status=1
for attempt in 1 2 3 4; do
  ./gradlew "$@" 2>&1 | tee "$LOG"
  status=${PIPESTATUS[0]}
  if [ "$status" -eq 0 ] || ! grep -qE "$NETWORK_FAILURE" "$LOG"; then
    break
  fi
  wait_s=$((attempt * 30))
  echo "::warning::Downloading dependencies failed (rate limit or network); retrying in ${wait_s} s (attempt $attempt of 4)."
  sleep "$wait_s"
done
rm -f "$LOG"
exit "$status"
