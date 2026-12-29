"""Run with python -B scripts/performance/test_compare.py. No Minecraft or network required."""
import json
from pathlib import Path
import tempfile
import unittest

import compare


def samples(value):
    return [{"scene": scene, "samples": 40, **dict.fromkeys(
        compare.COMMAND if scene in ("stone", "except") else compare.WORLD, value
    )} for scene in compare.SCENES]


def log(rows):
    lines = ["COMPANION_PERF " + json.dumps(row) for row in rows]
    return "\n".join(lines + ["3 GAME TESTS COMPLETE", "All 3 required tests passed", "BUILD SUCCESSFUL"])


class ComparisonTests(unittest.TestCase):
    def test_two_commands_share_one_test(self):
        rows = samples(10)
        self.assertEqual(compare.parse(log(rows), 1), rows)

    def test_rejects_incomplete_run_or_wrong_repeat_count(self):
        good = log(samples(1))
        for text in (good.replace("BUILD SUCCESSFUL", "BUILD FAILED"),
                     good.replace("All 3", "All 13"), good.replace("3 GAME", "13 GAME"),
                     log(samples(1)[:-1]), log(samples(1) + [samples(1)[0]])):
            with self.subTest(text=text), self.assertRaises(ValueError):
                compare.parse(text, 1)
        with self.assertRaises(ValueError):
            compare.parse(good, 2)

    def test_rejects_missing_and_bad_measurements(self):
        for bad in (None, -1, float("nan"), float("inf")):
            rows = samples(1)
            rows[2]["search_ms"] = bad
            with self.subTest(value=bad), self.assertRaises(ValueError):
                compare.parse(log(rows), 1)

    def test_inconsistent_percentiles_or_empty_sample_fail(self):
        for key, value in (("p99_ms", 0), ("samples", 0)):
            rows = samples(1)
            rows[0][key] = value
            with self.assertRaises(ValueError):
                compare.parse(log(rows), 1)

    def test_median_and_change_do_not_depend_on_execution_order(self):
        runs = [{"side": side, "samples": samples(value)}
                for side, value in [("A", 80), ("B", 15), ("B", 25), ("A", 20), ("A", 40)]]
        first = list(compare.comparison(runs, "stone"))[2]
        self.assertIn("-50,0%", first)
        runs = [{"side": side, "samples": samples(value)} for side, value in [("A", 0), ("B", 10)]]
        self.assertTrue(list(compare.comparison(runs, "stone"))[2].endswith("— |"))

    def test_report_shows_the_range_not_just_the_median(self):
        runs = [{"side": side, "samples": samples(value)}
                for side, value in [("A", 2), ("B", 5), ("B", 7), ("A", 4)]]
        report = compare.report({"base": "old", "head": "new", "merge": True,
                                 "runs": runs, "repeat": 1})
        self.assertIn("6/6 GameTest", report)
        self.assertIn("| 2–4 | 5–7 |", report)
        self.assertIn("| p50, мс | 3 | 6 | +100,0% |", report)

    def test_does_not_guess_a_hook(self):
        for text in ("no match", "hook and hook"):
            with self.assertRaises(ValueError):
                compare.once(text, "hook", "probe", "test")

    def test_measures_original_house_order_in_disposable_copy(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            src = Path("src/main/java/dev/aicompanion")
            for name in ("entity/CompanionWork.java", "gametest/CompanionHouseTests.java",
                         "gametest/CompanionDiamondMineTests.java"):
                target = root / src / name
                target.parent.mkdir(exist_ok=True, parents=True)
                target.write_bytes((compare.ROOT / src / name).read_bytes())
            house_path = root / src / "gametest/CompanionHouseTests.java"
            original = house_path.read_text("utf-8")
            compare.instrument(root)
            house = house_path.read_text("utf-8")
            method = house.split("void " + compare.HOUSE, 1)[1].split("\n    }", 1)[0]
            self.assertLess(method.index("PerformanceProbe.watch"), method.index("start(helper, companion);"))
            self.assertLess(method.index("PerformanceProbe.watch"), method.index("helper.onEachTick"))
            watch = 'dev.aicompanion.entity.PerformanceProbe.watch(helper, companion, "house");\n        '
            restored = house.replace(watch, "").replace('@GameTest(batch = "perf_house", ', "@GameTest(")
            self.assertEqual(restored, original)
            with self.assertRaises(ValueError):
                compare.instrument(root)


if __name__ == "__main__":
    unittest.main()
