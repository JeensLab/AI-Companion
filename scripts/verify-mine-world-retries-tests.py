#!/usr/bin/env python3
"""Directory and worktree safety tests for scripts/verify-mine-world-retries.ps1."""

from pathlib import Path
import json
import os
import shlex
import shutil
import stat
import subprocess
import tempfile
import time
import unittest


SCRIPTS = Path(__file__).resolve().parent
SCRIPT = SCRIPTS / "verify-mine-world-retries.ps1"
PWSH = shutil.which("pwsh")
GIT = shutil.which("git")

STUB = r"""param(
    [string]$RunName,
    [string]$Seed,
    [string[]]$Scenarios,
    [switch]$Night
)
$root = Split-Path -Parent $PSScriptRoot
$out = Join-Path $root 'build/diagnostics'
New-Item -ItemType Directory -Force -Path $out | Out-Null
$sleep = 0
if ($env:STUB_SLEEP_SECONDS) { $sleep = [double]$env:STUB_SLEEP_SECONDS }
if ($sleep -gt 0) { Start-Sleep -Milliseconds ([int]($sleep * 1000)) }
if ($env:STUB_STDERR_FAIL) {
    [Console]::Error.WriteLine('World scan failed')
    exit 1
}
$side = ''
$attempt = 0
if ($RunName -match '-(branch|base)-(\d+)$') {
    $side = $Matches[1]
    $attempt = [int]$Matches[2]
}
$plan = if ($side -eq 'branch') { $env:STUB_BRANCH_RESULTS } else { $env:STUB_BASE_RESULTS }
$mark = 'P'
if ($plan -and $attempt -ge 1 -and $attempt -le $plan.Length) {
    $mark = $plan.Substring($attempt - 1, 1)
} elseif ($env:STUB_FAIL) {
    $mark = 'F'
}
$verdict = 'PASS'
$reason = ''
if ($mark -eq 'F') {
    $verdict = 'FAIL'
    $coords = if ($RunName -match 'branch') { '-10, 20, 30' } else { '40, -50, 60' }
    $reason = "stalled for 6000 ticks at $coords"
    [IO.File]::WriteAllText((Join-Path $out "$RunName-stage.txt"), "stage log $RunName`n", [Text.UTF8Encoding]::new($false))
}
$report = [ordered]@{results = @([ordered]@{scenario = $Scenarios[0]; verdict = $verdict; detail = [ordered]@{deaths = 0; reason = $reason}})}
[IO.File]::WriteAllText((Join-Path $out "$RunName-summary.json"), (ConvertTo-Json -InputObject $report -Depth 6), [Text.UTF8Encoding]::new($false))
exit 0
"""


@unittest.skipUnless(PWSH and GIT, "pwsh and git are required")
class RetriesWorktreeSafetyTests(unittest.TestCase):
    def setUp(self):
        self._temp = tempfile.TemporaryDirectory(prefix="mine-world-retries-test-")
        base = Path(self._temp.name)
        self.repo = base / "repo"
        self.tmp_root = base / "tmp"
        self.repo.mkdir()
        self.tmp_root.mkdir()
        self.git(self.repo, "init", "-q", "-b", "main")
        self.git(self.repo, "config", "user.email", "test@example.invalid")
        self.git(self.repo, "config", "user.name", "Test")
        (self.repo / "scripts").mkdir()
        (self.repo / "scripts" / "verify-mine-world.ps1").write_text(STUB, encoding="utf-8", newline="\n")
        (self.repo / ".gitignore").write_text("build/\nrun/\n", encoding="utf-8", newline="\n")
        self.git(self.repo, "add", ".")
        self.git(self.repo, "commit", "-q", "-m", "stub")
        shutil.copyfile(SCRIPT, self.repo / "scripts" / "verify-mine-world-retries.ps1")
        self.foreign = base / "foreign"
        self.git(self.repo, "worktree", "add", "--detach", str(self.foreign), "HEAD")
        (self.foreign / "foreign-marker.txt").write_text("foreign\n", encoding="utf-8", newline="\n")
        self.foreign_marker = self.foreign / "foreign-marker.txt"

    def tearDown(self):
        self._temp.cleanup()

    @staticmethod
    def git(cwd, *args):
        return subprocess.run([GIT, *args], cwd=cwd, text=True, capture_output=True, check=True)

    def env(self, extra=None):
        env = os.environ.copy()
        env["TMPDIR"] = str(self.tmp_root)
        env["TEMP"] = str(self.tmp_root)
        env["TMP"] = str(self.tmp_root)
        if extra:
            env.update(extra)
        return env

    def command(self, run_name, repetitions=1, summary_path=None):
        args = [PWSH, "-NoProfile", "-File", str(self.repo / "scripts" / "verify-mine-world-retries.ps1"),
                "-RunName", run_name, "-BranchCommit", "HEAD", "-BaseCommit", "HEAD"]
        if summary_path is not None:
            args += ["-SummaryPath", str(summary_path)]
        else:
            args += ["-Seeds", "1", "-Scenarios", "descent"]
        args += ["-Repetitions", str(repetitions)]
        return args

    def run_script(self, run_name, extra_env=None, repetitions=1, summary_path=None, timeout=90):
        return subprocess.run(self.command(run_name, repetitions, summary_path), cwd=self.repo,
                              env=self.env(extra_env), text=True, capture_output=True, timeout=timeout)

    def worktrees(self):
        output = self.git(self.repo, "worktree", "list", "--porcelain").stdout
        return {line.split(" ", 1)[1] for line in output.splitlines() if line.startswith("worktree ")}

    def wrapper_git(self, body):
        wrapper_dir = Path(self._temp.name) / "bin"
        wrapper_dir.mkdir(exist_ok=True)
        wrapper = wrapper_dir / "git"
        wrapper.write_text("#!/bin/sh\n" + body + f"\nexec {shlex.quote(GIT)} \"$@\"\n",
                           encoding="utf-8", newline="\n")
        wrapper.chmod(wrapper.stat().st_mode | stat.S_IXUSR)
        return f"{wrapper_dir}:{os.environ['PATH']}"

    def assert_foreign_preserved(self):
        self.assertIn(str(self.foreign), self.worktrees())
        self.assertTrue(self.foreign_marker.is_file())
        self.assertEqual(self.foreign_marker.read_text(encoding="utf-8"), "foreign\n")
        self.assertIn(str(self.repo), self.worktrees())

    def test_script_has_utf8_bom_and_parses(self):
        data = SCRIPT.read_bytes()
        self.assertTrue(data.startswith(b"\xef\xbb\xbf"), "the script needs a UTF-8 BOM for Windows PowerShell 5.1")
        self.assertNotIn(b"\r\n", data)
        env = self.env({"TEST_RETRIES_SCRIPT": str(SCRIPT)})
        result = subprocess.run(
            [PWSH, "-NoProfile", "-Command",
             "$errs=$null; [System.Management.Automation.Language.Parser]::ParseFile($env:TEST_RETRIES_SCRIPT,[ref]$null,[ref]$errs) | Out-Null; "
             "if($errs.Count -gt 0){$errs | ForEach-Object {$_.Message}; exit 1}"],
            text=True, capture_output=True, timeout=30, env=env)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_existing_directory_with_control_file_is_refused(self):
        run_name = "mine-world-retries-existing"
        existing = self.tmp_root / f"{run_name}-worktrees"
        existing.mkdir()
        control = existing / "control.txt"
        control.write_text("keep me\n", encoding="utf-8", newline="\n")
        before = self.worktrees()
        result = self.run_script(run_name)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("already exists", result.stdout + result.stderr)
        self.assertEqual(control.read_text(encoding="utf-8"), "keep me\n")
        self.assertEqual(self.worktrees(), before)
        self.assert_foreign_preserved()

    def test_two_concurrent_runs_with_same_name_keep_the_first_run(self):
        run_name = "mine-world-retries-concurrent"
        before = self.worktrees()
        first = subprocess.Popen(self.command(run_name), cwd=self.repo,
                                 env=self.env({"STUB_SLEEP_SECONDS": "3"}),
                                 text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        root = self.tmp_root / f"{run_name}-worktrees"
        branch = root / "branch"
        deadline = time.monotonic() + 15
        while time.monotonic() < deadline and not branch.exists():
            if first.poll() is not None:
                break
            time.sleep(0.05)
        self.assertIsNone(first.poll(), "first run finished before the concurrent check")
        self.assertTrue(branch.exists())
        self.assertIn(str(branch), self.worktrees())

        second = self.run_script(run_name)
        self.assertNotEqual(second.returncode, 0)
        self.assertIn("already exists", second.stdout + second.stderr)
        self.assertIsNone(first.poll(), "first run should still be working while the second run was refused")
        self.assertTrue(branch.exists())
        self.assertIn(str(branch), self.worktrees())
        self.assertIn(str(self.foreign), self.worktrees())

        stdout, stderr = first.communicate(timeout=30)
        self.assertNotEqual(first.returncode, 0, stdout + stderr)
        self.assertIn("RETRIES DIAGNOSTIC", stdout)
        self.assertNotIn("RETRIES ACCEPTED", stdout)
        self.assertFalse(root.exists())
        self.assertEqual(self.worktrees(), before)
        self.assert_foreign_preserved()

    def test_failure_after_first_worktree_removes_only_own_and_keeps_foreign(self):
        if os.name != "posix":
            self.skipTest("the injected git failure wrapper uses a POSIX shell")
        path = self.wrapper_git(
            "for arg in \"$@\"; do\n"
            "  case \"$arg\" in\n"
            "    */base) echo 'injected worktree add failure' >&2; exit 128 ;;\n"
            "    prune) echo 'unexpected prune' >&2; exit 99 ;;\n"
            "  esac\n"
            "done")
        before = self.worktrees()
        result = self.run_script("mine-world-retries-first-tree", {"PATH": path})
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Could not create base worktree", result.stdout + result.stderr)
        root = self.tmp_root / "mine-world-retries-first-tree-worktrees"
        self.assertFalse((root / "branch").exists())
        self.assertFalse(root.exists())
        self.assertEqual(self.worktrees(), before)
        self.assert_foreign_preserved()

    def test_failed_attempts_keep_logs_and_normalize_causes(self):
        run_name = "mine-world-retries-failed"
        result = self.run_script(run_name, {"STUB_FAIL": "1"})
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("RETRIES DIAGNOSTIC", result.stdout)
        self.assertNotIn("RETRIES ACCEPTED", result.stdout)
        diagnostics = self.repo / "build" / "diagnostics"
        self.assertTrue((diagnostics / f"{run_name}-mine-world-retry-1-branch-1.log").is_file())
        self.assertTrue((diagnostics / f"{run_name}-mine-world-retry-1-branch-1-stage.txt").is_file())
        self.assertTrue((diagnostics / f"{run_name}-mine-world-retry-1-base-1-stage.txt").is_file())
        report = json.loads((diagnostics / f"{run_name}.json").read_text(encoding="utf-8"))
        branch = report["pairs"][0]["branch"]
        base = report["pairs"][0]["base"]
        self.assertEqual(branch["causes"], ["stalled for # ticks at #, #, #"])
        self.assertEqual(base["causes"], ["stalled for # ticks at #, #, #"])
        self.assertEqual(report["pairs"][0]["newCauses"], [])
        self.assertTrue(all(record["log"] for record in report["records"]))
        self.assert_foreign_preserved()

    def test_branch_8_of_8_against_base_5_of_8_is_rejected(self):
        run_name = "mine-world-retries-weak-base"
        result = self.run_script(run_name, {
            "STUB_BRANCH_RESULTS": "P" * 8,
            "STUB_BASE_RESULTS": "P" * 5 + "F" * 3,
        }, repetitions=8)
        self.assertNotEqual(result.returncode, 0)
        self.assertNotIn("RETRIES ACCEPTED", result.stdout)
        self.assertIn("RETRIES REJECTED", result.stdout)
        diagnostics = self.repo / "build" / "diagnostics"
        report = json.loads((diagnostics / f"{run_name}.json").read_text(encoding="utf-8"))
        pair = report["pairs"][0]
        self.assertEqual(report["requiredRepetitions"], 8)
        self.assertFalse(report["ok"])
        self.assertFalse(pair["accepted"])
        self.assertEqual(pair["branch"]["passes"], 8)
        self.assertEqual(pair["base"]["passes"], 5)
        self.assertEqual(pair["base"]["fails"], 3)
        self.assertEqual(pair["newCauses"], [])
        self.assert_foreign_preserved()

    def test_short_repetitions_are_diagnostic_without_acceptance(self):
        run_name = "mine-world-retries-short"
        result = self.run_script(run_name, {
            "STUB_BRANCH_RESULTS": "P",
            "STUB_BASE_RESULTS": "P",
        }, repetitions=1)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("RETRIES DIAGNOSTIC", result.stdout)
        self.assertNotIn("RETRIES ACCEPTED", result.stdout)
        diagnostics = self.repo / "build" / "diagnostics"
        report = json.loads((diagnostics / f"{run_name}.json").read_text(encoding="utf-8"))
        pair = report["pairs"][0]
        self.assertTrue(report["diagnostic"])
        self.assertFalse(report["ok"])
        self.assertFalse(pair["accepted"])
        self.assertEqual(pair["branch"]["counted"], 1)
        self.assertEqual(pair["branch"]["passes"], 1)
        self.assertEqual(pair["base"]["counted"], 1)
        self.assertEqual(pair["base"]["passes"], 1)
        self.assert_foreign_preserved()

    def test_summary_path_with_four_failed_pairs_is_refused(self):
        summary_path = Path(self._temp.name) / "series-summary.json"
        summary = {"seeds": [{"seed": "1", "results": [
            {"scenario": "descent", "verdict": "FAIL"},
            {"scenario": "lava", "verdict": "FAIL"},
            {"scenario": "mobs", "verdict": "FAIL"},
            {"scenario": "water", "verdict": "FAIL"},
            {"scenario": "void", "verdict": "PASS"},
            {"scenario": "deepdark", "verdict": "SKIPPED"},
        ]}]}
        summary_path.write_text(json.dumps(summary), encoding="utf-8", newline="\n")
        before = self.worktrees()
        result = self.run_script("mine-world-retries-summary-limit", summary_path=summary_path, repetitions=8)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("4 failed pairs", result.stdout + result.stderr)
        self.assertIn("retry limit is 3", result.stdout + result.stderr)
        self.assertNotIn("RETRIES ACCEPTED", result.stdout)
        self.assertEqual(self.worktrees(), before)
        self.assert_foreign_preserved()

    def test_7_of_8_branch_against_6_of_8_base_is_accepted(self):
        run_name = "mine-world-retries-positive"
        result = self.run_script(run_name, {
            "STUB_BRANCH_RESULTS": "P" * 7 + "F",
            "STUB_BASE_RESULTS": "P" * 6 + "F" * 2,
        }, repetitions=8)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("RETRIES ACCEPTED", result.stdout)
        diagnostics = self.repo / "build" / "diagnostics"
        report = json.loads((diagnostics / f"{run_name}.json").read_text(encoding="utf-8"))
        pair = report["pairs"][0]
        self.assertTrue(report["ok"])
        self.assertTrue(pair["accepted"])
        self.assertEqual(pair["branch"]["passes"], 7)
        self.assertEqual(pair["branch"]["fails"], 1)
        self.assertEqual(pair["branch"]["deaths"], 0)
        self.assertEqual(pair["base"]["passes"], 6)
        self.assertEqual(pair["base"]["fails"], 2)
        self.assertEqual(pair["base"]["deaths"], 0)
        self.assertEqual(pair["branch"]["causes"], ["stalled for # ticks at #, #, #"])
        self.assertEqual(pair["branch"]["causes"], pair["base"]["causes"])
        self.assertEqual(pair["newCauses"], [])
        self.assert_foreign_preserved()

    def test_stderr_failure_is_counted_as_error_retried_and_report_written(self):
        run_name = "mine-world-retries-stderr"
        result = self.run_script(run_name, {"STUB_STDERR_FAIL": "1"}, repetitions=1)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("RETRIES DIAGNOSTIC", result.stdout)
        diagnostics = self.repo / "build" / "diagnostics"
        report_path = diagnostics / f"{run_name}.json"
        self.assertTrue(report_path.is_file(), result.stdout + result.stderr)
        report = json.loads(report_path.read_text(encoding="utf-8"))
        self.assertTrue(report["records"])
        self.assertTrue(all(record["verdict"] == "ERROR" for record in report["records"]))
        self.assertTrue(all(not record["counted"] for record in report["records"]))
        pair = report["pairs"][0]
        self.assertEqual(pair["branch"]["retryVerdicts"]["ERROR"], 4)
        self.assertEqual(pair["base"]["retryVerdicts"]["ERROR"], 4)
        self.assertEqual(pair["branch"]["counted"], 0)
        self.assertEqual(pair["base"]["counted"], 0)
        self.assertTrue((diagnostics / f"{run_name}-mine-world-retry-1-branch-1.log").is_file())
        self.assert_foreign_preserved()

    def test_failed_cleanup_keeps_path_and_reports_it(self):
        if os.name != "posix":
            self.skipTest("the injected git failure wrapper uses a POSIX shell")
        path = self.wrapper_git(
            "remove=0\n"
            "branch=0\n"
            "for arg in \"$@\"; do\n"
            "  [ \"$arg\" = remove ] && remove=1\n"
            "  [ \"$arg\" = prune ] && { echo 'unexpected prune' >&2; exit 99; }\n"
            "  case \"$arg\" in */branch) branch=1 ;; esac\n"
            "done\n"
            "if [ \"$remove\" = 1 ] && [ \"$branch\" = 1 ]; then echo 'injected worktree remove failure' >&2; exit 128; fi")
        before = self.worktrees()
        run_name = "mine-world-retries-cleanup"
        result = self.run_script(run_name, {"PATH": path})
        root = self.tmp_root / f"{run_name}-worktrees"
        self.assertNotEqual(result.returncode, 0)
        output = result.stdout + result.stderr
        self.assertIn("worktree cleanup failed", output)
        self.assertIn(str(root), output)
        self.assertTrue((root / "branch").exists())
        self.assertIn(str(root / "branch"), self.worktrees())
        self.assertFalse((root / "base").exists())
        self.assertNotIn(str(root / "base"), self.worktrees())
        self.assertTrue((self.repo / "build" / "diagnostics" / f"{run_name}.json").is_file())
        self.assertIn("Summary", result.stdout)
        self.assertIn("| Сид |", result.stdout)
        self.assert_foreign_preserved()


if __name__ == "__main__":
    unittest.main()
