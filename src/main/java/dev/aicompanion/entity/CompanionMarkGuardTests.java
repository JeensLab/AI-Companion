package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * «Охраняй <метка>», «отгони мобов от <метка>» (6KLVZ): his post is the place, not the player. The marker is in the middle of a
 * long floor; the player stands far along x from it.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMarkGuardTests {
    private static final int POST_X = 60, Z = 64, FAR = 115;

    @GameTest(template = "large_search", timeoutTicks = 800, batch = "mark_guard_stays")
    public static void heStaysAtThePostWhenThePlayerLeaves(GameTestHelper h) {
        scene(h, 40, 42, s -> {
            s.say("охраняй дачу");
            h.runAfterDelay(20, () -> s.playerAt(FAR));
            double[] farthest = {0};
            h.onEachTick(() -> { if (h.getTick() > 400) farthest[0] = Math.max(farthest[0], s.fromPost()); });
            h.runAtTickTime(700, () -> {
                h.assertTrue(farthest[0] > 0 && farthest[0] <= 8, "He left the post: " + farthest[0]);
                h.assertTrue(!s.c.isFollowing() && !s.c.isProtecting(), "He follows or guards the player");
                String said = s.doing();
                h.assertTrue(said.contains("Сторожу метку «дача»"), "«Что ты делаешь»: " + said);
                h.succeed();
            });
        });
    }

    /** It circles: more than one side of the post is visited. */
    @GameTest(template = "large_search", timeoutTicks = 900, batch = "mark_guard_round")
    public static void heWalksRoundThePost(GameTestHelper h) {
        scene(h, POST_X - 2, FAR, s -> {
            s.say("сторожи дачу");
            boolean[] sides = new boolean[4];
            h.onEachTick(() -> {
                // Not h.relativePos: it turns x and z round.
                BlockPos at = s.c.blockPosition().subtract(h.absolutePos(new BlockPos(POST_X, 1, Z)));
                if (at.getX() >= 3) sides[0] = true;
                if (at.getX() <= -3) sides[1] = true;
                if (at.getZ() >= 3) sides[2] = true;
                if (at.getZ() <= -3) sides[3] = true;
            });
            h.succeedWhen(() -> h.assertTrue(sides[0] && sides[1] && sides[2] && sides[3], "Sides seen: " + java.util.Arrays.toString(sides)));
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 900, batch = "mark_guard_near")
    public static void aZombieByThePostIsFoughtThoughThePlayerIsFarAndHeComesBack(GameTestHelper h) {
        scene(h, POST_X - 2, FAR, s -> {
            s.say("охраняй дачу");
            Zombie[] zombie = {null};
            h.runAfterDelay(60, () -> zombie[0] = s.zombie(POST_X + 14, false));
            long[] dead = {0};
            h.onEachTick(() -> { if (zombie[0] != null && !zombie[0].isAlive() && dead[0] == 0) dead[0] = h.getTick(); });
            h.succeedWhen(() -> {
                h.assertTrue(dead[0] > 0, "The zombie 14 blocks from the post lives: target=" + s.c.getTarget() + " at " + s.fromPost());
                h.assertTrue(h.getTick() > dead[0] + 100 && s.fromPost() <= 7, "Not back at the post: " + s.fromPost());
            });
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 500, batch = "mark_guard_far_player")
    public static void aZombieByTheFarPlayerIsNotHisBusiness(GameTestHelper h) {
        scene(h, POST_X - 2, FAR, s -> {
            s.say("охраняй дачу");
            var zombie = s.zombie(FAR - 3, true);
            h.onEachTick(() -> h.assertTrue(s.c.getTarget() == null && s.fromPost() <= 8, "He went for it: " + s.c.getTarget() + " at " + s.fromPost()));
            h.runAtTickTime(400, () -> {
                h.assertTrue(zombie.getHealth() == zombie.getMaxHealth(), "Hurt");
                h.succeed();
            });
        });
    }

    /** One beyond the watch is never taken; one taken and then gone past the leash is let go. */
    @GameTest(template = "large_search", timeoutTicks = 900, batch = "mark_guard_leash")
    public static void heDoesNotChaseBeyondTheLeash(GameTestHelper h) {
        scene(h, POST_X - 2, FAR, s -> {
            s.say("охраняй дачу");
            var beyond = s.zombie(POST_X - 24, true);
            Zombie[] taken = {null};
            h.runAfterDelay(100, () -> {
                h.assertTrue(s.c.getTarget() == null, "Took one 24 blocks from the post: " + s.c.getTarget());
                taken[0] = s.zombie(POST_X + 15, true);
            });
            boolean[] moved = {false};
            double[] farthest = {0};
            h.onEachTick(() -> {
                farthest[0] = Math.max(farthest[0], s.fromPost());
                if (!moved[0] && taken[0] != null && s.c.getTarget() == taken[0]) {
                    BlockPos away = h.absolutePos(new BlockPos(POST_X + 30, 1, Z));
                    taken[0].teleportTo(away.getX() + .5, away.getY(), away.getZ() + .5);
                    moved[0] = true;
                }
            });
            h.runAtTickTime(700, () -> {
                h.assertTrue(moved[0], "He never took the zombie 15 blocks from the post");
                h.assertTrue(farthest[0] <= CompanionPost.LEASH + 1, "He chased to " + farthest[0]);
                h.assertTrue(taken[0].isAlive() && beyond.isAlive() && s.c.getTarget() == null && s.fromPost() <= 8, "Target " + s.c.getTarget() + " at " + s.fromPost());
                h.succeed();
            });
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 1600, batch = "mark_guard_sweep")
    public static void theSweepClearsThePlaceAndComesBack(GameTestHelper h) {
        scene(h, POST_X - 30, POST_X - 30, s -> {
            var zombie = s.zombie(POST_X + 6, true);
            s.say("отгони мобов от дачи");
            h.succeedWhen(() -> {
                h.assertTrue(!zombie.isAlive(), "The zombie lives: target=" + s.c.getTarget() + " at " + s.fromPost());
                h.assertTrue(s.c.isFollowing() && s.c.distanceTo(s.player) < 8, "Not back: " + s.c.distanceTo(s.player));
                h.assertTrue(s.c.getLastTaskResult().equals("У метки «дача» убил врагов: 1."), "Said: " + s.c.getLastTaskResult());
            });
        });
    }

    /** Nobody there: said without a claim that the place is clean, and only when the player is beside him again. */
    @GameTest(template = "large_search", timeoutTicks = 1600, batch = "mark_guard_sweep_far")
    public static void theSweepReportWaitsForThePlayer(GameTestHelper h) {
        scene(h, POST_X - 2, FAR, s -> {
            s.say("прогони монстров от дачи");
            String[] early = {null};
            h.onEachTick(() -> {
                if (s.c.isFollowing() && early[0] == null && s.c.distanceTo(s.player) > 20) early[0] = s.c.getLastTaskResult();
            });
            h.succeedWhen(() -> {
                h.assertTrue(s.c.getLastTaskResult().equals("Был у метки «дача», никого не бил."), "Said: " + s.c.getLastTaskResult());
                h.assertTrue(s.c.distanceTo(s.player) <= 16, "Said from afar: " + s.c.distanceTo(s.player));
                h.assertTrue(early[0] != null && !early[0].contains("никого"), "The report did not wait: " + early[0]);
            });
        });
    }

    /** «Стоп» and «продолжай», on the way and at the post; then every other order ends it for good. */
    @GameTest(template = "large_search", timeoutTicks = 900, batch = "mark_guard_stop")
    public static void stopKeepsThePostForGoOnAndANewOrderDropsIt(GameTestHelper h) {
        scene(h, 40, 42, s -> {
            s.say("охраняй дачу");
            h.runAfterDelay(10, () -> {
                s.order("stop", "");
                h.assertTrue(s.c.isFollowing() && s.c.combat.post.doing() == null, "«стоп» on the way: " + s.c.combat.post.doing());
                s.order("goal_resume", "");
                h.assertTrue(s.c.combat.post.doing() != null && !s.c.isFollowing(), "«продолжай» on the way");
            });
            h.runAfterDelay(300, () -> {
                h.assertTrue(s.fromPost() <= 8, "Not at the post: " + s.fromPost());
                s.order("stop", "");
                s.order("stop", "");
                s.order("goal_resume", "");
                h.assertTrue(s.doing().contains("метку «дача»"), "«продолжай» at the post: " + s.doing());
                for (String[] next : new String[][] {{"come", ""}, {"follow", ""}, {"wait", ""}, {"protect", ""},
                        {"hunt_mobs", ""}, {"gather_dirt", ""}, {"go_to_place", "дача"}}) {
                    s.order("protect", CompanionPost.GUARD + "дача");
                    s.order(next[0], next[1]);
                    h.assertTrue(s.c.combat.post.doing() == null, "The post outlived «" + next[0] + "»");
                    s.order("stop", "");
                    s.order("goal_resume", "");
                    h.assertTrue(s.c.combat.post.doing() == null, "«продолжай» came back to a post ended by «" + next[0] + "»");
                }
                // «Хватит» ends the guard, «продолжай» right after it is about that guard, not about a walk of an hour ago (game 29.12).
                s.c.work.course.memory.over("east", 0);
                s.order("protect", CompanionPost.GUARD + "дача");
                s.order("stop_protect", "");
                h.assertTrue(s.c.combat.post.doing() == null && s.c.isFollowing(), "«хватит»: " + s.c.combat.post.doing());
                s.c.load(s.c.saveWithoutId(new CompoundTag()));
                s.order("goal_resume", "");
                h.assertTrue(s.c.combat.post.doing() != null && !s.c.isWorking(), "«продолжай» after «хватит»: " + s.c.getLastTaskResult());
                s.order("stop_protect", "");
                s.order("follow", "");
                s.order("goal_resume", "");
                h.assertTrue(s.c.combat.post.doing() == null && !s.c.isWorking(), "The old walk or the guard after «за мной»: " + s.c.getLastTaskResult());
                // A word that orders nothing leaves him there.
                s.order("protect", CompanionPost.GUARD + "дача");
                s.order("verify_item", "minecraft:dirt");
                s.order("set_home", "");
                h.assertTrue(s.c.combat.post.doing() != null, "A question ended the post");
                s.c.combat.post.order("follow");
                h.assertTrue(s.c.isFollowing() && !s.c.isProtecting(), "He is not back to following");
                h.succeed();
            });
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 300, batch = "mark_guard_save")
    public static void thePostIsSavedWithTheWorld(GameTestHelper h) {
        scene(h, POST_X - 2, FAR, s -> {
            s.say("охраняй дачу");
            h.runAfterDelay(40, () -> {
                CompoundTag tag = s.c.saveWithoutId(new CompoundTag());
                CompoundTag old = tag.copy();
                old.remove("Post");
                s.c.load(old);
                h.assertTrue(s.c.combat.post.doing() == null, "An old save has a post");
                s.c.load(tag);
                h.assertTrue("Сторожу метку «дача».".equals(s.c.combat.post.doing()), "After the load: " + s.c.combat.post.doing());
                h.assertTrue(!s.c.isFollowing() && !s.c.isProtecting(), "He follows after the load");
                s.order("stop", "");
                CompoundTag stopped = s.c.saveWithoutId(new CompoundTag());
                s.c.load(stopped);
                s.order("goal_resume", "");
                h.assertTrue(s.c.combat.post.doing() != null, "«продолжай» after a reload");
                h.succeed();
            });
        });
    }

    /** A pool on one side of the post, a drop on another and a roof two blocks high over it: he keeps the post and stays dry. */
    @GameTest(template = "large_search", timeoutTicks = 900, batch = "mark_guard_ground")
    public static void theRoundKeepsOffWaterAndDropsAndFitsUnderALowRoof(GameTestHelper h) {
        scene(h, POST_X - 10, FAR, s -> {
            for (int x = POST_X - 6; x <= POST_X + 6; x++) for (int z = Z - 6; z <= Z + 6; z++) h.setBlock(new BlockPos(x, 3, z), Blocks.GLASS);
            for (int x = POST_X + 2; x <= POST_X + 6; x++) for (int z = Z - 2; z <= Z + 2; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.WATER);
            for (int x = POST_X - 2; x <= POST_X + 2; x++) for (int z = Z + 2; z <= Z + 6; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.AIR);
            s.say("охраняй дачу");
            boolean[] bad = {false};
            h.onEachTick(() -> bad[0] |= s.c.isInWater() || s.c.getY() < h.absolutePos(new BlockPos(0, 1, 0)).getY());
            h.runAtTickTime(800, () -> {
                h.assertTrue(!bad[0], "He went into the water or down the drop");
                h.assertTrue(s.fromPost() <= 7, "Not at the post: " + s.fromPost());
                h.succeed();
            });
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 100, batch = "mark_guard_refusals")
    public static void anotherWorldAndSwitchedOffMarkersAreRefused(GameTestHelper h) {
        scene(h, POST_X - 2, POST_X - 2, s -> {
            var markers = CompanionMarkers.get(h.getLevel().getServer());
            s.order("protect", CompanionPost.GUARD + "дача");
            markers.add(s.c.getOwnerId(), "крепость", Level.NETHER, BlockPos.ZERO, 2);
            var nether = s.order("protect", CompanionPost.GUARD + "крепость");
            h.assertTrue(!nether.success() && nether.message().contains("другом измерении") && s.c.combat.post.doing() != null, "A refused order ended the post: " + nether.message());
            s.order("stop_protect", "");
            s.c.setMarkersEnabled(false);
            var off = s.order("protect", CompanionPost.GUARD + "дача");
            h.assertTrue(!off.success() && off.message().contains("выключены"), "Markers off: " + off.message());
            h.assertTrue(CompanionLocalCommands.route("отгони мобов от дачи", "Олег", List.of("дача"), false) == null, "Off: the phrase is the model's");
            s.c.setMarkersEnabled(true);
            s.c.setLifestyle(false, true);
            var frozen = s.order("protect", CompanionPost.GUARD + "дача");
            h.assertTrue(frozen.success() && frozen.message().contains("замру"), "No honest line: " + frozen.message());
            h.succeed();
        });
    }

    /** A pickaxe order still outstanding is paused by the post, and nothing later ends the post for it. */
    @GameTest(template = "large_search", timeoutTicks = 100, batch = "mark_guard_pickaxes")
    public static void anOutstandingPickaxeOrderLeavesThePost(GameTestHelper h) {
        scene(h, 40, 42, s -> {
            s.order("goal_pickaxes", "");
            h.assertTrue(s.c.goals().outstanding(), "No pickaxe order");
            s.say("охраняй дачу");
            s.order("verify_item", "minecraft:dirt");
            h.assertTrue(s.c.combat.post.doing() != null, "A question ended the post");
            s.order("stop", "");
            s.order("goal_resume", "");
            h.assertTrue(s.c.combat.post.doing() != null, "«продолжай» did not come back to the post");
            s.order("goal_cancel", "");
            h.succeed();
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 400, batch = "mark_guard_road")
    public static void aFoeOnTheRoadToThePostIsFought(GameTestHelper h) {
        scene(h, 10, 12, s -> {
            s.say("охраняй дачу");
            var zombie = s.zombie(6, true);
            h.runAfterDelay(5, () -> s.c.hurt(s.c.damageSources().mobAttack(zombie), 1));
            h.succeedWhen(() -> h.assertTrue(zombie.getHealth() < zombie.getMaxHealth(), "Not struck back: " + s.c.getTarget() + " at " + s.fromPost()));
        });
    }

    /** A spider in the dark is set on nobody while the player is away. */
    @GameTest(template = "large_search", timeoutTicks = 600, batch = "mark_guard_spider")
    public static void aSpiderInTheDarkAtThePostIsFought(GameTestHelper h) {
        scene(h, POST_X - 2, FAR, s -> {
            for (int x = POST_X - 14; x <= POST_X + 14; x++) for (int z = Z - 14; z <= Z + 14; z++) h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
            var spider = h.spawn(EntityType.SPIDER, POST_X + 6, 1, Z);
            spider.setNoAi(true);
            spider.setPersistenceRequired();
            h.runAfterDelay(40, () -> s.say("охраняй дачу"));
            h.succeedWhen(() -> h.assertTrue(spider.getHealth() < spider.getMaxHealth(), "The spider is left alone at " + s.fromPost()));
        });
    }

    /** The long goal held for a sweep is only interrupted: he comes back to it without «продолжай». */
    @GameTest(template = "large_search", timeoutTicks = 400, batch = "mark_guard_goal")
    public static void aSweepInterruptsTheLongGoalAndHoldsNothing(GameTestHelper h) {
        scene(h, POST_X - 30, POST_X - 30, s -> {
            var data = CompanionAgendaData.get(h.getLevel().getServer());
            s.order("pursue_goal", "gear_up");
            s.say("отгони мобов от дачи");
            h.assertTrue(data.active(s.player.getUUID()).state == CompanionAgenda.State.INTERRUPTED, "Goal: " + data.active(s.player.getUUID()).state);
            h.assertTrue(!s.c.autonomy().playerStopped(), "His own work is stopped");
            h.runAfterDelay(150, () -> {
                h.assertTrue(data.active(s.player.getUUID()).state == CompanionAgenda.State.INTERRUPTED && s.c.combat.post.doing() != null,
                        "The goal ran over the sweep: " + data.active(s.player.getUUID()).state);
                s.order("goal_cancel", "");
                h.succeed();
            });
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 100, batch = "mark_guard_forget")
    public static void theGoalNamedByResumeForgetsTheStoppedPost(GameTestHelper h) {
        scene(h, 40, 42, s -> {
            s.say("охраняй дачу");
            s.order("stop", "");
            s.order("goal_resume", "long");
            s.order("stop", "");
            s.order("goal_resume", "");
            h.assertTrue(s.c.combat.post.doing() == null, "Back at a forgotten post: " + s.c.combat.post.doing());
            h.succeed();
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 200, batch = "mark_guard_long_walk")
    public static void aLongWalkToASweepIsNotCutShort(GameTestHelper h) {
        scene(h, 10, 12, s -> {
            s.say("отгони мобов от дачи");
            s.c.combat.post.age(20 * 600);
            h.runAfterDelay(60, () -> {
                h.assertTrue(s.c.combat.post.doing() != null, "Called off on the way: " + s.c.getLastTaskResult());
                h.succeed();
            });
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 200, batch = "mark_guard_off")
    public static void markersSwitchedOffEndThePost(GameTestHelper h) {
        scene(h, 40, 42, s -> {
            s.say("охраняй дачу");
            s.order("stop", "");
            s.c.setMarkersEnabled(false);
            s.order("goal_resume", "");
            h.assertTrue(s.c.combat.post.doing() == null, "«продолжай» with the markers off");
            s.c.setMarkersEnabled(true);
            s.say("охраняй дачу");
            s.c.setMarkersEnabled(false);
            h.runAfterDelay(30, () -> {
                h.assertTrue(s.c.combat.post.doing() == null && s.c.isFollowing(), "The post stands with the markers off");
                h.succeed();
            });
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 200, batch = "mark_guard_words")
    public static void theShortWordsOfAGuardWorkAtThePost(GameTestHelper h) {
        scene(h, POST_X - 2, POST_X - 4, s -> {
            s.say("охраняй дачу");
            h.runAfterDelay(60, () -> {
                h.assertTrue(dev.aicompanion.client.CompanionWorkCommands.guards(h.getLevel(), s.player.position()), "«хватит» goes to the model: " + s.c.getActivityForAi());
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty")
    public static void thePhrasesOfAPost(GameTestHelper h) {
        List<String> markers = List.of("дача", "колодец");
        String[][] yes = {
                {"охраняй дачу", "guard дача"}, {"Олег, охраняй дачу!", "guard дача"}, {"сторожи колодец", "guard колодец"},
                {"охраняй дачу, пока меня нет", "guard дача"}, {"сторожи колодец пока я не вернусь", "guard колодец"},
                {"охраняй дом, пока меня нет", "guard дом"}, {"охраняй дом", "guard дом"}, {"посторожи наш домик, пожалуйста", "guard дом"},
                {"отгони мобов от дачи", "sweep дача"}, {"прогони монстров от колодца", "sweep колодец"}, {"Олег, отгони всех мобов от дачи!", "sweep дача"},
                {"прогони монстров от дома", "sweep дом"}, {"отгони зомби от нашей дачи", "sweep дача"}};
        for (String[] one : yes) {
            String route = CompanionLocalCommands.route(one[0], "Олег", markers, true);
            h.assertTrue(("companion place " + one[1]).equals(route), "«" + one[0] + "»: " + route);
        }
        for (String phrase : List.of("хватит охранять", "Олег, хватит сторожить", "перестань караулить", "прекрати охранять"))
            h.assertTrue("companion unguard".equals(CompanionLocalCommands.route(phrase, "Олег", markers, true)), "«" + phrase + "»");
        for (String phrase : List.of("не охраняй дачу", "ты охраняешь дачу?", "охраняешь дачу?", "охраняй дачу?", "охраняй дачу и сажай пшеницу",
                "охраняй дачу 5 минут", "охранял дачу", "ты охранял дачу", "не отгоняй мобов от дачи", "отгони мобов от дачи и иди ко мне",
                "отгони мобов от дачи?", "ты отогнал мобов от дачи?", "отгони 5 мобов от дачи", "отгони мобов от бани", "отгони мобов",
                "отгони мобов от меня", "отгони коров от дачи", "отгони мобов от дачи 2 раза", "охраняй баню, пока меня нет",
                "не хватит охранять", "хватит охранять дачу и копай", "ты будешь охранять дачу пока меня нет?")) {
            String route = CompanionLocalCommands.route(phrase, "Олег", markers, true);
            h.assertTrue(route == null || !route.startsWith("companion place guard") && !route.startsWith("companion place sweep")
                    && !route.equals("companion unguard"), "«" + phrase + "»: " + route);
        }
        for (String phrase : List.of("охраняй меня", "охраняй")) {
            String route = CompanionLocalCommands.route(phrase, "Олег", markers, true);
            h.assertTrue(route == null || route.startsWith("companion guard"), "«" + phrase + "»: " + route);
        }
        var plan = CompanionLocalCommands.actions("companion place guard дача");
        h.assertTrue(plan.size() == 1 && plan.getFirst().type().equals("protect") && plan.getFirst().item().equals("post:дача"), "Plan: " + plan);
        h.succeed();
    }

    private static final class Scene {
        GameTestHelper h; CompanionEntity c; ServerPlayer player;

        void playerAt(int x) {
            BlockPos stand = h.absolutePos(new BlockPos(x, 1, Z - 2));
            player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        }
        /** The phrase as the chat reads it, its plan step taken by the server. */
        void say(String phrase) {
            String route = CompanionLocalCommands.route(phrase, "Олег", List.of("дача"), true);
            h.assertTrue(route != null, "Not read: " + phrase);
            for (PlannedAction step : CompanionLocalCommands.actions(route)) {
                var result = order(step.type(), step.item());
                h.assertTrue(result.success(), "Refused: " + result.message());
            }
        }
        CompanionActionResult order(String action, String item) {
            return CompanionEvents.executeAction(player, action, item, 1);
        }
        String doing() { return CompanionEvents.executeAction(player, CompanionWhereGoing.ACTION, CompanionWhereGoing.NOW, 1).message(); }
        double fromPost() { return Math.sqrt(c.distanceToSqr(h.absolutePos(new BlockPos(POST_X, 1, Z)).getBottomCenter())); }
        /** A helmet: the test world is in daylight. */
        Zombie zombie(int x, boolean still) {
            var zombie = h.spawn(EntityType.ZOMBIE, x, 1, Z);
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            zombie.setNoAi(still);
            zombie.setPersistenceRequired();
            return zombie;
        }
    }

    private static void scene(GameTestHelper h, int companionX, int playerX, java.util.function.Consumer<Scene> then) {
        for (int x = 0; x < 128; x++) for (int z = Z - 20; z <= Z + 20; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        h.startSequence().thenIdle(20).thenExecute(() -> {
            Scene s = new Scene();
            s.h = h;
            s.c = h.spawn(AICompanionMod.COMPANION.get(), companionX, 1, Z);
            s.player = h.makeMockServerPlayerInLevel();
            s.player.setGameMode(GameType.SURVIVAL);
            s.c.setOwnerId(s.player.getUUID());
            s.player.getPersistentData().putUUID("aicompanion:canonical_companion", s.c.getUUID());
            s.playerAt(playerX);
            CompanionEvents.getOwnedCompanion(s.player);
            s.c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            CompanionMarkers.get(h.getLevel().getServer()).add(s.c.getOwnerId(), "дача", h.getLevel().dimension(),
                    h.absolutePos(new BlockPos(POST_X, 1, Z)), 1);
            then.accept(s);
        });
    }
}
