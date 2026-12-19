#!/usr/bin/env bash
# Test budget gate: fails when the GameTest pool in the shard summary shrinks below the floor in gradle.properties.
# Exit codes: 0 PASS, 1 budget FAIL, 2 usage or configuration error.
set -uo pipefail

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
root="$(cd "$script_dir/.." && pwd)"
mode=""
mode_arg=""

usage() {
  cat <<'EOF'
test-budget.sh - test budget gate.

Usage:
  bash scripts/test-budget.sh --pool N [--root DIR]
  bash scripts/test-budget.sh --help

The floor is read from gradle.properties under DIR (default: the repository root):
  gameTestPoolMin   minimum required GameTest pool (positive integer)

Check:
  --pool N
      FAIL when N is below gameTestPoolMin. N is the number of required game tests
      reported in the shard summary; the floor may only be raised.

Exit codes: 0 PASS, 1 budget FAIL, 2 usage or configuration error.
EOF
}

usage_error() {
  echo "test-budget: $*" >&2
  echo "Run 'bash scripts/test-budget.sh --help' for usage." >&2
  exit 2
}

config_error() {
  echo "FAIL: $*" >&2
  exit 2
}

while [ $# -gt 0 ]; do
  case "$1" in
    --root)
      [ $# -ge 2 ] || usage_error "--root needs a directory"
      root="$2"
      shift 2
      ;;
    --pool)
      [ -z "$mode" ] || usage_error "only one check can run per invocation (already selected --$mode)"
      mode="pool"
      [ $# -ge 2 ] || usage_error "--pool needs a number"
      mode_arg="$2"
      shift 2
      ;;
    --help|-h)
      usage
      exit 0
      ;;
    *)
      usage_error "unknown argument: $1"
      ;;
  esac
done

[ -n "$mode" ] || usage_error "no check selected"
[ -d "$root" ] || usage_error "root directory not found: $root"
root="$(cd "$root" && pwd)"

threshold_file="$root/gradle.properties"
[ -f "$threshold_file" ] || config_error "gradle.properties not found under $root"

# Reads and validates gameTestPoolMin from gradle.properties into threshold_value:
# a positive integer. Validation errors exit from the main shell, so callers must
# not call this in $(...).
threshold_value=""
require_threshold() {
  local key="$1" value
  value=$(sed -n "s/^[[:space:]]*${key}[[:space:]]*=[[:space:]]*\([^[:space:]#]*\).*/\1/p" "$threshold_file" | tail -n 1)
  [ -n "$value" ] || config_error "$key is missing in $threshold_file"
  case "$value" in
    *[!0-9]*) config_error "$key=$value is not a non-negative integer" ;;
  esac
  value=$((10#$value))
  if [ "$value" -eq 0 ]; then
    config_error "$key=0 is not allowed; it must be a positive integer"
  fi
  threshold_value="$value"
}

check_pool() {
  local min pool
  case "$mode_arg" in
    ''|*[!0-9]*) usage_error "--pool needs a non-negative integer, got '$mode_arg'" ;;
  esac
  pool=$((10#$mode_arg))
  require_threshold gameTestPoolMin
  min="$threshold_value"
  printf 'test-budget: game test pool\n'
  printf '  pool: %s\n' "$pool"
  printf '  gameTestPoolMin: %s\n' "$min"
  if [ "$pool" -lt "$min" ]; then
    printf 'FAIL: pool %s < %s (gameTestPoolMin)\n' "$pool" "$min"
    return 1
  fi
  printf 'PASS: pool %s >= %s (gameTestPoolMin)\n' "$pool" "$min"
  return 0
}

case "$mode" in
  pool) check_pool ;;
esac
exit $?
