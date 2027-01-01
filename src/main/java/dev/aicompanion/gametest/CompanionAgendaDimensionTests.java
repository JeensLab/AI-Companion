package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** What a long goal is not stopped by: the player in another dimension, hurt far away or back from his death, and a question in the middle of a step. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAgendaDimensionTests {
    @AfterBatch(batch = "agenda_dimension") public static void afterDimension(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Without the fix the step starts every second, is refused as «not loaded beside you» and the goal stops on the third refusal. */
    @GameTest(template = "tall_tree", batch = "agenda_dimension", timeoutTicks = 400)
    public static void goalWaitsWhileHeIsInAnotherDimension(GameTestHelper h) {
        var s = scene(h);
        var c = s.c(); var p = s.p();
        s.start(0);

        var server = h.getLevel().getServer();
        var nether = server.getLevel(Level.NETHER);
        h.assertTrue(nether != null, "No Nether to test with");
        // The player goes, as through a portal, into a closed room; he stays behind in the test's own world. A player is there at once,
        // while a companion sent to a new Nether chunk takes up to some hundreds of ticks to load in a test server.
        BlockPos room = BlockPos.containing(c.getX(), 64, c.getZ());
        for (BlockPos pos : BlockPos.betweenClosed(room.offset(-2, -1, -2), room.offset(2, 3, 2)))
            nether.setBlockAndUpdate(pos, Math.abs(pos.getX() - room.getX()) == 2 || Math.abs(pos.getZ() - room.getZ()) == 2 || pos.getY() == room.getY() - 1
                    || pos.getY() == room.getY() + 3 ? Blocks.GLASS.defaultBlockState() : Blocks.AIR.defaultBlockState());
        double backX = p.getX(), backY = p.getY(), backZ = p.getZ();
        p.teleportTo(nether, room.getX() + .5, room.getY(), room.getZ() + .5, 0, 0);
        h.assertTrue(p.level() == nether && c.level() == h.getLevel(), "They are not in different dimensions");
        // Hurt there, and nothing ticks the mock player, so the mark of the hit stays: no danger to the work at home.
        p.hurtTime = 10;
        long from = h.getTick();
        h.onEachTick(() -> {
            var goal = CompanionAgenda.goal(server, p.getUUID());
            h.assertTrue(goal != null && goal.state() == CompanionAgenda.State.ACTIVE, "The goal left ACTIVE while the player is in the Nether: "
                    + (goal == null ? "gone" : goal.state() + " " + goal.reason()));
            if (h.getTick() - from < 200) return;
            p.teleportTo(h.getLevel(), backX, backY, backZ, 0, 0);
            h.succeed();
        });
    }

    /** From far away he neither sees the foe nor comes to help, so the player's hit there changes nothing for his work. Near him it still pauses the goal. */
    @GameTest(template = "tall_tree", batch = "agenda_dimension", timeoutTicks = 600)
    public static void onlyAHitNearHimPausesTheGoal(GameTestHelper h) {
        var s = scene(h); s.iron(); s.start(1);
        var p = s.p();
        double x = p.getX(), y = p.getY(), z = p.getZ();
        int[] far = {0};
        h.onEachTick(() -> {
            if (far[0] == 0) {
                if (!s.working()) return;
                p.teleportTo(x, y + 60, z);
            }
            p.hurtTime = 10;
            if (++far[0] > 100) { if (s.goal().state() == CompanionAgenda.State.PAUSED_DANGER) h.succeed(); return; }
            h.assertTrue(s.goal().state() == CompanionAgenda.State.ACTIVE, "A hit 60 blocks away touched the goal: " + s.goal().state() + ", tick " + far[0]);
            if (far[0] == 100) p.teleportTo(x, y, z);
        });
    }

    /** The full run of 30.12: hunger, a fall or a cactus hurts the player at his side every second and the goal stood, though there is nobody to fight. A blow of a mob still pauses it. */
    @GameTest(template = "tall_tree", batch = "agenda_dimension", timeoutTicks = 600)
    public static void aHurtNobodyDealtDoesNotPauseTheGoal(GameTestHelper h) {
        var s = scene(h); s.iron(); s.start(1);
        var p = s.p();
        p.setInvulnerable(false);
        net.neoforged.fml.util.ObfuscationReflectionHelper.setPrivateValue(net.minecraft.server.level.ServerPlayer.class, p, 0, "spawnInvulnerableTime");
        var zombie = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.ZOMBIE, 1, 40, 1);
        zombie.setNoGravity(true);
        var sources = h.getLevel().damageSources();
        var nobody = java.util.List.of(sources.starve(), sources.fall(), sources.cactus(), sources.inWall(), sources.drown());
        int[] ticks = {0};
        h.onEachTick(() -> {
            if (ticks[0] == 0 && !s.working()) return;
            int now = ticks[0]++;
            if (now % 10 == 0) {
                p.setHealth(p.getMaxHealth());
                p.invulnerableTime = 0;
                p.hurtTime = 0;
                p.hurt(now < 200 ? nobody.get(now / 10 % nobody.size()) : sources.mobAttack(zombie), 1);
                h.assertTrue(p.hurtTime > 0 && p.getLastDamageSource() != null, "The scene does not hurt the player, tick " + now);
            }
            var state = s.goal().state();
            if (now >= 200) { if (state == CompanionAgenda.State.PAUSED_DANGER) h.succeed(); return; }
            h.assertTrue(state == CompanionAgenda.State.ACTIVE, "«" + p.getLastDamageSource().getMsgId() + "» stopped the goal: " + state + ", tick " + now);
        });
    }

    /** Coming to the player after his respawn is not an order of his: a goal at work goes on. One he has put on hold does not keep Oleg from coming. */
    @GameTest(template = "tall_tree", batch = "agenda_dimension", timeoutTicks = 600)
    public static void respawnOfThePlayerDoesNotHoldTheGoal(GameTestHelper h) {
        var s = scene(h); s.iron(); s.start(1);
        int[] ticks = {0};
        h.onEachTick(() -> {
            if (ticks[0] == 0) {
                if (!s.working()) return;
                long work = s.c().activeWorkId();
                NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(s.p(), false));
                h.assertTrue(s.working() && s.c().activeWorkId() == work, "The respawn ended the goal's step: " + s.goal().state());
            }
            h.assertTrue(s.goal().state() == CompanionAgenda.State.ACTIVE, "The respawn stopped the goal: " + s.goal().state() + " " + s.goal().reason());
            if (++ticks[0] < 60) return;
            CompanionEvents.executeAction(s.p(), "stop", "", 1);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(s.p(), false));
            h.assertTrue(s.goal().state() == CompanionAgenda.State.HELD && s.c().hasActiveWorkOrder(), "He does not come with his goal on hold: " + s.goal().state());
            h.succeed();
        });
    }

    /** A question about the pets, a death or the surroundings, and naming the home or a place, are words: the goal's step runs on. Beside an order they do not change what the order does. */
    @GameTest(template = "tall_tree", batch = "agenda_dimension", timeoutTicks = 600)
    public static void aQuestionOrANamedPlaceLeavesTheGoalAtWork(GameTestHelper h) {
        var s = scene(h); s.iron(); s.start(1);
        List<List<PlannedAction>> words = new ArrayList<>();
        for (String phrase : List.of("Олег, как там наш кот?", "Олег, это наш дом", "Олег, запомни это место как дача", "Олег, что ты видишь?")) {
            String route = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue(route != null, "No local command for: " + phrase);
            words.add(CompanionLocalCommands.actions(route));
        }
        // These two reach the queue only from the model's plan.
        words.add(List.of(new PlannedAction("pet_location", 0, 1, "all")));
        words.add(List.of(new PlannedAction("recall_death", 0, 1)));
        List<PlannedAction> order = List.of(new PlannedAction("set_home", 0, 1), new PlannedAction("follow", 0, 1));
        List<CompletableFuture<CompanionPlanRunner.Outcome>> plans = new ArrayList<>();
        long[] work = {0};
        h.onEachTick(() -> {
            if (plans.size() > words.size()) { if (s.goal().state() == CompanionAgenda.State.HELD && plans.getLast().isDone()) h.succeed(); return; }
            if (plans.isEmpty()) {
                if (!s.working()) return;
                work[0] = s.c().activeWorkId();
            } else h.assertTrue(s.goal().state() == CompanionAgenda.State.ACTIVE && s.working() && s.c().activeWorkId() == work[0],
                    "The goal's step was stopped by " + words.get(plans.size() - 1) + ": " + s.goal().state());
            if (!plans.isEmpty() && !plans.getLast().isDone()) return;
            h.assertTrue(plans.isEmpty() || !plans.getLast().isCompletedExceptionally(), "Not answered: " + (plans.isEmpty() ? "" : words.get(plans.size() - 1)));
            plans.add(CompanionPlanRunner.run(plans.size() < words.size() ? words.get(plans.size()) : order,
                    new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), s.p().getUUID(), "agenda-words", () -> false)));
        });
    }

    /** Asked between two steps, he looks round for a moment first: the goal is not interrupted by it and takes its step after the answer. */
    @GameTest(template = "tall_tree", batch = "agenda_dimension", timeoutTicks = 600)
    public static void aLookRoundBetweenStepsOnlyDelaysTheGoal(GameTestHelper h) {
        var s = scene(h); s.iron(); s.start(1);
        h.assertTrue(!s.working() && !s.c().hasActiveWorkOrder(), "The goal's first step runs already");
        var look = CompanionPlanRunner.run(CompanionLocalCommands.actions(CompanionLocalCommands.route("Олег, что ты видишь?", "Олег")),
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), s.p().getUUID(), "agenda-look", () -> false));
        boolean[] looking = {false};
        h.onEachTick(() -> {
            h.assertTrue(s.goal().state() == CompanionAgenda.State.ACTIVE, "The look round stopped the goal: " + s.goal().state());
            if (!look.isDone()) {
                h.assertTrue(!CompanionAgenda.running(s.p().getUUID()), "The goal's step started before the answer");
                looking[0] |= s.c().hasActiveWorkOrder();
            } else if (s.working()) { h.assertTrue(looking[0], "He did not look round: " + look.join()); h.succeed(); }
        });
    }

    private record Scene(GameTestHelper h, CompanionEntity c, ServerPlayer p) {
        CompanionAgendaData.Goal goal() { return CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID()); }
        boolean working() { return CompanionAgenda.running(p.getUUID()) && c.busyForOrders(); }
        void start(int tier) {
            var started = CompanionEvents.executeAction(p, "pursue_goal", "gear_up", tier);
            h.assertTrue(started.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + started.message());
        }
        /** The iron for the gear is in his bag, the wood still in the tree: the goal's first step is a long one, he fells it. */
        void iron() {
            c.setItem(0, new ItemStack(Items.IRON_INGOT, 29));
            for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(18, y, 18), Blocks.OAK_LOG);
        }
    }

    private static Scene scene(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); p.setInvulnerable(true);
        p.teleportTo(c.getX() - 5, c.getY(), c.getZ() - 5); c.setOwnerId(p.getUUID()); c.setSearchRadius(16); c.setLifestyle(false, false);
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID()); CompanionEvents.getOwnedCompanion(p);
        return new Scene(h, c, p);
    }
}
