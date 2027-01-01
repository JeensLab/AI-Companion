package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionEating;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A long goal stopped by a danger that did not pass within the minute: the one stop that ends by itself (ticket 279). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAgendaDangerTests {
    @AfterBatch(batch = "agenda_danger_over") public static void afterDangerOver(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_cancel_foe") public static void after_cancel_foe(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_cancel_quiet") public static void after_cancel_quiet(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_once") public static void after_once(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_window") public static void after_window(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_silent_hurt") public static void after_silent_hurt(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_promise_hurt") public static void after_promise_hurt(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_trip") public static void after_trip(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_cap") public static void after_cap(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_nbt") public static void after_nbt(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_follow") public static void after_follow(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_again") public static void afterDangerAgain(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_hurt") public static void afterDangerHurt(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_stopped") public static void afterDangerStopped(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_eating_off") public static void afterDangerEatingOff(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /**
     * Ticket 279: a goal stopped by a danger that lasted the minute goes on by itself once it is gone, and says so once; the next such
     * stop and its end are silent. The record of the stop is saved; a save without it means «no».
     */
    @GameTest(template = "tall_tree", batch = "agenda_danger_over", timeoutTicks = 4000)
    public static void aDangerStopEndsByItself(GameTestHelper h) { twoDangerStops(h, false); }

    /** The repeated stop is said after all when he is hurt with nothing to eat: that one waits for the player. */
    @GameTest(template = "tall_tree", batch = "agenda_danger_again", timeoutTicks = 4000)
    public static void aRepeatedStopOfAHurtManIsSaid(GameTestHelper h) { twoDangerStops(h, true); }

    private static void twoDangerStops(GameTestHelper h, boolean hurtAtTheSecond) {
        var player = CompanionAgendaDeathTests.survivalPlayer(h);
        var c = CompanionAgendaDeathTests.body(h, player);
        ironFor(h, c);
        CompanionAgendaDeathTests.start(h, player);
        var server = h.getLevel().getServer();
        net.minecraft.world.entity.monster.Zombie[] foe = {CompanionAgendaDeathTests.standingFoe(h, 25)}; int[] stops = {0}, serial = {0}; boolean[] saved = {false};
        var lines = new java.util.ArrayList<String>();
        h.onEachTick(() -> {
            if (serial[0] != c.autonomyLineSerial()) { serial[0] = c.autonomyLineSerial(); lines.add(c.autonomyLine()); }
            var goal = CompanionAgenda.goal(server, player.getUUID());
            if (foe[0] != null) {
                c.setTarget(foe[0]);
                if (hurtAtTheSecond && stops[0] == 1) c.setHealth(4);
                if (goal.state() != CompanionAgenda.State.BLOCKED) return;
                stops[0]++;
                var list = CompanionAgendaData.get(server).save(new net.minecraft.nbt.CompoundTag(), h.getLevel().registryAccess())
                        .getList("Active", net.minecraft.nbt.Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) saved[0] |= list.getCompound(i).getBoolean("DangerStop");
                foe[0].discard(); foe[0] = null; c.setTarget(null);
            } else if (stops[0] == 1 && goal.state() == CompanionAgenda.State.ACTIVE) {
                h.assertTrue(said(lines, "Опасность прошла") == 1, "Going on was not said once: " + lines);
                foe[0] = CompanionAgendaDeathTests.standingFoe(h, 23);
            }
        });
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(server, player.getUUID());
            if (hurtAtTheSecond) {
                h.assertTrue(stops[0] == 2, "No second stop: " + stops[0] + ", " + goal.state());
                h.assertTrue(goal.state() == CompanionAgenda.State.BLOCKED, "Hurt, he went on: " + goal.state());
                h.assertTrue(said(lines, "нужна твоя помощь. Скажи «продолжай»") == 1, "The hurt man did not ask: " + lines);
                return;
            }
            h.assertTrue(stops[0] == 2 && (goal.state() == CompanionAgenda.State.ACTIVE || goal.state() == CompanionAgenda.State.COMPLETED),
                    "The goal did not go on by itself: stops " + stops[0] + ", " + goal.state() + " " + goal.reason());
            h.assertTrue(saved[0], "The reason of the stop is not saved");
            h.assertTrue(said(lines, "пережидаю — отступит, продолжу сам") == 1 && said(lines, "Опасность прошла") == 1, "The chat repeats itself: " + lines);
            h.assertTrue(said(lines, "Скажи «продолжай»") == 0, "He asks for a word he does not need: " + lines);
        });
    }

    /** Hurt with nothing to eat, the quiet after a danger stop is no leave to go on: that stays until «продолжай». */
    @GameTest(template = "tall_tree", batch = "agenda_danger_hurt", timeoutTicks = 2400)
    public static void aHurtManWithNoFoodStaysStoppedUntilTold(GameTestHelper h) {
        afterDangerStop(h, c -> c.setHealth(4), player -> { });
    }

    /** Hurt with eating off, bread in the bag is no meal: the danger stop asks for help instead of waiting for a lunch that will not come. */
    @GameTest(template = "tall_tree", batch = "agenda_danger_eating_off", timeoutTicks = 2400)
    public static void hurtWithEatingOffAsksForHelpThoughFoodIsInTheBag(GameTestHelper h) {
        var player = CompanionAgendaDeathTests.survivalPlayer(h);
        var c = CompanionAgendaDeathTests.body(h, player);
        ironFor(h, c);
        c.setItem(5, new ItemStack(Items.BREAD, 8));
        CompanionEating.setOn(c, false);
        CompanionAgendaDeathTests.start(h, player);
        var server = h.getLevel().getServer();
        var foe = CompanionAgendaDeathTests.standingFoe(h, 25);
        var lines = new java.util.ArrayList<String>();
        int[] serial = {0};
        h.onEachTick(() -> {
            if (serial[0] != c.autonomyLineSerial()) { serial[0] = c.autonomyLineSerial(); lines.add(c.autonomyLine()); }
            c.setHealth(4);
            c.setTarget(foe);
            var goal = CompanionAgenda.goal(server, player.getUUID());
            if (goal.state() == CompanionAgenda.State.BLOCKED) {
                h.assertTrue(goal.reason().contains("нужна твоя помощь"), "Stopped without asking for help: " + goal.reason());
                h.assertTrue(said(lines, "нужна твоя помощь. Скажи «продолжай»") == 1, "The hurt man did not ask: " + lines);
                h.succeed();
            }
        });
    }

    /** «Стой» after a danger stop is never taken back by the quiet that follows. */
    @GameTest(template = "tall_tree", batch = "agenda_danger_stopped", timeoutTicks = 2400)
    public static void stopAfterADangerStopIsKept(GameTestHelper h) {
        afterDangerStop(h, c -> { }, player -> CompanionEvents.executeAction(player, "stop", "", 1));
    }

    /** A foe until the goal stops, then the order and twenty quiet seconds; «продолжай» takes the goal up again. */
    private static void afterDangerStop(GameTestHelper h, java.util.function.Consumer<CompanionEntity> eachTick, java.util.function.Consumer<ServerPlayer> order) {
        var player = CompanionAgendaDeathTests.survivalPlayer(h);
        var c = CompanionAgendaDeathTests.body(h, player);
        ironFor(h, c);
        CompanionAgendaDeathTests.start(h, player);
        var server = h.getLevel().getServer();
        var foe = CompanionAgendaDeathTests.standingFoe(h, 25);
        long[] stopped = {-1};
        h.onEachTick(() -> {
            eachTick.accept(c);
            var goal = CompanionAgenda.goal(server, player.getUUID());
            if (stopped[0] < 0) {
                c.setTarget(foe);
                if (goal.state() != CompanionAgenda.State.BLOCKED) return;
                stopped[0] = h.getTick();
                order.accept(player);
                foe.discard(); c.setTarget(null);
                return;
            }
            if (h.getTick() < stopped[0] + 400) {
                h.assertTrue(goal.state() == CompanionAgenda.State.BLOCKED, "The goal went on unasked: " + goal.state());
                h.assertTrue(!goal.reason().contains("продолжу сам"), "The status promises what he will not do: " + goal.reason());
                return;
            }
            var result = CompanionEvents.executeAction(player, "goal_resume", "", 1);
            h.assertTrue(result.success() && CompanionAgenda.goal(server, player.getUUID()).state() == CompanionAgenda.State.ACTIVE, "Not resumed: " + result.message());
            h.succeed();
        });
    }

    /** Ingots and a bench: the goal has work it can do on the spot, so nothing but the danger stops it. */
    private static void ironFor(GameTestHelper h, CompanionEntity c) {
        h.setBlock(new BlockPos(17, 1, 16), Blocks.CRAFTING_TABLE);
        c.setItem(0, new ItemStack(Items.IRON_INGOT, 29)); c.setItem(1, new ItemStack(Items.STICK, 3));
    }

    private static final String ASK = "Скажи «продолжай»", WAIT = "пережидаю", OVER = "Опасность прошла";

    /** «Отмени цель» after a danger stop ends the goal for good, with the foe still there. */
    @GameTest(template = "tall_tree", batch = "agenda_danger_cancel_foe", timeoutTicks = 3000)
    public static void cancelAfterADangerStopWithTheFoeThere(GameTestHelper h) { cancelledStaysCancelled(h, false); }

    /** The same in the quiet that follows. */
    @GameTest(template = "tall_tree", batch = "agenda_danger_cancel_quiet", timeoutTicks = 3000)
    public static void cancelAfterADangerStopInTheQuiet(GameTestHelper h) { cancelledStaysCancelled(h, true); }

    private static void cancelledStaysCancelled(GameTestHelper h, boolean quiet) {
        afterStops(h, 1, (s, ticks) -> {
            if (ticks == 0) {
                CompanionEvents.executeAction(s.player(), "goal_cancel", "", 1);
                if (quiet) s.foe().discard();
            }
            if (!quiet) s.c().setTarget(s.foe());
            h.assertTrue(s.goal().state() == CompanionAgenda.State.CANCELLED && !CompanionAgenda.running(s.player().getUUID()), "The cancelled goal came back: " + s.goal().state());
            if (ticks == 400) h.succeed();
        });
    }

    /** «Продолжай» after a danger stop: the goal is done once and said to be done once. */
    @GameTest(template = "tall_tree", batch = "agenda_danger_once", timeoutTicks = 4000)
    public static void aGoalResumedAfterADangerStopIsDoneOnce(GameTestHelper h) {
        long[] done = {-1};
        afterStops(h, 1, (s, ticks) -> {
            if (ticks == 0) { s.foe().discard(); s.c().setTarget(null); CompanionEvents.executeAction(s.player(), "goal_resume", "", 1); }
            if (s.goal().state() != CompanionAgenda.State.COMPLETED) { h.assertTrue(done[0] < 0, "The done goal works again: " + s.goal().state()); return; }
            if (done[0] < 0) done[0] = ticks;
            if (ticks < done[0] + 200) return;
            h.assertTrue(said(s.lines(), "Готово:") == 1, "Done said again and again: " + s.lines());
            h.succeed();
        });
    }

    /** A silent stop whose danger outlasts the silence is said after all, once. */
    @GameTest(template = "tall_tree", batch = "agenda_danger_window", timeoutTicks = 4000)
    public static void aSilentStopIsSaidWhenTheSilenceEnds(GameTestHelper h) {
        afterStops(h, 2, (s, ticks) -> {
            s.c().setTarget(s.foe());
            if (ticks == 0) { h.assertTrue(said(s.lines(), WAIT) == 1, "The repeat was not silent: " + s.lines()); s.goal().quietOver(); }
            if (ticks == 200) { h.assertTrue(said(s.lines(), WAIT) == 2, "He stands without a word: " + s.lines()); h.succeed(); }
        });
    }

    /** Hurt with nothing to eat in a silent stop, he asks for help once; healed, he goes on and says so. */
    @GameTest(template = "tall_tree", batch = "agenda_danger_silent_hurt", timeoutTicks = 4000)
    public static void hurtInASilentStopHeAsks(GameTestHelper h) {
        afterStops(h, 2, (s, ticks) -> {
            if (ticks == 0) { s.foe().discard(); s.c().setTarget(null); }
            if (ticks < 400) s.c().setHealth(4);
            if (ticks == 399) h.assertTrue(said(s.lines(), ASK) == 1 && s.goal().state() == CompanionAgenda.State.BLOCKED, "Hurt, he did not ask once: " + s.lines());
            if (ticks == 400) s.c().setHealth(s.c().getMaxHealth());
            if (ticks < 600) return;
            h.assertTrue(s.goal().state() != CompanionAgenda.State.BLOCKED && said(s.lines(), OVER) == 2, "Healed, he did not go on: " + s.goal().state() + " " + s.lines());
            h.succeed();
        });
    }

    /** He promised to go on by himself and then was hurt with nothing to eat: the promise is taken back with a request. */
    @GameTest(template = "tall_tree", batch = "agenda_danger_promise_hurt", timeoutTicks = 3000)
    public static void hurtAfterThePromiseHeAsks(GameTestHelper h) {
        afterStops(h, 1, (s, ticks) -> {
            if (ticks == 0) { s.foe().discard(); s.c().setTarget(null); }
            s.c().setHealth(4);
            if (ticks < 400) return;
            h.assertTrue(s.goal().state() == CompanionAgenda.State.BLOCKED && said(s.lines(), ASK) == 1, "He promised and stands in silence: " + s.lines());
            h.succeed();
        });
    }

    /** Killed while the goal stands for danger, he fetches his things first; the goal does not start over the walk. */
    @GameTest(template = "tall_tree", batch = "agenda_danger_trip", timeoutTicks = 4000)
    public static void theWalkForHisThingsGoesBeforeTheEndOfDanger(GameTestHelper h) {
        CompanionEntity[] back = {null}; boolean[] walked = {false}; long[] over = {-1};
        afterStops(h, 1, (s, ticks) -> {
            if (ticks == 0) {
                s.foe().discard(); s.c().setTarget(null);
                var far = h.absolutePos(new BlockPos(29, 1, 29));
                s.c().teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
                s.c().kill();
                return;
            }
            var c = CompanionEvents.getOwnedCompanion(s.player());
            if (c == null || c == s.c()) return;
            if (back[0] == null) { back[0] = c; c.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 3000, 3)); }
            if (c.deathTrip.active()) {
                walked[0] = true;
                h.assertTrue(s.goal().state() == CompanionAgenda.State.BLOCKED, "The goal started over the walk for his things: " + s.goal().state());
                return;
            }
            if (!walked[0] || s.goal().state() == CompanionAgenda.State.BLOCKED) return;
            if (over[0] < 0) over[0] = ticks;
            if (ticks < over[0] + 100) return;
            h.assertTrue(c.autonomy().said().stream().noneMatch(line -> line.contains("не нашёл")), "He speaks of things he has picked up: " + c.autonomy().said());
            h.succeed();
        });
    }

    /** Five stops in a row with no milestone met are enough: the sixth is an ordinary one that asks for help and waits. */
    @GameTest(template = "tall_tree", batch = "agenda_danger_cap", timeoutTicks = 4000)
    public static void theSixthDangerStopInARowWaitsForThePlayer(GameTestHelper h) {
        var player = afterStops(h, 2, (s, ticks) -> {
            if (ticks == 0) { s.foe().discard(); s.c().setTarget(null); }
            h.assertTrue(s.goal().state() == CompanionAgenda.State.BLOCKED, "The circle goes on: " + s.goal().state());
            if (ticks < 400) return;
            h.assertTrue(said(s.lines(), ASK) == 1, "He did not ask for help: " + s.lines());
            h.succeed();
        });
        h.runAtTickTime(1, () -> CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID()).stoppedBefore(4));
    }

    /** The mark of the stop is read back from a save; a save without it, or with a goal that does not stand, has none. */
    @GameTest(template = "tall_tree", batch = "agenda_danger_nbt", timeoutTicks = 3000)
    public static void theMarkOfADangerStopIsLoaded(GameTestHelper h) {
        afterStops(h, 1, (s, ticks) -> {
            var registries = h.getLevel().registryAccess();
            var saved = CompanionAgendaData.get(h.getLevel().getServer()).save(new net.minecraft.nbt.CompoundTag(), registries);
            var list = saved.getList("Active", net.minecraft.nbt.Tag.TAG_COMPOUND);
            net.minecraft.nbt.CompoundTag own = null;
            for (int i = 0; i < list.size(); i++) if (list.getCompound(i).getUUID("Owner").equals(s.player().getUUID())) own = list.getCompound(i);
            h.assertTrue(marked(h, saved, s.player()), "The mark was lost on the way through a save");
            own.remove("DangerStop");
            h.assertTrue(!marked(h, saved, s.player()), "A save without the mark got one");
            own.putBoolean("DangerStop", true); own.putString("State", "HELD");
            h.assertTrue(!marked(h, saved, s.player()), "A held goal keeps the mark");
            h.succeed();
        });
    }

    /** Whether the goal loaded from {@code saved} is saved with the mark again. */
    private static boolean marked(GameTestHelper h, net.minecraft.nbt.CompoundTag saved, ServerPlayer player) {
        var registries = h.getLevel().registryAccess();
        var list = CompanionAgendaData.load(saved, registries).save(new net.minecraft.nbt.CompoundTag(), registries).getList("Active", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) if (list.getCompound(i).getUUID("Owner").equals(player.getUUID())) return list.getCompound(i).getBoolean("DangerStop");
        throw new IllegalStateException("The goal was not loaded");
    }

    /** «За мной» during a danger stop holds the goal like «стой». */
    @GameTest(template = "tall_tree", batch = "agenda_danger_follow", timeoutTicks = 2400)
    public static void followAfterADangerStopIsKept(GameTestHelper h) {
        afterDangerStop(h, c -> { }, player -> CompanionEvents.executeAction(player, "follow", "", 1));
    }

    private record Stopped(GameTestHelper h, ServerPlayer player, CompanionEntity c, net.minecraft.world.entity.monster.Zombie foe, List<String> lines) {
        CompanionAgendaData.Goal goal() { return CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID()); }
    }

    /** {@code stops} danger stops, the goal going on between them; from the last one on {@code then} gets every tick. */
    private static ServerPlayer afterStops(GameTestHelper h, int stops, java.util.function.ObjLongConsumer<Stopped> then) {
        var player = CompanionAgendaDeathTests.survivalPlayer(h);
        var c = CompanionAgendaDeathTests.body(h, player);
        ironFor(h, c);
        CompanionAgendaDeathTests.start(h, player);
        net.minecraft.world.entity.monster.Zombie[] foe = {CompanionAgendaDeathTests.standingFoe(h, 25)};
        int[] made = {0}, serial = {0}; long[] last = {-1};
        var lines = new java.util.ArrayList<String>();
        h.onEachTick(() -> {
            var speaker = CompanionEvents.getOwnedCompanion(player);
            if (speaker != null && serial[0] != speaker.autonomyLineSerial()) { serial[0] = speaker.autonomyLineSerial(); lines.add(speaker.autonomyLine()); }
            var state = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID()).state();
            if (last[0] >= 0) { then.accept(new Stopped(h, player, c, foe[0], lines), h.getTick() - last[0]); return; }
            if (foe[0] == null) {
                if (state == CompanionAgenda.State.ACTIVE) foe[0] = CompanionAgendaDeathTests.standingFoe(h, 23);
                return;
            }
            c.setTarget(foe[0]);
            if (state != CompanionAgenda.State.BLOCKED) return;
            if (++made[0] == stops) { last[0] = h.getTick(); then.accept(new Stopped(h, player, c, foe[0], lines), 0); return; }
            foe[0].discard(); foe[0] = null; c.setTarget(null);
        });
        return player;
    }

    private static long said(List<String> lines, String words) { return lines.stream().filter(line -> line.contains(words)).count(); }
}
