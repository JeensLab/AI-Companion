package dev.aicompanion.gametest;

import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanRunner.Attempt;
import dev.aicompanion.client.CompanionPlanRunner.Expansion;
import dev.aicompanion.client.CompanionPlanRunner.State;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Scripted ports shared by the plan runner, run and rest tests. */
final class CompanionPlanPorts {
    private CompanionPlanPorts() { }

    /** Scripted server answers: each run consumes one result and adds its pickups to the progress counter. */
    static final class ScriptedPort implements CompanionPlanRunner.Port {
        private record Answer(CompanionActionResult result, boolean started, int gained) { }
        private final Deque<Answer> answers = new ArrayDeque<>();
        final List<String> calls = new ArrayList<>();
        boolean parks;
        private int progress;
        void add(CompanionActionResult result, boolean started, int gained) { answers.add(new Answer(result, started, gained)); }
        @Override public String trace() { return "gametest-scripted"; }
        @Override public boolean parkable() { return parks; }
        @Override public boolean cancelled() { return false; }
        @Override public CompletableFuture<State> state(PlannedAction action) { return CompletableFuture.completedFuture(new State(false, progress)); }
        @Override public CompletableFuture<Attempt> run(PlannedAction action) {
            calls.add(action.type() + ":" + action.count());
            Answer answer = answers.isEmpty() ? new Answer(CompanionActionResult.failed("Сценарий закончился."), false, 0) : answers.removeFirst();
            progress += answer.gained();
            return CompletableFuture.completedFuture(new Attempt(answer.result(), answer.started()));
        }
        @Override public CompletableFuture<Void> pause(int seconds) { return CompletableFuture.completedFuture(null); }
    }

    /** A bag in the fake: ore gives ingots, a helmet takes two ingots and a log. expand plans from it like the server planner. */
    static final class BagPort implements CompanionPlanRunner.Port {
        private final State idle = new State(false, -1);
        final List<String> calls = new ArrayList<>();
        int logs, ingots, helmets;
        int need = 2, failGain = 1;
        boolean mineGainsNothingOnce, emptyHalfEmpty;
        int mines;
        boolean logsAppearAfterOre, pickaxeEatsIngot, mineFailsOnce, neverMines, mineChangesNothing, noTrees, followFails, layoutDrifts, mineBlocked, craftShortage;
        @Override public String trace() { return "gametest-bag"; }
        @Override public boolean cancelled() { return false; }
        @Override public CompletableFuture<State> state(PlannedAction action) { return CompletableFuture.completedFuture(idle); }
        @Override public CompletableFuture<Void> pause(int seconds) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<CompanionPlanRunner.Expansion> expand(PlannedAction action) {
            List<PlannedAction> steps = new ArrayList<>();
            if (helmets < 1) {
                // Ore over 16 is planned in pieces, as CompanionObtain does.
                int left = need - ingots + (layoutDrifts ? calls.size() : 0);
                for (; left > 0; left -= 16) steps.add(new PlannedAction("mine_ore", 0, Math.min(16, left), "minecraft:iron_ore"));
                if (logs < 1) steps.add(new PlannedAction("gather_wood", 0, 1));
                steps.add(new PlannedAction("craft_item", 0, 1, action.item()));
            }
            steps.add(new PlannedAction("verify_item", 0, action.count(), action.item()));
            return CompletableFuture.completedFuture(new Expansion(steps, null));
        }
        @Override public CompletableFuture<Attempt> run(PlannedAction action) {
            calls.add(action.type() + ":" + action.count());
            CompanionActionResult result = switch (action.type()) {
                case "mine_ore" -> mine(action.count());
                case "gather_wood" -> {
                    if (noTrees) yield CompanionActionResult.failed("Деревьев рядом нет.");
                    logs++; yield CompanionActionResult.ok("Дерево.");
                }
                case "craft_item" -> {
                    if (craftShortage) { shortageRefused = true; yield CompanionActionResult.shortage("Не хватает материалов."); }
                    if (ingots < need || logs < 1) yield CompanionActionResult.failed("Не хватает материалов.");
                    ingots -= need; logs--; helmets++;
                    yield CompanionActionResult.ok("Скрафтил.");
                }
                case "follow" -> followFails ? CompanionActionResult.failed("Не пошёл.") : CompanionActionResult.ok("Иду.");
                default -> helmets >= 1 ? CompanionActionResult.ok("Готово.") : CompanionActionResult.failed("Добыл не всё.");
            };
            boolean refused = shortageRefused; shortageRefused = false;
            return CompletableFuture.completedFuture(new Attempt(result, !refused));
        }
        private boolean shortageRefused;
        private CompanionActionResult mine(int count) {
            if (mineBlocked) return CompanionActionResult.blocked("Дальше не пройти.");
            if (neverMines) return CompanionActionResult.failed("Руды рядом нет.");
            if (mineChangesNothing) return CompanionActionResult.ok("Ничего.");
            if (mineGainsNothingOnce) { mineGainsNothingOnce = false; return CompanionActionResult.ok("Ничего не выпало."); }
            if (emptyHalfEmpty) {
                int n = mines++;
                if (n == 0 || n == 2) return CompanionActionResult.ok("Ничего не выпало.");
                if (n == 1) { ingots += count / 2; return CompanionActionResult.ok("Добыл часть."); }
            }
            if (mineFailsOnce) { mineFailsOnce = false; ingots += failGain; return CompanionActionResult.failed("Руды рядом больше нет."); }
            ingots += count;
            if (logsAppearAfterOre) logs += 3;
            if (pickaxeEatsIngot) { pickaxeEatsIngot = false; ingots--; }
            return CompanionActionResult.ok("Добыл.");
        }
    }
}
