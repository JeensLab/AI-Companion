#!/usr/bin/env bash
# Tests for scripts/test-budget.sh. Every case builds its own temporary repository fixture.
set -uo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
budget="$here/test-budget.sh"
work="$(mktemp -d "${TMPDIR:-/tmp}/test-budget-tests.XXXXXX")"
trap 'rm -rf "$work"' EXIT

passed=0
failed=0

ok() { passed=$((passed + 1)); printf 'ok   - %s\n' "$1"; }
bad() { failed=$((failed + 1)); printf 'FAIL - %s\n' "$1"; }

# check NAME EXPECTED_RC OUTPUT_REGEX COMMAND...
check() {
  local name="$1" want_rc="$2" pattern="$3" out rc
  shift 3
  out=$("$@" 2>&1)
  rc=$?
  if [ "$rc" -ne "$want_rc" ]; then
    bad "$name (exit $rc, expected $want_rc)"
    printf '%s\n' "$out" | sed 's/^/     | /' | tail -n 6
    return
  fi
  if [ -n "$pattern" ] && ! printf '%s\n' "$out" | grep -qE -- "$pattern"; then
    bad "$name (output does not match '$pattern')"
    printf '%s\n' "$out" | sed 's/^/     | /' | tail -n 6
    return
  fi
  ok "$name"
}

# new_fixture NAME THRESHOLD_LINES... - prints the fixture directory.
new_fixture() {
  local name="$1" dir line
  shift
  dir="$work/$name"
  mkdir -p "$dir/src/main/java/dev/aicompanion/gametest"
  {
    printf '# fixture thresholds\n'
    for line in "$@"; do printf '%s\n' "$line"; done
  } > "$dir/gradle.properties"
  printf '%s\n' "$dir"
}

# --- pool --------------------------------------------------------------------------------------

d="$(new_fixture pool gameTestPoolMin=3273)"
check "pool pass (3273, floor 3273)" 0 '^PASS: pool 3273 >= 3273' \
  bash "$budget" --root "$d" --pool 3273
check "pool pass above floor (3300)" 0 '^PASS: pool 3300 >= 3273' \
  bash "$budget" --root "$d" --pool 3300
check "pool fail (3272, floor 3273)" 1 '^FAIL: pool 3272 < 3273' \
  bash "$budget" --root "$d" --pool 3272

# The shipped floor is pinned to the current main pool: one lost test must fail.
check "repository pool at floor (3273) passes" 0 '^PASS: pool 3273 >= 3273' \
  bash "$budget" --pool 3273
check "repository pool one below floor (3272) fails" 1 '^FAIL: pool 3272 < 3273' \
  bash "$budget" --pool 3272

d="$(new_fixture pool-zero gameTestPoolMin=0)"
check "pool rejects floor 0" 2 'gameTestPoolMin=0 is not allowed' \
  bash "$budget" --root "$d" --pool 3273

d="$(new_fixture pool-nonnumeric gameTestPoolMin=many)"
check "pool rejects a non-numeric floor" 2 'gameTestPoolMin=many is not a non-negative integer' \
  bash "$budget" --root "$d" --pool 3273

d="$(new_fixture pool gameTestPoolMin=3273)"
check "pool rejects a non-numeric value" 2 'needs a non-negative integer' \
  bash "$budget" --root "$d" --pool many

# --- usage and configuration -------------------------------------------------------------------

check "--help exits 0" 0 '^Usage:' bash "$budget" --help
check "unknown argument exits 2" 2 'unknown argument' bash "$budget" --no-such-check
check "no check exits 2" 2 'no check selected' bash "$budget"
check "missing root exits 2" 2 'root directory not found' bash "$budget" --root "$work/absent" --pool 3273

# The missing-threshold fixture needs a gradle.properties without the key.
mkdir -p "$work/missing-key"
printf '# no thresholds\n' > "$work/missing-key/gradle.properties"
check "missing threshold exits 2" 2 'gameTestPoolMin is missing' bash "$budget" --root "$work/missing-key" --pool 3273

printf '\n%d passed, %d failed\n' "$passed" "$failed"
[ "$failed" -eq 0 ]
