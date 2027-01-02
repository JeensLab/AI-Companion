#!/usr/bin/env python3
"""Run with python3 scripts/check-gametest-attempt-tests.py."""

from pathlib import Path
import subprocess
import sys
import tempfile
import unittest


CHECK = Path(__file__).with_name("check-gametest-attempt.py")
SELECTION = "Game test selection: pool=50 selected=3 pool-required=50 selected-required=3 repeat=1\n"
DONE = "[minecraft/GameTestServer]: ========= 3 GAME TESTS COMPLETE IN 1 s =========\n"
PASS = "[minecraft/GameTestServer]: All 3 required tests passed :)\n"
FAIL = "[minecraft/LogTestReporter]: guard#2 failed at 10, 20, 30! Target was null\n"


class AttemptTests(unittest.TestCase):
    def check(self, log, code=0, expected=None, report=None):
        args = [sys.executable, str(CHECK), str(code)]
        if expected is not None:
            args.append(str(expected))
        if report is not None:
            args.extend(["--report", str(report)])
        return subprocess.run(args, text=True, input=log, capture_output=True)

    def test_shard_and_endurance(self):
        for expected in (None, 3):
            self.assertEqual(self.check(SELECTION + DONE + PASS, expected=expected).returncode, 0)

    def test_retry_starts_at_the_new_selection(self):
        red = SELECTION + FAIL + DONE + "1 required tests failed :(\n"
        self.assertEqual(self.check(red + SELECTION + DONE + PASS).returncode, 0)
        self.assertNotEqual(self.check(SELECTION + DONE + PASS + red).returncode, 0)

    def test_incomplete_or_contradictory(self):
        for log in ("", SELECTION + PASS, DONE + PASS, SELECTION + DONE, SELECTION + PASS + DONE,
                    SELECTION + DONE + PASS.replace("All 3", "All 2"),
                    SELECTION + DONE.replace("3 GAME", "1 GAME") + PASS,
                    SELECTION + DONE + PASS + SELECTION, SELECTION + FAIL + DONE + PASS):
            with self.subTest(log=log):
                self.assertNotEqual(self.check(log).returncode, 0)

    def test_exit_and_endurance_count(self):
        log = SELECTION + DONE + PASS
        self.assertNotEqual(self.check(log, code=1).returncode, 0)
        self.assertNotEqual(self.check(log, expected=4).returncode, 0)

    def test_replay_prints_the_cause_and_base_method_once(self):
        result = self.check(SELECTION + FAIL + FAIL + DONE + "1 required tests failed :(\n", code=1)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("passed 2/3", result.stdout)
        self.assertIn("Target was null", result.stdout)
        self.assertIn('"-PgameTestMethods=guard"', result.stdout)
        self.assertIn('"-PgameTestRepeat=16"', result.stdout)
        self.assertNotIn("-PgameTestMethods=guard#", result.stdout)

    def test_report_keeps_only_selection_totals_and_failed_names(self):
        with tempfile.TemporaryDirectory() as tmp:
            report = Path(tmp) / "report.log"
            result = self.check(SELECTION + "private chat line\n" + FAIL + DONE + "1 required tests failed :(\n",
                                code=1, report=report)
            self.assertNotEqual(result.returncode, 0)
            text = report.read_text(encoding="utf-8")
            self.assertIn("Game test selection: pool=50 selected=3 pool-required=50 selected-required=3", text)
            self.assertIn("1 required tests failed", text)
            self.assertIn("failed guard", text)
            self.assertNotIn("private chat line", text)
            self.assertNotIn("Target was null", text)
            result = self.check(SELECTION + DONE + PASS, report=report)
            self.assertEqual(result.returncode, 0)
            text = report.read_text(encoding="utf-8")
            self.assertIn("All 3 required tests passed", text)
            self.assertIn("selected-required=3", text)


if __name__ == "__main__":
    unittest.main()
