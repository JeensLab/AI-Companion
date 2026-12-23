#!/usr/bin/env bash
# Test budget gate: fails when the test suite shrinks below the floors in gradle.properties.
# Exit codes: 0 PASS or SKIP, 1 budget FAIL, 2 usage or configuration error.
set -uo pipefail

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
parser="$script_dir/test-budget-java.py"
root="$(cd "$script_dir/.." && pwd)"
mode=""
mode_arg=""
head_arg=""

usage() {
  cat <<'EOF'
test-budget.sh - test budget gate.

Usage:
  bash scripts/test-budget.sh --class-share [--root DIR]
  bash scripts/test-budget.sh --pool N [--root DIR]
  bash scripts/test-budget.sh --require-new-gametest BASE [--head HEAD] [--root DIR]
  bash scripts/test-budget.sh --unit-coverage PCT [--root DIR]
  bash scripts/test-budget.sh --help

Thresholds are read from gradle.properties under DIR (default: the repository root):
  gameTestPoolMin        minimum required GameTest pool (positive integer)
  gameTestClassShareMin  minimum share of Java files declaring @GameTest, percent (positive multiple of 5)
  unitCoverageMin        minimum unit-test coverage, percent (multiple of 5; 0 allowed)

Checks:
  --class-share
      Count Java files under src/main/java (package-info.java and module-info.java excluded)
      and files declaring a @GameTest method; FAIL when the share is below gameTestClassShareMin.
  --pool N
      FAIL when N is below gameTestPoolMin. N is the number of required game tests
      reported in the shard summary; the floor may only be raised.
  --require-new-gametest BASE
      Compare the merge base of BASE and HEAD (or --head HEAD) with HEAD. When production
      Java files changed (gametest/**, *Tests.java, package-info.java and module-info.java
      excluded; deletions count), require at least one added test method with a @GameTest
      annotation under src/main/java; otherwise FAIL. The method key is its name and
      parameter types, so renaming a parameter, moving or renaming a file, or changing
      only an annotation is not a new test. Comments, strings, text blocks and character
      literals are ignored; a qualified @net.minecraft.gametest.framework.GameTest is
      handled. When only docs, scripts, tests or package metadata changed, print SKIP
      with the reason instead of a pass. BASE and HEAD are exact commits; the workflow
      passes the pull request's base and head SHAs.
  --unit-coverage PCT
      SKIP when src/test/java is absent; otherwise FAIL when PCT is below unitCoverageMin.

Exit codes: 0 PASS or SKIP, 1 budget FAIL, 2 usage or configuration error.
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
    --head)
      [ $# -ge 2 ] || usage_error "--head needs a commit"
      head_arg="$2"
      shift 2
      ;;
    --class-share|--pool|--require-new-gametest|--unit-coverage)
      [ -z "$mode" ] || usage_error "only one check can run per invocation (already selected --$mode)"
      mode="${1#--}"
      if [ "$mode" = "class-share" ]; then
        shift
      else
        [ $# -ge 2 ] || usage_error "$1 needs an argument"
        mode_arg="$2"
        shift 2
      fi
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
if [ -n "$head_arg" ] && [ "$mode" != "require-new-gametest" ]; then
  usage_error "--head is only valid with --require-new-gametest"
fi
[ -d "$root" ] || usage_error "root directory not found: $root"
root="$(cd "$root" && pwd)"

if [ ! -f "$parser" ]; then
  config_error "Java parser not found: $parser"
fi

threshold_file="$root/gradle.properties"
[ -f "$threshold_file" ] || config_error "gradle.properties not found under $root"

# Reads and validates one threshold from gradle.properties into threshold_value.
# ALLOW_ZERO is yes for thresholds where 0 is a valid floor. MULTIPLE_OF_FIVE is yes
# for percent thresholds; the pool floor is an exact count and has no such rule.
# Validation errors exit from the main shell, so callers must not call this in $(...).
threshold_value=""
require_threshold() {
  local key="$1" allow_zero="$2" multiple_of_five="$3" value
  value=$(sed -n "s/^[[:space:]]*${key}[[:space:]]*=[[:space:]]*\([^[:space:]#]*\).*/\1/p" "$threshold_file" | tail -n 1)
  [ -n "$value" ] || config_error "$key is missing in $threshold_file"
  case "$value" in
    *[!0-9]*) config_error "$key=$value is not a non-negative integer" ;;
  esac
  value=$((10#$value))
  if [ "$value" -eq 0 ] && [ "$allow_zero" != "yes" ]; then
    if [ "$multiple_of_five" = "yes" ]; then
      config_error "$key=0 is not allowed; it must be a positive multiple of 5"
    fi
    config_error "$key=0 is not allowed; it must be a positive integer"
  fi
  if [ "$multiple_of_five" = "yes" ] && [ $(( value % 5 )) -ne 0 ]; then
    config_error "$key=$value is not a multiple of 5; thresholds are multiples of 5"
  fi
  threshold_value="$value"
}

check_class_share() {
  local dir="$root/src/main/java" min total tests share
  command -v python3 >/dev/null 2>&1 || config_error "python3 is required for --class-share"
  [ -d "$dir" ] || config_error "no src/main/java under $root"
  require_threshold gameTestClassShareMin no yes
  min="$threshold_value"
  total=$(find "$dir" -type f -name '*.java' ! -name 'package-info.java' ! -name 'module-info.java' | wc -l | tr -d ' ')
  [ "$total" -gt 0 ] || config_error "no Java files under $dir"
  tests=$(python3 "$parser" class-share "$root") || config_error "could not parse Java files under $dir"
  case "$tests" in
    ''|*[!0-9]*) config_error "could not count Java files declaring @GameTest" ;;
  esac
  share=$(( tests * 100 / total ))
  printf 'test-budget: class share\n'
  printf '  root: %s\n' "$root"
  printf '  Java files under src/main/java (package-info/module-info excluded): %s\n' "$total"
  printf '  files declaring @GameTest: %s\n' "$tests"
  printf '  class share: %s%% (%s/%s)\n' "$share" "$tests" "$total"
  printf '  gameTestClassShareMin: %s%%\n' "$min"
  if [ "$share" -lt "$min" ]; then
    printf 'FAIL: class share %s%% < %s%% (gameTestClassShareMin)\n' "$share" "$min"
    return 1
  fi
  printf 'PASS: class share %s%% >= %s%% (gameTestClassShareMin)\n' "$share" "$min"
  return 0
}

check_pool() {
  local min pool
  case "$mode_arg" in
    ''|*[!0-9]*) usage_error "--pool needs a non-negative integer, got '$mode_arg'" ;;
  esac
  pool=$((10#$mode_arg))
  require_threshold gameTestPoolMin no no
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

check_unit_coverage() {
  local min pct test_dir="$root/src/test/java"
  case "$mode_arg" in
    ''|*[!0-9]*) usage_error "--unit-coverage needs a percentage, got '$mode_arg'" ;;
  esac
  pct=$((10#$mode_arg))
  [ "$pct" -le 100 ] || usage_error "--unit-coverage must be between 0 and 100, got $pct"
  require_threshold unitCoverageMin yes yes
  min="$threshold_value"
  printf 'test-budget: unit coverage\n'
  printf '  unitCoverageMin: %s%%\n' "$min"
  if [ ! -d "$test_dir" ]; then
    printf 'SKIP: %s is absent; unit tests do not exist yet, unitCoverageMin=%s is reserved for JaCoCo\n' "$test_dir" "$min"
    return 0
  fi
  printf '  unit coverage: %s%%\n' "$pct"
  if [ "$pct" -lt "$min" ]; then
    printf 'FAIL: unit coverage %s%% < %s%% (unitCoverageMin)\n' "$pct" "$min"
    return 1
  fi
  printf 'PASS: unit coverage %s%% >= %s%% (unitCoverageMin)\n' "$pct" "$min"
  return 0
}

check_require_new_gametest() {
  local base head merge changed_file prod_list added path n
  command -v git >/dev/null 2>&1 || config_error "git is not available"
  command -v python3 >/dev/null 2>&1 || config_error "python3 is required for --require-new-gametest"
  git -C "$root" rev-parse --git-dir >/dev/null 2>&1 || config_error "not a git repository: $root"
  base=$(git -C "$root" rev-parse --verify --quiet "${mode_arg}^{commit}") || config_error "BASE is not a commit: $mode_arg"
  if [ -n "$head_arg" ]; then
    head=$(git -C "$root" rev-parse --verify --quiet "${head_arg}^{commit}") || config_error "HEAD is not a commit: $head_arg"
  else
    head=$(git -C "$root" rev-parse --verify --quiet HEAD) || config_error "HEAD is not a commit in $root"
  fi
  merge=$(git -C "$root" merge-base "$base" "$head") || config_error "no merge base for $base and $head"
  printf 'test-budget: new GameTest requirement\n'
  printf '  root: %s\n' "$root"
  printf '  base: %s\n' "$base"
  printf '  head: %s\n' "$head"
  printf '  merge base: %s\n' "$merge"
  changed_file=$(mktemp "${TMPDIR:-/tmp}/test-budget-diff.XXXXXX") || config_error "could not create a temporary file"
  if ! git -C "$root" diff --no-renames -z --name-only --diff-filter=ACMRD "$merge" "$head" -- 'src/main/java' > "$changed_file"; then
    rm -f "$changed_file"
    config_error "git diff failed for $merge..$head"
  fi
  prod_list=""
  while IFS= read -r -d '' path; do
    [ -n "$path" ] || continue
    case "$path" in
      src/main/java/dev/aicompanion/gametest/*) continue ;;
      src/main/java/*Tests.java) continue ;;
      src/main/java/*package-info.java) continue ;;
      src/main/java/*module-info.java) continue ;;
      src/main/java/*.java) prod_list="$prod_list$path"$'\n' ;;
    esac
  done < "$changed_file"
  rm -f "$changed_file"
  if [ -z "$prod_list" ]; then
    printf '  production Java files changed: none\n'
    printf 'SKIP: no production Java files changed between %s and %s (only docs, scripts, tests or package metadata); a new @GameTest is not required\n' "$merge" "$head"
    return 0
  fi
  printf '  production Java files changed:\n'
  printf '%s' "$prod_list" | while IFS= read -r path; do
    [ -n "$path" ] && printf '    %s\n' "$path"
  done
  n=$(python3 "$parser" added "$root" "$merge" "$head") || config_error "could not parse test methods between $merge and $head"
  case "$n" in
    ''|*[!0-9]*) config_error "could not count test methods between $merge and $head" ;;
  esac
  added=$n
  printf '  added test methods: %s\n' "$added"
  if [ "$added" -ge 1 ]; then
    printf 'PASS: production Java changed and %s added test method(s) found\n' "$added"
    return 0
  fi
  printf 'FAIL: production Java changed but no test method was added between %s and %s\n' "$merge" "$head"
  return 1
}

case "$mode" in
  class-share) check_class_share ;;
  pool) check_pool ;;
  require-new-gametest) check_require_new_gametest ;;
  unit-coverage) check_unit_coverage ;;
esac
exit $?
