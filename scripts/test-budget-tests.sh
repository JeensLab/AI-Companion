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

# write_java PATH yes|no - a file with or without a @GameTest method.
write_java() {
  local path="$1" gametest="$2" class
  class="$(basename "$path" .java)"
  mkdir -p "$(dirname "$path")"
  if [ "$gametest" = yes ]; then
    {
      printf 'package dev.aicompanion.fixture;\n\n'
      printf 'final class %s {\n' "$class"
      printf '    @GameTest(template = "empty")\n'
      printf '    void test() {}\n}\n'
    } > "$path"
  else
    printf 'package dev.aicompanion.fixture;\n\nfinal class %s {}\n' "$class" > "$path"
  fi
}

# make_share_fixture NAME TOTAL TESTS THRESHOLD - prints the fixture directory.
make_share_fixture() {
  local name="$1" total="$2" tests="$3" threshold="$4" dir i
  dir="$(new_fixture "$name" "gameTestClassShareMin=$threshold" "gameTestPoolMin=3273" "unitCoverageMin=0")"
  for i in $(seq 1 "$total"); do
    if [ "$i" -le "$tests" ]; then
      write_java "$dir/src/main/java/dev/aicompanion/gametest/Fixture$i.java" yes
    else
      write_java "$dir/src/main/java/dev/aicompanion/gametest/Fixture$i.java" no
    fi
  done
  printf '%s\n' "$dir"
}

# make_git_fixture NAME THRESHOLD_LINES... - prints the fixture directory with one base commit.
make_git_fixture() {
  local name="$1" dir
  shift
  dir="$(new_fixture "$name" "$@")"
  git -C "$dir" init -q
  git -C "$dir" symbolic-ref HEAD refs/heads/main
  git -C "$dir" config user.email test-budget@example.com
  git -C "$dir" config user.name "Test Budget"
  write_java "$dir/src/main/java/dev/aicompanion/entity/CompanionThing.java" no
  git -C "$dir" add -A
  git -C "$dir" commit -q -m base
  printf '%s\n' "$dir"
}

commit_all() { # DIR MESSAGE
  git -C "$1" add -A
  git -C "$1" commit -q -m "$2"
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

# --- class share -------------------------------------------------------------------------------

d="$(make_share_fixture share-pass 10 5 40)"
check "class share pass (5 of 10, floor 40)" 0 '^PASS: class share 50% >= 40%' \
  bash "$budget" --root "$d" --class-share

d="$(make_share_fixture share-fail 10 4 45)"
check "class share fail (4 of 10, floor 45)" 1 '^FAIL: class share 40% < 45%' \
  bash "$budget" --root "$d" --class-share

d="$(new_fixture share-zero gameTestClassShareMin=0 gameTestPoolMin=3273 unitCoverageMin=0)"
write_java "$d/src/main/java/dev/aicompanion/gametest/Fixture.java" yes
check "class share rejects floor 0" 2 'gameTestClassShareMin=0 is not allowed' \
  bash "$budget" --root "$d" --class-share

d="$(make_share_fixture share-not-multiple 10 5 42)"
check "class share rejects floor 42" 2 'gameTestClassShareMin=42 is not a multiple of 5' \
  bash "$budget" --root "$d" --class-share

d="$(make_share_fixture share-metadata 4 2 45)"
printf '/**\n * Docs: {@code @GameTest} methods live in the other files.\n */\npackage dev.aicompanion.gametest;\n' \
  > "$d/src/main/java/dev/aicompanion/gametest/package-info.java"
printf 'module dev.aicompanion {}\n' > "$d/src/main/java/module-info.java"
check "class share excludes package-info and module-info (a javadoc mention is not a test)" 0 '^PASS: class share 50% >= 45%' \
  bash "$budget" --root "$d" --class-share

# --- unit coverage -----------------------------------------------------------------------------

d="$(new_fixture unit-skip gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
check "unit coverage skips without src/test/java" 0 '^SKIP: .*src/test/java is absent' \
  bash "$budget" --root "$d" --unit-coverage 0

d="$(new_fixture unit-bad-floor gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=3)"
check "unit coverage rejects floor 3" 2 'unitCoverageMin=3 is not a multiple of 5' \
  bash "$budget" --root "$d" --unit-coverage 3

d="$(new_fixture unit-pass gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
mkdir -p "$d/src/test/java"
check "unit coverage pass (0, floor 0)" 0 '^PASS: unit coverage 0% >= 0%' \
  bash "$budget" --root "$d" --unit-coverage 0

d="$(new_fixture unit-fail gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=10)"
mkdir -p "$d/src/test/java"
check "unit coverage fail (5, floor 10)" 1 '^FAIL: unit coverage 5% < 10%' \
  bash "$budget" --root "$d" --unit-coverage 5

# --- require a new @GameTest -------------------------------------------------------------------

d="$(make_git_fixture new-gametest-pass gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 1; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
write_java "$d/src/main/java/dev/aicompanion/gametest/CompanionNewTests.java" yes
commit_all "$d" "production change with a new test"
check "new @GameTest pass (production change plus test)" 0 '^PASS: production Java changed and 1 added test method' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-fail gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\n/**\n * Mention only: {@code @GameTest} lives in the gametest package.\n */\nfinal class CompanionThing {\n    int value() { return 1; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
commit_all "$d" "production change without a test"
check "new @GameTest fail (production change, only a comment mention)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-skip-docs gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
base="$(git -C "$d" rev-parse HEAD)"
mkdir -p "$d/docs"
printf 'note\n' > "$d/docs/note.md"
commit_all "$d" "docs only"
check "new @GameTest skip (docs only)" 0 '^SKIP: no production Java files changed' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-skip-tests gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
base="$(git -C "$d" rev-parse HEAD)"
write_java "$d/src/main/java/dev/aicompanion/gametest/CompanionOnlyTests.java" yes
commit_all "$d" "tests only"
check "new @GameTest skip (tests only)" 0 '^SKIP: no production Java files changed' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-holder gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 1; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
printf 'package dev.aicompanion.gametest;\n\n@GameTestHolder(AICompanionMod.MOD_ID)\nfinal class CompanionHolder {}\n' \
  > "$d/src/main/java/dev/aicompanion/gametest/CompanionHolder.java"
commit_all "$d" "production change and a holder only"
check "new @GameTest fail (a @GameTestHolder is not a test)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-package-info gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n' > "$d/src/main/java/dev/aicompanion/entity/package-info.java"
commit_all "$d" "package metadata only"
check "new @GameTest skip (package-info only)" 0 '^SKIP: no production Java files changed' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

# --- edge cases from review ---------------------------------------------------------------

d="$(make_git_fixture new-gametest-delete gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
base="$(git -C "$d" rev-parse HEAD)"
git -C "$d" rm -q src/main/java/dev/aicompanion/entity/CompanionThing.java
commit_all "$d" "delete production file"
check "new @GameTest fail (deleted production file counts)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-timeout gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionExistingTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class CompanionExistingTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    void existing() {}
}
EOF
commit_all "$d" "existing test"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 2; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
sed -i 's/timeoutTicks = 100/timeoutTicks = 200/' "$d/src/main/java/dev/aicompanion/gametest/CompanionExistingTests.java"
commit_all "$d" "production change and annotation timeout change"
check "new @GameTest fail (only an annotation timeout changed)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-comment gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 3; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCommentedTests.java" <<'EOF'
package dev.aicompanion.gametest;

/*
 * @GameTest(template = "empty")
 */
final class CompanionCommentedTests {}
EOF
commit_all "$d" "production change and a commented annotation"
check "new @GameTest fail (annotation inside a block comment)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-qualified gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 4; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionQualifiedTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class CompanionQualifiedTests {
    @net.minecraft.gametest.framework.GameTest(template = "empty")
    void qualified() {}
}
EOF
commit_all "$d" "production change and a qualified annotation"
check "new @GameTest pass (qualified annotation)" 0 '^PASS: production Java changed and 1 added test method' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(new_fixture share-comment gameTestClassShareMin=60 gameTestPoolMin=3273 unitCoverageMin=0)"
write_java "$d/src/main/java/dev/aicompanion/gametest/RealTests.java" yes
cat > "$d/src/main/java/dev/aicompanion/gametest/CommentOnly.java" <<'EOF'
package dev.aicompanion.gametest;

/*
 * @GameTest(template = "empty")
 */
final class CommentOnly {}
EOF
check "class share ignores an annotation inside a block comment" 1 '^FAIL: class share 50% < 60%' \
  bash "$budget" --root "$d" --class-share

d="$(new_fixture share-qualified gameTestClassShareMin=50 gameTestPoolMin=3273 unitCoverageMin=0)"
write_java "$d/src/main/java/dev/aicompanion/gametest/NoTests.java" no
cat > "$d/src/main/java/dev/aicompanion/gametest/QualifiedTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class QualifiedTests {
    @net.minecraft.gametest.framework.GameTest(template = "empty")
    void qualified() {}
}
EOF
check "class share recognizes a qualified @GameTest" 0 '^PASS: class share 50% >= 50%' \
  bash "$budget" --root "$d" --class-share

d="$(make_git_fixture new-gametest-comment-boundaries gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCommentedTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class CompanionCommentedTests {
    /*
     * Existing comment.
     */
    void existing() {}
}
EOF
commit_all "$d" "existing test file with a block comment"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 5; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCommentedTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class CompanionCommentedTests {
    /*
     * @GameTest(template = "empty")
     * public static void example(GameTestHelper h) { h.succeed(); }
     */
    void existing() {}
}
EOF
commit_all "$d" "production change with a commented example"
check "new @GameTest fail (annotation and method inside an existing block comment)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-multiline gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 6; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionMultilineTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class CompanionMultilineTests {
    @net.minecraft.gametest.framework.GameTest(
        template = "empty",
        timeoutTicks = 200
    )
    public static void real(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "production change with a multiline annotation"
check "new @GameTest pass (multiline qualified annotation)" 0 '^PASS: production Java changed and 1 added test method' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-parent gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
main_base="$(git -C "$d" rev-parse HEAD)"
git -C "$d" switch -c parent
write_java "$d/src/main/java/dev/aicompanion/gametest/CompanionParentTests.java" yes
commit_all "$d" "parent test"
parent="$(git -C "$d" rev-parse HEAD)"
git -C "$d" switch -c child
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 7; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
commit_all "$d" "child production change"
check "new @GameTest fail (parent branch test is not credited to the child)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$parent"
check "new @GameTest pass (main base sees the parent test)" 0 '^PASS: production Java changed and 1 added test method' \
  bash "$budget" --root "$d" --require-new-gametest "$main_base"

d="$(make_git_fixture new-gametest-param-name gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/OreTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class OreTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void existing(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing test"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class Ore {\n    int value() { return 2; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/Ore.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/OreTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class OreTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void existing(GameTestHelper helper) { helper.succeed(); }
}
EOF
commit_all "$d" "rename a parameter only"
check "new @GameTest fail (renamed parameter is not a new test)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-renamed-file gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/OreTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class OreTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void existing(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing test"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class Ore {\n    int value() { return 3; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/Ore.java"
git -C "$d" mv src/main/java/dev/aicompanion/gametest/OreTests.java src/main/java/dev/aicompanion/gametest/IronTests.java
sed -i 's/class OreTests/class IronTests/' "$d/src/main/java/dev/aicompanion/gametest/IronTests.java"
commit_all "$d" "rename the test file and class"
check "new @GameTest fail (a moved test is not a new test)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-void-newline gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/OreTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class OreTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void existing(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing test"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class Ore {\n    int value() { return 4; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/Ore.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/OreTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class OreTests {
    static final char Q = '"';

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void existing(GameTestHelper h) { h.succeed(); }

    @net.minecraft.gametest.framework.GameTest(
        template = "empty",
        timeoutTicks = 200
    )
    public static void
        realOne(GameTestHelper h) { h.succeed(); }

    @net.minecraft.gametest.framework.GameTest(template = "empty", timeoutTicks = 200)
    public static void realTwo(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "add a method split after void and a char literal"
check "new @GameTest pass (void on a later line and a char literal)" 0 '^PASS: production Java changed and 2 added test method' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(new_fixture share-textblock gameTestClassShareMin=50 gameTestPoolMin=3273 unitCoverageMin=0)"
write_java "$d/src/main/java/dev/aicompanion/gametest/NoTests.java" no
cat > "$d/src/main/java/dev/aicompanion/gametest/TextBlockExample.java" <<'EOF'
package dev.aicompanion.gametest;

final class TextBlockExample {
    String example = """
        @GameTest(template = "empty")
        public static void example(GameTestHelper h) { h.succeed(); }
        """;
}
EOF
check "class share ignores a @GameTest example inside a text block" 1 '^FAIL: class share 0% < 50%' \
  bash "$budget" --root "$d" --class-share

d="$(make_git_fixture new-gametest-diverged gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/OreTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class OreTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void existing(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing test"
base="$(git -C "$d" rev-parse HEAD)"
git -C "$d" switch -c target
cat > "$d/src/main/java/dev/aicompanion/gametest/OreTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class OreTests {
}
EOF
commit_all "$d" "target branch removes the old test"
target="$(git -C "$d" rev-parse HEAD)"
git -C "$d" switch -c pr "$base"
printf 'package dev.aicompanion.entity;\n\nfinal class Ore {\n    int value() { return 5; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/Ore.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/OreTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class OreTests {
    // The PR changes only this comment in the test file.
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void existing(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "PR changes production and a test comment"
pr="$(git -C "$d" rev-parse HEAD)"
check "new @GameTest fail (a test deleted only on the target branch is not new)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$target"
check "new @GameTest fail with --head (same merge base and exact PR head)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$target" --head "$pr"

# --- the three remaining counting cases (the review, 396) --------------------------------------

d="$(make_git_fixture new-gametest-parameter-fqn gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/OreTests.java" <<'EOF'
package dev.aicompanion.gametest;

import net.minecraft.gametest.framework.GameTestHelper;

final class OreTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void existing(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing test with an imported helper"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class Ore {\n    int value() { return 6; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/Ore.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/OreTests.java" <<'EOF'
package dev.aicompanion.gametest;

import net.minecraft.gametest.framework.GameTestHelper;

final class OreTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void existing(net.minecraft.gametest.framework.GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "spell the parameter type fully"
check "new @GameTest fail (qualified parameter type is the imported type)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-annotation-space gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/OreTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class OreTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void existing(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing test"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class Ore {\n    int value() { return 7; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/Ore.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/OreTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class OreTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void existing(GameTestHelper h) { h.succeed(); }

    @ GameTest(template = "empty")
    public static void real(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "add a real test with a space after @"
check "new @GameTest pass (space after @ is allowed)" 0 '^PASS: production Java changed and 1 added test method' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(new_fixture share-textblock-escaped gameTestClassShareMin=50 gameTestPoolMin=3273 unitCoverageMin=0)"
write_java "$d/src/main/java/dev/aicompanion/gametest/NoTests.java" no
cat > "$d/src/main/java/dev/aicompanion/gametest/TextBlockExample.java" <<'EOF'
package dev.aicompanion.gametest;

final class TextBlockExample {
    static final String example = """
        \"""
        @GameTest(template="empty") public static void example(GameTestHelper h) { h.succeed(); }
        """;
}
EOF
check "class share ignores a @GameTest example in an escaped text block" 1 '^FAIL: class share 0% < 50%' \
  bash "$budget" --root "$d" --class-share

d="$(make_git_fixture new-gametest-textblock-escaped gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/OreTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class OreTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void existing(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing test"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class Ore {\n    int value() { return 8; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/Ore.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/OreTests.java" <<'EOF'
package dev.aicompanion.gametest;

final class OreTests {
    static final String example = """
        \"""
        @GameTest(template="empty") public static void example(GameTestHelper h) { h.succeed(); }
        """;

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void existing(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "add only an escaped text block"
check "new @GameTest fail (an escaped text block is no test method)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

# --- wildcard package imports (the review, 396) -----------------------------------------------

d="$(make_git_fixture new-gametest-wildcard-fqn gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import dev.aicompanion.*;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.*;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }

    @GameTest(template = "empty")
    public static void second(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing tests with several wildcard package imports"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 9; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import dev.aicompanion.*;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.*;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(net.minecraft.gametest.framework.GameTestHelper h) { h.succeed(); }

    @GameTest(template = "empty")
    public static void second(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "spell one parameter fully beside several wildcard imports"
check "new @GameTest fail (several wildcard imports and a qualified parameter are one type)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-wildcard-explicit gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import dev.aicompanion.*;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.*;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }

    @GameTest(template = "empty")
    public static void second(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing tests with several wildcard package imports"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 10; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import dev.aicompanion.*;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.gametest.framework.GameTestHelper;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }

    @GameTest(template = "empty")
    public static void second(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "add only an explicit import beside several wildcard imports"
check "new @GameTest fail (an explicit import beside several wildcard imports adds no test)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-wildcard-new-method gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import dev.aicompanion.*;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.*;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }

    @GameTest(template = "empty")
    public static void second(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing tests with several wildcard package imports"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 11; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import dev.aicompanion.*;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.*;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }

    @GameTest(template = "empty")
    public static void second(GameTestHelper h) { h.succeed(); }

    @GameTest(template = "empty")
    public static void fresh(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "add a real test method beside several wildcard imports"
check "new @GameTest pass (a real new method beside several wildcard imports is counted)" 0 '^PASS: production Java changed and 1 added test method' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

# --- replacing a package import with explicit imports (the review, 396) -------------------------

d="$(make_git_fixture new-gametest-import-replaced gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import dev.aicompanion.*;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.*;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }

    @GameTest(template = "empty")
    public static void second(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing tests with a package wildcard import"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 12; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import dev.aicompanion.*;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }

    @GameTest(template = "empty")
    public static void second(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "replace the package import with explicit imports"
check "new @GameTest fail (replacing a package import with explicit imports adds no test)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-import-wildcard gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import dev.aicompanion.*;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }

    @GameTest(template = "empty")
    public static void second(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing tests with explicit imports"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 13; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import dev.aicompanion.*;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.*;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }

    @GameTest(template = "empty")
    public static void second(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "replace explicit imports with a package import"
check "new @GameTest fail (replacing explicit imports with a package import adds no test)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-import-new-method gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import dev.aicompanion.*;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.*;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }

    @GameTest(template = "empty")
    public static void second(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing tests with a package wildcard import"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 14; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import dev.aicompanion.*;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }

    @GameTest(template = "empty")
    public static void second(GameTestHelper h) { h.succeed(); }

    @GameTest(template = "empty")
    public static void fresh(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "replace the package import and add one real test"
check "new @GameTest pass (replacing imports with one real new method counts one)" 0 '^PASS: production Java changed and 1 added test method' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

# --- duplicate signatures, import formatting, renames and Cyrillic paths (the review, 396) -----

d="$(make_git_fixture new-gametest-signature-count gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/FirstTests.java" <<'EOF'
package dev.aicompanion.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

final class FirstTests {
    @GameTest(template = "empty")
    public static void shared(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing test in the first file"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 20; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/SecondTests.java" <<'EOF'
package dev.aicompanion.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

final class SecondTests {
    @GameTest(template = "empty")
    public static void shared(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "the same signature added in a second test file"
check "new @GameTest pass (a second file with the same signature counts one more test)" 0 '^PASS: production Java changed and 1 added test method' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-import-one-line gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing imports on separate lines"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 21; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import net.minecraft.gametest.framework.GameTest; import net.minecraft.gametest.framework.GameTestHelper;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "imports on one line"
check "new @GameTest fail (two imports on one line are still the same imports)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-import-comment gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "existing imports"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 22; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/CompanionCharacterTests.java" <<'EOF'
package dev.aicompanion.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework./* test */GameTestHelper;

final class CompanionCharacterTests {
    @GameTest(template = "empty")
    public static void existing(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "a comment between the package dot and the imported class"
check "new @GameTest fail (a comment inside an import does not hide the type)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-production-renamed gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
cat > "$d/src/main/java/dev/aicompanion/entity/Ore.java" <<'EOF'
package dev.aicompanion.entity;

final class Ore {
    int x = 0;
}
EOF
commit_all "$d" "existing production file"
base="$(git -C "$d" rev-parse HEAD)"
rm "$d/src/main/java/dev/aicompanion/entity/Ore.java"
mkdir -p "$d/src/main/java/dev/aicompanion/gametest"
cat > "$d/src/main/java/dev/aicompanion/gametest/Ore.java" <<'EOF'
package dev.aicompanion.gametest;

final class Ore {
    int x = 1;
}
EOF
commit_all "$d" "move the production file into the test package"
check "new @GameTest fail (a production file renamed into the test package is still a production change)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-cyrillic-production gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
base="$(git -C "$d" rev-parse HEAD)"
mkdir -p "$d/src/main/java/dev/aicompanion/entity"
cat > "$d/src/main/java/dev/aicompanion/entity/Руда.java" <<'EOF'
package dev.aicompanion.entity;

final class Руда {
    int value = 1;
}
EOF
commit_all "$d" "add a Cyrillic production file"
check "new @GameTest fail (a Cyrillic production file path is read from the diff)" 1 '^FAIL: production Java changed but no test method was added' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

d="$(make_git_fixture new-gametest-cyrillic-test gameTestClassShareMin=40 gameTestPoolMin=3273 unitCoverageMin=0)"
base="$(git -C "$d" rev-parse HEAD)"
printf 'package dev.aicompanion.entity;\n\nfinal class CompanionThing {\n    int value() { return 23; }\n}\n' \
  > "$d/src/main/java/dev/aicompanion/entity/CompanionThing.java"
cat > "$d/src/main/java/dev/aicompanion/gametest/НовыеTests.java" <<'EOF'
package dev.aicompanion.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

final class НовыеTests {
    @GameTest(template = "empty")
    public static void fresh(GameTestHelper h) { h.succeed(); }
}
EOF
commit_all "$d" "add a Cyrillic test file with one real test"
check "new @GameTest pass (a Cyrillic test file path is read from ls-tree)" 0 '^PASS: production Java changed and 1 added test method' \
  bash "$budget" --root "$d" --require-new-gametest "$base"

# --- usage and configuration -------------------------------------------------------------------

check "--help exits 0" 0 '^Usage:' bash "$budget" --help
check "unknown argument exits 2" 2 'unknown argument' bash "$budget" --no-such-check
check "no check exits 2" 2 'no check selected' bash "$budget"
check "missing root exits 2" 2 'root directory not found' bash "$budget" --root "$work/absent" --class-share

# The missing-threshold fixture needs a gradle.properties without the key.
mkdir -p "$work/missing-key"
printf '# no thresholds\n' > "$work/missing-key/gradle.properties"
check "missing threshold exits 2" 2 'gameTestPoolMin is missing' bash "$budget" --root "$work/missing-key" --pool 3273

printf '\n%d passed, %d failed\n' "$passed" "$failed"
[ "$failed" -eq 0 ]
