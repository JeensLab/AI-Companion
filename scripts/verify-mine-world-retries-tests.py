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
$verdict = 'PASS'
$reason = ''
if ($env:STUB_FAIL) {
    $verdict = 'FAIL'
    $coords = if ($RunName -match 'branch') { '10, 20, 30' } else { '40, 50, 60' }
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

    def command(self, run_name):
        return [PWSH, "-NoProfile", "-File", str(self.repo / "scripts" / "verify-mine-world-retries.ps1"),
                "-RunName", run_name, "-BranchCommit", "HEAD", "-BaseCommit", "HEAD",
                "-Seeds", "1", "-Scenarios", "descent", "-Repetitions", "1"]

    def run_script(self, run_name, extra_env=None):
        return subprocess.run(self.command(run_name), cwd=self.repo, env=self.env(extra_env),
                              text=True, capture_output=True, timeout=60)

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
        self.assertEqual(first.returncode, 0, stdout + stderr)
        self.assertIn("RETRIES ACCEPTED", stdout)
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
        self.assertIn("RETRIES REJECTED", result.stdout)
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
        self.assert_foreign_preserved()


if __name__ == "__main__":
    unittest.main()
