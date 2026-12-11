#!/usr/bin/env bash
# Runs ./gradlew with the given tasks. Tries again only when the failure was a download problem (Maven Central
# answering "429 Too Many Requests", a dropped connection...), never when code failed to compile or a test failed:
# retrying can't fix those, and a download hiccup must never be mistaken for broken code.
#
# Exit status: 0 = success; 75 = the dependencies still couldn't be downloaded after every attempt;
# anything else = Gradle's own failure (compile error, failing test...).
attempts=4
wait_base="${GRADLE_RETRY_WAIT:-60}"
log="${RUNNER_TEMP:-/tmp}/gradle-attempt.log"

for attempt in $(seq 1 "$attempts"); do
  ./gradlew "$@" --no-daemon 2>&1 | tee "$log"
  status=${PIPESTATUS[0]}
  [ "$status" -eq 0 ] && exit 0

  # Code problems are final.
  if grep -qE "There were failing tests|tests completed, [0-9]+ failed|Compilation error|^e: " "$log"; then
    exit "$status"
  fi
  # Anything that isn't clearly a network problem is final too.
  if ! grep -qE "Could not (GET|HEAD|get resource)|status code (429|5[0-9][0-9])|Too Many Requests|Connection reset|Read timed out|connect timed out|Remote host terminated|Unknown host|No route to host" "$log"; then
    exit "$status"
  fi

  if [ "$attempt" -lt "$attempts" ]; then
    echo "::warning::Download problem on attempt $attempt of $attempts; trying again in $((attempt * wait_base)) s"
    sleep $((attempt * wait_base))
  fi
done

echo "::error::The build's dependencies could not be downloaded after $attempts attempts"
exit 75
