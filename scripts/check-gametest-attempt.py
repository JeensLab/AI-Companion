#!/usr/bin/env python3
"""Check one GameTest attempt from stdin, before CI decides whether to retry."""

from pathlib import Path
import re
import sys


def check(lines, exit_code, expected=None, report=None):
    selected = complete = passed = failed = None
    selection_text = None
    failures = {}
    for line in lines:
        if "Game test selection:" in line:
            selection = re.search(r"Game test selection: pool=\d+ selected=\d+ pool-required=\d+ selected-required=\d+", line)
            selection_text = selection.group(0) if selection else None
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

    if report:
        # Only the selection line, the totals and the failed test names leave CI; the full game log never does.
        kept = []
        if selection_text:
            kept.append(selection_text)
        if complete is not None:
            kept.append(f"Game tests completed: {complete}")
        if passed is not None:
            kept.append(f"All {passed} required tests passed")
        if failed is not None:
            kept.append(f"{failed} required tests failed")
        for method in failures:
            kept.append(f"failed {method}")
        Path(report).write_text("\n".join(kept) + ("\n" if kept else ""), encoding="utf-8")

    ok = (exit_code == 0 and selected and selected == complete == passed and not failures and failed is None
          and (expected is None or selected == expected))
    if ok:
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
    args = sys.argv[1:]
    report = None
    if "--report" in args:
        index = args.index("--report")
        if index + 1 >= len(args):
            sys.exit("--report needs a path")
        report = args[index + 1]
        del args[index:index + 2]
    if not args:
        sys.exit("usage: check-gametest-attempt.py EXIT_CODE [EXPECTED] [--report PATH]")
    expected_count = int(args[1]) if len(args) > 1 else None
    sys.exit(0 if check(sys.stdin, int(args[0]), expected_count, report) else 1)
