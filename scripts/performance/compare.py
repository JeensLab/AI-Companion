"""Сравнение двух локальных ревизий AI-Companion в отдельных копиях GameTest."""
import argparse
from collections import Counter
from datetime import datetime
import json
import math
import os
from pathlib import Path
import re
import shutil
from statistics import median
import subprocess
import sys
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
HOUSE = "buildsWalkableHouseFromRealLogs"
MINE = "descendsByStairsAndMinesVisibleDiamond"
SCENES = {"stone": "Подбери камень", "except": "Подбери всё кроме алмаза и камня",
          "house": "Дом", "mine": "Шахта"}
TIMES = {"p50_ms": "p50, мс", "p95_ms": "p95, мс", "p99_ms": "p99, мс"}
COMMAND = {"reads": "Чтений названий", **TIMES}
WORLD = {"first_ticks": "До действия, тиков", "samples": "Измерено тиков", **TIMES,
         "nodes": "Узлов пути", "search_ms": "Поиск за сцену, мс",
         "max_search_tick_ms": "Пик поиска за тик, мс", "stall_calls": "Проверок зависания",
         "bytes_per_call": "Байт на проверку", "us_per_call": "Время проверки, мкс",
         "stall_share_pct": "Доля выделений памяти, %"}


def git(*args):
    result = subprocess.run(["git", *args], cwd=ROOT, capture_output=True, text=True,
                            encoding="utf-8", errors="replace")
    if result.returncode:
        raise ValueError(result.stderr.strip() or result.stdout.strip() or "Ошибка Git")
    return result.stdout.strip()


def revision(name):
    return git("rev-parse", "--verify", "--end-of-options", name + "^{commit}")


def once(text, old, new, where):
    if text.count(old) != 1:
        raise ValueError(f"Не удалось однозначно найти место замера в {where}. Проверьте совместимость ревизии.")
    return text.replace(old, new)


def instrument(root):
    # Keep the original assertions. Isolate each measured test in a separate GameTest batch.
    src = root / "src/main/java/dev/aicompanion"
    probe = src / "entity/PerformanceProbe.java"
    if probe.exists():
        raise ValueError("В снимке уже есть PerformanceProbe.java")
    shutil.copyfile(HERE / probe.name, probe)
    work = src / "entity/CompanionWork.java"
    # Measure the call, whether the check is inline or delegated to CompanionWorkWay.
    code = once(work.read_text("utf-8"), "&& stalled()) return;",
                "&& PerformanceProbe.stalled(this)) return;", work.name)
    work.write_text(code, encoding="utf-8")
    for filename, method, scene, helper, anchor in (
        # Start before the first order. The test checks the repeated request itself.
        ("CompanionHouseTests", HOUSE, "house", "helper", "long[] firstFinished = {-1};"),
        ("CompanionDiamondMineTests", MINE, "mine", "h", 'h.assertTrue(companion.startWork("dig_for_diamonds"'),
    ):
        path = src / "gametest" / (filename + ".java")
        code = path.read_text("utf-8")
        pos = code.index("public static void " + method + "(")
        start = code.rindex("@GameTest(", 0, pos)
        end = code.index("\n    }", pos)
        block = once(code[start:end], "@GameTest(", f'@GameTest(batch = "perf_{scene}", ', method)
        watch = f'dev.aicompanion.entity.PerformanceProbe.watch({helper}, companion, "{scene}");'
        block = once(block, anchor, watch + "\n        " + anchor, method)
        path.write_text(code[:start] + block + code[end:], encoding="utf-8")


def parse(log, repeat):
    total = 3 * repeat
    for marker in (rf"\b{total} GAME TESTS COMPLETE\b", rf"\bAll {total} required tests passed\b",
                   r"\bBUILD SUCCESSFUL\b"):
        if not re.search(marker, log):
            raise ValueError(f"Прогон не подтвердил успех всех {total} тестов")
    rows = [json.loads(line) for line in re.findall(r"^COMPANION_PERF (.+)$", log, re.M)]
    if any(not isinstance(row, dict) or not isinstance(row.get("scene"), str) for row in rows):
        raise ValueError("Неверный формат замера")
    if Counter(row["scene"] for row in rows) != Counter({scene: repeat for scene in SCENES}):
        raise ValueError("Неполные или повторные данные замеров")
    for row in rows:
        fields = WORLD if row["scene"] in ("house", "mine") else COMMAND
        for field in (*fields, "samples"):
            value = row.get(field)
            if type(value) not in (int, float) or not math.isfinite(value) or value < 0:
                raise ValueError(f"Некорректный показатель {field}")
        if not 0 <= row["p50_ms"] <= row["p95_ms"] <= row["p99_ms"] or not row["samples"]:
            raise ValueError("Замер пуст или процентили перепутаны")
    return rows


def measure(tree, repeat, log):
    with tempfile.TemporaryDirectory(prefix="companion-perf-") as tmp:
        root = Path(tmp)
        archive = root / "source.zip"
        git("archive", "--format=zip", "--output=" + str(archive), tree, "src", "gradle",
            "gradlew", "gradlew.bat", "build.gradle", "settings.gradle", "gradle.properties", "scripts")
        with zipfile.ZipFile(archive) as source:
            source.extractall(root)
        instrument(root)
        wrapper = [r".\gradlew.bat"] if os.name == "nt" else ["sh", "./gradlew"]
        args = ["--offline", "--console=plain", "--max-workers=4", "runGameTestServer",
                "-PgameTestDirectory=build/performance", f"-PgameTestRepeat={repeat}",
                f"-PgameTestMethods=measurePickupCommands,{HOUSE},{MINE}"]
        with log.open("xb") as stream:
            result = subprocess.run(wrapper + args, cwd=root, stdout=stream, stderr=subprocess.STDOUT,
                                    env={**os.environ, "JAVA_TOOL_OPTIONS": "-XX:ActiveProcessorCount=6"},
                                    timeout=900)
        if result.returncode != 0:
            raise ValueError(f"Gradle завершился с кодом {result.returncode}")
        return parse(log.read_text("utf-8", errors="replace"), repeat)


def number(value):
    return f"{value:,.4f}".rstrip("0").rstrip(".").replace(",", " ").replace(".", ",")


def comparison(runs, scene):
    rows = {side: [row for run in runs if run["side"] == side
                   for row in run["samples"] if row["scene"] == scene] for side in ("A", "B")}
    fields = WORLD if scene in ("house", "mine") else COMMAND
    yield "| Показатель | A | B | Изменение |"
    yield "|---|---:|---:|---:|"
    for key, label in fields.items():
        left, right = ([row[key] for row in rows[side]] for side in ("A", "B"))
        a, b = median(left), median(right)
        change = "—"
        if a:
            delta = round(100 * (b - a) / a, 1)
            change = f"{delta:+.1f}%".replace(".", ",") if delta else "0%"
        yield f"| {label} | {number(a)} | {number(b)} | {change} |"
        if key == "p50_ms" and len(left) > 1:
            def span(values):
                return f"{number(min(values))}–{number(max(values))}"
            yield f"| Разброс p50, мс | {span(left)} | {span(right)} | — |"


def report(data):
    a, b = data["base"][:12], data["head"][:12]
    version = f"пробное слияние `{b}` в A" if data["merge"] else f"`{b}`"
    n = len(data["runs"]) * data["repeat"] // 2
    lines = [
        "# AI-Companion", "", "## Сравнение производительности", "",
        f"**A** — `{a}`. **B** — {version}.", "",
        f"На каждой версии прошли **{3*n}/{3*n} GameTest**. Каждый сценарий повторён {n} раз.",
        "Таблицы показывают медианы по повторам и изменение относительно A.",
        "Разброс p50 — от минимальной до максимальной медианы отдельного повтора.", "",
    ]
    for scene, label in SCENES.items():
        lines.extend([f"### {label}", "", *comparison(data["runs"], scene), ""])
    lines.extend([
        "### Что измерено", "",
        "- Для команд — разбор без модели. Для дома и шахты — время серверного тика.",
        "- До действия — тики от запуска работы до первого замаха или смещения по горизонтали более чем на 0,05 блока.",
        "- Память — доля выделенных проверкой зависания байтов среди выделений серверного потока за сцену.",
        "- Ускоренный GameTest не измеряет FPS игрока. На время влияют прогрев JVM и фоновая нагрузка.",
        "", "[Данные по каждому повтору](measurements.json)", ""
    ])
    return "\n".join(lines)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", help="Локальная ветка или коммит до изменения")
    parser.add_argument("head", help="Локальная ветка или коммит с изменением")
    parser.add_argument("--merge", action="store_true", help="Сравнить базу с пробным слиянием head в неё")
    parser.add_argument("--rounds", type=int, default=2, help="Число запусков каждой версии, по умолчанию 2")
    parser.add_argument("--repeat", type=int, default=3, help="Повторы внутри запуска, по умолчанию 3")
    args = parser.parse_args()
    if args.rounds < 1 or not 1 <= args.repeat <= 64:
        parser.error("Нужен хотя бы один запуск и от 1 до 64 повторов.")
    base, head = revision(args.base), revision(args.head)
    candidate = git("merge-tree", "--write-tree", base, head).splitlines()[0] if args.merge else head
    trees = {"A": git("rev-parse", base + "^{tree}"), "B": git("rev-parse", candidate + "^{tree}")}
    if trees["A"] == trees["B"]:
        raise ValueError("У снимков одинаковое содержимое. Выберите отличающиеся версии.")
    reports = ROOT / "build/reports/performance"
    reports.mkdir(parents=True, exist_ok=True)
    dest = Path(tempfile.mkdtemp(prefix=datetime.now().strftime("%Y%m%d-%H%M%S-"), dir=reports))
    print(f"Результаты и журналы — {dest}", flush=True)
    data = {"base": base, "head": head, "trees": trees, "merge": args.merge, "repeat": args.repeat, "runs": []}
    for i in range(args.rounds):
        for side in ("AB" if i % 2 == 0 else "BA"):
            log = dest / f"{i + 1}-{side}.log"
            print(f"Серия {i + 1}/{args.rounds}, версия {side}, журнал {log.name}", flush=True)
            rows = measure(trees[side], args.repeat, log)
            print(f"All {3 * args.repeat} required tests passed", flush=True)
            data["runs"].append({"side": side, "round": i + 1, "samples": rows})
    (dest / "measurements.json").write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
    (dest / "report.md").write_text(report(data), encoding="utf-8")
    print(f"Отчёт — {dest / 'report.md'}")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, subprocess.TimeoutExpired) as error:
        sys.exit(f"Сравнение остановлено. {error}")
