#!/usr/bin/env python3
"""Check one GameTest attempt from stdin, before CI decides whether to retry."""

import re
import sys


def check(lines, exit_code, expected=None):
    selected = complete = passed = None
    failed = None
    failures = {}
    for line in lines:
        if "Game test selection:" in line:
            match = re.search(r"selected-required=(\d+)", line)
            selected = int(match[1]) if match else None
            complete = passed = failed = None
            failures.clear()
        elif "LogTestReporter" in line:
            match = re.search(r"\]: ([\w.]+)(?:#\d+)? failed at .*?! (.*)", line)
            if match:
                failures.setdefault(match[1], match[2][:200])
        elif "GAME TESTS COMPLETE" in line:
            match = re.search(r"(\d+) GAME TESTS COMPLETE", line)
            complete = int(match[1]) if match else None
            passed = None
        elif "required tests failed" in line and complete is not None:
            match = re.search(r"(\d+) required tests failed", line)
            failed = int(match[1]) if match else None
        elif "required tests passed" in line and complete is not None:
            match = re.search(r"All (\d+) required tests passed", line)
            passed = int(match[1]) if match else None

    if (exit_code == 0 and selected and selected == complete == passed and not failures and failed is None
            and (expected is None or selected == expected)):
        return True

    if failed is not None and complete is not None and failed <= complete:
        passed = complete - failed
    print(f"GameTest attempt failed (Gradle exit {exit_code}, selected {selected or '?'}, "
          f"completed {complete or '?'}, passed {passed if passed is not None else '?'}/{expected or selected or '?'})")
    for method, cause in failures.items():
        print(f"  {method}: {cause}")
    if failures:
        print("Replay the failed scenarios locally:")
        methods = ",".join(failures)
        print(f'./gradlew runGameTestServer "-PgameTestMethods={methods}" "-PgameTestRepeat=16" "-PgameTestDirectory=build/repro"')
    return False


if __name__ == "__main__":
    expected_count = int(sys.argv[2]) if len(sys.argv) > 2 else None
    sys.exit(0 if check(sys.stdin, int(sys.argv[1]), expected_count) else 1)
